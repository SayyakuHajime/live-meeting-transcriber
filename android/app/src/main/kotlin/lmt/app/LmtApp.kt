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
import lmt.session.Api
import lmt.session.ApiResult
import lmt.session.CaptionClient
import lmt.session.CaptionSource
import lmt.session.SessionState
import lmt.session.SessionSummary
import lmt.session.normalizeHost

/** The one place that owns the backend link. Screens and system surfaces only read [state] and call [source]. */
class LmtApp : Application() {
    lateinit var repo: Repository
    override fun onCreate() { super.onCreate(); repo = Repository(this) }
}

/** The most recent finished meeting, for the home screen card. */
data class LastMeeting(val summary: SessionSummary, val lines: List<String>)

sealed interface PairOutcome {
    data object Success : PairOutcome
    data class Failed(val message: String) : PairOutcome
}

@OptIn(ExperimentalCoroutinesApi::class)
class Repository(context: Context) {
    private val store = ConnectionStore(context)
    private val api = Api()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val pairing = MutableStateFlow(store.load())
    /** The computer answered 401: pairing was revoked there. Cleared by pairing again. */
    val authLost = MutableStateFlow(false)
    val last = MutableStateFlow<LastMeeting?>(null)
    val notice = MutableStateFlow("")

    private val current = MutableStateFlow<CaptionSource?>(null)
    val source: CaptionSource? get() = current.value

    val state: StateFlow<SessionState> = current
        .flatMapLatest { it?.state ?: MutableStateFlow(SessionState()) }
        .stateIn(scope, SharingStarted.Eagerly, SessionState())

    private var holders = 0

    /** The screen and the notification service both need the link; it stays up while either holds it. */
    @Synchronized fun acquire() { if (holders++ == 0 || current.value == null) connect() }
    @Synchronized fun release() { if (holders > 0 && --holders == 0) disconnect() }

    /** (Re)open the link to the paired computer; also the Retry button. */
    fun connect() {
        val p = pairing.value ?: return
        current.value?.disconnect()
        current.value = CaptionClient(urlFor(p.host), scope, p.token).also { it.connect() }
    }

    fun disconnect() { current.value?.disconnect(); current.value = null }

    suspend fun pair(host: String, code: String, expectedServerId: String?, device: String): PairOutcome {
        val h = normalizeHost(host)
        if (h.isEmpty()) return PairOutcome.Failed("Enter the computer's address, for example 192.168.1.20:8700")
        return when (val r = api.pair(h, code, device)) {
            is ApiResult.Ok -> {
                if (expectedServerId != null && r.value.serverId.isNotEmpty() && r.value.serverId != expectedServerId)
                    return PairOutcome.Failed("That is a different computer than the one in the QR code")
                val p = Pairing(h, r.value.name.ifEmpty { h }, r.value.serverId, r.value.token)
                store.save(p); authLost.value = false; last.value = null; notice.value = ""
                pairing.value = p
                disconnect(); connect()
                PairOutcome.Success
            }
            is ApiResult.Unauthorized -> PairOutcome.Failed("The computer refused the code")
            is ApiResult.Failed -> PairOutcome.Failed(friendly(r.message))
        }
    }

    /** Debug builds only: the emulator reaches this computer at 10.0.2.2 as a loopback client, which needs no token. */
    fun useEmulatorHost() {
        val p = Pairing(DEV_HOST, "This computer (emulator)", "", null)
        store.save(p); authLost.value = false; pairing.value = p
        disconnect(); connect()
    }

    fun unpair() {
        disconnect(); store.clear(); pairing.value = null; authLost.value = false; last.value = null; notice.value = ""
    }

    /** Start/stop through the documented HTTP endpoints: the server picks the default mic and speaker monitor. */
    fun control(start: Boolean) {
        val p = pairing.value ?: return
        scope.launch {
            when (val r = api.control(p.host, p.token, start)) {
                is ApiResult.Unauthorized -> authLost.value = true
                is ApiResult.Failed -> if (start) notice.value = "Start failed: ${friendly(r.message)}"
                is ApiResult.Ok -> notice.value = ""
            }
        }
    }

    fun refreshLast() {
        val p = pairing.value ?: return
        scope.launch {
            val list = api.sessions(p.host, p.token, limit = 3)
            if (list is ApiResult.Unauthorized) { authLost.value = true; return@launch }
            val s = (list as? ApiResult.Ok)?.value?.firstOrNull { !it.live } ?: run { last.value = null; return@launch }
            val detail = (api.session(p.host, p.token, s.id) as? ApiResult.Ok)?.value
            last.value = LastMeeting(s, detail?.segments?.takeLast(2)?.map { it.text }.orEmpty())
        }
    }

    private fun friendly(m: String) = if (m.contains("timeout", true) || m.contains("failed to connect", true) || m.contains("unreachable", true))
        "Cannot reach the computer. Check the address and that you are on the same network." else m

    companion object {
        const val DEV_HOST = "10.0.2.2:8700"
        fun urlFor(host: String) = "ws://${normalizeHost(host)}/ws"
    }
}
