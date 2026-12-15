// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.model.Playlist
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveEmptyState
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveGroupedRowSurface
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingTonalButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeAvatar
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeKind
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveTonalBadge
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveHaptic
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveShapes
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonThemeDefaults
import io.geekpigeon.midiplayer.core.ui.theme.rememberHaptics
import kotlinx.coroutines.launch

/**
 * 播放列表详情（plan 三.4）：大标题顶栏（返回 · 名称 · 更多：重命名 / 删除），
 * 「播放全部 + 随机播放」主操作对，曲目行（点击从该位置播放、上移 / 下移、
 * 更多：下一首播放 / 加入队列 / 歌曲详情 / 移出列表，移出可撤销）。
 * 播放列表被删除（或不存在）时自动调用 [onBack]。系统预测返回由 NavHost 处理。
 */
@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    onBack: () -> Unit,
    onPlayQueue: (uris: List<String>, startIndex: Int, shuffle: Boolean) -> Unit,
    onPlayNext: (String) -> Unit,
    onAddToQueue: (String) -> Unit,
    onSongDetail: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val viewModel: PlaylistsViewModel = viewModel(key = "playlist_detail_$playlistId") {
        PlaylistsViewModel(
            repository = LibraryRepository.create(context.applicationContext),
            appContext = context.applicationContext,
        )
    }
    val state by viewModel.uiState.collectAsState()
    val playlist = state.playlist(playlistId)

    // Leave exactly once: either after the user deleted it, or when it vanished underneath us.
    var exited by rememberSaveable(playlistId) { mutableStateOf(false) }
    val exit: () -> Unit = {
        if (!exited) {
            exited = true
            onBack()
        }
    }
    LaunchedEffect(state.loaded, playlist == null) {
        if (state.loaded && playlist == null) exit()
    }

    if (playlist == null) {
        // Loading, or about to pop: render an empty surface (no flash of an "empty" state).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        )
        return
    }

    PlaylistDetailContent(
        playlist = playlist,
        state = state,
        onBack = exit,
        onPlayQueue = { uris, startIndex, shuffle ->
            if (uris.isNotEmpty()) {
                if (startIndex in uris.indices) viewModel.markPlayed(uris[startIndex])
                onPlayQueue(uris, startIndex, shuffle)
            }
        },
        onPlayNext = onPlayNext,
        onAddToQueue = onAddToQueue,
        onSongDetail = onSongDetail,
        onRename = { name -> viewModel.renamePlaylist(playlistId, name) },
        onDelete = {
            viewModel.deletePlaylist(playlistId)
            exit()
        },
        onMoveSong = { from, to -> viewModel.moveSong(playlistId, from, to) },
        onRemoveSong = { index -> viewModel.removeSong(playlistId, index) },
        onRestoreSong = { uri, index -> viewModel.restoreSong(playlistId, uri, index) },
        contentPadding = contentPadding,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistDetailContent(
    playlist: Playlist,
    state: PlaylistsUiState,
    onBack: () -> Unit = {},
    onPlayQueue: (uris: List<String>, startIndex: Int, shuffle: Boolean) -> Unit = { _, _, _ -> },
    onPlayNext: (String) -> Unit = {},
    onAddToQueue: (String) -> Unit = {},
    onSongDetail: (String) -> Unit = {},
    onRename: (String) -> Unit = {},
    onDelete: () -> Unit = {},
    onMoveSong: (from: Int, to: Int) -> Unit = { _, _ -> },
    onRemoveSong: (index: Int) -> Unit = {},
    onRestoreSong: (uri: String, index: Int) -> Unit = { _, _ -> },
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val haptic = rememberHaptics()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val bottomInset = contentPadding.calculateBottomPadding()
    var menuOpen by remember { mutableStateOf(false) }
    var showRename by rememberSaveable { mutableStateOf(false) }
    var showDelete by rememberSaveable { mutableStateOf(false) }

    val uris = playlist.songUris
    // Playlists may contain the same song twice: derive stable, unique row keys.
    val rowKeys = remember(uris) {
        val seen = HashMap<String, Int>()
        uris.map { uri ->
            val n = seen.getOrDefault(uri, 0)
            seen[uri] = n + 1
            "$uri#$n"
        }
    }

    fun showMessage(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = playlist.name,
                        style = MidiPigeonThemeDefaults.expressiveType.headlineLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.playlists_back),
                        )
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.playlists_more),
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            shape = ExpressiveShapes.large,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                text = { Text(stringResource(R.string.playlists_rename)) },
                                onClick = {
                                    menuOpen = false
                                    showRename = true
                                },
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                text = {
                                    Text(
                                        text = stringResource(R.string.playlists_delete),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    showDelete = true
                                },
                            )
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
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = bottomInset),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = ExpressiveShapes.large,
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    actionColor = MaterialTheme.colorScheme.inversePrimary,
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (uris.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = bottomInset),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpressiveEmptyState(
                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                        title = stringResource(R.string.playlists_detail_empty_title),
                        supportingText = stringResource(R.string.playlists_detail_empty_body),
                    )
                }
                return@Scaffold
            }

            val motion = MidiPigeonThemeDefaults.motionScheme
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 24.dp + bottomInset,
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item(key = "hero") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ExpressiveTonalBadge(
                            text = stringResource(
                                R.string.playlists_detail_summary,
                                playlist.songCount,
                                playlistDurationLabel(state.totalDurationMs(playlist)),
                            ),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ExpressiveMorphingButton(
                                onClick = {
                                    haptic(ExpressiveHaptic.Start)
                                    onPlayQueue(uris, 0, false)
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.playlists_play_all))
                            }
                            ExpressiveMorphingTonalButton(
                                onClick = {
                                    haptic(ExpressiveHaptic.Start)
                                    onPlayQueue(uris, -1, true)
                                },
                                modifier = Modifier.weight(1f),
                                minHeight = 52.dp,
                            ) {
                                Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.playlists_shuffle))
                            }
                        }
                    }
                }

                itemsIndexed(uris, key = { index, _ -> rowKeys[index] }) { index, uri ->
                    val song = state.songsByUri[uri]
                    val title = state.displayTitle(uri)
                    PlaylistSongRow(
                        title = title,
                        song = song,
                        index = index,
                        count = uris.size,
                        onClick = {
                            haptic(ExpressiveHaptic.Start)
                            onPlayQueue(uris, index, false)
                        },
                        onMoveUp = {
                            haptic(ExpressiveHaptic.Tick)
                            onMoveSong(index, index - 1)
                        },
                        onMoveDown = {
                            haptic(ExpressiveHaptic.Tick)
                            onMoveSong(index, index + 1)
                        },
                        onPlayNext = {
                            haptic(ExpressiveHaptic.Confirm)
                            onPlayNext(uri)
                            showMessage(context.getString(R.string.playlists_toast_play_next))
                        },
                        onAddToQueue = {
                            haptic(ExpressiveHaptic.Confirm)
                            onAddToQueue(uri)
                            showMessage(context.getString(R.string.playlists_toast_added_queue))
                        },
                        onDetail = if (song != null) {
                            { onSongDetail(uri) }
                        } else {
                            null
                        },
                        onRemove = {
                            haptic(ExpressiveHaptic.Tap)
                            onRemoveSong(index)
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                val result = snackbarHostState.showSnackbar(
                                    message = context.getString(R.string.playlists_toast_removed, title),
                                    actionLabel = context.getString(R.string.playlists_undo),
                                    duration = SnackbarDuration.Long,
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    onRestoreSong(uri, index)
                                }
                            }
                        },
                        modifier = Modifier.animateItem(placementSpec = motion.defaultSpatialSpec()),
                    )
                }
            }
        }
    }

    if (showRename) {
        PlaylistNameDialog(
            title = stringResource(R.string.playlists_rename),
            initialName = playlist.name,
            confirmLabel = stringResource(R.string.playlists_rename_confirm),
            onConfirm = { newName ->
                showRename = false
                if (newName != playlist.name) {
                    onRename(newName)
                    showMessage(context.getString(R.string.playlists_toast_renamed, newName))
                }
            },
            onDismiss = { showRename = false },
        )
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            shape = ExpressiveShapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.playlists_delete_title),
                    style = MidiPigeonThemeDefaults.expressiveType.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.playlists_delete_body, playlist.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                ExpressiveMorphingButton(
                    onClick = {
                        haptic(ExpressiveHaptic.Confirm)
                        showDelete = false
                        onDelete()
                    },
                    minHeight = 44.dp,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.playlists_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) {
                    Text(stringResource(R.string.playlists_cancel))
                }
            },
        )
    }
}

@Composable
private fun PlaylistSongRow(
    title: String,
    song: Song?,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onDetail: (() -> Unit)?,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val canMoveUp = index > 0
    val canMoveDown = index < count - 1
    val moveUpLabel = stringResource(R.string.playlists_move_up)
    val moveDownLabel = stringResource(R.string.playlists_move_down)
    val removeLabel = stringResource(R.string.playlists_remove_song)
    val meta = if (song != null) {
        listOfNotNull(song.artist ?: song.album, formatDurationMs(song.durationMs)).joinToString(" · ")
    } else {
        stringResource(R.string.playlists_song_missing)
    }

    ExpressiveGroupedRowSurface(
        index = index,
        count = count,
        onClick = onClick,
        modifier = modifier.semantics {
            // Screen-reader shortcuts mirroring the visible reorder / overflow controls.
            customActions = buildList {
                if (canMoveUp) add(CustomAccessibilityAction(moveUpLabel) { onMoveUp(); true })
                if (canMoveDown) add(CustomAccessibilityAction(moveDownLabel) { onMoveDown(); true })
                add(CustomAccessibilityAction(removeLabel) { onRemove(); true })
            }
        },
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
                size = 38.dp,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Text(
                    text = (index + 1).toString(),
                    style = MidiPigeonThemeDefaults.expressiveType.dataSmall,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = moveUpLabel)
            }
            IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = moveDownLabel)
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.playlists_song_more, title),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    shape = ExpressiveShapes.large,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Filled.QueuePlayNext, contentDescription = null) },
                        text = { Text(stringResource(R.string.playlists_play_next)) },
                        onClick = {
                            menuOpen = false
                            onPlayNext()
                        },
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Filled.AddToQueue, contentDescription = null) },
                        text = { Text(stringResource(R.string.playlists_add_to_queue)) },
                        onClick = {
                            menuOpen = false
                            onAddToQueue()
                        },
                    )
                    if (onDetail != null) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                            text = { Text(stringResource(R.string.playlists_song_detail)) },
                            onClick = {
                                menuOpen = false
                                onDetail()
                            },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Filled.RemoveCircleOutline, contentDescription = null) },
                        text = { Text(removeLabel) },
                        onClick = {
                            menuOpen = false
                            onRemove()
                        },
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaylistDetailPreview() {
    val state = previewPlaylistsState()
    MidiPigeonTheme(darkTheme = false, dynamicColor = false) {
        PlaylistDetailContent(playlist = state.playlists.first(), state = state)
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaylistDetailEmptyPreview() {
    val state = previewPlaylistsState()
    MidiPigeonTheme(darkTheme = true, dynamicColor = false) {
        PlaylistDetailContent(playlist = state.playlists.last(), state = state)
    }
}
