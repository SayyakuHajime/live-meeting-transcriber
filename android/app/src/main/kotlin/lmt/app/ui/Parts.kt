package lmt.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Window size in dp. In split-screen and freeform windows this is the window, not the display. */
@Composable
fun windowDp(): Pair<Int, Int> { val c = LocalConfiguration.current; return c.screenWidthDp to c.screenHeightDp }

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
