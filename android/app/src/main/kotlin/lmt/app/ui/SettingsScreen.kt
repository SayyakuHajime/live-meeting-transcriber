package lmt.app.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lmt.app.Pairing
import lmt.session.HomeStatus

/** Settings as a typed list: label in mono, value in the body face, hairlines between. Same language as every other page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    pairing: Pairing?, status: HomeStatus, language: String, version: String, debuggable: Boolean,
    textScaleIx: Int, onTextScale: (Int) -> Unit, onPairAgain: () -> Unit, onUnpair: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    PaperPage {
        ScreenHeader("Live Transcriber", "Settings")

        Section("Computer")
        if (pairing == null) {
            FactRow("Status", "Not paired")
        } else {
            FactRow("Name", pairing.name.ifEmpty { "Unnamed computer" })
            FactRow("Address", pairing.host)
            FactRow("Network", transportLabel(pairing.host))
            FactRow("Connection", statusLine(status))
            if (language.isNotEmpty()) FactRow("Language", languageLong(language))
        }
        Spacer(Modifier.height(20.dp))
        PaperButton(if (pairing == null) "Pair with a computer" else "Pair with another computer", onPairAgain, Modifier.fillMaxWidth(), icon = Icons.Rounded.QrCodeScanner, primary = pairing == null)
        if (pairing != null) {
            Spacer(Modifier.height(12.dp))
            PaperButton("Unpair this phone", { confirm = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.LinkOff, primary = false, destructive = true)
        }

        Section("This phone")
        FactRow("Paired as", Build.MODEL ?: "Android phone")
        Text("To see or revoke paired phones, open Settings on the computer and look under Pair phone. A revoked phone is dropped at once.",
            style = MaterialTheme.typography.bodyMedium, color = Tokens.paperDim, modifier = Modifier.padding(top = 12.dp))

        Section("Live view")
        MicroLabel("Text size", Modifier.padding(bottom = 10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((i, name) in TextScaleNames.withIndex()) ChoiceChip(name.replaceFirstChar { it.uppercase() }, i == textScaleIx) { onTextScale(i) }
        }
        Spacer(Modifier.height(14.dp))
        Text("Minggu depan kita ulangi bab empat.", fontFamily = Fraunces, color = Tokens.paper, fontSize = (20f * TextScales[textScaleIx.coerceIn(0, TextScales.lastIndex)]).sp, lineHeight = (26f * TextScales[textScaleIx.coerceIn(0, TextScales.lastIndex)]).sp)

        Section("About")
        FactRow("Version", version.ifEmpty { "dev" })
        FactRow("Speech", "Recognised on your computer")
        FactRow("Fonts", "Fraunces, DM Sans, JetBrains Mono")
        Text("Captions travel between your computer and this phone only. Nothing is sent to a cloud service. Fonts are open source (SIL OFL).",
            style = MaterialTheme.typography.bodyMedium, color = Tokens.paperDim, modifier = Modifier.padding(top = 12.dp))

        if (debuggable) {
            Section("Debug build")
            FactRow("Host", pairing?.host ?: "none")
            FactRow("Token", if (pairing?.token != null) "stored (encrypted)" else "none (loopback shortcut)")
            FactRow("Server id", pairing?.serverId?.ifEmpty { "unknown" } ?: "none")
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        containerColor = Tokens.sumiRaised, titleContentColor = Tokens.paper, textContentColor = Tokens.paperDim,
        title = { Text("Unpair this phone?", style = MaterialTheme.typography.headlineSmall) },
        text = { Text("It will stop showing captions from ${pairing?.name?.ifEmpty { "this computer" }}. You can pair again with a new code.") },
        confirmButton = { TextButton({ confirm = false; onUnpair() }) { Text("Unpair", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel", color = Tokens.paper) } },
    )
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(32.dp))
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        MicroLabel(title, Modifier.semantics { heading() }, color = Tokens.rose)
        Spacer(Modifier.height(8.dp))
        Hairline()
    }
}

private fun languageLong(language: String) = when (language) {
    "mix" -> "Indonesian, Japanese, English"; "en-US" -> "English"; "ja-JP" -> "Japanese"; "auto" -> "Automatic"; else -> language
}

private fun statusLine(s: HomeStatus) = when (s) {
    HomeStatus.Ready -> "Connected, ready"
    HomeStatus.Recording -> "Connected, recording"
    HomeStatus.Connecting -> "Connecting…"
    HomeStatus.Unreachable -> "Not reachable right now"
    HomeStatus.AuthLost -> "Pairing was removed on the computer"
    HomeStatus.TooNew -> "Computer is newer than this app"
    HomeStatus.EngineLoading -> "Connected, engine loading"
    HomeStatus.EngineOff -> "Connected, engine off"
    HomeStatus.EngineError -> "Connected, engine error"
    HomeStatus.NotPaired -> "Not paired"
}
