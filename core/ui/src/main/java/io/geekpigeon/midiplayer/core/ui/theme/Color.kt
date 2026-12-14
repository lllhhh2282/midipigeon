// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * MIDIPigeon M3 Expressive fallback palettes rooted in the app's cobalt-indigo mark
 * (`#A8C7FA` on `#1B1B22`), paired with studio-teal secondary and warm-plum tertiary.
 * Used on Android 9–11, previews, or when dynamic color is turned off.
 */
val MidiPigeonLightColors = lightColorScheme(
    primary = Color(0xFF3653A5),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE4FF),
    onPrimaryContainer = Color(0xFF001849),
    inversePrimary = Color(0xFFB2C5FF),
    secondary = Color(0xFF1F6668),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFBCECEB),
    onSecondaryContainer = Color(0xFF002021),
    tertiary = Color(0xFF7B4B8B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF7D8FF),
    onTertiaryContainer = Color(0xFF30093E),
    background = Color(0xFFF9F8FF),
    onBackground = Color(0xFF191B24),
    surface = Color(0xFFF9F8FF),
    onSurface = Color(0xFF191B24),
    surfaceVariant = Color(0xFFE3E4F0),
    onSurfaceVariant = Color(0xFF454756),
    surfaceTint = Color(0xFF3653A5),
    inverseSurface = Color(0xFF2E303A),
    inverseOnSurface = Color(0xFFF1F0F9),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF747687),
    outlineVariant = Color(0xFFC5C6D6),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFF9F8FF),
    surfaceDim = Color(0xFFD9D9E6),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F1FA),
    surfaceContainer = Color(0xFFECEBF5),
    surfaceContainerHigh = Color(0xFFE5E5F0),
    surfaceContainerHighest = Color(0xFFDFDFEB),
)

val MidiPigeonDarkColors = darkColorScheme(
    primary = Color(0xFFB2C5FF),
    onPrimary = Color(0xFF0B2A73),
    primaryContainer = Color(0xFF243F8C),
    onPrimaryContainer = Color(0xFFDCE4FF),
    inversePrimary = Color(0xFF3653A5),
    secondary = Color(0xFF8CD4D3),
    onSecondary = Color(0xFF003738),
    secondaryContainer = Color(0xFF074F51),
    onSecondaryContainer = Color(0xFFBCECEB),
    tertiary = Color(0xFFE6B5F7),
    onTertiary = Color(0xFF461B56),
    tertiaryContainer = Color(0xFF603370),
    onTertiaryContainer = Color(0xFFF7D8FF),
    background = Color(0xFF11121A),
    onBackground = Color(0xFFE5E5F0),
    surface = Color(0xFF11121A),
    onSurface = Color(0xFFE5E5F0),
    surfaceVariant = Color(0xFF454756),
    onSurfaceVariant = Color(0xFFC5C6D6),
    surfaceTint = Color(0xFFB2C5FF),
    inverseSurface = Color(0xFFE5E5F0),
    inverseOnSurface = Color(0xFF2E303A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF8E90A2),
    outlineVariant = Color(0xFF454756),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF373947),
    surfaceDim = Color(0xFF11121A),
    surfaceContainerLowest = Color(0xFF0C0D14),
    surfaceContainerLow = Color(0xFF191B24),
    surfaceContainer = Color(0xFF1E202B),
    surfaceContainerHigh = Color(0xFF282A36),
    surfaceContainerHighest = Color(0xFF333543),
)

/** Roles beyond Material 3's standard ColorScheme: positive feedback and expressive highlight fills. */
@Immutable
data class MidiPigeonExtendedColors(
    val positive: Color,
    val positiveContainer: Color,
    val onPositiveContainer: Color,
    val highlight: Color,
    val onHighlight: Color,
)

val MidiPigeonLightExtended = MidiPigeonExtendedColors(
    positive = Color(0xFF1B6D3B),
    positiveContainer = Color(0xFFC3EFCF),
    onPositiveContainer = Color(0xFF00210C),
    highlight = Color(0xFFFFB443),
    onHighlight = Color(0xFF291800),
)

val MidiPigeonDarkExtended = MidiPigeonExtendedColors(
    positive = Color(0xFF7FD9A3),
    positiveContainer = Color(0xFF0F4A28),
    onPositiveContainer = Color(0xFFC3EFCF),
    highlight = Color(0xFFFFBC57),
    onHighlight = Color(0xFF291800),
)

val LocalMidiPigeonExtendedColors = staticCompositionLocalOf { MidiPigeonLightExtended }

/** True-black OLED variant of a dark ColorScheme keeping container separation intact. */
fun ColorScheme.toAmoledBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = lerp(surfaceContainerLow, Color.Black, 0.6f),
    surfaceContainer = lerp(surfaceContainer, Color.Black, 0.35f),
    scrim = Color.Black,
)
