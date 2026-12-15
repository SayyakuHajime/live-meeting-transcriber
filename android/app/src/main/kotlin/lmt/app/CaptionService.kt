package lmt.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import lmt.session.Connection
import lmt.session.SessionState

/**
 * Keeps the link to the computer alive while the user is in another app (the Zoom call), and shows one ongoing
 * notification. While a recording runs the notification asks Android to promote it to a Live Update (Android 16+);
 * on older versions it is an ordinary ongoing notification. The text follows the throttled `ambient` stream.
 */
class CaptionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private lateinit var nm: NotificationManager
    private val repo get() = (application as LmtApp).repo

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Live captions", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shown while the app follows a meeting"; setShowBadge(false)
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_RECORDING -> repo.control(false)
            ACTION_QUIT -> { stopSelf(); return START_NOT_STICKY }
        }
        if (repo.pairing.value == null && repo.engineMode.value == lmt.session.EngineMode.Laptop) { stopSelf(); return START_NOT_STICKY }       // nothing to follow
        if (job == null) {
            promote(Ui(Connection.Connecting, false, "", 0L))
            repo.acquire()
            job = scope.launch { follow() }
        }
        return START_NOT_STICKY
    }

    private suspend fun follow() {
        // Ambient surfaces have a refresh budget: show finished sentences only (never the 10 Hz partials), at most one
        // update every 2 s, but react at once when recording starts or stops or the link drops.
        var prev: Ui? = null
        var sawRecording = false
        repo.state.map { Ui.of(it, startedAtMillis(it)) }.distinctUntilChanged().conflate().collect { ui ->
            // The meeting is over (or the pairing is gone): the notification has nothing left to say.
            if (ui.recording) sawRecording = true
            if ((sawRecording && !ui.recording) || ui.connection == Connection.Unauthorized || ui.connection == Connection.CertMismatch) { stopSelf(); return@collect }
            promote(ui)
            val sameKind = prev?.let { it.recording == ui.recording && it.connection == ui.connection } == true
            prev = ui
            if (sameKind) delay(2_000)
        }
    }

    private var lastStart = 0L
    private fun startedAtMillis(s: SessionState): Long {
        if (!s.recording) { lastStart = 0L; return 0L }
        if (lastStart == 0L) lastStart = System.currentTimeMillis() - (s.elapsed * 1000).toLong()   // joined mid-meeting
        return lastStart
    }

    private fun promote(ui: Ui) {
        val n = build(ui)
        try {
            ServiceCompat.startForeground(this, ID, n, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        } catch (e: Exception) {          // e.g. started from the background on a strict OS: just stop, the app still works
            stopSelf()
        }
    }

    data class Ui(val connection: Connection, val recording: Boolean, val text: String, val startedAt: Long) {
        companion object {
            fun of(s: SessionState, startedAt: Long) = Ui(s.connection, s.recording, lastLine(s), startedAt)
            private fun lastLine(s: SessionState): String {
                return s.segments.lastOrNull()?.text.orEmpty().takeLast(240)
            }
        }
    }

    private fun build(ui: Ui): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_caption)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
        if (ui.recording) {
            b.setContentTitle("Recording")
                .setContentText(ui.text.ifEmpty { "Listening…" })
                .setStyle(Notification.BigTextStyle().bigText(ui.text.ifEmpty { "Listening…" }))
                .setWhen(ui.startedAt).setShowWhen(true).setUsesChronometer(true)
                .addAction(Notification.Action.Builder(null, "Stop", PendingIntent.getService(
                    this, 1, Intent(this, CaptionService::class.java).setAction(ACTION_STOP_RECORDING), PendingIntent.FLAG_IMMUTABLE)).build())
            if (Build.VERSION.SDK_INT >= 36) {
                b.setRequestPromotedOngoing(true)
                b.setShortCriticalText("Live")
            }
        } else {
            b.setContentTitle(if (ui.connection == Connection.Connected) "Connected to your computer" else "Looking for your computer…")
                .setContentText("Captions appear here during a meeting")
                .addAction(Notification.Action.Builder(null, "Close", PendingIntent.getService(
                    this, 2, Intent(this, CaptionService::class.java).setAction(ACTION_QUIT), PendingIntent.FLAG_IMMUTABLE)).build())
        }
        return b.build()
    }

    override fun onDestroy() {
        job?.cancel(); job = null
        scope.cancel()
        repo.release()
        super.onDestroy()
    }

    companion object {
        const val ID = 1
        const val CHANNEL = "captions"
        const val ACTION_STOP_RECORDING = "lmt.app.STOP_RECORDING"
        const val ACTION_QUIT = "lmt.app.QUIT"
        fun start(context: Context) {
            try { context.startForegroundService(Intent(context, CaptionService::class.java)) } catch (_: Exception) { }
        }
    }
}
