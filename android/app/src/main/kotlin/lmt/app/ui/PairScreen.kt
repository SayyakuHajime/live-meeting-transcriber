package lmt.app.ui

import android.content.Context
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch
import lmt.app.PairOutcome
import lmt.session.PairLink
import lmt.session.ProbeResult
import lmt.session.groupFingerprint
import lmt.session.normalizeCode

/** [link] comes from a deep link (system camera, a tapped link): it is shown for confirmation, never paired automatically. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PairScreen(
    link: PairLink?,
    onProbe: suspend (host: String) -> ProbeResult,
    onPair: suspend (host: String, code: String, serverId: String?, fingerprint: String?) -> PairOutcome,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    var host by rememberSaveable { mutableStateOf(link?.host.orEmpty()) }
    var code by rememberSaveable { mutableStateOf(link?.code.orEmpty()) }
    var serverId by rememberSaveable { mutableStateOf(link?.serverId) }
    var fingerprint by rememberSaveable { mutableStateOf(link?.fingerprint) }
    /** For manual entry: the fingerprint probed from the server, waiting for the user to confirm it matches the computer's screen. */
    var pendingFp by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPlainHttp by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun sendPair(h: String, c: String, id: String?, fp: String?) {
        busy = true; error = ""
        scope.launch {
            when (val r = onPair(h, c, id, fp)) {
                is PairOutcome.Success -> onDone()
                is PairOutcome.Failed -> { error = r.message; busy = false }
            }
        }
    }

    fun submit(h: String = host, c: String = code, id: String? = serverId, fp: String? = fingerprint) {
        if (busy) return
        if (fp != null) {
            sendPair(h, c, id, fp)
            return
        }
        busy = true; error = ""; pendingFp = null; pendingPlainHttp = false
        scope.launch {
            when (val p = onProbe(h)) {
                is ProbeResult.Tls -> { pendingFp = p.fingerprint; busy = false }
                is ProbeResult.PlainHttp -> { pendingPlainHttp = true; busy = false }
                is ProbeResult.Failed -> { error = p.message; busy = false }
            }
        }
    }

    PaperPage(Modifier.imePadding(), insetBottom = true) {
        BackBar("", onBack, Modifier.padding(start = 0.dp))
        ScreenHeader("Computer to phone", "Pair with your computer")
        if (link != null) {
            Column(Modifier.fillMaxWidth().border(1.dp, Tokens.rose.copy(alpha = 0.5f), RoundedCornerShape(16.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MicroLabel("A link asked to pair this phone", color = Tokens.rose)
                Text("Only continue if you opened it from your own computer's pairing screen. Address: ${link.host}", style = MaterialTheme.typography.bodyMedium, color = Tokens.paper)
            }
            Spacer(Modifier.height(24.dp))
        }
        Text("On the computer, open the transcriber's Settings and press Pair phone. Then scan the QR code, or type the address and the code it shows.",
            style = MaterialTheme.typography.bodyLarge, color = Tokens.paperDim)
        Spacer(Modifier.height(24.dp))
        PaperButton(if (busy) "Pairing…" else "Scan QR code", {
            if (!busy) scan(context, { l ->
                host = l.host; code = l.code; serverId = l.serverId; fingerprint = l.fingerprint
                pendingFp = null; pendingPlainHttp = false
                submit(l.host, l.code, l.serverId, l.fingerprint)
            }, { error = it })
        }, Modifier.fillMaxWidth(), icon = Icons.Rounded.QrCodeScanner, enabled = !busy)

        Spacer(Modifier.height(32.dp))
        MicroLabel("Or type it", color = Tokens.rose)
        Spacer(Modifier.height(8.dp))
        Hairline()
        Spacer(Modifier.height(20.dp))
        PaperField(host, { host = it; fingerprint = null; pendingFp = null; pendingPlainHttp = false }, "Computer address", "192.168.1.20:8700", "Shown on the pairing screen. A Tailscale address works too.",
            KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next), !busy)
        Spacer(Modifier.height(16.dp))
        PaperField(TextFieldValue(code, TextRange(code.length)), { code = normalizeCode(it.text) }, "Pairing code", "ABCD-EFGH", null,
            KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done), !busy, mono = true)
        if (pendingFp != null) {
            Spacer(Modifier.height(20.dp))
            Column(Modifier.fillMaxWidth().border(1.dp, Tokens.rose.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MicroLabel("Confirm security fingerprint", color = Tokens.rose)
                Text("Check that this matches the fingerprint shown on your computer's pairing screen before continuing:", style = MaterialTheme.typography.bodyMedium, color = Tokens.paperDim)
                Text(groupFingerprint(pendingFp!!), style = TextStyle(fontFamily = JetBrainsMono, fontSize = 13.sp, lineHeight = 20.sp), color = Tokens.paper)
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PaperButton("Matches — Pair", { val fp = pendingFp; pendingFp = null; fingerprint = fp; sendPair(host, code, serverId, fp) }, Modifier.weight(1f), enabled = !busy)
                    PaperButton("Cancel", { pendingFp = null }, Modifier.weight(0.6f), primary = false, enabled = !busy)
                }
            }
        }
        if (pendingPlainHttp) {
            Spacer(Modifier.height(20.dp))
            Column(Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MicroLabel("Unencrypted connection", color = MaterialTheme.colorScheme.error)
                Text("This computer is serving plain HTTP without TLS (--no-tls). On shared Wi-Fi, captions and codes are not encrypted.", style = MaterialTheme.typography.bodyMedium, color = Tokens.paperDim)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PaperButton("Pair anyway", { pendingPlainHttp = false; sendPair(host, code, serverId, null) }, Modifier.weight(1f), enabled = !busy)
                    PaperButton("Cancel", { pendingPlainHttp = false }, Modifier.weight(0.6f), primary = false, enabled = !busy)
                }
            }
        }
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            if (error.isNotEmpty()) Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp))
        }
        if (pendingFp == null && !pendingPlainHttp) {
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                PaperButton(if (busy) "Checking…" else "Pair", { submit() }, Modifier.weight(1f), enabled = !busy && host.isNotBlank() && code.length >= 9)
                if (busy) LoadingIndicator(Modifier.width(40.dp).height(40.dp), color = Tokens.rose)
            }
        }
        Spacer(Modifier.height(20.dp))
        Text("Codes work once and expire after two minutes. If it says the code is wrong, press Pair phone again on the computer for a new one.",
            style = MaterialTheme.typography.bodySmall, color = Tokens.paperDim)
    }
}

@Composable
private fun PaperField(value: String, onChange: (String) -> Unit, label: String, placeholder: String, support: String?, keys: KeyboardOptions, enabled: Boolean) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), singleLine = true, enabled = enabled, label = { Text(label) }, placeholder = { Text(placeholder) },
        supportingText = support?.let { { Text(it) } }, keyboardOptions = keys, shape = RoundedCornerShape(16.dp), colors = fieldColors())

@Composable
private fun PaperField(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, label: String, placeholder: String, support: String?, keys: KeyboardOptions, enabled: Boolean, mono: Boolean) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), singleLine = true, enabled = enabled, label = { Text(label) }, placeholder = { Text(placeholder) },
        supportingText = support?.let { { Text(it) } }, keyboardOptions = keys, shape = RoundedCornerShape(16.dp), colors = fieldColors(),
        textStyle = if (mono) TextStyle(fontFamily = JetBrainsMono, fontSize = 22.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Medium) else TextStyle(fontFamily = DmSans, fontSize = 16.sp))

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Tokens.paper, unfocusedTextColor = Tokens.paper, disabledTextColor = Tokens.paperDim,
    focusedBorderColor = Tokens.paper, unfocusedBorderColor = Color.White.copy(alpha = 0.22f), disabledBorderColor = Color.White.copy(alpha = 0.1f),
    focusedLabelColor = Tokens.paper, unfocusedLabelColor = Tokens.paperDim, cursorColor = Tokens.rose,
    focusedPlaceholderColor = Tokens.paperDim.copy(alpha = 0.6f), unfocusedPlaceholderColor = Tokens.paperDim.copy(alpha = 0.6f),
    focusedSupportingTextColor = Tokens.paperDim, unfocusedSupportingTextColor = Tokens.paperDim,
)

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
