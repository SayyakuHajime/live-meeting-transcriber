package lmt.app

import android.app.Application
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import lmt.app.engine.CloudCaptionSource
import lmt.app.engine.EnginePrefs
import lmt.app.engine.OnDeviceCaptionSource
import lmt.app.widget.LmtWidgetStore
import lmt.app.widget.WidgetSnapshot
import lmt.session.Api
import lmt.session.ApiResult
import lmt.session.CaptionClient
import lmt.session.CaptionSource
import lmt.session.CloudProvider
import lmt.session.EngineMode
import lmt.session.ProbeResult
import lmt.session.SessionState
import lmt.session.SessionSummary
import lmt.session.StandaloneLang
import lmt.session.normalizeHost
import lmt.session.probeFingerprint
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** The one place that owns the backend link. Screens and system surfaces only read [state] and call [source]. */
class LmtApp : Application() {
    lateinit var repo: Repository
    override fun onCreate() { super.onCreate(); repo = Repository(this) }
}

/** The most recent finished meeting, for the home screen card. */
data class LastMeeting(val summary: SessionSummary, val lines: List<String>)

/** One row of the Meetings list: the summary plus the last lines, fetched per session. */
data class MeetingRow(val summary: SessionSummary, val lines: List<String>)

sealed interface MeetingsState {
    data object Idle : MeetingsState
    data object Loading : MeetingsState
    data class Loaded(val rows: List<MeetingRow>) : MeetingsState
    data class Failed(val message: String) : MeetingsState
}

sealed interface DetailState {
    data object Idle : DetailState
    data object Loading : DetailState
    data class Loaded(val summary: SessionSummary?, val session: lmt.protocol.Session) : DetailState
    data class Failed(val message: String) : DetailState
}

sealed interface PairOutcome {
    data object Success : PairOutcome
    data class Failed(val message: String) : PairOutcome
}

@OptIn(ExperimentalCoroutinesApi::class)
class Repository(context: Context) {
    private val appContext = context.applicationContext
    private val store = ConnectionStore(context)
    private val enginePrefs = EnginePrefs(context)
    /** Shared OkHttpClient connection pool & TLS session cache across REST calls and WebSockets. */
    private val sharedHttp = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
    private val wsHttp = sharedHttp.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
    private val api = Api(sharedHttp)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val pairing = MutableStateFlow(store.load())
    val engineMode = MutableStateFlow(enginePrefs.loadMode())
    val standaloneLang = MutableStateFlow(enginePrefs.loadLang())
    val cloudProvider = MutableStateFlow(enginePrefs.loadProvider())
    val cloudHasKey = MutableStateFlow(enginePrefs.loadApiKey(cloudProvider.value).isNotBlank())
    /** The computer answered 401: pairing was revoked there. Cleared by pairing again. */
    val authLost = MutableStateFlow(false)
    /** The computer presented a certificate with a different SHA-256 fingerprint: fail closed until re-paired. */
    val certMismatch = MutableStateFlow(false)
    val last = MutableStateFlow<LastMeeting?>(null)
    val notice = MutableStateFlow("")
    val meetings = MutableStateFlow<MeetingsState>(MeetingsState.Idle)
    val detail = MutableStateFlow<DetailState>(DetailState.Idle)

    private val prefs = context.getSharedPreferences("lmt_prefs", Context.MODE_PRIVATE)
    /** Index into the live view's text sizes (small, normal, large, extra large). Set in Settings or on the live view. */
    val textScale = MutableStateFlow(prefs.getInt("text_scale", 1))
    fun setTextScale(ix: Int) { textScale.value = ix; prefs.edit().putInt("text_scale", ix).apply() }

    private val current = MutableStateFlow<CaptionSource?>(null)
    val source: CaptionSource? get() = current.value

    val state: StateFlow<SessionState> = current
        .flatMapLatest { it?.state ?: MutableStateFlow(SessionState()) }
        .stateIn(scope, SharingStarted.Eagerly, SessionState())

    init {
        // Keep the home-screen Glance widget synced with pairing, recording, last meeting and finalized captions.
        // Throttled to 2 s during live caption bursts so we respect the launcher's refresh budget.
        scope.launch {
            var prev: WidgetSnapshot? = null
            combine(pairing, state, last) { p, s, l -> LmtWidgetStore.build(p, s, l) }
                .distinctUntilChanged()
                .conflate()
                .collect { snap ->
                    val onlyLinesChanged = prev != null &&
                        prev!!.paired == snap.paired &&
                        prev!!.connected == snap.connected &&
                        prev!!.recording == snap.recording &&
                        prev!!.lastTitle == snap.lastTitle
                    LmtWidgetStore.saveAndRefresh(appContext, snap)
                    prev = snap
                    if (onlyLinesChanged) delay(2_000)
                }
        }
    }

    private var holders = 0

    /** The screen and the notification service both need the link; it stays up while either holds it. */
    @Synchronized fun acquire() { if (holders++ == 0 || current.value == null) connect() }
    @Synchronized fun release() { if (holders > 0 && --holders == 0) disconnect() }

    /** (Re)open the active caption source (Laptop, On-device, or Cloud). */
    fun connect() {
        current.value?.disconnect()
        current.value = when (engineMode.value) {
            EngineMode.Laptop -> {
                val p = pairing.value ?: return
                CaptionClient(urlFor(p.host, p.fingerprint), scope, p.token, p.fingerprint, baseHttp = wsHttp).also { it.connect() }
            }
            EngineMode.OnDevice -> OnDeviceCaptionSource(appContext, scope, standaloneLang.value).also { it.connect() }
            EngineMode.Cloud -> CloudCaptionSource(
                scope, cloudProvider.value, enginePrefs.loadApiKey(cloudProvider.value), standaloneLang.value
            ).also { it.connect() }
        }
    }

    fun setEngineMode(mode: EngineMode) {
        if (engineMode.value == mode) return
        enginePrefs.saveMode(mode)
        engineMode.value = mode
        notice.value = ""
        disconnect(); connect()
    }

    fun setStandaloneLang(lang: StandaloneLang) {
        enginePrefs.saveLang(lang)
        standaloneLang.value = lang
        if (engineMode.value != EngineMode.Laptop) { disconnect(); connect() }
    }

    fun setCloudProvider(provider: CloudProvider) {
        enginePrefs.saveProvider(provider)
        cloudProvider.value = provider
        cloudHasKey.value = enginePrefs.loadApiKey(provider).isNotBlank()
        if (engineMode.value == EngineMode.Cloud) { disconnect(); connect() }
    }

    fun saveCloudApiKey(key: String) {
        val p = cloudProvider.value
        enginePrefs.saveApiKey(p, key)
        cloudHasKey.value = enginePrefs.loadApiKey(p).isNotBlank()
        if (engineMode.value == EngineMode.Cloud) { disconnect(); connect() }
    }

    fun disconnect() { current.value?.disconnect(); current.value = null }

    /** Inspects the server's TLS certificate without sending credentials (used for manual pairing). */
    suspend fun probeHost(host: String): ProbeResult = probeFingerprint(host)

    suspend fun pair(host: String, code: String, expectedServerId: String?, device: String, fingerprint: String? = null): PairOutcome {
        val h = normalizeHost(host)
        if (h.isEmpty()) return PairOutcome.Failed("Enter the computer's address, for example 192.168.1.20:8700")
        return when (val r = api.pair(h, code, device, fingerprint)) {
            is ApiResult.Ok -> {
                if (expectedServerId != null && r.value.serverId.isNotEmpty() && r.value.serverId != expectedServerId)
                    return PairOutcome.Failed("That is a different computer than the one in the QR code")
                val p = Pairing(h, r.value.name.ifEmpty { h }, r.value.serverId, r.value.token, fingerprint)
                store.save(p); authLost.value = false; certMismatch.value = false; last.value = null; notice.value = ""
                pairing.value = p
                disconnect(); connect()
                PairOutcome.Success
            }
            is ApiResult.Unauthorized -> PairOutcome.Failed("The computer refused the code")
            is ApiResult.CertMismatch -> PairOutcome.Failed("The computer's security certificate did not match the QR code. Generate a fresh QR code on the computer.")
            is ApiResult.Failed -> PairOutcome.Failed(friendly(r.message))
        }
    }

    /** Updates the paired computer's address (e.g. after a DHCP IP change) while keeping the pinned certificate and token. */
    suspend fun updateHost(newHost: String): PairOutcome {
        val p = pairing.value ?: return PairOutcome.Failed("Not paired")
        val h = normalizeHost(newHost)
        if (h.isEmpty()) return PairOutcome.Failed("Enter the computer's address, for example 192.168.1.20:8700")
        return when (val r = api.ping(h, p.token, p.fingerprint)) {
            is ApiResult.Ok -> {
                val updated = p.copy(host = h, name = r.value.name.ifEmpty { p.name })
                store.save(updated); authLost.value = false; certMismatch.value = false; notice.value = ""
                pairing.value = updated
                disconnect(); connect()
                PairOutcome.Success
            }
            is ApiResult.Unauthorized -> { authLost.value = true; PairOutcome.Failed("Pairing was removed on the computer.") }
            is ApiResult.CertMismatch -> PairOutcome.Failed("A different certificate answered at that address. Pair again if the computer's certificate changed.")
            is ApiResult.Failed -> PairOutcome.Failed(friendly(r.message))
        }
    }

    /** Debug builds only: the emulator reaches this computer at 10.0.2.2 as a loopback client, which needs no token. */
    fun useEmulatorHost() {
        val p = Pairing(DEV_HOST, "This computer", "", null, null)
        store.save(p); authLost.value = false; certMismatch.value = false; pairing.value = p
        disconnect(); connect()
    }

    fun unpair() {
        disconnect(); store.clear(); pairing.value = null; authLost.value = false; certMismatch.value = false; last.value = null; notice.value = ""; meetings.value = MeetingsState.Idle
    }

    /** Start/stop recording on whichever engine is active (Laptop HTTP, On-device SpeechRecognizer, or Cloud WebSocket). */
    fun control(start: Boolean) {
        when (engineMode.value) {
            EngineMode.OnDevice -> {
                if (current.value !is OnDeviceCaptionSource) connect()
                val src = current.value as? OnDeviceCaptionSource ?: return
                if (start) src.startRecording() else src.stopRecording()
            }
            EngineMode.Cloud -> {
                if (current.value !is CloudCaptionSource) connect()
                val src = current.value as? CloudCaptionSource ?: return
                if (start) src.startRecording() else src.stopRecording()
            }
            EngineMode.Laptop -> {
                val p = pairing.value ?: return
                scope.launch {
                    when (val r = api.control(p.host, p.token, start, p.fingerprint)) {
                        is ApiResult.Unauthorized -> authLost.value = true
                        is ApiResult.CertMismatch -> certMismatch.value = true
                        is ApiResult.Failed -> if (start) notice.value = "Start failed: ${friendly(r.message)}"
                        is ApiResult.Ok -> notice.value = ""
                    }
                }
            }
        }
    }

    fun refreshLast() {
        val p = pairing.value ?: return
        scope.launch {
            val list = api.sessions(p.host, p.token, limit = 3, fingerprint = p.fingerprint)
            if (list is ApiResult.Unauthorized) { authLost.value = true; return@launch }
            if (list is ApiResult.CertMismatch) { certMismatch.value = true; return@launch }
            val s = (list as? ApiResult.Ok)?.value?.firstOrNull { !it.live } ?: run { last.value = null; return@launch }
            val detail = (api.session(p.host, p.token, s.id, p.fingerprint) as? ApiResult.Ok)?.value
            last.value = LastMeeting(s, detail?.segments?.takeLast(2)?.map { it.text }.orEmpty())
        }
    }

    /** Past meetings for the Meetings tab. Details (last lines) are fetched in parallel for the newest few. */
    fun refreshMeetings() {
        val p = pairing.value ?: run { meetings.value = MeetingsState.Idle; return }
        if (meetings.value !is MeetingsState.Loaded) meetings.value = MeetingsState.Loading
        scope.launch {
            when (val list = api.sessions(p.host, p.token, limit = 30, fingerprint = p.fingerprint)) {
                is ApiResult.Unauthorized -> { authLost.value = true; meetings.value = MeetingsState.Idle }
                is ApiResult.CertMismatch -> { certMismatch.value = true; meetings.value = MeetingsState.Idle }
                is ApiResult.Failed -> meetings.value = MeetingsState.Failed(friendly(list.message))
                is ApiResult.Ok -> {
                    val finished = list.value.filter { !it.live }
                    val rows = finished.mapIndexed { i, s ->
                        async(Dispatchers.IO) {
                            val lines = if (i < 12) (api.session(p.host, p.token, s.id, p.fingerprint) as? ApiResult.Ok)?.value?.segments?.takeLast(2)?.map { it.text }.orEmpty() else emptyList()
                            MeetingRow(s, lines)
                        }
                    }.awaitAll()
                    meetings.value = MeetingsState.Loaded(rows)
                }
            }
        }
    }

    /** One saved meeting for the reader screen. */
    fun openMeeting(id: String) {
        val p = pairing.value ?: return
        detail.value = DetailState.Loading
        scope.launch {
            when (val r = api.session(p.host, p.token, id, p.fingerprint)) {
                is ApiResult.Unauthorized -> { authLost.value = true; detail.value = DetailState.Failed("Pairing was removed on the computer.") }
                is ApiResult.CertMismatch -> { certMismatch.value = true; detail.value = DetailState.Failed("The computer's security certificate changed. Pair again.") }
                is ApiResult.Failed -> detail.value = DetailState.Failed(friendly(r.message))
                is ApiResult.Ok -> detail.value = DetailState.Loaded((meetings.value as? MeetingsState.Loaded)?.rows?.firstOrNull { it.summary.id == id }?.summary, r.value)
            }
        }
    }

    /** The computer renders the export (md, txt, srt, json), so the phone and the desktop always agree. */
    suspend fun export(id: String, fmt: String): ApiResult<String> {
        val p = pairing.value ?: return ApiResult.Failed("Not paired")
        return api.export(p.host, p.token, id, fmt, p.fingerprint)
    }

    private fun friendly(m: String) = if (m.contains("timeout", true) || m.contains("failed to connect", true) || m.contains("unreachable", true))
        "Cannot reach the computer. Check the address and that you are on the same network." else m

    companion object {
        const val DEV_HOST = "10.0.2.2:8700"
        fun urlFor(host: String, fingerprint: String? = null) = "${if (fingerprint != null) "wss" else "ws"}://${normalizeHost(host)}/ws"
    }
}
