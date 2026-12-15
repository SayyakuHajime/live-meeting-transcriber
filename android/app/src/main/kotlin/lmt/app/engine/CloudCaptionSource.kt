package lmt.app.engine

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import lmt.protocol.Segment
import lmt.protocol.ServerMessage
import lmt.session.CaptionSource
import lmt.session.CloudProtocol
import lmt.session.CloudProvider
import lmt.session.Connection
import lmt.session.SessionState
import lmt.session.StandaloneLang
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.sqrt

/**
 * Phase A3d: Optional bring-your-own-key cloud transcription (Gemini Live / OpenAI Realtime).
 * Calls the provider directly from the phone with zero relay and never logs the API key or audio.
 */
class CloudCaptionSource(
    private val scope: CoroutineScope,
    private val provider: CloudProvider,
    private val apiKey: String,
    private val lang: StandaloneLang,
) : CaptionSource {
    private val http = OkHttpClient.Builder().readTimeout(0, TimeUnit.MILLISECONDS).pingInterval(20, TimeUnit.SECONDS).build()
    private val hasKey = apiKey.isNotBlank()

    private val _state = MutableStateFlow(
        SessionState(
            connection = Connection.Connected,
            engineStatus = if (hasKey) "ready" else "error",
            language = lang.bcp47,
            notice = if (hasKey) "" else "Add your ${provider.label} API key in Settings before starting.",
            noticeIsError = !hasKey,
        )
    )
    override val state: StateFlow<SessionState> = _state

    private val ambientFlow = MutableSharedFlow<ServerMessage.Ambient>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val ambient: Flow<ServerMessage.Ambient> = ambientFlow

    private val nextId = AtomicInteger(1)
    @Volatile private var active = false
    @Volatile private var ws: WebSocket? = null
    private var audioJob: Job? = null
    private var timerJob: Job? = null
    private var startedAtMs = 0L

    override fun connect() {
        _state.update { it.copy(connection = Connection.Connected, engineStatus = if (hasKey) "ready" else "error", language = lang.bcp47) }
    }

    override fun disconnect() = stopRecording()
    override fun send(command: String): Boolean = false

    fun startRecording() {
        if (active) return
        if (!hasKey) {
            _state.update { it.copy(engineStatus = "error", notice = "Add your ${provider.label} API key in Settings first.", noticeIsError = true) }
            return
        }
        active = true
        startedAtMs = System.currentTimeMillis()
        nextId.set(1)
        _state.update {
            it.copy(
                connection = Connection.Connected,
                engineStatus = "ready",
                recording = true,
                segments = emptyList(),
                partial = emptyMap(),
                elapsed = 0.0,
                notice = "",
                noticeIsError = false,
            )
        }

        val req = when (provider) {
            CloudProvider.Gemini -> Request.Builder().url(CloudProtocol.geminiWsUrl(apiKey)).build()
            CloudProvider.OpenAi -> Request.Builder()
                .url(CloudProtocol.openAiWsUrl())
                .header("Authorization", "Bearer $apiKey")
                .header("OpenAI-Beta", "realtime=v1")
                .build()
        }

        val partialBuf = StringBuilder()
        ws = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val setup = when (provider) {
                    CloudProvider.Gemini -> CloudProtocol.geminiSetupFrame(provider.model, lang)
                    CloudProvider.OpenAi -> CloudProtocol.openAiSessionUpdateFrame(provider.model, lang)
                }
                webSocket.send(setup)
                startAudioCapture(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val parsed = when (provider) {
                    CloudProvider.Gemini -> CloudProtocol.parseGeminiFrame(text)
                    CloudProvider.OpenAi -> CloudProtocol.parseOpenAiFrame(text)
                } ?: return
                val (chunk, isFinal) = parsed
                if (isFinal) {
                    partialBuf.clear()
                    val elapsed = (System.currentTimeMillis() - startedAtMs) / 1000.0
                    val seg = Segment(
                        id = nextId.getAndIncrement(),
                        channel = "mic",
                        speaker = "you",
                        text = chunk,
                        start = (elapsed - 1.5).coerceAtLeast(0.0),
                        end = elapsed,
                        lang = lang.shortCode,
                    )
                    _state.update { it.copy(segments = it.segments + seg, partial = emptyMap()) }
                } else {
                    if (provider == CloudProvider.OpenAi) partialBuf.append(chunk) else { partialBuf.clear(); partialBuf.append(chunk) }
                    _state.update { it.copy(partial = mapOf("mic" to partialBuf.toString())) }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val msg = when (response?.code) {
                    401, 403 -> "${provider.label} rejected your API key (${response.code}). Check it in Settings."
                    429 -> "${provider.label} rate limit reached (429). Try again shortly."
                    else -> "Cloud connection dropped: ${t.message ?: "check your network"}"
                }
                stopRecordingWithError(msg)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (active) stopRecordingWithError("Cloud session closed (${reason.ifEmpty { code.toString() }}).")
            }
        })

        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive && active) {
                _state.update { it.copy(elapsed = (System.currentTimeMillis() - startedAtMs) / 1000.0) }
                delay(500)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioCapture(socket: WebSocket) {
        audioJob?.cancel()
        audioJob = scope.launch(Dispatchers.IO) {
            val sampleRate = 16_000
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(3200)
            val recorder = try {
                AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
            } catch (e: SecurityException) {
                stopRecordingWithError("Microphone permission is required for cloud captions.")
                return@launch
            } catch (e: Exception) {
                stopRecordingWithError("Could not open microphone: ${e.message}")
                return@launch
            }
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                stopRecordingWithError("Microphone could not be initialized.")
                return@launch
            }
            val buf = ByteArray(3200) // 100 ms of 16 kHz mono PCM16
            try {
                recorder.startRecording()
                while (isActive && active) {
                    val n = recorder.read(buf, 0, buf.size)
                    if (n > 0) {
                        var sum = 0.0
                        var i = 0
                        while (i + 1 < n) {
                            val s = (buf[i].toInt() and 0xff) or (buf[i + 1].toInt() shl 8)
                            val signed = if (s > 32767) s - 65536 else s
                            sum += signed.toDouble() * signed.toDouble()
                            i += 2
                        }
                        val rms = (sqrt(sum / (n / 2).coerceAtLeast(1)) / 12000.0).coerceIn(0.0, 1.0)
                        _state.update { it.copy(micLevel = rms) }
                        val b64 = Base64.encodeToString(if (n == buf.size) buf else buf.copyOf(n), Base64.NO_WRAP)
                        val frame = when (provider) {
                            CloudProvider.Gemini -> CloudProtocol.geminiAudioChunkFrame(b64)
                            CloudProvider.OpenAi -> CloudProtocol.openAiAudioAppendFrame(b64)
                        }
                        socket.send(frame)
                    }
                }
            } finally {
                try { recorder.stop() } catch (_: Exception) { }
                try { recorder.release() } catch (_: Exception) { }
            }
        }
    }

    private fun stopRecordingWithError(message: String) {
        active = false
        audioJob?.cancel(); audioJob = null
        timerJob?.cancel(); timerJob = null
        ws?.close(1000, "error"); ws = null
        _state.update { it.copy(recording = false, partial = emptyMap(), micLevel = 0.0, notice = message, noticeIsError = true) }
    }

    fun stopRecording() {
        active = false
        audioJob?.cancel(); audioJob = null
        timerJob?.cancel(); timerJob = null
        ws?.close(1000, "done"); ws = null
        _state.update { it.copy(recording = false, partial = emptyMap(), micLevel = 0.0) }
    }
}
