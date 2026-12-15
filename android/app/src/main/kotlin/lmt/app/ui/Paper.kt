package lmt.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The shared "paper" language for every screen except Home's stage and the live captions: typographic, hairline rules,
 * mono micro-labels, one filled pill for the primary action. Vermilion never appears here except for live things.
 */

/** Tiny uppercase mono label. */
@Composable
fun MicroLabel(text: String, modifier: Modifier = Modifier, color: Color = Tokens.paperDim, maxLines: Int = 1) =
    Text(text.uppercase(), style = MonoLabel, color = color, modifier = modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

@Composable
fun Hairline(modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = Tokens.alphaHairline)))

/** Page header: a mono kicker over a big serif title, announced as a heading. */
@Composable
fun ScreenHeader(kicker: String, title: String, modifier: Modifier = Modifier) {
    val compact = windowDp().second < 480
    Column(modifier.fillMaxWidth().padding(top = if (compact) 8.dp else 28.dp, bottom = if (compact) 8.dp else 20.dp)) {
        MicroLabel(kicker)
        Spacer(Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.headlineLarge.copy(fontSize = if (compact) 26.sp else 36.sp, lineHeight = if (compact) 32.sp else 42.sp),
            color = Tokens.paper, modifier = Modifier.semantics { heading() })
    }
}

/**
 * A scrolling page that follows the window: centred column up to 640 dp, 16 dp gutters on narrow windows, system insets
 * at the top and the sides (the navigation bar belongs to the shell).
 */
@Composable
fun PaperPage(modifier: Modifier = Modifier, insetBottom: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val (widthDp, _) = windowDp()
    val base = WindowInsetsSides.Top + WindowInsetsSides.Horizontal
    val sides = if (insetBottom) base + WindowInsetsSides.Bottom else base
    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing.only(sides)), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (widthDp < 360) 16.dp else 24.dp).padding(bottom = 32.dp), content = content)
    }
}

/** Back arrow and a quiet title, for full-screen destinations that hide the navigation. */
@Composable
fun BackBar(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Tokens.paper) }
        Text(title, style = MaterialTheme.typography.titleMedium, color = Tokens.paper, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 4.dp).semantics { heading() })
        actions()
    }
}

/** The one button shape: a 56 dp pill. Primary is paper on sumi; secondary is a raised dark pill. */
@Composable
fun PaperButton(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null,
    primary: Boolean = true, enabled: Boolean = true, destructive: Boolean = false, description: String? = null,
) {
    val bg = when { destructive -> Color.Transparent; primary -> Tokens.paper; else -> Tokens.sumiHigh }
    val fg = when { destructive -> MaterialTheme.colorScheme.error; primary -> Tokens.inkOnLight; else -> Tokens.paper }
    Row(
        modifier.heightIn(min = 56.dp).alpha(if (enabled) 1f else 0.38f).clip(CircleShape).background(bg)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (description != null) contentDescription = description }
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp), tint = fg); Spacer(Modifier.width(10.dp)) }
        Text(label, style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), color = fg)
    }
}

/** label on the left in mono, value on the right in the body face; hairline underneath. */
@Composable
fun FactRow(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Tokens.paper, onClick: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MicroLabel(label, Modifier.widthIn(min = 72.dp, max = 176.dp), maxLines = 2)
            Text(value, style = MaterialTheme.typography.bodyLarge, color = valueColor, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        Hairline()
    }
}

/** Speaker dots: stable per speaker key, no green (green means nothing here and the owner dislikes it). */
private val SpeakerDots = listOf(Color(0xFF6FB4EE), Color(0xFFB6A0F2), Color(0xFFEE93B8), Color(0xFFD9C473), Color(0xFFF0A06E))
fun speakerDot(key: String): Color = if (key == "you") Tokens.paper else SpeakerDots[(key.hashCode() and 0x7fffffff) % SpeakerDots.size]

/** A selectable pill (a radio button for TalkBack): paper when chosen, hairline outline otherwise. 48 dp tall. */
@Composable
fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).clip(CircleShape).background(if (selected) Tokens.paper else Color.Transparent)
            .border(1.dp, if (selected) Tokens.paper else Color.White.copy(alpha = 0.18f), CircleShape)
            .clickable(role = Role.RadioButton, onClick = onClick).semantics { this.selected = selected; role = Role.RadioButton }
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp), color = if (selected) Tokens.inkOnLight else Tokens.paper) }
}
