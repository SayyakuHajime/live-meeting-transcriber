package lmt.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

@Composable
fun LmtTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Tokens.surface, surface = Tokens.surface, surfaceContainer = Tokens.surfaceRaised,
            onBackground = Tokens.ink, onSurface = Tokens.ink, onSurfaceVariant = Tokens.muted,
            primary = Tokens.ink, onPrimary = Tokens.inkOnLight, error = Tokens.danger,
        ),
        content = content,
    )
}
