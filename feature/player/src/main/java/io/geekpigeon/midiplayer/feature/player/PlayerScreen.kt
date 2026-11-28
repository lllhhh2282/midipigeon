package io.geekpigeon.midiplayer.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import io.geekpigeon.midiplayer.core.model.PlaybackState
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import java.util.Locale

/**
 * Player page — Hilt ViewModel over :core:playback (T1.2 integration).
 * Previews render [PlayerScreenContent] with a static state directly.
 */
@Composable
fun PlayerScreen(viewModel: PlayerViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    PlayerScreenContent(
        state = state,
        onPlayPause = viewModel::togglePlayPause,
        onSeek = viewModel::seekTo,
        onPrevious = viewModel::skipToPrevious,
        onNext = viewModel::skipToNext,
    )
}

@Composable
internal fun PlayerScreenContent(
    state: PlayerUiState,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val playback = state.playback
    val idleTitle = stringResource(R.string.player_idle_title)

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

        VisualizerPlaceholder()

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

        // Transport controls.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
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
    }
}

/**
 * Tab strip of the four plan-§8 view modes; the canvas implementations
 * (Piano Roll / spectrum / oscilloscope / score) are T3.4/T5.x — content is a
 * labelled placeholder until then.
 */
@Composable
private fun VisualizerPlaceholder() {
    val tabs = listOf(
        stringResource(R.string.player_tab_piano_roll),
        stringResource(R.string.player_tab_spectrum),
        stringResource(R.string.player_tab_oscilloscope),
        stringResource(R.string.player_tab_score),
    )
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Column {
        TabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { index, label ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(label, maxLines = 1) },
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.player_visualizer_placeholder, tabs[selectedTab]),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 48.dp),
            )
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
                ),
            ),
            onPlayPause = {},
            onSeek = {},
            onPrevious = {},
            onNext = {},
        )
    }
}
