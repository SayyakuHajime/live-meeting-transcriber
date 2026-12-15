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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import lmt.app.PairOutcome
import lmt.app.Pairing
import lmt.session.CloudProvider
import lmt.session.EngineMode
import lmt.session.HomeStatus
import lmt.session.StandaloneLang
import lmt.session.groupFingerprint

/** Settings as a typed list: label in mono, value in the body face, hairlines between. Same language as every other page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    pairing: Pairing?, status: HomeStatus, language: String, version: String, debuggable: Boolean,
    textScaleIx: Int, onTextScale: (Int) -> Unit, onPairAgain: () -> Unit, onUnpair: () -> Unit,
    onUpdateHost: suspend (String) -> PairOutcome = { PairOutcome.Failed("Not available") },
    engineMode: EngineMode = EngineMode.Laptop, onEngineMode: (EngineMode) -> Unit = {},
    standaloneLang: StandaloneLang = StandaloneLang.Indonesian, onStandaloneLang: (StandaloneLang) -> Unit = {},
    cloudProvider: CloudProvider = CloudProvider.Gemini, onCloudProvider: (CloudProvider) -> Unit = {},
    cloudHasKey: Boolean = false, onSaveCloudKey: (String) -> Unit = {},
) {
    var confirm by remember { mutableStateOf(false) }
    var editHost by remember { mutableStateOf(false) }
    var hostDraft by remember(pairing?.host) { mutableStateOf(pairing?.host.orEmpty()) }
    var hostBusy by remember { mutableStateOf(false) }
    var hostError by remember { mutableStateOf("") }
    var apiKeyDraft by remember(cloudProvider) { mutableStateOf("") }
    var keySavedMsg by remember(cloudProvider) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    PaperPage {
        ScreenHeader("Live Transcriber", "Settings")

        Section("Transcription engine")
        MicroLabel("Where speech is recognised", Modifier.padding(bottom = 10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in EngineMode.entries) ChoiceChip(m.label, m == engineMode) { onEngineMode(m) }
        }
        Spacer(Modifier.height(10.dp))
        when (engineMode) {
            EngineMode.Laptop -> Text(
                "Uses your paired computer (Whisper mixed ID/JA/EN + furigana). Best accuracy; audio stays on your devices.",
                style = MaterialTheme.typography.bodyMedium, color = Tokens.paperDim,
            )
            EngineMode.OnDevice -> {
                Text(
                    "Uses this phone's built-in offline speech recognizer (microphone). Works with no laptop running; audio never leaves this phone.",
                    style = MaterialTheme.typography.bodyMedium, color = Tokens.paperDim,
                )
                Spacer(Modifier.height(14.dp))
                MicroLabel("Language", Modifier.padding(bottom = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (l in StandaloneLang.entries) ChoiceChip(l.label, l == standaloneLang) { onStandaloneLang(l) }
                }
            }
            EngineMode.Cloud -> {
                Text(
                    "Optional bring-your-own-key mode. Calls the provider directly from this phone with a privacy warning before every session.",
                    style = MaterialTheme.typography.bodyMedium, color = Tokens.paperDim,
                )
                Spacer(Modifier.height(14.dp))
                MicroLabel("Provider", Modifier.padding(bottom = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (p in CloudProvider.entries) ChoiceChip(p.label, p == cloudProvider) { onCloudProvider(p) }
                }
                Spacer(Modifier.height(10.dp))
                Text(cloudProvider.costNote, style = MaterialTheme.typography.bodySmall, color = Tokens.paperDim)
                Spacer(Modifier.height(12.dp))
                MicroLabel("Language", Modifier.padding(bottom = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (l in StandaloneLang.entries) ChoiceChip(l.label, l == standaloneLang) { onStandaloneLang(l) }
                }
                Spacer(Modifier.height(14.dp))
                FactRow("API key", if (cloudHasKey) "Stored (encrypted)" else "Not set")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = apiKeyDraft, onValueChange = { apiKeyDraft = it; keySavedMsg = "" },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text("${cloudProvider.label} API key") },
                    placeholder = { Text(if (cloudHasKey) "Enter new key to replace" else "Paste your API key") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Tokens.paper, unfocusedTextColor = Tokens.paper,
                        focusedBorderColor = Tokens.paper, unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                        focusedLabelColor = Tokens.paper, unfocusedLabelColor = Tokens.paperDim, cursorColor = Tokens.rose,
                    ),
                )
                Spacer(Modifier.height(10.dp))
                PaperButton(
                    if (apiKeyDraft.isBlank() && cloudHasKey) "Clear stored key" else "Save API key",
                    {
                        onSaveCloudKey(apiKeyDraft)
                        keySavedMsg = if (apiKeyDraft.isBlank()) "Key cleared" else "Key encrypted and saved"
                        apiKeyDraft = ""
                    },
                    Modifier.fillMaxWidth(),
                    primary = !cloudHasKey,
                )
                if (keySavedMsg.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    MicroLabel(keySavedMsg, color = Tokens.rose)
                }
            }
        }

        Section("Computer")
        if (pairing == null) {
            FactRow("Status", "Not paired")
        } else {
            FactRow("Name", pairing.name.ifEmpty { "Unnamed computer" })
            FactRow("Address", pairing.host)
            FactRow("Network", transportLabel(pairing.host))
            val isLoopback = pairing.host.substringBefore(':').let { it == "127.0.0.1" || it.equals("localhost", ignoreCase = true) }
            FactRow("Security", when {
                pairing.isEncrypted -> "Encrypted (TLS pinned)"
                isLoopback -> "USB tunnel (local)"
                pairing.isDev -> "Local emulator"
                else -> "Unencrypted (HTTP)"
            })
            if (pairing.isEncrypted) FactRow("Cert", groupFingerprint(pairing.fingerprint!!).take(19) + "…")
            FactRow("Connection", statusLine(status))
            if (language.isNotEmpty()) FactRow("Language", languageLong(language))
        }
        Spacer(Modifier.height(20.dp))
        PaperButton(if (pairing == null) "Pair with a computer" else "Pair with another computer", onPairAgain, Modifier.fillMaxWidth(), icon = Icons.Rounded.QrCodeScanner, primary = pairing == null)
        if (pairing != null) {
            Spacer(Modifier.height(12.dp))
            PaperButton("Update computer address", { hostDraft = pairing.host; hostError = ""; editHost = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Edit, primary = false)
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
    if (editHost) AlertDialog(
        onDismissRequest = { if (!hostBusy) editHost = false },
        containerColor = Tokens.sumiRaised, titleContentColor = Tokens.paper, textContentColor = Tokens.paperDim,
        title = { Text("Update computer address", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("If your computer's IP address changed, enter the new one. Your pairing token and pinned certificate stay the same.")
                OutlinedTextField(
                    value = hostDraft, onValueChange = { hostDraft = it; hostError = "" }, singleLine = true, enabled = !hostBusy,
                    label = { Text("Address") }, placeholder = { Text("192.168.1.20:8700") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Tokens.paper, unfocusedTextColor = Tokens.paper,
                        focusedBorderColor = Tokens.paper, unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                        focusedLabelColor = Tokens.paper, unfocusedLabelColor = Tokens.paperDim, cursorColor = Tokens.rose,
                    ),
                )
                if (hostError.isNotEmpty()) Text(hostError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !hostBusy && hostDraft.isNotBlank(), onClick = {
                hostBusy = true; hostError = ""
                scope.launch {
                    when (val r = onUpdateHost(hostDraft)) {
                        is PairOutcome.Success -> { hostBusy = false; editHost = false }
                        is PairOutcome.Failed -> { hostError = r.message; hostBusy = false }
                    }
                }
            }) { Text(if (hostBusy) "Checking…" else "Save", color = Tokens.rose) }
        },
        dismissButton = { TextButton(enabled = !hostBusy, onClick = { editHost = false }) { Text("Cancel", color = Tokens.paper) } },
    )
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
    HomeStatus.CertMismatch -> "Security certificate changed — pair again"
    HomeStatus.TooNew -> "Computer is newer than this app"
    HomeStatus.EngineLoading -> "Connected, engine loading"
    HomeStatus.EngineOff -> "Connected, engine off"
    HomeStatus.EngineError -> "Connected, engine error"
    HomeStatus.NotPaired -> "Not paired"
}
