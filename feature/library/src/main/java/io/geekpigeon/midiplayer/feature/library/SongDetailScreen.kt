// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.geekpigeon.midiplayer.core.data.DisplayPrefs
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.model.MidiFileFormat
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.model.SongDisplayName
import io.geekpigeon.midiplayer.core.model.TrackInfo
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveEmptyState
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveGroupedRowSurface
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingIconButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingTonalButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveSectionHeader
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeAvatar
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeKind
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveStatTile
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveTonalBadge
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveHaptic
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveShapes
import io.geekpigeon.midiplayer.core.ui.theme.IconMotion
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonThemeDefaults
import io.geekpigeon.midiplayer.core.ui.theme.iconMotion
import io.geekpigeon.midiplayer.core.ui.theme.predictiveBack
import io.geekpigeon.midiplayer.core.ui.theme.rememberHaptics
import io.geekpigeon.midiplayer.core.ui.theme.rememberPredictiveBackProgress
import io.geekpigeon.midiplayer.core.ui.theme.statePulse
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * T2.3 metadata detail page: favorite toggle, 0–5 star rating, parsed MIDI
 * metadata (拍号/调号/版权/歌词), track list, queue & playlist actions (plan §7.3).
 */
@Composable
fun SongDetailScreen(
    songUri: String,
    onSongSelected: (String) -> Unit = {},
    onPlayNext: (String) -> Unit = {},
    onAddToQueue: (String) -> Unit = {},
    onBack: () -> Unit = {},
) {
    val context = LocalContext.current
    val repository = rememberRepository(context)
    val viewModel: SongDetailViewModel = viewModel(key = "songDetail:$songUri") {
        SongDetailViewModel(
            repository = repository,
            songUri = songUri,
            showFilenameFlow = DisplayPrefs.observeShowFilename(context.applicationContext),
        )
    }
    val state by viewModel.uiState.collectAsState()

    SongDetailScreenContent(
        state = state,
        onBack = onBack,
        onPlay = {
            viewModel.markPlayed()
            onSongSelected(songUri)
        },
        onPlayNext = { onPlayNext(songUri) },
        onAddToQueue = { onAddToQueue(songUri) },
        onAddToPlaylist = viewModel::addToPlaylist,
        onCreatePlaylistWithSong = viewModel::createPlaylistWithSong,
        onToggleFavorite = viewModel::toggleFavorite,
        onSetRating = viewModel::setRating,
    )
}

private fun formatDate(epochMs: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochMs))

@Composable
private fun rememberRepository(context: Context): LibraryRepository =
    remember { LibraryRepository.create(context.applicationContext) }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SongDetailScreenContent(
    state: SongDetailUiState,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit = {},
    onAddToQueue: () -> Unit = {},
    onAddToPlaylist: (Long) -> Unit = {},
    onCreatePlaylistWithSong: (String) -> Unit = {},
    onToggleFavorite: () -> Unit,
    onSetRating: (Int) -> Unit,
) {
    val song = state.song
    val context = LocalContext.current
    val haptic = rememberHaptics()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var favTrigger by remember { mutableIntStateOf(0) }
    var showPlaylistSheet by remember { mutableStateOf(false) }
    val backProgress = rememberPredictiveBackProgress(enabled = true, onBack = onBack)

    fun showToast(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .predictiveBack(backProgress.value),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = ExpressiveShapes.large,
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                )
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.library_detail_title),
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
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { padding ->
        if (song == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                ExpressiveEmptyState(
                    icon = Icons.Filled.MusicOff,
                    title = stringResource(R.string.library_song_missing),
                )
            }
            return@Scaffold
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Hero Identity Card (M3E Pattern 3: tonal container + shape seat + mono meta)
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = ExpressiveShapes.extraLarge,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        ExpressiveShapeAvatar(
                            shape = if (song.isFavorite) {
                                ExpressiveShapeKind.SoftBurst
                            } else {
                                ExpressiveShapeKind.Clover4
                            },
                            size = 68.dp,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "SMF ${song.format.smfType} · ${song.timeDiv} TPQ",
                                style = MidiPigeonThemeDefaults.expressiveType.eyebrow,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                            )
                            Text(
                                text = SongDisplayName.resolve(
                                    uri = song.uri,
                                    songTitle = song.title,
                                    showFilename = state.showFilename,
                                ),
                                style = MidiPigeonThemeDefaults.expressiveType.headlineSmallEmphasized,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(
                                    song.artist ?: stringResource(R.string.library_unknown_artist),
                                    song.album ?: stringResource(R.string.library_unknown_album),
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.84f),
                            )
                        }
                    }
                }

                // Primary Action Pair: full-width morphing Play pill + morphing Favorite toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ExpressiveMorphingButton(
                        onClick = {
                            haptic(ExpressiveHaptic.Start)
                            onPlay()
                        },
                        minHeight = 54.dp,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.library_detail_play),
                            style = MidiPigeonThemeDefaults.expressiveType.labelLargeEmphasized,
                        )
                    }
                    ExpressiveMorphingIconButton(
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            favTrigger++
                            onToggleFavorite()
                        },
                        selected = song.isFavorite,
                        size = 54.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        selectedContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        contentDescription = stringResource(
                            if (song.isFavorite) {
                                R.string.library_action_unfavorite
                            } else {
                                R.string.library_action_favorite
                            },
                        ),
                    ) {
                        Icon(
                            imageVector = if (song.isFavorite) {
                                Icons.Filled.Favorite
                            } else {
                                Icons.Filled.FavoriteBorder
                            },
                            contentDescription = null,
                            modifier = Modifier.iconMotion(favTrigger, IconMotion.Wiggle),
                        )
                    }
                }

                // Queue & playlist quick actions
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExpressiveMorphingTonalButton(
                        onClick = {
                            haptic(ExpressiveHaptic.Confirm)
                            onPlayNext()
                            showToast(context.getString(R.string.library_toast_play_next))
                        },
                        minHeight = 44.dp,
                    ) {
                        Icon(Icons.Filled.QueuePlayNext, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.library_action_play_next))
                    }
                    ExpressiveMorphingTonalButton(
                        onClick = {
                            haptic(ExpressiveHaptic.Confirm)
                            onAddToQueue()
                            showToast(context.getString(R.string.library_toast_added_queue))
                        },
                        minHeight = 44.dp,
                    ) {
                        Icon(Icons.Filled.AddToQueue, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.library_action_add_to_queue))
                    }
                    ExpressiveMorphingTonalButton(
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            showPlaylistSheet = true
                        },
                        minHeight = 44.dp,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.library_detail_add_to_playlist))
                    }
                }

                // Stat tiles row (时长 · 轨道 · 大小 · 拍号/调号)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExpressiveStatTile(
                        label = stringResource(R.string.library_info_duration),
                        value = formatDurationMs(song.durationMs),
                        modifier = Modifier.weight(1f),
                    )
                    ExpressiveStatTile(
                        label = stringResource(R.string.library_info_tracks),
                        value = song.trackCount.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    ExpressiveStatTile(
                        label = stringResource(R.string.library_info_size),
                        value = formatBytes(song.sizeBytes),
                        modifier = Modifier.weight(1f),
                    )
                }

                // Expressive Rating Card (0–5 stars + SoftBurst score badge)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = ExpressiveShapes.extraLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .statePulse(song.rating),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.library_detail_rating),
                                    style = MidiPigeonThemeDefaults.expressiveType.titleSmallEmphasized,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                if (song.rating > 0) {
                                    ExpressiveShapeAvatar(
                                        shape = ExpressiveShapeKind.SoftBurst,
                                        size = 34.dp,
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ) {
                                        Text(
                                            text = song.rating.toString(),
                                            style = MidiPigeonThemeDefaults.expressiveType.labelMediumEmphasized,
                                        )
                                    }
                                }
                            }
                            if (song.rating > 0) {
                                TextButton(
                                    onClick = {
                                        haptic(ExpressiveHaptic.Tap)
                                        onSetRating(0)
                                    },
                                ) {
                                    Text(stringResource(R.string.library_detail_rating_clear))
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            repeat(5) { index ->
                                val filled = index < song.rating
                                val starValue = index + 1
                                IconButton(
                                    onClick = {
                                        haptic(ExpressiveHaptic.Tick)
                                        onSetRating(starValue)
                                    },
                                ) {
                                    Icon(
                                        imageVector = if (filled) {
                                            Icons.Filled.Star
                                        } else {
                                            Icons.Filled.StarBorder
                                        },
                                        contentDescription = stringResource(
                                            R.string.library_detail_rating_star,
                                            starValue,
                                        ),
                                        tint = if (filled) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Grouped info rows (NO OutlinedCard, NO HorizontalDivider!)
                val infoRows = buildList {
                    add(stringResource(R.string.library_info_format) to "SMF ${song.format.smfType}")
                    add(stringResource(R.string.library_info_timediv) to "${song.timeDiv} TPQ")
                    state.metadata.timeSignature?.let { (n, d) ->
                        add(stringResource(R.string.library_info_time_signature) to "$n/$d")
                    }
                    state.metadata.keySignature?.let { (sf, major) ->
                        add(
                            stringResource(R.string.library_info_key_signature) to formatKeySignature(
                                sf,
                                major,
                                stringResource(R.string.library_key_major),
                                stringResource(R.string.library_key_minor),
                            ),
                        )
                    }
                    add(stringResource(R.string.library_info_play_count) to song.playCount.toString())
                    song.lastPlayedAt?.let { lastPlayed ->
                        add(stringResource(R.string.library_info_last_played) to formatDate(lastPlayed))
                    }
                    add(stringResource(R.string.library_info_added) to formatDate(song.addedAt))
                    song.folderUri?.let { folder ->
                        add(stringResource(R.string.library_info_folder) to folderDisplayName(folder))
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExpressiveSectionHeader(title = stringResource(R.string.library_detail_section_info))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        infoRows.forEachIndexed { index, (label, value) ->
                            ExpressiveGroupedRowSurface(
                                index = index,
                                count = infoRows.size,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = value,
                                        style = MidiPigeonThemeDefaults.expressiveType.dataMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1.4f),
                                    )
                                }
                            }
                        }
                    }
                }

                state.metadata.copyright?.let { copyright ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExpressiveSectionHeader(title = stringResource(R.string.library_section_copyright))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = ExpressiveShapes.extraLarge,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = copyright,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }

                if (state.tracks.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExpressiveSectionHeader(title = stringResource(R.string.library_section_tracks))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            state.tracks.forEachIndexed { index, track ->
                                ExpressiveGroupedRowSurface(
                                    index = index,
                                    count = state.tracks.size,
                                ) {
                                    TrackRow(track = track)
                                }
                            }
                        }
                    }
                }

                if (state.metadata.lyricsLines.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExpressiveSectionHeader(title = stringResource(R.string.library_section_lyrics))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = ExpressiveShapes.extraLarge,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = state.metadata.lyricsLines.joinToString("\n"),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showPlaylistSheet) {
        AddToPlaylistBottomSheet(
            playlists = state.playlists,
            onPickPlaylist = { playlist ->
                onAddToPlaylist(playlist.id)
                showPlaylistSheet = false
                showToast(context.getString(R.string.library_toast_added_playlist, playlist.name))
            },
            onCreateNewPlaylist = { name ->
                onCreatePlaylistWithSong(name)
                showPlaylistSheet = false
                showToast(context.getString(R.string.library_toast_created_playlist, name))
            },
            onDismiss = { showPlaylistSheet = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrackRow(track: TrackInfo) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExpressiveShapeAvatar(
            shape = ExpressiveShapeKind.Gem,
            size = 38.dp,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.primary,
        ) {
            Text(
                text = (track.index + 1).toString(),
                style = MidiPigeonThemeDefaults.expressiveType.labelMediumEmphasized,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = track.name
                    ?: stringResource(R.string.library_track_default, track.index + 1),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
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
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    details.forEach { badge ->
                        ExpressiveTonalBadge(
                            text = badge,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SongDetailScreenLightPreview() {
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
    MidiPigeonTheme(darkTheme = false, dynamicColor = false) {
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

@Preview(showBackground = true)
@Composable
private fun SongDetailScreenDarkPreview() {
    val song = Song(
        uri = "content://demo/song/1",
        title = "Moonlight Sonata",
        artist = "Beethoven",
        album = "Piano Sonatas",
        durationMs = 318_000,
        format = MidiFileFormat.FORMAT_1,
        trackCount = 2,
        timeDiv = 480,
        sizeBytes = 41_200,
        addedAt = 1_762_000_000_000L,
        playCount = 5,
        rating = 5,
        isFavorite = false,
    )
    MidiPigeonTheme(darkTheme = true, dynamicColor = false) {
        SongDetailScreenContent(
            state = SongDetailUiState(
                song = song,
                tracks = listOf(
                    TrackInfo(song.uri, 0, "Right Hand", channelMask = 1, programNums = setOf(0)),
                    TrackInfo(song.uri, 1, "Left Hand", channelMask = 2, programNums = setOf(0)),
                ),
                metadata = SongMetadata(
                    timeSignature = 4 to 4,
                    keySignature = 4 to false,
                ),
            ),
            onBack = {},
            onPlay = {},
            onToggleFavorite = {},
            onSetRating = {},
        )
    }
}
