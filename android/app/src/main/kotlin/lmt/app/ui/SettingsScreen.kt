package lmt.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lmt.app.Pairing
import lmt.session.HomeStatus

@Composable
fun SettingsScreen(pairing: Pairing?, status: HomeStatus, version: String, onBack: () -> Unit, onPairAgain: () -> Unit, onUnpair: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Tokens.surface).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)) {
        TopBar("Settings", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Card {
                Text("PAIRED COMPUTER", color = Tokens.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
                Spacer(Modifier.height(10.dp))
                if (pairing == null) Text("Not paired.", color = Tokens.ink, fontSize = 16.sp) else {
                    Text(pairing.name.ifEmpty { "Unnamed computer" }, color = Tokens.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(pairing.host, color = Tokens.muted, fontSize = 15.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(statusLine(status), color = Tokens.muted, fontSize = 14.sp)
                    if (pairing.isDev) { Spacer(Modifier.height(8.dp)); Text("Emulator shortcut: no pairing token.", color = Tokens.muted, fontSize = 13.sp) }
                }
            }
            Spacer(Modifier.height(16.dp))
            SecondaryButton(if (pairing == null) "Pair with a computer" else "Pair with another computer", onPairAgain)
            if (pairing != null) { Spacer(Modifier.height(10.dp)); SecondaryButton("Unpair this phone", { confirm = true }, danger = true) }
            Spacer(Modifier.height(24.dp))
            Text("Live Transcriber $version", color = Tokens.muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Unpair this phone?") },
        text = { Text("It will stop showing captions from ${pairing?.name?.ifEmpty { "this computer" }}. You can pair again with a new code.") },
        confirmButton = { TextButton({ confirm = false; onUnpair() }) { Text("Unpair") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
    )
}

private fun statusLine(s: HomeStatus) = when (s) {
    HomeStatus.Ready, HomeStatus.Recording -> "Connected"
    HomeStatus.Connecting -> "Connecting…"
    HomeStatus.Unreachable -> "Not reachable right now"
    HomeStatus.AuthLost -> "Pairing was removed on the computer"
    HomeStatus.EngineLoading, HomeStatus.EngineOff, HomeStatus.EngineError -> "Connected, speech engine not ready"
    else -> ""
}
