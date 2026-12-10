//
//  MyApp.swift
//  Game Browser — SwiftUI entry point, shared state, and the browser chrome.
//
//  • GameBrowserApp      @main app; one window containing BrowserRootView.
//  • BrowserModel        Shared state between SwiftUI and GameBrowserViewController
//                        (navigation state, lock state, persisted gaming settings, bookmarks).
//  • BrowserRootView     Toolbar + web view; the toolbar collapses while the cursor is locked.
//  • GamingSettingsView  Sensitivity, Invert Y, Force Lock, keyboard and desktop-mode options.
//

import SwiftUI

// MARK: - App

@main
struct GameBrowserApp: App {
    @StateObject private var model = BrowserModel()

    var body: some Scene {
        WindowGroup {
            BrowserRootView(model: model)
        }
    }
}

// MARK: - Bookmarks & search

struct Bookmark: Identifiable, Codable, Hashable {
    var id = UUID()
    var title: String
    var url: String
    var icon: String = "globe"

    static let home = Bookmark(title: "Home & Pointer Lock Test", url: "gamebrowser://home", icon: "house")

    /// Quick-launch list: 3D/web-game demos that exercise pointer lock, plus cloud gaming.
    static let quickLaunch: [Bookmark] = [
        home,
        Bookmark(title: "Panes", url: "https://infoforscholars.com/panes/", icon: "triangle"),
        Bookmark(title: "three.js Pointer Lock Demo", url: "https://threejs.org/examples/misc_controls_pointerlock.html", icon: "cube"),
        Bookmark(title: "three.js Examples", url: "https://threejs.org/examples/", icon: "square.stack.3d.up"),
        Bookmark(title: "MDN Pointer Lock Demo", url: "https://mdn.github.io/dom-examples/pointer-lock/", icon: "scope"),
        Bookmark(title: "Babylon.js Playground", url: "https://playground.babylonjs.com/", icon: "hammer"),
        Bookmark(title: "Krunker", url: "https://krunker.io/", icon: "gamecontroller"),
        Bookmark(title: "Xbox Cloud Gaming", url: "https://www.xbox.com/play", icon: "cloud"),
        Bookmark(title: "GeForce NOW", url: "https://play.geforcenow.com/", icon: "bolt"),
    ]
}

enum SearchEngine: String, CaseIterable, Identifiable {
    case google, duckDuckGo, bing

    var id: String { rawValue }

    var name: String {
        switch self {
        case .google: return "Google"
        case .duckDuckGo: return "DuckDuckGo"
        case .bing: return "Bing"
        }
    }

    func searchURL(for query: String) -> URL? {
        // Encode everything except unreserved characters so "&", "+" and "#" survive.
        let allowed = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")
        guard let q = query.addingPercentEncoding(withAllowedCharacters: allowed) else { return nil }
        switch self {
        case .google: return URL(string: "https://www.google.com/search?q=\(q)")
        case .duckDuckGo: return URL(string: "https://duckduckgo.com/?q=\(q)")
        case .bing: return URL(string: "https://www.bing.com/search?q=\(q)")
        }
    }
}

// MARK: - Model

@MainActor
final class BrowserModel: ObservableObject {

    // Page state — written by GameBrowserViewController.
    @Published var addressText = ""
    @Published var currentURL: URL?
    @Published var pageTitle = ""
    @Published var canGoBack = false
    @Published var canGoForward = false
    @Published var isLoading = false
    @Published var progress: Double = 0
    @Published var errorMessage: String?
    @Published var isEditingAddress = false
    @Published var focusAddressRequest = 0

    // Cursor lock state — only GameBrowserViewController changes isPointerLocked.
    @Published var isPointerLocked = false
    @Published var systemLockEngaged = false
    @Published var showLockHint = false
    @Published var showSoftLockWarning = false
    @Published var mouseConnected = false
    @Published var keyboardConnected = false

    // Persisted settings.
    @Published var sensitivity: Double { didSet { defaults.set(sensitivity, forKey: Keys.sensitivity) } }
    @Published var invertY: Bool { didSet { defaults.set(invertY, forKey: Keys.invertY) } }
    @Published var invertScroll: Bool { didSet { defaults.set(invertScroll, forKey: Keys.invertScroll) } }
    @Published var rawKeyboard: Bool {
        didSet { defaults.set(rawKeyboard, forKey: Keys.rawKeyboard); controller?.scriptSettingsChanged() }
    }
    @Published var desktopMode: Bool {
        didSet { defaults.set(desktopMode, forKey: Keys.desktopMode); controller?.scriptSettingsChanged() }
    }
    @Published var searchEngine: SearchEngine { didSet { defaults.set(searchEngine.rawValue, forKey: Keys.searchEngine) } }
    @Published var bookmarks: [Bookmark] {
        didSet { defaults.set(try? JSONEncoder().encode(bookmarks), forKey: Keys.bookmarks) }
    }

    weak var controller: GameBrowserViewController?

    private let defaults = UserDefaults.standard
    private var hintToken = 0
    private var warningToken = 0

    private enum Keys {
        static let sensitivity = "gb.sensitivity", invertY = "gb.invertY", invertScroll = "gb.invertScroll"
        static let rawKeyboard = "gb.rawKeyboard", desktopMode = "gb.desktopMode"
        static let searchEngine = "gb.searchEngine", bookmarks = "gb.bookmarks"
    }

    init() {
        let d = UserDefaults.standard
        sensitivity = d.object(forKey: Keys.sensitivity) as? Double ?? 1.0
        invertY = d.object(forKey: Keys.invertY) as? Bool ?? false
        invertScroll = d.object(forKey: Keys.invertScroll) as? Bool ?? false
        rawKeyboard = d.object(forKey: Keys.rawKeyboard) as? Bool ?? true
        desktopMode = d.object(forKey: Keys.desktopMode) as? Bool ?? true
        searchEngine = SearchEngine(rawValue: d.string(forKey: Keys.searchEngine) ?? "") ?? .google
        if let data = d.data(forKey: Keys.bookmarks),
           let saved = try? JSONDecoder().decode([Bookmark].self, from: data) {
            bookmarks = saved
        } else {
            bookmarks = []
        }
    }

    // MARK: Navigation

    func submitAddress() {
        guard let url = Self.resolve(addressText, engine: searchEngine) else { return }
        open(url)
    }

    func open(_ url: URL) { controller?.load(url) }
    func open(_ bookmark: Bookmark) { if let url = URL(string: bookmark.url) { open(url) } }
    func goBack() { controller?.goBack() }
    func goForward() { controller?.goForward() }
    func reload() { controller?.reload() }
    func stopLoading() { controller?.stopLoading() }

    func refreshAddressText() { addressText = Self.displayAddress(for: currentURL) }

    static func displayAddress(for url: URL?) -> String {
        guard let url else { return "" }
        if url.scheme == GameBrowserSchemeHandler.scheme || url.absoluteString == "about:blank" { return "" }
        return url.absoluteString
    }

    /// Turns address-bar input into a URL: full URLs as-is, bare hosts get https://,
    /// localhost/IPs get http://, everything else becomes a search.
    static func resolve(_ raw: String, engine: SearchEngine) -> URL? {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return nil }
        let lower = text.lowercased()

        if !text.contains(" ") {
            if text.contains("://"), let url = URL(string: text), url.scheme != nil { return url }
            for prefix in ["about:", "data:", "\(GameBrowserSchemeHandler.scheme):"] where lower.hasPrefix(prefix) {
                if let url = URL(string: text) { return url }
            }

            let hostAndPort = lower.split(whereSeparator: { "/?#".contains($0) }).first.map(String.init) ?? lower
            let host = hostAndPort.split(separator: ":").first.map(String.init) ?? hostAndPort

            if host == "localhost" || isIPv4(host) {
                return URL(string: "http://" + text)
            }
            let labels = host.split(separator: ".")
            if labels.count >= 2, let tld = labels.last, tld.count >= 2,
               tld.allSatisfy({ $0.isLetter }),
               labels.allSatisfy({ !$0.isEmpty && $0.allSatisfy { $0.isLetter || $0.isNumber || $0 == "-" } }) {
                return URL(string: "https://" + text)
            }
        }
        return engine.searchURL(for: text)
    }

    private static func isIPv4(_ s: String) -> Bool {
        let parts = s.split(separator: ".", omittingEmptySubsequences: false)
        return parts.count == 4 && parts.allSatisfy { Int($0).map { (0...255).contains($0) } ?? false }
    }

    // MARK: Bookmarks

    var canBookmarkCurrentPage: Bool {
        guard let scheme = currentURL?.scheme?.lowercased() else { return false }
        return scheme == "http" || scheme == "https"
    }

    var isCurrentPageBookmarked: Bool {
        guard let s = currentURL?.absoluteString else { return false }
        return bookmarks.contains { $0.url == s }
    }

    func toggleBookmarkForCurrentPage() {
        guard let url = currentURL, canBookmarkCurrentPage else { return }
        let s = url.absoluteString
        if let index = bookmarks.firstIndex(where: { $0.url == s }) {
            bookmarks.remove(at: index)
        } else {
            let title = pageTitle.isEmpty ? (url.host ?? s) : pageTitle
            bookmarks.append(Bookmark(title: title, url: s, icon: "star"))
        }
    }

    // MARK: Cursor lock

    func forceLock(after delay: Double = 0) {
        Task { @MainActor [weak self] in
            if delay > 0 { try? await Task.sleep(nanoseconds: UInt64(delay * 1_000_000_000)) }
            self?.controller?.forceLock()
        }
    }

    func unlock() { controller?.unlock(userInitiated: true) }

    func flashLockHint() {
        hintToken += 1
        let token = hintToken
        showLockHint = true
        Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 2_500_000_000)
            guard let self, self.hintToken == token else { return }
            self.showLockHint = false
        }
    }

    func flashSoftLockWarning() {
        warningToken += 1
        let token = warningToken
        showSoftLockWarning = true
        Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 6_000_000_000)
            guard let self, self.warningToken == token else { return }
            self.showSoftLockWarning = false
        }
    }
}

// MARK: - Root view

struct BrowserRootView: View {
    @ObservedObject var model: BrowserModel

    var body: some View {
        VStack(spacing: 0) {
            if !model.isPointerLocked {
                BrowserToolbar(model: model)
                    .transition(.move(edge: .top).combined(with: .opacity))
            }
            GameBrowserView(model: model)
                .ignoresSafeArea(.container, edges: model.isPointerLocked ? .all : [.horizontal, .bottom])
        }
        .background(Color.black.ignoresSafeArea())
        .overlay(alignment: .top) { StatusBanners(model: model) }
        .overlay(alignment: .topTrailing) {
            if model.isPointerLocked {
                EmergencyUnlockButton { model.unlock() }
                    .padding(14)
                    .transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 0.22), value: model.isPointerLocked)
        .statusBarHidden(model.isPointerLocked)
        .persistentSystemOverlays(model.isPointerLocked ? .hidden : .automatic)
        .defersSystemGestures(on: model.isPointerLocked ? .all : [])
    }
}

// MARK: - Toolbar

struct BrowserToolbar: View {
    @ObservedObject var model: BrowserModel
    @FocusState private var addressFocused: Bool
    @State private var showSettings = false

    var body: some View {
        HStack(spacing: 4) {
            iconButton("chevron.backward", label: "Back", enabled: model.canGoBack) { model.goBack() }
            iconButton("chevron.forward", label: "Forward", enabled: model.canGoForward) { model.goForward() }
            iconButton(model.isLoading ? "xmark" : "arrow.clockwise", label: model.isLoading ? "Stop" : "Reload") {
                model.isLoading ? model.stopLoading() : model.reload()
            }

            addressBar.padding(.horizontal, 6)

            bookmarksMenu
            iconButton("scope", label: "Lock Cursor") { model.forceLock() }
            iconButton("slider.horizontal.3", label: "Gaming Controls") { showSettings = true }
                .popover(isPresented: $showSettings, arrowEdge: .top) {
                    GamingSettingsView(model: model)
                }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(.bar)
        .overlay(alignment: .bottom) {
            ZStack(alignment: .leading) {
                Divider()
                if model.isLoading {
                    GeometryReader { geo in
                        Capsule().fill(Color.accentColor)
                            .frame(width: max(8, geo.size.width * model.progress), height: 2)
                    }
                    .frame(height: 2)
                }
            }
        }
        .onChange(of: addressFocused) { _, focused in
            model.isEditingAddress = focused
            if !focused { model.refreshAddressText() }
        }
        .onChange(of: model.focusAddressRequest) { _, _ in addressFocused = true }
    }

    private var addressBar: some View {
        HStack(spacing: 6) {
            Image(systemName: model.currentURL?.scheme == "https" ? "lock" : "magnifyingglass")
                .font(.footnote)
                .foregroundStyle(.secondary)
            TextField("Search or enter website", text: $model.addressText)
                .focused($addressFocused)
                .keyboardType(.webSearch)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.go)
                .onSubmit {
                    model.submitAddress()
                    addressFocused = false
                }
            if addressFocused && !model.addressText.isEmpty {
                Button { model.addressText = "" } label: {
                    Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 10)
        .frame(height: 36)
        .frame(maxWidth: .infinity)
        .background(Color(uiColor: .secondarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    private var bookmarksMenu: some View {
        Menu {
            Section("Quick Launch") {
                ForEach(Bookmark.quickLaunch) { b in
                    Button { model.open(b) } label: { Label(b.title, systemImage: b.icon) }
                }
            }
            if !model.bookmarks.isEmpty {
                Section("Favorites") {
                    ForEach(model.bookmarks) { b in
                        Button { model.open(b) } label: { Label(b.title, systemImage: "star") }
                    }
                }
            }
            Section {
                if model.isCurrentPageBookmarked {
                    Button(role: .destructive) { model.toggleBookmarkForCurrentPage() } label: {
                        Label("Remove from Favorites", systemImage: "star.slash")
                    }
                } else {
                    Button { model.toggleBookmarkForCurrentPage() } label: {
                        Label("Add to Favorites", systemImage: "star")
                    }
                    .disabled(!model.canBookmarkCurrentPage)
                }
            }
        } label: {
            ToolbarIcon(systemName: "book")
        }
        .accessibilityLabel("Bookmarks")
    }

    private func iconButton(_ systemName: String, label: String, enabled: Bool = true,
                            action: @escaping () -> Void) -> some View {
        Button(action: action) { ToolbarIcon(systemName: systemName) }
            .buttonStyle(.plain)
            .disabled(!enabled)
            .opacity(enabled ? 1 : 0.35)
            .hoverEffect(.highlight)
            .accessibilityLabel(label)
    }
}

struct ToolbarIcon: View {
    let systemName: String

    var body: some View {
        Image(systemName: systemName)
            .font(.system(size: 17, weight: .medium))
            .frame(width: 38, height: 38)
            .contentShape(Rectangle())
    }
}

// MARK: - Overlays

struct StatusBanners: View {
    @ObservedObject var model: BrowserModel

    var body: some View {
        VStack(spacing: 8) {
            if model.isPointerLocked && model.showLockHint {
                Banner(icon: "scope", text: "Cursor locked — press Esc or ⌘⇧L to release")
            }
            if model.isPointerLocked && model.showSoftLockWarning {
                Banner(icon: "exclamationmark.triangle.fill",
                       text: "iPadOS didn't lock the system cursor. Run the app full screen; mouse look still works.",
                       tint: .orange)
            }
            if !model.isPointerLocked, let error = model.errorMessage {
                Banner(icon: "wifi.exclamationmark", text: error, tint: .red)
                    .onTapGesture { model.errorMessage = nil }
            }
        }
        .padding(.top, model.isPointerLocked ? 18 : 64)
        .padding(.horizontal, 20)
        .animation(.easeInOut(duration: 0.2), value: model.showLockHint)
        .animation(.easeInOut(duration: 0.2), value: model.showSoftLockWarning)
        .animation(.easeInOut(duration: 0.2), value: model.errorMessage)
        .allowsHitTesting(model.errorMessage != nil && !model.isPointerLocked)
    }
}

struct Banner: View {
    let icon: String
    let text: String
    var tint: Color = .white

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: icon).foregroundStyle(tint)
            Text(text).font(.callout.weight(.medium)).foregroundStyle(.white)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(.black.opacity(0.72), in: Capsule())
        .transition(.move(edge: .top).combined(with: .opacity))
    }
}

/// Touch target that always works, even if the keyboard is gone.
struct EmergencyUnlockButton: View {
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: "lock.open.fill")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 42, height: 42)
                .background(.black.opacity(0.4), in: Circle())
        }
        .buttonStyle(.plain)
        .opacity(0.5)
        .accessibilityLabel("Release cursor")
    }
}

// MARK: - Gaming controls popover

struct GamingSettingsView: View {
    @ObservedObject var model: BrowserModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Toggle(isOn: Binding(
                        get: { model.isPointerLocked },
                        set: { on in
                            if on {
                                dismiss()                    // close the popover first
                                model.forceLock(after: 0.35)
                            } else {
                                model.unlock()
                            }
                        })) {
                        Label("Force Lock Cursor", systemImage: "scope")
                    }
                    LabeledContent("Mouse", value: model.mouseConnected ? "Connected" : "Not detected")
                    LabeledContent("Keyboard", value: model.keyboardConnected ? "Connected" : "Not detected")
                } header: {
                    Text("Cursor Lock")
                } footer: {
                    Text("Esc, ⌘⇧L or the on-screen unlock button releases the cursor. iPadOS only hides and locks the system cursor when the app fills the screen.")
                }

                Section("Mouse") {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("Sensitivity")
                            Spacer()
                            Text(String(format: "%.2f×", model.sensitivity))
                                .monospacedDigit()
                                .foregroundStyle(.secondary)
                        }
                        Slider(value: $model.sensitivity, in: 0.1...5, step: 0.05)
                    }
                    Toggle("Invert Y-Axis", isOn: $model.invertY)
                    Toggle("Invert Scroll Wheel", isOn: $model.invertScroll)
                }

                Section {
                    Toggle("Raw Game Keyboard", isOn: $model.rawKeyboard)
                } header: {
                    Text("Keyboard")
                } footer: {
                    Text("While locked, keys come straight from the hardware keyboard (GameController) so held WASD, Space and Shift never drop. Turn off if a site needs normal typing while locked.")
                }

                Section {
                    Toggle("Desktop Mode", isOn: $model.desktopMode)
                    Picker("Search Engine", selection: $model.searchEngine) {
                        ForEach(SearchEngine.allCases) { Text($0.name).tag($0) }
                    }
                } header: {
                    Text("Browser")
                } footer: {
                    Text("Desktop Mode sends a Mac Safari user agent and hides touch support so sites serve keyboard-and-mouse controls. Reload the page to apply.")
                }
            }
            .navigationTitle("Gaming Controls")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .frame(minWidth: 360, idealWidth: 400, minHeight: 540, idealHeight: 620)
    }
}
