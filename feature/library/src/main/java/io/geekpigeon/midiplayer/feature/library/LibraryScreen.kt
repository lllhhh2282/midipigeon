// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.data.saf.SafTreePermission
import io.geekpigeon.midiplayer.core.model.MidiFileFormat
import io.geekpigeon.midiplayer.core.model.Playlist
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveConnectedButtonGroup
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveEmptyState
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveGroupedRowSurface
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveLoadingIndicator
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingIconButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingTonalButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveSectionHeader
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeAvatar
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeKind
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveTonalBadge
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveWavyProgressIndicator
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveHaptic
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveShapes
import io.geekpigeon.midiplayer.core.ui.theme.IconMotion
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonThemeDefaults
import io.geekpigeon.midiplayer.core.ui.theme.iconMotion
import io.geekpigeon.midiplayer.core.ui.theme.rememberHaptics
import kotlinx.coroutines.launch

private const val LIBRARY_UI_PREFS = "library_ui"
private const val KEY_SONG_SORT = "song_sort"

/**
 * Library home (plan 三.3): pill search across title / artist / album / file name, 歌曲 · 专辑 ·
 * 艺术家 · 文件夹 segments, 收藏 / 最近播放 quick-access cards, a persisted sort menu, group rows that
 * open dedicated [LibraryGroupScreen] pages, and long-press multi-select with batch queue /
 * playlist / favorite actions. Playlists live in their own tab; file-name display lives in Settings
 * (this page only respects it).
 */
@Composable
fun LibraryScreen(
    onSongSelected: (String) -> Unit = {},
    onPlayQueue: ((uris: List<String>, startIndex: Int, shuffle: Boolean) -> Unit)? = null,
    onPlayNext: (String) -> Unit = {},
    onAddToQueue: (String) -> Unit = {},
    onSongDetail: (String) -> Unit = {},
    onOpenGroup: (kind: LibraryGroupKind, key: String) -> Unit = { _, _ -> },
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val repository = remember { LibraryRepository.create(context.applicationContext) }
    val saf = remember { SafTreePermission(context.applicationContext) }
    val uiPrefs = remember { UiPrefs(context.applicationContext) }
    val viewModel: LibraryViewModel = viewModel(key = "library") {
        LibraryViewModel(repository, saf, uiPrefs)
    }
    val state by viewModel.uiState.collectAsState()
    val showFilename by viewModel.showFilename.collectAsState()

    val sortPrefs = remember {
        context.applicationContext.getSharedPreferences(LIBRARY_UI_PREFS, Context.MODE_PRIVATE)
    }
    var sortOrder by remember {
        mutableStateOf(LibrarySortOrder.fromName(sortPrefs.getString(KEY_SONG_SORT, null)))
    }

    val treePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        result.data?.data?.let(viewModel::grantTree)
    }

    LibraryScreenContent(
        state = state,
        onGrantTreeClick = { treePicker.launch(saf.treePickerIntent()) },
        onSyncClick = viewModel::syncLibrary,
        onPlayQueue = { uris, startIndex, shuffle ->
            if (uris.isEmpty()) return@LibraryScreenContent
            if (startIndex in uris.indices) {
                viewModel.markPlayedUri(uris[startIndex])
            }
            if (onPlayQueue != null) {
                onPlayQueue(uris, startIndex, shuffle)
            } else {
                onSongSelected(uris[startIndex.coerceIn(0, uris.lastIndex)])
            }
        },
        onSongDetailClick = { song -> onSongDetail(song.uri) },
        onToggleFavorite = viewModel::toggleFavorite,
        showFilename = showFilename,
        sortOrder = sortOrder,
        onSortOrderChange = { order ->
            sortOrder = order
            sortPrefs.edit().putString(KEY_SONG_SORT, order.name).apply()
        },
        onPlayNext = onPlayNext,
        onAddToQueue = onAddToQueue,
        onSetFavorite = viewModel::setFavorite,
        onAddSongsToPlaylist = viewModel::addSongsToPlaylist,
        onCreatePlaylist = viewModel::createPlaylist,
        onOpenGroup = onOpenGroup,
        contentPadding = contentPadding,
    )
}

private data class LibraryTabSpec(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val groupShape: ExpressiveShapeKind,
    /** Null for the flat 歌曲 view. */
    val groupKind: LibraryGroupKind?,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryScreenContent(
    state: LibraryUiState,
    onGrantTreeClick: () -> Unit,
    onSyncClick: () -> Unit,
    onPlayQueue: (uris: List<String>, startIndex: Int, shuffle: Boolean) -> Unit,
    onSongDetailClick: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    showFilename: Boolean = false,
    sortOrder: LibrarySortOrder = LibrarySortOrder.TITLE,
    onSortOrderChange: (LibrarySortOrder) -> Unit = {},
    onPlayNext: (String) -> Unit = {},
    onAddToQueue: (String) -> Unit = {},
    onSetFavorite: (uris: List<String>, favorite: Boolean) -> Unit = { _, _ -> },
    onAddSongsToPlaylist: (playlistId: Long, uris: List<String>) -> Unit = { _, _ -> },
    onCreatePlaylist: (name: String, initialUris: List<String>) -> Unit = { _, _ -> },
    onOpenGroup: (kind: LibraryGroupKind, key: String) -> Unit = { _, _ -> },
    contentPadding: PaddingValues = PaddingValues(0.dp),
    initialQuery: String = "",
) {
    val tabs = remember {
        listOf(
            LibraryTabSpec(R.string.library_tab_songs, Icons.Filled.MusicNote, ExpressiveShapeKind.Clover4, null),
            LibraryTabSpec(R.string.library_tab_albums, Icons.Filled.Album, ExpressiveShapeKind.Cookie6, LibraryGroupKind.ALBUM),
            LibraryTabSpec(R.string.library_tab_artists, Icons.Filled.Person, ExpressiveShapeKind.Pebble, LibraryGroupKind.ARTIST),
            LibraryTabSpec(R.string.library_tab_folders, Icons.Filled.Folder, ExpressiveShapeKind.Arch, LibraryGroupKind.FOLDER),
        )
    }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    val selection = rememberSongSelection()
    var syncSpinTrigger by remember { mutableIntStateOf(0) }
    var playlistTargetUris by remember { mutableStateOf<List<String>?>(null) }
    var overflowOpen by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val haptic = rememberHaptics()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val bottomInset = contentPadding.calculateBottomPadding()

    val searching = query.isNotBlank()
    val sortedSongs = remember(state.songs, sortOrder, showFilename) {
        state.songs.sortedFor(sortOrder, showFilename)
    }
    val searchResults = remember(sortedSongs, query) {
        if (query.isNotBlank()) sortedSongs.filterByQuery(query) else emptyList()
    }
    // The flat song list currently on screen — the only place multi-select applies.
    val visibleSongs = if (searching) searchResults else sortedSongs
    val songListVisible = state.hasGrantedTree && (searching || selectedTab == 0)

    LaunchedEffect(songListVisible) {
        if (!songListVisible) selection.exit()
    }

    // Back: leave selection first, then clear the search query, then let navigation handle it.
    BackHandler(enabled = state.hasGrantedTree && (selection.active || query.isNotEmpty())) {
        if (selection.active) {
            selection.exit()
        } else {
            query = ""
            focusManager.clearFocus()
        }
    }

    fun showToast(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    val handlePlayNext: (Song) -> Unit = { song ->
        haptic(ExpressiveHaptic.Confirm)
        onPlayNext(song.uri)
        showToast(context.getString(R.string.library_toast_play_next))
    }
    val handleAddToQueue: (Song) -> Unit = { song ->
        haptic(ExpressiveHaptic.Confirm)
        onAddToQueue(song.uri)
        showToast(context.getString(R.string.library_toast_added_queue))
    }
    val handleEnterSelection: (Song) -> Unit = { song ->
        haptic(ExpressiveHaptic.LongPress)
        focusManager.clearFocus()
        selection.enter(song.uri)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { LibrarySnackbarHost(snackbarHostState, bottomInset) },
        topBar = {
            if (selection.active) {
                val selectedSongs = state.songs.filter { selection.isSelected(it.uri) }
                val allFavorite = selectedSongs.isNotEmpty() && selectedSongs.all { it.isFavorite }
                LibrarySelectionTopBar(
                    count = selection.count,
                    allFavorite = allFavorite,
                    onClose = selection::exit,
                    onSelectAll = {
                        haptic(ExpressiveHaptic.Tick)
                        selection.selectAll(visibleSongs.map { it.uri })
                    },
                    onAddToQueue = {
                        val uris = selection.ordered(visibleSongs)
                        if (uris.isNotEmpty()) {
                            haptic(ExpressiveHaptic.Confirm)
                            uris.forEach(onAddToQueue)
                            selection.exit()
                            showToast(context.getString(R.string.library_toast_added_queue_batch, uris.size))
                        }
                    },
                    onAddToPlaylist = {
                        val uris = selection.ordered(visibleSongs)
                        if (uris.isNotEmpty()) playlistTargetUris = uris
                    },
                    onToggleFavorite = {
                        val uris = selection.ordered(visibleSongs)
                        if (uris.isNotEmpty()) {
                            haptic(ExpressiveHaptic.Confirm)
                            onSetFavorite(uris, !allFavorite)
                            selection.exit()
                            showToast(
                                context.getString(
                                    if (allFavorite) {
                                        R.string.library_toast_unfavorited_batch
                                    } else {
                                        R.string.library_toast_favorited_batch
                                    },
                                    uris.size,
                                ),
                            )
                        }
                    },
                )
            } else {
                LargeTopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.library_title),
                                style = MidiPigeonThemeDefaults.expressiveType.headlineLargeEmphasized,
                            )
                            if (state.hasGrantedTree && state.songs.isNotEmpty()) {
                                ExpressiveTonalBadge(
                                    text = stringResource(R.string.library_count_subtitle, state.songs.size),
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    },
                    actions = {
                        Row(
                            modifier = Modifier.padding(end = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (state.hasGrantedTree) {
                                ExpressiveMorphingIconButton(
                                    onClick = {
                                        haptic(ExpressiveHaptic.Tap)
                                        syncSpinTrigger++
                                        onSyncClick()
                                    },
                                    enabled = !state.isScanning,
                                    contentDescription = stringResource(R.string.library_sync),
                                    size = 44.dp,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Sync,
                                        contentDescription = null,
                                        modifier = Modifier.iconMotion(syncSpinTrigger, IconMotion.Spin),
                                    )
                                }
                            }
                            Box {
                                ExpressiveMorphingIconButton(
                                    onClick = {
                                        haptic(ExpressiveHaptic.Tap)
                                        overflowOpen = true
                                    },
                                    contentDescription = stringResource(R.string.library_action_more),
                                    size = 44.dp,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = null)
                                }
                                DropdownMenu(
                                    expanded = overflowOpen,
                                    onDismissRequest = { overflowOpen = false },
                                    shape = ExpressiveShapes.large,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                                        text = { Text(stringResource(R.string.library_grant)) },
                                        onClick = {
                                            overflowOpen = false
                                            onGrantTreeClick()
                                        },
                                    )
                                    if (songListVisible && visibleSongs.isNotEmpty()) {
                                        // Non-gesture entry into multi-select (alternative to long-press).
                                        DropdownMenuItem(
                                            leadingIcon = { Icon(Icons.Filled.Checklist, contentDescription = null) },
                                            text = { Text(stringResource(R.string.library_select_songs)) },
                                            onClick = {
                                                overflowOpen = false
                                                focusManager.clearFocus()
                                                selection.enter()
                                            },
                                        )
                                    }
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
        if (!state.hasGrantedTree) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(bottom = bottomInset),
                contentAlignment = Alignment.Center,
            ) {
                ExpressiveEmptyState(
                    icon = Icons.Filled.FolderOpen,
                    title = stringResource(R.string.library_grant_title),
                    supportingText = stringResource(R.string.library_grant_body),
                    heroShape = ExpressiveShapeKind.Clover4,
                    actionLabel = stringResource(R.string.library_grant_button),
                    onAction = onGrantTreeClick,
                )
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            LibrarySearchField(
                query = query,
                onQueryChange = { query = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )

            // While searching the results span the whole library, so the segments are hidden
            // rather than showing a selected segment that does not match the content.
            if (!searching) {
                ExpressiveConnectedButtonGroup(
                    options = tabs.map { stringResource(it.labelRes) },
                    selectedIndex = selectedTab,
                    onSelect = { index -> selectedTab = index },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (state.isScanning) {
                ScanProgressBanner(found = state.scanFound)
            }
            state.lastSync?.let { stats -> SyncSummaryBanner(stats) }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val listPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = 24.dp + bottomInset,
                )
                when {
                    !state.isLoaded -> LibraryLoading(bottomInset)

                    searching -> if (searchResults.isEmpty()) {
                        CenteredEmptyState(bottomInset) {
                            ExpressiveEmptyState(
                                icon = Icons.Filled.SearchOff,
                                title = stringResource(R.string.library_search_empty_title),
                                supportingText = stringResource(R.string.library_search_empty_body),
                                actionLabel = stringResource(R.string.library_search_clear),
                                onAction = {
                                    query = ""
                                    focusManager.clearFocus()
                                },
                            )
                        }
                    } else {
                        val resultUris = remember(searchResults) { searchResults.map { it.uri } }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = listPadding,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            item(key = "search_header") {
                                SongListHeader(
                                    title = stringResource(R.string.library_search_results, searchResults.size),
                                    sortOrder = sortOrder,
                                    onSortOrderChange = onSortOrderChange,
                                    modifier = Modifier
                                        .padding(bottom = 6.dp)
                                        .semantics { liveRegion = LiveRegionMode.Polite },
                                )
                            }
                            songRows(
                                songs = searchResults,
                                showFilename = showFilename,
                                selection = selection,
                                onPlay = { index -> onPlayQueue(resultUris, index, false) },
                                onPlayNext = handlePlayNext,
                                onAddToQueue = handleAddToQueue,
                                onAddToPlaylist = { playlistTargetUris = listOf(it.uri) },
                                onDetail = onSongDetailClick,
                                onToggleFavorite = onToggleFavorite,
                                onEnterSelection = handleEnterSelection,
                            )
                        }
                    }

                    selectedTab == 0 -> if (sortedSongs.isEmpty()) {
                        CenteredEmptyState(bottomInset) {
                            ExpressiveEmptyState(
                                icon = Icons.Filled.LibraryMusic,
                                title = stringResource(R.string.library_empty),
                                actionLabel = if (state.isScanning) null else stringResource(R.string.library_sync),
                                onAction = onSyncClick,
                            )
                        }
                    } else {
                        val uris = remember(sortedSongs) { sortedSongs.map { it.uri } }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = listPadding,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (!selection.active) {
                                item(key = "quick_access") {
                                    QuickAccessRow(
                                        favoriteCount = state.favorites.size,
                                        recentCount = state.recent.size,
                                        onOpenFavorites = { onOpenGroup(LibraryGroupKind.FAVORITES, "_") },
                                        onOpenRecent = { onOpenGroup(LibraryGroupKind.RECENT, "_") },
                                        modifier = Modifier.padding(bottom = 12.dp),
                                    )
                                }
                            }
                            item(key = "songs_header") {
                                SongListHeader(
                                    title = stringResource(R.string.library_all_songs),
                                    sortOrder = sortOrder,
                                    onSortOrderChange = onSortOrderChange,
                                    modifier = Modifier.padding(bottom = 6.dp),
                                )
                            }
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
                                songs = sortedSongs,
                                showFilename = showFilename,
                                selection = selection,
                                onPlay = { index -> onPlayQueue(uris, index, false) },
                                onPlayNext = handlePlayNext,
                                onAddToQueue = handleAddToQueue,
                                onAddToPlaylist = { playlistTargetUris = listOf(it.uri) },
                                onDetail = onSongDetailClick,
                                onToggleFavorite = onToggleFavorite,
                                onEnterSelection = handleEnterSelection,
                            )
                        }
                    }

                    else -> {
                        val spec = tabs[selectedTab]
                        val kind = spec.groupKind ?: LibraryGroupKind.ALBUM
                        GroupList(
                            groups = when (kind) {
                                LibraryGroupKind.ALBUM -> state.albums
                                LibraryGroupKind.ARTIST -> state.artists
                                else -> state.folders
                            },
                            kind = kind,
                            groupIcon = spec.icon,
                            groupShape = spec.groupShape,
                            contentPadding = listPadding,
                            bottomInset = bottomInset,
                            onOpen = { key ->
                                haptic(ExpressiveHaptic.Tap)
                                onOpenGroup(kind, key)
                            },
                        )
                    }
                }
            }
        }
    }

    playlistTargetUris?.let { uris ->
        LibraryPlaylistSheet(
            uris = uris,
            playlists = state.playlists,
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

// ---------------------------------------------------------------------------------------------
// Library-only building blocks
// ---------------------------------------------------------------------------------------------

/** Full-width pill search field (surfaceContainerHigh) with clear button and IME search action. */
@Composable
private fun LibrarySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = rememberHaptics()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = {
            Text(
                text = stringResource(R.string.library_search_placeholder),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(
                    onClick = {
                        haptic(ExpressiveHaptic.Tap)
                        onQueryChange("")
                    },
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.library_search_clear),
                    )
                }
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = {
                keyboard?.hide()
                focusManager.clearFocus()
            },
        ),
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            disabledContainerColor = container,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            focusedLeadingIconColor = MaterialTheme.colorScheme.onSurface,
            unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    )
}

/** Two tonal quick-access cards (收藏 / 最近播放) that open their group pages. */
@Composable
private fun QuickAccessRow(
    favoriteCount: Int,
    recentCount: Int,
    onOpenFavorites: () -> Unit,
    onOpenRecent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QuickAccessCard(
            icon = Icons.Filled.Favorite,
            title = stringResource(R.string.library_quick_favorites),
            count = favoriteCount,
            shape = ExpressiveShapeKind.SoftBurst,
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            onClick = onOpenFavorites,
            modifier = Modifier.weight(1f),
        )
        QuickAccessCard(
            icon = Icons.Filled.History,
            title = stringResource(R.string.library_quick_recent),
            count = recentCount,
            shape = ExpressiveShapeKind.Sunny,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            onClick = onOpenRecent,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QuickAccessCard(
    icon: ImageVector,
    title: String,
    count: Int,
    shape: ExpressiveShapeKind,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = rememberHaptics()
    Surface(
        onClick = {
            haptic(ExpressiveHaptic.Tap)
            onClick()
        },
        modifier = modifier,
        shape = ExpressiveShapes.largeIncreased,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveShapeAvatar(
                shape = shape,
                size = 40.dp,
                containerColor = contentColor,
                contentColor = containerColor,
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MidiPigeonThemeDefaults.expressiveType.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.library_song_count, count),
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.78f),
                    maxLines = 1,
                )
            }
        }
    }
}

/** Section header with the sort menu as trailing action. */
@Composable
private fun SongListHeader(
    title: String,
    sortOrder: LibrarySortOrder,
    onSortOrderChange: (LibrarySortOrder) -> Unit,
    modifier: Modifier = Modifier,
) {
    ExpressiveSectionHeader(
        title = title,
        modifier = modifier,
        trailing = { SortMenuButton(sortOrder = sortOrder, onSortOrderChange = onSortOrderChange) },
    )
}

@Composable
private fun SortMenuButton(
    sortOrder: LibrarySortOrder,
    onSortOrderChange: (LibrarySortOrder) -> Unit,
) {
    val haptic = rememberHaptics()
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Sort,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.library_sort_button, stringResource(sortOrder.labelRes)),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = ExpressiveShapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            LibrarySortOrder.entries.forEach { option ->
                val isCurrent = option == sortOrder
                DropdownMenuItem(
                    text = { Text(stringResource(option.labelRes)) },
                    trailingIcon = if (isCurrent) {
                        { Icon(Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        if (!isCurrent) {
                            haptic(ExpressiveHaptic.Tick)
                            onSortOrderChange(option)
                        }
                    },
                    modifier = Modifier.semantics { selected = isCurrent },
                )
            }
        }
    }
}

@Composable
private fun ScanProgressBanner(found: Int) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = ExpressiveShapes.largeIncreased,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExpressiveLoadingIndicator(
                    size = 30.dp,
                    contained = false,
                    indicatorColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    text = stringResource(R.string.library_scan_found, found),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            ExpressiveWavyProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f),
            )
        }
    }
}

@Composable
private fun SyncSummaryBanner(stats: LibraryRepository.SyncStats) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = ExpressiveShapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MidiPigeonThemeDefaults.extendedColors.positive,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(
                    R.string.library_sync_summary,
                    stats.added,
                    stats.updated,
                    stats.removed,
                    stats.failed,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/**
 * Album / artist / folder rows. Each row navigates to its own [LibraryGroupScreen] page
 * (replaces the former inline accordions).
 */
@Composable
private fun GroupList(
    groups: List<LibraryGroup>,
    kind: LibraryGroupKind,
    groupIcon: ImageVector,
    groupShape: ExpressiveShapeKind,
    contentPadding: PaddingValues,
    bottomInset: Dp,
    onOpen: (String) -> Unit,
) {
    if (groups.isEmpty()) {
        CenteredEmptyState(bottomInset) {
            ExpressiveEmptyState(
                icon = groupIcon,
                title = stringResource(R.string.library_empty),
            )
        }
        return
    }
    val motion = MidiPigeonThemeDefaults.motionScheme
    val avatarContainer = when (kind) {
        LibraryGroupKind.ALBUM -> MaterialTheme.colorScheme.primaryContainer
        LibraryGroupKind.ARTIST -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val avatarContent = when (kind) {
        LibraryGroupKind.ALBUM -> MaterialTheme.colorScheme.onPrimaryContainer
        LibraryGroupKind.ARTIST -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onTertiaryContainer
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(groups, key = { _, group -> "group:${group.key}" }) { index, group ->
            ExpressiveGroupedRowSurface(
                index = index,
                count = groups.size,
                onClick = { onOpen(group.key) },
                modifier = Modifier.animateItem(placementSpec = motion.defaultSpatialSpec()),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ExpressiveShapeAvatar(
                        shape = groupShape,
                        size = 44.dp,
                        containerColor = avatarContainer,
                        contentColor = avatarContent,
                    ) {
                        Icon(
                            imageVector = groupIcon,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = group.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.library_song_count, group.count),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Shared with LibraryGroupScreen
// ---------------------------------------------------------------------------------------------

/** Multi-select state for song lists; survives configuration changes and process death. */
@Stable
internal class SongSelection(active: Boolean = false, initial: Collection<String> = emptyList()) {
    var active by mutableStateOf(active)
        private set
    var uris by mutableStateOf<Set<String>>(LinkedHashSet(initial))
        private set
    val count: Int get() = uris.size

    fun isSelected(uri: String): Boolean = uri in uris

    fun enter(uri: String? = null) {
        active = true
        if (uri != null) uris = uris + uri
    }

    fun toggle(uri: String) {
        uris = if (uri in uris) uris - uri else uris + uri
    }

    fun selectAll(all: List<String>) {
        uris = LinkedHashSet(all)
    }

    fun exit() {
        active = false
        uris = emptySet()
    }

    /** Selected URIs in on-screen order (so batch queue/playlist adds follow the list order). */
    fun ordered(displayOrder: List<Song>): List<String> {
        val inList = displayOrder.map { it.uri }.filter { it in uris }
        return inList + (uris - inList.toSet())
    }

    companion object {
        val Saver = listSaver<SongSelection, Any>(
            save = { listOf<Any>(it.active) + it.uris.toList() },
            restore = { saved ->
                SongSelection(
                    active = saved.first() as Boolean,
                    initial = saved.drop(1).map { it as String },
                )
            },
        )
    }
}

@Composable
internal fun rememberSongSelection(): SongSelection =
    rememberSaveable(saver = SongSelection.Saver) { SongSelection() }

/**
 * Song rows shared by the library list, search results and group pages. Tap plays (or toggles
 * while selecting); long-press enters multi-select.
 */
internal fun LazyListScope.songRows(
    songs: List<Song>,
    showFilename: Boolean,
    selection: SongSelection,
    onPlay: (index: Int) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onDetail: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onEnterSelection: (Song) -> Unit,
) {
    itemsIndexed(songs, key = { _, song -> "song:${song.uri}" }) { index, song ->
        val motion = MidiPigeonThemeDefaults.motionScheme
        SongListItem(
            song = song,
            onClick = {
                if (selection.active) selection.toggle(song.uri) else onPlay(index)
            },
            onLongClick = {
                if (selection.active) selection.toggle(song.uri) else onEnterSelection(song)
            },
            selectionMode = selection.active,
            selected = selection.isSelected(song.uri),
            onDetailClick = { onDetail(song) },
            onToggleFavorite = onToggleFavorite,
            onPlayNext = { onPlayNext(song) },
            onAddToQueue = { onAddToQueue(song) },
            onAddToPlaylist = { onAddToPlaylist(song) },
            headlineText = if (showFilename) songFilename(song) else song.title,
            index = index,
            count = songs.size,
            modifier = Modifier.animateItem(placementSpec = motion.defaultSpatialSpec()),
        )
    }
}

/** Contextual top bar shown during multi-select. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibrarySelectionTopBar(
    count: Int,
    allFavorite: Boolean,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val hasSelection = count > 0
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.library_selection_close),
                )
            }
        },
        title = {
            Text(
                text = stringResource(R.string.library_selection_count, count),
                style = MidiPigeonThemeDefaults.expressiveType.titleLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        },
        actions = {
            IconButton(onClick = onSelectAll) {
                Icon(
                    imageVector = Icons.Filled.SelectAll,
                    contentDescription = stringResource(R.string.library_selection_select_all),
                )
            }
            IconButton(onClick = onAddToQueue, enabled = hasSelection) {
                Icon(
                    imageVector = Icons.Filled.AddToQueue,
                    contentDescription = stringResource(R.string.library_action_add_to_queue),
                )
            }
            IconButton(onClick = onAddToPlaylist, enabled = hasSelection) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                    contentDescription = stringResource(R.string.library_picker_title),
                )
            }
            IconButton(onClick = onToggleFavorite, enabled = hasSelection) {
                Icon(
                    imageVector = if (allFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = stringResource(
                        if (allFavorite) R.string.library_action_unfavorite else R.string.library_action_favorite,
                    ),
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    )
}

/** Playlist picker for one or many songs, with past-tense snackbar copy. */
@Composable
internal fun LibraryPlaylistSheet(
    uris: List<String>,
    playlists: List<Playlist>,
    onAddSongsToPlaylist: (playlistId: Long, uris: List<String>) -> Unit,
    onCreatePlaylist: (name: String, initialUris: List<String>) -> Unit,
    onFinished: (message: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    AddToPlaylistBottomSheet(
        playlists = playlists,
        songCount = uris.size,
        onPickPlaylist = { playlist ->
            onAddSongsToPlaylist(playlist.id, uris)
            onFinished(
                if (uris.size > 1) {
                    context.getString(R.string.library_toast_added_playlist_batch, uris.size, playlist.name)
                } else {
                    context.getString(R.string.library_toast_added_playlist, playlist.name)
                },
            )
        },
        onCreateNewPlaylist = { name ->
            onCreatePlaylist(name, uris)
            onFinished(context.getString(R.string.library_toast_created_playlist, name))
        },
        onDismiss = onDismiss,
    )
}

@Composable
internal fun LibrarySnackbarHost(state: SnackbarHostState, bottomInset: Dp) {
    SnackbarHost(state, modifier = Modifier.padding(bottom = bottomInset)) { data ->
        Snackbar(
            snackbarData = data,
            shape = ExpressiveShapes.large,
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        )
    }
}

@Composable
internal fun CenteredEmptyState(bottomInset: Dp, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = bottomInset),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
internal fun LibraryLoading(bottomInset: Dp) {
    CenteredEmptyState(bottomInset) {
        ExpressiveLoadingIndicator(size = 48.dp)
    }
}

/** 播放全部 (filled) / 随机播放 (tonal) action pair. */
@Composable
internal fun PlayAllActionRow(
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = rememberHaptics()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ExpressiveMorphingButton(
            onClick = {
                haptic(ExpressiveHaptic.Start)
                onPlayAll()
            },
            minHeight = 46.dp,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.library_action_play_all),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ExpressiveMorphingTonalButton(
            onClick = {
                haptic(ExpressiveHaptic.Start)
                onShuffleAll()
            },
            minHeight = 46.dp,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.library_action_shuffle_all),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Previews
// ---------------------------------------------------------------------------------------------

internal fun previewSong(id: Int, title: String, album: String? = null, artist: String? = null) = Song(
    uri = "content://demo/song/$id",
    title = title,
    artist = artist,
    album = album,
    durationMs = 120_000L + id * 17_000L,
    format = MidiFileFormat.FORMAT_1,
    trackCount = 4,
    timeDiv = 480,
    addedAt = id.toLong(),
    isFavorite = id == 1,
    rating = if (id == 1) 4 else 0,
)

private val previewSongs = listOf(
    previewSong(1, "Canon in D", album = "Classics", artist = "Pachelbel"),
    previewSong(2, "Turkish March", album = "Classics", artist = "Mozart"),
    previewSong(3, "无专辑曲目"),
)

private val previewState = LibraryUiState(
    hasGrantedTree = true,
    songs = previewSongs,
    favorites = previewSongs.filter { it.isFavorite },
    recent = previewSongs.take(2),
    playlists = listOf(Playlist(1L, "古典精选", previewSongs.take(2).map { it.uri })),
)

@Preview(showBackground = true)
@Composable
private fun LibraryScreenLightPreview() {
    MidiPigeonTheme(darkTheme = false, dynamicColor = false) {
        LibraryScreenContent(
            state = previewState,
            onGrantTreeClick = {},
            onSyncClick = {},
            onPlayQueue = { _, _, _ -> },
            onSongDetailClick = {},
            onToggleFavorite = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LibrarySearchEmptyDarkPreview() {
    MidiPigeonTheme(darkTheme = true, dynamicColor = false) {
        LibraryScreenContent(
            state = previewState,
            onGrantTreeClick = {},
            onSyncClick = {},
            onPlayQueue = { _, _, _ -> },
            onSongDetailClick = {},
            onToggleFavorite = {},
            initialQuery = "不存在的曲目",
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LibraryGrantDarkPreview() {
    MidiPigeonTheme(darkTheme = true, dynamicColor = false) {
        LibraryScreenContent(
            state = LibraryUiState(hasGrantedTree = false),
            onGrantTreeClick = {},
            onSyncClick = {},
            onPlayQueue = { _, _, _ -> },
            onSongDetailClick = {},
            onToggleFavorite = {},
        )
    }
}
