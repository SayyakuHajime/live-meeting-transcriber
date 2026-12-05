package lmt.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import lmt.app.ui.LmtTheme
import lmt.app.ui.ViewerScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Always dark: light system-bar icons on our dark surface, whatever the phone theme is.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val repo = (application as LmtApp).repo
        askForNotifications()
        setContent {
            val state by repo.state.collectAsState()
            val host by repo.host.collectAsState()
            val local by repo.notice.collectAsState()
            LmtTheme {
                ViewerScreen(
                    state = if (local.isNotEmpty() && state.notice.isEmpty()) state.copy(notice = local, noticeIsError = true) else state, host = host,
                    onHost = repo::setHost,
                    onStart = { repo.control(true) },
                    onStop = { repo.control(false) },
                )
            }
        }
    }

    override fun onStart() { super.onStart(); (application as LmtApp).repo.acquire() }
    override fun onStop() { super.onStop(); (application as LmtApp).repo.release() }

    /** Android 13+: without this permission the foreground service has no visible notification and no Live Update. */
    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) CaptionService.start(this)
        }.launch(Manifest.permission.POST_NOTIFICATIONS)
        else CaptionService.start(this)
    }
}
