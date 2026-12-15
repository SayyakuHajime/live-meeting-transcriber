import Foundation
import XCTest
@testable import LmtProtocol

final class LmtProtocolTests: XCTestCase {

    private func loadReplayLines() throws -> [String] {
        // File path: <repo>/ios/Tests/LmtProtocolTests/LmtProtocolTests.swift
        let testFile = URL(fileURLWithPath: #filePath)
        let repoRoot = testFile
            .deletingLastPathComponent() // LmtProtocolTests
            .deletingLastPathComponent() // Tests
            .deletingLastPathComponent() // ios
            .deletingLastPathComponent() // repo root
        let fixtureURL = repoRoot
            .appendingPathComponent("protocol")
            .appendingPathComponent("fixtures")
            .appendingPathComponent("v1_replay.jsonl")
        let content = try String(contentsOf: fixtureURL, encoding: .utf8)
        return content
            .split(whereSeparator: \.isNewline)
            .map(String.init)
            .filter { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    }

    func testReplayFixtureParsesEveryLineAndHandlesAwkwardCases() throws {
        let lines = try loadReplayLines()
        XCTAssertGreaterThan(lines.count, 50)

        var messages: [ServerMessage] = []
        for line in lines {
            let parsed = ProtocolParser.parse(line)
            XCTAssertNotNil(parsed, "Failed to parse line: \(line.prefix(120))")
            if let parsed {
                messages.append(parsed)
            }
        }

        // Unknown message type is preserved as .unknown and ignored by reducer.
        XCTAssertTrue(messages.contains {
            if case let .unknown(t) = $0 { return t == "future_feature" }
            return false
        })

        // Segments include legacy segment (missing lang/ruby/romaji), Japanese with ruby+romaji, and Indonesian.
        let segments: [Segment] = messages.flatMap { msg -> [Segment] in
            if case let .final(segs, _) = msg { return segs }
            return []
        }
        XCTAssertTrue(segments.contains { $0.lang.isEmpty && $0.ruby.isEmpty }, "Legacy segment gets defaults")
        XCTAssertTrue(segments.contains { !$0.ruby.isEmpty && !$0.romaji.isEmpty && $0.lang == "ja" })
        XCTAssertTrue(segments.contains { $0.lang == "id" })

        // Ambient messages ignore extra_field_from_future and respect the <= 240-char text cap.
        let ambients: [AmbientMessage] = messages.compactMap { msg in
            if case let .ambient(a) = msg { return a }
            return nil
        }
        XCTAssertFalse(ambients.isEmpty)
        XCTAssertTrue(ambients.allSatisfy { ($0.last?.text.count ?? 0) <= 240 })

        // Full replay reduces cleanly into SessionState.
        var state = SessionState(connection: .connected)
        for msg in messages {
            state = state.reducing(msg)
        }
        XCTAssertFalse(state.recording)
        XCTAssertEqual(state.title, "Untitled meeting")
        XCTAssertEqual(state.segments.count, 15)
        XCTAssertEqual(state.speakerName("others"), "Others")
        XCTAssertEqual(state.engineStatus, "ready")
        XCTAssertEqual(state.language, "mix")
        XCTAssertFalse(state.protocolTooNew)
    }

    func testBrokenFramesReturnNil() {
        let broken = [
            "",
            "not json",
            "[1]",
            "null",
            "{}",
            #"{"type":5}"#,
            #"{"type":"final","segments":"x"}"#,
        ]
        for frame in broken {
            XCTAssertNil(ProtocolParser.parse(frame), "Expected nil for: \(frame)")
        }
    }

    func testNullsAndMissingFieldsGetDefaults() {
        let stateMsg = ProtocolParser.parse(
            #"{"type":"state","protocol":1,"engine":{"status":"ready","language":"mix"},"recording":false,"session":null}"#
        )
        if case let .state(proto, engine, recording, session) = stateMsg {
            XCTAssertEqual(proto, 1)
            XCTAssertEqual(engine.status, "ready")
            XCTAssertEqual(engine.language, "mix")
            XCTAssertFalse(recording)
            XCTAssertNil(session)
        } else {
            XCTFail("Expected .state message")
        }

        let ambMsg = ProtocolParser.parse(
            #"{"type":"ambient","protocol":1,"seq":1,"recording":false,"started_at":null,"lag":0.0}"#
        )
        if case let .ambient(amb) = ambMsg {
            XCTAssertEqual(amb.seq, 1)
            XCTAssertNil(amb.startedAt)
            XCTAssertNil(amb.last)
        } else {
            XCTFail("Expected .ambient message")
        }
    }

    func testCommandsProduceValidJson() {
        XCTAssertEqual(Commands.stop(), #"{"type":"stop"}"#)
        let start = Commands.start(mic: "mic0", sys: nil, language: "mix")
        XCTAssertTrue(start.contains(#""sys":"""#))
        XCTAssertTrue(start.contains(#""language":"mix""#))
    }

    func testPairLinkParsingAndStrictFingerprintValidation() {
        let fp = String(repeating: "0123456789abcdef", count: 4)
        let parsed = PairLink.parse("lmt://pair?host=100.64.0.1%3A8700&code=abcdefgH&id=srv1&fp=\(fp.uppercased())")
        XCTAssertEqual(
            parsed,
            PairLink(host: "100.64.0.1:8700", code: "ABCD-EFGH", serverId: "srv1", fingerprint: fp)
        )

        // Plain HTTP (--no-tls) omits fp.
        let noFp = PairLink.parse("lmt://pair?host=192.168.1.20:8700&code=ABCD-EFGH")
        XCTAssertEqual(noFp, PairLink(host: "192.168.1.20:8700", code: "ABCD-EFGH", serverId: nil, fingerprint: nil))

        // Malformed fp must fail closed (nil), never silently downgrade to plain HTTP.
        XCTAssertNil(PairLink.parse("lmt://pair?host=100.64.0.1:8700&code=ABCD-EFGH&fp=not-a-hex-fp"))
        XCTAssertNil(PairLink.parse("lmt://pair?host=100.64.0.1:8700&code=ABCD-EFGH&fp=\(String(repeating: "a", count: 63))"))
        XCTAssertNil(PairLink.parse("https://pair?host=100.64.0.1:8700&code=ABCD-EFGH"))
        XCTAssertNil(PairLink.parse("lmt://pair?host=&code=ABCD-EFGH"))
    }

    func testSessionStateReducerAndParagraphGrouping() {
        var state = SessionState(connection: .connected)
        state = state.reducing(.partial(channel: "sys", text: "Hello"))
        XCTAssertEqual(state.partial["sys"], "Hello")
        state = state.reducing(.partial(channel: "sys", text: ""))
        XCTAssertNil(state.partial["sys"])

        let s1 = Segment(id: 1, channel: "sys", speaker: "sys:1", text: "First.", start: 0.0, end: 2.0)
        let s2 = Segment(id: 2, channel: "sys", speaker: "sys:1", text: "Second.", start: 3.5, end: 5.0) // gap 1.5 <= 2.0 -> same paragraph
        let s3 = Segment(id: 3, channel: "sys", speaker: "sys:1", text: "After pause.", start: 7.5, end: 9.0) // gap 2.5 > 2.0 -> new paragraph
        let s4 = Segment(id: 4, channel: "mic", speaker: "you", text: "Reply.", start: 9.2, end: 10.0) // speaker changed -> new paragraph

        state = state.reducing(.final(segments: [s1, s2, s2, s3, s4], speakers: [Speaker(key: "sys:1", name: "Alice")]))
        XCTAssertEqual(state.segments.count, 4, "Duplicate segment id must be deduplicated")
        XCTAssertEqual(state.speakerName("sys:1"), "Alice")
        XCTAssertEqual(state.speakerName("you"), "You")

        let paragraphs = state.paragraphs(maxGap: 2.0)
        XCTAssertEqual(paragraphs.count, 3)
        XCTAssertEqual(paragraphs[0].segments.map(\.id), [1, 2])
        XCTAssertEqual(paragraphs[1].segments.map(\.id), [3])
        XCTAssertEqual(paragraphs[2].segments.map(\.id), [4])

        // Protocol too new flag
        let newer = state.reducing(.state(protocolVersion: 99, engine: EngineInfo(status: "ready"), recording: false, session: nil))
        XCTAssertTrue(newer.protocolTooNew)
        XCTAssertEqual(homeStatus(paired: true, authLost: false, state: newer), .tooNew)
    }

    func testHomeStatusPriority() {
        XCTAssertEqual(homeStatus(paired: false, authLost: false, state: SessionState()), .notPaired)

        let certState = SessionState(connection: .certMismatch)
        XCTAssertEqual(homeStatus(paired: true, authLost: false, state: certState), .certMismatch)

        let authState = SessionState(connection: .unauthorized)
        XCTAssertEqual(homeStatus(paired: true, authLost: false, state: authState), .authLost)

        let readyState = SessionState(connection: .connected, engineStatus: "ready", recording: false)
        XCTAssertEqual(homeStatus(paired: true, authLost: false, state: readyState), .ready)

        let liveState = SessionState(connection: .connected, engineStatus: "ready", recording: true)
        XCTAssertEqual(homeStatus(paired: true, authLost: false, state: liveState), .recording)
    }

    func testFingerprintNormalizationGroupingAndSha256() {
        let raw = String(repeating: "a1b2c3d4", count: 8)
        XCTAssertEqual(normalizeFingerprint(raw.uppercased()), raw)
        XCTAssertEqual(normalizeFingerprint(String(repeating: "A1B2 C3D4 ", count: 8)), raw)
        let colonSeparated = Array(repeating: "a1:b2:c3:d4", count: 8).joined(separator: ":")
        XCTAssertEqual(normalizeFingerprint(colonSeparated), raw)
        XCTAssertNil(normalizeFingerprint(""))
        XCTAssertNil(normalizeFingerprint("short"))
        XCTAssertNil(normalizeFingerprint(String(repeating: "z", count: 64)))

        XCTAssertEqual(groupFingerprint("a1b2c3d4"), "a1b2 c3d4")
        XCTAssertEqual(
            sha256Hex(Data("abc".utf8)),
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        )
    }

    func testBackoffSchedule() {
        XCTAssertEqual(captionBackoffMillis(attempt: 0), 1_000)
        XCTAssertEqual(captionBackoffMillis(attempt: 1), 2_000)
        XCTAssertEqual(captionBackoffMillis(attempt: 2), 4_000)
        XCTAssertEqual(captionBackoffMillis(attempt: 3), 8_000)
        XCTAssertEqual(captionBackoffMillis(attempt: 4), 15_000)
        XCTAssertEqual(captionBackoffMillis(attempt: 10), 15_000)
    }
}
