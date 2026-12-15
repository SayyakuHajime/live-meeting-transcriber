package lmt.session

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import lmt.protocol.Commands
import lmt.protocol.Protocol
import lmt.protocol.ServerMessage
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

/** One live link to the backend. Every screen and every system surface reads [state]; none talks to the socket. */
interface CaptionSource {
    val state: StateFlow<SessionState>
    val ambient: Flow<ServerMessage.Ambient>
    fun connect()
    fun disconnect()
    fun send(command: String): Boolean
}

class CaptionClient(
    private val url: String,
    private val scope: CoroutineScope,
    /** Sent as `Authorization: Bearer` on the WebSocket handshake; null for a loopback/dev server. */
    private val token: String? = null,
    /** Expected SHA-256 hex fingerprint of the server's TLS cert; null for plain `ws://` (loopback/dev). */
    private val fingerprint: String? = null,
    baseHttp: OkHttpClient = OkHttpClient.Builder().readTimeout(0, TimeUnit.MILLISECONDS).pingInterval(20, TimeUnit.SECONDS).build(),
) : CaptionSource {
    private val http: OkHttpClient = pinnedOkHttpClient(baseHttp, fingerprint)
    private val _state = MutableStateFlow(SessionState())
    override val state: StateFlow<SessionState> = _state
    private val ambientFlow = kotlinx.coroutines.flow.MutableSharedFlow<ServerMessage.Ambient>(extraBufferCapacity = 8, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    override val ambient: Flow<ServerMessage.Ambient> = ambientFlow

    @Volatile private var socket: WebSocket? = null
    /** The server answered 401/403 to the handshake: the token is revoked, retrying cannot help. */
    @Volatile private var rejected = false
    /** The server presented a certificate with a different SHA-256 fingerprint: fail closed, do not retry. */
    @Volatile private var certMismatch = false
    private var job: Job? = null

    override fun connect() {
        if (job?.isActive == true) return
        rejected = false
        certMismatch = false
        job = scope.launch {
            var attempt = 0
            while (isActive) {
                _state.update { it.copy(connection = Connection.Connecting) }
                val opened = runOnce()
                if (certMismatch) { _state.update { it.copy(connection = Connection.CertMismatch, partial = emptyMap()) }; return@launch }
                if (rejected) { _state.update { it.copy(connection = Connection.Unauthorized, partial = emptyMap()) }; return@launch }
                attempt = if (opened) 0 else attempt + 1
                _state.update { it.copy(connection = Connection.Disconnected, partial = emptyMap()) }
                delay(backoffMillis(attempt))
            }
        }
    }

    override fun disconnect() {
        job?.cancel(); job = null
        socket?.close(1000, "bye"); socket = null
        _state.update { it.copy(connection = Connection.Disconnected) }
    }

    override fun send(command: String): Boolean = socket?.send(command) ?: false

    /** Returns true if the socket opened (so the next retry starts from a short delay again). */
    private suspend fun runOnce(): Boolean {
        var opened = false
        try {
            frames().collect { ev ->
                when (ev) {
                    is Frame.Rejected -> rejected = true
                    is Frame.CertMismatch -> certMismatch = true
                    is Frame.Open -> { opened = true; _state.update { it.copy(connection = Connection.Connected) } }
                    is Frame.Text -> Protocol.parse(ev.text)?.let { m ->
                        if (m is ServerMessage.Ambient) ambientFlow.tryEmit(m)
                        _state.update { s -> s.reduce(m) }
                    }
                }
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        return opened
    }

    private sealed interface Frame { object Open : Frame; object Rejected : Frame; object CertMismatch : Frame; data class Text(val text: String) : Frame }

    private fun frames(): Flow<Frame> = callbackFlow {
        val ws = http.newWebSocket(Request.Builder().url(url).apply { if (token != null) header("Authorization", "Bearer $token") }.build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { trySend(Frame.Open) }
            override fun onMessage(webSocket: WebSocket, text: String) { trySend(Frame.Text(text)) }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason); close() }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (t.findCertMismatch() != null) trySend(Frame.CertMismatch)
                else if (response?.code == 401 || response?.code == 403) trySend(Frame.Rejected)
                close(t)
            }
        })
        socket = ws
        awaitClose { ws.cancel(); if (socket === ws) socket = null }
    }.buffer(Channel.UNLIMITED)   // a burst of frames must not be dropped

    companion object {
        /** 1 s, 2 s, 4 s ... capped at 15 s, so a laptop that wakes up is found again within seconds. */
        fun backoffMillis(attempt: Int): Long = minOf(15_000L, 1_000L shl minOf(attempt, 4).coerceAtLeast(0))
    }
}

fun CaptionSource.startRecording(mic: String?, sys: String?, language: String) = send(Commands.start(mic, sys, language))
fun CaptionSource.stopRecording() = send(Commands.stop())
