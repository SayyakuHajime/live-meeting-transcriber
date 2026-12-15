package lmt.app.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import lmt.app.Repository
import lmt.session.Connection
import lmt.session.EngineMode
import lmt.session.HomeStatus
import lmt.session.PairLink
import lmt.session.homeStatus

private enum class Dest(val label: String, val icon: ImageVector?, val iconOff: ImageVector?) {
    Home("Home", Icons.Rounded.Home, Icons.Outlined.Home),
    Meetings("Meetings", Icons.Rounded.Subtitles, Icons.Outlined.Subtitles),
    Settings("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
    Pair("Pair", null, null),     // full screen, no navigation
    Live("Live", null, null),     // full screen, no navigation
    Meeting("Meeting", null, null), // a saved meeting being read, full screen
}

private val Tabs = listOf(Dest.Home, Dest.Meetings, Dest.Settings)

/**
 * The shell: three tabs (Home, Meetings, Settings) with a bottom bar on phones and a rail from 600 dp wide, and two full-screen
 * destinations (Pair, Live) that hide the navigation. Layout follows the window, not the display, so split-screen and floating windows adapt.
 */
@Composable
fun LmtRoot(
    repo: Repository, debuggable: Boolean, version: String, pendingLink: PairLink?, onLinkShown: () -> Unit,
    pendingOpenLive: Boolean = false, onOpenLiveHandled: () -> Unit = {},
    onStartLive: () -> Unit, onEnsureMic: ((() -> Unit) -> Unit) = { it() }, debugStatus: HomeStatus? = null,
) {
    var screen by rememberSaveable { mutableStateOf(Dest.Home.name) }
    var previousTab by rememberSaveable { mutableStateOf(Dest.Home.name) }
    var meetingId by rememberSaveable { mutableStateOf("") }
    var pendingCloudStart by remember { mutableStateOf<(() -> Unit)?>(null) }
    val current = Dest.valueOf(screen)
    val state by repo.state.collectAsState()
    val pairing by repo.pairing.collectAsState()
    val engineMode by repo.engineMode.collectAsState()
    val standaloneLang by repo.standaloneLang.collectAsState()
    val cloudProvider by repo.cloudProvider.collectAsState()
    val cloudHasKey by repo.cloudHasKey.collectAsState()
    val authLost by repo.authLost.collectAsState()
    val certMismatch by repo.certMismatch.collectAsState()
    val last by repo.last.collectAsState()
    val notice by repo.notice.collectAsState()
    val meetings by repo.meetings.collectAsState()
    val detail by repo.detail.collectAsState()
    val textScale by repo.textScale.collectAsState()
    val standalone = engineMode != EngineMode.Laptop
    val status = (if (debuggable) debugStatus else null) ?: homeStatus(pairing != null, authLost, state, certMismatch, standalone = standalone)

    fun go(d: Dest) { if (d in Tabs) previousTab = d.name; screen = d.name }

    /** Starts a caption session respecting mic permissions and the mandatory per-session Cloud privacy warning (D6). */
    fun requestStart(openLiveAfter: Boolean) {
        val launchSession = {
            onStartLive()
            repo.control(true)
            if (openLiveAfter) go(Dest.Live)
        }
        when (engineMode) {
            EngineMode.Laptop -> launchSession()
            EngineMode.OnDevice -> onEnsureMic(launchSession)
            EngineMode.Cloud -> pendingCloudStart = { onEnsureMic(launchSession) }
        }
    }

    // A deep link always opens the pairing screen so the user confirms it.
    var link by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver<PairLink?, String>(
        save = {
            it?.let { l ->
                val fpPart = if (l.fingerprint != null) "&fp=${l.fingerprint}" else ""
                "lmt://pair?host=${java.net.URLEncoder.encode(l.host, "UTF-8")}&code=${l.code}&id=${l.serverId.orEmpty()}$fpPart"
            } ?: ""
        },
        restore = { PairLink.parse(it) })) { mutableStateOf<PairLink?>(null) }
    LaunchedEffect(pendingLink) { if (pendingLink != null) { link = pendingLink; go(Dest.Pair); onLinkShown() } }
    LaunchedEffect(pendingOpenLive) { if (pendingOpenLive) { go(Dest.Live); onOpenLiveHandled() } }

    LaunchedEffect(state.connection, state.recording, pairing) { if (state.connection == Connection.Connected && !state.recording) repo.refreshLast() }
    LaunchedEffect(current, state.connection, pairing, state.recording) {
        if (current == Dest.Meetings && state.connection == Connection.Connected) repo.refreshMeetings()
    }
    BackHandler(current != Dest.Home) { go(if (current == Dest.Meeting) Dest.Meetings else if (current in Tabs) Dest.Home else Dest.valueOf(previousTab)) }

    val fullScreen = current == Dest.Pair || current == Dest.Live || current == Dest.Meeting
    val (widthDp, heightDp) = windowDp()
    val layout = when {
        fullScreen -> NavigationSuiteType.None
        widthDp >= 600 || heightDp < 420 -> NavigationSuiteType.NavigationRail   // a short window has no height to spare for a bottom bar
        else -> NavigationSuiteType.NavigationBar
    }

    val itemColors = NavigationSuiteDefaults.itemColors(
        navigationBarItemColors = NavigationBarItemDefaults.colors(
            selectedIconColor = Tokens.inkOnLight, selectedTextColor = Tokens.paper, indicatorColor = Tokens.paper,
            unselectedIconColor = Tokens.paperDim, unselectedTextColor = Tokens.paperDim),
        navigationRailItemColors = NavigationRailItemDefaults.colors(
            selectedIconColor = Tokens.inkOnLight, selectedTextColor = Tokens.paper, indicatorColor = Tokens.paper,
            unselectedIconColor = Tokens.paperDim, unselectedTextColor = Tokens.paperDim),
    )
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            for (d in Tabs) item(
                selected = current == d, onClick = { go(d) },
                icon = { Icon(if (current == d) d.icon!! else d.iconOff!!, contentDescription = null) },
                label = { Text(d.label) },
                colors = itemColors,
            )
        },
        layoutType = layout,
        containerColor = MaterialTheme.colorScheme.background,
        navigationSuiteColors = NavigationSuiteDefaults.colors(
            navigationBarContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            navigationRailContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        when (current) {
            Dest.Home -> HomeScreen(status, pairing, state, last, state.notice.ifEmpty { notice }, HomeActions(
                onStart = { requestStart(openLiveAfter = true) },
                onOpenLive = { go(Dest.Live) },
                onStop = { repo.control(false) },
                onPair = { link = null; go(Dest.Pair) },
                onRetry = { repo.connect() },
                onSettings = { go(Dest.Settings) },
                onMeetings = { go(Dest.Meetings) },
                onDevHost = if (debuggable) ({ repo.useEmulatorHost() }) else null,
            ), engineMode = engineMode, cloudProvider = cloudProvider)
            Dest.Meetings -> MeetingsScreen(status, pairing?.name.orEmpty(), meetings, onRefresh = repo::refreshMeetings, onPair = { link = null; go(Dest.Pair) },
                onOpen = { id -> meetingId = id; repo.openMeeting(id); previousTab = Dest.Meetings.name; screen = Dest.Meeting.name })
            Dest.Meeting -> MeetingDetailScreen(detail, meetingId, textScale, onBack = { go(Dest.Meetings) }, onRetry = { repo.openMeeting(meetingId) }, export = repo::export)
            Dest.Settings -> SettingsScreen(
                pairing, status, state.language, version, debuggable, textScale, repo::setTextScale,
                onPairAgain = { link = null; go(Dest.Pair) }, onUnpair = { repo.unpair(); go(Dest.Home) }, onUpdateHost = repo::updateHost,
                engineMode = engineMode, onEngineMode = repo::setEngineMode,
                standaloneLang = standaloneLang, onStandaloneLang = repo::setStandaloneLang,
                cloudProvider = cloudProvider, onCloudProvider = repo::setCloudProvider,
                cloudHasKey = cloudHasKey, onSaveCloudKey = repo::saveCloudApiKey,
            )
            Dest.Live -> ViewerScreen(if (notice.isNotEmpty() && state.notice.isEmpty()) state.copy(notice = notice, noticeIsError = true) else state, pairing?.name.orEmpty(),
                textScale, repo::setTextScale, onBack = { go(Dest.valueOf(previousTab)) }, onStart = { requestStart(openLiveAfter = false) }, onStop = { repo.control(false) })
            Dest.Pair -> PairScreen(link,
                onProbe = repo::probeHost,
                onPair = { host, code, id, fp -> repo.pair(host, code, id, Build.MODEL ?: "Android phone", fp) },
                onBack = { go(Dest.valueOf(previousTab)) }, onDone = { link = null; go(Dest.Home) })
        }
    }

    // Mandatory per-session privacy warning before sending microphone audio to a cloud provider (Roadmap D6 / A3d).
    pendingCloudStart?.let { proceed ->
        AlertDialog(
            onDismissRequest = { pendingCloudStart = null },
            containerColor = Tokens.sumiRaised, titleContentColor = Tokens.paper, textContentColor = Tokens.paperDim,
            title = { Text("Send audio to ${cloudProvider.label}?", style = MaterialTheme.typography.headlineSmall) },
            text = { Text("${cloudProvider.privacyNote}\n\n${cloudProvider.costNote}") },
            confirmButton = {
                TextButton({ pendingCloudStart = null; proceed() }) { Text("Start cloud session", color = Tokens.vermilion) }
            },
            dismissButton = {
                TextButton({ pendingCloudStart = null }) { Text("Cancel", color = Tokens.paper) }
            },
        )
    }
}
