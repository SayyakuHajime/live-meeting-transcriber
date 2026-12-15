package lmt.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lmt.app.MeetingRow
import lmt.app.MeetingsState
import lmt.session.HomeStatus

/** Past meetings saved on the computer, newest first, as typographic rows under hairlines. Tapping one opens the reader. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MeetingsScreen(status: HomeStatus, computer: String, meetings: MeetingsState, onRefresh: () -> Unit, onPair: () -> Unit, onOpen: (String) -> Unit) {
    PaperPage {
        ScreenHeader(if (computer.isNotEmpty()) "On $computer" else "Saved on your computer", "Meetings")
        when {
            status == HomeStatus.NotPaired -> Empty("Pair first", "Meetings you record are saved on your computer. Pair this phone to read them here.", "Pair with your computer", onPair, Icons.Rounded.QrCodeScanner)
            meetings is MeetingsState.Failed -> Empty("Couldn't load meetings", meetings.message, "Try again", onRefresh)
            meetings is MeetingsState.Loaded && meetings.rows.isEmpty() -> Empty("Nothing here yet", "Press the sun on Home to start. When you stop, the meeting is saved on your computer and listed here.")
            meetings is MeetingsState.Loaded -> {
                Hairline()
                for (row in meetings.rows) { MeetingItem(row) { onOpen(row.summary.id) }; Hairline() }
            }
            status == HomeStatus.Unreachable || status == HomeStatus.AuthLost || status == HomeStatus.CertMismatch -> Empty("Computer not reachable", "Meetings are stored on the computer. Reconnect from Home, then come back.")
            else -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(48.dp), color = Tokens.rose) }
        }
    }
}

@Composable
private fun MeetingItem(row: MeetingRow, onClick: () -> Unit) {
    val s = row.summary
    val title = s.title.ifEmpty { "Untitled meeting" }
    val whenText = meetingWhen(s.started_at) + " · " + meetingDuration(s.duration)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(role = Role.Button, onClickLabel = "Read this meeting", onClick = onClick).padding(vertical = 16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            MicroLabel(whenText)
            Spacer(Modifier.height(4.dp))
            Text(title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp), color = Tokens.paper, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (row.lines.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                for (l in row.lines.takeLast(1)) Text(l, style = MaterialTheme.typography.bodyMedium, color = Tokens.paperDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.padding(start = 8.dp, top = 22.dp).size(20.dp), tint = Tokens.paperDim)
    }
}

@Composable
private fun Empty(title: String, detail: String, action: String? = null, onAction: () -> Unit = {}, actionIcon: ImageVector = Icons.Rounded.Refresh) {
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = Tokens.paper, modifier = Modifier.semantics { heading() })
        Text(detail, style = MaterialTheme.typography.bodyLarge, color = Tokens.paperDim)
        if (action != null) { Spacer(Modifier.height(12.dp)); PaperButton(action, onAction, icon = actionIcon) }
    }
}
