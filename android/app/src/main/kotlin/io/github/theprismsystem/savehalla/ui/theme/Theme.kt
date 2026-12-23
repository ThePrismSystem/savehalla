package io.github.theprismsystem.savehalla.ui.theme

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

private val Scheme =
    darkColorScheme(
        primary = Tokens.Primary,
        onPrimary = Tokens.Ground,
        primaryContainer = Tokens.Selected,
        onPrimaryContainer = Tokens.Text,
        secondaryContainer = Tokens.OutlineVariant,
        onSecondaryContainer = Tokens.Text,
        tertiary = Tokens.NeedsAnswer,
        onTertiary = Tokens.Ground,
        background = Tokens.Ground,
        onBackground = Tokens.Text,
        surface = Tokens.Ground,
        onSurface = Tokens.Text,
        surfaceVariant = Tokens.Surface,
        onSurfaceVariant = Tokens.TextSecondary,
        surfaceContainerLowest = Tokens.Rail,
        surfaceContainerLow = Tokens.Ground,
        surfaceContainer = Tokens.Surface,
        surfaceContainerHigh = Tokens.SurfaceHigh,
        surfaceContainerHighest = Tokens.Selected,
        outline = Tokens.Outline,
        outlineVariant = Tokens.OutlineVariant,
        error = Tokens.Error,
        onError = Tokens.Ground,
    )

/** Dark first: the app is opened between games, often on a dimmed screen. */
@Composable
fun SaveHallaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = SaveHallaType) {
        CompositionLocalProvider(
            LocalTextSelectionColors provides TextSelectionColors(Tokens.Link, Tokens.Primary.copy(alpha = 0.4f)),
            content = content,
        )
    }
}
