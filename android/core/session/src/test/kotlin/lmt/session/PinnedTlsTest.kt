package lmt.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class PinnedTlsTest {
    private fun selfSignedCert(): Pair<HeldCertificate, String> {
        val held = HeldCertificate.Builder()
            .ecdsa256()
            .commonName("Live Meeting Transcriber")
            .addSubjectAlternativeName(InetAddress.getLoopbackAddress().hostAddress!!)
            .addSubjectAlternativeName("localhost")
            .build()
        return held to sha256Hex(held.certificate)
    }

    @Test fun normalizeAndGroupFingerprint() {
        val raw = "a1b2c3d4".repeat(8)
        assertEquals(raw, normalizeFingerprint(raw.uppercase()))
        assertEquals(raw, normalizeFingerprint("A1B2 C3D4 ".repeat(8)))
        assertEquals(raw, normalizeFingerprint("a1:b2:c3:d4:".repeat(8).dropLast(1)))
        assertNull(normalizeFingerprint(""))
        assertNull(normalizeFingerprint("short"))
        assertNull(normalizeFingerprint("z".repeat(64)))
        assertEquals("a1b2 c3d4", groupFingerprint("a1b2c3d4"))
    }

    @Test fun pairLinkParsesAndValidatesFingerprint() {
        val fp = "0123456789abcdef".repeat(4)
        val ok = PairLink.parse("lmt://pair?host=100.64.0.1%3A8700&code=ABCD-EFGH&id=srv1&fp=$fp")
        assertEquals(PairLink("100.64.0.1:8700", "ABCD-EFGH", "srv1", fp), ok)
        // Malformed fp must fail closed (return null) rather than silently falling back to HTTP.
        assertNull(PairLink.parse("lmt://pair?host=100.64.0.1:8700&code=ABCD-EFGH&fp=not-a-hex-fp"))
    }

    @Test fun apiPinsExactTlsCertificateAndFailsClosedOnMismatch() = runBlocking {
        val (held, fp) = selfSignedCert()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(held).build()
        val server = MockWebServer().apply { useHttps(serverCerts.sslSocketFactory(), false); start() }
        try {
            val host = "${server.hostName}:${server.port}"
            val api = Api()

            server.enqueue(MockResponse().setBody("""{"ok":true,"server_id":"s1","name":"laptop","protocol":1,"fingerprint":"$fp"}"""))
            val ok = api.ping(host, "tok", fp)
            assertIs<ApiResult.Ok<Ping>>(ok)
            assertEquals(fp, ok.value.fingerprint)
            assertEquals("Bearer tok", server.takeRequest().getHeader("Authorization"))

            val wrongFp = "f".repeat(64)
            val bad = api.ping(host, "tok", wrongFp)
            assertIs<ApiResult.CertMismatch>(bad)
            assertEquals(wrongFp, bad.expected)
            assertEquals(fp, bad.actual)
            // Credential must never have reached the server on a mismatch.
            assertEquals(1, server.requestCount)
        } finally {
            try { server.shutdown() } catch (_: Exception) { }
        }
    }

    @Test fun captionClientFailsClosedOnCertMismatch() = runBlocking {
        val (held, fp) = selfSignedCert()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(held).build()
        val server = MockWebServer().apply { useHttps(serverCerts.sslSocketFactory(), false); start() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val wrongFp = if (fp.startsWith("0")) "1" + fp.drop(1) else "0" + fp.drop(1)
            val client = CaptionClient("wss://${server.hostName}:${server.port}/ws", scope, token = "tok", fingerprint = wrongFp)
            client.connect()
            val finalState = withTimeout(5_000) { client.state.first { it.connection == Connection.CertMismatch } }
            assertEquals(Connection.CertMismatch, finalState.connection)
            assertEquals(HomeStatus.CertMismatch, homeStatus(paired = true, authLost = false, s = finalState))
            client.disconnect()
        } finally {
            scope.cancel()
            try { server.shutdown() } catch (_: Exception) { }
        }
    }

    @Test fun probeFingerprintDetectsTlsAndPlainHttp() = runBlocking {
        val (held, fp) = selfSignedCert()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(held).build()
        val tlsServer = MockWebServer().apply { useHttps(serverCerts.sslSocketFactory(), false); start() }
        val httpServer = MockWebServer().apply { start() }
        try {
            val tlsResult = probeFingerprint("${tlsServer.hostName}:${tlsServer.port}")
            assertEquals(ProbeResult.Tls(fp), tlsResult)

            httpServer.enqueue(MockResponse().setBody("HTTP"))
            val httpResult = probeFingerprint("${httpServer.hostName}:${httpServer.port}")
            assertEquals(ProbeResult.PlainHttp, httpResult)
        } finally {
            try { tlsServer.shutdown() } catch (_: Exception) { }
            try { httpServer.shutdown() } catch (_: Exception) { }
        }
    }
}
