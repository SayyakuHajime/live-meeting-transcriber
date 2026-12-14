package lmt.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun hairline() = Color.White.copy(alpha = Tokens.alphaHairline)

@Composable
fun Pill(
    label: String, onClick: () -> Unit, fill: Color, content: Color, modifier: Modifier = Modifier, dot: Color? = null, description: String = label,
) {
    Row(
        modifier
            .height(48.dp)                                   // 48 dp touch target
            .clip(RoundedCornerShape(50))
            .background(fill)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (dot != null) { Box(Modifier.size(10.dp).background(dot, RoundedCornerShape(2.dp))); Spacer(Modifier.width(10.dp)) }
        Text(label, color = content, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

/** Calm stop: dark-crimson tint with a light red label, so it does not pull the eye while reading. */
@Composable
fun StopPill(onClick: () -> Unit, modifier: Modifier = Modifier) =
    Pill("Stop", onClick, Tokens.dangerTint.copy(alpha = Tokens.alphaDangerTint), Tokens.danger, modifier, dot = Tokens.danger, description = "Stop recording")

@Composable
fun StartPill(onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) =
    Pill("Start", if (enabled) onClick else ({}), if (enabled) Tokens.ink else Tokens.ink.copy(alpha = 0.3f), Tokens.inkOnLight, modifier, description = "Start recording")

@Composable
fun GhostButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.height(48.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Tokens.muted, fontSize = 14.sp) }
}

@Composable
fun LatencyPill(lag: Double, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = Tokens.alphaPillFill)).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text("%.1fs".format(lag), color = Tokens.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun JumpToLive(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.height(40.dp).clip(RoundedCornerShape(50)).background(Tokens.surfacePill).border(1.dp, hairline(), RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { Text("Jump to live ↓", color = Tokens.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
}

@Composable
fun SpeakerHeader(name: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(name, color = Tokens.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun StatusDot(color: Color) = Box(Modifier.size(8.dp).background(color, CircleShape))

/** Full-width primary action: light fill on the dark surface, the same language as the Start pill but easier to hit. */
@Composable
fun PrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(50))
            .background(if (enabled) Tokens.ink else Tokens.ink.copy(alpha = 0.14f))
            .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (enabled) Tokens.inkOnLight else Tokens.muted, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun SecondaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false) {
    Box(
        modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(50)).border(1.dp, hairline().copy(alpha = 0.22f), RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (danger) Tokens.danger else Tokens.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Tokens.surfaceRaised)
            .border(1.dp, hairline(), RoundedCornerShape(20.dp)).padding(20.dp),
    ) { content() }
}

@Composable
fun Chip(text: String, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = Tokens.alphaPillFill)).padding(horizontal = 10.dp, vertical = 5.dp)) {
        Text(text, color = Tokens.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun Step(n: Int, text: String) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(26.dp).background(Color.White.copy(alpha = 0.09f), CircleShape), contentAlignment = Alignment.Center) {
            Text("$n", color = Tokens.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(14.dp))
        Text(text, color = Tokens.ink, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
fun Column16(content: @Composable () -> Unit) = Column(Modifier.padding(horizontal = 16.dp)) { content() }
