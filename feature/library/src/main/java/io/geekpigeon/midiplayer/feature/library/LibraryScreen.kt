// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.data.saf.SafTreePermission
import io.geekpigeon.midiplayer.core.model.MidiFileFormat
import io.geekpigeon.midiplayer.core.model.Playlist
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.model.SongDisplayName
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveConnectedButtonGroup
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveEmptyState
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveGroupedRowSurface
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveLoadingIndicator
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingIconButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingTonalButton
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

/**
 * T2.2 library page: 全部/专辑/艺术家/文件夹 four views plus 播放列表/收藏/最近播放/文件名
 * filters, full playlist CRUD, Play All / Shuffle All, and queue actions.
 */
@Composable
fun LibraryScreen(
    onSongSelected: (String) -> Unit = {},
    onPlayQueue: ((uris: List<String>, startIndex: Int, shuffle: Boolean) -> Unit)? = null,
    onPlayNext: (String) -> Unit = {},
    onAddToQueue: (String) -> Unit = {},
    onSongDetail: (String) -> Unit = {},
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
        onPlayNext = onPlayNext,
        onAddToQueue = onAddToQueue,
        onSongDetailClick = { song -> onSongDetail(song.uri) },
        onToggleFavorite = viewModel::toggleFavorite,
        onCreatePlaylist = viewModel::createPlaylist,
        onRenamePlaylist = viewModel::renamePlaylist,
        onDeletePlaylist = viewModel::deletePlaylist,
        onAddSongToPlaylist = viewModel::addSongToPlaylist,
        onRemoveSongFromPlaylist = viewModel::removeSongFromPlaylist,
        onMoveSongInPlaylist = viewModel::moveSongInPlaylist,
        showFilename = showFilename,
        onToggleFilenameClick = viewModel::toggleFilenameDisplay,
    )
}

private data class LibraryTabSpec(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val groupShape: ExpressiveShapeKind,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryScreenContent(
    state: LibraryUiState,
    onGrantTreeClick: () -> Unit,
    onSyncClick: () -> Unit,
    onPlayQueue: (uris: List<String>, startIndex: Int, shuffle: Boolean) -> Unit,
    onPlayNext: (String) -> Unit = {},
    onAddToQueue: (String) -> Unit = {},
    onSongDetailClick: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onCreatePlaylist: (name: String, initialUris: List<String>) -> Unit = { _, _ -> },
    onRenamePlaylist: (playlistId: Long, newName: String) -> Unit = { _, _ -> },
    onDeletePlaylist: (playlistId: Long) -> Unit = {},
    onAddSongToPlaylist: (playlistId: Long, songUri: String) -> Unit = { _, _ -> },
    onRemoveSongFromPlaylist: (playlistId: Long, orderIndex: Int) -> Unit = { _, _ -> },
    onMoveSongInPlaylist: (playlistId: Long, fromIndex: Int, toIndex: Int) -> Unit = { _, _, _ -> },
    showFilename: Boolean = false,
    onToggleFilenameClick: () -> Unit = {},
) {
    val tabs = remember {
        listOf(
            LibraryTabSpec(R.string.library_tab_all, Icons.Filled.MusicNote, ExpressiveShapeKind.Clover4),
            LibraryTabSpec(R.string.library_tab_albums, Icons.Filled.Album, ExpressiveShapeKind.Cookie6),
            LibraryTabSpec(R.string.library_tab_artists, Icons.Filled.Person, ExpressiveShapeKind.Pebble),
            LibraryTabSpec(R.string.library_tab_folders, Icons.Filled.Folder, ExpressiveShapeKind.Arch),
        )
    }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showPlaylists by rememberSaveable { mutableStateOf(false) }
    var showFavorites by rememberSaveable { mutableStateOf(false) }
    var showRecent by rememberSaveable { mutableStateOf(false) }
    var expandedGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var expandedPlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }
    var syncSpinTrigger by remember { mutableIntStateOf(0) }
    var songPendingPlaylist by remember { mutableStateOf<Song?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val haptic = rememberHaptics()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    fun showToast(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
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
                        ExpressiveMorphingIconButton(
                            onClick = {
                                haptic(ExpressiveHaptic.Tap)
                                onGrantTreeClick()
                            },
                            contentDescription = stringResource(R.string.library_grant),
                            size = 44.dp,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        if (!state.hasGrantedTree) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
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
            ExpressiveConnectedButtonGroup(
                options = tabs.map { stringResource(it.labelRes) },
                selectedIndex = selectedTab,
                onSelect = { index ->
                    selectedTab = index
                    showPlaylists = false
                    showFavorites = false
                    showRecent = false
                    expandedGroup = null
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )

            // 筛选药丸行：播放列表 · 收藏 · 最近播放 · 文件名
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExpressiveLibraryFilterChip(
                    selected = showPlaylists,
                    label = stringResource(R.string.library_chip_playlists, state.playlists.size),
                    onClick = {
                        haptic(ExpressiveHaptic.Tap)
                        showPlaylists = !showPlaylists
                        if (showPlaylists) {
                            showFavorites = false
                            showRecent = false
                        }
                    },
                )
                ExpressiveLibraryFilterChip(
                    selected = showFavorites,
                    label = stringResource(R.string.library_chip_favorites, state.favorites.size),
                    onClick = {
                        haptic(ExpressiveHaptic.Tap)
                        showFavorites = !showFavorites
                        if (showFavorites) {
                            showPlaylists = false
                            showRecent = false
                        }
                    },
                )
                ExpressiveLibraryFilterChip(
                    selected = showRecent,
                    label = stringResource(R.string.library_chip_recent, state.recent.size),
                    onClick = {
                        haptic(ExpressiveHaptic.Tap)
                        showRecent = !showRecent
                        if (showRecent) {
                            showPlaylists = false
                            showFavorites = false
                        }
                    },
                )
                ExpressiveLibraryFilterChip(
                    selected = showFilename,
                    label = stringResource(R.string.library_chip_filename),
                    onClick = {
                        haptic(ExpressiveHaptic.Tap)
                        onToggleFilenameClick()
                    },
                )
            }

            if (state.isScanning) {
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
                                text = stringResource(R.string.library_scan_found, state.scanFound),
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

            state.lastSync?.let { stats ->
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

            when {
                showPlaylists -> PlaylistList(
                    playlists = state.playlists,
                    allSongs = state.songs,
                    expandedPlaylistId = expandedPlaylistId,
                    showFilename = showFilename,
                    onToggleExpand = { id ->
                        haptic(ExpressiveHaptic.Tap)
                        expandedPlaylistId = if (expandedPlaylistId == id) null else id
                    },
                    onCreateClick = { showCreatePlaylistDialog = true },
                    onPlayQueue = onPlayQueue,
                    onRename = onRenamePlaylist,
                    onDelete = onDeletePlaylist,
                    onRemoveSong = onRemoveSongFromPlaylist,
                    onMoveSong = onMoveSongInPlaylist,
                )

                showFavorites -> SongList(
                    songs = state.favorites,
                    emptyText = stringResource(R.string.library_empty_favorites),
                    onClearFilter = { showFavorites = false },
                    onPlayQueue = onPlayQueue,
                    onPlayNext = handlePlayNext,
                    onAddToQueue = handleAddToQueue,
                    onAddToPlaylist = { songPendingPlaylist = it },
                    onSongDetailClick = onSongDetailClick,
                    onToggleFavorite = onToggleFavorite,
                    showFilename = showFilename,
                )

                showRecent -> SongList(
                    songs = state.recent,
                    emptyText = stringResource(R.string.library_empty_recent),
                    onClearFilter = { showRecent = false },
                    onPlayQueue = onPlayQueue,
                    onPlayNext = handlePlayNext,
                    onAddToQueue = handleAddToQueue,
                    onAddToPlaylist = { songPendingPlaylist = it },
                    onSongDetailClick = onSongDetailClick,
                    onToggleFavorite = onToggleFavorite,
                    showFilename = showFilename,
                )

                selectedTab == 0 -> SongList(
                    songs = state.songs,
                    emptyText = stringResource(R.string.library_empty),
                    onClearFilter = null,
                    onPlayQueue = onPlayQueue,
                    onPlayNext = handlePlayNext,
                    onAddToQueue = handleAddToQueue,
                    onAddToPlaylist = { songPendingPlaylist = it },
                    onSongDetailClick = onSongDetailClick,
                    onToggleFavorite = onToggleFavorite,
                    showFilename = showFilename,
                )

                else -> {
                    val tabSpec = tabs[selectedTab]
                    GroupList(
                        groups = when (selectedTab) {
                            1 -> state.albums
                            2 -> state.artists
                            else -> state.folders
                        },
                        groupIcon = tabSpec.icon,
                        groupShape = tabSpec.groupShape,
                        tabIndex = selectedTab,
                        songs = state.songs,
                        expandedKey = expandedGroup,
                        onGroupToggle = { key ->
                            haptic(ExpressiveHaptic.Tap)
                            expandedGroup = if (expandedGroup == key) null else key
                        },
                        onPlayQueue = onPlayQueue,
                        onPlayNext = handlePlayNext,
                        onAddToQueue = handleAddToQueue,
                        onAddToPlaylist = { songPendingPlaylist = it },
                        onSongDetailClick = onSongDetailClick,
                        onToggleFavorite = onToggleFavorite,
                        showFilename = showFilename,
                    )
                }
            }
        }
    }

    songPendingPlaylist?.let { targetSong ->
        AddToPlaylistBottomSheet(
            playlists = state.playlists,
            onPickPlaylist = { playlist ->
                onAddSongToPlaylist(playlist.id, targetSong.uri)
                songPendingPlaylist = null
                showToast(context.getString(R.string.library_toast_added_playlist, playlist.name))
            },
            onCreateNewPlaylist = { name ->
                onCreatePlaylist(name, listOf(targetSong.uri))
                songPendingPlaylist = null
                showToast(context.getString(R.string.library_toast_created_playlist, name))
            },
            onDismiss = { songPendingPlaylist = null },
        )
    }

    if (showCreatePlaylistDialog) {
        PlaylistNameDialog(
            title = stringResource(R.string.library_playlist_new),
            initialName = "",
            confirmLabel = stringResource(R.string.library_playlist_create_confirm),
            onConfirm = { name ->
                onCreatePlaylist(name, emptyList())
                showCreatePlaylistDialog = false
                showToast(context.getString(R.string.library_toast_created_playlist, name))
            },
            onDismiss = { showCreatePlaylistDialog = false },
        )
    }
}

@Composable
private fun ExpressiveLibraryFilterChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = CircleShape,
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            null
        },
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    )
}

/** 播放全部 / 随机播放双按钮条。 */
@Composable
private fun PlayAllActionRow(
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

@Composable
private fun SongList(
    songs: List<Song>,
    emptyText: String,
    onClearFilter: (() -> Unit)?,
    onPlayQueue: (uris: List<String>, startIndex: Int, shuffle: Boolean) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onSongDetailClick: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    showFilename: Boolean,
) {
    if (songs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ExpressiveEmptyState(
                icon = Icons.Filled.LibraryMusic,
                title = emptyText,
                actionLabel = if (onClearFilter != null) stringResource(R.string.library_clear_filter) else null,
                onAction = onClearFilter,
            )
        }
        return
    }
    val uris = remember(songs) { songs.map { it.uri } }
    val motion = MidiPigeonThemeDefaults.motionScheme
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "play_all_bar") {
            PlayAllActionRow(
                onPlayAll = { onPlayQueue(uris, 0, false) },
                onShuffleAll = { onPlayQueue(uris, -1, true) },
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        itemsIndexed(songs, key = { _, song -> song.uri }) { index, song ->
            SongListItem(
                song = song,
                onClick = { onPlayQueue(uris, index, false) },
                onDetailClick = { onSongDetailClick(song) },
                onToggleFavorite = onToggleFavorite,
                onPlayNext = { onPlayNext(song) },
                onAddToQueue = { onAddToQueue(song) },
                onAddToPlaylist = { onAddToPlaylist(song) },
                headlineText = if (showFilename) songFilename(song) else song.title,
                index = index,
                count = songs.size,
                modifier = Modifier.animateItem(
                    placementSpec = motion.defaultSpatialSpec(),
                ),
            )
        }
    }
}

/**
 * Custom user playlists view: create / rename / delete playlists, play all or shuffle any playlist,
 * and expand inline to reorder or remove songs.
 */
@Composable
private fun PlaylistList(
    playlists: List<Playlist>,
    allSongs: List<Song>,
    expandedPlaylistId: Long?,
    showFilename: Boolean,
    onToggleExpand: (Long) -> Unit,
    onCreateClick: () -> Unit,
    onPlayQueue: (uris: List<String>, startIndex: Int, shuffle: Boolean) -> Unit,
    onRename: (playlistId: Long, newName: String) -> Unit,
    onDelete: (playlistId: Long) -> Unit,
    onRemoveSong: (playlistId: Long, orderIndex: Int) -> Unit,
    onMoveSong: (playlistId: Long, fromIndex: Int, toIndex: Int) -> Unit,
) {
    val haptic = rememberHaptics()
    val motion = MidiPigeonThemeDefaults.motionScheme
    val songsByUri = remember(allSongs) { allSongs.associateBy { it.uri } }
    var renamingPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var deletingPlaylist by remember { mutableStateOf<Playlist?>(null) }

    if (playlists.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ExpressiveEmptyState(
                icon = Icons.AutoMirrored.Filled.QueueMusic,
                title = stringResource(R.string.library_playlist_empty),
                supportingText = stringResource(R.string.library_playlist_empty_hint),
                heroShape = ExpressiveShapeKind.Sunny,
                actionLabel = stringResource(R.string.library_playlist_new),
                onAction = onCreateClick,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "new_playlist_cta") {
            ExpressiveMorphingTonalButton(
                onClick = {
                    haptic(ExpressiveHaptic.Tap)
                    onCreateClick()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.library_playlist_new))
            }
        }

        itemsIndexed(playlists, key = { _, p -> "playlist:${p.id}" }) { _, playlist ->
            val expanded = expandedPlaylistId == playlist.id
            val chevronRotation by animateFloatAsState(
                targetValue = if (expanded) 180f else 0f,
                animationSpec = motion.fastSpatialSpec(),
                label = "playlistChevron",
            )
            val cardColor by animateColorAsState(
                targetValue = if (expanded) {
                    MaterialTheme.colorScheme.surfaceContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                animationSpec = motion.defaultEffectsSpec(),
                label = "playlistCardBg",
            )
            var menuOpen by remember { mutableStateOf(false) }

            Surface(
                color = cardColor,
                shape = ExpressiveShapes.extraLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(placementSpec = motion.defaultSpatialSpec()),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ExpressiveShapes.extraLarge)
                            .clickable { onToggleExpand(playlist.id) }
                            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ExpressiveShapeAvatar(
                            shape = ExpressiveShapeKind.Sunny,
                            size = 44.dp,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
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
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(R.string.library_song_count, playlist.songCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (playlist.songUris.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        haptic(ExpressiveHaptic.Start)
                                        onPlayQueue(playlist.songUris, 0, false)
                                    },
                                ) {
                                    Icon(
                                        Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(R.string.library_action_play_all),
                                    )
                                }
                            }
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(
                                        Icons.Filled.MoreVert,
                                        contentDescription = stringResource(R.string.library_action_more),
                                    )
                                }
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                    shape = ExpressiveShapes.large,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    if (playlist.songUris.isNotEmpty()) {
                                        DropdownMenuItem(
                                            leadingIcon = { Icon(Icons.Filled.Shuffle, contentDescription = null) },
                                            text = { Text(stringResource(R.string.library_action_shuffle_all)) },
                                            onClick = {
                                                menuOpen = false
                                                onPlayQueue(playlist.songUris, -1, true)
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                        text = { Text(stringResource(R.string.library_playlist_rename)) },
                                        onClick = {
                                            menuOpen = false
                                            renamingPlaylist = playlist
                                        },
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null) },
                                        text = { Text(stringResource(R.string.library_playlist_delete)) },
                                        onClick = {
                                            menuOpen = false
                                            deletingPlaylist = playlist
                                        },
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Filled.ExpandMore,
                                contentDescription = stringResource(
                                    if (expanded) R.string.library_group_collapse else R.string.library_group_expand,
                                ),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .graphicsLayer { rotationZ = chevronRotation },
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = expanded,
                        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
                        exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 10.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (playlist.songUris.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.library_playlist_songs_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                )
                            } else {
                                PlayAllActionRow(
                                    onPlayAll = { onPlayQueue(playlist.songUris, 0, false) },
                                    onShuffleAll = { onPlayQueue(playlist.songUris, -1, true) },
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )
                                playlist.songUris.forEachIndexed { idx, uri ->
                                    val song = songsByUri[uri]
                                    val title = SongDisplayName.resolve(
                                        uri = uri,
                                        songTitle = song?.title,
                                        showFilename = showFilename,
                                    )
                                    ExpressiveGroupedRowSurface(
                                        index = idx,
                                        count = playlist.songUris.size,
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        onClick = { onPlayQueue(playlist.songUris, idx, false) },
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            ExpressiveShapeAvatar(
                                                shape = ExpressiveShapeKind.Clover4,
                                                size = 34.dp,
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            ) {
                                                Text(
                                                    text = (idx + 1).toString(),
                                                    style = MidiPigeonThemeDefaults.expressiveType.dataSmall,
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = title,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                song?.let {
                                                    val meta = listOfNotNull(
                                                        it.artist ?: it.album,
                                                        formatDurationMs(it.durationMs),
                                                    ).joinToString(" · ")
                                                    Text(
                                                        text = meta,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(
                                                    onClick = {
                                                        haptic(ExpressiveHaptic.Tick)
                                                        onMoveSong(playlist.id, idx, idx - 1)
                                                    },
                                                    enabled = idx > 0,
                                                    modifier = Modifier.size(36.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Filled.KeyboardArrowUp,
                                                        contentDescription = stringResource(R.string.library_playlist_move_up),
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        haptic(ExpressiveHaptic.Tick)
                                                        onMoveSong(playlist.id, idx, idx + 1)
                                                    },
                                                    enabled = idx < playlist.songUris.lastIndex,
                                                    modifier = Modifier.size(36.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Filled.KeyboardArrowDown,
                                                        contentDescription = stringResource(R.string.library_playlist_move_down),
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        haptic(ExpressiveHaptic.Tap)
                                                        onRemoveSong(playlist.id, idx)
                                                    },
                                                    modifier = Modifier.size(36.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Filled.Close,
                                                        contentDescription = stringResource(R.string.library_playlist_remove_song),
                                                        modifier = Modifier.size(18.dp),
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
        }
    }

    renamingPlaylist?.let { target ->
        PlaylistNameDialog(
            title = stringResource(R.string.library_playlist_rename),
            initialName = target.name,
            confirmLabel = stringResource(R.string.library_playlist_rename_confirm),
            onConfirm = { newName ->
                onRename(target.id, newName)
                renamingPlaylist = null
            },
            onDismiss = { renamingPlaylist = null },
        )
    }

    deletingPlaylist?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingPlaylist = null },
            shape = ExpressiveShapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.library_playlist_delete_title),
                    style = MidiPigeonThemeDefaults.expressiveType.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.library_playlist_delete_body, target.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                ExpressiveMorphingButton(
                    onClick = {
                        haptic(ExpressiveHaptic.Confirm)
                        onDelete(target.id)
                        deletingPlaylist = null
                    },
                    minHeight = 44.dp,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.library_playlist_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingPlaylist = null }) {
                    Text(stringResource(R.string.library_playlist_cancel))
                }
            },
        )
    }
}

/**
 * Album/artist/folder tab content: tonal M3E cards with entity-specific library shapes that
 * expand inline with Play All / Shuffle All + grouped child song rows.
 */
@Composable
private fun GroupList(
    groups: List<LibraryGroup>,
    groupIcon: ImageVector,
    groupShape: ExpressiveShapeKind,
    tabIndex: Int,
    songs: List<Song>,
    expandedKey: String?,
    onGroupToggle: (String) -> Unit,
    onPlayQueue: (uris: List<String>, startIndex: Int, shuffle: Boolean) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onSongDetailClick: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    showFilename: Boolean,
) {
    if (groups.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ExpressiveEmptyState(
                icon = groupIcon,
                title = stringResource(R.string.library_empty),
            )
        }
        return
    }
    val motion = MidiPigeonThemeDefaults.motionScheme
    val avatarContainer = when (tabIndex) {
        1 -> MaterialTheme.colorScheme.primaryContainer
        2 -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val avatarContent = when (tabIndex) {
        1 -> MaterialTheme.colorScheme.onPrimaryContainer
        2 -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onTertiaryContainer
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(groups, key = { _, group -> "group:${group.key}" }) { _, group ->
            val expanded = expandedKey == group.key
            val chevronRotation by animateFloatAsState(
                targetValue = if (expanded) 180f else 0f,
                animationSpec = motion.fastSpatialSpec(),
                label = "groupChevron",
            )
            val cardColor by animateColorAsState(
                targetValue = if (expanded) {
                    MaterialTheme.colorScheme.surfaceContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                animationSpec = motion.defaultEffectsSpec(),
                label = "groupCardBg",
            )

            Surface(
                color = cardColor,
                shape = ExpressiveShapes.extraLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(placementSpec = motion.defaultSpatialSpec()),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ExpressiveShapes.extraLarge)
                            .clickable { onGroupToggle(group.key) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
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
                            imageVector = Icons.Filled.ExpandMore,
                            contentDescription = stringResource(
                                if (expanded) R.string.library_group_collapse else R.string.library_group_expand,
                            ),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
                        )
                    }

                    AnimatedVisibility(
                        visible = expanded,
                        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
                        exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
                    ) {
                        val groupSongs = remember(songs, group.key, tabIndex) {
                            songs.filter { song ->
                                when (tabIndex) {
                                    1 -> song.album == group.key
                                    2 -> song.artist == group.key
                                    else -> song.folderUri == group.key
                                }
                            }
                        }
                        val groupUris = remember(groupSongs) { groupSongs.map { it.uri } }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (groupUris.isNotEmpty()) {
                                PlayAllActionRow(
                                    onPlayAll = { onPlayQueue(groupUris, 0, false) },
                                    onShuffleAll = { onPlayQueue(groupUris, -1, true) },
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )
                            }
                            groupSongs.forEachIndexed { childIndex, song ->
                                SongListItem(
                                    song = song,
                                    onClick = { onPlayQueue(groupUris, childIndex, false) },
                                    onDetailClick = { onSongDetailClick(song) },
                                    onToggleFavorite = onToggleFavorite,
                                    onPlayNext = { onPlayNext(song) },
                                    onAddToQueue = { onAddToQueue(song) },
                                    onAddToPlaylist = { onAddToPlaylist(song) },
                                    headlineText = if (showFilename) songFilename(song) else song.title,
                                    index = childIndex,
                                    count = groupSongs.size,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                        }
                    }
                }
            }
        }
    }
}

private fun previewSong(id: Int, title: String, album: String? = null, artist: String? = null) = Song(
    uri = "content://demo/song/$id",
    title = title,
    artist = artist,
    album = album,
    durationMs = 187_000,
    format = MidiFileFormat.FORMAT_1,
    trackCount = 4,
    timeDiv = 480,
    isFavorite = id == 1,
    rating = if (id == 1) 4 else 0,
)

@Preview(showBackground = true)
@Composable
private fun LibraryScreenLightPreview() {
    val songs = listOf(
        previewSong(1, "Canon in D", album = "Classics", artist = "Pachelbel"),
        previewSong(2, "Turkish March", album = "Classics", artist = "Mozart"),
        previewSong(3, "无专辑曲目"),
    )
    MidiPigeonTheme(darkTheme = false, dynamicColor = false) {
        LibraryScreenContent(
            state = LibraryUiState(
                hasGrantedTree = true,
                songs = songs,
                favorites = songs.filter { it.isFavorite },
                recent = songs.take(2),
                playlists = listOf(
                    Playlist(1L, "古典精选", songs.take(2).map { it.uri }),
                ),
            ),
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
