// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.player

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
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
import io.geekpigeon.midiplayer.core.synth.PcmBlock
import io.geekpigeon.midiplayer.core.synth.RenderFormat
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import java.util.Locale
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
        queueProvider = viewModel::queueSnapshot,
        onOpenSong = viewModel::openSong,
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
    queueProvider: () -> List<Pair<String, Boolean>> = { emptyList() },
    onOpenSong: (String) -> Unit = {},
) {
    val playback = state.playback
    val idleTitle = stringResource(R.string.player_idle_title)
    val context = LocalContext.current

    // 导出（plan §10）：选格式 → 系统保存对话框 → ExportService 前台执行。
    var showExportDialog by remember { mutableStateOf(false) }
    fun onExportResult(outUri: android.net.Uri?, format: RenderFormat) {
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

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text(stringResource(R.string.player_export)) },
            text = { Text(stringResource(R.string.player_export_choose_format)) },
            confirmButton = {
                TextButton(onClick = {
                    showExportDialog = false
                    playback.currentSongUri?.let { src ->
                        exportWavLauncher.launch(ExportContract.suggestedName(src, RenderFormat.WAV))
                    }
                }) { Text("WAV") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showExportDialog = false
                    playback.currentSongUri?.let { src ->
                        exportOggLauncher.launch(ExportContract.suggestedName(src, RenderFormat.OGG))
                    }
                }) { Text("OGG") }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Song title area — placeholder art + title; real cover art lands later.
        Text(
            text = state.songTitle ?: idleTitle,
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        playback.error?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }

        VisualizerSection(
            events = events,
            positionMs = playback.positionMs,
            isPlaying = state.isPlaying,
            tempoScale = playback.tempoScale,
            pcmFeed = pcmFeed,
        )

        // Progress bar bound to the engine position stream.
        val durationMs = playback.durationMs.coerceAtLeast(0L)
        var dragPositionMs by remember { mutableFloatStateOf(-1f) }
        val displayedPositionMs =
            (if (dragPositionMs >= 0f) dragPositionMs else playback.positionMs.toFloat())
                .coerceIn(0f, durationMs.toFloat().coerceAtLeast(0f))

        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 两侧时间标签固定等宽：否则已播放时长位数变化会挤压进度条、
            // 带动总时长标签一起跳（用户反馈）。
            Text(
                text = formatTime(displayedPositionMs.toLong()),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Start,
                modifier = Modifier.width(44.dp),
            )
            SlimSeekBar(
                positionMs = displayedPositionMs,
                durationMs = durationMs,
                onDragPreview = { dragPositionMs = it },
                onSeek = { ms ->
                    onSeek(ms)
                    dragPositionMs = -1f
                },
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            )
            Text(
                text = formatTime(durationMs),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.End,
                modifier = Modifier.width(44.dp),
            )
        }

        // Transport controls：一行均分——队列在左端、导出在右端，以播放键为
        // 中心对称（用户反馈：按钮组整体右移、不对称）。
        var showQueueDialog by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { showQueueDialog = true }) {
                Icon(
                    Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = stringResource(R.string.player_queue),
                )
            }
            IconButton(onClick = onPrevious) {
                Icon(
                    Icons.Filled.SkipPrevious,
                    contentDescription = stringResource(R.string.player_previous),
                )
            }
            FilledIconButton(
                onClick = onPlayPause,
                modifier = Modifier.size(64.dp),
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(
                        if (state.isPlaying) R.string.player_pause else R.string.player_play,
                    ),
                )
            }
            IconButton(onClick = onNext) {
                Icon(
                    Icons.Filled.SkipNext,
                    contentDescription = stringResource(R.string.player_next),
                )
            }
            IconButton(
                onClick = { showExportDialog = true },
                enabled = playback.currentSongUri != null,
            ) {
                Icon(
                    Icons.Filled.FileDownload,
                    contentDescription = stringResource(R.string.player_export),
                )
            }
        }

        // T3.1 (P6 重排): 音量滑杆 + 速度/移调步进控件。
        VolumeTempoTransposeSection(
            tempoScale = playback.tempoScale,
            transpose = playback.transpose,
            onTempoScaleChange = onTempoScaleChange,
            onTransposeChange = onTransposeChange,
            onMasterVolumeChange = onMasterVolumeChange,
        )

        if (showQueueDialog) {
            QueueDialog(
                items = queueProvider(),
                onSelect = { uri ->
                    showQueueDialog = false
                    onOpenSong(uri)
                },
                onDismiss = { showQueueDialog = false },
            )
        }
    }
}

/** 播放列表对话框：队列快照，当前曲目高亮，点击切歌。 */
@Composable
private fun QueueDialog(
    items: List<Pair<String, Boolean>>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_queue)) },
        text = {
            if (items.isEmpty()) {
                Text(
                    text = stringResource(R.string.player_queue_empty),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    items.forEach { (uri, isCurrent) ->
                        Text(
                            text = Uri.decode(uri).substringAfterLast('/').substringBefore('?'),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(uri) }
                                .padding(vertical = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

/**
 * 细进度条：3dp 圆角轨道 + 圆点把手，点按/拖动跳转（默认 Slider 的粗轨
 * 大把手不适合音乐播放页的紧凑布局，用户反馈样式选错）。
 */
@Composable
private fun SlimSeekBar(
    positionMs: Float,
    durationMs: Long,
    onDragPreview: (Float) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var drag by remember { mutableFloatStateOf(-1f) }
    val shown = (if (drag >= 0f) drag else positionMs)
        .coerceIn(0f, durationMs.toFloat().coerceAtLeast(0f))
    val fraction = if (durationMs > 0) shown / durationMs else 0f

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val playedColor = MaterialTheme.colorScheme.primary
    val knobColor = MaterialTheme.colorScheme.primary

    Canvas(
        modifier = modifier
            .height(24.dp)
            .pointerInput(durationMs) {
                fun xToMs(x: Float): Float =
                    (x / size.width.toFloat() * durationMs).coerceIn(0f, durationMs.toFloat())
                detectTapGestures { onSeek(xToMs(it.x).toLong()) }
            }
            .pointerInput(durationMs) {
                fun xToMs(x: Float): Float =
                    (x / size.width.toFloat() * durationMs).coerceIn(0f, durationMs.toFloat())
                detectDragGestures(
                    onDragStart = { drag = xToMs(it.x); onDragPreview(drag) },
                    onDrag = { change, _ ->
                        change.consume()
                        drag = xToMs(change.position.x)
                        onDragPreview(drag)
                    },
                    onDragEnd = {
                        if (drag >= 0f) {
                            onSeek(drag.toLong())
                            drag = -1f
                        }
                    },
                    onDragCancel = { drag = -1f },
                )
            },
    ) {
        val cy = size.height / 2f
        val trackH = 3.dp.toPx()
        val w = size.width
        val playedW = w * fraction
        val r = trackH
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, cy - trackH / 2),
            size = Size(w, trackH),
            cornerRadius = CornerRadius(r, r),
        )
        drawRoundRect(
            color = playedColor,
            topLeft = Offset(0f, cy - trackH / 2),
            size = Size(playedW, trackH),
            cornerRadius = CornerRadius(r, r),
        )
        val knobR = 5.dp.toPx()
        drawCircle(
            color = knobColor,
            radius = knobR,
            center = Offset(playedW.coerceIn(knobR, w - knobR), cy),
        )
    }
}

/**
 * P6 重排：音量滑杆（主输出增益，替换原速度滑杆位置）+ 速度/移调步进控件
 * （用户反馈：速度不该占滑杆，应与移调同用 −/+ 控件）。
 */
@Composable
private fun VolumeTempoTransposeSection(
    tempoScale: Float,
    transpose: Int,
    onTempoScaleChange: (Float) -> Unit,
    onTransposeChange: (Int) -> Unit,
    onMasterVolumeChange: (Float) -> Unit,
) {
    var masterVolume by remember { mutableFloatStateOf(1f) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.player_volume),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.width(44.dp),
            )
            Slider(
                value = masterVolume,
                onValueChange = {
                    masterVolume = it
                    onMasterVolumeChange(it)
                },
                valueRange = 0f..1.5f,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            )
            Text(
                text = String.format(Locale.US, "%d%%", (masterVolume * 100).toInt()),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.End,
                modifier = Modifier.width(44.dp),
            )
        }
        // 速度 | 移调 同排，中间竖分割线（用户反馈：两行太散，挤一排）。
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.player_tempo),
                style = MaterialTheme.typography.labelLarge,
            )
            IconButton(
                onClick = {
                    onTempoScaleChange(
                        (tempoScale - TEMPO_STEP).coerceAtLeast(TEMPO_SCALE_RANGE.start),
                    )
                },
                enabled = tempoScale > TEMPO_SCALE_RANGE.start,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    Icons.Filled.Remove,
                    contentDescription = stringResource(R.string.player_transpose_down),
                )
            }
            Text(
                text = String.format(Locale.US, "%.2fx", tempoScale),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    onTempoScaleChange(
                        (tempoScale + TEMPO_STEP).coerceAtMost(TEMPO_SCALE_RANGE.endInclusive),
                    )
                },
                enabled = tempoScale < TEMPO_SCALE_RANGE.endInclusive,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = stringResource(R.string.player_transpose_up),
                )
            }
            VerticalDivider(
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .height(28.dp),
            )
            Text(
                text = stringResource(R.string.player_transpose),
                style = MaterialTheme.typography.labelLarge,
            )
            IconButton(
                onClick = { onTransposeChange((transpose - 1).coerceAtLeast(MIN_TRANSPOSE)) },
                enabled = transpose > MIN_TRANSPOSE,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    Icons.Filled.Remove,
                    contentDescription = stringResource(R.string.player_transpose_down),
                )
            }
            Text(
                text = stringResource(R.string.player_transpose_value, transpose),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = { onTransposeChange((transpose + 1).coerceAtMost(MAX_TRANSPOSE)) },
                enabled = transpose < MAX_TRANSPOSE,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = stringResource(R.string.player_transpose_up),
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
private fun PlayerScreenPreview() {
    MidiPigeonTheme {
        PlayerScreenContent(
            state = PlayerUiState(
                playback = PlaybackState(
                    status = PlaybackStatus.PLAYING,
                    currentSongUri = "content://tree/primary/Music/demo.mid",
                    durationMs = 187_000,
                    positionMs = 62_000,
                    tempoScale = 1.25f,
                    transpose = 3,
                ),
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
