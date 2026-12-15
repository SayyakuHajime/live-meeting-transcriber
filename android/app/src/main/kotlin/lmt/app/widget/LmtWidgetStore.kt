package lmt.app.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import lmt.app.LastMeeting
import lmt.app.Pairing
import lmt.app.ui.meetingDuration
import lmt.app.ui.meetingWhen
import lmt.session.Connection
import lmt.session.SessionState

/** Lightweight snapshot read by the home-screen widget even when the main process has just woken up. */
data class WidgetSnapshot(
    val paired: Boolean = false,
    val computerName: String = "",
    val connected: Boolean = false,
    val recording: Boolean = false,
    val lastTitle: String = "",
    val lastMeta: String = "",
    val lines: List<String> = emptyList(),
)

object LmtWidgetStore {
    private const val PREFS = "lmt_widget_state"

    fun load(context: Context): WidgetSnapshot {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val rawLines = p.getString("lines", "").orEmpty()
        val lines = if (rawLines.isEmpty()) emptyList() else rawLines.split('\n').filter { it.isNotBlank() }
        return WidgetSnapshot(
            paired = p.getBoolean("paired", false),
            computerName = p.getString("computer_name", "").orEmpty(),
            connected = p.getBoolean("connected", false),
            recording = p.getBoolean("recording", false),
            lastTitle = p.getString("last_title", "").orEmpty(),
            lastMeta = p.getString("last_meta", "").orEmpty(),
            lines = lines,
        )
    }

    fun build(pairing: Pairing?, state: SessionState, last: LastMeeting?): WidgetSnapshot {
        val lines = if (state.recording) {
            state.segments.takeLast(3).map { it.text.trim() }.filter { it.isNotEmpty() }
        } else {
            last?.lines?.takeLast(2)?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        }
        val lastTitle = last?.summary?.title?.ifEmpty { "Untitled meeting" }.orEmpty()
        val lastMeta = last?.summary?.let { meetingWhen(it.started_at) + " · " + meetingDuration(it.duration) }.orEmpty()
        return WidgetSnapshot(
            paired = pairing != null,
            computerName = pairing?.name?.ifEmpty { pairing.host }.orEmpty(),
            connected = state.connection == Connection.Connected,
            recording = state.recording,
            lastTitle = lastTitle,
            lastMeta = lastMeta,
            lines = lines,
        )
    }

    suspend fun saveAndRefresh(context: Context, snapshot: WidgetSnapshot) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit()
            .putBoolean("paired", snapshot.paired)
            .putString("computer_name", snapshot.computerName)
            .putBoolean("connected", snapshot.connected)
            .putBoolean("recording", snapshot.recording)
            .putString("last_title", snapshot.lastTitle)
            .putString("last_meta", snapshot.lastMeta)
            .putString("lines", snapshot.lines.joinToString("\n"))
            .apply()
        try {
            LmtWidget().updateAll(context)
        } catch (_: Exception) {
            // No widgets placed or launcher unavailable.
        }
    }
}
