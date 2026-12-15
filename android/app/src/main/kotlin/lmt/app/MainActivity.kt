package lmt.app

import android.Manifest
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import lmt.app.ui.LmtRoot
import lmt.app.ui.LmtTheme
import lmt.session.HomeStatus
import lmt.session.PairLink

class MainActivity : ComponentActivity() {
    private var pendingLink by mutableStateOf<PairLink?>(null)
    private var pendingOpenLive by mutableStateOf(false)
    /** Debug builds only: `adb shell am start -n lmt.app/.MainActivity --es lmt_status Connecting` forces a Home state for screenshots. */
    private var debugStatus by mutableStateOf<HomeStatus?>(null)

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) CaptionService.start(this)       // without the permission there is no visible notification; the app still works
    }
    private var pendingMicAction: (() -> Unit)? = null
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pendingMicAction; pendingMicAction = null
        if (granted) action?.invoke()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Always dark: light system-bar icons on our dark surface, whatever the phone theme is.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        pendingLink = linkFrom(intent)
        pendingOpenLive = intent?.getBooleanExtra(EXTRA_OPEN_LIVE, false) == true
        debugStatus = statusFrom(intent)
        val repo = (application as LmtApp).repo
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        setContent {
            LmtTheme {
                LmtRoot(
                    repo, debuggable, version, pendingLink, onLinkShown = { pendingLink = null },
                    pendingOpenLive = pendingOpenLive, onOpenLiveHandled = { pendingOpenLive = false },
                    onStartLive = ::startLive, onEnsureMic = ::ensureMic, debugStatus = debugStatus,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        linkFrom(intent)?.let { pendingLink = it }
        if (intent.getBooleanExtra(EXTRA_OPEN_LIVE, false)) pendingOpenLive = true
        debugStatus = statusFrom(intent)
    }

    private fun statusFrom(i: Intent?): HomeStatus? = i?.getStringExtra("lmt_status")?.let { n -> HomeStatus.entries.firstOrNull { it.name.equals(n, true) } }

    override fun onStart() { super.onStart(); (application as LmtApp).repo.acquire() }
    override fun onStop() { super.onStop(); (application as LmtApp).repo.release() }

    private fun linkFrom(i: Intent?): PairLink? = i?.takeIf { it.action == Intent.ACTION_VIEW }?.dataString?.let(PairLink::parse)

    /** The notification service keeps the link up while the user is in the meeting app; it only starts once the user presses Start. */
    private fun startLive() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        else CaptionService.start(this)
    }

    /** Standalone on-device and cloud modes read the phone's microphone directly. */
    private fun ensureMic(onGranted: () -> Unit) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            onGranted()
        } else {
            pendingMicAction = onGranted
            askMic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    companion object {
        const val EXTRA_OPEN_LIVE = "lmt_open_live"
    }
}
