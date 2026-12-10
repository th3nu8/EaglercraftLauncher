//
//  PanesViewController.swift
//  Panes for iPad — the UIKit half of the Pointer Lock bridge.
//
//  • Shows Panes (https://<server>/panes/) full screen in a WKWebView with a desktop Safari UA.
//    Pop-up tabs Panes opens (window.open) appear on top with a close button; links to other
//    sites open in Safari, so the app only ever shows Panes.
//  • Overrides prefersPointerLocked and calls setNeedsUpdateOfPrefersPointerLocked() whenever the
//    lock changes. PointerLockRouter makes SwiftUI's root hosting controller defer to us.
//  • Reads raw mouse deltas, buttons and scroll from GCMouse, batches movement once per display
//    frame and forwards it to the locked frame.
//  • Keyboard: inside Swift Playgrounds iPadOS doesn't hand hardware keys to the web view, so
//    every GCKeyboard key is also sent to the frame the user last clicked (or the locked frame).
//    The polyfill drops the copy whenever the real key event arrives, so nothing types twice.
//    Esc (while locked) and ⌘⇧L are handled here and never reach the page.
//

import UIKit
import WebKit
import GameController
import SwiftUI

// MARK: - SwiftUI wrapper

struct PanesWebView: UIViewControllerRepresentable {
    let model: PanesModel

    func makeUIViewController(context: Context) -> PanesViewController {
        PanesViewController(model: model)
    }

    func updateUIViewController(_ controller: PanesViewController, context: Context) {}
}

// MARK: - Controller

final class PanesViewController: UIViewController {

    let model: PanesModel
    private(set) var webView: WKWebView!
    private var popups: [PopupContainer] = []     // window.open tabs, newest last
    private var observations: [NSKeyValueObservation] = []

    // Lock bookkeeping
    private weak var lockedWebView: WKWebView?   // web view that owns the lock
    private var lockedFrame: WKFrameInfo?        // frame that owns the lock (nil = main frame)
    private var lockedFrameID: String?           // polyfill's per-frame id
    private var pendingForce = false             // a "Force Lock" is waiting for the page to answer
    private var forceGeneration = 0
    private var lockCheckTask: Task<Void, Never>?
    private var lastShortcutTime: CFTimeInterval = 0

    // Raw mouse input
    private var pendingDX: Double = 0
    private var pendingDY: Double = 0
    private var displayLink: CADisplayLink?

    // Hardware keyboard (GameController)
    private var heldKeys = Set<Int>()
    private weak var keyWebView: WKWebView?      // where the user last clicked/focused
    private var keyFrame: WKFrameInfo?
    private var swallowedKeyUps = Set<Int>()     // key-ups of shortcuts we consumed
    private var gcKeyCount = 0

    /// USB HID usages for the shortcuts handled natively.
    private enum HID {
        static let escape = 0x29, l = 0x0F
        static let leftShift = 0xE1, rightShift = 0xE5, leftGUI = 0xE3, rightGUI = 0xE7
    }

    /// GCMouse scroll units → DOM wheel pixels. Tune if wheel zoom/weapon-switch feels off.
    private static let wheelPixelsPerUnit: Double = 25

    init(model: PanesModel) {
        self.model = model
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }

    /// The web view the user is looking at (top pop-up, or Panes itself).
    private var frontWebView: WKWebView { popups.last?.webView ?? webView }

    // MARK: Lifecycle

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor(red: 0.106, green: 0.106, blue: 0.106, alpha: 1)
        model.controller = self

        webView = makeWebView(configuration: makeConfiguration())
        pin(webView, in: view)

        observations = [watch(\.isLoading), watch(\.estimatedProgress)]
        observeInputDevices()

        let nc = NotificationCenter.default
        nc.addObserver(self, selector: #selector(sceneWillDeactivate(_:)),
                       name: UIScene.willDeactivateNotification, object: nil)
        nc.addObserver(self, selector: #selector(pointerLockStateDidChange(_:)),
                       name: UIPointerLockState.didChangeNotification, object: nil)

        loadPanes()
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        routePointerLock()
        focusWebContent()
    }

    // MARK: Web views

    private func makeConfiguration() -> WKWebViewConfiguration {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true                 // no forced full-screen video player
        config.mediaTypesRequiringUserActionForPlayback = []    // game audio/video can start freely
        config.allowsPictureInPictureMediaPlayback = true
        config.preferences.isElementFullscreenEnabled = true    // element.requestFullscreen()
        config.preferences.javaScriptCanOpenWindowsAutomatically = true
        config.defaultWebpagePreferences.preferredContentMode = .desktop
        let ucc = config.userContentController
        ucc.add(ScriptMessageProxy(owner: self), contentWorld: .page, name: PointerLockScript.messageHandlerName)
        ucc.addUserScript(PointerLockScript.userScript(builtInKeyboard: model.builtInKeyboard))
        return config
    }

    /// Pop-ups reuse the configuration WebKit hands us, which already carries the polyfill
    /// and message handler, so pointer lock works in them too.
    private func makeWebView(configuration: WKWebViewConfiguration) -> WKWebView {
        let wv = WKWebView(frame: .zero, configuration: configuration)
        wv.customUserAgent = PointerLockScript.desktopUserAgent
        wv.navigationDelegate = self
        wv.uiDelegate = self
        wv.isOpaque = false
        wv.backgroundColor = view.backgroundColor
        wv.scrollView.backgroundColor = view.backgroundColor
        wv.scrollView.contentInsetAdjustmentBehavior = .never   // Panes gets every pixel
        wv.scrollView.bounces = false
        if #available(iOS 16.4, *) { wv.isInspectable = true } // debug from Safari on a Mac

        // Any tap or click on the page hands the hardware keyboard back to it.
        let tap = UITapGestureRecognizer(target: self, action: #selector(webViewTapped(_:)))
        tap.cancelsTouchesInView = false
        tap.delaysTouchesBegan = false
        tap.delaysTouchesEnded = false
        tap.delegate = self
        wv.addGestureRecognizer(tap)
        return wv
    }

    @objc private func webViewTapped(_ recognizer: UITapGestureRecognizer) {
        focusWebContent()
    }

    private func pin(_ child: UIView, in parent: UIView) {
        child.translatesAutoresizingMaskIntoConstraints = false
        parent.addSubview(child)
        NSLayoutConstraint.activate([
            child.leadingAnchor.constraint(equalTo: parent.leadingAnchor),
            child.trailingAnchor.constraint(equalTo: parent.trailingAnchor),
            child.topAnchor.constraint(equalTo: parent.topAnchor),
            child.bottomAnchor.constraint(equalTo: parent.bottomAnchor),
        ])
    }

    /// Hardware keys go to whichever responder is first; make sure that's the page.
    func focusWebContent() {
        guard presentedViewController == nil else { return }
        _ = frontWebView.becomeFirstResponder()
    }

    /// Built-in keyboard switched on/off: new pages get the matching script (reload to apply).
    func scriptSettingsChanged() {
        let ucc = webView.configuration.userContentController
        ucc.removeAllUserScripts()
        ucc.addUserScript(PointerLockScript.userScript(builtInKeyboard: model.builtInKeyboard))
    }

    // MARK: Commands (used by SwiftUI)

    func loadPanes() {
        model.loadError = nil
        guard let url = model.panesURL else {
            model.loadError = "That server address isn't valid."
            return
        }
        closeAllPopups()
        webView.load(URLRequest(url: url))
    }

    func reload() {
        model.loadError = nil
        if webView.url == nil { loadPanes() } else { webView.reload() }
    }

    private func watch<Value>(_ keyPath: KeyPath<WKWebView, Value>) -> NSKeyValueObservation {
        webView.observe(keyPath, options: [.new]) { [weak self] _, _ in
            MainActor.assumeIsolated {
                guard let self else { return }
                self.model.isLoading = self.webView.isLoading
                self.model.progress = self.webView.estimatedProgress
            }
        }
    }

    // MARK: Pop-up tabs

    private func openPopup(configuration: WKWebViewConfiguration) -> WKWebView {
        let popupView = makeWebView(configuration: configuration)
        let container = PopupContainer(webView: popupView) { [weak self, weak popupView] in
            guard let self, let popupView else { return }
            self.closePopup(popupView)
        }
        container.alpha = 0
        pin(container, in: view)
        popups.append(container)
        container.setChromeHidden(model.isPointerLocked)
        UIView.animate(withDuration: 0.2) { container.alpha = 1 }
        Task { @MainActor [weak self] in self?.focusWebContent() }
        return popupView
    }

    private func closePopup(_ popupView: WKWebView) {
        guard let index = popups.firstIndex(where: { $0.webView === popupView }) else { return }
        if lockedWebView === popupView { unlock(userInitiated: true) }
        let container = popups.remove(at: index)
        UIView.animate(withDuration: 0.2, animations: { container.alpha = 0 }) { _ in
            container.webView.stopLoading()
            container.removeFromSuperview()
        }
        focusWebContent()
    }

    private func closeAllPopups() {
        popups.forEach { $0.removeFromSuperview() }
        popups.removeAll()
    }

    // MARK: - Native pointer lock

    /// iPadOS asks this when deciding whether to hide and lock the system cursor.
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

    /// iPadOS only grants the lock to a full-screen, frontmost app. If it refused, keep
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
            focusWebContent()
            model.flashLockHint()
            scheduleSystemLockCheck()
        } else {
            stopDisplayLink()
            if notifyPage { callLockedFrame("native(false,\(userInitiated))") }
            lockedWebView = nil
            lockedFrame = nil
            lockedFrameID = nil
            pendingDX = 0; pendingDY = 0
            lockCheckTask?.cancel()
            model.isPointerLocked = false
            model.showSoftLockWarning = false
            setPageInteraction(enabled: true)
        }
        popups.forEach { $0.setChromeHidden(locked) }
        updatePointerLockPreference()
    }

    /// While locked, stop the page from scrolling/zooming under the game.
    private func setPageInteraction(enabled: Bool) {
        for wv in [webView!] + popups.map(\.webView) {
            wv.scrollView.isScrollEnabled = enabled
            wv.scrollView.pinchGestureRecognizer?.isEnabled = enabled
            wv.allowsLinkPreview = enabled
        }
    }

    // MARK: Lock requests from JavaScript

    fileprivate func handleScriptMessage(_ message: WKScriptMessage) {
        guard message.name == PointerLockScript.messageHandlerName,
              let body = message.body as? [String: Any],
              let type = body["type"] as? String,
              let sender = message.frameInfo.webView ?? message.webView else { return }
        let frameID = body["fid"] as? String ?? ""

        switch type {
        case "request":
            handleLockRequest(webView: sender, frame: message.frameInfo, frameID: frameID,
                              forced: body["forced"] as? Bool ?? false)
        case "focus":
            keyWebView = sender
            keyFrame = message.frameInfo
            model.keyMonitorFrame = message.frameInfo.isMainFrame ? "Panes" : (message.frameInfo.securityOrigin.host.isEmpty ? "frame" : message.frameInfo.securityOrigin.host)
        case "edit":
            if sender === frontWebView {
                keyWebView = sender
                keyFrame = message.frameInfo
                model.textFieldActive = body["on"] as? Bool ?? false
            }
        case "kdbg":
            let n = { (k: String) in (body[k] as? Int) ?? 0 }
            model.keyMonitorPage = "page: \(n("real")) real · \(n("typed")) typed by app · \(n("fixed")) text fixed · \(n("dropped")) dupes"
                + "\nlast: \(body["last"] as? String ?? "-") → \(body["target"] as? String ?? "?")"
        case "exit":
            if model.isPointerLocked, frameID == lockedFrameID {
                setLocked(false, notifyPage: false) // the page already updated itself
            }
        default:
            break
        }
    }

    private func handleLockRequest(webView sender: WKWebView, frame: WKFrameInfo, frameID: String, forced: Bool) {
        if forced {
            guard pendingForce else { deny(sender, frame); return } // pages can't fake a forced lock
            pendingForce = false
        }
        guard view.window != nil, UIApplication.shared.applicationState == .active,
              sender === frontWebView else {
            deny(sender, frame); return
        }
        if model.isPointerLocked {
            // Already locked: hand the lock to the new element/frame without a native round trip.
            if lockedFrameID != frameID { callLockedFrame("native(false,false)") }
            lockedWebView = sender
            lockedFrame = frame
            lockedFrameID = frameID
            callLockedFrame("native(true,false)")
            return
        }
        lockedWebView = sender
        lockedFrame = frame
        lockedFrameID = frameID
        setLocked(true)
    }

    private func deny(_ sender: WKWebView, _ frame: WKFrameInfo) {
        sender.evaluateJavaScript("window.__ipl&&window.__ipl.native(false,false)",
                                  in: frame, in: .page, completionHandler: nil)
    }

    /// Runs a polyfill call in the frame that owns the lock.
    private func callLockedFrame(_ call: String) {
        (lockedWebView ?? frontWebView).evaluateJavaScript("window.__ipl&&window.__ipl.\(call)",
                                                           in: lockedFrame, in: .page, completionHandler: nil)
    }

    // MARK: Lock commands (settings, shortcuts)

    /// "Force Lock Cursor": asks the page to lock whatever is under the screen centre.
    func forceLock() {
        guard !model.isPointerLocked else { return }
        let target = frontWebView
        pendingForce = true
        forceGeneration += 1
        let generation = forceGeneration
        target.evaluateJavaScript("window.__ipl&&window.__ipl.force()", in: nil, in: .page, completionHandler: nil)

        // If the page never answers (still loading, crashed content…), lock natively anyway.
        Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 800_000_000)
            guard let self, self.pendingForce, self.forceGeneration == generation,
                  !self.model.isPointerLocked else { return }
            self.pendingForce = false
            self.lockedWebView = target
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
        if pressed {
            gcKeyCount += 1
            model.keyMonitorApp = "app: \(gcKeyCount) keys from keyboard (last 0x\(String(code, radix: 16)))"
        }

        // Shortcuts handled here never reach the page (and neither do their key-ups).
        if !pressed, swallowedKeyUps.remove(code) != nil { return }
        let command = heldKeys.contains(HID.leftGUI) || heldKeys.contains(HID.rightGUI)
        let shift = heldKeys.contains(HID.leftShift) || heldKeys.contains(HID.rightShift)
        if pressed, code == HID.l, command, shift {
            swallowedKeyUps.insert(code)
            toggleLockShortcut()
            return
        }
        if pressed, code == HID.escape, model.isPointerLocked {
            swallowedKeyUps.insert(code)
            unlock()
            return
        }

        guard model.keyboardFix else { return }
        forwardKey("k(\(code),\(pressed))")
    }

    /// Text from the built-in keyboard, typed into the focused text box.
    func sendText(_ text: String) {
        guard let data = try? JSONSerialization.data(withJSONObject: [text]),
              let json = String(data: data, encoding: .utf8) else { return }
        forwardKey("t(\(json)[0])")
    }

    /// A key from the on-screen game keys: pressed straight into the game, no waiting.
    func sendVirtualKey(_ code: Int, pressed: Bool) {
        forwardKey("k(\(code),\(pressed),true)")
    }

    /// Keys go to the locked frame while locked, otherwise to the frame the user last clicked
    /// (if it's in the view on screen), otherwise to Panes itself.
    private func forwardKey(_ call: String) {
        if model.isPointerLocked {
            flushMovement()
            callLockedFrame(call)
        } else {
            let target = frontWebView
            let frame = keyWebView === target ? keyFrame : nil
            target.evaluateJavaScript("window.__ipl&&window.__ipl.\(call)", in: frame, in: .page, completionHandler: nil)
        }
    }

    // MARK: Release keys

    /// Key commands are matched before web content sees the key. Esc is only claimed while
    /// locked, so Panes and its games still get Esc when the cursor is free.
    override var keyCommands: [UIKeyCommand]? {
        let toggle = UIKeyCommand(title: "Lock / Unlock Cursor", action: #selector(toggleLockShortcut),
                                  input: "l", modifierFlags: [.command, .shift])
        toggle.wantsPriorityOverSystemBehavior = true
        let settings = UIKeyCommand(title: "Panes Settings", action: #selector(settingsKeyCommand),
                                    input: ",", modifierFlags: .command)

        if model.isPointerLocked {
            let escape = UIKeyCommand(title: "Release Cursor", action: #selector(escapeKeyCommand),
                                      input: UIKeyCommand.inputEscape, modifierFlags: [])
            escape.wantsPriorityOverSystemBehavior = true
            return [escape, toggle]
        }
        return [toggle, settings,
                UIKeyCommand(title: "Reload Panes", action: #selector(reloadKeyCommand),
                             input: "r", modifierFlags: [.command, .shift])]
    }

    /// Debounced so a key-repeat can't flip the lock back and forth.
    @objc private func toggleLockShortcut() {
        let now = CACurrentMediaTime()
        guard now - lastShortcutTime > 0.35 else { return }
        lastShortcutTime = now
        toggleLock()
    }

    @objc private func escapeKeyCommand() {
        if model.isPointerLocked { unlock() }
    }

    @objc private func reloadKeyCommand() { reload() }

    @objc private func settingsKeyCommand() { model.showSettings = true }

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

extension PanesViewController: WKNavigationDelegate {

    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction,
                 preferences: WKWebpagePreferences) async -> (WKNavigationActionPolicy, WKWebpagePreferences) {
        preferences.preferredContentMode = .desktop
        guard let url = navigationAction.request.url, let scheme = url.scheme?.lowercased() else {
            return (.allow, preferences)
        }

        // mailto:, tel:, App Store links etc. go to the system.
        if !["http", "https", "about", "data", "blob", "javascript"].contains(scheme) {
            _ = await UIApplication.shared.open(url)
            return (.cancel, preferences)
        }

        // The app is only Panes: a top-level page on another site opens in Safari instead of
        // replacing Panes. Iframes (games, Gleam) and pop-up tabs can load anything.
        let isMainPanesPage = webView === self.webView && navigationAction.targetFrame?.isMainFrame == true
        if isMainPanesPage, scheme == "http" || scheme == "https",
           let host = url.host?.lowercased(), let panesHost = model.panesURL?.host?.lowercased(),
           host != panesHost {
            _ = await UIApplication.shared.open(url)
            return (.cancel, preferences)
        }
        return (.allow, preferences)
    }

    func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
        if webView === self.webView { model.loadError = nil }
        // The page that held the lock is going away.
        if model.isPointerLocked, webView === lockedWebView { setLocked(false, notifyPage: false) }
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        if webView === frontWebView { focusWebContent() }
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        report(error, in: webView)
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        report(error, in: webView)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        if model.isPointerLocked, webView === lockedWebView { setLocked(false, notifyPage: false) }
        webView.reload()
    }

    private func report(_ error: Error, in webView: WKWebView) {
        guard webView === self.webView else { return }
        let ns = error as NSError
        if ns.domain == NSURLErrorDomain, ns.code == NSURLErrorCancelled { return }
        if ns.domain == "WebKitErrorDomain", ns.code == 102 { return } // load interrupted by policy
        model.loadError = error.localizedDescription
    }
}

// MARK: - WKUIDelegate

extension PanesViewController: WKUIDelegate {

    /// window.open / target="_blank" from Panes → a pop-up tab over Panes with a close button.
    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                 for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        openPopup(configuration: configuration)
    }

    func webViewDidClose(_ webView: WKWebView) {
        closePopup(webView)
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

    /// Microphone/camera for Concord voice and in-game chat: let iPadOS ask the user.
    func webView(_ webView: WKWebView, decideMediaCapturePermissionsFor origin: WKSecurityOrigin,
                 initiatedBy frame: WKFrameInfo, type: WKMediaCaptureType) async -> WKPermissionDecision {
        .prompt
    }

    /// Returns nil when cancelled, otherwise the text field value (or "" without a field).
    private func showDialog(message: String, frame: WKFrameInfo, cancellable: Bool,
                            textField: String? = nil) async -> String? {
        if model.isPointerLocked { unlock(userInitiated: true) } // the user needs the cursor
        guard let presenter = topPresenter() else { return cancellable ? nil : "" }

        let result: String? = await withCheckedContinuation { continuation in
            let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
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
        focusWebContent()
        return result
    }
}

// MARK: - Focus tap

extension PanesViewController: UIGestureRecognizerDelegate {
    /// Never compete with WebKit's own gestures: the focus tap only observes.
    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                           shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
        true
    }
}

// MARK: - Pop-up container

/// A window.open tab shown over Panes, with a close button (hidden while the cursor is locked).
private final class PopupContainer: UIView {
    let webView: WKWebView
    private let closeButton = UIButton(type: .system)
    private let onClose: () -> Void

    init(webView: WKWebView, onClose: @escaping () -> Void) {
        self.webView = webView
        self.onClose = onClose
        super.init(frame: .zero)
        backgroundColor = webView.backgroundColor

        webView.translatesAutoresizingMaskIntoConstraints = false
        addSubview(webView)

        var config = UIButton.Configuration.filled()
        config.image = UIImage(systemName: "xmark")
        config.cornerStyle = .capsule
        config.baseBackgroundColor = UIColor.black.withAlphaComponent(0.6)
        config.baseForegroundColor = .white
        closeButton.configuration = config
        closeButton.accessibilityLabel = "Close tab"
        closeButton.addAction(UIAction { [weak self] _ in self?.onClose() }, for: .primaryActionTriggered)
        closeButton.translatesAutoresizingMaskIntoConstraints = false
        addSubview(closeButton)

        NSLayoutConstraint.activate([
            webView.leadingAnchor.constraint(equalTo: leadingAnchor),
            webView.trailingAnchor.constraint(equalTo: trailingAnchor),
            webView.topAnchor.constraint(equalTo: topAnchor),
            webView.bottomAnchor.constraint(equalTo: bottomAnchor),
            closeButton.topAnchor.constraint(equalTo: safeAreaLayoutGuide.topAnchor, constant: 10),
            closeButton.leadingAnchor.constraint(equalTo: safeAreaLayoutGuide.leadingAnchor, constant: 10),
            closeButton.widthAnchor.constraint(equalToConstant: 40),
            closeButton.heightAnchor.constraint(equalToConstant: 40),
        ])
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }

    func setChromeHidden(_ hidden: Bool) {
        UIView.animate(withDuration: 0.2) { self.closeButton.alpha = hidden ? 0 : 0.85 }
        closeButton.isUserInteractionEnabled = !hidden
    }
}

// MARK: - Script message proxy

/// WKUserContentController retains its handlers strongly; this breaks the retain cycle.
private final class ScriptMessageProxy: NSObject, WKScriptMessageHandler {
    weak var owner: PanesViewController?

    init(owner: PanesViewController) { self.owner = owner }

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
