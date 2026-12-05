package lmt.app

import android.app.Application
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import lmt.session.CaptionClient
import lmt.session.CaptionSource
import lmt.session.SessionState

/** The one place that owns the backend link. Screens and system surfaces only read [state] and call [source]. */
class LmtApp : Application() {
    lateinit var repo: Repository
    override fun onCreate() { super.onCreate(); repo = Repository(this) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class Repository(context: Context) {
    private val prefs = context.getSharedPreferences("lmt", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** `10.0.2.2` is the host machine as seen from the Android emulator. */
    val host = MutableStateFlow(prefs.getString("host", DEFAULT_HOST) ?: DEFAULT_HOST)
    private val current = MutableStateFlow<CaptionSource?>(null)
    val source: CaptionSource? get() = current.value

    val state: StateFlow<SessionState> = current
        .flatMapLatest { it?.state ?: MutableStateFlow(SessionState()) }
        .stateIn(scope, SharingStarted.Eagerly, SessionState())

    private var holders = 0

    /** The screen and the notification service both need the link; it stays up while either holds it. */
    @Synchronized fun acquire() { if (holders++ == 0 || current.value == null) setHost(host.value, force = true) }
    @Synchronized fun release() { if (holders > 0 && --holders == 0) disconnect() }

    fun setHost(value: String, force: Boolean = false) {
        val h = value.trim().ifEmpty { DEFAULT_HOST }
        if (!force && h == host.value && current.value != null) return
        host.value = h
        prefs.edit().putString("host", h).apply()
        current.value?.disconnect()
        current.value = CaptionClient(urlFor(h), scope).also { it.connect() }
    }

    fun disconnect() { current.value?.disconnect(); current.value = null }

    private val http = okhttp3.OkHttpClient()

    /** Start/stop through the documented HTTP endpoints: the server picks the default mic and speaker monitor. */
    fun control(start: Boolean) {
        val url = "http://${host.value.removePrefix("ws://").removePrefix("http://").trimEnd('/')}/api/${if (start) "start" else "stop"}"
        scope.launch(Dispatchers.IO) {
            try {
                http.newCall(okhttp3.Request.Builder().url(url).post(okhttp3.RequestBody.create(null, ByteArray(0))).build()).execute().use { r ->
                    if (!r.isSuccessful && start) notice.value = "Start failed (${r.code}): ${r.body?.string()?.take(120)}"
                }
            } catch (e: Exception) { notice.value = "Cannot reach the transcriber: ${e.message}" }
        }
    }
    val notice = MutableStateFlow("")

    companion object {
        const val DEFAULT_HOST = "10.0.2.2:8700"
        fun urlFor(host: String) = "ws://${host.removePrefix("ws://").removePrefix("http://").trimEnd('/')}/ws"
    }
}
