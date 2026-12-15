import Foundation
import Observation
import SwiftUI
import LmtProtocol
#if canImport(Security)
import Security
#endif
#if canImport(UIKit)
import UIKit
#endif

/// Persisted pairing record for the paired computer.
public struct PairingRecord: Codable, Equatable, Sendable {
    public let host: String
    public let name: String
    public let serverId: String
    public let fingerprint: String?
}

public enum PairOutcome: Equatable, Sendable {
    case success
    case failed(String)
}

public enum AppTab: Hashable {
    case home
    case meetings
    case settings
}

public let textScales: [CGFloat] = [0.85, 1.0, 1.2, 1.45]
public let textScaleNames: [String] = ["small", "normal", "large", "extra large"]

/// Transport guess from host string, matching Android `HomeScreen.kt`.
public func transportLabel(for host: String) -> String {
    let h = host.split(separator: ":").first.map(String.init) ?? host
    if h == "127.0.0.1" || h.lowercased() == "localhost" { return "USB" }
    if h.hasPrefix("100.") || h.hasSuffix(".ts.net") { return "Tailscale" }
    return "Wi-Fi"
}

public func computerLabel(name: String, host: String) -> String {
    let transport = transportLabel(for: host)
    let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
    if trimmed.isEmpty { return "\(host) · \(transport)" }
    if trimmed.localizedCaseInsensitiveContains(transport) { return trimmed }
    return "\(trimmed) · \(transport)"
}

@MainActor
@Observable
public final class AppModel {
    public var pairing: PairingRecord?
    public var sessionState: SessionState = SessionState()
    public var authLost: Bool = false
    public var certMismatch: Bool = false
    public var uiNotice: String = ""

    public var sessions: [SessionSummary] = []
    public var sessionsLoading: Bool = false
    public var sessionsError: String = ""

    public var selectedTab: AppTab = .home
    public var showLiveSheet: Bool = false
    public var showPairSheet: Bool = false
    public var pendingDeepLink: PairLink?

    public var textScaleIndex: Int {
        didSet { UserDefaults.standard.set(textScaleIndex, forKey: "lmt.textScaleIndex") }
    }
    public var showFurigana: Bool {
        didSet { UserDefaults.standard.set(showFurigana, forKey: "lmt.showFurigana") }
    }
    public var showRomaji: Bool {
        didSet { UserDefaults.standard.set(showRomaji, forKey: "lmt.showRomaji") }
    }

    private let api = LmtApiClient()
    private let liveActivity = LiveActivityController()
    private var client: CaptionClient?
    private var stateTask: Task<Void, Never>?
    private var ambientTask: Task<Void, Never>?

    public var status: HomeStatus {
        homeStatus(
            paired: pairing != nil,
            authLost: authLost,
            state: sessionState,
            certMismatch: certMismatch
        )
    }

    public var lastMeeting: SessionSummary? {
        sessions.first
    }

    public init() {
        let savedScale = UserDefaults.standard.object(forKey: "lmt.textScaleIndex") == nil
            ? 1
            : UserDefaults.standard.integer(forKey: "lmt.textScaleIndex")
        self.textScaleIndex = min(max(savedScale, 0), textScales.count - 1)
        if UserDefaults.standard.object(forKey: "lmt.showFurigana") == nil {
            self.showFurigana = true
        } else {
            self.showFurigana = UserDefaults.standard.bool(forKey: "lmt.showFurigana")
        }
        if UserDefaults.standard.object(forKey: "lmt.showRomaji") == nil {
            self.showRomaji = true
        } else {
            self.showRomaji = UserDefaults.standard.bool(forKey: "lmt.showRomaji")
        }
        self.pairing = Self.loadPairing()
        if pairing != nil {
            reconnect()
        }
    }

    public func handleIncomingURL(_ url: URL) {
        if let link = PairLink.parse(url.absoluteString) {
            pendingDeepLink = link
            showPairSheet = true
        }
    }

    public func reconnect() {
        disconnect()
        guard let pairing else { return }
        authLost = false
        certMismatch = false
        let token = Self.loadToken()
        let scheme = pairing.fingerprint != nil ? "wss" : "ws"
        guard let wsURL = URL(string: "\(scheme)://\(normalizeHost(pairing.host))/ws") else {
            uiNotice = "Saved host address is invalid."
            return
        }

        let newClient = CaptionClient(url: wsURL, token: token, fingerprint: pairing.fingerprint)
        client = newClient

        stateTask = Task { [weak self] in
            for await next in newClient.states {
                guard let self else { return }
                self.sessionState = next
                if next.connection == .unauthorized { self.authLost = true }
                if next.connection == .certMismatch { self.certMismatch = true }
            }
        }

        ambientTask = Task { [weak self] in
            for await amb in newClient.ambient {
                guard let self else { return }
                let computer = self.pairing?.name ?? self.pairing?.host ?? "Computer"
                self.liveActivity.handle(
                    ambient: amb,
                    computerName: computer,
                    sessionTitle: self.sessionState.title
                )
            }
        }

        newClient.connect()
        Task { await refreshSessions() }
    }

    public func disconnect() {
        stateTask?.cancel()
        stateTask = nil
        ambientTask?.cancel()
        ambientTask = nil
        client?.disconnect()
        client = nil
    }

    public func startRecording() {
        uiNotice = ""
        let lang = sessionState.language.isEmpty ? "mix" : sessionState.language
        if client?.startRecording(language: lang) == true {
            showLiveSheet = true
            return
        }
        guard let pairing else { return }
        Task {
            let res = await api.control(host: pairing.host, token: Self.loadToken(), start: true, fingerprint: pairing.fingerprint)
            handleControlResult(res, starting: true)
        }
    }

    public func stopRecording() {
        if client?.stopRecording() == true {
            return
        }
        guard let pairing else { return }
        Task {
            let res = await api.control(host: pairing.host, token: Self.loadToken(), start: false, fingerprint: pairing.fingerprint)
            handleControlResult(res, starting: false)
        }
    }

    private func handleControlResult(_ res: ApiResult<Bool>, starting: Bool) {
        switch res {
        case .ok:
            if starting { showLiveSheet = true }
        case .unauthorized:
            authLost = true
        case .certMismatch:
            certMismatch = true
        case let .failed(msg, _):
            uiNotice = starting ? "Start failed: \(msg)" : msg
        }
    }

    public func probe(host: String) async -> ProbeResult {
        await probeFingerprint(host: host)
    }

    public func pair(host: String, code: String, serverId: String?, fingerprint: String?) async -> PairOutcome {
        let deviceName = Self.deviceDisplayName()
        let result = await api.pair(host: host, code: code, device: deviceName, fingerprint: fingerprint)
        switch result {
        case let .ok(paired):
            let record = PairingRecord(
                host: normalizeHost(host),
                name: paired.name.isEmpty ? normalizeHost(host) : paired.name,
                serverId: paired.serverId.isEmpty ? (serverId ?? "") : paired.serverId,
                fingerprint: fingerprint
            )
            Self.savePairing(record, token: paired.token)
            self.pairing = record
            self.pendingDeepLink = nil
            self.showPairSheet = false
            self.reconnect()
            return .success
        case .unauthorized:
            return .failed("The computer refused the pairing code.")
        case .certMismatch:
            return .failed("The computer's security certificate did not match the expected fingerprint.")
        case let .failed(msg, _):
            return .failed(msg)
        }
    }

    public func unpair() {
        disconnect()
        liveActivity.endAll()
        Self.clearPairing()
        pairing = nil
        sessionState = SessionState()
        sessions = []
        authLost = false
        certMismatch = false
        uiNotice = ""
    }

    public func refreshSessions() async {
        guard let pairing else { return }
        sessionsLoading = true
        sessionsError = ""
        defer { sessionsLoading = false }
        let res = await api.sessions(host: pairing.host, token: Self.loadToken(), limit: 50, fingerprint: pairing.fingerprint)
        switch res {
        case let .ok(list):
            sessions = list
        case .unauthorized:
            authLost = true
        case .certMismatch:
            certMismatch = true
        case let .failed(msg, _):
            sessionsError = msg
        }
    }

    public func fetchSession(id: String) async -> ApiResult<SessionSnapshot> {
        guard let pairing else { return .failed("Not paired") }
        return await api.session(host: pairing.host, token: Self.loadToken(), id: id, fingerprint: pairing.fingerprint)
    }

    public func exportSession(id: String, format: String) async -> ApiResult<String> {
        guard let pairing else { return .failed("Not paired") }
        return await api.export(host: pairing.host, token: Self.loadToken(), id: id, fmt: format, fingerprint: pairing.fingerprint)
    }

    // MARK: - Persistence (metadata in UserDefaults, bearer token in Keychain)

    private static let pairingKey = "lmt.pairing.v1"
    private static let keychainService = "com.lmt.viewer.token"
    private static let keychainAccount = "device_token"

    private static func loadPairing() -> PairingRecord? {
        guard let data = UserDefaults.standard.data(forKey: pairingKey) else { return nil }
        return try? JSONDecoder().decode(PairingRecord.self, from: data)
    }

    private static func savePairing(_ record: PairingRecord, token: String) {
        if let data = try? JSONEncoder().encode(record) {
            UserDefaults.standard.set(data, forKey: pairingKey)
        }
        saveToken(token)
    }

    private static func clearPairing() {
        UserDefaults.standard.removeObject(forKey: pairingKey)
        deleteToken()
    }

    private static func saveToken(_ token: String) {
        #if canImport(Security)
        let data = Data(token.utf8)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: keychainService,
            kSecAttrAccount as String: keychainAccount,
        ]
        SecItemDelete(query as CFDictionary)
        var attrs = query
        attrs[kSecValueData as String] = data
        attrs[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(attrs as CFDictionary, nil)
        #endif
    }

    private static func loadToken() -> String? {
        #if canImport(Security)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: keychainService,
            kSecAttrAccount as String: keychainAccount,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data
        else { return nil }
        return String(data: data, encoding: .utf8)
        #else
        return nil
        #endif
    }

    private static func deleteToken() {
        #if canImport(Security)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: keychainService,
            kSecAttrAccount as String: keychainAccount,
        ]
        SecItemDelete(query as CFDictionary)
        #endif
    }

    private static func deviceDisplayName() -> String {
        #if os(iOS)
        return UIDevice.current.name
        #else
        return Host.current().localizedName ?? "iPhone"
        #endif
    }
}
