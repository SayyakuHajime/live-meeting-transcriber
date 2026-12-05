package lmt.app

import android.os.Bundle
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

    override fun onStart() { super.onStart(); (application as LmtApp).repo.connect() }
    override fun onStop() { super.onStop(); (application as LmtApp).repo.disconnect() }
}
