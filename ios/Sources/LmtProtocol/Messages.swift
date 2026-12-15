import Foundation

/// Highest protocol major version this client understands (`docs/protocol.md`).
public let supportedProtocolVersion = 1

/// A single finalized transcript segment from the backend.
public struct Segment: Codable, Equatable, Hashable, Identifiable, Sendable {
    public let id: Int
    public let channel: String
    public let speaker: String
    public let text: String
    public let start: Double
    public let end: Double
    public let romaji: String
    public let lang: String
    /// Pairs of `[surface, furigana]`. Empty unless the text contains kanji.
    public let ruby: [[String]]

    public init(
        id: Int,
        channel: String,
        speaker: String,
        text: String,
        start: Double,
        end: Double,
        romaji: String = "",
        lang: String = "",
        ruby: [[String]] = []
    ) {
        self.id = id
        self.channel = channel
        self.speaker = speaker
        self.text = text
        self.start = start
        self.end = end
        self.romaji = romaji
        self.lang = lang
        self.ruby = ruby
    }

    private enum CodingKeys: String, CodingKey {
        case id, channel, speaker, text, start, end, romaji, lang, ruby
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(Int.self, forKey: .id)
        channel = try c.decode(String.self, forKey: .channel)
        speaker = try c.decode(String.self, forKey: .speaker)
        text = try c.decode(String.self, forKey: .text)
        start = try c.decode(Double.self, forKey: .start)
        end = try c.decode(Double.self, forKey: .end)
        romaji = (try? c.decodeIfPresent(String.self, forKey: .romaji)) ?? ""
        lang = (try? c.decodeIfPresent(String.self, forKey: .lang)) ?? ""
        ruby = (try? c.decodeIfPresent([[String]].self, forKey: .ruby)) ?? []
    }
}

public struct Speaker: Codable, Equatable, Hashable, Identifiable, Sendable {
    public var id: String { key }
    public let key: String
    public let name: String
    public let words: Int
    public let share: Double

    public init(key: String, name: String, words: Int = 0, share: Double = 0.0) {
        self.key = key
        self.name = name
        self.words = words
        self.share = share
    }

    private enum CodingKeys: String, CodingKey {
        case key, name, words, share
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        key = try c.decode(String.self, forKey: .key)
        name = try c.decode(String.self, forKey: .name)
        words = (try? c.decodeIfPresent(Int.self, forKey: .words)) ?? 0
        share = (try? c.decodeIfPresent(Double.self, forKey: .share)) ?? 0.0
    }
}

public struct SessionSnapshot: Codable, Equatable, Sendable {
    public let sessionId: String
    public let title: String
    public let segments: [Segment]
    public let names: [String: String]
    public let speakers: [Speaker]

    public init(
        sessionId: String,
        title: String = "",
        segments: [Segment] = [],
        names: [String: String] = [:],
        speakers: [Speaker] = []
    ) {
        self.sessionId = sessionId
        self.title = title
        self.segments = segments
        self.names = names
        self.speakers = speakers
    }

    private enum CodingKeys: String, CodingKey {
        case sessionId = "session_id"
        case title, segments, names, speakers
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        sessionId = try c.decode(String.self, forKey: .sessionId)
        title = (try? c.decodeIfPresent(String.self, forKey: .title)) ?? ""
        segments = (try? c.decodeIfPresent([Segment].self, forKey: .segments)) ?? []
        names = (try? c.decodeIfPresent([String: String].self, forKey: .names)) ?? [:]
        speakers = (try? c.decodeIfPresent([Speaker].self, forKey: .speakers)) ?? []
    }
}

public struct EngineInfo: Codable, Equatable, Sendable {
    public let status: String
    public let language: String
    public let error: String
    public let detail: String

    public init(status: String = "", language: String = "", error: String = "", detail: String = "") {
        self.status = status
        self.language = language
        self.error = error
        self.detail = detail
    }

    private enum CodingKeys: String, CodingKey {
        case status, language, error, detail
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        status = (try? c.decodeIfPresent(String.self, forKey: .status)) ?? ""
        language = (try? c.decodeIfPresent(String.self, forKey: .language)) ?? ""
        error = (try? c.decodeIfPresent(String.self, forKey: .error)) ?? ""
        detail = (try? c.decodeIfPresent(String.self, forKey: .detail)) ?? ""
    }
}

public struct AmbientLast: Codable, Equatable, Hashable, Sendable {
    public let speaker: String
    public let name: String
    public let text: String
    public let lang: String

    public init(speaker: String = "", name: String = "", text: String = "", lang: String = "") {
        self.speaker = speaker
        self.name = name
        self.text = text
        self.lang = lang
    }

    private enum CodingKeys: String, CodingKey {
        case speaker, name, text, lang
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        speaker = (try? c.decodeIfPresent(String.self, forKey: .speaker)) ?? ""
        name = (try? c.decodeIfPresent(String.self, forKey: .name)) ?? ""
        text = (try? c.decodeIfPresent(String.self, forKey: .text)) ?? ""
        lang = (try? c.decodeIfPresent(String.self, forKey: .lang)) ?? ""
    }
}

public struct GpuInfo: Codable, Equatable, Sendable {
    public let name: String
    public let usedMiB: Int
    public let totalMiB: Int

    public init(name: String = "", usedMiB: Int = 0, totalMiB: Int = 0) {
        self.name = name
        self.usedMiB = usedMiB
        self.totalMiB = totalMiB
    }

    private enum CodingKeys: String, CodingKey {
        case name
        case usedMiB = "used_mib"
        case totalMiB = "total_mib"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = (try? c.decodeIfPresent(String.self, forKey: .name)) ?? ""
        usedMiB = (try? c.decodeIfPresent(Int.self, forKey: .usedMiB)) ?? 0
        totalMiB = (try? c.decodeIfPresent(Int.self, forKey: .totalMiB)) ?? 0
    }
}

/// Throttled ambient payload intended for Live Activities and Dynamic Island.
public struct AmbientMessage: Equatable, Sendable {
    public let seq: Int
    public let recording: Bool
    public let startedAt: Double?
    public let lag: Double
    public let last: AmbientLast?

    public init(seq: Int, recording: Bool, startedAt: Double?, lag: Double, last: AmbientLast?) {
        self.seq = seq
        self.recording = recording
        self.startedAt = startedAt
        self.lag = lag
        self.last = last
    }
}

/// Everything the server can send over `/ws`. Unknown types become `.unknown` and are ignored.
public enum ServerMessage: Equatable, Sendable {
    case state(protocolVersion: Int, engine: EngineInfo, recording: Bool, session: SessionSnapshot?)
    case recording(recording: Bool, session: SessionSnapshot?)
    case partial(channel: String, text: String)
    case final(segments: [Segment], speakers: [Speaker])
    case speakers([Speaker])
    case title(String)
    case levels(mic: Double, sys: Double, lag: Double, elapsed: Double)
    case ambient(AmbientMessage)
    case gpu(GpuInfo?)
    case warn(String)
    case error(String)
    case unknown(String)
}

// MARK: - Tolerant JSON decoding

private struct TypeEnvelope: Decodable {
    let type: String
}

private struct StatePayload: Decodable {
    let `protocol`: Int?
    let engine: EngineInfo?
    let recording: Bool?
    let session: SessionSnapshot?
}

private struct RecordingPayload: Decodable {
    let recording: Bool?
    let session: SessionSnapshot?
}

private struct PartialPayload: Decodable {
    let channel: String?
    let text: String?
}

private struct FinalPayload: Decodable {
    let segments: [Segment]?
    let speakers: [Speaker]?
}

private struct SpeakersPayload: Decodable {
    let speakers: [Speaker]?
}

private struct TitlePayload: Decodable {
    let title: String?
}

private struct LevelsPayload: Decodable {
    let mic: Double?
    let sys: Double?
    let lag: Double?
    let elapsed: Double?
}

private struct AmbientPayload: Decodable {
    let seq: Int?
    let recording: Bool?
    let startedAt: Double?
    let lag: Double?
    let last: AmbientLast?

    private enum CodingKeys: String, CodingKey {
        case seq, recording
        case startedAt = "started_at"
        case lag, last
    }
}

private struct GpuPayload: Decodable {
    let gpu: GpuInfo?
}

private struct NoticePayload: Decodable {
    let message: String?
}

public enum ProtocolParser {
    private static let decoder = JSONDecoder()

    /// Parses one JSON text frame. Returns `nil` for non-object or malformed frames (dropped, never fatal).
    public static func parse(_ text: String) -> ServerMessage? {
        guard let data = text.data(using: .utf8) else { return nil }
        return parse(data)
    }

    public static func parse(_ data: Data) -> ServerMessage? {
        guard let envelope = try? decoder.decode(TypeEnvelope.self, from: data) else {
            return nil
        }

        do {
            switch envelope.type {
            case "state":
                let p = try decoder.decode(StatePayload.self, from: data)
                return .state(
                    protocolVersion: p.protocol ?? 1,
                    engine: p.engine ?? EngineInfo(),
                    recording: p.recording ?? false,
                    session: p.session
                )
            case "recording":
                let p = try decoder.decode(RecordingPayload.self, from: data)
                return .recording(recording: p.recording ?? false, session: p.session)
            case "partial":
                let p = try decoder.decode(PartialPayload.self, from: data)
                return .partial(channel: p.channel ?? "sys", text: p.text ?? "")
            case "final":
                let p = try decoder.decode(FinalPayload.self, from: data)
                return .final(segments: p.segments ?? [], speakers: p.speakers ?? [])
            case "speakers":
                let p = try decoder.decode(SpeakersPayload.self, from: data)
                return .speakers(p.speakers ?? [])
            case "title":
                let p = try decoder.decode(TitlePayload.self, from: data)
                return .title(p.title ?? "")
            case "levels":
                let p = try decoder.decode(LevelsPayload.self, from: data)
                return .levels(
                    mic: p.mic ?? 0.0,
                    sys: p.sys ?? 0.0,
                    lag: p.lag ?? 0.0,
                    elapsed: p.elapsed ?? 0.0
                )
            case "ambient":
                let p = try decoder.decode(AmbientPayload.self, from: data)
                return .ambient(
                    AmbientMessage(
                        seq: p.seq ?? 0,
                        recording: p.recording ?? false,
                        startedAt: p.startedAt,
                        lag: p.lag ?? 0.0,
                        last: p.last
                    )
                )
            case "gpu":
                let p = try decoder.decode(GpuPayload.self, from: data)
                return .gpu(p.gpu)
            case "warn":
                let p = try decoder.decode(NoticePayload.self, from: data)
                return .warn(p.message ?? "")
            case "error":
                let p = try decoder.decode(NoticePayload.self, from: data)
                return .error(p.message ?? "")
            default:
                return .unknown(envelope.type)
            }
        } catch {
            return nil
        }
    }
}

/// Client-to-server JSON command builders (`docs/protocol.md`).
public enum Commands {
    public static func start(mic: String? = nil, sys: String? = nil, language: String, title: String = "") -> String {
        encodeObject([
            "type": "start",
            "mic": mic ?? "",
            "sys": sys ?? "",
            "language": language,
            "title": title,
        ])
    }

    public static func stop() -> String {
        encodeObject(["type": "stop"])
    }

    public static func title(_ title: String) -> String {
        encodeObject(["type": "title", "title": title])
    }

    public static func rename(key: String, name: String) -> String {
        encodeObject(["type": "rename", "key": key, "name": name])
    }

    private static func encodeObject(_ dict: [String: String]) -> String {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        guard let data = try? encoder.encode(dict),
              let str = String(data: data, encoding: .utf8)
        else {
            return "{\"type\":\"stop\"}"
        }
        return str
    }
}

// MARK: - HTTP API DTOs

public struct PingResponse: Codable, Equatable, Sendable {
    public let ok: Bool
    public let serverId: String
    public let name: String
    public let `protocol`: Int
    public let fingerprint: String

    private enum CodingKeys: String, CodingKey {
        case ok
        case serverId = "server_id"
        case name
        case `protocol`
        case fingerprint
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        ok = (try? c.decodeIfPresent(Bool.self, forKey: .ok)) ?? false
        serverId = (try? c.decodeIfPresent(String.self, forKey: .serverId)) ?? ""
        name = (try? c.decodeIfPresent(String.self, forKey: .name)) ?? ""
        `protocol` = (try? c.decodeIfPresent(Int.self, forKey: .protocol)) ?? 1
        fingerprint = (try? c.decodeIfPresent(String.self, forKey: .fingerprint)) ?? ""
    }
}

public struct PairedDevice: Codable, Equatable, Sendable {
    public let token: String
    public let serverId: String
    public let name: String

    public init(token: String, serverId: String, name: String) {
        self.token = token
        self.serverId = serverId
        self.name = name
    }

    private enum CodingKeys: String, CodingKey {
        case token
        case serverId = "server_id"
        case name
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        token = (try? c.decodeIfPresent(String.self, forKey: .token)) ?? ""
        serverId = (try? c.decodeIfPresent(String.self, forKey: .serverId)) ?? ""
        name = (try? c.decodeIfPresent(String.self, forKey: .name)) ?? ""
    }
}

public struct SessionSummary: Codable, Equatable, Hashable, Identifiable, Sendable {
    public let id: String
    public let title: String
    public let startedAt: Double
    public let duration: Double
    public let segments: Int
    public let words: Int
    public let speakers: Int
    public let languages: [String]
    public let live: Bool

    public init(
        id: String,
        title: String = "",
        startedAt: Double = 0.0,
        duration: Double = 0.0,
        segments: Int = 0,
        words: Int = 0,
        speakers: Int = 0,
        languages: [String] = [],
        live: Bool = false
    ) {
        self.id = id
        self.title = title
        self.startedAt = startedAt
        self.duration = duration
        self.segments = segments
        self.words = words
        self.speakers = speakers
        self.languages = languages
        self.live = live
    }

    private enum CodingKeys: String, CodingKey {
        case id, title
        case startedAt = "started_at"
        case duration, segments, words, speakers, languages, live
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        title = (try? c.decodeIfPresent(String.self, forKey: .title)) ?? ""
        startedAt = (try? c.decodeIfPresent(Double.self, forKey: .startedAt)) ?? 0.0
        duration = (try? c.decodeIfPresent(Double.self, forKey: .duration)) ?? 0.0
        segments = (try? c.decodeIfPresent(Int.self, forKey: .segments)) ?? 0
        words = (try? c.decodeIfPresent(Int.self, forKey: .words)) ?? 0
        speakers = (try? c.decodeIfPresent(Int.self, forKey: .speakers)) ?? 0
        languages = (try? c.decodeIfPresent([String].self, forKey: .languages)) ?? []
        live = (try? c.decodeIfPresent(Bool.self, forKey: .live)) ?? false
    }
}

public struct SessionsEnvelope: Codable, Sendable {
    public let sessions: [SessionSummary]
}
