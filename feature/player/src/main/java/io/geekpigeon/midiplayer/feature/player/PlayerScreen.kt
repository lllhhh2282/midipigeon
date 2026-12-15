// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.player

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOn
import androidx.compose.material.icons.filled.RepeatOneOn
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.ShuffleOn
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.geekpigeon.midiplayer.core.midi.EventType
import io.geekpigeon.midiplayer.core.midi.MidiEvent
import io.geekpigeon.midiplayer.core.midiio.ExportContract
import io.geekpigeon.midiplayer.core.midiio.ExportService
import io.geekpigeon.midiplayer.core.model.PlaybackState
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import io.geekpigeon.midiplayer.core.model.Playlist
import io.geekpigeon.midiplayer.core.model.RepeatMode
import io.geekpigeon.midiplayer.core.synth.PcmBlock
import io.geekpigeon.midiplayer.core.synth.RenderFormat
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveConnectedButtonGroup
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveEmptyState
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveErrorBanner
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveGroupedRowSurface
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingIconButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressivePlayPauseButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeAvatar
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeKind
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveTonalBadge
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveWavySeekBar
import io.geekpigeon.midiplayer.core.ui.theme.DigitRoll
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveHaptic
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveShapes
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonThemeDefaults
import io.geekpigeon.midiplayer.core.ui.theme.rememberHaptics
import io.geekpigeon.midiplayer.core.ui.theme.rememberReducedMotion
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow

/** 变速滑杆范围（与 PlaybackController 的 0.25x–4x 一致）。 */
private val TEMPO_SCALE_RANGE = 0.25f..4f

/** 变速步进粒度（−/+ 按钮）。 */
private const val TEMPO_STEP = 0.05f

/** 变调步进范围（任务书：±12 半音；引擎侧容到 ±24）。 */
private const val MIN_TRANSPOSE = -12
private const val MAX_TRANSPOSE = 12

/**
 * Player page — Hilt ViewModel over :core:playback (T1.2 integration).
 * Previews render [PlayerScreenContent] with a static state directly.
 */
@Composable
fun PlayerScreen(viewModel: PlayerViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    val events by viewModel.currentEvents.collectAsStateWithLifecycle()
    PlayerScreenContent(
        state = state,
        events = events,
        pcmFeed = viewModel.pcmFeed,
        onPlayPause = viewModel::togglePlayPause,
        onSeek = viewModel::seekTo,
        onPrevious = viewModel::skipToPrevious,
        onNext = viewModel::skipToNext,
        onTempoScaleChange = viewModel::setTempoScale,
        onTransposeChange = viewModel::setTranspose,
        onMasterVolumeChange = viewModel::setMasterVolume,
        onCycleRepeatMode = viewModel::cycleRepeatMode,
        onToggleShuffle = viewModel::toggleShuffle,
        onPlayQueueIndex = viewModel::playAtIndex,
        onMoveQueueItem = viewModel::moveQueueItem,
        onRemoveQueueItem = viewModel::removeFromQueue,
        onClearQueue = viewModel::clearQueue,
        onSaveQueueAsPlaylist = viewModel::saveCurrentQueueAsPlaylist,
        onPlayPlaylist = viewModel::playPlaylist,
        onDeletePlaylist = viewModel::deletePlaylist,
        onToggleShowFilename = viewModel::toggleShowFilename,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerScreenContent(
    state: PlayerUiState,
    events: List<MidiEvent> = emptyList(),
    pcmFeed: Flow<PcmBlock> = emptyFlow(),
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onTempoScaleChange: (Float) -> Unit = {},
    onTransposeChange: (Int) -> Unit = {},
    onMasterVolumeChange: (Float) -> Unit = {},
    onCycleRepeatMode: () -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onPlayQueueIndex: (Int) -> Unit = {},
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    onRemoveQueueItem: (Int) -> Unit = {},
    onClearQueue: () -> Unit = {},
    onSaveQueueAsPlaylist: (String) -> Unit = {},
    onPlayPlaylist: (Playlist, Boolean) -> Unit = { _, _ -> },
    onDeletePlaylist: (Long) -> Unit = {},
    onToggleShowFilename: () -> Unit = {},
) {
    val playback = state.playback
    val context = LocalContext.current
    val haptic = rememberHaptics()

    var showExportSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }

    fun onExportResult(outUri: Uri?, format: RenderFormat) {
        val src = playback.currentSongUri
        if (outUri != null && src != null) {
            ExportService.start(
                context = context,
                uri = src,
                outFormat = format,
                outUri = outUri.toString(),
                applyMixer = true,
                displayName = state.songTitle,
            )
        }
    }
    val exportWavLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ExportContract.MIME_WAV),
    ) { onExportResult(it, RenderFormat.WAV) }
    val exportOggLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ExportContract.MIME_OGG),
    ) { onExportResult(it, RenderFormat.OGG) }

    val durationMs = playback.durationMs.coerceAtLeast(0L)
    var dragPositionMs by remember { mutableFloatStateOf(-1f) }
    val displayedPositionMs =
        (if (dragPositionMs >= 0f) dragPositionMs else playback.positionMs.toFloat())
            .coerceIn(0f, durationMs.toFloat().coerceAtLeast(0f))

    var masterVolume by remember { mutableFloatStateOf(1f) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            val isExpanded = maxWidth >= 600.dp

            if (isExpanded) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.15f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        NowPlayingHeader(
                            state = state,
                            onResetTempo = {
                                haptic(ExpressiveHaptic.Confirm)
                                onTempoScaleChange(1f)
                            },
                            onResetTranspose = {
                                haptic(ExpressiveHaptic.Confirm)
                                onTransposeChange(0)
                            },
                        )
                        playback.error?.let { ExpressiveErrorBanner(message = it) }
                        VisualizerSection(
                            events = events,
                            positionMs = playback.positionMs,
                            isPlaying = state.isPlaying,
                            tempoScale = playback.tempoScale,
                            pcmFeed = pcmFeed,
                            stageHeight = 300.dp,
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(0.85f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        ProgressScrubberSection(
                            displayedPositionMs = displayedPositionMs,
                            durationMs = durationMs,
                            isPlaying = state.isPlaying,
                            onDragPreview = { dragPositionMs = it },
                            onSeek = { ms ->
                                onSeek(ms)
                                dragPositionMs = -1f
                            },
                        )
                        TransportControlsRow(
                            isPlaying = state.isPlaying,
                            exportEnabled = playback.currentSongUri != null,
                            onQueueClick = { showQueueSheet = true },
                            onPrevious = onPrevious,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            onExportClick = { showExportSheet = true },
                        )
                        PlaybackModeRow(
                            repeatMode = playback.repeatMode,
                            shuffleEnabled = playback.shuffleEnabled,
                            onCycleRepeatMode = onCycleRepeatMode,
                            onToggleShuffle = onToggleShuffle,
                        )
                        VolumeTempoTransposeCard(
                            masterVolume = masterVolume,
                            onMasterVolumeChange = {
                                masterVolume = it
                                onMasterVolumeChange(it)
                            },
                            tempoScale = playback.tempoScale,
                            transpose = playback.transpose,
                            onTempoScaleChange = onTempoScaleChange,
                            onTransposeChange = onTransposeChange,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    NowPlayingHeader(
                        state = state,
                        onResetTempo = {
                            haptic(ExpressiveHaptic.Confirm)
                            onTempoScaleChange(1f)
                        },
                        onResetTranspose = {
                            haptic(ExpressiveHaptic.Confirm)
                            onTransposeChange(0)
                        },
                    )
                    playback.error?.let { ExpressiveErrorBanner(message = it) }

                    VisualizerSection(
                        events = events,
                        positionMs = playback.positionMs,
                        isPlaying = state.isPlaying,
                        tempoScale = playback.tempoScale,
                        pcmFeed = pcmFeed,
                        stageHeight = 248.dp,
                    )

                    ProgressScrubberSection(
                        displayedPositionMs = displayedPositionMs,
                        durationMs = durationMs,
                        isPlaying = state.isPlaying,
                        onDragPreview = { dragPositionMs = it },
                        onSeek = { ms ->
                            onSeek(ms)
                            dragPositionMs = -1f
                        },
                    )

                    TransportControlsRow(
                        isPlaying = state.isPlaying,
                        exportEnabled = playback.currentSongUri != null,
                        onQueueClick = { showQueueSheet = true },
                        onPrevious = onPrevious,
                        onPlayPause = onPlayPause,
                        onNext = onNext,
                        onExportClick = { showExportSheet = true },
                    )

                    PlaybackModeRow(
                        repeatMode = playback.repeatMode,
                        shuffleEnabled = playback.shuffleEnabled,
                        onCycleRepeatMode = onCycleRepeatMode,
                        onToggleShuffle = onToggleShuffle,
                    )

                    VolumeTempoTransposeCard(
                        masterVolume = masterVolume,
                        onMasterVolumeChange = {
                            masterVolume = it
                            onMasterVolumeChange(it)
                        },
                        tempoScale = playback.tempoScale,
                        transpose = playback.transpose,
                        onTempoScaleChange = onTempoScaleChange,
                        onTransposeChange = onTransposeChange,
                    )

                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }

    if (showQueueSheet) {
        QueueAndPlaylistsBottomSheet(
            queueItems = state.queueItems,
            playlists = state.playlists,
            repeatMode = playback.repeatMode,
            shuffleEnabled = playback.shuffleEnabled,
            showFilename = state.showFilename,
            onToggleShowFilename = onToggleShowFilename,
            onCycleRepeatMode = onCycleRepeatMode,
            onToggleShuffle = onToggleShuffle,
            onSelectQueueIndex = { index ->
                onPlayQueueIndex(index)
                showQueueSheet = false
            },
            onMoveQueueItem = onMoveQueueItem,
            onRemoveQueueItem = onRemoveQueueItem,
            onClearQueue = onClearQueue,
            onSaveQueueAsPlaylist = onSaveQueueAsPlaylist,
            onPlayPlaylist = { playlist, shuffle ->
                onPlayPlaylist(playlist, shuffle)
                showQueueSheet = false
            },
            onDeletePlaylist = onDeletePlaylist,
            onDismiss = { showQueueSheet = false },
        )
    }

    if (showExportSheet) {
        ExportBottomSheet(
            onSelectFormat = { format ->
                showExportSheet = false
                playback.currentSongUri?.let { src ->
                    val name = ExportContract.suggestedName(src, format)
                    when (format) {
                        RenderFormat.WAV -> exportWavLauncher.launch(name)
                        RenderFormat.OGG -> exportOggLauncher.launch(name)
                    }
                }
            },
            onDismiss = { showExportSheet = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NowPlayingHeader(
    state: PlayerUiState,
    onResetTempo: () -> Unit,
    onResetTranspose: () -> Unit,
) {
    val playback = state.playback
    val idleTitle = stringResource(R.string.player_idle_title)
    val reduced = rememberReducedMotion()
    val statusText = when (playback.status) {
        PlaybackStatus.PLAYING -> stringResource(R.string.player_status_playing)
        PlaybackStatus.PAUSED -> stringResource(R.string.player_status_paused)
        else -> stringResource(R.string.player_status_idle)
    }

    val avatarRotation = if (state.isPlaying && !reduced) {
        val infinite = rememberInfiniteTransition(label = "playingEmblem")
        val deg by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 18_000, easing = LinearEasing),
                repeatMode = AnimRepeatMode.Restart,
            ),
            label = "playingEmblemDeg",
        )
        deg
    } else {
        0f
    }

    val tempoModified = abs(playback.tempoScale - 1f) > 0.01f
    val transposeModified = playback.transpose != 0
    val hasQueuePosition = state.queueItems.size > 1 && state.currentQueueIndex in state.queueItems.indices

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExpressiveShapeAvatar(
            shape = if (state.isPlaying) ExpressiveShapeKind.SoftBurst else ExpressiveShapeKind.Clover4,
            size = 56.dp,
            containerColor = if (state.isPlaying) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            contentColor = if (state.isPlaying) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            rotationDegrees = avatarRotation,
        ) {
            Icon(
                imageVector = if (state.isPlaying) Icons.Filled.GraphicEq else Icons.Filled.MusicNote,
                contentDescription = null,
                modifier = Modifier.size(26.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ExpressiveTonalBadge(
                    text = statusText,
                    containerColor = if (state.isPlaying) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (state.isPlaying) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    showDot = state.isPlaying,
                    dotColor = MaterialTheme.colorScheme.primary,
                )
                if (hasQueuePosition) {
                    ExpressiveTonalBadge(
                        text = stringResource(
                            R.string.player_queue_position,
                            state.currentQueueIndex + 1,
                            state.queueItems.size,
                        ),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (tempoModified) {
                    ExpressiveTonalBadge(
                        text = String.format(Locale.US, "%.2fx", playback.tempoScale),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = onResetTempo,
                    )
                }
                if (transposeModified) {
                    ExpressiveTonalBadge(
                        text = stringResource(R.string.player_transpose_value, playback.transpose),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        onClick = onResetTranspose,
                    )
                }
            }
            Text(
                text = state.songTitle ?: idleTitle,
                style = MidiPigeonThemeDefaults.expressiveType.headlineSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            state.resolvedSubtitle?.let { subtitle ->
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ProgressScrubberSection(
    displayedPositionMs: Float,
    durationMs: Long,
    isPlaying: Boolean,
    onDragPreview: (Float) -> Unit,
    onSeek: (Long) -> Unit,
) {
    val currentLabel = formatTime(displayedPositionMs.toLong())
    val totalLabel = formatTime(durationMs)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ExpressiveWavySeekBar(
            positionMs = displayedPositionMs,
            durationMs = durationMs,
            isPlaying = isPlaying,
            onDragPreview = onDragPreview,
            onSeek = onSeek,
            contentDescription = stringResource(R.string.player_seek_description),
            stateDescription = stringResource(R.string.player_seek_state, currentLabel, totalLabel),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = currentLabel,
                style = MidiPigeonThemeDefaults.expressiveType.dataMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = totalLabel,
                style = MidiPigeonThemeDefaults.expressiveType.dataMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Transport controls：以播放键为中心严格对称（队列 · 上一首 · 播放/暂停 · 下一首 · 导出）。
 */
@Composable
private fun TransportControlsRow(
    isPlaying: Boolean,
    exportEnabled: Boolean,
    onQueueClick: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onExportClick: () -> Unit,
) {
    val haptic = rememberHaptics()
    val motion = MidiPigeonThemeDefaults.motionScheme

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExpressiveMorphingIconButton(
            onClick = {
                haptic(ExpressiveHaptic.Tap)
                onQueueClick()
            },
            contentDescription = stringResource(R.string.player_queue),
            size = 48.dp,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null)
        }

        ExpressiveMorphingIconButton(
            onClick = {
                haptic(ExpressiveHaptic.Tap)
                onPrevious()
            },
            contentDescription = stringResource(R.string.player_previous),
            size = 52.dp,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Icon(
                Icons.Filled.SkipPrevious,
                contentDescription = null,
                modifier = Modifier.size(26.dp),
            )
        }

        ExpressivePlayPauseButton(
            isPlaying = isPlaying,
            onClick = onPlayPause,
            contentDescription = stringResource(
                if (isPlaying) R.string.player_pause else R.string.player_play,
            ),
            size = 72.dp,
        ) {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (fadeIn(motion.fastEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.78f)) togetherWith
                        (fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastEffectsSpec(), targetScale = 0.78f))
                },
                label = "playPauseIcon",
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                )
            }
        }

        ExpressiveMorphingIconButton(
            onClick = {
                haptic(ExpressiveHaptic.Tap)
                onNext()
            },
            contentDescription = stringResource(R.string.player_next),
            size = 52.dp,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Icon(
                Icons.Filled.SkipNext,
                contentDescription = null,
                modifier = Modifier.size(26.dp),
            )
        }

        ExpressiveMorphingIconButton(
            onClick = {
                haptic(ExpressiveHaptic.Tap)
                onExportClick()
            },
            enabled = exportEnabled,
            contentDescription = stringResource(R.string.player_export),
            size = 48.dp,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
            Icon(Icons.Filled.FileDownload, contentDescription = null)
        }
    }
}

/** 循环模式（顺序/列表循环/单曲循环）与随机播放开关药丸条。 */
@Composable
private fun PlaybackModeRow(
    repeatMode: RepeatMode,
    shuffleEnabled: Boolean,
    onCycleRepeatMode: () -> Unit,
    onToggleShuffle: () -> Unit,
) {
    val haptic = rememberHaptics()
    val repeatIcon = when (repeatMode) {
        RepeatMode.OFF -> Icons.Filled.Repeat
        RepeatMode.ALL -> Icons.Filled.RepeatOn
        RepeatMode.ONE -> Icons.Filled.RepeatOneOn
    }
    val repeatLabel = stringResource(
        when (repeatMode) {
            RepeatMode.OFF -> R.string.player_repeat_off
            RepeatMode.ALL -> R.string.player_repeat_all
            RepeatMode.ONE -> R.string.player_repeat_one
        },
    )
    val shuffleIcon = if (shuffleEnabled) Icons.Filled.ShuffleOn else Icons.Filled.Shuffle
    val shuffleLabel = stringResource(
        if (shuffleEnabled) R.string.player_shuffle_on else R.string.player_shuffle_off,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ModeTogglePill(
            icon = repeatIcon,
            label = repeatLabel,
            active = repeatMode != RepeatMode.OFF,
            onClick = {
                haptic(ExpressiveHaptic.Tap)
                onCycleRepeatMode()
            },
            modifier = Modifier.weight(1f),
        )
        ModeTogglePill(
            icon = shuffleIcon,
            label = shuffleLabel,
            active = shuffleEnabled,
            onClick = {
                haptic(ExpressiveHaptic.Tap)
                onToggleShuffle()
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ModeTogglePill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val effects = MidiPigeonThemeDefaults.motionScheme.defaultEffectsSpec<androidx.compose.ui.graphics.Color>()
    val bg by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = effects,
        label = "modePillBg",
    )
    val fg by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = effects,
        label = "modePillFg",
    )

    Surface(
        color = bg,
        contentColor = fg,
        shape = CircleShape,
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = if (active) {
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

/**
 * 音量滑杆 + 速度/移调步进卡片（`shape-xl` 容器，无分割线，48dp 触控热区 + 滚动数字）。
 */
@Composable
private fun VolumeTempoTransposeCard(
    masterVolume: Float,
    onMasterVolumeChange: (Float) -> Unit,
    tempoScale: Float,
    transpose: Int,
    onTempoScaleChange: (Float) -> Unit,
    onTransposeChange: (Int) -> Unit,
) {
    val haptic = rememberHaptics()
    val volumePercent = (masterVolume * 100).toInt()
    val volumeIcon = when {
        masterVolume <= 0.01f -> Icons.AutoMirrored.Filled.VolumeMute
        masterVolume < 0.65f -> Icons.AutoMirrored.Filled.VolumeDown
        else -> Icons.AutoMirrored.Filled.VolumeUp
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = ExpressiveShapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = volumeIcon,
                    contentDescription = stringResource(R.string.player_volume),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Slider(
                    value = masterVolume,
                    onValueChange = onMasterVolumeChange,
                    valueRange = 0f..1.5f,
                    colors = SliderDefaults.colors(
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        thumbColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier.weight(1f),
                )
                DigitRoll(
                    text = String.format(Locale.US, "%d%%", volumePercent),
                    style = MidiPigeonThemeDefaults.expressiveType.dataMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    contentDescription = "${stringResource(R.string.player_volume)} $volumePercent%",
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StepperControlTile(
                    label = stringResource(R.string.player_tempo),
                    valueText = String.format(Locale.US, "%.2fx", tempoScale),
                    canDecrease = tempoScale > TEMPO_SCALE_RANGE.start + 0.001f,
                    canIncrease = tempoScale < TEMPO_SCALE_RANGE.endInclusive - 0.001f,
                    decreaseDescription = stringResource(R.string.player_tempo_down),
                    increaseDescription = stringResource(R.string.player_tempo_up),
                    resetDescription = stringResource(R.string.player_tempo_reset),
                    isModified = abs(tempoScale - 1f) > 0.01f,
                    onDecrease = {
                        haptic(ExpressiveHaptic.Tick)
                        onTempoScaleChange(
                            (tempoScale - TEMPO_STEP).coerceAtLeast(TEMPO_SCALE_RANGE.start),
                        )
                    },
                    onIncrease = {
                        haptic(ExpressiveHaptic.Tick)
                        onTempoScaleChange(
                            (tempoScale + TEMPO_STEP).coerceAtMost(TEMPO_SCALE_RANGE.endInclusive),
                        )
                    },
                    onReset = {
                        haptic(ExpressiveHaptic.Confirm)
                        onTempoScaleChange(1f)
                    },
                    modifier = Modifier.weight(1f),
                )

                StepperControlTile(
                    label = stringResource(R.string.player_transpose),
                    valueText = stringResource(R.string.player_transpose_value, transpose),
                    canDecrease = transpose > MIN_TRANSPOSE,
                    canIncrease = transpose < MAX_TRANSPOSE,
                    decreaseDescription = stringResource(R.string.player_transpose_down),
                    increaseDescription = stringResource(R.string.player_transpose_up),
                    resetDescription = stringResource(R.string.player_transpose_reset),
                    isModified = transpose != 0,
                    onDecrease = {
                        haptic(ExpressiveHaptic.Tick)
                        onTransposeChange((transpose - 1).coerceAtLeast(MIN_TRANSPOSE))
                    },
                    onIncrease = {
                        haptic(ExpressiveHaptic.Tick)
                        onTransposeChange((transpose + 1).coerceAtMost(MAX_TRANSPOSE))
                    },
                    onReset = {
                        haptic(ExpressiveHaptic.Confirm)
                        onTransposeChange(0)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StepperControlTile(
    label: String,
    valueText: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    decreaseDescription: String,
    increaseDescription: String,
    resetDescription: String,
    isModified: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = ExpressiveShapes.largeIncreased,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(ExpressiveShapes.small)
                    .then(
                        if (isModified) {
                            Modifier
                                .semantics { contentDescription = resetDescription }
                                .clickable(role = Role.Button, onClick = onReset)
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                DigitRoll(
                    text = valueText,
                    style = MidiPigeonThemeDefaults.expressiveType.titleSmallEmphasized.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (isModified) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    contentDescription = "$label $valueText",
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExpressiveMorphingIconButton(
                    onClick = onDecrease,
                    enabled = canDecrease,
                    contentDescription = decreaseDescription,
                    size = 48.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Icon(
                        Icons.Filled.Remove,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
                ExpressiveMorphingIconButton(
                    onClick = onIncrease,
                    enabled = canIncrease,
                    contentDescription = increaseDescription,
                    size = 48.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * M3E 播放列表底部表单：
 * - 「当前队列」：实时响应式队列、循环/随机切换、存为歌单、清空、上移/下移、移除与点播
 * - 「我的播放列表」：已保存的自定义歌单列表，一键播放/随机/删除
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueAndPlaylistsBottomSheet(
    queueItems: List<QueueDisplayItem>,
    playlists: List<Playlist>,
    repeatMode: RepeatMode,
    shuffleEnabled: Boolean,
    showFilename: Boolean,
    onToggleShowFilename: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onToggleShuffle: () -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onSaveQueueAsPlaylist: (String) -> Unit,
    onPlayPlaylist: (Playlist, Boolean) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = rememberHaptics()
    val motion = MidiPigeonThemeDefaults.motionScheme
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var pendingDeletePlaylist by remember { mutableStateOf<Playlist?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.player_queue_eyebrow),
                    style = MidiPigeonThemeDefaults.expressiveType.eyebrow,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.player_queue),
                    style = MidiPigeonThemeDefaults.expressiveType.headlineSmallEmphasized,
                )
            }

            ExpressiveConnectedButtonGroup(
                options = listOf(
                    stringResource(R.string.player_sheet_tab_queue, queueItems.size),
                    stringResource(R.string.player_sheet_tab_playlists, playlists.size),
                ),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
            )

            if (selectedTab == 0) {
                // 队列工具条：循环 / 随机 / 存为歌单 / 清空
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val repeatIcon = when (repeatMode) {
                        RepeatMode.OFF -> Icons.Filled.Repeat
                        RepeatMode.ALL -> Icons.Filled.RepeatOn
                        RepeatMode.ONE -> Icons.Filled.RepeatOneOn
                    }
                    val repeatLabel = stringResource(
                        when (repeatMode) {
                            RepeatMode.OFF -> R.string.player_repeat_off
                            RepeatMode.ALL -> R.string.player_repeat_all
                            RepeatMode.ONE -> R.string.player_repeat_one
                        },
                    )
                    SheetActionChip(
                        icon = repeatIcon,
                        label = repeatLabel,
                        highlighted = repeatMode != RepeatMode.OFF,
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            onCycleRepeatMode()
                        },
                    )
                    SheetActionChip(
                        icon = if (shuffleEnabled) Icons.Filled.ShuffleOn else Icons.Filled.Shuffle,
                        label = stringResource(
                            if (shuffleEnabled) R.string.player_shuffle_on else R.string.player_shuffle_off,
                        ),
                        highlighted = shuffleEnabled,
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            onToggleShuffle()
                        },
                    )
                    SheetActionChip(
                        icon = Icons.Filled.Description,
                        label = stringResource(R.string.player_show_filename),
                        highlighted = showFilename,
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            onToggleShowFilename()
                        },
                    )
                    if (queueItems.isNotEmpty()) {
                        SheetActionChip(
                            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                            label = stringResource(R.string.player_queue_save),
                            highlighted = false,
                            onClick = {
                                haptic(ExpressiveHaptic.Tap)
                                showSaveDialog = true
                            },
                        )
                        SheetActionChip(
                            icon = Icons.Filled.DeleteSweep,
                            label = stringResource(R.string.player_queue_clear),
                            highlighted = false,
                            onClick = {
                                haptic(ExpressiveHaptic.Confirm)
                                onClearQueue()
                            },
                        )
                    }
                }

                if (queueItems.isEmpty()) {
                    ExpressiveEmptyState(
                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                        title = stringResource(R.string.player_queue_empty),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 400.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                    ) {
                        itemsIndexed(
                            items = queueItems,
                            key = { idx, item -> "${idx}_${item.uri}" },
                        ) { idx, item ->
                            ExpressiveGroupedRowSurface(
                                index = idx,
                                count = queueItems.size,
                                selected = item.isCurrent,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                onClick = {
                                    haptic(ExpressiveHaptic.Tap)
                                    onSelectQueueIndex(idx)
                                },
                                modifier = Modifier.animateItem(
                                    placementSpec = motion.defaultSpatialSpec(),
                                ),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    ExpressiveShapeAvatar(
                                        shape = if (item.isCurrent) {
                                            ExpressiveShapeKind.SoftBurst
                                        } else {
                                            ExpressiveShapeKind.Clover4
                                        },
                                        size = 36.dp,
                                        containerColor = if (item.isCurrent) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        },
                                        contentColor = if (item.isCurrent) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    ) {
                                        if (item.isCurrent) {
                                            Icon(
                                                imageVector = Icons.Filled.GraphicEq,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        } else {
                                            Text(
                                                text = (idx + 1).toString(),
                                                style = MidiPigeonThemeDefaults.expressiveType.dataSmall,
                                            )
                                        }
                                    }

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = item.title,
                                            style = if (item.isCurrent) {
                                                MidiPigeonThemeDefaults.expressiveType.titleSmallEmphasized
                                            } else {
                                                MaterialTheme.typography.bodyMedium
                                            },
                                            color = if (item.isCurrent) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val meta = listOfNotNull(
                                            item.subtitle,
                                            item.durationMs?.takeIf { it > 0L }?.let(::formatTime),
                                        ).joinToString(" · ")
                                        if (meta.isNotEmpty()) {
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (item.isCurrent) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                haptic(ExpressiveHaptic.Tick)
                                                onMoveQueueItem(idx, idx - 1)
                                            },
                                            enabled = idx > 0,
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(
                                                Icons.Filled.KeyboardArrowUp,
                                                contentDescription = stringResource(R.string.player_queue_move_up),
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptic(ExpressiveHaptic.Tick)
                                                onMoveQueueItem(idx, idx + 1)
                                            },
                                            enabled = idx < queueItems.lastIndex,
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(
                                                Icons.Filled.KeyboardArrowDown,
                                                contentDescription = stringResource(R.string.player_queue_move_down),
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptic(ExpressiveHaptic.Tap)
                                                onRemoveQueueItem(idx)
                                            },
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = stringResource(R.string.player_queue_remove),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // 我的播放列表 Tab
                if (playlists.isEmpty()) {
                    ExpressiveEmptyState(
                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                        title = stringResource(R.string.player_playlists_empty),
                        supportingText = stringResource(R.string.player_playlists_empty_hint),
                        heroShape = ExpressiveShapeKind.Sunny,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 400.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                    ) {
                        itemsIndexed(playlists, key = { _, p -> p.id }) { idx, playlist ->
                            ExpressiveGroupedRowSurface(
                                index = idx,
                                count = playlists.size,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                onClick = {
                                    if (playlist.songUris.isNotEmpty()) {
                                        haptic(ExpressiveHaptic.Start)
                                        onPlayPlaylist(playlist, false)
                                    }
                                },
                                modifier = Modifier.animateItem(
                                    placementSpec = motion.defaultSpatialSpec(),
                                ),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    ExpressiveShapeAvatar(
                                        shape = ExpressiveShapeKind.Sunny,
                                        size = 42.dp,
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.QueueMusic,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = playlist.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = stringResource(R.string.player_queue_count, playlist.songCount),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                haptic(ExpressiveHaptic.Start)
                                                onPlayPlaylist(playlist, false)
                                            },
                                            enabled = playlist.songUris.isNotEmpty(),
                                        ) {
                                            Icon(
                                                Icons.Filled.PlayArrow,
                                                contentDescription = stringResource(R.string.player_playlist_play),
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptic(ExpressiveHaptic.Start)
                                                onPlayPlaylist(playlist, true)
                                            },
                                            enabled = playlist.songUris.isNotEmpty(),
                                        ) {
                                            Icon(
                                                Icons.Filled.Shuffle,
                                                contentDescription = stringResource(R.string.player_playlist_shuffle),
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptic(ExpressiveHaptic.Tap)
                                                pendingDeletePlaylist = playlist
                                            },
                                        ) {
                                            Icon(
                                                Icons.Filled.DeleteOutline,
                                                contentDescription = stringResource(R.string.player_playlist_delete),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            shape = ExpressiveShapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.player_save_playlist_title),
                    style = MidiPigeonThemeDefaults.expressiveType.titleLargeEmphasized,
                )
            },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.player_save_playlist_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                ExpressiveMorphingButton(
                    onClick = {
                        val trimmed = name.trim()
                        if (trimmed.isNotEmpty()) {
                            haptic(ExpressiveHaptic.Confirm)
                            onSaveQueueAsPlaylist(trimmed)
                            showSaveDialog = false
                            selectedTab = 1
                        }
                    },
                    enabled = name.isNotBlank(),
                    minHeight = 44.dp,
                ) {
                    Text(stringResource(R.string.player_save_playlist_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text(stringResource(R.string.player_cancel))
                }
            },
        )
    }

    pendingDeletePlaylist?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeletePlaylist = null },
            shape = ExpressiveShapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.player_playlist_delete_confirm_title),
                    style = MidiPigeonThemeDefaults.expressiveType.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.player_playlist_delete_confirm_body, target.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                ExpressiveMorphingButton(
                    onClick = {
                        haptic(ExpressiveHaptic.Confirm)
                        onDeletePlaylist(target.id)
                        pendingDeletePlaylist = null
                    },
                    minHeight = 44.dp,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.player_playlist_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeletePlaylist = null }) {
                    Text(stringResource(R.string.player_cancel))
                }
            },
        )
    }
}

@Composable
private fun SheetActionChip(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (highlighted) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (highlighted) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        shape = CircleShape,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

/** M3E 音频导出底部表单：两张可点击 tonal 格式卡片（WAV / OGG）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportBottomSheet(
    onSelectFormat: (RenderFormat) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.player_export_eyebrow),
                    style = MidiPigeonThemeDefaults.expressiveType.eyebrow,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.player_export),
                    style = MidiPigeonThemeDefaults.expressiveType.headlineSmallEmphasized,
                )
                Text(
                    text = stringResource(R.string.player_export_choose_format),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ExportFormatOptionRow(
                    index = 0,
                    count = 2,
                    formatTitle = "WAV",
                    description = stringResource(R.string.player_export_wav_desc),
                    shape = ExpressiveShapeKind.Gem,
                    avatarContainer = MaterialTheme.colorScheme.primaryContainer,
                    avatarContent = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = { onSelectFormat(RenderFormat.WAV) },
                )
                ExportFormatOptionRow(
                    index = 1,
                    count = 2,
                    formatTitle = "OGG",
                    description = stringResource(R.string.player_export_ogg_desc),
                    shape = ExpressiveShapeKind.Cookie6,
                    avatarContainer = MaterialTheme.colorScheme.secondaryContainer,
                    avatarContent = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = { onSelectFormat(RenderFormat.OGG) },
                )
            }
        }
    }
}

@Composable
private fun ExportFormatOptionRow(
    index: Int,
    count: Int,
    formatTitle: String,
    description: String,
    shape: ExpressiveShapeKind,
    avatarContainer: androidx.compose.ui.graphics.Color,
    avatarContent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    ExpressiveGroupedRowSurface(
        index = index,
        count = count,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ExpressiveShapeAvatar(
                shape = shape,
                size = 44.dp,
                containerColor = avatarContainer,
                contentColor = avatarContent,
            ) {
                Icon(
                    Icons.Filled.AudioFile,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = formatTitle,
                    style = MidiPigeonThemeDefaults.expressiveType.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = ms / 1_000
    return String.format(Locale.US, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

@Preview(showBackground = true)
@Composable
private fun PlayerScreenLightPreview() {
    MidiPigeonTheme(darkTheme = false, dynamicColor = false) {
        PlayerScreenContent(
            state = PlayerUiState(
                playback = PlaybackState(
                    status = PlaybackStatus.PLAYING,
                    currentSongUri = "content://tree/primary/Music/Canon_in_D.mid",
                    durationMs = 187_000,
                    positionMs = 62_000,
                    tempoScale = 1.25f,
                    transpose = 3,
                    repeatMode = RepeatMode.ALL,
                    shuffleEnabled = true,
                ),
                resolvedTitle = "Canon in D",
                resolvedSubtitle = "Pachelbel · Classics",
                queueItems = listOf(
                    QueueDisplayItem(0, "content://1", "Canon in D", "Pachelbel", 187_000, isCurrent = true),
                    QueueDisplayItem(1, "content://2", "Turkish March", "Mozart", 210_000, isCurrent = false),
                ),
                currentQueueIndex = 0,
            ),
            events = previewNoteEvents(),
            pcmFeed = previewPcmFeed(),
            onPlayPause = {},
            onSeek = {},
            onPrevious = {},
            onNext = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PlayerScreenDarkPreview() {
    MidiPigeonTheme(darkTheme = true, dynamicColor = false) {
        PlayerScreenContent(
            state = PlayerUiState(
                playback = PlaybackState(
                    status = PlaybackStatus.PAUSED,
                    currentSongUri = "content://tree/primary/Music/Moonlight_Sonata.mid",
                    durationMs = 240_000,
                    positionMs = 95_000,
                    tempoScale = 1.0f,
                    transpose = 0,
                ),
                resolvedTitle = "Moonlight Sonata",
                resolvedSubtitle = "Beethoven",
            ),
            events = previewNoteEvents(),
            pcmFeed = previewPcmFeed(),
            onPlayPause = {},
            onSeek = {},
            onPrevious = {},
            onNext = {},
        )
    }
}

/** 预览用：琶音旋律 + 鼓点，覆盖多通道/多力度。 */
private fun previewNoteEvents(): List<MidiEvent> = (0 until 96).flatMap { i ->
    val t = i * 500L
    val melody = 60 + (i * 7) % 24
    listOf(
        MidiEvent(absMs = t, type = EventType.NOTE_ON, channel = 0, p1 = melody, p2 = 72 + (i % 4) * 14),
        MidiEvent(absMs = t + 420, type = EventType.NOTE_OFF, channel = 0, p1 = melody, p2 = 0),
        MidiEvent(absMs = t, type = EventType.NOTE_ON, channel = 9, p1 = 36 + (i % 3), p2 = 100),
        MidiEvent(absMs = t + 90, type = EventType.NOTE_OFF, channel = 9, p1 = 36 + (i % 3), p2 = 0),
    )
}.sortedBy { it.absMs }

/** 预览用：三和弦正弦合成交错立体声 PCM 流。 */
private fun previewPcmFeed(): Flow<PcmBlock> = flow {
    var frame = 0L
    val framesPerBlock = 1_024
    while (true) {
        delay(30)
        val samples = FloatArray(2 * framesPerBlock)
        for (i in 0 until framesPerBlock) {
            val t = (frame + i) / 44_100.0
            val v = (
                0.45 * sin(2.0 * Math.PI * 440.0 * t) +
                    0.3 * sin(2.0 * Math.PI * 554.4 * t) +
                    0.2 * sin(2.0 * Math.PI * 1_760.0 * t)
                ).toFloat() * 0.5f
            samples[2 * i] = v
            samples[2 * i + 1] = v
        }
        emit(PcmBlock(samples = samples, frames = framesPerBlock, startFrame = frame, sampleRate = 44_100))
        frame += framesPerBlock
    }
}
