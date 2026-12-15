// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.data.saf.SafTreePermission
import io.geekpigeon.midiplayer.core.model.Playlist
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveEmptyState
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveTonalBadge
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveHaptic
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveShapes
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonThemeDefaults
import io.geekpigeon.midiplayer.core.ui.theme.rememberHaptics
import kotlinx.coroutines.launch

/** Which collection a [LibraryGroupScreen] shows. */
enum class LibraryGroupKind { ALBUM, ARTIST, FOLDER, FAVORITES, RECENT }

/**
 * Dedicated page for one album / artist / folder, or the 收藏 / 最近播放 collections
 * (replaces the former inline accordions and filter chips).
 *
 * @param key album or artist name, or folder URI; ignored for [LibraryGroupKind.FAVORITES] and
 *   [LibraryGroupKind.RECENT] (callers pass "_").
 * @param contentPadding extra padding (e.g. a mini player) applied to the bottom of the list.
 */
@Composable
fun LibraryGroupScreen(
    kind: LibraryGroupKind,
    key: String,
    onBack: () -> Unit,
    onPlayQueue: (uris: List<String>, startIndex: Int, shuffle: Boolean) -> Unit,
    onPlayNext: (String) -> Unit,
    onAddToQueue: (String) -> Unit,
    onSongDetail: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val repository = remember { LibraryRepository.create(context.applicationContext) }
    val saf = remember { SafTreePermission(context.applicationContext) }
    val uiPrefs = remember { UiPrefs(context.applicationContext) }
    val viewModel: LibraryViewModel = viewModel(key = "library_group:${kind.name}:$key") {
        LibraryViewModel(repository, saf, uiPrefs)
    }
    val state by viewModel.uiState.collectAsState()
    val showFilename by viewModel.showFilename.collectAsState()

    val songs = remember(state.songs, state.favorites, state.recent, kind, key) {
        when (kind) {
            LibraryGroupKind.ALBUM -> state.songs.filter { it.album == key }
            LibraryGroupKind.ARTIST -> state.songs.filter { it.artist == key }
            LibraryGroupKind.FOLDER -> state.songs.filter { it.folderUri == key }
            LibraryGroupKind.FAVORITES -> state.favorites
            LibraryGroupKind.RECENT -> state.recent
        }
    }
    val title = when (kind) {
        LibraryGroupKind.ALBUM, LibraryGroupKind.ARTIST -> key
        LibraryGroupKind.FOLDER -> folderDisplayName(key)
        LibraryGroupKind.FAVORITES -> stringResource(R.string.library_quick_favorites)
        LibraryGroupKind.RECENT -> stringResource(R.string.library_quick_recent)
    }

    LibraryGroupScreenContent(
        kind = kind,
        title = title,
        songs = songs,
        isLoaded = state.isLoaded,
        playlists = state.playlists,
        showFilename = showFilename,
        onBack = onBack,
        onPlayQueue = { uris, startIndex, shuffle ->
            if (uris.isEmpty()) return@LibraryGroupScreenContent
            if (startIndex in uris.indices) {
                viewModel.markPlayedUri(uris[startIndex])
            }
            onPlayQueue(uris, startIndex, shuffle)
        },
        onSongDetailClick = { song -> onSongDetail(song.uri) },
        onToggleFavorite = viewModel::toggleFavorite,
        onPlayNext = onPlayNext,
        onAddToQueue = onAddToQueue,
        onSetFavorite = viewModel::setFavorite,
        onAddSongsToPlaylist = viewModel::addSongsToPlaylist,
        onCreatePlaylist = viewModel::createPlaylist,
        contentPadding = contentPadding,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryGroupScreenContent(
    kind: LibraryGroupKind,
    title: String,
    songs: List<Song>,
    isLoaded: Boolean,
    playlists: List<Playlist>,
    showFilename: Boolean,
    onBack: () -> Unit,
    onPlayQueue: (uris: List<String>, startIndex: Int, shuffle: Boolean) -> Unit,
    onSongDetailClick: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onPlayNext: (String) -> Unit = {},
    onAddToQueue: (String) -> Unit = {},
    onSetFavorite: (uris: List<String>, favorite: Boolean) -> Unit = { _, _ -> },
    onAddSongsToPlaylist: (playlistId: Long, uris: List<String>) -> Unit = { _, _ -> },
    onCreatePlaylist: (name: String, initialUris: List<String>) -> Unit = { _, _ -> },
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val selection = rememberSongSelection()
    var playlistTargetUris by remember { mutableStateOf<List<String>?>(null) }
    var overflowOpen by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val haptic = rememberHaptics()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val bottomInset = contentPadding.calculateBottomPadding()
    val uris = remember(songs) { songs.map { it.uri } }

    BackHandler(enabled = selection.active) { selection.exit() }

    fun showToast(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { LibrarySnackbarHost(snackbarHostState, bottomInset) },
        topBar = {
            if (selection.active) {
                val selectedSongs = songs.filter { selection.isSelected(it.uri) }
                val allFavorite = selectedSongs.isNotEmpty() && selectedSongs.all { it.isFavorite }
                LibrarySelectionTopBar(
                    count = selection.count,
                    allFavorite = allFavorite,
                    onClose = selection::exit,
                    onSelectAll = {
                        haptic(ExpressiveHaptic.Tick)
                        selection.selectAll(uris)
                    },
                    onAddToQueue = {
                        val batch = selection.ordered(songs)
                        if (batch.isNotEmpty()) {
                            haptic(ExpressiveHaptic.Confirm)
                            batch.forEach(onAddToQueue)
                            selection.exit()
                            showToast(context.getString(R.string.library_toast_added_queue_batch, batch.size))
                        }
                    },
                    onAddToPlaylist = {
                        val batch = selection.ordered(songs)
                        if (batch.isNotEmpty()) playlistTargetUris = batch
                    },
                    onToggleFavorite = {
                        val batch = selection.ordered(songs)
                        if (batch.isNotEmpty()) {
                            haptic(ExpressiveHaptic.Confirm)
                            onSetFavorite(batch, !allFavorite)
                            selection.exit()
                            showToast(
                                context.getString(
                                    if (allFavorite) {
                                        R.string.library_toast_unfavorited_batch
                                    } else {
                                        R.string.library_toast_favorited_batch
                                    },
                                    batch.size,
                                ),
                            )
                        }
                    },
                )
            } else {
                LargeTopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.library_back),
                            )
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = title,
                                style = MidiPigeonThemeDefaults.expressiveType.headlineLargeEmphasized,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (songs.isNotEmpty()) {
                                ExpressiveTonalBadge(
                                    text = stringResource(R.string.library_count_subtitle, songs.size),
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    },
                    actions = {
                        if (songs.isNotEmpty()) {
                            Box {
                                IconButton(onClick = { overflowOpen = true }) {
                                    Icon(
                                        imageVector = Icons.Filled.MoreVert,
                                        contentDescription = stringResource(R.string.library_action_more),
                                    )
                                }
                                DropdownMenu(
                                    expanded = overflowOpen,
                                    onDismissRequest = { overflowOpen = false },
                                    shape = ExpressiveShapes.large,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    // Non-gesture entry into multi-select (alternative to long-press).
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Filled.Checklist, contentDescription = null) },
                                        text = { Text(stringResource(R.string.library_select_songs)) },
                                        onClick = {
                                            overflowOpen = false
                                            selection.enter()
                                        },
                                    )
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when {
                !isLoaded -> LibraryLoading(bottomInset)

                songs.isEmpty() -> CenteredEmptyState(bottomInset) {
                    when (kind) {
                        LibraryGroupKind.FAVORITES -> ExpressiveEmptyState(
                            icon = Icons.Filled.FavoriteBorder,
                            title = stringResource(R.string.library_empty_favorites),
                            supportingText = stringResource(R.string.library_empty_favorites_hint),
                        )
                        LibraryGroupKind.RECENT -> ExpressiveEmptyState(
                            icon = Icons.Filled.History,
                            title = stringResource(R.string.library_empty_recent),
                            supportingText = stringResource(R.string.library_empty_recent_hint),
                        )
                        else -> ExpressiveEmptyState(
                            icon = Icons.Filled.LibraryMusic,
                            title = stringResource(R.string.library_group_empty),
                            supportingText = stringResource(R.string.library_group_empty_hint),
                        )
                    }
                }

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 24.dp + bottomInset,
                    ),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (!selection.active) {
                        item(key = "play_all_bar") {
                            PlayAllActionRow(
                                onPlayAll = { onPlayQueue(uris, 0, false) },
                                onShuffleAll = { onPlayQueue(uris, -1, true) },
                                modifier = Modifier.padding(bottom = 10.dp),
                            )
                        }
                    }
                    songRows(
                        songs = songs,
                        showFilename = showFilename,
                        selection = selection,
                        onPlay = { index -> onPlayQueue(uris, index, false) },
                        onPlayNext = { song ->
                            haptic(ExpressiveHaptic.Confirm)
                            onPlayNext(song.uri)
                            showToast(context.getString(R.string.library_toast_play_next))
                        },
                        onAddToQueue = { song ->
                            haptic(ExpressiveHaptic.Confirm)
                            onAddToQueue(song.uri)
                            showToast(context.getString(R.string.library_toast_added_queue))
                        },
                        onAddToPlaylist = { playlistTargetUris = listOf(it.uri) },
                        onDetail = onSongDetailClick,
                        onToggleFavorite = onToggleFavorite,
                        onEnterSelection = { song ->
                            haptic(ExpressiveHaptic.LongPress)
                            selection.enter(song.uri)
                        },
                    )
                }
            }
        }
    }

    playlistTargetUris?.let { target ->
        LibraryPlaylistSheet(
            uris = target,
            playlists = playlists,
            onAddSongsToPlaylist = onAddSongsToPlaylist,
            onCreatePlaylist = onCreatePlaylist,
            onFinished = { message ->
                playlistTargetUris = null
                selection.exit()
                showToast(message)
            },
            onDismiss = { playlistTargetUris = null },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LibraryGroupAlbumPreview() {
    val songs = listOf(
        previewSong(1, "Canon in D", album = "Classics", artist = "Pachelbel"),
        previewSong(2, "Turkish March", album = "Classics", artist = "Mozart"),
    )
    MidiPigeonTheme(darkTheme = false, dynamicColor = false) {
        LibraryGroupScreenContent(
            kind = LibraryGroupKind.ALBUM,
            title = "Classics",
            songs = songs,
            isLoaded = true,
            playlists = emptyList(),
            showFilename = false,
            onBack = {},
            onPlayQueue = { _, _, _ -> },
            onSongDetailClick = {},
            onToggleFavorite = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LibraryGroupFavoritesEmptyDarkPreview() {
    MidiPigeonTheme(darkTheme = true, dynamicColor = false) {
        LibraryGroupScreenContent(
            kind = LibraryGroupKind.FAVORITES,
            title = "收藏",
            songs = emptyList(),
            isLoaded = true,
            playlists = emptyList(),
            showFilename = false,
            onBack = {},
            onPlayQueue = { _, _, _ -> },
            onSongDetailClick = {},
            onToggleFavorite = {},
        )
    }
}
