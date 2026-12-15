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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import lmt.session.HomeStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The stage mood for every Home state: a living bilingual ink soundscape orb.
 * Three flowing voice ribbons (Indonesian paper, Japanese rose, English sky) breathe inside an
 * obsidian chamber and come alive with vermilion energy when recording.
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
 * Interactive Bilingual Ink Soundscape Orb: three organic voice ribbons (paper, rose, sky) flowing
 * inside a circular sumi chamber, with orbiting sparks, reactive live ripples, and haptic press.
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
    val loading = mode == DomeMode.Breathing || mode == DomeMode.Filling

    val smooth = if (reduced) tween<Float>(0) else tween(420)
    val liveAmt by animateFloatAsState(if (live) 1f else 0f, smooth, label = "liveAmt")
    val levelSmooth by animateFloatAsState(
        if (live) audioLevel.coerceIn(0f, 1f) else 0f,
        if (reduced) tween(0) else spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "levelSmooth",
    )

    val inf = rememberInfiniteTransition(label = "voiceOrb")
    val phase by if (!reduced) inf.animateFloat(
        0f, 2f * PI.toFloat(),
        infiniteRepeatable(tween(if (live) 2800 else 6400, easing = LinearEasing)),
        label = "wavePhase",
    ) else remember { mutableFloatStateOf(0.9f) }

    val orbit by if (!reduced) inf.animateFloat(
        0f, 2f * PI.toFloat(),
        infiniteRepeatable(tween(if (live) 8000 else 15000, easing = LinearEasing)),
        label = "orbit",
    ) else remember { mutableFloatStateOf(1.1f) }

    val pulse by if (!reduced && (live || loading)) inf.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(if (live) 1500 else 2100, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "pulse",
    ) else remember { mutableFloatStateOf(0f) }

    val auraColor by animateColorAsState(
        when {
            live -> Tokens.vermilion
            error -> Color(0xFFFF6B6B)
            muted -> Color(0xFF454954)
            else -> Tokens.rose
        },
        if (reduced) tween(0) else tween(420),
        label = "auraColor",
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

    val chamberPath = remember { Path() }
    val wavePath = remember { Path() }
    val fillPath = remember { Path() }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 10f)) }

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
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val orbR = size.minDimension * 0.38f

            // 1. Ambient outer bloom
            val bloomAlpha = when {
                live -> 0.42f + 0.22f * levelSmooth
                error -> 0.28f
                outline -> 0.14f
                muted -> 0.08f
                else -> 0.22f
            }
            drawCircle(
                Brush.radialGradient(
                    listOf(auraColor.copy(alpha = bloomAlpha), auraColor.copy(alpha = bloomAlpha * 0.22f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = orbR * (1.58f + 0.16f * liveAmt),
                ),
                radius = orbR * (1.58f + 0.16f * liveAmt),
                center = Offset(cx, cy),
            )

            // 2. Expanding concentric ripples when live or connecting
            if (pulse > 0.01f && !reduced) {
                val expand = orbR + orbR * (0.48f * pulse + 0.14f * levelSmooth)
                val rippleColor = if (live) Tokens.vermilion else Tokens.rose
                drawCircle(
                    color = rippleColor.copy(alpha = (1f - pulse) * (if (live) 0.55f else 0.32f)),
                    radius = expand,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.dp.toPx()),
                )
            }

            // 3. Obsidian sound chamber body (reuses pre-allocated Path — zero per-frame allocations)
            chamberPath.reset()
            chamberPath.addOval(androidx.compose.ui.geometry.Rect(cx - orbR, cy - orbR, cx + orbR, cy + orbR))
            if (!outline) {
                drawCircle(
                    Brush.radialGradient(
                        listOf(
                            if (live) Color(0xFF2A1412) else Color(0xFF1A1B21),
                            Color(0xFF0E0F13),
                        ),
                        center = Offset(cx, cy - orbR * 0.25f),
                        radius = orbR * 1.15f,
                    ),
                    radius = orbR,
                    center = Offset(cx, cy),
                )
            }

            // 4. Three living bilingual voice ribbons clipped neatly inside the orb
            clipPath(chamberPath) {
                val baseAmp = when {
                    muted -> orbR * 0.03f
                    outline -> orbR * 0.07f
                    live -> orbR * (0.20f + 0.24f * levelSmooth)
                    loading -> orbR * 0.14f
                    else -> orbR * 0.13f
                }

                val left = cx - orbR
                val span = orbR * 2f
                fun drawRibbon(color: Color, freq: Float, speed: Float, phaseOffset: Float, ampScale: Float, yShift: Float, strokeDp: Float, fillAlpha: Float) {
                    wavePath.reset()
                    fillPath.reset()
                    val freqTwoPi = (2.0 * PI * freq).toFloat()
                    val amp = baseAmp * ampScale
                    val ph = phase * speed + phaseOffset
                    for (i in 0..WAVE_STEPS) {
                        val u = WAVE_U[i]
                        val x = left + u * span
                        val y = cy + yShift + sin(u * freqTwoPi + ph) * amp * WAVE_HANN[i]
                        if (i == 0) {
                            wavePath.moveTo(x, y)
                            fillPath.moveTo(x, cy + orbR)
                            fillPath.lineTo(x, y)
                        } else {
                            wavePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo(left + span, cy + orbR)
                    fillPath.close()
                    if (!outline && !muted) {
                        drawPath(
                            fillPath,
                            Brush.verticalGradient(listOf(color.copy(alpha = fillAlpha), Color.Transparent), startY = cy - orbR * 0.4f, endY = cy + orbR),
                        )
                    }
                    drawPath(wavePath, color, style = Stroke(width = strokeDp.dp.toPx(), cap = StrokeCap.Round))
                }

                drawRibbon(
                    color = if (muted) Tokens.paperDim.copy(alpha = 0.25f) else Tokens.sky.copy(alpha = if (outline) 0.45f else 0.72f),
                    freq = 1.6f, speed = 1.0f, phaseOffset = 2.1f, ampScale = 0.85f, yShift = orbR * 0.12f, strokeDp = 2.4f, fillAlpha = 0.10f,
                )
                drawRibbon(
                    color = if (muted) Tokens.paperDim.copy(alpha = 0.30f) else Tokens.rose.copy(alpha = if (outline) 0.55f else 0.85f),
                    freq = 2.1f, speed = -1.3f, phaseOffset = 0.7f, ampScale = 1.05f, yShift = -orbR * 0.06f, strokeDp = 2.8f, fillAlpha = 0.13f,
                )
                drawRibbon(
                    color = when {
                        muted -> Tokens.paperDim.copy(alpha = 0.35f)
                        live -> Tokens.vermilion.copy(alpha = 0.95f)
                        error -> Color(0xFFFF8A80)
                        else -> Tokens.paper.copy(alpha = if (outline) 0.60f else 0.92f)
                    },
                    freq = 2.6f, speed = 1.6f, phaseOffset = 0f, ampScale = 0.95f, yShift = 0f, strokeDp = 3.2f, fillAlpha = 0.12f,
                )

                // Subtle top specular highlight on the glass rim
                if (!outline) {
                    drawCircle(
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent), startY = cy - orbR, endY = cy),
                        radius = orbR,
                        center = Offset(cx, cy),
                    )
                }
            }

            // 5. Crisp orb border ring (dashed when unpaired/cert-changed, luminous vermilion when live)
            if (outline) {
                drawCircle(
                    color = Tokens.domeLine.copy(alpha = 0.85f),
                    radius = orbR,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.dp.toPx(), pathEffect = dashEffect),
                )
            } else {
                drawCircle(
                    Brush.sweepGradient(
                        listOf(
                            if (live) Tokens.vermilion else Tokens.rose.copy(alpha = 0.65f),
                            if (live) Tokens.rose else Tokens.sky.copy(alpha = 0.55f),
                            if (live) Tokens.vermilion.copy(alpha = 0.8f) else Tokens.paper.copy(alpha = 0.35f),
                            if (live) Tokens.vermilion else Tokens.rose.copy(alpha = 0.65f),
                        ),
                        center = Offset(cx, cy),
                    ),
                    radius = orbR,
                    center = Offset(cx, cy),
                    style = Stroke(width = if (live) 2.6.dp.toPx() else 1.6.dp.toPx()),
                )
            }

            // 6. Three orbiting language sparks (rose JA, sky EN, paper/vermilion ID)
            if (!muted) {
                val sparks = listOf(
                    Triple(0f, Tokens.rose, 4.5.dp.toPx()),
                    Triple(2.1f, Tokens.sky, 4.dp.toPx()),
                    Triple(4.2f, if (live) Tokens.vermilion else Tokens.paper, 3.8.dp.toPx()),
                )
                for ((offset, color, radiusPx) in sparks) {
                    val angle = orbit + offset
                    val dist = orbR * (1.16f + 0.05f * sin(angle * 2f))
                    val sx = cx + cos(angle) * dist
                    val sy = cy + sin(angle) * dist * 0.92f
                    val a = if (outline) 0.45f else if (live) 0.95f else 0.72f
                    drawCircle(
                        Brush.radialGradient(listOf(color.copy(alpha = a * 0.5f), Color.Transparent), center = Offset(sx, sy), radius = radiusPx * 2.8f),
                        radius = radiusPx * 2.8f,
                        center = Offset(sx, sy),
                    )
                    drawCircle(color.copy(alpha = a), radius = radiusPx, center = Offset(sx, sy))
                }
            }
        }
    }
}

private const val WAVE_STEPS = 56
private val WAVE_U = FloatArray(WAVE_STEPS + 1) { it / WAVE_STEPS.toFloat() }
private val WAVE_HANN = FloatArray(WAVE_STEPS + 1) { i ->
    val s = sin(WAVE_U[i] * PI).toFloat()
    s * s
}
