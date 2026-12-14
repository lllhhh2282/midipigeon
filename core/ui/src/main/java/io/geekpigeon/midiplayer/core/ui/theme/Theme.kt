// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTonalElevationEnabled
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * MIDIPigeon Material 3 Expressive theme.
 *
 * Installs expressive shapes, emphasized typography tokens, physics-based spring motion
 * ([ExpressiveMotionScheme]), and extended color roles on top of [MaterialTheme].
 * Android 12+ follows wallpaper dynamic color when [dynamicColor] is true; Android 9–11 and
 * previews use MIDIPigeon's cobalt-indigo tonal palette.
 */
@Composable
fun MidiPigeonTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    amoledBlack: Boolean = false,
    motionScheme: ExpressiveMotionScheme = MidiPigeonMotionSchemes.expressive(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> MidiPigeonDarkColors
        else -> MidiPigeonLightColors
    }
    val amoled = darkTheme && amoledBlack
    val colorScheme = remember(baseScheme, amoled) {
        if (amoled) baseScheme.toAmoledBlack() else baseScheme
    }
    val extendedColors = if (darkTheme) MidiPigeonDarkExtended else MidiPigeonLightExtended

    CompositionLocalProvider(
        LocalMidiPigeonExtendedColors provides extendedColors,
        LocalExpressiveType provides ExpressiveTypeTokens(),
        LocalExpressiveMotionScheme provides motionScheme,
        LocalTonalElevationEnabled provides !amoled,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = MidiPigeonShapes,
            typography = MidiPigeonTypography,
            content = content,
        )
    }
}

object MidiPigeonThemeDefaults {
    val extendedColors: MidiPigeonExtendedColors
        @Composable get() = LocalMidiPigeonExtendedColors.current

    val expressiveType: ExpressiveTypeTokens
        @Composable get() = LocalExpressiveType.current

    val motionScheme: ExpressiveMotionScheme
        @Composable get() = LocalExpressiveMotionScheme.current
}
