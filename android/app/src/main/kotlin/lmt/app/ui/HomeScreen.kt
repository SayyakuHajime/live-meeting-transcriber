package lmt.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lmt.app.LastMeeting
import lmt.app.Pairing
import lmt.session.CloudProvider
import lmt.session.EngineMode
import lmt.session.HomeStatus
import lmt.session.SessionState

class HomeActions(
    val onStart: () -> Unit, val onOpenLive: () -> Unit, val onStop: () -> Unit, val onPair: () -> Unit,
    val onRetry: () -> Unit, val onSettings: () -> Unit, val onMeetings: () -> Unit, val onDevHost: (() -> Unit)?,
)

/** "Tailscale", "USB", "Wi-Fi" or "Emulator": the word next to the computer's name. A guess from the address, good enough for a label. */
fun transportLabel(host: String): String {
    val h = host.substringBefore(':')
    return when {
        h == "10.0.2.2" -> "Emulator"
        h == "127.0.0.1" || h.equals("localhost", ignoreCase = true) -> "USB"
        h.startsWith("100.") || h.endsWith(".ts.net") -> "Tailscale"
        else -> "Wi-Fi"
    }
}

/** "name · Transport", but never the same word twice ("This computer · Emulator", not "This computer (emulator) · Emulator"). */
fun computerLabel(name: String, host: String): String {
    val t = transportLabel(host)
    val clean = name.replace(Regex("\\s*\\((emulator|tailscale|wi-?fi)\\)", RegexOption.IGNORE_CASE), "").trim()
    return if (clean.contains(t, ignoreCase = true)) clean else "$clean · $t"
}

/** The words for one state: a headline in the display face, one explanation. One place, so no state is left without either. */
private class Words(val headline: String, val detail: String)

private fun words(status: HomeStatus, name: String, notice: String): Words = when (status) {
    HomeStatus.NotPaired -> Words("Pair with your computer", "Your computer listens and recognises the speech. This phone shows the captions live.")
    HomeStatus.Connecting -> Words("Looking for $name…", "Make sure the transcriber is running on the computer.")
    HomeStatus.Unreachable -> Words("Can't reach $name", "The phone can't find the computer right now.")
    HomeStatus.AuthLost -> Words("Pairing was removed", "$name no longer accepts this phone. Pair again with a new code from its Settings page.")
    HomeStatus.CertMismatch -> Words("Computer certificate changed", "$name is using a new security certificate. Pair again from its Settings page to reconnect.")
    HomeStatus.TooNew -> Words("Update the app", "The transcriber on $name is newer than this app understands.")
    HomeStatus.EngineLoading -> Words("Getting ready…", "The speech engine is loading on $name. The orb lights up when it is ready.")
    HomeStatus.EngineOff -> Words("Speech engine is off", "Start the transcriber on $name, then come back.")
    HomeStatus.EngineError -> Words("Speech engine problem", notice.ifEmpty { "The engine on $name reported an error. Check the computer." })
    HomeStatus.Ready -> Words("Ready when you are", if (notice.startsWith("Start failed")) notice else "Tap the orb to start live captions")
    HomeStatus.Recording -> Words("Live", "")
}

@Composable
fun HomeScreen(
    status: HomeStatus, pairing: Pairing?, state: SessionState, last: LastMeeting?, notice: String, actions: HomeActions,
    engineMode: EngineMode = EngineMode.Laptop, cloudProvider: CloudProvider = CloudProvider.Gemini,
) {
    val (widthDp, heightDp) = windowDp()
    val name = when (engineMode) {
        EngineMode.OnDevice -> "this phone"
        EngineMode.Cloud -> cloudProvider.label
        EngineMode.Laptop -> pairing?.name?.ifEmpty { pairing.host } ?: "your computer"
    }
    val w = words(status, name, notice)
    val sideBySide = widthDp >= 600 && heightDp < 760 || widthDp >= 840
    val compact = heightDp < 480 || widthDp < 340

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        val showMeetingRow = engineMode == EngineMode.Laptop && status !in setOf(HomeStatus.NotPaired, HomeStatus.Unreachable, HomeStatus.AuthLost, HomeStatus.CertMismatch, HomeStatus.Connecting, HomeStatus.TooNew)
        val boxHeight = maxHeight
        val gutter = if (maxWidth < 360.dp) 16.dp else 24.dp
        // the dome is about 42% of the window height (never wider than the window), so it fills tall screens and shrinks on short ones
        val domeMax = (boxHeight * 0.42f * (300f / 210f)).coerceIn(168.dp, if (sideBySide) 360.dp else 460.dp).coerceAtMost(maxWidth - gutter * 2)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = gutter),
        ) {
            // min height = the window, so the quiet meeting row sits at the bottom. The dome sits at a fixed height under the top line,
            // so it stays put when the state (and the amount of text below it) changes.
            Column(Modifier.fillMaxWidth().heightIn(min = boxHeight), verticalArrangement = Arrangement.SpaceBetween) {
                TopLine(status, pairing, name, state, engineMode, cloudProvider, Modifier.padding(top = if (compact) 8.dp else 16.dp))
                // The stage sits in the middle of the free space between the top line and the meeting row, so a short state
                // (ready, connecting) is balanced and a tall one (pairing steps, checklist) simply scrolls.
                if (sideBySide) Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { StageDome(status, state, actions, domeMax, w, name) }
                    Column(Modifier.weight(1f)) { Details(status, name, state, w, actions, centered = false) }
                } else Column(Modifier.fillMaxWidth().padding(vertical = if (compact) 8.dp else 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    StageDome(status, state, actions, domeMax, w, name)
                    Spacer(Modifier.height(if (compact) 8.dp else 20.dp))
                    Details(status, name, state, w, actions, centered = true)
                }
                if (showMeetingRow) MeetingRow(last, actions) else Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun StageDome(status: HomeStatus, state: SessionState, a: HomeActions, maxWidth: Dp, w: Words, name: String) {
    val tap: (() -> Unit)? = when (status) { HomeStatus.Ready -> a.onStart; HomeStatus.Recording -> a.onOpenLive; else -> null }
    val label = when (status) { HomeStatus.Ready -> "Start live captions"; HomeStatus.Recording -> "Open live view"; else -> null }
    val desc = when (status) {
        HomeStatus.Ready -> "Start live captions. Ready on $name."
        HomeStatus.Recording -> "Live captions are running. Open live view."
        else -> w.headline
    }
    val level = maxOf(state.micLevel, state.sysLevel).toFloat()
    Dome(domeModeFor(status), maxWidth = maxWidth, audioLevel = level, onClick = tap, clickLabel = label, description = desc)
}

@Composable
private fun TopLine(status: HomeStatus, pairing: Pairing?, name: String, state: SessionState, engineMode: EngineMode, cloudProvider: CloudProvider, modifier: Modifier) {
    val live = status == HomeStatus.Recording
    val bad = status in setOf(HomeStatus.Unreachable, HomeStatus.AuthLost, HomeStatus.CertMismatch, HomeStatus.EngineError, HomeStatus.TooNew)
    val dot = when { live -> Tokens.vermilion; bad -> MaterialTheme.colorScheme.error; status == HomeStatus.Ready -> Tokens.paper; else -> Tokens.paperDim.copy(alpha = 0.6f) }
    Row(modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(dot, CircleShape))
        Spacer(Modifier.width(8.dp))
        val sourceText = when (engineMode) {
            EngineMode.OnDevice -> "On this phone · Offline"
            EngineMode.Cloud -> "Cloud · ${cloudProvider.label}"
            EngineMode.Laptop -> if (pairing == null) "Live Transcriber" else computerLabel(name, pairing.host)
        }
        val label = (if (live) "Live · " else "") + sourceText
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Tokens.paperDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        val lang = languageShort(state.language)
        Spacer(Modifier.width(12.dp))
        if (lang.isNotEmpty() && status in setOf(HomeStatus.Ready, HomeStatus.Recording, HomeStatus.EngineLoading)) Text(lang, style = MonoLabel, color = Tokens.paperDim)
    }
}

/** Everything under (or beside) the dome: headline, explanation, the actions for this state, and the quiet last-meeting row. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Details(status: HomeStatus, name: String, state: SessionState, w: Words, a: HomeActions, centered: Boolean) {
    val align = if (centered) TextAlign.Center else TextAlign.Start
    val h = if (centered) Alignment.CenterHorizontally else Alignment.Start
    val compact = windowDp().second < 480
    Column(Modifier.fillMaxWidth(), horizontalAlignment = h) {
        Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = h) {
            if (status == HomeStatus.Recording) {
                Text(formatElapsed(state.elapsed), style = MaterialTheme.typography.displayMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Medium, fontSize = if (compact) 32.sp else 44.sp, lineHeight = 52.sp, letterSpacing = (-1).sp),
                    color = Tokens.paper, textAlign = align, modifier = Modifier.semantics { heading() })
            } else {
                Text(w.headline, style = MaterialTheme.typography.headlineMedium.copy(fontSize = if (compact) 22.sp else 28.sp, lineHeight = if (compact) 28.sp else 34.sp, fontWeight = FontWeight.SemiBold),
                    color = Tokens.paper, textAlign = align, modifier = Modifier.semantics { heading() })
                if (w.detail.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(w.detail, style = MaterialTheme.typography.bodyLarge, color = Tokens.paperDim, textAlign = align)
                }
            }
        }
        when (status) {
            HomeStatus.Ready -> {
                if (state.language == "mix") {
                    Spacer(Modifier.height(18.dp))
                    LanguageInkPills()
                }
            }
            HomeStatus.Recording -> {
                LastLines(state, centered)
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tonal(Icons.Rounded.Subtitles, "Live view", a.onOpenLive)
                    Tonal(Icons.Rounded.Stop, "Stop", a.onStop)
                }
            }
            HomeStatus.NotPaired -> {
                Spacer(Modifier.height(20.dp))
                Primary(Icons.Rounded.QrCodeScanner, "Pair with your computer", a.onPair)
                Spacer(Modifier.height(24.dp))
                Steps()
                a.onDevHost?.let { TextButton(it, Modifier.heightIn(min = 48.dp)) { Text("Dev: this computer (emulator)") } }
            }
            HomeStatus.Unreachable -> {
                Spacer(Modifier.height(16.dp))
                Checklist()
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Primary(Icons.Rounded.Refresh, "Retry", a.onRetry, fill = false)
                    TextButton(a.onSettings, Modifier.heightIn(min = 48.dp)) { Text("Settings") }
                }
            }
            HomeStatus.AuthLost, HomeStatus.CertMismatch -> { Spacer(Modifier.height(20.dp)); Primary(Icons.Rounded.QrCodeScanner, "Pair again", a.onPair) }
            HomeStatus.EngineOff, HomeStatus.EngineError -> { Spacer(Modifier.height(20.dp)); Primary(Icons.Rounded.Refresh, "Retry", a.onRetry, fill = false) }
            else -> {}
        }
    }
}

@Composable
private fun LastLines(state: SessionState, centered: Boolean) {
    val lines = state.segments.takeLast(2)
    val partial = state.partial.values.firstOrNull { it.isNotEmpty() }
    if (lines.isEmpty() && partial == null) return
    Spacer(Modifier.height(16.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        for (s in lines) Text(s.text, style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.Normal), color = langColor(s.lang),
            textAlign = if (centered) TextAlign.Center else TextAlign.Start, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (partial != null) Text(partial + "▍", style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.Normal), color = Tokens.paperDim,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Language codes for the top line: the engine reports `mix`, `en-US`, `ja-JP` or `auto`. */
fun languageShort(language: String): String = when (language) {
    "mix" -> "ID · JA · EN"; "id-ID", "id" -> "ID"; "en-US", "en" -> "EN"; "ja-JP", "ja" -> "JA"; "auto" -> "AUTO"; else -> language.uppercase().take(8)
}

fun langColor(lang: String): Color = when (lang) { "ja" -> Tokens.rose; "en" -> Tokens.sky; else -> Tokens.paper }

@Composable
private fun Steps() {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("HOW IT WORKS", style = MonoLabel, color = Tokens.paperDim, modifier = Modifier.padding(bottom = 4.dp))
        for ((i, t) in listOf(
            "On the computer, open the transcriber's Settings page.",
            "Press Pair phone. A QR code and a code appear.",
            "Scan the QR code here, or type the code.",
        ).withIndex()) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}", style = MonoLabel.copy(fontSize = 13.sp), color = Tokens.rose, modifier = Modifier.width(28.dp))
            Text(t, style = MaterialTheme.typography.bodyLarge, color = Tokens.paper, modifier = Modifier.weight(1f))
        }
        Text("The phone and the computer must be on the same Wi-Fi, or both on Tailscale. Shared dorm or campus Wi-Fi often blocks devices from seeing each other; Tailscale works around that.",
            style = MaterialTheme.typography.bodyMedium, color = Tokens.paperDim, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun Checklist() {
    Column(Modifier.fillMaxWidth()) {
        Text("THINGS TO CHECK", style = MonoLabel, color = Tokens.paperDim, modifier = Modifier.padding(bottom = 4.dp))
        for (t in listOf(
            "The transcriber is running on the computer.",
            "Phone and computer are on the same Wi-Fi, or Tailscale is on for both.",
            "Dorm and campus Wi-Fi often isolate devices. Tailscale gets around that.",
            "The address in Settings is the computer's current one.",
        )) Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp).padding(top = 2.dp), tint = Tokens.rose)
            Spacer(Modifier.width(8.dp))
            Text(t, style = MaterialTheme.typography.bodyMedium, color = Tokens.paper)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Primary(icon: ImageVector, label: String, onClick: () -> Unit, fill: Boolean = true) {
    val colors = if (fill) ButtonDefaults.buttonColors(containerColor = Tokens.paper, contentColor = Tokens.inkOnLight)
    else ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = Tokens.paper)
    Button(onClick, shapes = ButtonDefaults.shapes(), colors = colors, modifier = Modifier.heightIn(min = 56.dp), contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight)) {
        Icon(icon, null, Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MediumContainerHeight)))
        Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(ButtonDefaults.MediumContainerHeight)))
        Text(label, style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Tonal(icon: ImageVector, label: String, onClick: () -> Unit) =
    FilledTonalButton(onClick, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = Tokens.paper)) {
        Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(label, style = MaterialTheme.typography.labelLarge)
    }

/** The previous meeting as one quiet line under a hairline, not a card. */
@Composable
private fun MeetingRow(last: LastMeeting?, a: HomeActions) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = Tokens.alphaHairline)))
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Open meetings", onClick = a.onMeetings).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (last == null) Column(Modifier.weight(1f)) {
                Text("No meetings yet", style = MaterialTheme.typography.titleMedium, color = Tokens.paper)
                Text("Finished sessions appear here.", style = MaterialTheme.typography.bodyMedium, color = Tokens.paperDim)
            } else Column(Modifier.weight(1f)) {
                Text("LAST MEETING", style = MonoLabel.copy(fontSize = 10.sp), color = Tokens.paperDim)
                Text(last.summary.title.ifEmpty { "Untitled meeting" }, style = MaterialTheme.typography.titleMedium, color = Tokens.paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(meetingWhen(last.summary.started_at) + " · " + meetingDuration(last.summary.duration), style = MaterialTheme.typography.bodyMedium, color = Tokens.paperDim, maxLines = 1)
                last.lines.lastOrNull()?.takeIf { it.isNotBlank() }?.let { preview ->
                    Spacer(Modifier.height(4.dp))
                    Text(preview, style = MaterialTheme.typography.bodySmall, color = Tokens.paper.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.Rounded.ChevronRight, null, Modifier.padding(start = 8.dp).size(20.dp), tint = Tokens.paperDim)
        }
    }
}

/** Playful colour-coded ink dots showing the three active caption languages in mixed mode. */
@Composable
private fun LanguageInkPills() {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        for ((code, color) in listOf("ID" to Tokens.paper, "JA · ふりがな" to Tokens.rose, "EN" to Tokens.sky)) {
            Row(
                Modifier.background(Tokens.sumiRaised, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(7.dp).background(color, CircleShape))
                Text(code, style = MonoLabel.copy(fontSize = 11.sp), color = color)
            }
        }
    }
}
