package io.geekpigeon.midiplayer.feature.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.geekpigeon.midiplayer.core.midi.EventType
import io.geekpigeon.midiplayer.core.midi.MidiEvent
import io.geekpigeon.midiplayer.core.model.ChannelMixerState
import io.geekpigeon.midiplayer.core.model.PlaybackState
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import io.geekpigeon.midiplayer.core.synth.PcmBlock
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow

/** 变速滑杆范围（与 PlaybackController 的 0.25x–4x 一致）。 */
private val TEMPO_SCALE_RANGE = 0.25f..4f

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
        onChannelChange = viewModel::setChannel,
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
    onChannelChange: (Int, Boolean, Boolean, Int, Int, Int?) -> Unit = { _, _, _, _, _, _ -> },
) {
    val playback = state.playback
    val idleTitle = stringResource(R.string.player_idle_title)
    var showMixer by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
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
            Text(
                text = formatTime(displayedPositionMs.toLong()),
                style = MaterialTheme.typography.labelMedium,
            )
            Slider(
                value = displayedPositionMs,
                onValueChange = { dragPositionMs = it },
                onValueChangeFinished = {
                    if (dragPositionMs >= 0f) onSeek(dragPositionMs.toLong())
                    dragPositionMs = -1f
                },
                enabled = durationMs > 0L,
                valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            )
            Text(
                text = formatTime(durationMs),
                style = MaterialTheme.typography.labelMedium,
            )
        }

        // Transport controls; trailing button opens the per-channel mixer sheet.
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onPrevious) {
                    Icon(
                        Icons.Filled.SkipPrevious,
                        contentDescription = stringResource(R.string.player_previous),
                    )
                }
                FilledIconButton(
                    onClick = onPlayPause,
                    modifier = Modifier
                        .padding(horizontal = 24.dp)
                        .size(64.dp),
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
            }
            IconButton(
                onClick = { showMixer = true },
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                Icon(
                    Icons.Filled.Tune,
                    contentDescription = stringResource(R.string.player_open_mixer),
                )
            }
        }

        // T3.1: tempo scale (pitch-preserving) slider + transpose stepper.
        TempoTransposeSection(
            tempoScale = playback.tempoScale,
            transpose = playback.transpose,
            onTempoScaleChange = onTempoScaleChange,
            onTransposeChange = onTransposeChange,
        )
    }

    // T3.6: per-channel mixer (16 strips) hosted solely by this page.
    if (showMixer) {
        ModalBottomSheet(onDismissRequest = { showMixer = false }) {
            MixerSheet(
                mixer = playback.mixer,
                onChannelChange = onChannelChange,
            )
        }
    }
}

/** Tempo-scale slider (0.25x–4x) + transpose stepper (±12 semitones, T3.1). */
@Composable
private fun TempoTransposeSection(
    tempoScale: Float,
    transpose: Int,
    onTempoScaleChange: (Float) -> Unit,
    onTransposeChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.player_tempo),
                style = MaterialTheme.typography.labelLarge,
            )
            Slider(
                value = tempoScale.coerceIn(TEMPO_SCALE_RANGE.start, TEMPO_SCALE_RANGE.endInclusive),
                onValueChange = onTempoScaleChange,
                valueRange = TEMPO_SCALE_RANGE,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            )
            Text(
                text = String.format(Locale.US, "%.2fx", tempoScale),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.End,
                modifier = Modifier.width(52.dp),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.player_transpose),
                style = MaterialTheme.typography.labelLarge,
            )
            IconButton(
                onClick = { onTransposeChange((transpose - 1).coerceAtLeast(MIN_TRANSPOSE)) },
                enabled = transpose > MIN_TRANSPOSE,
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
                modifier = Modifier.width(64.dp),
            )
            IconButton(
                onClick = { onTransposeChange((transpose + 1).coerceAtMost(MAX_TRANSPOSE)) },
                enabled = transpose < MAX_TRANSPOSE,
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = stringResource(R.string.player_transpose_up),
                )
            }
        }
    }
}

/** T3.6 mixer sheet: horizontal strip list of all 16 MIDI channels. */
@Composable
private fun MixerSheet(
    mixer: List<ChannelMixerState>,
    onChannelChange: (Int, Boolean, Boolean, Int, Int, Int?) -> Unit,
) {
    val anySolo = mixer.any { it.solo }
    Column(modifier = Modifier.padding(bottom = 24.dp)) {
        Text(
            text = stringResource(R.string.player_mixer_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        LazyRow(
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            items(mixer.size) { index ->
                val channel = mixer[index]
                ChannelStrip(
                    channel = channel,
                    // 任一 solo 生效时，未 solo 通道视觉上压暗（引擎侧由 cc 掩码生效）。
                    dimmed = channel.mute || (anySolo && !channel.solo),
                    onChange = onChannelChange,
                )
            }
        }
    }
}

/** One mixer channel strip: label/drum badge, M/S, vertical volume fader, pan. */
@Composable
private fun ChannelStrip(
    channel: ChannelMixerState,
    dimmed: Boolean,
    onChange: (Int, Boolean, Boolean, Int, Int, Int?) -> Unit,
) {
    Column(
        modifier = Modifier
            .width(96.dp)
            .alpha(if (dimmed) 0.45f else 1f)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (channel.isDrumChannel) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.player_mixer_drum),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        } else {
            Text(
                text = stringResource(R.string.player_mixer_channel, channel.channel + 1),
                style = MaterialTheme.typography.labelMedium,
            )
        }
        // 音色名回显（引擎解析后由 PlaybackState.mixer 带回；暂无则占位）。
        Text(
            text = channel.instrumentName ?: "—",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(
                selected = channel.mute,
                onClick = {
                    onChange(channel.channel, !channel.mute, channel.solo, channel.volume, channel.pan, channel.programOverride)
                },
                label = { Text(stringResource(R.string.player_mixer_mute)) },
            )
            FilterChip(
                selected = channel.solo,
                onClick = {
                    onChange(channel.channel, channel.mute, !channel.solo, channel.volume, channel.pan, channel.programOverride)
                },
                label = { Text(stringResource(R.string.player_mixer_solo)) },
            )
        }
        Text(
            text = stringResource(R.string.player_mixer_volume),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // 竖推子：graphicsLayer 旋转 -90°，使最小值在下、拖动命中区随旋转生效。
        Box(
            modifier = Modifier
                .height(140.dp)
                .width(44.dp),
            contentAlignment = Alignment.Center,
        ) {
            Slider(
                value = channel.volume / 127f,
                onValueChange = {
                    onChange(channel.channel, channel.mute, channel.solo, (it * 127f).roundToInt().coerceIn(0, 127), channel.pan, channel.programOverride)
                },
                modifier = Modifier
                    .graphicsLayer(rotationZ = -90f)
                    .width(140.dp),
            )
        }
        Text(
            text = channel.volume.toString(),
            style = MaterialTheme.typography.labelSmall,
        )
        Text(
            text = stringResource(R.string.player_mixer_pan),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = channel.pan / 127f,
            onValueChange = {
                onChange(channel.channel, channel.mute, channel.solo, channel.volume, (it * 127f).roundToInt().coerceIn(0, 127), channel.programOverride)
            },
            modifier = Modifier.width(88.dp),
        )
        Text(
            text = channel.pan.toString(),
            style = MaterialTheme.typography.labelSmall,
        )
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
                    mixer = (0..15).map {
                        ChannelMixerState(
                            channel = it,
                            volume = if (it == 9) 127 else 100,
                            pan = 64,
                            mute = it == 7,
                            solo = it == 0,
                        )
                    },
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
