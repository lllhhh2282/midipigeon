package io.geekpigeon.midiplayer.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

// Placeholder color schemes — W-shell (T0.1) replaces these with full MD3
// dynamic-color theming. Kept minimal so the P0 baseline compiles.

private val LightColors = lightColorScheme()
private val DarkColors = darkColorScheme()

@Composable
fun MidiPigeonTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    // dynamicColor honored by the full T0.1 implementation; intentionally
    // unused in this placeholder to avoid dead placeholder logic.
    @Suppress("UNUSED_VARIABLE") val unused = dynamicColor
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
