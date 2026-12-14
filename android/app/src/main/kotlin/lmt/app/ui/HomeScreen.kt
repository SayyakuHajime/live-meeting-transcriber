package lmt.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lmt.app.LastMeeting
import lmt.app.Pairing
import lmt.session.HomeStatus
import lmt.session.SessionState
import lmt.session.languageLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class HomeActions(
    val onStart: () -> Unit, val onOpenLive: () -> Unit, val onStop: () -> Unit, val onPair: () -> Unit,
    val onRetry: () -> Unit, val onSettings: () -> Unit, val onDevHost: (() -> Unit)?,
)

@Composable
fun HomeScreen(status: HomeStatus, pairing: Pairing?, state: SessionState, last: LastMeeting?, notice: String, actions: HomeActions) {
    Column(Modifier.fillMaxSize().background(Tokens.surface).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp).height(64.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Live Transcriber", color = Tokens.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (pairing != null) GhostButton("Settings", actions.onSettings)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (status == HomeStatus.NotPaired) NotPaired(actions) else {
                ConnectionCard(status, pairing, state, notice, actions)
                LastMeetingCard(status, last)
            }
        }
    }
}

@Composable
private fun NotPaired(actions: HomeActions) {
    Card {
        Text("Pair with your computer", color = Tokens.ink, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, lineHeight = 30.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "Your computer does the listening and the speech recognition. This phone shows the captions live and keeps them on screen while you are in the meeting app.",
            color = Tokens.muted, fontSize = 15.sp, lineHeight = 22.sp,
        )
        Spacer(Modifier.height(16.dp))
        Step(1, "On the computer, open the transcriber's Settings page.")
        Step(2, "Press Pair phone. A QR code and a code appear.")
        Step(3, "Scan the QR code here, or type the code.")
        Spacer(Modifier.height(20.dp))
        PrimaryButton("Pair with your computer", actions.onPair)
    }
    Text(
        "The phone and the computer must be on the same Wi-Fi, or both on Tailscale. Shared dorm or campus Wi-Fi often blocks devices from seeing each other; Tailscale works around that.",
        color = Tokens.muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 4.dp),
    )
    actions.onDevHost?.let { SecondaryButton("Dev: this computer (emulator)", it) }
}

@Composable
private fun ConnectionCard(status: HomeStatus, pairing: Pairing?, state: SessionState, notice: String, a: HomeActions) {
    val name = pairing?.name?.ifEmpty { pairing.host } ?: "your computer"
    val (dot, headline, detail) = when (status) {
        HomeStatus.Connecting -> Triple(Tokens.statusLoading, "Looking for $name…", "Make sure the transcriber is running on the computer.")
        HomeStatus.Unreachable -> Triple(Tokens.statusError, "Can't reach $name", "")
        HomeStatus.AuthLost -> Triple(Tokens.statusError, "Pairing was removed", "$name no longer accepts this phone. Pair again with a new code from its Settings page.")
        HomeStatus.TooNew -> Triple(Tokens.statusError, "Update the app", "The transcriber on $name is newer than this app understands.")
        HomeStatus.EngineLoading -> Triple(Tokens.statusLoading, "Getting ready…", "The speech engine is loading on $name. Start unlocks when it is ready.")
        HomeStatus.EngineOff -> Triple(Tokens.statusLoading, "Speech engine is off", "Start the transcriber on $name, then come back.")
        HomeStatus.EngineError -> Triple(Tokens.statusError, "Speech engine problem", notice.ifEmpty { "The engine on $name reported an error. Check the computer." })
        HomeStatus.Ready -> Triple(Tokens.statusReady, "Ready to transcribe",
            if (notice.startsWith("Start failed")) notice else "Join your call, then press Start. Captions show here and in the notification.")
        HomeStatus.Recording -> Triple(Tokens.statusLive, "Live · ${formatElapsed(state.elapsed)}", "Recording on $name.")
        HomeStatus.NotPaired -> Triple(Tokens.muted, "", "")
    }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(dot); Spacer(Modifier.width(8.dp))
            Text(name, color = Tokens.muted, fontSize = 14.sp, modifier = Modifier.weight(1f, fill = false))
            val lang = languageLabel(state.language)
            if (lang.isNotEmpty() && status in setOf(HomeStatus.Ready, HomeStatus.Recording)) { Spacer(Modifier.width(10.dp)); Chip(lang) }
        }
        Spacer(Modifier.height(14.dp))
        Text(headline, color = Tokens.ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, lineHeight = 32.sp)
        if (detail.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Text(detail, color = Tokens.muted, fontSize = 15.sp, lineHeight = 22.sp) }
        if (status == HomeStatus.Unreachable) {
            Spacer(Modifier.height(8.dp))
            Text("Things to check", color = Tokens.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            for (t in listOf(
                "The transcriber is running on the computer.",
                "Phone and computer are on the same Wi-Fi, or Tailscale is on for both.",
                "Dorm and campus Wi-Fi often isolate devices. Tailscale gets around that.",
                "The address in Settings is the computer's current one.",
            )) Text("•  $t", color = Tokens.muted, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(vertical = 2.dp))
        }
        Spacer(Modifier.height(20.dp))
        when (status) {
            HomeStatus.Ready -> PrimaryButton("Start live", a.onStart)
            HomeStatus.Recording -> {
                PrimaryButton("Open live view", a.onOpenLive); Spacer(Modifier.height(10.dp)); SecondaryButton("Stop recording", a.onStop, danger = true)
            }
            HomeStatus.Unreachable -> {
                PrimaryButton("Retry", a.onRetry); Spacer(Modifier.height(10.dp)); SecondaryButton("Open Settings", a.onSettings)
            }
            HomeStatus.AuthLost -> PrimaryButton("Pair again", a.onPair)
            HomeStatus.Connecting -> PrimaryButton("Start live", a.onStart, enabled = false)
            HomeStatus.EngineLoading, HomeStatus.EngineOff, HomeStatus.EngineError -> {
                PrimaryButton("Start live", a.onStart, enabled = false)
                if (status != HomeStatus.EngineLoading) { Spacer(Modifier.height(10.dp)); SecondaryButton("Retry", a.onRetry) }
            }
            else -> {}
        }
    }
}

@Composable
private fun LastMeetingCard(status: HomeStatus, last: LastMeeting?) {
    if (status in setOf(HomeStatus.Unreachable, HomeStatus.AuthLost, HomeStatus.Connecting, HomeStatus.TooNew)) return
    Text("LAST MEETING", color = Tokens.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
    Card {
        if (last == null) {
            Text("No meetings yet", color = Tokens.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text("Your first one shows up here after you press Start and Stop.", color = Tokens.muted, fontSize = 14.sp, lineHeight = 20.sp)
        } else {
            Text(last.summary.title.ifEmpty { "Untitled meeting" }, color = Tokens.ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(meetingMeta(last), color = Tokens.muted, fontSize = 13.sp)
            if (last.lines.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                for (l in last.lines) Text(l, color = Tokens.ink.copy(alpha = 0.82f), fontSize = 14.sp, lineHeight = 21.sp, maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, fontStyle = FontStyle.Normal, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

internal fun meetingMeta(m: LastMeeting): String {
    val at = Instant.ofEpochSecond(m.summary.started_at.toLong()).atZone(ZoneId.systemDefault())
    val day = when (at.toLocalDate()) {
        LocalDate.now() -> "Today"
        LocalDate.now().minusDays(1) -> "Yesterday"
        else -> at.format(DateTimeFormatter.ofPattern("EEE d MMM"))
    }
    val mins = (m.summary.duration / 60).toInt()
    return "$day ${at.format(DateTimeFormatter.ofPattern("HH:mm"))} · ${if (mins < 1) "under a minute" else "$mins min"} · ${m.summary.words} words"
}
