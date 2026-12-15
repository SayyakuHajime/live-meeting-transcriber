package lmt.app.engine

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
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
import lmt.session.Connection
import lmt.session.SessionState
import lmt.session.StandaloneLang
import java.util.concurrent.atomic.AtomicInteger

/**
 * Phase A3a: Phone-only captioning using Android's built-in on-device speech recognizer.
 * Implements [CaptionSource] so every screen, notification, widget, and tile works unchanged with no laptop.
 */
class OnDeviceCaptionSource(
    private val context: Context,
    private val scope: CoroutineScope,
    private val lang: StandaloneLang,
) : CaptionSource {
    private val _state = MutableStateFlow(
        SessionState(
            connection = Connection.Connected,
            engineStatus = if (isAvailable(context)) "ready" else "error",
            language = lang.bcp47,
            notice = if (isAvailable(context)) "" else "No on-device speech recognizer available on this phone.",
            noticeIsError = !isAvailable(context),
        )
    )
    override val state: StateFlow<SessionState> = _state

    private val ambientFlow = MutableSharedFlow<ServerMessage.Ambient>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val ambient: Flow<ServerMessage.Ambient> = ambientFlow

    private val nextId = AtomicInteger(1)
    private var recognizer: SpeechRecognizer? = null
    private var timerJob: Job? = null
    private var startedAtMs = 0L
    @Volatile private var active = false

    override fun connect() {
        _state.update { it.copy(connection = Connection.Connected, language = lang.bcp47) }
    }

    override fun disconnect() {
        stopRecording()
    }

    override fun send(command: String): Boolean = false

    fun startRecording() {
        if (active) return
        if (!isAvailable(context)) {
            _state.update { it.copy(engineStatus = "error", notice = "Speech recognition is not available on this phone.", noticeIsError = true) }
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
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive && active) {
                val elapsed = (System.currentTimeMillis() - startedAtMs) / 1000.0
                _state.update { it.copy(elapsed = elapsed) }
                delay(500)
            }
        }
        scope.launch(Dispatchers.Main) { startListeningLoop() }
    }

    fun stopRecording() {
        active = false
        timerJob?.cancel()
        timerJob = null
        scope.launch(Dispatchers.Main) {
            try {
                recognizer?.stopListening()
                recognizer?.destroy()
            } catch (_: Exception) { }
            recognizer = null
        }
        _state.update { it.copy(recording = false, partial = emptyMap(), micLevel = 0.0) }
    }

    private fun startListeningLoop() {
        if (!active) return
        try {
            recognizer?.destroy()
            val sr = if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onRmsChanged(rmsdB: Float) {
                    val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f).toDouble()
                    _state.update { it.copy(micLevel = norm) }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                    if (text.isNotEmpty()) _state.update { it.copy(partial = mapOf("mic" to text)) }
                }

                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        val elapsed = (System.currentTimeMillis() - startedAtMs) / 1000.0
                        val seg = Segment(
                            id = nextId.getAndIncrement(),
                            channel = "mic",
                            speaker = "you",
                            text = text,
                            start = (elapsed - 1.5).coerceAtLeast(0.0),
                            end = elapsed,
                            lang = lang.shortCode,
                        )
                        _state.update { it.copy(segments = it.segments + seg, partial = emptyMap()) }
                    } else {
                        _state.update { it.copy(partial = emptyMap()) }
                    }
                    if (active) scope.launch(Dispatchers.Main) { delay(150); startListeningLoop() }
                }

                override fun onError(error: Int) {
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                            _state.update { it.copy(partial = emptyMap()) }
                            if (active) scope.launch(Dispatchers.Main) { delay(250); startListeningLoop() }
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            active = false
                            _state.update { it.copy(recording = false, notice = "Microphone permission is required for on-device captions.", noticeIsError = true) }
                        }
                        else -> {
                            _state.update { it.copy(partial = emptyMap(), notice = "On-device recognizer error ($error). Retrying…", noticeIsError = false) }
                            if (active) scope.launch(Dispatchers.Main) { delay(700); startListeningLoop() }
                        }
                    }
                }
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang.bcp47)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
            sr.startListening(intent)
        } catch (e: Exception) {
            active = false
            _state.update { it.copy(recording = false, engineStatus = "error", notice = "Could not start on-device recognizer: ${e.message}", noticeIsError = true) }
        }
    }

    companion object {
        fun isAvailable(context: Context): Boolean =
            (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) ||
                SpeechRecognizer.isRecognitionAvailable(context)
    }
}
