package io.geekpigeon.midiplayer.feature.library

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.data.db.AppDatabase
import io.geekpigeon.midiplayer.core.model.MidiFileFormat
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.model.TrackInfo
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * T2.3 metadata detail page: favorite toggle, 0–5 star rating, parsed MIDI
 * metadata (拍号/调号/版权/歌词), track list and file stats (plan §7.3).
 *
 * [onSongSelected] mirrors LibraryScreen's contract (play this song);
 * [onBack] pops the detail destination. Defaults keep previews standalone.
 */
@Composable
fun SongDetailScreen(
    songUri: String,
    onSongSelected: (String) -> Unit = {},
    onBack: () -> Unit = {},
) {
    val context = LocalContext.current
    val repository = rememberRepository(context)
    val db = rememberDatabase(context)
    val viewModel: SongDetailViewModel = viewModel(key = "songDetail") {
        SongDetailViewModel(repository, db, songUri)
    }
    val state by viewModel.uiState.collectAsState()

    SongDetailScreenContent(
        state = state,
        onBack = onBack,
        onPlay = {
            viewModel.markPlayed()
            onSongSelected(songUri)
        },
        onToggleFavorite = viewModel::toggleFavorite,
        onSetRating = viewModel::setRating,
    )
}

private fun formatDate(epochMs: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochMs))

@Composable
private fun rememberRepository(context: Context): LibraryRepository =
    remember { LibraryRepository.create(context.applicationContext) }

@Composable
private fun rememberDatabase(context: Context): AppDatabase =
    remember { AppDatabase.get(context.applicationContext) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SongDetailScreenContent(
    state: SongDetailUiState,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSetRating: (Int) -> Unit,
) {
    val song = state.song
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = song?.title ?: stringResource(R.string.library_detail_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.library_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        if (song == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.library_song_missing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                text = listOfNotNull(
                    song.artist ?: stringResource(R.string.library_unknown_artist),
                    song.album ?: stringResource(R.string.library_unknown_album),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = onPlay) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Text(stringResource(R.string.library_detail_play))
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (song.isFavorite) {
                            Icons.Filled.Favorite
                        } else {
                            Icons.Filled.FavoriteBorder
                        },
                        contentDescription = stringResource(
                            if (song.isFavorite) {
                                R.string.library_action_unfavorite
                            } else {
                                R.string.library_action_favorite
                            },
                        ),
                        tint = if (song.isFavorite) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            // Rating (plan §7.2: 0–5).
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.library_detail_rating),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(end = 8.dp),
                )
                repeat(5) { index ->
                    val filled = index < song.rating
                    IconButton(onClick = { onSetRating(index + 1) }) {
                        Icon(
                            imageVector = if (filled) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = null,
                            tint = if (filled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                if (song.rating > 0) {
                    TextButton(onClick = { onSetRating(0) }) {
                        Text(stringResource(R.string.library_detail_rating_clear))
                    }
                }
            }

            // Info card: file stats + parsed time/key signature (plan §7.3).
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    val infoRows = buildList {
                        add(
                            stringResource(R.string.library_info_duration) to
                                formatDurationMs(song.durationMs),
                        )
                        add(
                            stringResource(R.string.library_info_format) to
                                "SMF ${song.format.smfType}",
                        )
                        add(
                            stringResource(R.string.library_info_tracks) to
                                song.trackCount.toString(),
                        )
                        add(
                            stringResource(R.string.library_info_timediv) to
                                song.timeDiv.toString(),
                        )
                        state.metadata.timeSignature?.let { (n, d) ->
                            add(
                                stringResource(R.string.library_info_time_signature) to
                                    "$n/$d",
                            )
                        }
                        state.metadata.keySignature?.let { (sf, major) ->
                            add(
                                stringResource(R.string.library_info_key_signature) to
                                    formatKeySignature(
                                        sf, major,
                                        stringResource(R.string.library_key_major),
                                        stringResource(R.string.library_key_minor),
                                    ),
                            )
                        }
                        add(
                            stringResource(R.string.library_info_size) to
                                formatBytes(song.sizeBytes),
                        )
                        add(
                            stringResource(R.string.library_info_play_count) to
                                song.playCount.toString(),
                        )
                        song.lastPlayedAt?.let { lastPlayed ->
                            add(
                                stringResource(R.string.library_info_last_played) to
                                    formatDate(lastPlayed),
                            )
                        }
                        add(
                            stringResource(R.string.library_info_added) to
                                formatDate(song.addedAt),
                        )
                        song.folderUri?.let { folder ->
                            add(
                                stringResource(R.string.library_info_folder) to
                                    folderDisplayName(folder),
                            )
                        }
                    }
                    infoRows.forEachIndexed { index, (label, value) ->
                        InfoRow(label = label, value = value)
                        if (index < infoRows.lastIndex) HorizontalDivider()
                    }
                }
            }

            state.metadata.copyright?.let { copyright ->
                DetailSection(title = stringResource(R.string.library_section_copyright)) {
                    Text(
                        text = copyright,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (state.tracks.isNotEmpty()) {
                DetailSection(title = stringResource(R.string.library_section_tracks)) {
                    state.tracks.forEach { track ->
                        TrackRow(track)
                    }
                }
            }

            if (state.metadata.lyricsLines.isNotEmpty()) {
                DetailSection(title = stringResource(R.string.library_section_lyrics)) {
                    Text(
                        text = state.metadata.lyricsLines.joinToString("\n"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.4f),
        )
    }
}

@Composable
private fun DetailSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun TrackRow(track: TrackInfo) {
    Column(modifier = Modifier.padding(vertical = 6.dp)) {
        Text(
            text = track.name
                ?: stringResource(R.string.library_track_default, track.index + 1),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val details = buildList {
            if (track.channelMask != 0) {
                add(
                    stringResource(
                        R.string.library_info_channels,
                        formatChannelMask(track.channelMask),
                    ),
                )
            }
            if (track.programNums.isNotEmpty()) {
                add(
                    stringResource(
                        R.string.library_info_programs,
                        track.programNums.sorted().joinToString(),
                    ),
                )
            }
        }
        if (details.isNotEmpty()) {
            Text(
                text = details.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SongDetailScreenPreview() {
    val song = Song(
        uri = "content://demo/song/1",
        title = "Canon in D",
        artist = "Pachelbel",
        album = "Classics",
        durationMs = 214_000,
        format = MidiFileFormat.FORMAT_1,
        trackCount = 4,
        timeDiv = 480,
        sizeBytes = 82_913,
        addedAt = 1_762_000_000_000L,
        playCount = 12,
        rating = 4,
        isFavorite = true,
    )
    MidiPigeonTheme {
        SongDetailScreenContent(
            state = SongDetailUiState(
                song = song,
                tracks = listOf(
                    TrackInfo(song.uri, 0, "Melody", channelMask = 1 + 2, programNums = setOf(40)),
                    TrackInfo(song.uri, 1, null, channelMask = 1 shl 9, programNums = setOf(0)),
                ),
                metadata = SongMetadata(
                    lyricsLines = listOf("第一行歌词", "第二行歌词"),
                    copyright = "© 2026 Demo",
                    timeSignature = 4 to 4,
                    keySignature = 2 to true,
                ),
            ),
            onBack = {},
            onPlay = {},
            onToggleFavorite = {},
            onSetRating = {},
        )
    }
}
