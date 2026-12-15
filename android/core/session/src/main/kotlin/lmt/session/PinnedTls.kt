package lmt.session

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/** Thrown when the computer presents a certificate whose SHA-256 fingerprint does not match the pinned one. */
class CertificateMismatchException(val expected: String, val actual: String) :
    CertificateException("Certificate fingerprint mismatch (expected ${expected.take(12)}…, got ${actual.take(12)}…)")

/** Result of probing a host before manual pairing (no credentials or HTTP data are sent). */
sealed interface ProbeResult {
    data class Tls(val fingerprint: String) : ProbeResult
    data object PlainHttp : ProbeResult
    data class Failed(val message: String) : ProbeResult
}

private val HEX_64 = Regex("^[0-9a-f]{64}$")

/** Returns the 64-char lowercase hex SHA-256 fingerprint, or null if blank or malformed. */
fun normalizeFingerprint(value: String?): String? {
    val clean = value?.filter { !it.isWhitespace() && it != ':' }?.lowercase() ?: return null
    return clean.takeIf { HEX_64.matches(it) }
}

/** Formats a 64-char hex fingerprint in 4-character blocks for human verification on screen. */
fun groupFingerprint(fp: String): String =
    fp.chunked(4).joinToString(" ")

/** Lowercase hex SHA-256 of the DER-encoded certificate, matching `src/lmt/tls.py:fingerprint_of`. */
fun sha256Hex(cert: X509Certificate): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
    val sb = StringBuilder(digest.size * 2)
    for (b in digest) {
        val v = b.toInt() and 0xff
        sb.append(HEX_CHARS[v ushr 4]).append(HEX_CHARS[v and 0x0f])
    }
    return sb.toString()
}

private const val HEX_CHARS = "0123456789abcdef"

/** Walks a throwable's cause chain looking for [CertificateMismatchException]. */
fun Throwable.findCertMismatch(): CertificateMismatchException? {
    var cur: Throwable? = this
    val seen = HashSet<Throwable>()
    while (cur != null && seen.add(cur)) {
        if (cur is CertificateMismatchException) return cur
        cur = cur.cause
    }
    return null
}

/**
 * Returns an [OkHttpClient] pinned to [fingerprint] (exact SHA-256 of the leaf DER certificate).
 * When [fingerprint] is null (loopback/dev or `--no-tls`), returns [base] unchanged.
 */
fun pinnedOkHttpClient(base: OkHttpClient, fingerprint: String?): OkHttpClient {
    if (fingerprint == null) return base
    val expected = normalizeFingerprint(fingerprint)
        ?: throw IllegalArgumentException("Invalid certificate fingerprint")
    val trustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            val leaf = chain?.firstOrNull() ?: throw CertificateException("Server presented no certificate")
            val actual = sha256Hex(leaf)
            if (actual != expected) throw CertificateMismatchException(expected, actual)
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    val sslContext = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf(trustManager), SecureRandom())
    }
    return base.newBuilder()
        .sslSocketFactory(sslContext.socketFactory, trustManager)
        // Hostname/IP checks are redundant when the exact leaf certificate is pinned, and skipping them
        // lets a paired phone survive a DHCP IP change without re-pairing (docs/protocol.md).
        .hostnameVerifier(HostnameVerifier { _, _ -> true })
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
        .build()
}

/**
 * Connects to [host] (`ip:port` or `hostname:port`) and reads its TLS leaf certificate fingerprint
 * without sending any HTTP request or credentials. Used for manual pairing so the user can compare
 * the fingerprint against the computer's screen before sending the pairing code.
 */
suspend fun probeFingerprint(host: String, timeoutMs: Int = 5_000): ProbeResult = withContext(Dispatchers.IO) {
    val clean = normalizeHost(host)
    if (clean.isEmpty()) return@withContext ProbeResult.Failed("Enter the computer's address, for example 192.168.1.20:8700")
    val (hostname, port) = parseHostPort(clean)
        ?: return@withContext ProbeResult.Failed("That address is not valid")

    val seen = AtomicReference<String?>(null)
    val captureTm = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            chain?.firstOrNull()?.let { seen.set(sha256Hex(it)) }
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(captureTm), SecureRandom()) }
    var raw: Socket? = null
    var ssl: SSLSocket? = null
    var tcpConnected = false
    try {
        raw = Socket()
        raw.connect(InetSocketAddress(hostname, port), timeoutMs)
        tcpConnected = true
        raw.soTimeout = minOf(timeoutMs, 2_500)
        ssl = (ctx.socketFactory.createSocket(raw, hostname, port, true) as SSLSocket).apply {
            soTimeout = minOf(timeoutMs, 2_500)
            startHandshake()
        }
        val fp = seen.get() ?: (ssl.session.peerCertificates.firstOrNull() as? X509Certificate)?.let(::sha256Hex)
        if (fp != null) ProbeResult.Tls(fp) else ProbeResult.Failed("The computer did not present a certificate")
    } catch (e: SSLException) {
        val m = e.message.orEmpty()
        if (m.contains("wrong version", true) || m.contains("plaintext", true) ||
            m.contains("not SSL", true) || m.contains("Unrecognized SSL", true) ||
            m.contains("unexpected_message", true) || m.contains("record_overflow", true)
        ) {
            ProbeResult.PlainHttp
        } else {
            ProbeResult.Failed(e.message ?: "TLS handshake failed")
        }
    } catch (e: IOException) {
        // Some plain-HTTP servers wait for an HTTP request line instead of rejecting a TLS ClientHello immediately.
        // If TCP connected, do a credential-free check to see if the server speaks plain HTTP.
        if (tcpConnected && isPlainHttpReachable(hostname, port, minOf(timeoutMs, 2_500))) {
            ProbeResult.PlainHttp
        } else {
            ProbeResult.Failed(e.message ?: "Cannot reach the computer")
        }
    } catch (e: IllegalArgumentException) {
        ProbeResult.Failed("That address is not valid")
    } finally {
        try { ssl?.close() } catch (_: Exception) { }
        try { raw?.close() } catch (_: Exception) { }
    }
}

private fun isPlainHttpReachable(hostname: String, port: Int, timeoutMs: Int): Boolean {
    return try {
        Socket().use { s ->
            s.connect(InetSocketAddress(hostname, port), timeoutMs)
            s.soTimeout = timeoutMs
            val out = s.getOutputStream()
            out.write("GET /api/ping HTTP/1.1\r\nHost: $hostname:$port\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
            val buf = ByteArray(16)
            val n = s.getInputStream().read(buf)
            n >= 5 && String(buf, 0, n).startsWith("HTTP/")
        }
    } catch (_: Exception) { false }
}

private fun parseHostPort(host: String): Pair<String, Int>? {
    if (host.startsWith("[")) {
        val close = host.indexOf(']')
        if (close < 2) return null
        val ip = host.substring(1, close)
        val rest = host.substring(close + 1)
        val port = if (rest.startsWith(":")) rest.substring(1).toIntOrNull() ?: return null else 8700
        return if (port in 1..65535) ip to port else null
    }
    val colon = host.lastIndexOf(':')
    val h = if (colon > 0) host.substring(0, colon) else host
    val port = if (colon > 0) host.substring(colon + 1).toIntOrNull() ?: return null else 8700
    if (h.isBlank() || port !in 1..65535) return null
    return h to port
}
