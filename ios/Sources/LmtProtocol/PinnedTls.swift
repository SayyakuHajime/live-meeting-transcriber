import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif
#if canImport(Security)
import Security
#endif

/// Raised when the server presents a certificate whose SHA-256 fingerprint differs from the pinned one.
public struct CertificateMismatchError: Error, Equatable, LocalizedError, Sendable {
    public let expected: String
    public let actual: String

    public init(expected: String, actual: String) {
        self.expected = expected
        self.actual = actual
    }

    public var errorDescription: String? {
        "Certificate fingerprint mismatch (expected \(expected.prefix(12))…, got \(actual.prefix(12))…)"
    }
}

/// Result of probing a host before manual pairing (no credentials or HTTP data sent on TLS probe).
public enum ProbeResult: Equatable, Sendable {
    case tls(fingerprint: String)
    case plainHttp
    case failed(String)
}

/// Returns the 64-char lowercase hex SHA-256 fingerprint, or `nil` if blank or malformed.
public func normalizeFingerprint(_ value: String?) -> String? {
    guard let value else { return nil }
    let clean = value.lowercased().filter { !$0.isWhitespace && $0 != ":" }
    guard clean.count == 64 else { return nil }
    for ch in clean {
        let isHex = (ch >= "0" && ch <= "9") || (ch >= "a" && ch <= "f")
        if !isHex { return nil }
    }
    return clean
}

/// Formats a hex fingerprint into 4-character blocks for human verification on screen.
public func groupFingerprint(_ fp: String) -> String {
    var groups: [String] = []
    var idx = fp.startIndex
    while idx < fp.endIndex {
        let next = fp.index(idx, offsetBy: 4, limitedBy: fp.endIndex) ?? fp.endIndex
        groups.append(String(fp[idx..<next]))
        idx = next
    }
    return groups.joined(separator: " ")
}

/// Lowercase hex SHA-256 of DER certificate bytes, matching `src/lmt/tls.py:fingerprint_of`.
public func sha256Hex(_ data: Data) -> String {
    #if canImport(CryptoKit)
    let digest = SHA256.hash(data: data)
    return digest.map { String(format: "%02x", $0) }.joined()
    #else
    return pureSwiftSHA256Hex(data)
    #endif
}

#if !canImport(CryptoKit)
/// Minimal FIPS 180-4 SHA-256 so `LmtProtocol` and its unit tests compile and run on Linux without external deps.
private func pureSwiftSHA256Hex(_ data: Data) -> String {
    let k: [UInt32] = [
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
        0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
        0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
        0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
    ]
    var h: [UInt32] = [
        0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
        0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
    ]

    var bytes = [UInt8](data)
    let bitLen = UInt64(bytes.count) &* 8
    bytes.append(0x80)
    while (bytes.count % 64) != 56 {
        bytes.append(0x00)
    }
    for shift in stride(from: 56, through: 0, by: -8) {
        bytes.append(UInt8((bitLen >> UInt64(shift)) & 0xff))
    }

    @inline(__always)
    func rotr(_ x: UInt32, _ n: UInt32) -> UInt32 { (x >> n) | (x << (32 - n)) }

    var w = [UInt32](repeating: 0, count: 64)
    for chunkStart in stride(from: 0, to: bytes.count, by: 64) {
        for i in 0..<16 {
            let j = chunkStart + i * 4
            w[i] = (UInt32(bytes[j]) << 24)
                | (UInt32(bytes[j + 1]) << 16)
                | (UInt32(bytes[j + 2]) << 8)
                | UInt32(bytes[j + 3])
        }
        for i in 16..<64 {
            let s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3)
            let s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10)
            w[i] = w[i - 16] &+ s0 &+ w[i - 7] &+ s1
        }
        var a = h[0], b = h[1], c = h[2], d = h[3]
        var e = h[4], f = h[5], g = h[6], hh = h[7]
        for i in 0..<64 {
            let s1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25)
            let ch = (e & f) ^ ((~e) & g)
            let temp1 = hh &+ s1 &+ ch &+ k[i] &+ w[i]
            let s0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22)
            let maj = (a & b) ^ (a & c) ^ (b & c)
            let temp2 = s0 &+ maj
            hh = g; g = f; f = e; e = d &+ temp1
            d = c; c = b; b = a; a = temp1 &+ temp2
        }
        h[0] = h[0] &+ a; h[1] = h[1] &+ b; h[2] = h[2] &+ c; h[3] = h[3] &+ d
        h[4] = h[4] &+ e; h[5] = h[5] &+ f; h[6] = h[6] &+ g; h[7] = h[7] &+ hh
    }

    return h.map { String(format: "%08x", $0) }.joined()
}
#endif

#if canImport(Security)
/// `URLSessionDelegate` that pins the exact SHA-256 fingerprint of the leaf DER certificate.
/// Fails closed on any missing certificate or fingerprint mismatch; hostname checks are skipped
/// because the leaf certificate itself is the trust anchor (`docs/protocol.md`).
public final class PinnedTlsDelegate: NSObject, URLSessionDelegate, @unchecked Sendable {
    public let expectedFingerprint: String
    private let lock = NSLock()
    private var _lastMismatch: CertificateMismatchError?

    public var lastMismatch: CertificateMismatchError? {
        lock.lock()
        defer { lock.unlock() }
        return _lastMismatch
    }

    public init?(fingerprint: String) {
        guard let normalized = normalizeFingerprint(fingerprint) else { return nil }
        self.expectedFingerprint = normalized
    }

    public func resetMismatch() {
        lock.lock()
        _lastMismatch = nil
        lock.unlock()
    }

    public func urlSession(
        _ session: URLSession,
        didReceive challenge: URLAuthenticationChallenge,
        completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void
    ) {
        guard challenge.protectionSpace.authenticationMethod == NSURLAuthenticationMethodServerTrust,
              let serverTrust = challenge.protectionSpace.serverTrust,
              let chain = SecTrustCopyCertificateChain(serverTrust) as? [SecCertificate],
              let leaf = chain.first
        else {
            completionHandler(.cancelAuthenticationChallenge, nil)
            return
        }

        let derData = SecCertificateCopyData(leaf) as Data
        let actual = sha256Hex(derData)
        if actual == expectedFingerprint {
            completionHandler(.useCredential, URLCredential(trust: serverTrust))
        } else {
            lock.lock()
            _lastMismatch = CertificateMismatchError(expected: expectedFingerprint, actual: actual)
            lock.unlock()
            completionHandler(.cancelAuthenticationChallenge, nil)
        }
    }
}

/// Captures a server's TLS leaf fingerprint during manual pairing without sending credentials.
public final class FingerprintProbeDelegate: NSObject, URLSessionDelegate, @unchecked Sendable {
    private let lock = NSLock()
    private var _capturedFingerprint: String?

    public var capturedFingerprint: String? {
        lock.lock()
        defer { lock.unlock() }
        return _capturedFingerprint
    }

    public func urlSession(
        _ session: URLSession,
        didReceive challenge: URLAuthenticationChallenge,
        completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void
    ) {
        guard challenge.protectionSpace.authenticationMethod == NSURLAuthenticationMethodServerTrust,
              let serverTrust = challenge.protectionSpace.serverTrust,
              let chain = SecTrustCopyCertificateChain(serverTrust) as? [SecCertificate],
              let leaf = chain.first
        else {
            completionHandler(.cancelAuthenticationChallenge, nil)
            return
        }
        let fp = sha256Hex(SecCertificateCopyData(leaf) as Data)
        lock.lock()
        _capturedFingerprint = fp
        lock.unlock()
        // Cancel immediately so no HTTP request or credentials are sent before user confirmation.
        completionHandler(.cancelAuthenticationChallenge, nil)
    }
}

/// Probes `host` (`ip:port` or `hostname:port`) to read its TLS leaf fingerprint without sending credentials.
public func probeFingerprint(host: String, timeoutSeconds: TimeInterval = 5.0) async -> ProbeResult {
    let clean = normalizeHost(host)
    guard !clean.isEmpty else {
        return .failed("Enter the computer's address, for example 192.168.1.20:8700")
    }
    guard let httpsURL = URL(string: "https://\(clean)/api/ping") else {
        return .failed("That address is not valid")
    }

    let probeDelegate = FingerprintProbeDelegate()
    let config = URLSessionConfiguration.ephemeral
    config.timeoutIntervalForRequest = timeoutSeconds
    config.timeoutIntervalForResource = timeoutSeconds
    let session = URLSession(configuration: config, delegate: probeDelegate, delegateQueue: nil)
    defer { session.invalidateAndCancel() }

    do {
        var req = URLRequest(url: httpsURL)
        req.httpMethod = "HEAD"
        _ = try await session.data(for: req)
    } catch {
        if let fp = probeDelegate.capturedFingerprint {
            return .tls(fingerprint: fp)
        }
    }

    if let fp = probeDelegate.capturedFingerprint {
        return .tls(fingerprint: fp)
    }

    // Check if the server speaks plain HTTP (--no-tls / loopback).
    if let httpURL = URL(string: "http://\(clean)/api/ping") {
        let plainSession = URLSession(configuration: config)
        defer { plainSession.invalidateAndCancel() }
        do {
            var req = URLRequest(url: httpURL)
            req.httpMethod = "GET"
            let (_, resp) = try await plainSession.data(for: req)
            if resp is HTTPURLResponse {
                return .plainHttp
            }
        } catch {
            return .failed(error.localizedDescription)
        }
    }

    return .failed("Cannot reach the computer")
}
#endif
