package lmt.app.ui

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import lmt.session.HomeStatus

/**
 * How the dome looks. The same drawing carries every Home state, so a state is a posture of one object, not a different screen:
 * Idle is the dim sun waiting to be tapped, Live is risen and vermilion, the rest are things that can be wrong or in progress.
 */
enum class DomeMode { Idle, Live, Outline, Breathing, Sunk, Filling, Broken, Off }

fun domeModeFor(s: HomeStatus): DomeMode = when (s) {
    HomeStatus.Ready -> DomeMode.Idle
    HomeStatus.Recording -> DomeMode.Live
    HomeStatus.NotPaired, HomeStatus.AuthLost, HomeStatus.CertMismatch -> DomeMode.Outline
    HomeStatus.Connecting -> DomeMode.Breathing
    HomeStatus.Unreachable -> DomeMode.Sunk
    HomeStatus.EngineLoading -> DomeMode.Filling
    HomeStatus.EngineError -> DomeMode.Broken
    HomeStatus.EngineOff, HomeStatus.TooNew -> DomeMode.Off
}

@Composable
fun rememberReducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

// Drawing happens in a 300 x 210 logical box and is scaled to the real width, so the proportions never depend on the window.
private const val W = 300f
private const val H = 210f
private const val R = 110f          // dome radius
private const val BASE_CORNER = 10f

private fun domePath(base: Float): Path = Path().apply {
    val cy = base - BASE_CORNER
    moveTo(150f - R, cy)
    arcTo(Rect(150f - R, cy - R, 150f + R, cy + R), 180f, 180f, false)
    quadraticTo(150f + R - 2f, base, 150f + R - 12f, base)
    lineTo(150f - R + 12f, base)
    quadraticTo(150f - R + 2f, base, 150f - R, cy)
    close()
}

/**
 * The sun: a dome over two caption bars (the app icon, made big enough to be the control). [onClick] makes it a button.
 * [description] is what TalkBack says; it must say what a tap does.
 */
@Composable
fun Dome(
    mode: DomeMode, modifier: Modifier = Modifier, maxWidth: Dp = 340.dp, onClick: (() -> Unit)? = null,
    clickLabel: String? = null, description: String = "",
) {
    val reduced = rememberReducedMotion()
    val live = mode == DomeMode.Live
    val sunk = mode == DomeMode.Sunk
    val outline = mode == DomeMode.Outline

    // Expressive spring: the rise overshoots a little and settles. With animations off it snaps.
    val spatial = if (reduced) tween<Float>(0) else spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow)
    val effects = if (reduced) tween<Float>(0) else tween(420)
    val rise by animateFloatAsState(if (live) 1f else 0f, spatial, label = "rise")
    val sink by animateFloatAsState(if (sunk) 1f else 0f, spatial, label = "sink")
    val fillAmt by animateFloatAsState(if (live) 1f else 0f, effects, label = "fill")
    val glow by animateFloatAsState(if (live) 1f else 0f, effects, label = "glow")
    val barLit by animateFloatAsState(if (live) 1f else 0f, effects, label = "barLit")
    val domeFill by animateColorAsState(
        when (mode) { DomeMode.Sunk, DomeMode.Off -> Color(0xFF24262D); DomeMode.Outline -> Color.Transparent; else -> Tokens.domeDim },
        if (reduced) tween(0) else tween(420), label = "domeFill",
    )

    val inf = rememberInfiniteTransition(label = "stage")
    val breathe by if (mode == DomeMode.Breathing && !reduced) inf.animateFloat(0.45f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "breathe")
    else remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    val filling by if (mode == DomeMode.Filling && !reduced) inf.animateFloat(0.08f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "filling")
    else remember { androidx.compose.runtime.mutableFloatStateOf(if (mode == DomeMode.Filling) 0.5f else 0f) }

    // No clip and no ripple: the glow must be free to spread past the box. Press feedback is a small scale instead.
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.97f else 1f, if (reduced) tween(0) else spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium), label = "press")
    val tap = (if (onClick != null) Modifier.semantics { role = Role.Button; contentDescription = description }
        .clickable(interactionSource = source, indication = null, onClickLabel = clickLabel, role = Role.Button, onClick = onClick)
    else Modifier.semantics { contentDescription = description }).graphicsLayer { scaleX = press; scaleY = press }

    Box(modifier.widthIn(max = maxWidth).aspectRatio(W / H).then(tap), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val k = size.width / W
            scale(k, k, pivot = Offset.Zero) {                  // everything below is in the 300 x 210 logical box
                val dash = PathEffect.dashPathEffect(floatArrayOf(7f, 6f))
                val barBase = 150f - 30f * rise                 // the caption bars never sink; only the dome does
                val base = barBase + 36f * sink                 // the dome's flat bottom
                val clipBottom = if (sink > 0.01f) barBase + 4f + (1f - sink) * 120f else H + 200f   // the horizon a sunk dome sets behind
                val sw = 1.6f

                if (glow > 0.01f) drawCircle(
                    Brush.radialGradient(listOf(Tokens.vermilion.copy(alpha = 0.40f * glow), Tokens.vermilion.copy(alpha = 0.10f * glow), Color.Transparent), center = Offset(150f, base - 10f), radius = 190f),
                    radius = 190f, center = Offset(150f, base - 10f),
                )

                clipRect(0f, 0f, W, clipBottom) {
                    val path = domePath(base)
                    val fill = if (mode == DomeMode.Breathing) domeFill.copy(alpha = breathe)
                    else if (mode == DomeMode.Broken) Color(0xFF2A1416) else lerp(domeFill, Tokens.vermilion, fillAmt)
                    if (!outline) drawPath(path, fill)
                    if (mode == DomeMode.Filling) clipRect(0f, base - filling * (R + BASE_CORNER), W, H + 200f) { drawPath(path, Tokens.domeLine) }
                    when {
                        outline -> drawPath(path, Tokens.domeLine, style = Stroke(sw, pathEffect = dash))
                        mode == DomeMode.Idle || mode == DomeMode.Breathing || mode == DomeMode.Filling ->
                            drawPath(path, Tokens.domeLine.copy(alpha = 1f - fillAmt), style = Stroke(sw))
                        mode == DomeMode.Broken -> drawPath(path, Color(0xFFB4504F), style = Stroke(sw * 1.4f))
                        else -> {}
                    }
                    if (mode == DomeMode.Broken) {
                        val pts = listOf(138f to base - 112f, 156f to base - 84f, 140f to base - 62f, 162f to base - 36f, 148f to base - 8f)
                        val crack = Path().apply { moveTo(pts[0].first, pts[0].second); for (p in pts.drop(1)) lineTo(p.first, p.second) }
                        drawPath(crack, Color(0xFFFF8A80), style = Stroke(2.6f, cap = StrokeCap.Round))
                    }
                }

                // caption bars: dim (dashed when unpaired) at rest, paper and rose when live
                val barTop = barBase + 22f
                val bar2W = 112f + 40f * barLit
                if (outline) {
                    drawBar(30f, barTop, 240f, 14f, Tokens.domeLine, dash, sw)
                    drawBar(150f - bar2W / 2, barTop + 26f, bar2W, 12f, Tokens.domeLine, dash, sw)
                } else {
                    drawRoundRect(lerp(Tokens.barIdle, Tokens.paper, barLit), Offset(30f, barTop), Size(240f, 14f), CornerRadius(7f))
                    drawRoundRect(lerp(Tokens.barIdle.copy(alpha = 0.7f), Tokens.rose, barLit), Offset(150f - bar2W / 2, barTop + 26f), Size(bar2W, 12f), CornerRadius(6f))
                }
            }
        }
    }
}

private fun DrawScope.drawBar(x: Float, y: Float, w: Float, h: Float, color: Color, dash: PathEffect, sw: Float) =
    drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(h / 2f), style = Stroke(sw, pathEffect = dash))
