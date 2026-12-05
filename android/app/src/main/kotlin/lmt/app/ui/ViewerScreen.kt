package lmt.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import lmt.session.Connection
import lmt.session.SessionState

private fun langColor(lang: String) = when (lang) { "ja" -> Tokens.langJa; "en" -> Tokens.langEn; else -> Tokens.ink }
private fun speakerColor(key: String) = when {
    key == "you" -> Tokens.speakerYou
    key == "others" -> Tokens.speakerOthers
    else -> Tokens.speakerPalette[(key.substringAfterLast(':').toIntOrNull() ?: 1).mod(Tokens.speakerPalette.size)]
}

fun formatElapsed(seconds: Double): String {
    val s = seconds.toInt().coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}

@Composable
fun ViewerScreen(state: SessionState, host: String, onHost: (String) -> Unit, onStart: () -> Unit, onStop: () -> Unit) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val paragraphs = remember(state.segments) { state.paragraphs() }
    val partials = state.partial.filterValues { it.isNotEmpty() }
    var following by remember { mutableStateOf(true) }
    var editHost by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    val atEnd by remember { derivedStateOf { !list.canScrollForward } }
    // Follow the newest line until the user scrolls away; reaching the end again resumes following.
    LaunchedEffect(atEnd, list.isScrollInProgress) { if (atEnd) following = true else if (list.isScrollInProgress) following = false }
    val itemCount = paragraphs.size + if (partials.isNotEmpty()) 1 else 0
    LaunchedEffect(itemCount, partials, state.segments.size) {
        if (following && itemCount > 0) list.scrollToItem(itemCount - 1, Int.MAX_VALUE)
    }

    Column(Modifier.fillMaxSize().background(Tokens.surface).windowInsetsPadding(WindowInsets.statusBars)) {
        Header(state, host, onEditHost = { editHost = true })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (paragraphs.isEmpty() && partials.isEmpty()) EmptyHint(state)
            LazyColumn(
                Modifier.fillMaxSize().fadeTopEdge(), list,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(paragraphs.size, key = { paragraphs[it].key }) { i ->
                    val p = paragraphs[i]
                    Column {
                        SpeakerHeader(state.speakerName(p.speaker), speakerColor(p.speaker), Modifier.padding(bottom = 4.dp))
                        for (s in p.segments) Column(Modifier.padding(bottom = 2.dp)) {
                            RubyCaptionText(s.text, s.ruby, langColor(s.lang), Tokens.typeBody.sp)
                            if (s.lang == "ja" && s.romaji.isNotEmpty())
                                Text(s.romaji, color = Tokens.muted, fontSize = 12.sp, fontStyle = FontStyle.Italic, lineHeight = 18.sp)
                        }
                    }
                }
                if (partials.isNotEmpty()) item(key = "partial") {
                    Column {
                        for ((ch, text) in partials)
                            Text("$text▍", color = Tokens.muted, fontSize = Tokens.typeBody.sp, lineHeight = (Tokens.typeBody * Tokens.typeLineHeight).sp,
                                modifier = Modifier.padding(top = if (ch == "mic") 4.dp else 0.dp))
                    }
                }
            }
            if (!following && itemCount > 0)
                JumpToLive({ following = true; scope.launch { list.animateScrollToItem(itemCount - 1, Int.MAX_VALUE) } },
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
        }
        if (state.notice.isNotEmpty())
            Text(state.notice, color = if (state.noticeIsError) Tokens.danger else Tokens.muted, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.recording) StopPill(onStop) else StartPill(onStart, enabled = state.connection == Connection.Connected && state.engineStatus == "ready")
            Spacer(Modifier.weight(1f))
            GhostButton("Copy", {
                clipboard.setText(AnnotatedString(paragraphs.joinToString("\n\n") { p ->
                    state.speakerName(p.speaker) + "\n" + p.segments.joinToString("\n") { it.text }
                }))
            })
        }
    }
    if (editHost) HostDialog(host, onDismiss = { editHost = false }, onSave = { onHost(it); editHost = false })
}

/** Soft fade so lines scrolling off the top never clip harshly. */
private fun Modifier.fadeTopEdge(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, endY = 28.dp.toPx()), blendMode = BlendMode.DstIn)
}

@Composable
private fun Header(state: SessionState, host: String, onEditHost: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        val (color, label) = when {
            state.connection != Connection.Connected -> Tokens.statusLoading to if (state.connection == Connection.Connecting) "Connecting…" else "Offline"
            state.recording -> Tokens.statusLive to "Live ${formatElapsed(state.elapsed)}"
            state.engineStatus == "ready" -> Tokens.statusReady to "Ready"
            state.engineStatus == "error" -> Tokens.statusError to "Engine error"
            else -> Tokens.statusLoading to "Loading engine…"
        }
        StatusDot(color); Spacer(Modifier.width(8.dp))
        Text(label, color = Tokens.ink, fontSize = 14.sp)
        if (state.recording) { Spacer(Modifier.width(8.dp)); LatencyPill(state.lag) }
        Spacer(Modifier.weight(1f))
        Text(host, color = Tokens.muted, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onEditHost).padding(8.dp))
    }
}

@Composable
private fun EmptyHint(state: SessionState) {
    val text = when {
        state.protocolTooNew -> "This app is older than the transcriber. Update the app."
        state.connection != Connection.Connected -> "Looking for the transcriber on your computer. Tap the address at the top right to change it."
        state.recording -> "Listening…"
        else -> "Press Start, or start recording on the computer."
    }
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { Text(text, color = Tokens.muted, fontSize = 14.sp) }
}

@Composable
private fun HostDialog(host: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf(host) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transcriber address") },
        text = { OutlinedTextField(value, { value = it }, singleLine = true, label = { Text("host:port") }) },
        confirmButton = { TextButton({ onSave(value) }) { Text("Connect") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
