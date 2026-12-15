import Foundation

public enum ConnectionState: String, Equatable, Sendable {
    case connecting
    case connected
    case disconnected
    case unauthorized
    case certMismatch
}

/// A run of consecutive segments from one speaker, close enough in time to read as one paragraph.
public struct Paragraph: Equatable, Identifiable, Sendable {
    public let speaker: String
    public let channel: String
    public let segments: [Segment]

    public var id: String {
        segments.first.map { "\($0.id)" } ?? "\(speaker)-\(channel)"
    }

    public init(speaker: String, channel: String, segments: [Segment]) {
        self.speaker = speaker
        self.channel = channel
        self.segments = segments
    }
}

/// Client-side state for one live backend session, matching Android's `SessionState.kt`.
public struct SessionState: Equatable, Sendable {
    public var connection: ConnectionState
    public var protocolTooNew: Bool
    public var engineStatus: String
    /// `en-US`, `ja-JP`, `auto` or `mix`, as the engine reports it.
    public var language: String
    public var recording: Bool
    public var title: String
    public var segments: [Segment]
    public var names: [String: String]
    /// Words still being spoken, by channel (`"sys"`, `"mic"`). Replaced, never appended.
    public var partial: [String: String]
    public var lag: Double
    /// Loudness `0...1` of microphone and system audio (~5 Hz while recording).
    public var micLevel: Double
    public var sysLevel: Double
    public var elapsed: Double
    public var notice: String
    public var noticeIsError: Bool

    public init(
        connection: ConnectionState = .connecting,
        protocolTooNew: Bool = false,
        engineStatus: String = "",
        language: String = "",
        recording: Bool = false,
        title: String = "",
        segments: [Segment] = [],
        names: [String: String] = [:],
        partial: [String: String] = [:],
        lag: Double = 0.0,
        micLevel: Double = 0.0,
        sysLevel: Double = 0.0,
        elapsed: Double = 0.0,
        notice: String = "",
        noticeIsError: Bool = false
    ) {
        self.connection = connection
        self.protocolTooNew = protocolTooNew
        self.engineStatus = engineStatus
        self.language = language
        self.recording = recording
        self.title = title
        self.segments = segments
        self.names = names
        self.partial = partial
        self.lag = lag
        self.micLevel = micLevel
        self.sysLevel = sysLevel
        self.elapsed = elapsed
        self.notice = notice
        self.noticeIsError = noticeIsError
    }

    public func speakerName(_ key: String) -> String {
        if let mapped = names[key], !mapped.isEmpty {
            return mapped
        }
        switch key {
        case "you": return "You"
        case "others": return "Others"
        default: return key
        }
    }

    /// Joins consecutive segments of the same speaker when `start - previous.end <= maxGap`.
    public func paragraphs(maxGap: Double = 2.0) -> [Paragraph] {
        var out: [Paragraph] = []
        for seg in segments {
            if let last = out.last,
               last.speaker == seg.speaker,
               let prevEnd = last.segments.last?.end,
               seg.start - prevEnd <= maxGap
            {
                out[out.count - 1] = Paragraph(
                    speaker: last.speaker,
                    channel: last.channel,
                    segments: last.segments + [seg]
                )
            } else {
                out.append(Paragraph(speaker: seg.speaker, channel: seg.channel, segments: [seg]))
            }
        }
        return out
    }

    /// Pure reducer: the whole client-side meaning of the protocol lives here.
    public func reducing(_ message: ServerMessage) -> SessionState {
        var next = self
        switch message {
        case let .state(protocolVersion, engine, isRecording, session):
            if protocolVersion > supportedProtocolVersion {
                next.protocolTooNew = true
                return next
            }
            next.protocolTooNew = false
            next.engineStatus = engine.status
            next.language = engine.language
            next.recording = isRecording
            next.title = session?.title ?? ""
            next.segments = session?.segments ?? []
            next.names = Self.mergeNames(session?.names, session?.speakers)
            if !isRecording {
                next.partial = [:]
            }
            if !engine.error.isEmpty {
                next.notice = engine.error
                next.noticeIsError = true
            }
            return next

        case let .recording(isRecording, session):
            next.recording = isRecording
            next.partial = [:]
            if let session {
                next.segments = session.segments
                next.title = session.title
                next.names = Self.mergeNames(session.names, session.speakers)
            }
            if isRecording {
                next.elapsed = 0.0
            }
            next.notice = ""
            next.noticeIsError = false
            return next

        case let .partial(channel, text):
            if text.isEmpty {
                next.partial.removeValue(forKey: channel)
            } else {
                next.partial[channel] = text
            }
            return next

        case let .final(incomingSegments, speakers):
            var known = Set(next.segments.map(\.id))
            for seg in incomingSegments where known.insert(seg.id).inserted {
                next.segments.append(seg)
            }
            for sp in speakers {
                next.names[sp.key] = sp.name
            }
            return next

        case let .speakers(speakers):
            for sp in speakers {
                next.names[sp.key] = sp.name
            }
            return next

        case let .title(newTitle):
            next.title = newTitle
            return next

        case let .levels(mic, sys, lag, elapsed):
            next.lag = lag
            next.elapsed = elapsed
            next.micLevel = min(max(mic, 0.0), 1.0)
            next.sysLevel = min(max(sys, 0.0), 1.0)
            return next

        case let .warn(msg):
            next.notice = msg
            next.noticeIsError = false
            return next

        case let .error(msg):
            next.notice = msg
            next.noticeIsError = true
            return next

        case .ambient, .gpu, .unknown:
            return next
        }
    }

    private static func mergeNames(_ names: [String: String]?, _ speakers: [Speaker]?) -> [String: String] {
        var out = names ?? [:]
        for sp in speakers ?? [] {
            out[sp.key] = sp.name
        }
        return out
    }
}

// MARK: - HomeStatus & labels

/// What the home screen has to tell the user right now. One value, so every state has one explanation.
public enum HomeStatus: String, Equatable, Sendable {
    case notPaired
    case authLost
    case certMismatch
    case connecting
    case unreachable
    case tooNew
    case engineLoading
    case engineOff
    case engineError
    case ready
    case recording
}

public func homeStatus(
    paired: Bool,
    authLost: Bool,
    state: SessionState,
    certMismatch: Bool = false
) -> HomeStatus {
    if !paired { return .notPaired }
    if certMismatch || state.connection == .certMismatch { return .certMismatch }
    if authLost || state.connection == .unauthorized { return .authLost }
    if state.connection == .connecting { return .connecting }
    if state.connection == .disconnected { return .unreachable }
    if state.protocolTooNew { return .tooNew }
    if state.recording { return .recording }
    switch state.engineStatus {
    case "ready": return .ready
    case "error": return .engineError
    case "starting": return .engineLoading
    case "stopped": return .engineOff
    default: return .engineLoading
    }
}

public func languageLabel(_ code: String) -> String {
    switch code {
    case "en-US", "en": return "English"
    case "ja-JP", "ja": return "Japanese"
    case "auto": return "Auto-detect"
    case "mix": return "Indonesian · Japanese · English"
    case "": return ""
    default: return code
    }
}

public func languageShort(_ code: String) -> String {
    switch code {
    case "mix": return "ID · JA · EN"
    case "en-US": return "EN"
    case "ja-JP": return "JA"
    case "auto": return "AUTO"
    default: return String(code.uppercased().prefix(8))
    }
}

public func formatElapsed(_ seconds: Double) -> String {
    let total = max(0, Int(seconds))
    let hours = total / 3600
    let minutes = (total / 60) % 60
    let secs = total % 60
    if hours > 0 {
        return String(format: "%d:%02d:%02d", hours, minutes, secs)
    }
    return String(format: "%02d:%02d", minutes, secs)
}

// MARK: - PairLink & host/code normalization

/// `http://192.168.1.5:8700/` and `192.168.1.5:8700` mean the same thing.
public func normalizeHost(_ value: String) -> String {
    var s = value.trimmingCharacters(in: .whitespacesAndNewlines)
    for prefix in ["wss://", "ws://", "https://", "http://"] {
        if s.lowercased().hasPrefix(prefix) {
            s = String(s.dropFirst(prefix.count))
            break
        }
    }
    while s.hasSuffix("/") {
        s.removeLast()
    }
    return s
}

/// Codes are shown as `XXXX-XXXX`; people type them in any case, with or without dashes or spaces.
public func normalizeCode(_ value: String) -> String {
    let clean = value.uppercased().filter { $0.isLetter || $0.isNumber }
    if clean.count > 4 {
        let idx = clean.index(clean.startIndex, offsetBy: 4)
        return "\(clean[..<idx])-\(clean[idx...])"
    }
    return clean
}

/// What a QR code (or `lmt://pair?...` link) tells the phone about the computer.
public struct PairLink: Equatable, Hashable, Sendable {
    public let host: String
    public let code: String
    public let serverId: String?
    public let fingerprint: String?

    public init(host: String, code: String, serverId: String? = nil, fingerprint: String? = nil) {
        self.host = host
        self.code = code
        self.serverId = serverId
        self.fingerprint = fingerprint
    }

    /// Parses an `lmt://pair?...` URI. Fails closed (`nil`) if `fp` is present but not a valid 64-hex SHA-256.
    public static func parse(_ text: String) -> PairLink? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let components = URLComponents(string: trimmed),
              components.scheme?.lowercased() == "lmt",
              components.host?.lowercased() == "pair",
              let items = components.queryItems
        else {
            return nil
        }

        var params: [String: String] = [:]
        for item in items {
            if let value = item.value {
                params[item.name] = value
            }
        }

        guard let rawHost = params["host"] else { return nil }
        let host = normalizeHost(rawHost)
        guard !host.isEmpty else { return nil }

        guard let rawCode = params["code"] else { return nil }
        let code = normalizeCode(rawCode)
        guard !code.isEmpty else { return nil }

        let rawFp = params["fp"]?.trimmingCharacters(in: .whitespacesAndNewlines)
        let fingerprint: String?
        if let rawFp, !rawFp.isEmpty {
            guard let valid = normalizeFingerprint(rawFp) else {
                // Fail closed: never silently downgrade a malformed fp to plain HTTP.
                return nil
            }
            fingerprint = valid
        } else {
            fingerprint = nil
        }

        let serverId = params["id"]?.trimmingCharacters(in: .whitespacesAndNewlines)
        return PairLink(
            host: host,
            code: code,
            serverId: (serverId?.isEmpty == false) ? serverId : nil,
            fingerprint: fingerprint
        )
    }
}
