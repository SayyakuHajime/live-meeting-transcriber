package lmt.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import android.os.Build
import lmt.app.Repository
import lmt.session.Connection
import lmt.session.HomeStatus
import lmt.session.PairLink
import lmt.session.homeStatus

private enum class Screen { Home, Pair, Live, Settings }

/** Four screens, one back stack of depth one: everything returns to Home. */
@Composable
fun LmtRoot(repo: Repository, debuggable: Boolean, version: String, pendingLink: PairLink?, onLinkShown: () -> Unit, onStartLive: () -> Unit) {
    var screen by rememberSaveable { mutableStateOf(Screen.Home.name) }
    val current = Screen.valueOf(screen)
    val state by repo.state.collectAsState()
    val pairing by repo.pairing.collectAsState()
    val authLost by repo.authLost.collectAsState()
    val last by repo.last.collectAsState()
    val notice by repo.notice.collectAsState()
    val status = homeStatus(pairing != null, authLost, state)

    // A deep link always opens the pairing screen so the user confirms it.
    var link by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver<PairLink?, String>(
        save = { it?.let { l -> "lmt://pair?host=${java.net.URLEncoder.encode(l.host, "UTF-8")}&code=${l.code}&id=${l.serverId.orEmpty()}" } ?: "" },
        restore = { PairLink.parse(it) })) { mutableStateOf<PairLink?>(null) }
    LaunchedEffect(pendingLink) { if (pendingLink != null) { link = pendingLink; screen = Screen.Pair.name; onLinkShown() } }

    LaunchedEffect(state.connection, state.recording, pairing) { if (state.connection == Connection.Connected && !state.recording) repo.refreshLast() }
    BackHandler(current != Screen.Home) { screen = Screen.Home.name }

    when (current) {
        Screen.Home -> HomeScreen(status, pairing, state, last, state.notice.ifEmpty { notice }, HomeActions(
            onStart = { onStartLive(); repo.control(true); screen = Screen.Live.name },
            onOpenLive = { screen = Screen.Live.name },
            onStop = { repo.control(false) },
            onPair = { link = null; screen = Screen.Pair.name },
            onRetry = { repo.connect() },
            onSettings = { screen = Screen.Settings.name },
            onDevHost = if (debuggable) ({ repo.useEmulatorHost() }) else null,
        ))
        Screen.Live -> ViewerScreen(if (notice.isNotEmpty() && state.notice.isEmpty()) state.copy(notice = notice, noticeIsError = true) else state, pairing?.name.orEmpty(), onBack = { screen = Screen.Home.name }, onStart = { onStartLive(); repo.control(true) }, onStop = { repo.control(false) })
        Screen.Pair -> PairScreen(link,
            onPair = { host, code, id -> repo.pair(host, code, id, Build.MODEL ?: "Android phone") },
            onBack = { screen = Screen.Home.name }, onDone = { link = null; screen = Screen.Home.name })
        Screen.Settings -> SettingsScreen(pairing, status, version, onBack = { screen = Screen.Home.name },
            onPairAgain = { link = null; screen = Screen.Pair.name }, onUnpair = { repo.unpair(); screen = Screen.Home.name })
    }
}
