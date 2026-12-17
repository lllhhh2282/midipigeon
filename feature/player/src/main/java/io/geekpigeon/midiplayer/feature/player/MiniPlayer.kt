// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.geekpigeon.midiplayer.core.model.PlaybackState
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingIconButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeAvatar
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeKind
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveHaptic
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveShapes
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonThemeDefaults
import io.geekpigeon.midiplayer.core.ui.theme.rememberHaptics
import io.geekpigeon.midiplayer.core.ui.theme.statePulse

/** True when there is something worth showing in the mini player (a loaded song or a queue). */
val PlayerUiState.hasActiveSong: Boolean
    get() = playback.currentSongUri != null || queueItems.isNotEmpty()

/**
 * Persistent mini player shown above the navigation bar on every page except Now Playing.
 *
 * - Tap (or swipe up) expands the full-screen Now Playing page; the expand action is also
 *   exposed as the row's click label and a custom accessibility action.
 * - Play/pause and next are always one tap away while browsing.
 * - A thin progress track runs along the bottom edge; the row pulses once when the song changes
 *   so tap-to-play from the library gets visible confirmation without leaving the page.
 */
@Composable
fun MiniPlayerBar(
    state: PlayerUiState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    onCardPositioned: ((LayoutCoordinates) -> Unit)? = null,
    onDragStart: (() -> Unit)? = null,
    onDragDelta: ((Float) -> Unit)? = null,
    onDragEnd: ((velocityY: Float) -> Unit)? = null,
    onDragCancel: (() -> Unit)? = null,
) {
    val haptic = rememberHaptics()
    val playback = state.playback
    val expandLabel = stringResource(R.string.mini_player_expand)
    val currentOnExpand by rememberUpdatedState(onExpand)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragDelta by rememberUpdatedState(onDragDelta)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnDragCancel by rememberUpdatedState(onDragCancel)
    val currentOnCardPositioned by rememberUpdatedState(onCardPositioned)
    var dragAccum by remember { mutableFloatStateOf(0f) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = ExpressiveShapes.largeIncreased,
        tonalElevation = 2.dp,
        shadowElevation = 3.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .onGloballyPositioned { coords -> currentOnCardPositioned?.invoke(coords) }
            .statePulse(key = playback.currentSongUri, squash = 0.97f),
    ) {
        Box(
            modifier = Modifier
                .clip(ExpressiveShapes.largeIncreased)
                .clickable(onClickLabel = expandLabel) {
                    haptic(ExpressiveHaptic.Tap)
                    onExpand()
                }
                .pointerInput(Unit) {
                    val velocityTracker = VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragAccum = 0f
                            velocityTracker.resetTracking()
                            currentOnDragStart?.invoke()
                        },
                        onVerticalDrag = { change, amount ->
                            dragAccum += amount
                            velocityTracker.addPosition(change.uptimeMillis, Offset(0f, dragAccum))
                            change.consume()
                            currentOnDragDelta?.invoke(amount)
                        },
                        onDragEnd = {
                            val handler = currentOnDragEnd
                            if (handler != null) {
                                handler(velocityTracker.calculateVelocity().y)
                            } else if (dragAccum < -24.dp.toPx()) {
                                currentOnExpand()
                            }
                            dragAccum = 0f
                        },
                        onDragCancel = {
                            currentOnDragCancel?.invoke()
                            dragAccum = 0f
                        },
                    )
                }
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(expandLabel) {
                            currentOnExpand()
                            true
                        },
                    )
                },
        ) {
            MiniPlayerInnerContent(
                state = state,
                interactive = true,
                onPlayPause = {
                    haptic(if (state.isPlaying) ExpressiveHaptic.Stop else ExpressiveHaptic.Start)
                    onPlayPause()
                },
                onNext = {
                    haptic(ExpressiveHaptic.Tap)
                    onNext()
                },
            )
        }
    }
}

/**
 * Non-interactive visual mirror of [MiniPlayerBar]'s interior, rendered at the top of the
 * expanding Now Playing sheet during the initial morph so the card lifts seamlessly off the bar.
 */
@Composable
fun MiniPlayerMorphHeader(
    state: PlayerUiState,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        MiniPlayerInnerContent(
            state = state,
            interactive = false,
            onPlayPause = {},
            onNext = {},
        )
    }
}

@Composable
private fun MiniPlayerInnerContent(
    state: PlayerUiState,
    interactive: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
) {
    val motion = MidiPigeonThemeDefaults.motionScheme
    val playback = state.playback
    val title = state.songTitle ?: stringResource(R.string.player_idle_title)
    val progress = if (playback.durationMs > 0L) {
        (playback.positionMs.toFloat() / playback.durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        // Subtle M3E pull-up affordance pill centered along the top edge.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 5.dp)
                .width(28.dp)
                .height(3.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = 11.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveShapeAvatar(
                shape = if (state.isPlaying) ExpressiveShapeKind.SoftBurst else ExpressiveShapeKind.Clover4,
                size = 40.dp,
                containerColor = if (state.isPlaying) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (state.isPlaying) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Filled.GraphicEq else Icons.Filled.MusicNote,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MidiPigeonThemeDefaults.expressiveType.titleSmallEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = state.resolvedSubtitle ?: stringResource(
                    when (playback.status) {
                        PlaybackStatus.PLAYING -> R.string.player_status_playing
                        PlaybackStatus.PAUSED -> R.string.player_status_paused
                        else -> R.string.player_status_idle
                    },
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (interactive) {
                ExpressiveMorphingIconButton(
                    onClick = onPlayPause,
                    contentDescription = stringResource(
                        if (state.isPlaying) R.string.player_pause else R.string.player_play,
                    ),
                    size = 48.dp,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    AnimatedContent(
                        targetState = state.isPlaying,
                        transitionSpec = {
                            (fadeIn(motion.fastEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.8f)) togetherWith
                                (fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastEffectsSpec(), targetScale = 0.8f))
                        },
                        label = "miniPlayPause",
                    ) { playing ->
                        Icon(
                            imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = null,
                        )
                    }
                }

                ExpressiveMorphingIconButton(
                    onClick = onNext,
                    contentDescription = stringResource(R.string.player_next),
                    size = 48.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Icon(Icons.Filled.SkipNext, contentDescription = null)
                }
            } else {
                // Static mirror buttons with identical geometry (no focus/semantics duplication).
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
        val activeColor = MaterialTheme.colorScheme.primary
        Canvas(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .height(3.dp),
        ) {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(color = trackColor, cornerRadius = radius)
            if (progress > 0f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset.Zero,
                    size = Size(size.width * progress, size.height),
                    cornerRadius = radius,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MiniPlayerBarPreview() {
    MidiPigeonTheme(darkTheme = false, dynamicColor = false) {
        MiniPlayerBar(
            state = PlayerUiState(
                playback = PlaybackState(
                    status = PlaybackStatus.PLAYING,
                    currentSongUri = "content://tree/primary/Music/Canon_in_D.mid",
                    durationMs = 187_000,
                    positionMs = 62_000,
                ),
                resolvedTitle = "Canon in D",
                resolvedSubtitle = "Pachelbel · Classics",
            ),
            onPlayPause = {},
            onNext = {},
            onExpand = {},
        )
    }
}
