package lmt.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.ClipData
import android.content.ClipboardManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import lmt.session.Connection
import lmt.session.SessionState

fun formatElapsed(seconds: Double): String {
    val s = seconds.toInt().coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}

val TextScales = listOf(0.85f, 1f, 1.2f, 1.45f)
val TextScaleNames = listOf("small", "normal", "large", "extra large")

/**
 * The live view: captions as large type on sumi black, nothing else competing with them. Newest line at the bottom in full strength,
 * older lines fade upward; Japanese is rose with furigana and romaji, English sky. A slim level meter shows the room is being heard.
 */
@Composable
fun ViewerScreen(state: SessionState, computer: String, textScaleIx: Int, onTextScale: (Int) -> Unit, onBack: () -> Unit, onStart: () -> Unit, onStop: () -> Unit) {
    val (widthDp, heightDp) = windowDp()
    val compact = heightDp < 480 || widthDp < 340
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val paragraphs = remember(state.segments) { state.paragraphs() }
    val segIndexById = remember(state.segments) {
        HashMap<Int, Int>(state.segments.size * 2).apply {
            state.segments.forEachIndexed { idx, seg -> put(seg.id, idx) }
        }
    }
    val partials = state.partial.filterValues { it.isNotEmpty() }
    var following by remember { mutableStateOf(true) }
    val scaleIx = textScaleIx.coerceIn(0, TextScales.lastIndex)
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val size = (if (compact) 18f else 23f) * TextScales[scaleIx]
    var feedback by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(feedback) {
        if (feedback.isNotEmpty()) { delay(1800); feedback = ""; copied = false }
    }

    val atEnd by remember { derivedStateOf { !list.canScrollForward } }
    // Follow the newest line until the user scrolls away; reaching the end again resumes following.
    LaunchedEffect(atEnd, list.isScrollInProgress) { if (atEnd) following = true else if (list.isScrollInProgress) following = false }
    val itemCount = paragraphs.size + if (partials.isNotEmpty()) 1 else 0
    val lastIndex = state.segments.size - 1
    LaunchedEffect(itemCount, partials, state.segments.size) {
        if (following && itemCount > 0) list.scrollToItem(itemCount - 1, Int.MAX_VALUE)
    }

    // For TalkBack: announce the newest finished sentence at most every 4 s, never the words still changing.
    val lastFinal by rememberUpdatedState(state.segments.lastOrNull()?.let { state.speakerName(it.speaker) + ": " + it.text }.orEmpty())
    var announce by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { while (true) { delay(4000); if (lastFinal != announce) announce = lastFinal } }

    val cycleSize = {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val next = (scaleIx + 1) % TextScales.size
        onTextScale(next)
        feedback = "Text size: ${TextScaleNames[next]}"
    }
    val copyTranscript = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        val text = paragraphs.joinToString("\n\n") { p ->
            state.speakerName(p.speaker) + "\n" + p.segments.joinToString("\n") { it.text }
        }
        if (text.isEmpty()) {
            feedback = "Nothing to copy yet"
        } else {
            val cm = context.getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("Transcript", text))
            copied = true
            feedback = "Copied transcript"
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.statusBars)) {
        TopBar(state, compact, onBack)
        LevelMeter(state, Modifier.padding(horizontal = 16.dp).padding(bottom = if (compact) 4.dp else 8.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (paragraphs.isEmpty() && partials.isEmpty()) EmptyHint(state)
            LazyColumn(
                Modifier.fillMaxSize().fadeTopEdge(), list,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 14.dp else 26.dp),
            ) {
                items(paragraphs.size, key = { paragraphs[it].key }) { i ->
                    val p = paragraphs[i]
                    ParagraphBlock(p.speaker, state.speakerName(p.speaker), p.segments, size) { seg ->
                        // older sentences fade: O(1) lookup via segIndexById instead of O(N) linear scan
                        val fromEnd = lastIndex - (segIndexById[seg.id] ?: lastIndex) + if (partials.isNotEmpty()) 1 else 0
                        (1f - 0.12f * fromEnd).coerceAtLeast(0.5f)
                    }
                }
                if (partials.isNotEmpty()) item(key = "partial") {
                    Column {
                        for ((_, text) in partials)
                            Text("$text▍", color = Tokens.paperDim, fontFamily = Fraunces, fontSize = size.sp, lineHeight = (size * 1.3f).sp)
                    }
                }
            }
            // read by TalkBack only; announces at most every few seconds
            Box(Modifier.size(1.dp).align(Alignment.TopStart).semantics { contentDescription = announce; liveRegion = LiveRegionMode.Polite })
            if (!following && itemCount > 0)
                JumpPill({ following = true; scope.launch { list.animateScrollToItem(itemCount - 1, Int.MAX_VALUE) } },
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
            if (feedback.isNotEmpty())
                Box(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = if (!following && itemCount > 0) 64.dp else 12.dp)
                        .clip(CircleShape).background(Tokens.sumiHigh).border(1.dp, Color.White.copy(alpha = Tokens.alphaHairlineStrong), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
                ) { Text(feedback, style = MonoLabel, color = Tokens.paper) }
        }
        if (state.notice.isNotEmpty())
            Text(state.notice, color = if (state.noticeIsError) MaterialTheme.colorScheme.error else Tokens.paperDim, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp))
        // One-handed bottom thumb dock: primary Start/Stop pill + reachable Aa & Copy actions.
        Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp), contentAlignment = Alignment.Center) {
            Row(Modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.recording) BigPill("Stop", "Stop recording", Tokens.sumiHigh, Tokens.paper, compact, {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress); onStop()
                }, Modifier.weight(1f)) {
                    Box(Modifier.size(14.dp).background(Tokens.paper, RoundedCornerShape(3.dp)))
                } else BigPill("Start live", "Start recording", Tokens.vermilion, Color.White, compact, {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress); onStart()
                }, Modifier.weight(1f),
                    enabled = state.connection == Connection.Connected && state.engineStatus == "ready") {
                    Box(Modifier.size(14.dp).background(Tokens.vermilion, CircleShape))
                }
                DockIconButton(
                    icon = Icons.Rounded.FormatSize,
                    description = "Text size, ${TextScaleNames[scaleIx]}. Tap to change.",
                    compact = compact,
                    onClick = cycleSize,
                )
                DockIconButton(
                    icon = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    description = "Copy transcript",
                    compact = compact,
                    tint = if (copied) Tokens.rose else Tokens.paper,
                    onClick = copyTranscript,
                )
            }
        }
    }
}

@Composable
private fun DockIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    compact: Boolean,
    tint: Color = Tokens.paper,
    onClick: () -> Unit,
) {
    val h = if (compact) 52.dp else 64.dp
    Box(
        Modifier.size(h).clip(CircleShape).background(Tokens.sumiHigh)
            .border(1.dp, Color.White.copy(alpha = Tokens.alphaHairline), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = tint)
    }
}

/** The one big action, pill-shaped with its glyph in a dark disc at the trailing edge. */
@Composable
private fun BigPill(label: String, description: String, container: Color, content: Color, compact: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, glyph: @Composable () -> Unit) {
    val h = if (compact) 52.dp else 64.dp
    Row(
        modifier.height(h).alpha(if (enabled) 1f else 0.4f).clip(CircleShape).background(container)
            .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics { contentDescription = description; role = Role.Button }
            .padding(start = 24.dp, end = if (compact) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = content, fontFamily = DmSans, fontWeight = FontWeight.SemiBold, fontSize = if (compact) 16.sp else 18.sp, modifier = Modifier.weight(1f))
        Box(Modifier.size(h - 16.dp).background(Tokens.sumi, CircleShape), contentAlignment = Alignment.Center) { glyph() }
    }
}

@Composable
private fun TopBar(state: SessionState, compact: Boolean, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(if (compact) 48.dp else 56.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to home", tint = Tokens.paper) }
        val live = state.recording && state.connection == Connection.Connected
        val (dot, label) = when {
            state.connection != Connection.Connected -> Tokens.paperDim to if (state.connection == Connection.Connecting) "CONNECTING" else "OFFLINE"
            live -> Tokens.vermilion to "LIVE  ${formatElapsed(state.elapsed)}"
            state.engineStatus == "ready" -> Tokens.paper to "READY"
            state.engineStatus == "error" -> MaterialTheme.colorScheme.error to "ENGINE ERROR"
            else -> Tokens.paperDim to "LOADING ENGINE"
        }
        Row(Modifier.weight(1f).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(dot, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(label, style = MonoLabel.copy(fontSize = 12.sp), color = if (live) Tokens.vermilion else Tokens.paper, maxLines = 1)
            if (live && !compact) { Spacer(Modifier.width(10.dp)); Text("%.1fs".format(state.lag), style = MonoLabel, color = Tokens.paperDim) }
        }
    }
}

/** A slim bilingual-ink waveform (rose → paper → sky, vermilion on peaks) using a zero-allocation ring buffer. */
@Composable
private fun LevelMeter(state: SessionState, modifier: Modifier = Modifier) {
    val ring = remember { FloatArray(48) }
    var head by remember { mutableStateOf(0) }
    LaunchedEffect(state.micLevel, state.sysLevel, state.elapsed, state.recording) {
        ring[head] = if (state.recording) maxOf(state.micLevel, state.sysLevel).toFloat().coerceIn(0f, 1f) else 0f
        head = (head + 1) % ring.size
    }
    Canvas(modifier.fillMaxWidth().height(24.dp).semantics { contentDescription = "" }) {
        val n = ring.size
        val gap = 3.dp.toPx()
        val bw = ((size.width - gap * (n - 1)) / n).coerceAtLeast(1f)
        val curHead = head
        for (i in 0 until n) {
            val v = ring[(curHead + i) % n]
            val h = (3.dp.toPx() + v * (size.height - 3.dp.toPx())).coerceAtMost(size.height)
            val t = i / (n - 1f)
            val base = when {
                v > 0.85f -> Tokens.vermilion
                t < 0.38f -> Tokens.rose
                t < 0.68f -> Tokens.paper
                else -> Tokens.sky
            }
            val alpha = if (v > 0.03f) 0.35f + 0.65f * t else 0.14f + 0.12f * t
            drawRoundRect(base.copy(alpha = alpha), Offset(i * (bw + gap), (size.height - h) / 2f), Size(bw, h), CornerRadius(bw / 2f))
        }
    }
}

@Composable
private fun JumpPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.height(44.dp).clip(CircleShape).background(Tokens.sumiHigh).border(1.dp, Color.White.copy(alpha = Tokens.alphaHairlineStrong), CircleShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { Text("Jump to live ↓", color = Tokens.paper, style = MaterialTheme.typography.labelLarge) }
}

/** Soft fade so lines scrolling off the top never clip harshly. */
private fun Modifier.fadeTopEdge(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, endY = 40.dp.toPx()), blendMode = BlendMode.DstIn)
}

@Composable
private fun EmptyHint(state: SessionState) {
    val text = when {
        state.protocolTooNew -> "This app is older than the transcriber. Update the app."
        state.connection != Connection.Connected -> "Looking for the transcriber on your computer. Go back to the home screen for help."
        state.recording -> "Listening…"
        else -> "Press Start, or start recording on the computer."
    }
    val reduced = rememberReducedMotion()
    val inf = rememberInfiniteTransition(label = "listenDots")
    val p by if (state.recording && !reduced) inf.animateFloat(0.25f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "dotPulse")
    else remember { androidx.compose.runtime.mutableFloatStateOf(0.8f) }
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (state.recording) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(Tokens.rose.copy(alpha = p), CircleShape))
                    Box(Modifier.size(9.dp).background(Tokens.paper.copy(alpha = 1.25f - p), CircleShape))
                    Box(Modifier.size(9.dp).background(Tokens.sky.copy(alpha = p), CircleShape))
                }
            }
            Text(text, color = Tokens.paperDim, fontFamily = Fraunces, fontSize = 20.sp, lineHeight = 28.sp, textAlign = TextAlign.Center)
        }
    }
}
