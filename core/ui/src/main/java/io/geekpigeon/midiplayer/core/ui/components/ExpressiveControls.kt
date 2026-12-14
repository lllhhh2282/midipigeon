// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveHaptic
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveShapes
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonThemeDefaults
import io.geekpigeon.midiplayer.core.ui.theme.groupedItemShape
import io.geekpigeon.midiplayer.core.ui.theme.rememberHaptics
import io.geekpigeon.midiplayer.core.ui.theme.rememberReducedMotion
import io.geekpigeon.midiplayer.core.ui.theme.statePulse
import kotlin.math.PI
import kotlin.math.sin

/**
 * M3E connected button group: 2dp gaps, generous outer corners, small inner corners, and
 * full-pill shape morph on the selected option. Uses [Role.RadioButton] + [selectableGroup]
 * so TalkBack announces it as a single-choice selector.
 */
@Composable
fun ExpressiveConnectedButtonGroup(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    icons: List<ImageVector>? = null,
) {
    val haptic = rememberHaptics()
    val reduced = rememberReducedMotion()
    val spatial = MidiPigeonThemeDefaults.motionScheme.fastSpatialSpec<Dp>()
    val effects = MidiPigeonThemeDefaults.motionScheme.defaultEffectsSpec<Color>()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val outer = 24.dp
            val inner = 8.dp
            val targetStart = when {
                selected -> outer
                pressed -> 12.dp
                index == 0 -> outer
                else -> inner
            }
            val targetEnd = when {
                selected -> outer
                pressed -> 12.dp
                index == options.lastIndex -> outer
                else -> inner
            }
            val startCorner by animateDpAsState(
                targetValue = targetStart,
                animationSpec = spatial,
                label = "segStart$index",
            )
            val endCorner by animateDpAsState(
                targetValue = targetEnd,
                animationSpec = spatial,
                label = "segEnd$index",
            )
            val containerColor by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                animationSpec = effects,
                label = "segBg$index",
            )
            val contentColor by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = effects,
                label = "segFg$index",
            )

            val shape = if (reduced) {
                RoundedCornerShape(
                    topStart = targetStart,
                    bottomStart = targetStart,
                    topEnd = targetEnd,
                    bottomEnd = targetEnd,
                )
            } else {
                RoundedCornerShape(
                    topStart = startCorner,
                    bottomStart = startCorner,
                    topEnd = endCorner,
                    bottomEnd = endCorner,
                )
            }

            Surface(
                color = containerColor,
                contentColor = contentColor,
                shape = shape,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(shape)
                    .selectable(
                        selected = selected,
                        interactionSource = interactionSource,
                        indication = androidx.compose.material3.ripple(),
                        role = Role.RadioButton,
                        onClick = {
                            if (!selected) {
                                haptic(ExpressiveHaptic.Tap)
                                onSelect(index)
                            }
                        },
                    ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val icon = icons?.getOrNull(index)
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = label,
                        style = if (selected) {
                            MidiPigeonThemeDefaults.expressiveType.labelLargeEmphasized
                        } else {
                            MaterialTheme.typography.labelLarge
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Primary filled pill button whose corners tighten on press with the fast spatial spring.
 */
@Composable
fun ExpressiveMorphingButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minHeight: Dp = 52.dp,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val corner by animateDpAsState(
        targetValue = if (pressed && !reduced) 14.dp else 28.dp,
        animationSpec = MidiPigeonThemeDefaults.motionScheme.fastSpatialSpec(),
        label = "btnCorner",
    )
    Button(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = minHeight),
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        colors = colors,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

/**
 * Filled tonal pill button that morphs corners on press.
 */
@Composable
fun ExpressiveMorphingTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minHeight: Dp = 48.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val corner by animateDpAsState(
        targetValue = if (pressed && !reduced) 14.dp else 24.dp,
        animationSpec = MidiPigeonThemeDefaults.motionScheme.fastSpatialSpec(),
        label = "tonalBtnCorner",
    )
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = minHeight),
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

/**
 * Round/squircle tonal icon button (always >= 48dp touch target) whose corners tighten on press
 * and morph to squircle when [selected] is true.
 */
@Composable
fun ExpressiveMorphingIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    size: Dp = 48.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    selectedContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    selectedContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    icon: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val targetCorner = when {
        pressed && !reduced -> 12.dp
        selected -> 16.dp
        else -> size / 2
    }
    val corner by animateDpAsState(
        targetValue = targetCorner,
        animationSpec = MidiPigeonThemeDefaults.motionScheme.fastSpatialSpec(),
        label = "iconBtnCorner",
    )
    val bg by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
            selected -> selectedContainerColor
            else -> containerColor
        },
        animationSpec = MidiPigeonThemeDefaults.motionScheme.defaultEffectsSpec(),
        label = "iconBtnBg",
    )
    val fg by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            selected -> selectedContentColor
            else -> contentColor
        },
        animationSpec = MidiPigeonThemeDefaults.motionScheme.defaultEffectsSpec(),
        label = "iconBtnFg",
    )
    val shape = RoundedCornerShape(corner)
    Surface(
        color = bg,
        contentColor = fg,
        shape = shape,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(size)
            .clip(shape)
            .semantics {
                this.contentDescription = contentDescription
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            icon()
        }
    }
}

/**
 * Signature M3E Play/Pause hero button: circle when paused, generous squircle when playing,
 * tightens on press, pulses on toggle, and fires Start/Stop haptics.
 */
@Composable
fun ExpressivePlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
    icon: @Composable () -> Unit,
) {
    val haptic = rememberHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val targetCorner = when {
        pressed && !reduced -> 16.dp
        isPlaying -> 22.dp
        else -> size / 2
    }
    val corner by animateDpAsState(
        targetValue = targetCorner,
        animationSpec = MidiPigeonThemeDefaults.motionScheme.fastSpatialSpec(),
        label = "playCorner",
    )
    val container by animateColorAsState(
        targetValue = if (isPlaying) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        animationSpec = MidiPigeonThemeDefaults.motionScheme.defaultEffectsSpec(),
        label = "playBg",
    )
    val content by animateColorAsState(
        targetValue = if (isPlaying) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        },
        animationSpec = MidiPigeonThemeDefaults.motionScheme.defaultEffectsSpec(),
        label = "playFg",
    )
    val shape = RoundedCornerShape(corner)
    Surface(
        color = container,
        contentColor = content,
        shape = shape,
        modifier = modifier
            .statePulse(isPlaying, squash = 0.94f)
            .size(size)
            .clip(shape)
            .semantics {
                this.contentDescription = contentDescription
            }
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = {
                    haptic(if (isPlaying) ExpressiveHaptic.Stop else ExpressiveHaptic.Start)
                    onClick()
                },
            ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            icon()
        }
    }
}

/**
 * M3E wavy media progress scrubber:
 * - Active track gently oscillates as a traveling sine wave while [isPlaying] (and flattens
 *   smoothly when paused, dragging, or under reduced motion).
 * - Vertical pill bar handle with clean gaps separating active and inactive tracks.
 * - Full tap, drag, and TalkBack `setProgress` accessibility support.
 */
@Composable
fun ExpressiveWavySeekBar(
    positionMs: Float,
    durationMs: Long,
    isPlaying: Boolean,
    onDragPreview: (Float) -> Unit,
    onSeek: (Long) -> Unit,
    contentDescription: String,
    stateDescription: String,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    var dragMs by remember { mutableFloatStateOf(-1f) }
    var isDragging by remember { mutableStateOf(false) }

    val safeDuration = durationMs.coerceAtLeast(0L)
    val shown = (if (dragMs >= 0f) dragMs else positionMs)
        .coerceIn(0f, safeDuration.toFloat())
    val fraction = if (safeDuration > 0L) (shown / safeDuration).coerceIn(0f, 1f) else 0f

    val targetAmplitude = if (isPlaying && !isDragging && !reduced && safeDuration > 0L) 1f else 0f
    val waveAmplitude by animateFloatAsState(
        targetValue = targetAmplitude,
        animationSpec = MidiPigeonThemeDefaults.motionScheme.defaultSpatialSpec(),
        label = "waveAmp",
    )
    val handleScale by animateFloatAsState(
        targetValue = if (isDragging) 1.25f else 1f,
        animationSpec = MidiPigeonThemeDefaults.motionScheme.fastSpatialSpec(),
        label = "handleScale",
    )

    val phase = if (waveAmplitude > 0.01f && !reduced) {
        val infinite = rememberInfiniteTransition(label = "wavePhase")
        val p by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "wavePhaseVal",
        )
        p
    } else {
        0f
    }

    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val stopDotColor = MaterialTheme.colorScheme.primary

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .semantics {
                this.contentDescription = contentDescription
                this.stateDescription = stateDescription
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = fraction,
                    range = 0f..1f,
                )
                setProgress { target ->
                    if (safeDuration > 0L) {
                        val ms = (target.coerceIn(0f, 1f) * safeDuration).toLong()
                        onSeek(ms)
                        true
                    } else {
                        false
                    }
                }
            }
            .pointerInput(safeDuration) {
                fun xToMs(x: Float): Float =
                    if (safeDuration <= 0L) 0f
                    else (x / size.width.toFloat() * safeDuration).coerceIn(0f, safeDuration.toFloat())
                detectTapGestures { offset ->
                    if (safeDuration > 0L) onSeek(xToMs(offset.x).toLong())
                }
            }
            .pointerInput(safeDuration) {
                fun xToMs(x: Float): Float =
                    if (safeDuration <= 0L) 0f
                    else (x / size.width.toFloat() * safeDuration).coerceIn(0f, safeDuration.toFloat())
                detectDragGestures(
                    onDragStart = { offset ->
                        if (safeDuration > 0L) {
                            isDragging = true
                            dragMs = xToMs(offset.x)
                            onDragPreview(dragMs)
                        }
                    },
                    onDrag = { change, _ ->
                        if (safeDuration > 0L) {
                            change.consume()
                            dragMs = xToMs(change.position.x)
                            onDragPreview(dragMs)
                        }
                    },
                    onDragEnd = {
                        if (dragMs >= 0f) {
                            onSeek(dragMs.toLong())
                            dragMs = -1f
                        }
                        isDragging = false
                    },
                    onDragCancel = {
                        dragMs = -1f
                        isDragging = false
                    },
                )
            },
    ) {
        val w = size.width
        val cy = size.height / 2f
        val strokePx = 4.dp.toPx()
        val handleW = 4.dp.toPx() * handleScale
        val handleH = 20.dp.toPx() * (0.95f + 0.12f * handleScale)
        val gap = 6.dp.toPx()
        val thumbX = (w * fraction).coerceIn(handleW / 2f, (w - handleW / 2f).coerceAtLeast(handleW / 2f))

        // Active wavy (or calm flat) track up to handle gap
        val activeEnd = (thumbX - handleW / 2f - gap).coerceAtLeast(0f)
        if (activeEnd > 2f) {
            val maxAmpPx = 3.2.dp.toPx() * waveAmplitude
            val wavelengthPx = 26.dp.toPx()
            val path = Path()
            val stepPx = 3.dp.toPx()
            var x = strokePx / 2f
            var first = true
            while (x <= activeEnd) {
                val edgeTaper = ((activeEnd - x) / 14.dp.toPx()).coerceIn(0f, 1f) *
                    ((x - strokePx / 2f) / 10.dp.toPx()).coerceIn(0f, 1f)
                val y = cy + sin((x / wavelengthPx) * 2.0 * PI - phase).toFloat() * maxAmpPx * edgeTaper
                if (first) {
                    path.moveTo(x, y)
                    first = false
                } else {
                    path.lineTo(x, y)
                }
                x += stepPx
            }
            path.lineTo(activeEnd, cy)
            drawPath(
                path = path,
                color = activeColor,
                style = Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }

        // Inactive track from handle gap to end
        val inactiveStart = (thumbX + handleW / 2f + gap).coerceAtMost(w)
        if (w - inactiveStart > 2f) {
            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(inactiveStart, cy - strokePx / 2f),
                size = Size(w - inactiveStart, strokePx),
                cornerRadius = CornerRadius(strokePx / 2f, strokePx / 2f),
            )
            // M3E stop dot at end of track
            drawCircle(
                color = stopDotColor.copy(alpha = 0.7f),
                radius = 2.dp.toPx(),
                center = Offset(w - 2.dp.toPx(), cy),
            )
        }

        // Vertical rounded bar handle
        drawRoundRect(
            color = activeColor,
            topLeft = Offset(thumbX - handleW / 2f, cy - handleH / 2f),
            size = Size(handleW, handleH),
            cornerRadius = CornerRadius(handleW / 2f, handleW / 2f),
        )
    }
}

/**
 * M3E wavy linear progress bar for indeterminate background work (scanning, importing).
 * Flattens cleanly when reduced motion is enabled.
 */
@Composable
fun ExpressiveWavyProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    val reduced = rememberReducedMotion()
    val infinite = rememberInfiniteTransition(label = "wavyProgress")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wavyProgressPhase",
    )
    val sweep by infinite.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wavyProgressSweep",
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp),
    ) {
        val w = size.width
        val cy = size.height / 2f
        val stroke = 3.5.dp.toPx()
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, cy - stroke / 2f),
            size = Size(w, stroke),
            cornerRadius = CornerRadius(stroke / 2f, stroke / 2f),
        )
        if (reduced) {
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.25f, cy - stroke / 2f),
                size = Size(w * 0.5f, stroke),
                cornerRadius = CornerRadius(stroke / 2f, stroke / 2f),
            )
            return@Canvas
        }
        val startX = (sweep * w).coerceIn(0f, w)
        val endX = ((sweep + 0.42f) * w).coerceIn(0f, w)
        if (endX - startX > 4f) {
            val amp = 2.6.dp.toPx()
            val wavelength = 22.dp.toPx()
            val path = Path()
            var x = startX
            var first = true
            val step = 3.dp.toPx()
            while (x <= endX) {
                val y = cy + sin((x / wavelength) * 2.0 * PI - phase).toFloat() * amp
                if (first) {
                    path.moveTo(x, y)
                    first = false
                } else {
                    path.lineTo(x, y)
                }
                x += step
            }
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/**
 * Tonal surface for one row inside a grouped (segmented) M3E list.
 * No dividers: rows stack with 2dp spacing and per-position corner geometry.
 */
@Composable
fun ExpressiveGroupedRowSurface(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    outerCorner: Dp = 24.dp,
    innerCorner: Dp = 4.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    selectedContainerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: @Composable () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) selectedContainerColor else containerColor,
        animationSpec = MidiPigeonThemeDefaults.motionScheme.defaultEffectsSpec(),
        label = "groupedRowBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MidiPigeonThemeDefaults.motionScheme.defaultEffectsSpec(),
        label = "groupedRowFg",
    )
    val shape = groupedItemShape(index = index, count = count, outer = outerCorner, inner = innerCorner)
    val clickableModifier = if (onClick != null) {
        Modifier
            .clip(shape)
            .clickable(onClick = onClick)
    } else {
        Modifier
    }
    Surface(
        color = bg,
        contentColor = fg,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .then(clickableModifier),
    ) {
        content()
    }
}

/** M3E section header in `primary`, optional mono eyebrow or leading icon. */
@Composable
fun ExpressiveSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    leadingIcon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (eyebrow != null) {
                Text(
                    text = eyebrow,
                    style = MidiPigeonThemeDefaults.expressiveType.eyebrow,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = title,
                    style = MidiPigeonThemeDefaults.expressiveType.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        trailing?.invoke()
    }
}

/** Compact M3E stat tile on tonal container. */
@Composable
fun ExpressiveStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = ExpressiveShapes.largeIncreased,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MidiPigeonThemeDefaults.expressiveType.eyebrow,
                color = contentColor.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MidiPigeonThemeDefaults.expressiveType.titleMediumEmphasized.copy(
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Compact tonal pill badge with optional status dot. */
@Composable
fun ExpressiveTonalBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    showDot: Boolean = false,
    dotColor: Color = contentColor,
    onClick: (() -> Unit)? = null,
) {
    val surfaceMod = if (onClick != null) {
        modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    } else {
        modifier
    }
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = CircleShape,
        modifier = surfaceMod,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
            Text(
                text = text,
                style = MidiPigeonThemeDefaults.expressiveType.dataSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * First-use or no-results M3E empty state. First-use states feature a warm tonal library shape
 * and filled pill CTA; filtered no-results states use a calm container without celebration shapes.
 */
@Composable
fun ExpressiveEmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    heroShape: ExpressiveShapeKind? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (heroShape != null) {
            ExpressiveShapeAvatar(
                shape = heroShape,
                size = 84.dp,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                )
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                shape = CircleShape,
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (supportingText != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(24.dp))
            ExpressiveMorphingButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

/** Inline tonal error card in `errorContainer` with polite screen-reader announcement. */
@Composable
fun ExpressiveErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = ExpressiveShapes.largeIncreased,
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
