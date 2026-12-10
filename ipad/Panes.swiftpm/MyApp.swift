//
//  MyApp.swift
//  Panes for iPad — SwiftUI entry point, shared state, and the small native overlay.
//
//  • PanesApp           @main app; one full-screen window showing Panes.
//  • PanesModel         State shared with PanesViewController (lock state, loading, settings).
//  • PanesRootView      Panes edge to edge, a tiny settings tab at the top centre, an unlock
//                       button and status banners while the cursor is locked.
//  • PanesSettingsView  Mouse sensitivity, Invert Y, Force Lock, server address.
//

import SwiftUI

// MARK: - App

@main
struct PanesApp: App {
    @StateObject private var model = PanesModel()

    var body: some Scene {
        WindowGroup {
            PanesRootView(model: model)
        }
    }
}

// MARK: - On-screen game keys

enum GameKeysMode: String, CaseIterable, Identifiable {
    case off, whileLocked, always
    var id: String { rawValue }
    var name: String {
        switch self {
        case .off: return "Off"
        case .whileLocked: return "While Cursor Is Locked"
        case .always: return "Always"
        }
    }
}

struct GameKey: Identifiable {
    let label: String
    let hid: Int        // USB HID usage code
    var width: CGFloat = 1
    var id: Int { hid }
}

/// The left half of a keyboard, for the hand that isn't on the mouse.
enum GameKeyLayout {
    static let rows: [[GameKey]] = [
        [GameKey(label: "1", hid: 0x1E), GameKey(label: "2", hid: 0x1F), GameKey(label: "3", hid: 0x20), GameKey(label: "Tab", hid: 0x2B)],
        [GameKey(label: "Q", hid: 0x14), GameKey(label: "W", hid: 0x1A), GameKey(label: "E", hid: 0x08), GameKey(label: "R", hid: 0x15)],
        [GameKey(label: "A", hid: 0x04), GameKey(label: "S", hid: 0x16), GameKey(label: "D", hid: 0x07), GameKey(label: "F", hid: 0x09)],
        [GameKey(label: "⇧", hid: 0xE1), GameKey(label: "Ctrl", hid: 0xE0), GameKey(label: "Space", hid: 0x2C, width: 2)],
    ]
}

// MARK: - Model

@MainActor
final class PanesModel: ObservableObject {

    static let defaultServer = "infoforscholars.com"

    // Page state — written by PanesViewController.
    @Published var isLoading = false
    @Published var progress: Double = 0
    @Published var loadError: String?
    @Published var showSettings = false

    // Cursor lock state — only PanesViewController changes isPointerLocked.
    @Published var isPointerLocked = false
    @Published var systemLockEngaged = false
    @Published var showLockHint = false
    @Published var showSoftLockWarning = false
    @Published var mouseConnected = false
    @Published var keyboardConnected = false

    // Key monitor (Settings → Show Key Monitor): where hardware keys get to.
    @Published var showKeyMonitor = false
    @Published var keyMonitorApp = "app: no keys yet"
    @Published var keyMonitorPage = "page: no keys yet"
    @Published var keyMonitorFrame = "-"

    // Persisted settings.
    @Published var sensitivity: Double { didSet { defaults.set(sensitivity, forKey: Keys.sensitivity) } }
    @Published var invertY: Bool { didSet { defaults.set(invertY, forKey: Keys.invertY) } }
    @Published var invertScroll: Bool { didSet { defaults.set(invertScroll, forKey: Keys.invertScroll) } }
    @Published var server: String { didSet { defaults.set(server, forKey: Keys.server) } }
    @Published var keyboardFix: Bool { didSet { defaults.set(keyboardFix, forKey: Keys.keyboardFix) } }
    @Published var gameKeysMode: GameKeysMode { didSet { defaults.set(gameKeysMode.rawValue, forKey: Keys.gameKeysMode) } }
    @Published var gameKeysOnRight: Bool { didSet { defaults.set(gameKeysOnRight, forKey: Keys.gameKeysOnRight) } }
    private var heldVirtualKeys = Set<Int>()

    weak var controller: PanesViewController?

    private let defaults = UserDefaults.standard
    private var hintToken = 0
    private var warningToken = 0

    private enum Keys {
        static let sensitivity = "panes.sensitivity", invertY = "panes.invertY"
        static let invertScroll = "panes.invertScroll", server = "panes.server"
        static let keyboardFix = "panes.keyboardFix"
        static let gameKeysMode = "panes.gameKeysMode", gameKeysOnRight = "panes.gameKeysOnRight"
    }

    init() {
        let d = UserDefaults.standard
        sensitivity = d.object(forKey: Keys.sensitivity) as? Double ?? 1.0
        invertY = d.object(forKey: Keys.invertY) as? Bool ?? false
        invertScroll = d.object(forKey: Keys.invertScroll) as? Bool ?? false
        server = d.string(forKey: Keys.server) ?? Self.defaultServer
        keyboardFix = d.object(forKey: Keys.keyboardFix) as? Bool ?? true
        gameKeysMode = GameKeysMode(rawValue: d.string(forKey: Keys.gameKeysMode) ?? "") ?? .whileLocked
        gameKeysOnRight = d.object(forKey: Keys.gameKeysOnRight) as? Bool ?? false
    }

    /// https://<server>/panes/ — the server's Panes start page. A full URL is used as-is.
    var panesURL: URL? {
        var s = server.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.isEmpty { s = Self.defaultServer }
        if s.contains("://") { return URL(string: s) }
        while s.hasSuffix("/") { s.removeLast() }
        guard !s.contains(" "), let url = URL(string: "https://\(s)/panes/"), url.host != nil else { return nil }
        return url
    }

    // MARK: On-screen game keys

    var showGameKeys: Bool {
        gameKeysMode == .always || (gameKeysMode == .whileLocked && isPointerLocked)
    }

    func virtualKey(_ code: Int, down: Bool) {
        if down { guard heldVirtualKeys.insert(code).inserted else { return } }
        else { guard heldVirtualKeys.remove(code) != nil else { return } }
        controller?.sendVirtualKey(code, pressed: down)
    }

    /// Lets go of every on-screen key (when the pad disappears mid-press).
    func releaseVirtualKeys() {
        for code in heldVirtualKeys { controller?.sendVirtualKey(code, pressed: false) }
        heldVirtualKeys.removeAll()
    }

    // MARK: Commands

    func reload() { controller?.reload() }
    func reconnect() { controller?.loadPanes() }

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

struct PanesRootView: View {
    @ObservedObject var model: PanesModel

    var body: some View {
        ZStack {
            Color(red: 0.106, green: 0.106, blue: 0.106).ignoresSafeArea()

            PanesWebView(model: model)
                .ignoresSafeArea()

            if let error = model.loadError {
                LoadErrorView(message: error, model: model)
            }

            if model.showKeyMonitor {
                KeyMonitor(model: model)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
                    .padding(12)
                    .allowsHitTesting(false)
            }
        }
        .overlay(alignment: .top) {
            VStack(spacing: 8) {
                if !model.isPointerLocked {
                    SettingsTab(model: model)
                }
                StatusBanners(model: model)
            }
        }
        .overlay(alignment: model.gameKeysOnRight ? .bottomTrailing : .bottomLeading) {
            if model.showGameKeys {
                GameKeysPad(model: model)
                    .padding(model.gameKeysOnRight ? .trailing : .leading, 18)
                    .padding(.bottom, 18)
                    .transition(.opacity)
            }
        }
        .overlay(alignment: .topTrailing) {
            if model.isPointerLocked {
                EmergencyUnlockButton { model.unlock() }
                    .padding(14)
                    .transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 0.2), value: model.isPointerLocked)
        .statusBarHidden(true)
        .persistentSystemOverlays(model.isPointerLocked ? .hidden : .automatic)
        .defersSystemGestures(on: model.isPointerLocked ? .all : [])
    }
}

/// Small pull-tab at the top centre (out of the way of Panes' window buttons) that opens
/// the native settings. ⌘, opens them too.
struct SettingsTab: View {
    @ObservedObject var model: PanesModel

    var body: some View {
        Button { model.showSettings = true } label: {
            Image(systemName: "chevron.compact.down")
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(.white.opacity(0.8))
                .frame(width: 54, height: 22)
                .background(.black.opacity(0.35), in: Capsule())
                .contentShape(Rectangle().inset(by: -10))
        }
        .buttonStyle(.plain)
        .hoverEffect(.highlight)
        .accessibilityLabel("Panes settings")
        .popover(isPresented: $model.showSettings, arrowEdge: .top) {
            PanesSettingsView(model: model)
        }
        .onChange(of: model.showSettings) { _, shown in
            if !shown { model.controller?.focusWebContent() } // give the keyboard back to Panes
        }
    }
}

struct LoadErrorView: View {
    let message: String
    @ObservedObject var model: PanesModel

    var body: some View {
        VStack(spacing: 14) {
            Image(systemName: "wifi.exclamationmark").font(.system(size: 40)).foregroundStyle(.secondary)
            Text("Panes couldn't load").font(.title3.weight(.semibold))
            Text(message).font(.callout).foregroundStyle(.secondary).multilineTextAlignment(.center)
            HStack(spacing: 12) {
                Button("Try Again") { model.reconnect() }.buttonStyle(.borderedProminent)
                Button("Server…") { model.showSettings = true }.buttonStyle(.bordered)
            }
        }
        .padding(28)
        .frame(maxWidth: 420)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .environment(\.colorScheme, .dark)
    }
}

// MARK: - Overlays

/// Touch keys you can hold, several at once (W + Shift + Space), pressed straight into the game.
struct GameKeysPad: View {
    @ObservedObject var model: PanesModel
    private let unit: CGFloat = 58
    private let gap: CGFloat = 8

    var body: some View {
        VStack(alignment: .leading, spacing: gap) {
            ForEach(GameKeyLayout.rows.indices, id: \.self) { row in
                HStack(spacing: gap) {
                    ForEach(GameKeyLayout.rows[row]) { key in
                        GameKeyButton(key: key, model: model,
                                      size: CGSize(width: unit * key.width + gap * (key.width - 1), height: unit))
                    }
                }
            }
        }
        .padding(10)
        .background(.black.opacity(0.18), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .onDisappear { model.releaseVirtualKeys() }
    }
}

struct GameKeyButton: View {
    let key: GameKey
    @ObservedObject var model: PanesModel
    let size: CGSize
    @State private var pressed = false

    var body: some View {
        Text(key.label)
            .font(.system(size: key.label.count > 1 ? 15 : 20, weight: .semibold, design: .rounded))
            .foregroundStyle(.white)
            .frame(width: size.width, height: size.height)
            .background(RoundedRectangle(cornerRadius: 12, style: .continuous)
                .fill(pressed ? Color.white.opacity(0.5) : Color.black.opacity(0.4)))
            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous)
                .stroke(Color.white.opacity(pressed ? 0.9 : 0.35), lineWidth: 1))
            .scaleEffect(pressed ? 0.94 : 1)
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { _ in
                        if !pressed { pressed = true; model.virtualKey(key.hid, down: true) }
                    }
                    .onEnded { _ in
                        pressed = false
                        model.virtualKey(key.hid, down: false)
                    }
            )
            .sensoryFeedback(.impact(weight: .light), trigger: pressed) { _, now in now }
            .accessibilityLabel(key.label == "⇧" ? "Shift" : key.label)
    }
}

struct KeyMonitor: View {
    @ObservedObject var model: PanesModel

    var body: some View {
        Text("\(model.keyMonitorApp)\n\(model.keyMonitorPage)\nkeys go to: \(model.keyMonitorFrame)")
            .font(.system(size: 12, design: .monospaced))
            .foregroundStyle(.green)
            .padding(8)
            .background(.black.opacity(0.75), in: RoundedRectangle(cornerRadius: 8))
    }
}

struct StatusBanners: View {
    @ObservedObject var model: PanesModel

    var body: some View {
        VStack(spacing: 8) {
            if model.isPointerLocked && model.showLockHint {
                Banner(icon: "scope", text: "Cursor locked — press Esc or ⌘⇧L to release")
            }
            if model.isPointerLocked && model.showSoftLockWarning {
                Banner(icon: "exclamationmark.triangle.fill",
                       text: "iPadOS didn't lock the system cursor. Mouse look still works, but the cursor stays loose.",
                       tint: .orange)
            }
        }
        .padding(.top, model.isPointerLocked ? 18 : 0)
        .padding(.horizontal, 20)
        .animation(.easeInOut(duration: 0.2), value: model.showLockHint)
        .animation(.easeInOut(duration: 0.2), value: model.showSoftLockWarning)
        .allowsHitTesting(false)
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

// MARK: - Settings popover

struct PanesSettingsView: View {
    @ObservedObject var model: PanesModel
    @Environment(\.dismiss) private var dismiss
    @State private var serverDraft = ""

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
                    Text("Games lock the cursor when you click into them. Esc, ⌘⇧L or the on-screen unlock button releases it.")
                }

                Section {
                    Toggle("Hardware Keyboard Fix", isOn: $model.keyboardFix)
                    Toggle("Show Key Monitor", isOn: $model.showKeyMonitor)
                } header: {
                    Text("Keyboard")
                } footer: {
                    Text("Types your hardware keyboard into Panes when iPadOS doesn't pass it to the page (this happens inside Swift Playgrounds). Click a text box or game first. Paste (⌘V) isn't supported this way.")
                }

                Section {
                    Picker("Show", selection: $model.gameKeysMode) {
                        ForEach(GameKeysMode.allCases) { Text($0.name).tag($0) }
                    }
                    Toggle("Put Keys on the Right", isOn: $model.gameKeysOnRight)
                } header: {
                    Text("On-Screen Game Keys")
                } footer: {
                    Text("Touch keys for games (WASD, Space, Shift, Ctrl, Q E R F, 1 2 3, Tab). Hold several at once. Swift Playgrounds doesn't pass a hardware keyboard to apps, so use these in games and the on-screen keyboard for typing.")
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
                    TextField(PanesModel.defaultServer, text: $serverDraft)
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .submitLabel(.go)
                        .onSubmit(connect)
                    Button("Connect", action: connect)
                    Button("Reload Panes") { dismiss(); model.reload() }
                } header: {
                    Text("Server")
                } footer: {
                    Text("Any domain pointed at the Panes server works. Leave it blank for \(PanesModel.defaultServer).")
                }
            }
            .navigationTitle("Panes")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .onAppear { serverDraft = model.server == PanesModel.defaultServer ? "" : model.server }
        .frame(minWidth: 360, idealWidth: 400, minHeight: 560, idealHeight: 640)
    }

    private func connect() {
        let trimmed = serverDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        model.server = trimmed.isEmpty ? PanesModel.defaultServer : trimmed
        dismiss()
        model.reconnect()
    }
}
