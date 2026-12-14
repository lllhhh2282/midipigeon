// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonThemeDefaults
import io.geekpigeon.midiplayer.core.ui.theme.rememberReducedMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * M3 Expressive abstract shape library for avatars, hero icon seats, and score badges.
 * Give each domain entity one consistent shape:
 * - Songs / MIDI tracks: [Clover4]
 * - SoundFonts: [Cookie9] (or [Gem] for built-in assets)
 * - Albums: [Cookie6], Artists: [Pebble], Folders: [Arch]
 * - Active / Playing / Rating highlights: [SoftBurst] / [Sunny]
 */
enum class ExpressiveShapeKind {
    Circle,
    Clover4,
    Cookie6,
    Cookie9,
    SoftBurst,
    Sunny,
    Pebble,
    Arch,
    Gem,
}

private const val CONTOUR_SAMPLES = 96

private fun contourRadius(kind: ExpressiveShapeKind, theta: Double): Float {
    val r = when (kind) {
        ExpressiveShapeKind.Circle -> 0.94
        ExpressiveShapeKind.Clover4 -> 0.78 + 0.18 * cos(4.0 * (theta - PI / 4.0))
        ExpressiveShapeKind.Cookie6 -> 0.85 + 0.11 * cos(6.0 * theta)
        ExpressiveShapeKind.Cookie9 -> 0.87 + 0.09 * cos(9.0 * theta)
        ExpressiveShapeKind.SoftBurst -> 0.81 + 0.15 * cos(10.0 * theta)
        ExpressiveShapeKind.Sunny -> 0.84 + 0.12 * cos(12.0 * theta)
        ExpressiveShapeKind.Pebble -> {
            val c = abs(cos(theta))
            val s = abs(sin(theta))
            val superEllipse = 0.86 / (c.pow(2.8) + s.pow(2.8)).pow(1.0 / 2.8)
            superEllipse * (0.97 + 0.05 * cos(2.0 * (theta - 0.6)))
        }
        ExpressiveShapeKind.Arch -> {
            // Semicircular upper dome (sin(theta) <= 0 in canvas coordinates) with softly rounded flat base.
            val cs = cos(theta)
            val sn = sin(theta)
            if (sn <= 0.0) {
                0.92
            } else {
                val rx = abs(cs)
                val ry = sn
                val box = 0.90 / (rx.pow(4.2) + ry.pow(4.2)).pow(1.0 / 4.2)
                box.coerceAtMost(0.95)
            }
        }
        ExpressiveShapeKind.Gem -> {
            val c = abs(cos(theta))
            val s = abs(sin(theta))
            0.94 / (c.pow(1.45) + s.pow(1.45)).pow(1.0 / 1.45)
        }
    }
    return r.toFloat()
}

private fun buildMorphPath(
    from: ExpressiveShapeKind,
    to: ExpressiveShapeKind,
    fraction: Float,
    size: Size,
): Path {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val half = min(size.width, size.height) / 2f
    val clamped = fraction.coerceIn(0f, 1f)
    val pts = Array(CONTOUR_SAMPLES) { i ->
        val theta = (2.0 * PI * i) / CONTOUR_SAMPLES
        val rFrom = contourRadius(from, theta)
        val rTo = contourRadius(to, theta)
        val r = (rFrom + (rTo - rFrom) * clamped) * half
        Offset(
            x = cx + (r * cos(theta)).toFloat(),
            y = cy + (r * sin(theta)).toFloat(),
        )
    }
    return Path().apply {
        val last = pts[CONTOUR_SAMPLES - 1]
        val first = pts[0]
        moveTo((last.x + first.x) / 2f, (last.y + first.y) / 2f)
        for (i in 0 until CONTOUR_SAMPLES) {
            val curr = pts[i]
            val next = pts[(i + 1) % CONTOUR_SAMPLES]
            quadraticTo(curr.x, curr.y, (curr.x + next.x) / 2f, (curr.y + next.y) / 2f)
        }
        close()
    }
}

/** Static Compose [Shape] for any [ExpressiveShapeKind]. */
fun expressiveShape(kind: ExpressiveShapeKind): Shape = object : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = Outline.Generic(buildMorphPath(kind, kind, 1f, size))
}

/**
 * Tonal M3E shape avatar / hero icon seat. Changing [shape] smoothly morphs the silhouette
 * along `MaterialTheme.motionScheme.defaultSpatialSpec()`, and changing [containerColor] or
 * [contentColor] transitions along `defaultEffectsSpec()`.
 */
@Composable
fun ExpressiveShapeAvatar(
    shape: ExpressiveShapeKind,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    rotationDegrees: Float = 0f,
    content: @Composable BoxScope.() -> Unit,
) {
    val reduced = rememberReducedMotion()
    var fromShape by remember { mutableStateOf(shape) }
    var targetShape by remember { mutableStateOf(shape) }
    val morph = remember { Animatable(1f) }
    val spatialSpec = MidiPigeonThemeDefaults.motionScheme.defaultSpatialSpec<Float>()
    val effectsSpec = MidiPigeonThemeDefaults.motionScheme.defaultEffectsSpec<Color>()

    LaunchedEffect(shape, reduced) {
        if (shape != targetShape) {
            fromShape = targetShape
            targetShape = shape
            if (reduced) {
                morph.snapTo(1f)
            } else {
                morph.snapTo(0f)
                morph.animateTo(1f, spatialSpec)
            }
        }
    }

    val animatedContainer by animateColorAsState(
        targetValue = containerColor,
        animationSpec = effectsSpec,
        label = "shapeAvatarContainer",
    )
    val animatedContent by animateColorAsState(
        targetValue = contentColor,
        animationSpec = effectsSpec,
        label = "shapeAvatarContent",
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    if (!reduced) rotationZ = rotationDegrees
                },
        ) {
            drawPath(
                path = buildMorphPath(fromShape, targetShape, morph.value, this.size),
                color = animatedContainer,
            )
        }
        CompositionLocalProvider(LocalContentColor provides animatedContent) {
            content()
        }
    }
}

private val LOADING_SHAPES = listOf(
    ExpressiveShapeKind.Clover4,
    ExpressiveShapeKind.SoftBurst,
    ExpressiveShapeKind.Cookie6,
    ExpressiveShapeKind.Gem,
)

/**
 * M3E indeterminate morphing loading indicator. Cycles smoothly between library shapes
 * while gently rotating; pauses rotation and morph cycling under reduced motion.
 */
@Composable
fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    contained: Boolean = true,
    indicatorColor: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
) {
    val reduced = rememberReducedMotion()
    var step by remember { mutableStateOf(0) }
    val morph = remember { Animatable(1f) }
    val spatialSpec = MidiPigeonThemeDefaults.motionScheme.defaultSpatialSpec<Float>()

    LaunchedEffect(reduced) {
        if (reduced) return@LaunchedEffect
        while (true) {
            delay(750)
            step = (step + 1) % LOADING_SHAPES.size
            morph.snapTo(0f)
            morph.animateTo(1f, spatialSpec)
        }
    }

    val rotation = if (reduced) {
        0f
    } else {
        val infinite = rememberInfiniteTransition(label = "loadingRotate")
        val deg by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "loadingDeg",
        )
        deg
    }

    val from = LOADING_SHAPES[(step + LOADING_SHAPES.size - 1) % LOADING_SHAPES.size]
    val to = LOADING_SHAPES[step]

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            if (contained) {
                drawCircle(color = containerColor)
            }
            val inset = if (contained) this.size.minDimension * 0.22f else 0f
            val innerSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            val path = buildMorphPath(from, to, morph.value, innerSize).apply {
                translate(Offset(inset, inset))
            }
            drawContext.canvas.save()
            drawContext.canvas.translate(this.size.width / 2f, this.size.height / 2f)
            drawContext.canvas.rotate(rotation)
            drawContext.canvas.translate(-this.size.width / 2f, -this.size.height / 2f)
            drawPath(path = path, color = indicatorColor)
            drawContext.canvas.restore()
        }
    }
}
