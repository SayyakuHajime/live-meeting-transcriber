package lmt.app.ui

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import lmt.app.R
import lmt.session.HomeStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The stage mood for every Home state: one character (our bilingual kitsune) with a distinct
 * posture, ink aura, and kitsunebi (foxfire) rhythm for each state.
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

/**
 * Interactive Kitsune stage: our hand-drawn bilingual fox over animated rose/sky ink strokes,
 * a warm vermilion live sun-glow, orbiting kitsunebi (foxfire) sparks, and reactive audio ripples.
 */
@Composable
fun Dome(
    mode: DomeMode,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 320.dp,
    audioLevel: Float = 0f,
    onClick: (() -> Unit)? = null,
    clickLabel: String? = null,
    description: String = "",
) {
    val reduced = rememberReducedMotion()
    val haptics = LocalHapticFeedback.current
    val live = mode == DomeMode.Live
    val outline = mode == DomeMode.Outline
    val muted = mode == DomeMode.Sunk || mode == DomeMode.Off
    val error = mode == DomeMode.Broken

    val spatial = if (reduced) tween<Float>(0) else spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow)
    val smooth = if (reduced) tween<Float>(0) else tween(420)
    val liveAmt by animateFloatAsState(if (live) 1f else 0f, smooth, label = "liveAmt")
    val levelSmooth by animateFloatAsState(
        if (live) audioLevel.coerceIn(0f, 1f) else 0f,
        if (reduced) tween(0) else spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
        label = "levelSmooth",
    )

    val inf = rememberInfiniteTransition(label = "kitsuneStage")
    val orbit by if (!reduced) inf.animateFloat(
        0f, 2f * PI.toFloat(),
        infiniteRepeatable(tween(if (live) 7000 else 13000, easing = LinearEasing)),
        label = "orbit",
    ) else remember { mutableFloatStateOf(0.8f) }

    val floatPhase by if (!reduced) inf.animateFloat(
        -1f, 1f,
        infiniteRepeatable(tween(if (live) 1800 else 3200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "float",
    ) else remember { mutableFloatStateOf(0f) }

    val pulse by if (!reduced && (live || mode == DomeMode.Breathing || mode == DomeMode.Filling)) inf.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(if (live) 1600 else 2000, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "pulse",
    ) else remember { mutableFloatStateOf(0f) }

    val auraTint by animateColorAsState(
        when {
            live -> Tokens.vermilion
            error -> Color(0xFFFF6B6B)
            muted -> Color(0xFF4A4E5A)
            else -> Tokens.rose
        },
        if (reduced) tween(0) else tween(420),
        label = "auraTint",
    )

    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        if (pressed) 0.93f else 1f,
        if (reduced) tween(0) else spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )

    val tap = if (onClick != null) {
        Modifier
            .semantics { role = Role.Button; contentDescription = description }
            .clickable(
                interactionSource = source,
                indication = null,
                onClickLabel = clickLabel,
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
            )
    } else {
        Modifier.semantics { contentDescription = description }
    }

    val floatDp = if (reduced || muted) 0f else floatPhase * (if (live) 5f else 3.5f)
    val foxAlpha = when {
        outline -> 0.72f
        muted -> 0.45f
        else -> 1f
    }
    val desatFilter = remember(muted) {
        if (muted) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.25f) }) else null
    }

    Box(
        modifier
            .widthIn(max = maxWidth)
            .aspectRatio(1.12f)
            .then(tap)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        contentAlignment = Alignment.Center,
    ) {
        // Layer 1: Bilingual dual-ink aura, vermilion live bloom, sound ripples, and orbiting kitsunebi
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val r = size.minDimension * 0.42f

            // Soft radial glow behind the kitsune
            val glowAlpha = when {
                live -> 0.42f + 0.18f * levelSmooth
                outline -> 0.14f
                muted -> 0.08f
                else -> 0.22f
            }
            drawCircle(
                Brush.radialGradient(
                    listOf(auraTint.copy(alpha = glowAlpha), auraTint.copy(alpha = glowAlpha * 0.28f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = r * (1.38f + 0.12f * liveAmt),
                ),
                radius = r * (1.38f + 0.12f * liveAmt),
                center = Offset(cx, cy),
            )

            // Colliding bilingual ink brush strokes: rose (Japanese) + sky (English)
            val inkAlpha = when {
                muted -> 0.16f
                outline -> 0.24f
                live -> 0.52f
                else -> 0.34f
            }
            rotate(degrees = -16f + sin(orbit) * 4f, pivot = Offset(cx, cy)) {
                val rosePath = Path().apply {
                    moveTo(cx - r * 0.92f, cy + r * 0.28f)
                    quadraticTo(cx - r * 0.22f, cy - r * 0.72f, cx + r * 0.82f, cy - r * 0.24f)
                }
                drawPath(
                    rosePath,
                    Brush.horizontalGradient(listOf(Color.Transparent, Tokens.rose.copy(alpha = inkAlpha), Tokens.vermilion.copy(alpha = inkAlpha * 0.9f), Color.Transparent)),
                    style = Stroke(width = r * 0.26f, cap = StrokeCap.Round),
                )
            }
            rotate(degrees = 14f + cos(orbit) * 4f, pivot = Offset(cx, cy)) {
                val skyPath = Path().apply {
                    moveTo(cx - r * 0.84f, cy - r * 0.18f)
                    quadraticTo(cx + r * 0.18f, cy + r * 0.76f, cx + r * 0.92f, cy + r * 0.12f)
                }
                drawPath(
                    skyPath,
                    Brush.horizontalGradient(listOf(Color.Transparent, Tokens.sky.copy(alpha = inkAlpha * 0.9f), Color(0xFF4B7BB8).copy(alpha = inkAlpha * 0.7f), Color.Transparent)),
                    style = Stroke(width = r * 0.22f, cap = StrokeCap.Round),
                )
            }

            // Enso-style framing ring (dashed when unpaired/cert-changed, solid crisp glow when live)
            val ringR = r * 0.94f
            if (outline) {
                drawCircle(
                    color = Tokens.domeLine.copy(alpha = 0.75f),
                    radius = ringR,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 12f))),
                )
            } else {
                drawCircle(
                    color = if (live) Tokens.vermilion.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.12f),
                    radius = ringR,
                    center = Offset(cx, cy),
                    style = Stroke(width = if (live) 2.2.dp.toPx() else 1.2.dp.toPx()),
                )
            }

            // Expanding pulse ring when live, connecting, or loading engine
            if (pulse > 0.01f && !reduced) {
                val expand = ringR + r * (0.36f * pulse + 0.12f * levelSmooth)
                val ringColor = if (live) Tokens.vermilion else Tokens.rose
                drawCircle(
                    color = ringColor.copy(alpha = (1f - pulse) * (if (live) 0.55f else 0.35f)),
                    radius = expand,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.dp.toPx()),
                )
            }

            // Three orbiting kitsunebi (foxfire) sparks: rose (JA), sky (EN), paper (ID)
            if (!muted) {
                val sparks = listOf(
                    Triple(0f, Tokens.rose, 5.dp.toPx()),
                    Triple(2.1f, Tokens.sky, 4.5.dp.toPx()),
                    Triple(4.2f, if (live) Tokens.vermilion else Tokens.paper, 4.dp.toPx()),
                )
                for ((offset, color, radiusPx) in sparks) {
                    val angle = orbit + offset
                    val dist = ringR * (1.06f + 0.06f * sin(angle * 2f))
                    val sx = cx + cos(angle) * dist
                    val sy = cy + sin(angle) * dist * 0.86f
                    val alpha = if (outline) 0.45f else if (live) 0.95f else 0.72f
                    drawCircle(
                        Brush.radialGradient(listOf(color.copy(alpha = alpha * 0.55f), Color.Transparent), center = Offset(sx, sy), radius = radiusPx * 2.8f),
                        radius = radiusPx * 2.8f,
                        center = Offset(sx, sy),
                    )
                    drawCircle(color.copy(alpha = alpha), radius = radiusPx, center = Offset(sx, sy))
                }
            }
        }

        // Layer 2: The hand-drawn Kitsune mascot, floating gently and scaling subtly with audio
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            colorFilter = desatFilter,
            modifier = Modifier
                .fillMaxSize(0.86f)
                .graphicsLayer {
                    translationY = floatDp.dp.toPx()
                    val audioBoost = 1f + levelSmooth * 0.055f + liveAmt * 0.03f
                    scaleX = audioBoost
                    scaleY = audioBoost
                    alpha = foxAlpha
                },
        )
    }
}
