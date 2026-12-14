package lmt.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The client against a real socket: frames arrive in order, a bad frame is skipped, a dropped link is re-opened. */
class CaptionClientTest {
    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest fun tearDown() { scope.cancel(); try { server.shutdown() } catch (_: java.io.IOException) { /* a socket still closing is not a test failure */ } }

    private fun state(rec: Boolean) = """{"type":"state","protocol":1,"engine":{"status":"ready","language":"mix"},"recording":$rec,"session":null}"""
    private fun fin(id: Int) = """{"type":"final","segments":[{"id":$id,"channel":"sys","speaker":"others","text":"kalimat $id","start":$id.0,"end":${id}.5}]}"""

    private suspend fun CaptionClient.until(what: String, cond: (SessionState) -> Boolean) = withTimeout(8_000) {
        while (!cond(state.value)) delay(20)
    }

    @Test fun deliversFramesInOrderAndSkipsBrokenOnes() = runBlocking {
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(state(true)); webSocket.send("garbage"); webSocket.send("""{"type":"future"}""")
                (1..50).forEach { webSocket.send(fin(it)) }             // a burst must not be dropped
            }
        }))
        val c = CaptionClient(server.url("/ws").toString().replace("http", "ws"), scope)
        c.connect()
        c.until("50 segments") { it.segments.size == 50 }
        assertEquals((1..50).toList(), c.state.value.segments.map { it.id })
        assertTrue(c.state.value.connection == Connection.Connected && c.state.value.recording)
        c.disconnect()
    }

    @Test fun reconnectsAfterTheServerDropsTheLinkAndTakesTheFreshState() = runBlocking {
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(state(true)); webSocket.send(fin(1)); webSocket.close(1001, "going away") }
        }))
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(state(false)) }
        }))
        val c = CaptionClient(server.url("/ws").toString().replace("http", "ws"), scope)
        c.connect()
        c.until("first final") { it.segments.size == 1 }
        c.until("second connection") { it.connection == Connection.Connected && !it.recording && it.segments.isEmpty() }
        assertEquals(2, server.requestCount)
        c.disconnect()
    }

    @Test fun keepsRetryingWhileTheServerIsDown() = runBlocking {
        val url = server.url("/ws").toString().replace("http", "ws")
        server.shutdown()
        val c = CaptionClient(url, scope)
        c.connect()
        c.until("offline") { it.connection == Connection.Disconnected }
        c.disconnect()
    }

    @Test fun sendsTheBearerTokenOnTheHandshake() = runBlocking {
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(state(false)) }
        }))
        val c = CaptionClient(server.url("/ws").toString().replace("http", "ws"), scope, token = "tok-123")
        c.connect()
        c.until("connected") { it.connection == Connection.Connected }
        assertEquals("Bearer tok-123", server.takeRequest().getHeader("Authorization"))
        c.disconnect()
    }

    @Test fun noTokenMeansNoAuthorizationHeader() = runBlocking {
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(state(false)) }
        }))
        val c = CaptionClient(server.url("/ws").toString().replace("http", "ws"), scope)
        c.connect()
        c.until("connected") { it.connection == Connection.Connected }
        assertEquals(null, server.takeRequest().getHeader("Authorization"))
        c.disconnect()
    }

    @Test fun a401OnTheHandshakeMeansUnauthorizedAndStopsRetrying() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"revoked"}"""))
        val c = CaptionClient(server.url("/ws").toString().replace("http", "ws"), scope, token = "old")
        c.connect()
        c.until("unauthorized") { it.connection == Connection.Unauthorized }
        delay(1_600)                                   // longer than the first backoff step: a retry would show up here
        assertEquals(1, server.requestCount)
        assertEquals(Connection.Unauthorized, c.state.value.connection)
        c.disconnect()
    }
}
