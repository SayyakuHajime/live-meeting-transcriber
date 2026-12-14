package lmt.app.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch
import lmt.app.PairOutcome
import lmt.session.PairLink
import lmt.session.normalizeCode

/** [link] comes from a deep link (system camera, a tapped link): it is shown for confirmation, never paired automatically. */
@Composable
fun PairScreen(link: PairLink?, onPair: suspend (host: String, code: String, serverId: String?) -> PairOutcome, onBack: () -> Unit, onDone: () -> Unit) {
    var host by rememberSaveable { mutableStateOf(link?.host.orEmpty()) }
    var code by rememberSaveable { mutableStateOf(link?.code.orEmpty()) }
    var serverId by rememberSaveable { mutableStateOf(link?.serverId) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun submit(h: String = host, c: String = code, id: String? = serverId) {
        if (busy) return
        busy = true; error = ""
        scope.launch {
            when (val r = onPair(h, c, id)) {
                is PairOutcome.Success -> onDone()
                is PairOutcome.Failed -> { error = r.message; busy = false }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Tokens.surface).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars).imePadding()) {
        TopBar("Pair with your computer", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            if (link != null) {
                Card {
                    Text("A link asked to pair this phone", color = Tokens.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Text("Only continue if you opened it from your own computer's pairing screen. Address: ${link.host}", color = Tokens.muted, fontSize = 14.sp, lineHeight = 20.sp)
                }
                Spacer(Modifier.height(16.dp))
            }
            Card {
                Text("Scan the QR code", color = Tokens.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("On the computer, open Settings and press Pair phone.", color = Tokens.muted, fontSize = 14.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(16.dp))
                PrimaryButton(if (busy) "Pairing…" else "Scan QR code", {
                    if (!busy) scan(context, { l -> host = l.host; code = l.code; serverId = l.serverId; submit(l.host, l.code, l.serverId) }, { error = it })
                }, enabled = !busy)
            }
            Spacer(Modifier.height(20.dp))
            Text("OR TYPE IT", color = Tokens.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
            Card {
                OutlinedTextField(
                    host, { host = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Computer address") },
                    placeholder = { Text("192.168.1.20:8700") }, supportingText = { Text("Shown on the pairing screen. A Tailscale address works too.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next), enabled = !busy,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    TextFieldValue(code, TextRange(code.length)), { code = normalizeCode(it.text) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Pairing code") },
                    placeholder = { Text("ABCD-EFGH") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done), enabled = !busy,
                )
                if (error.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(error, color = Tokens.danger, fontSize = 14.sp, lineHeight = 20.sp)
                }
                Spacer(Modifier.height(16.dp))
                PrimaryButton(if (busy) "Pairing…" else "Pair", { submit() }, enabled = !busy && host.isNotBlank() && code.length >= 9)
                if (busy) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                    CircularProgressIndicator(Modifier.height(24.dp), color = Tokens.muted, strokeWidth = 2.dp)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Codes work once and expire after two minutes. If it says the code is wrong, press Pair phone again on the computer for a new one.",
                color = Tokens.muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

private fun scan(context: Context, onLink: (PairLink) -> Unit, onError: (String) -> Unit) {
    try {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { b -> PairLink.parse(b.rawValue.orEmpty())?.let(onLink) ?: onError("That QR code is not a transcriber pairing code.") }
            .addOnFailureListener { onError("The scanner is not available on this phone. Type the address and code instead.") }
    } catch (e: Exception) {
        onError("The scanner is not available on this phone. Type the address and code instead.")
    }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 8.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        GhostButton("‹ Back", onBack)
        Text(title, color = Tokens.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
    }
}
