package lmt.app

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import lmt.session.Connection

/** Quick Settings tile: one tap from the notification shade starts or stops live captions. */
class CaptionTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val repo get() = (application as LmtApp).repo

    override fun onStartListening() {
        super.onStartListening()
        job?.cancel()
        job = scope.launch {
            combine(repo.pairing, repo.state) { p, s -> p to s }.collect { (p, s) ->
                val tile = qsTile ?: return@collect
                when {
                    p == null -> {
                        tile.state = Tile.STATE_UNAVAILABLE
                        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = "Not paired"
                    }
                    s.recording -> {
                        tile.state = Tile.STATE_ACTIVE
                        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = "Live · tap to stop"
                    }
                    s.connection == Connection.Connected -> {
                        tile.state = Tile.STATE_INACTIVE
                        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = "Tap to start"
                    }
                    else -> {
                        tile.state = Tile.STATE_INACTIVE
                        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = p.name.ifEmpty { "Ready" }
                    }
                }
                tile.updateTile()
            }
        }
    }

    override fun onStopListening() {
        job?.cancel()
        job = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val p = repo.pairing.value
        if (p == null) {
            openApp(openLive = false)
            return
        }
        val recording = repo.state.value.recording
        if (recording) {
            repo.control(false)
        } else {
            CaptionService.start(this)
            repo.control(true)
            openApp(openLive = true)
        }
    }

    private fun openApp(openLive: Boolean) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (openLive) putExtra(MainActivity.EXTRA_OPEN_LIVE, true)
        }
        if (Build.VERSION.SDK_INT >= 34) {
            val pi = PendingIntent.getActivity(this, 3, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
