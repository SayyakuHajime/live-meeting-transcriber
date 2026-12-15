import Foundation

/// Backoff schedule shared across platforms: 1 s, 2 s, 4 s, 8 s, capped at 15 s.
public func captionBackoffMillis(attempt: Int) -> UInt64 {
    let clamped = max(0, min(attempt, 4))
    return min(15_000, 1_000 << UInt64(clamped))
}

public enum ApiResult<T: Sendable>: Sendable {
    case ok(T)
    case unauthorized
    case certMismatch(expected: String, actual: String)
    case failed(String, statusCode: Int? = nil)
}

#if !os(Linux)
/// WebSocket client backed by `URLSessionWebSocketTask`.
/// Sends `Authorization: Bearer <token>`, pins TLS when `fingerprint != nil`,
/// retries with exponential backoff, and fails closed on HTTP 401/403 or `CertMismatch`.
public final class CaptionClient: @unchecked Sendable {
    public let url: URL
    public let token: String?
    public let fingerprint: String?

    private let stateLock = NSLock()
    private var _state = SessionState()
    private var stateContinuation: AsyncStream<SessionState>.Continuation?
    private var ambientContinuation: AsyncStream<AmbientMessage>.Continuation?
    private var loopTask: Task<Void, Never>?
    private var activeSocket: URLSessionWebSocketTask?
    private var activeSession: URLSession?

    public let states: AsyncStream<SessionState>
    public let ambient: AsyncStream<AmbientMessage>

    public var currentState: SessionState {
        stateLock.lock()
        defer { stateLock.unlock() }
        return _state
    }

    public init(url: URL, token: String? = nil, fingerprint: String? = nil) {
        self.url = url
        self.token = token
        self.fingerprint = fingerprint

        var sCont: AsyncStream<SessionState>.Continuation?
        self.states = AsyncStream { continuation in
            sCont = continuation
        }
        self.stateContinuation = sCont

        var aCont: AsyncStream<AmbientMessage>.Continuation?
        self.ambient = AsyncStream(bufferingPolicy: .bufferingNewest(8)) { continuation in
            aCont = continuation
        }
        self.ambientContinuation = aCont
    }

    deinit {
        disconnect()
        stateContinuation?.finish()
        ambientContinuation?.finish()
    }

    public func connect() {
        stateLock.lock()
        if loopTask != nil {
            stateLock.unlock()
            return
        }
        loopTask = Task { [weak self] in
            await self?.runLoop()
        }
        stateLock.unlock()
    }

    public func disconnect() {
        stateLock.lock()
        let task = loopTask
        loopTask = nil
        let socket = activeSocket
        activeSocket = nil
        let session = activeSession
        activeSession = nil
        stateLock.unlock()

        task?.cancel()
        socket?.cancel(with: .normalClosure, reason: nil)
        session?.invalidateAndCancel()
        updateState { $0.connection = .disconnected }
    }

    @discardableResult
    public func send(_ command: String) -> Bool {
        stateLock.lock()
        let socket = activeSocket
        stateLock.unlock()
        guard let socket else { return false }
        socket.send(.string(command)) { _ in }
        return true
    }

    @discardableResult
    public func startRecording(mic: String? = nil, sys: String? = nil, language: String) -> Bool {
        send(Commands.start(mic: mic, sys: sys, language: language))
    }

    @discardableResult
    public func stopRecording() -> Bool {
        send(Commands.stop())
    }

    private func updateState(_ mutate: (inout SessionState) -> Void) {
        stateLock.lock()
        mutate(&_state)
        let snapshot = _state
        stateLock.unlock()
        stateContinuation?.yield(snapshot)
    }

    private func runLoop() async {
        var attempt = 0
        while !Task.isCancelled {
            updateState { $0.connection = .connecting }
            let outcome = await runOnce()

            switch outcome {
            case .certMismatch:
                updateState {
                    $0.connection = .certMismatch
                    $0.partial = [:]
                }
                return
            case .unauthorized:
                updateState {
                    $0.connection = .unauthorized
                    $0.partial = [:]
                }
                return
            case let .closed(opened):
                if Task.isCancelled { return }
                attempt = opened ? 0 : attempt + 1
                updateState {
                    $0.connection = .disconnected
                    $0.partial = [:]
                }
                let delayMs = captionBackoffMillis(attempt: attempt)
                try? await Task.sleep(nanoseconds: delayMs * 1_000_000)
            }
        }
    }

    private enum RunOutcome {
        case closed(opened: Bool)
        case unauthorized
        case certMismatch
    }

    private func runOnce() async -> RunOutcome {
        let config = URLSessionConfiguration.default
        config.waitsForConnectivity = false

        var pinnedDelegate: PinnedTlsDelegate?
        if let fingerprint {
            guard let delegate = PinnedTlsDelegate(fingerprint: fingerprint) else {
                return .certMismatch
            }
            pinnedDelegate = delegate
        }

        let wsDelegate = WebSocketHandshakeDelegate(pinnedDelegate: pinnedDelegate)
        let session = URLSession(configuration: config, delegate: wsDelegate, delegateQueue: nil)
        var request = URLRequest(url: url)
        if let token, !token.isEmpty {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }

        let socket = session.webSocketTask(with: request)
        stateLock.lock()
        activeSession = session
        activeSocket = socket
        stateLock.unlock()

        defer {
            socket.cancel(with: .goingAway, reason: nil)
            session.invalidateAndCancel()
            stateLock.lock()
            if activeSocket === socket { activeSocket = nil }
            if activeSession === session { activeSession = nil }
            stateLock.unlock()
        }

        socket.resume()

        var opened = false
        while !Task.isCancelled {
            do {
                let message = try await socket.receive()
                if !opened {
                    opened = true
                    updateState { $0.connection = .connected }
                }
                switch message {
                case let .string(text):
                    if let parsed = ProtocolParser.parse(text) {
                        if case let .ambient(amb) = parsed {
                            ambientContinuation?.yield(amb)
                        }
                        updateState { $0 = $0.reducing(parsed) }
                    }
                case let .data(data):
                    if let parsed = ProtocolParser.parse(data) {
                        if case let .ambient(amb) = parsed {
                            ambientContinuation?.yield(amb)
                        }
                        updateState { $0 = $0.reducing(parsed) }
                    }
                @unknown default:
                    break
                }
            } catch {
                if pinnedDelegate?.lastMismatch != nil {
                    return .certMismatch
                }
                if let httpStatus = (socket.response as? HTTPURLResponse)?.statusCode,
                   httpStatus == 401 || httpStatus == 403
                {
                    return .unauthorized
                }
                if wsDelegate.wasRejected {
                    return .unauthorized
                }
                return .closed(opened: opened)
            }
        }
        return .closed(opened: opened)
    }
}

private final class WebSocketHandshakeDelegate: NSObject, URLSessionWebSocketDelegate, @unchecked Sendable {
    private let pinnedDelegate: PinnedTlsDelegate?
    private let lock = NSLock()
    private var _wasRejected = false

    var wasRejected: Bool {
        lock.lock()
        defer { lock.unlock() }
        return _wasRejected
    }

    init(pinnedDelegate: PinnedTlsDelegate?) {
        self.pinnedDelegate = pinnedDelegate
    }

    func urlSession(
        _ session: URLSession,
        didReceive challenge: URLAuthenticationChallenge,
        completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void
    ) {
        if let pinnedDelegate {
            pinnedDelegate.urlSession(session, didReceive: challenge, completionHandler: completionHandler)
        } else {
            completionHandler(.performDefaultHandling, nil)
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        if let http = task.response as? HTTPURLResponse, http.statusCode == 401 || http.statusCode == 403 {
            lock.lock()
            _wasRejected = true
            lock.unlock()
        }
    }

    func urlSession(
        _ session: URLSession,
        webSocketTask: URLSessionWebSocketTask,
        didCloseWith closeCode: URLSessionWebSocketTask.CloseCode,
        reason: Data?
    ) {
        // Server closes with 4001 when the device token is revoked (`docs/protocol.md`).
        if closeCode.rawValue == 4001 {
            lock.lock()
            _wasRejected = true
            lock.unlock()
        }
    }
}

/// HTTP API client for pairing, ping, saved sessions, export, and start/stop control.
public struct LmtApiClient: Sendable {
    private let decoder = JSONDecoder()

    public init() {}

    public func ping(host: String, token: String?, fingerprint: String? = nil) async -> ApiResult<PingResponse> {
        await call(host: host, path: "/api/ping", method: "GET", token: token, fingerprint: fingerprint, body: nil) { data in
            try decoder.decode(PingResponse.self, from: data)
        }
    }

    public func pair(host: String, code: String, device: String, fingerprint: String? = nil) async -> ApiResult<PairedDevice> {
        let payload = ["code": normalizeCode(code), "device": device]
        let body = try? JSONEncoder().encode(payload)
        let result: ApiResult<PairedDevice> = await call(
            host: host,
            path: "/api/pair",
            method: "POST",
            token: nil,
            fingerprint: fingerprint,
            body: body
        ) { data in
            try decoder.decode(PairedDevice.self, from: data)
        }
        switch result {
        case let .ok(paired):
            if paired.token.isEmpty {
                return .failed("The computer did not give a token")
            }
            return .ok(paired)
        case .unauthorized:
            return .failed("The computer refused the code", statusCode: 401)
        case let .certMismatch(e, a):
            return .certMismatch(expected: e, actual: a)
        case let .failed(msg, code):
            return .failed(msg, statusCode: code)
        }
    }

    public func sessions(host: String, token: String?, limit: Int = 50, fingerprint: String? = nil) async -> ApiResult<[SessionSummary]> {
        await call(host: host, path: "/api/sessions?limit=\(limit)", method: "GET", token: token, fingerprint: fingerprint, body: nil) { data in
            try decoder.decode(SessionsEnvelope.self, from: data).sessions
        }
    }

    public func session(host: String, token: String?, id: String, fingerprint: String? = nil) async -> ApiResult<SessionSnapshot> {
        await call(host: host, path: "/api/sessions/\(id)", method: "GET", token: token, fingerprint: fingerprint, body: nil) { data in
            try decoder.decode(SessionSnapshot.self, from: data)
        }
    }

    public func export(host: String, token: String?, id: String, fmt: String, fingerprint: String? = nil) async -> ApiResult<String> {
        await call(host: host, path: "/api/sessions/\(id)/export?fmt=\(fmt)", method: "GET", token: token, fingerprint: fingerprint, body: nil) { data in
            String(data: data, encoding: .utf8) ?? ""
        }
    }

    public func control(host: String, token: String?, start: Bool, fingerprint: String? = nil) async -> ApiResult<Bool> {
        await call(host: host, path: start ? "/api/start" : "/api/stop", method: "POST", token: token, fingerprint: fingerprint, body: Data()) { _ in
            true
        }
    }

    private func call<T: Sendable>(
        host: String,
        path: String,
        method: String,
        token: String?,
        fingerprint: String?,
        body: Data?,
        parse: (Data) throws -> T
    ) async -> ApiResult<T> {
        let cleanHost = normalizeHost(host)
        let scheme = fingerprint != nil ? "https" : "http"
        guard let url = URL(string: "\(scheme)://\(cleanHost)\(path)") else {
            return .failed("That address is not valid")
        }

        var req = URLRequest(url: url)
        req.httpMethod = method
        req.timeoutInterval = 10
        if let token, !token.isEmpty {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        if let body {
            req.httpBody = body
            if !body.isEmpty {
                req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            }
        }

        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 10
        var pinnedDelegate: PinnedTlsDelegate?
        if let fingerprint {
            guard let delegate = PinnedTlsDelegate(fingerprint: fingerprint) else {
                return .failed("Invalid certificate fingerprint")
            }
            pinnedDelegate = delegate
        }
        let session = URLSession(configuration: config, delegate: pinnedDelegate, delegateQueue: nil)
        defer { session.invalidateAndCancel() }

        do {
            let (data, response) = try await session.data(for: req)
            guard let http = response as? HTTPURLResponse else {
                return .failed("Unexpected answer from the computer")
            }
            if http.statusCode == 401 {
                return .unauthorized
            }
            if (200...299).contains(http.statusCode) {
                do {
                    return .ok(try parse(data))
                } catch {
                    return .failed("Unexpected answer from the computer", statusCode: http.statusCode)
                }
            }
            let serverErr = (try? JSONSerialization.jsonObject(with: data) as? [String: Any])?["error"] as? String
            return .failed(serverErr ?? "Request failed (\(http.statusCode))", statusCode: http.statusCode)
        } catch {
            if let mismatch = pinnedDelegate?.lastMismatch {
                return .certMismatch(expected: mismatch.expected, actual: mismatch.actual)
            }
            return .failed(error.localizedDescription)
        }
    }
}
#endif
