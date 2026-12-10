//
//  GameBrowserViewController.swift
//  Game Browser — the UIKit half of the Pointer Lock bridge.
//
//  • Owns the WKWebView (desktop UA, inline media, element full screen, gamebrowser:// pages).
//  • Overrides prefersPointerLocked and calls setNeedsUpdateOfPrefersPointerLocked() whenever
//    the lock changes. PointerLockRouter makes SwiftUI's root hosting controller defer to us.
//  • Reads raw mouse deltas/buttons/scroll from GCMouse and raw keys from GCKeyboard, batches
//    movement once per display frame, and forwards everything to the locked frame's polyfill.
//  • Esc (GCKeyboard, UIKeyCommand and pressesBegan) or ⌘⇧L releases the lock everywhere.
//

import UIKit
import WebKit
import GameController
import SwiftUI

// MARK: - SwiftUI wrapper

struct GameBrowserView: UIViewControllerRepresentable {
    let model: BrowserModel

    func makeUIViewController(context: Context) -> GameBrowserViewController {
        GameBrowserViewController(model: model)
    }

    func updateUIViewController(_ controller: GameBrowserViewController, context: Context) {}
}

// MARK: - Controller

final class GameBrowserViewController: UIViewController {

    let model: BrowserModel
    private(set) var webView: WKWebView!

    private let schemeHandler = GameBrowserSchemeHandler()
    private var observations: [NSKeyValueObservation] = []

    // Lock bookkeeping
    private var lockedFrame: WKFrameInfo?     // frame that owns the lock (nil = main frame)
    private var lockedFrameID: String?        // polyfill's per-frame id
    private var pendingForce = false          // a "Force Lock" is waiting for the page to answer
    private var forceGeneration = 0
    private var lockCheckTask: Task<Void, Never>?
    private var lastShortcutTime: CFTimeInterval = 0

    // Raw input
    private var pendingDX: Double = 0
    private var pendingDY: Double = 0
    private var displayLink: CADisplayLink?
    private var heldKeys = Set<Int>()

    /// GCMouse scroll units → DOM wheel pixels. Tune if wheel zoom/weapon-switch feels off.
    private static let wheelPixelsPerUnit: Double = 25

    /// USB HID usages we care about on the Swift side.
    private enum HID {
        static let escape = 0x29, l = 0x0F
        static let leftShift = 0xE1, rightShift = 0xE5, leftGUI = 0xE3, rightGUI = 0xE7
    }

    init(model: BrowserModel) {
        self.model = model
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }

    // MARK: Lifecycle

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        model.controller = self

        webView = makeWebView()
        webView.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(webView)
        NSLayoutConstraint.activate([
            webView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            webView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            webView.topAnchor.constraint(equalTo: view.topAnchor),
            webView.bottomAnchor.constraint(equalTo: view.bottomAnchor),
        ])

        observeWebView()
        observeInputDevices()

        let nc = NotificationCenter.default
        nc.addObserver(self, selector: #selector(sceneWillDeactivate(_:)),
                       name: UIScene.willDeactivateNotification, object: nil)
        nc.addObserver(self, selector: #selector(pointerLockStateDidChange(_:)),
                       name: UIPointerLockState.didChangeNotification, object: nil)

        if let home = URL(string: Bookmark.home.url) { load(home) }
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        routePointerLock()
        _ = webView.becomeFirstResponder()
    }

    // MARK: Web view setup

    private func makeWebView() -> WKWebView {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true                 // no forced full-screen video player
        config.mediaTypesRequiringUserActionForPlayback = []    // game audio/video can start freely
        config.allowsPictureInPictureMediaPlayback = true
        config.preferences.isElementFullscreenEnabled = true    // element.requestFullscreen()
        config.preferences.javaScriptCanOpenWindowsAutomatically = true
        config.defaultWebpagePreferences.preferredContentMode = model.desktopMode ? .desktop : .recommended
        config.setURLSchemeHandler(schemeHandler, forURLScheme: GameBrowserSchemeHandler.scheme)

        let ucc = config.userContentController
        ucc.add(ScriptMessageProxy(owner: self), contentWorld: .page, name: PointerLockScript.messageHandlerName)
        ucc.addUserScript(PointerLockScript.userScript(rawKeyboard: model.rawKeyboard,
                                                       desktopMode: model.desktopMode))

        let wv = WKWebView(frame: .zero, configuration: config)
        wv.customUserAgent = model.desktopMode ? PointerLockScript.desktopUserAgent : nil
        wv.navigationDelegate = self
        wv.uiDelegate = self
        wv.allowsBackForwardNavigationGestures = true
        wv.isOpaque = false
        wv.backgroundColor = .black
        wv.scrollView.backgroundColor = .black
        wv.scrollView.contentInsetAdjustmentBehavior = .never   // games get every pixel
        if #available(iOS 16.4, *) { wv.isInspectable = true } // debug from Safari on a Mac
        return wv
    }

    /// Called by the model when Raw Keyboard or Desktop Mode changes.
    func scriptSettingsChanged() {
        guard let webView else { return }
        let ucc = webView.configuration.userContentController
        ucc.removeAllUserScripts()
        ucc.addUserScript(PointerLockScript.userScript(rawKeyboard: model.rawKeyboard,
                                                       desktopMode: model.desktopMode))
        webView.customUserAgent = model.desktopMode ? PointerLockScript.desktopUserAgent : nil
        // Push the keyboard mode into the live page right away (desktop mode needs a reload).
        let js = "window.__ipl&&window.__ipl.cfg({rawKeyboard:\(model.rawKeyboard)})"
        webView.evaluateJavaScript(js, in: nil, in: .page, completionHandler: nil)
        if lockedFrame != nil {
            webView.evaluateJavaScript(js, in: lockedFrame, in: .page, completionHandler: nil)
        }
    }

    // MARK: Navigation commands (used by the SwiftUI toolbar)

    func load(_ url: URL) {
        model.errorMessage = nil
        webView.load(URLRequest(url: url))
    }
    func goBack() { webView.goBack() }
    func goForward() { webView.goForward() }
    func reload() { webView.reload() }
    func stopLoading() { webView.stopLoading() }

    private func observeWebView() {
        observations = [
            watch(\.url), watch(\.title), watch(\.canGoBack),
            watch(\.canGoForward), watch(\.isLoading), watch(\.estimatedProgress),
        ]
        syncNavigationState()
    }

    private func watch<Value>(_ keyPath: KeyPath<WKWebView, Value>) -> NSKeyValueObservation {
        webView.observe(keyPath, options: [.new]) { [weak self] _, _ in
            MainActor.assumeIsolated { self?.syncNavigationState() }
        }
    }

    private func syncNavigationState() {
        model.currentURL = webView.url
        model.pageTitle = webView.title ?? ""
        model.canGoBack = webView.canGoBack
        model.canGoForward = webView.canGoForward
        model.isLoading = webView.isLoading
        model.progress = webView.estimatedProgress
        if !model.isEditingAddress { model.refreshAddressText() }
    }

    // MARK: - Native pointer lock

    /// iPadOS asks this when deciding whether to hide + lock the system cursor.
    override var prefersPointerLocked: Bool { model.isPointerLocked }

    /// SwiftUI's root UIHostingController doesn't know about us, so make every root controller
    /// in our scene defer its pointer-lock preference to this controller.
    private func routePointerLock() {
        let roots = view.window?.windowScene?.windows.compactMap(\.rootViewController) ?? []
        PointerLockRouter.route(roots, to: self)
    }

    private func updatePointerLockPreference() {
        routePointerLock()
        setNeedsUpdateOfPrefersPointerLocked()
        view.window?.windowScene?.windows.forEach {
            $0.rootViewController?.setNeedsUpdateOfPrefersPointerLocked()
        }
        refreshSystemLockState()
    }

    private func refreshSystemLockState() {
        model.systemLockEngaged = view.window?.windowScene?.pointerLockState?.isLocked ?? false
    }

    @objc private func pointerLockStateDidChange(_ note: Notification) {
        refreshSystemLockState()
    }

    /// iPadOS only grants the lock to a full-screen, frontmost scene. If it refused, keep
    /// "soft lock" running (GCMouse deltas still drive the game) and tell the user why.
    private func scheduleSystemLockCheck() {
        lockCheckTask?.cancel()
        lockCheckTask = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 750_000_000)
            guard let self, !Task.isCancelled, self.model.isPointerLocked else { return }
            self.refreshSystemLockState()
            if !self.model.systemLockEngaged { self.model.flashSoftLockWarning() }
        }
    }

    /// Single place where the lock turns on or off.
    private func setLocked(_ locked: Bool, notifyPage: Bool = true, userInitiated: Bool = false) {
        guard locked != model.isPointerLocked else { return }
        if locked {
            pendingDX = 0; pendingDY = 0
            model.isPointerLocked = true
            if notifyPage { callLockedFrame("native(true,false)") }
            startDisplayLink()
            setPageInteraction(enabled: false)
            _ = webView.becomeFirstResponder()
            model.flashLockHint()
            scheduleSystemLockCheck()
        } else {
            stopDisplayLink()
            if notifyPage { callLockedFrame("native(false,\(userInitiated))") }
            lockedFrame = nil
            lockedFrameID = nil
            pendingDX = 0; pendingDY = 0
            lockCheckTask?.cancel()
            model.isPointerLocked = false
            model.showSoftLockWarning = false
            setPageInteraction(enabled: true)
        }
        updatePointerLockPreference()
    }

    /// While locked, stop the page from scrolling/zooming/swiping under the game.
    private func setPageInteraction(enabled: Bool) {
        webView.scrollView.isScrollEnabled = enabled
        webView.scrollView.pinchGestureRecognizer?.isEnabled = enabled
        webView.allowsBackForwardNavigationGestures = enabled
        webView.allowsLinkPreview = enabled
    }

    // MARK: Lock requests from JavaScript

    fileprivate func handleScriptMessage(_ message: WKScriptMessage) {
        guard message.name == PointerLockScript.messageHandlerName,
              let body = message.body as? [String: Any],
              let type = body["type"] as? String else { return }
        let frameID = body["fid"] as? String ?? ""

        switch type {
        case "request":
            handleLockRequest(frame: message.frameInfo, frameID: frameID,
                              forced: body["forced"] as? Bool ?? false)
        case "exit":
            if model.isPointerLocked, frameID == lockedFrameID {
                setLocked(false, notifyPage: false) // the page already updated itself
            }
        default:
            break
        }
    }

    private func handleLockRequest(frame: WKFrameInfo, frameID: String, forced: Bool) {
        if forced {
            guard pendingForce else { deny(frame); return } // pages can't fake a forced lock
            pendingForce = false
        }
        guard view.window != nil, UIApplication.shared.applicationState == .active else {
            deny(frame); return
        }
        if model.isPointerLocked {
            // Already locked: hand the lock to the new element/frame without a native round trip.
            if lockedFrameID != frameID { callLockedFrame("native(false,false)") }
            lockedFrame = frame
            lockedFrameID = frameID
            callLockedFrame("native(true,false)")
            return
        }
        lockedFrame = frame
        lockedFrameID = frameID
        setLocked(true)
    }

    private func deny(_ frame: WKFrameInfo) {
        webView.evaluateJavaScript("window.__ipl&&window.__ipl.native(false,false)",
                                   in: frame, in: .page, completionHandler: nil)
    }

    /// Runs a polyfill call in the frame that owns the lock.
    private func callLockedFrame(_ call: String) {
        webView.evaluateJavaScript("window.__ipl&&window.__ipl.\(call)",
                                   in: lockedFrame, in: .page, completionHandler: nil)
    }

    // MARK: Lock commands (toolbar, settings, shortcuts)

    /// "Force Lock Cursor": asks the page to lock whatever is under the screen centre.
    func forceLock() {
        guard !model.isPointerLocked else { return }
        pendingForce = true
        forceGeneration += 1
        let generation = forceGeneration
        webView.evaluateJavaScript("window.__ipl&&window.__ipl.force()", in: nil, in: .page, completionHandler: nil)

        // If the page never answers (no polyfill, crashed content…), lock natively anyway.
        Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 800_000_000)
            guard let self, self.pendingForce, self.forceGeneration == generation,
                  !self.model.isPointerLocked else { return }
            self.pendingForce = false
            self.lockedFrame = nil
            self.lockedFrameID = nil
            self.setLocked(true, notifyPage: false)
        }
    }

    func unlock(userInitiated: Bool = true) {
        pendingForce = false
        setLocked(false, notifyPage: true, userInitiated: userInitiated)
    }

    func toggleLock() {
        model.isPointerLocked ? unlock() : forceLock()
    }

    @objc private func sceneWillDeactivate(_ note: Notification) {
        guard let scene = note.object as? UIScene, scene === view.window?.windowScene else { return }
        heldKeys.removeAll()
        if model.isPointerLocked { unlock(userInitiated: true) } // like a browser losing focus
    }

    // MARK: - GameController: mouse & keyboard

    private func observeInputDevices() {
        let nc = NotificationCenter.default
        nc.addObserver(self, selector: #selector(mouseDidConnect(_:)), name: .GCMouseDidConnect, object: nil)
        nc.addObserver(self, selector: #selector(inputDeviceDidDisconnect(_:)), name: .GCMouseDidDisconnect, object: nil)
        nc.addObserver(self, selector: #selector(keyboardDidConnect(_:)), name: .GCKeyboardDidConnect, object: nil)
        nc.addObserver(self, selector: #selector(inputDeviceDidDisconnect(_:)), name: .GCKeyboardDidDisconnect, object: nil)

        GCMouse.mice().forEach(attachMouse)
        if let keyboard = GCKeyboard.coalesced { attachKeyboard(keyboard) }
        updateDeviceStatus()
    }

    @objc private func mouseDidConnect(_ note: Notification) {
        if let mouse = note.object as? GCMouse { attachMouse(mouse) }
        updateDeviceStatus()
    }

    @objc private func keyboardDidConnect(_ note: Notification) {
        if let keyboard = note.object as? GCKeyboard { attachKeyboard(keyboard) }
        updateDeviceStatus()
    }

    @objc private func inputDeviceDidDisconnect(_ note: Notification) {
        if note.object is GCKeyboard { heldKeys.removeAll() }
        // The device list updates after this notification, so re-check on the next turn.
        Task { @MainActor [weak self] in self?.updateDeviceStatus() }
    }

    private func updateDeviceStatus() {
        model.mouseConnected = !GCMouse.mice().isEmpty
        model.keyboardConnected = GCKeyboard.coalesced != nil
    }

    private func attachMouse(_ mouse: GCMouse) {
        mouse.handlerQueue = .main
        guard let input = mouse.mouseInput else { return }

        input.mouseMovedHandler = { [weak self] _, dx, dy in
            MainActor.assumeIsolated { self?.mouseMoved(dx: dx, dy: dy) }
        }
        input.leftButton.pressedChangedHandler = { [weak self] _, _, pressed in
            MainActor.assumeIsolated { self?.mouseButton(0, pressed: pressed) }
        }
        input.middleButton?.pressedChangedHandler = { [weak self] _, _, pressed in
            MainActor.assumeIsolated { self?.mouseButton(1, pressed: pressed) }
        }
        input.rightButton?.pressedChangedHandler = { [weak self] _, _, pressed in
            MainActor.assumeIsolated { self?.mouseButton(2, pressed: pressed) }
        }
        // Side buttons → DOM buttons 3 (back) and 4 (forward).
        for (index, aux) in (input.auxiliaryButtons ?? []).prefix(2).enumerated() {
            let domButton = 3 + index
            aux.pressedChangedHandler = { [weak self] _, _, pressed in
                MainActor.assumeIsolated { self?.mouseButton(domButton, pressed: pressed) }
            }
        }
        input.scroll.valueChangedHandler = { [weak self] _, x, y in
            MainActor.assumeIsolated { self?.mouseScrolled(x: x, y: y) }
        }
    }

    private func attachKeyboard(_ keyboard: GCKeyboard) {
        keyboard.handlerQueue = .main
        keyboard.keyboardInput?.keyChangedHandler = { [weak self] _, _, keyCode, pressed in
            MainActor.assumeIsolated { self?.handleHardwareKey(keyCode.rawValue, pressed: pressed) }
        }
    }

    // MARK: Mouse forwarding

    private func mouseMoved(dx: Float, dy: Float) {
        guard model.isPointerLocked else { return } // unlocked: WebKit handles the pointer itself
        let s = model.sensitivity
        pendingDX += Double(dx) * s
        // GameController reports +Y as "up"; DOM movementY is +Y "down", so flip it
        // (Invert Y-Axis keeps the raw direction instead).
        pendingDY += Double(model.invertY ? dy : -dy) * s
    }

    /// High-rate mice can report 500–1000 times a second; send one batched move per frame.
    @objc private func displayLinkFired(_ link: CADisplayLink) {
        flushMovement()
    }

    private func flushMovement() {
        let ix = pendingDX.rounded(.towardZero)
        let iy = pendingDY.rounded(.towardZero)
        guard ix != 0 || iy != 0 else { return }
        pendingDX -= ix   // keep the fractional remainder so slow, precise aim isn't lost
        pendingDY -= iy
        callLockedFrame("m(\(Int(ix)),\(Int(iy)))")
    }

    private func mouseButton(_ index: Int, pressed: Bool) {
        guard model.isPointerLocked else { return }
        flushMovement() // keep move → click ordering
        callLockedFrame("b(\(index),\(pressed))")
    }

    private func mouseScrolled(x: Float, y: Float) {
        guard model.isPointerLocked, x != 0 || y != 0 else { return }
        flushMovement()
        let direction = model.invertScroll ? -1.0 : 1.0
        let dx = Double(x) * Self.wheelPixelsPerUnit * direction
        let dy = -Double(y) * Self.wheelPixelsPerUnit * direction
        guard dx.isFinite, dy.isFinite else { return }
        callLockedFrame("w(\(dx),\(dy))")
    }

    private func startDisplayLink() {
        guard displayLink == nil else { return }
        let link = CADisplayLink(target: self, selector: #selector(displayLinkFired(_:)))
        link.preferredFrameRateRange = CAFrameRateRange(minimum: 60, maximum: 120, preferred: 120)
        link.add(to: .main, forMode: .common)
        displayLink = link
    }

    private func stopDisplayLink() {
        displayLink?.invalidate()
        displayLink = nil
    }

    // MARK: Keyboard forwarding

    private func handleHardwareKey(_ code: Int, pressed: Bool) {
        if pressed { heldKeys.insert(code) } else { heldKeys.remove(code) }

        let command = heldKeys.contains(HID.leftGUI) || heldKeys.contains(HID.rightGUI)
        let shift = heldKeys.contains(HID.leftShift) || heldKeys.contains(HID.rightShift)
        if pressed, code == HID.l, command, shift {
            toggleLockShortcut()
            return
        }

        guard model.isPointerLocked else { return } // unlocked: WebKit delivers keys natively
        if code == HID.escape {
            if pressed { unlock() }                  // Esc never reaches the page while locked
            return
        }
        guard model.rawKeyboard else { return }
        flushMovement()
        callLockedFrame("k(\(code),\(pressed))")
    }

    override var canBecomeFirstResponder: Bool { true }

    /// Key commands are matched before web content sees the key. Esc is only claimed while
    /// locked, so games still get Esc for their own menus when the cursor is free.
    override var keyCommands: [UIKeyCommand]? {
        let toggle = UIKeyCommand(title: "Lock / Unlock Cursor", action: #selector(toggleLockShortcut),
                                  input: "l", modifierFlags: [.command, .shift])
        toggle.wantsPriorityOverSystemBehavior = true

        if model.isPointerLocked {
            let escape = UIKeyCommand(title: "Release Cursor", action: #selector(escapeKeyCommand),
                                      input: UIKeyCommand.inputEscape, modifierFlags: [])
            escape.wantsPriorityOverSystemBehavior = true
            return [escape, toggle]
        }
        return [
            toggle,
            UIKeyCommand(title: "Reload", action: #selector(reloadKeyCommand), input: "r", modifierFlags: .command),
            UIKeyCommand(title: "Open Location", action: #selector(focusAddressKeyCommand), input: "l", modifierFlags: .command),
        ]
    }

    /// GCKeyboard and UIKeyCommand can both see the same ⌘⇧L press; act on it once.
    @objc private func toggleLockShortcut() {
        let now = CACurrentMediaTime()
        guard now - lastShortcutTime > 0.35 else { return }
        lastShortcutTime = now
        toggleLock()
    }

    @objc private func escapeKeyCommand() {
        if model.isPointerLocked { unlock() }
    }

    @objc private func reloadKeyCommand() { webView.reload() }

    @objc private func focusAddressKeyCommand() { model.focusAddressRequest += 1 }

    override func pressesBegan(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
        if model.isPointerLocked, presses.contains(where: { $0.key?.keyCode == .keyboardEscape }) {
            unlock()
            return
        }
        super.pressesBegan(presses, with: event)
    }

    // MARK: Alerts

    private func topPresenter() -> UIViewController? {
        var top: UIViewController? = view.window?.rootViewController ?? self
        while let presented = top?.presentedViewController, !presented.isBeingDismissed { top = presented }
        return top
    }
}

// MARK: - WKNavigationDelegate

extension GameBrowserViewController: WKNavigationDelegate {

    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction,
                 preferences: WKWebpagePreferences) async -> (WKNavigationActionPolicy, WKWebpagePreferences) {
        preferences.preferredContentMode = model.desktopMode ? .desktop : .recommended

        // Hand mailto:, tel:, App Store links etc. to the system.
        let webSchemes: Set<String> = ["http", "https", "about", "data", "blob", "file", "javascript",
                                       GameBrowserSchemeHandler.scheme]
        if let url = navigationAction.request.url, let scheme = url.scheme?.lowercased(),
           !webSchemes.contains(scheme) {
            _ = await UIApplication.shared.open(url)
            return (.cancel, preferences)
        }
        return (.allow, preferences)
    }

    func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
        model.errorMessage = nil
        if model.isPointerLocked { setLocked(false, notifyPage: false) } // the locking page is leaving
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        report(error)
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        report(error)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        if model.isPointerLocked { setLocked(false, notifyPage: false) }
        webView.reload()
    }

    private func report(_ error: Error) {
        let ns = error as NSError
        if ns.domain == NSURLErrorDomain, ns.code == NSURLErrorCancelled { return }
        if ns.domain == "WebKitErrorDomain", ns.code == 102 { return } // load interrupted by policy
        model.errorMessage = error.localizedDescription
    }
}

// MARK: - WKUIDelegate

extension GameBrowserViewController: WKUIDelegate {

    /// target="_blank" / window.open → open in this tab.
    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                 for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if navigationAction.targetFrame == nil { webView.load(navigationAction.request) }
        return nil
    }

    func webView(_ webView: WKWebView, runJavaScriptAlertPanelWithMessage message: String,
                 initiatedByFrame frame: WKFrameInfo) async {
        _ = await showDialog(message: message, frame: frame, cancellable: false)
    }

    func webView(_ webView: WKWebView, runJavaScriptConfirmPanelWithMessage message: String,
                 initiatedByFrame frame: WKFrameInfo) async -> Bool {
        await showDialog(message: message, frame: frame, cancellable: true) != nil
    }

    func webView(_ webView: WKWebView, runJavaScriptTextInputPanelWithPrompt prompt: String,
                 defaultText: String?, initiatedByFrame frame: WKFrameInfo) async -> String? {
        await showDialog(message: prompt, frame: frame, cancellable: true, textField: defaultText ?? "")
    }

    /// Microphone/camera for in-game voice chat: let iPadOS ask the user.
    func webView(_ webView: WKWebView, decideMediaCapturePermissionsFor origin: WKSecurityOrigin,
                 initiatedBy frame: WKFrameInfo, type: WKMediaCaptureType) async -> WKPermissionDecision {
        .prompt
    }

    /// Returns nil when cancelled, otherwise the text field value (or "" without a field).
    private func showDialog(message: String, frame: WKFrameInfo, cancellable: Bool,
                            textField: String? = nil) async -> String? {
        if model.isPointerLocked { unlock(userInitiated: true) } // the user needs the cursor
        guard let presenter = topPresenter() else { return cancellable ? nil : "" }

        return await withCheckedContinuation { continuation in
            let host = frame.securityOrigin.host
            let alert = UIAlertController(title: host.isEmpty ? nil : host, message: message, preferredStyle: .alert)
            if let textField {
                alert.addTextField { $0.text = textField }
            }
            if cancellable {
                alert.addAction(UIAlertAction(title: "Cancel", style: .cancel) { _ in
                    continuation.resume(returning: nil)
                })
            }
            alert.addAction(UIAlertAction(title: "OK", style: .default) { [weak alert] _ in
                continuation.resume(returning: alert?.textFields?.first?.text ?? "")
            })
            presenter.present(alert, animated: true)
        }
    }
}

// MARK: - Script message proxy

/// WKUserContentController retains its handlers strongly; this breaks the retain cycle.
private final class ScriptMessageProxy: NSObject, WKScriptMessageHandler {
    weak var owner: GameBrowserViewController?

    init(owner: GameBrowserViewController) { self.owner = owner }

    func userContentController(_ userContentController: WKUserContentController,
                               didReceive message: WKScriptMessage) {
        owner?.handleScriptMessage(message)
    }
}

// MARK: - Pointer lock routing

/// iPadOS reads `prefersPointerLocked` starting from the window's root view controller and
/// follows `childViewControllerForPointerLock` down. In a SwiftUI app the root is a private
/// UIHostingController we can't subclass, so at runtime we give that class an implementation
/// of `childViewControllerForPointerLock` that returns our controller — but only for the root
/// instances we registered; every other instance keeps the original behaviour.
enum PointerLockRouter {
    private static weak var owner: UIViewController?
    private static let routedRoots = NSHashTable<AnyObject>.weakObjects()
    private static var patchedClasses = Set<ObjectIdentifier>()
    private static let selector = NSSelectorFromString("childViewControllerForPointerLock")

    static func route(_ roots: [UIViewController], to owner: UIViewController) {
        PointerLockRouter.owner = owner
        for root in roots where root !== owner {
            routedRoots.add(root)
            patch(object_getClass(root))
        }
    }

    private static func patch(_ cls: AnyClass?) {
        guard let cls, !patchedClasses.contains(ObjectIdentifier(cls)),
              let method = class_getInstanceMethod(cls, selector) else { return }
        patchedClasses.insert(ObjectIdentifier(cls))

        typealias Getter = @convention(c) (AnyObject, Selector) -> UIViewController?
        let original = unsafeBitCast(method_getImplementation(method), to: Getter.self)
        let sel = selector

        let block: @convention(block) (AnyObject) -> UIViewController? = { receiver in
            if PointerLockRouter.routedRoots.contains(receiver), let owner = PointerLockRouter.owner {
                return owner
            }
            return original(receiver, sel)
        }
        let imp = imp_implementationWithBlock(unsafeBitCast(block, to: AnyObject.self))
        // Add an override on this exact class; if it already has its own, swap it.
        if !class_addMethod(cls, selector, imp, method_getTypeEncoding(method)) {
            method_setImplementation(method, imp)
        }
    }
}
