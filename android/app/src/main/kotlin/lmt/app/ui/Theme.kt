package lmt.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lmt.app.R

/**
 * Material 3 theme built from the brand tokens (design/tokens.json via Tokens.kt).
 *
 * The look: sumi black, warm paper ink, vermilion ONLY for live and the primary action, rose for Japanese, sky for English.
 * There is no green anywhere: "ready" is said with words and the dome, never a coloured card.
 */
private val DarkScheme = darkColorScheme(
    primary = Tokens.paper, onPrimary = Color(0xFF18181C),
    primaryContainer = Tokens.sumiHigh, onPrimaryContainer = Tokens.paper,
    inversePrimary = Color(0xFF3B3E4A),
    secondary = Color(0xFFC9C6BF), onSecondary = Color(0xFF211F1B),
    secondaryContainer = Color(0xFF2B2D34), onSecondaryContainer = Tokens.paper,
    tertiary = Tokens.rose, onTertiary = Color(0xFF4D1D20),
    tertiaryContainer = Color(0xFF4A2527), onTertiaryContainer = Color(0xFFFFD9D6),
    error = Color(0xFFFF8A80), onError = Color(0xFF4C0E0E),
    errorContainer = Color(0xFF4A1C1B), onErrorContainer = Color(0xFFFFDAD6),
    background = Tokens.sumi, onBackground = Tokens.paper,
    surface = Tokens.sumi, onSurface = Tokens.paper,
    surfaceVariant = Tokens.sumiHigh, onSurfaceVariant = Tokens.paperDim,
    surfaceTint = Tokens.paper,
    inverseSurface = Tokens.paper, inverseOnSurface = Color(0xFF18181C),
    outline = Color(0xFF77767B), outlineVariant = Color(0xFF2A2D36),
    scrim = Color(0xFF000000),
    surfaceDim = Color(0xFF0A0B0E), surfaceBright = Color(0xFF30333B),
    surfaceContainerLowest = Color(0xFF0A0B0E), surfaceContainerLow = Color(0xFF121317),
    surfaceContainer = Tokens.sumiRaised, surfaceContainerHigh = Tokens.sumiHigh, surfaceContainerHighest = Color(0xFF2A2D36),
)

/** Not used yet (the app is forced dark), but the structure is here so a light theme is one decision away. */
private val LightScheme = lightColorScheme(
    primary = Color(0xFF1B1D24), onPrimary = Tokens.paper,
    primaryContainer = Color(0xFFE9E6DF), onPrimaryContainer = Color(0xFF1B1D24),
    secondary = Color(0xFF5A5852), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE5E2DB), onSecondaryContainer = Color(0xFF1D1C18),
    tertiary = Color(0xFF8C3B3F), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDAD7), onTertiaryContainer = Color(0xFF3B0A0E),
    error = Color(0xFFB3261E), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF7F4EE), onBackground = Color(0xFF1B1D24),
    surface = Color(0xFFF7F4EE), onSurface = Color(0xFF1B1D24),
    surfaceVariant = Color(0xFFE9E6DF), onSurfaceVariant = Color(0xFF5A5852),
    outline = Color(0xFF7B7A75), outlineVariant = Color(0xFFCFCCC4),
)

/** Meaning colours that are not part of an M3 scheme. Status is always paired with an icon and a word, never colour alone. */
class LmtColors(
    val live: Color, val liveContainer: Color, val onLiveContainer: Color,
    val ready: Color, val readyContainer: Color, val onReadyContainer: Color,
    val warn: Color, val warnContainer: Color, val onWarnContainer: Color,
)

// "Ready" is deliberately neutral paper, not green.
private val DarkExtra = LmtColors(
    live = Tokens.vermilion, liveContainer = Color(0xFF3F1517), onLiveContainer = Color(0xFFFFD6D4),
    ready = Tokens.paper, readyContainer = Tokens.sumiHigh, onReadyContainer = Tokens.paper,
    warn = Color(0xFFE9B96E), warnContainer = Color(0xFF362A12), onWarnContainer = Color(0xFFFBE3B0),
)
private val LightExtra = LmtColors(
    live = Color(0xFFD32F2F), liveContainer = Color(0xFFFFDAD7), onLiveContainer = Color(0xFF410002),
    ready = Color(0xFF1B1D24), readyContainer = Color(0xFFE9E6DF), onReadyContainer = Color(0xFF1B1D24),
    warn = Color(0xFF8A5A00), warnContainer = Color(0xFFFFE3A8), onWarnContainer = Color(0xFF2B1A00),
)

val LocalLmtColors = staticCompositionLocalOf { DarkExtra }

object Lmt { val colors: LmtColors @Composable get() = LocalLmtColors.current }

/** The 4 dp grid. Names are the gap in dp so call sites read like the design spec. */
object Space { val s4 = 4.dp; val s8 = 8.dp; val s12 = 12.dp; val s16 = 16.dp; val s20 = 20.dp; val s24 = 24.dp; val s32 = 32.dp; val s48 = 48.dp }

/**
 * Bundled variable fonts (OFL, see android/NOTICE-fonts.md). Weights come from the variation axes, so one file serves every weight.
 * Japanese is not in these files: Android falls back to the system CJK font per glyph, which is what we want.
 */
@OptIn(ExperimentalTextApi::class)
private fun vf(res: Int, vararg weights: Int) = FontFamily(weights.map { w ->
    Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
})

val Fraunces = vf(R.font.fraunces_vf, 400, 500, 600)
val DmSans = vf(R.font.dmsans_vf, 400, 500, 600, 700)
val JetBrainsMono = vf(R.font.jetbrainsmono_vf, 400, 500)

/**
 * Full M3 type scale: DM Sans for the interface, Fraunces for display lines. Body text keeps the 1.5 line height
 * the transcript was designed around. Captions and micro-labels set their own Fraunces / mono styles where they are used.
 */
private fun type(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0, family: FontFamily = DmSans) =
    TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.sp)

private val LmtTypography = Typography(
    displayLarge = type(57, 62, FontWeight.Normal, -1.0, Fraunces), displayMedium = type(45, 50, FontWeight.Normal, -0.8, Fraunces),
    displaySmall = type(36, 42, FontWeight.Normal, -0.5, Fraunces),
    headlineLarge = type(32, 38, FontWeight.Normal, -0.4, Fraunces), headlineMedium = type(28, 34, FontWeight.Normal, -0.3, Fraunces),
    headlineSmall = type(24, 30, FontWeight.Medium, -0.2, Fraunces),
    titleLarge = type(22, 28, FontWeight.Medium, 0.0, Fraunces), titleMedium = type(16, 24, FontWeight.Medium, 0.1), titleSmall = type(14, 20, FontWeight.Medium, 0.1),
    bodyLarge = type(16, 24, FontWeight.Normal, 0.2), bodyMedium = type(14, 21, FontWeight.Normal, 0.2), bodySmall = type(12, 18, FontWeight.Normal, 0.3),
    labelLarge = type(14, 20, FontWeight.Medium, 0.1), labelMedium = type(12, 16, FontWeight.Medium, 0.4), labelSmall = type(11, 16, FontWeight.Medium, 0.5),
)

/** Tiny uppercase mono label: speaker names, status lines, timer captions. */
val MonoLabel = TextStyle(fontFamily = JetBrainsMono, fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.1.sp)

private val LmtShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(28.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LmtTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    val scheme: ColorScheme = if (darkTheme) DarkScheme else LightScheme
    CompositionLocalProvider(LocalLmtColors provides if (darkTheme) DarkExtra else LightExtra) {
        MaterialExpressiveTheme(
            colorScheme = scheme, typography = LmtTypography, shapes = LmtShapes,
            motionScheme = MotionScheme.expressive(), content = content,
        )
    }
}
