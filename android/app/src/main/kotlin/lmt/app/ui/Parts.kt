package lmt.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import lmt.app.MeetingRow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Window size in dp. In split-screen and freeform windows this is the window, not the display. */
@Composable
fun windowDp(): Pair<Int, Int> { val c = LocalConfiguration.current; return c.screenWidthDp to c.screenHeightDp }

/** What a status colour means in the theme. Always shown together with an icon and words. */
enum class Tone { Neutral, Ready, Live, Warn, Error }

class ToneColors(val container: Color, val onContainer: Color, val accent: Color)

@Composable
fun toneColors(tone: Tone): ToneColors {
    val m = MaterialTheme.colorScheme; val x = Lmt.colors
    return when (tone) {
        Tone.Neutral -> ToneColors(m.surfaceContainerHigh, m.onSurface, m.onSurfaceVariant)
        Tone.Ready -> ToneColors(x.readyContainer, x.onReadyContainer, x.ready)
        Tone.Live -> ToneColors(x.liveContainer, x.onLiveContainer, x.live)
        Tone.Warn -> ToneColors(x.warnContainer, x.onWarnContainer, x.warn)
        Tone.Error -> ToneColors(m.errorContainer, m.onErrorContainer, m.error)
    }
}

/** A round badge holding a status icon, or the expressive loading indicator while something is in progress. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IconBadge(tone: Tone, icon: ImageVector?, modifier: Modifier = Modifier, size: Dp = 56.dp, pulse: Boolean = false) {
    val c = toneColors(tone)
    val a = if (pulse) {
        val t = rememberInfiniteTransition(label = "pulse")
        val v by t.animateFloat(1f, 0.45f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulseAlpha"); v
    } else 1f
    Box(modifier.size(size).clip(CircleShape).background(c.accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        if (icon == null) LoadingIndicator(Modifier.size(size * 0.7f), color = c.accent)
        else Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(size * 0.5f).alpha(a))
    }
}

/** Read-only pill (not a button, so no touch target and no ripple): a dot, then the word. */
@Composable
fun StatusChip(label: String, tone: Tone, modifier: Modifier = Modifier, pulse: Boolean = false) {
    val c = toneColors(tone)
    val a = if (pulse) {
        val t = rememberInfiniteTransition(label = "chip")
        val v by t.animateFloat(1f, 0.35f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "chipAlpha"); v
    } else 1f
    Surface(modifier, shape = CircleShape, color = if (tone == Tone.Neutral) MaterialTheme.colorScheme.surfaceContainerHighest else c.container) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).alpha(a).background(c.accent, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = if (tone == Tone.Neutral) MaterialTheme.colorScheme.onSurface else c.onContainer, maxLines = 1)
        }
    }
}

@Composable
fun InfoChip(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** The one big tonal card at the top of Home. The container colour carries the state; the icon and words say it too. */
@Composable
fun HeroCard(
    tone: Tone, icon: ImageVector?, headline: String, detail: String, modifier: Modifier = Modifier, pulse: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val c = toneColors(tone)
    val compact = windowDp().second < 480           // short windows (split-screen, floating): icon beside the headline, tighter padding
    Card(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = c.container, contentColor = c.onContainer)) {
        Column(Modifier.padding(horizontal = if (compact) 16.dp else 20.dp, vertical = if (compact) 16.dp else 20.dp)) {
            Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                if (compact) Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(tone, icon, size = 40.dp, pulse = pulse)
                    Spacer(Modifier.width(12.dp))
                    Text(headline, style = MaterialTheme.typography.titleLarge, color = c.onContainer, modifier = Modifier.weight(1f))
                } else {
                    IconBadge(tone, icon, pulse = pulse)
                    Spacer(Modifier.height(16.dp))
                    Text(headline, style = MaterialTheme.typography.headlineSmall, color = c.onContainer)
                }
                if (detail.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(detail, style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge, color = c.onContainer.copy(alpha = 0.82f))
                }
            }
            content()
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(horizontal = 4.dp))

/** A meeting as a card: title, when and how long, and the last two lines said. Used on Home (last meeting) and in the Meetings list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeetingCard(row: MeetingRow, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    val body: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.padding(16.dp)) {
            Text(row.summary.title.ifEmpty { "Untitled meeting" }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MetaItem(Icons.Rounded.CalendarToday, meetingWhen(row.summary.started_at))
                MetaItem(Icons.Rounded.Schedule, meetingDuration(row.summary.duration))
            }
            if (row.lines.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (l in row.lines) Quote(l) }
            }
        }
    }
    if (onClick != null) Card(onClick, modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = colors, content = body)
    else Card(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = colors, content = body)
}

@Composable
private fun MetaItem(icon: ImageVector, text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.width(6.dp))
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Quote(text: String) = Row(Modifier.height(IntrinsicSize.Min)) {
    Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f), CircleShape))
    Spacer(Modifier.width(12.dp))
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f), maxLines = 2, overflow = TextOverflow.Ellipsis)
}

fun meetingWhen(startedAt: Double): String {
    val at = Instant.ofEpochSecond(startedAt.toLong()).atZone(ZoneId.systemDefault())
    val day = when (at.toLocalDate()) {
        LocalDate.now() -> "Today"
        LocalDate.now().minusDays(1) -> "Yesterday"
        else -> at.format(DateTimeFormatter.ofPattern("EEE d MMM"))
    }
    return "$day, ${at.format(DateTimeFormatter.ofPattern("HH:mm"))}"
}

fun meetingDuration(seconds: Double): String {
    val mins = (seconds / 60).toInt()
    return when {
        mins < 1 -> "Under a minute"
        mins < 60 -> "$mins min"
        else -> "${mins / 60} h ${mins % 60} min"
    }
}
