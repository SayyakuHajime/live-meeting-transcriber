package lmt.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import lmt.app.DetailState
import lmt.session.ApiResult
import lmt.session.SessionState

private val Formats = listOf("md" to "Markdown", "txt" to "Text", "srt" to "Subtitles")

/** A saved meeting, read in the same typography as the live view, with one-handed bottom export controls. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MeetingDetailScreen(
    detail: DetailState, meetingId: String, textScaleIx: Int, onBack: () -> Unit, onRetry: () -> Unit,
    export: suspend (id: String, fmt: String) -> ApiResult<String>,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fmt by rememberSaveable { mutableStateOf("md") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val fmtName = Formats.first { it.first == fmt }.second

    fun run(label: String, then: (String) -> Unit) {
        if (busy) return
        busy = true; message = "Preparing $fmtName…"
        scope.launch {
            when (val r = export(meetingId, fmt)) {
                is ApiResult.Ok -> { then(r.value); message = label }
                is ApiResult.Unauthorized -> message = "Pairing was removed on the computer."
                is ApiResult.CertMismatch -> message = "The computer's security certificate changed. Pair again."
                is ApiResult.Failed -> message = r.message
            }
            busy = false
        }
    }
    val title = (detail as? DetailState.Loaded)?.session?.title?.ifEmpty { null } ?: "Meeting"
    val copy = {
        run("Copied as $fmtName") { text ->
            val cm = context.getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText(title, text))
        }
    }
    val share = {
        run("Shared as $fmtName") { text ->
            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, title); putExtra(Intent.EXTRA_TEXT, text) }
            context.startActivity(Intent.createChooser(send, "Share transcript"))
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.statusBars)) {
        BackBar("Meeting", onBack, Modifier.padding(horizontal = 4.dp))
        when (detail) {
            is DetailState.Idle, is DetailState.Loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(48.dp), color = Tokens.rose) }
            is DetailState.Failed -> Column(Modifier.weight(1f).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Couldn't open this meeting", style = MaterialTheme.typography.headlineSmall, color = Tokens.paper, modifier = Modifier.semantics { heading() })
                Text(detail.message, style = MaterialTheme.typography.bodyLarge, color = Tokens.paperDim)
                PaperButton("Try again", onRetry)
            }
            is DetailState.Loaded -> {
                val s = detail.summary
                val view = remember(detail.session) {
                    SessionState(segments = detail.session.segments, names = detail.session.names + detail.session.speakers.associate { it.key to it.name })
                }
                val paragraphs = remember(view) { view.paragraphs() }
                val size = 22f * TextScales[textScaleIx.coerceIn(0, TextScales.lastIndex)]
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(26.dp),
                    ) {
                        item("head") {
                            Column {
                                MicroLabel(if (s != null) meetingWhen(s.started_at) + " · " + meetingDuration(s.duration) else "Saved meeting")
                                Spacer(Modifier.height(6.dp))
                                Text(title, style = MaterialTheme.typography.headlineMedium, color = Tokens.paper, modifier = Modifier.semantics { heading() })
                                Spacer(Modifier.height(16.dp))
                                Hairline()
                            }
                        }
                        if (paragraphs.isEmpty()) item("none") { Text("This meeting has no captions.", style = MaterialTheme.typography.bodyLarge, color = Tokens.paperDim) }
                        items(paragraphs, key = { it.key }) { p -> ParagraphBlock(p.speaker, view.speakerName(p.speaker), p.segments, size) }
                    }
                }
                // One-handed bottom dock: format pills + Copy & Share stay reachable in the thumb zone at any scroll position.
                Column(
                    Modifier.fillMaxWidth().background(Tokens.sumi)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                ) {
                    Hairline()
                    Column(
                        Modifier.widthIn(max = 640.dp).fillMaxWidth().align(Alignment.CenterHorizontally)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (message.isNotEmpty()) {
                            Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                                MicroLabel(message, color = Tokens.rose)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            for ((id, name) in Formats) ChoiceChip(name, id == fmt) { fmt = id; message = "" }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PaperButton("Copy $fmtName", copy, Modifier.weight(1f), icon = Icons.Rounded.ContentCopy, enabled = !busy)
                            PaperButton("Share", share, Modifier.weight(0.7f), icon = Icons.Rounded.Share, primary = false, enabled = !busy)
                        }
                    }
                }
            }
        }
    }
}
