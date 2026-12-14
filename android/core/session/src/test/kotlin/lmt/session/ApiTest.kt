package lmt.session

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class ApiTest {
    private val server = MockWebServer()
    private val api = Api()
    private val host get() = "${server.hostName}:${server.port}"

    @AfterTest fun tearDown() { try { server.shutdown() } catch (_: java.io.IOException) { } }

    @Test fun pairPostsTheCodeAndDeviceAndReturnsTheToken() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"token":"abc","server_id":"srv1","name":"sayyaku-cachy"}"""))
        val r = api.pair(host, "abcd efgh", "Pixel 8")
        assertEquals(ApiResult.Ok(Paired("abc", "srv1", "sayyaku-cachy")), r)
        val req = server.takeRequest()
        assertEquals("/api/pair", req.path)
        assertNull(req.getHeader("Authorization"))
        assertEquals("""{"code":"ABCD-EFGH","device":"Pixel 8"}""", req.body.readUtf8())
    }

    @Test fun aWrongCodeSurfacesTheServersText() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"Code expired"}"""))
        assertEquals(ApiResult.Failed("Code expired", 403), api.pair(host, "ABCD-EFGH", "x"))
    }

    @Test fun everyCallCarriesTheBearerToken() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"ok":true,"server_id":"s","name":"n","protocol":1}"""))
        server.enqueue(MockResponse().setBody("""{"sessions":[{"id":"2026-12-01_100000","title":"Class","started_at":1.0,"duration":60.0,"segments":3,"words":20,"live":false}]}"""))
        server.enqueue(MockResponse().setBody("{}"))
        server.enqueue(MockResponse().setBody("{}"))
        assertIs<ApiResult.Ok<Ping>>(api.ping(host, "tok"))
        val list = api.sessions(host, "tok")
        assertEquals("Class", (list as ApiResult.Ok).value.single().title)
        api.control(host, "tok", true); api.control(host, "tok", false)
        repeat(4) { assertEquals("Bearer tok", server.takeRequest().let { r -> r.getHeader("Authorization") }) }
    }

    @Test fun a401IsUnauthorizedNotAGenericFailure() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401))
        assertEquals(ApiResult.Unauthorized, api.sessions(host, "revoked"))
        assertEquals(ApiResult.Unauthorized, api.control(host, "revoked", true))
    }

    @Test fun anUnreachableServerIsAFailureWithAMessage() = runBlocking {
        val h = host; server.shutdown()
        assertIs<ApiResult.Failed>(api.ping(h, null))
    }

    @Test fun pairLinkParsesTheQrFormat() {
        val l = PairLink.parse("lmt://pair?host=192.168.1.5%3A8700&code=abcd-efgh&id=srv1")
        assertEquals(PairLink("192.168.1.5:8700", "ABCD-EFGH", "srv1"), l)
        assertEquals(PairLink("100.64.0.1:8700", "ABCD-EFGH", null), PairLink.parse("lmt://pair?host=100.64.0.1:8700&code=ABCDEFGH"))
        assertNull(PairLink.parse("https://example.com/pair?host=a&code=b"))
        assertNull(PairLink.parse("lmt://pair?host=a"))
        assertNull(PairLink.parse("not a link"))
    }
}
