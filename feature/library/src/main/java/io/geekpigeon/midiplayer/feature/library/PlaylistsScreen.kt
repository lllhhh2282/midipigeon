// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.model.MidiFileFormat
import io.geekpigeon.midiplayer.core.model.Playlist
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveEmptyState
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveGroupedRowSurface
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingIconButton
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
 * 播放列表 tab（plan 三.4）：分组行列表（形状头像 · 名称 · 「n 首 · 总时长」· 快速播放），
 * 点击进入详情；可收起的「新建播放列表」扩展 FAB；空状态带创建 CTA 与其他创建途径说明。
 *
 * [contentPadding] 由应用外壳传入（底部迷你播放器占位），叠加到列表底部与 FAB。
 */
@Composable
fun PlaylistsScreen(
    onOpenPlaylist: (playlistId: Long) -> Unit,
    onPlayQueue: (uris: List<String>, startIndex: Int, shuffle: Boolean) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val viewModel: PlaylistsViewModel = viewModel(key = "playlists") {
        PlaylistsViewModel(
            repository = LibraryRepository.create(context.applicationContext),
            appContext = context.applicationContext,
        )
    }
    val state by viewModel.uiState.collectAsState()

    PlaylistsScreenContent(
        state = state,
        onOpenPlaylist = onOpenPlaylist,
        onPlayPlaylist = { playlist ->
            if (playlist.songUris.isNotEmpty()) {
                viewModel.markPlayed(playlist.songUris.first())
                onPlayQueue(playlist.songUris, 0, false)
            }
        },
        onCreatePlaylist = viewModel::createPlaylist,
        contentPadding = contentPadding,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistsScreenContent(
    state: PlaylistsUiState,
    onOpenPlaylist: (Long) -> Unit = {},
    onPlayPlaylist: (Playlist) -> Unit = {},
    onCreatePlaylist: (String) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val haptic = rememberHaptics()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val fabExpanded by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 40 }
    }
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    val bottomInset = contentPadding.calculateBottomPadding()
    val showFab = state.loaded && state.playlists.isNotEmpty()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeTopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.playlists_title),
                            style = MidiPigeonThemeDefaults.expressiveType.headlineLargeEmphasized,
                        )
                        if (state.playlists.isNotEmpty()) {
                            ExpressiveTonalBadge(
                                text = stringResource(R.string.playlists_count_badge, state.playlists.size),
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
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
        floatingActionButton = {
            if (showFab) {
                ExtendedFloatingActionButton(
                    expanded = fabExpanded,
                    onClick = {
                        haptic(ExpressiveHaptic.Tap)
                        showCreateDialog = true
                    },
                    shape = ExpressiveShapes.large,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = {
                        Text(
                            text = stringResource(R.string.playlists_new),
                            style = MidiPigeonThemeDefaults.expressiveType.labelLargeEmphasized,
                        )
                    },
                    modifier = Modifier.padding(bottom = bottomInset),
                )
            }
        },
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                // With a FAB the Scaffold already stacks the snackbar above it (FAB carries the inset).
                modifier = Modifier.padding(bottom = if (showFab) 0.dp else bottomInset),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = ExpressiveShapes.large,
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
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
            if (state.loaded && state.playlists.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = bottomInset),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpressiveEmptyState(
                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                        title = stringResource(R.string.playlists_empty_title),
                        supportingText = stringResource(R.string.playlists_empty_body),
                        heroShape = ExpressiveShapeKind.Sunny,
                        actionLabel = stringResource(R.string.playlists_new),
                        onAction = {
                            haptic(ExpressiveHaptic.Tap)
                            showCreateDialog = true
                        },
                    )
                }
                return@Scaffold
            }

            val motion = MidiPigeonThemeDefaults.motionScheme
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    // Room for the extended FAB plus the shell's mini player.
                    bottom = 96.dp + bottomInset,
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(state.playlists, key = { _, p -> p.id }) { index, playlist ->
                    PlaylistRow(
                        playlist = playlist,
                        totalDurationMs = state.totalDurationMs(playlist),
                        index = index,
                        count = state.playlists.size,
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            onOpenPlaylist(playlist.id)
                        },
                        onPlay = {
                            haptic(ExpressiveHaptic.Start)
                            onPlayPlaylist(playlist)
                        },
                        modifier = Modifier.animateItem(placementSpec = motion.defaultSpatialSpec()),
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = stringResource(R.string.playlists_new),
            initialName = "",
            confirmLabel = stringResource(R.string.playlists_create_confirm),
            onConfirm = { name ->
                showCreateDialog = false
                onCreatePlaylist(name)
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(R.string.playlists_toast_created, name))
                }
            },
            onDismiss = { showCreateDialog = false },
        )
    }
}

@Composable
private fun PlaylistRow(
    playlist: Playlist,
    totalDurationMs: Long,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasSongs = playlist.songUris.isNotEmpty()
    val meta = if (hasSongs) {
        stringResource(
            R.string.playlists_row_meta,
            playlist.songCount,
            playlistDurationLabel(totalDurationMs),
        )
    } else {
        stringResource(R.string.playlists_row_meta_empty)
    }

    ExpressiveGroupedRowSurface(
        index = index,
        count = count,
        onClick = onClick,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveShapeAvatar(
                shape = ExpressiveShapeKind.Sunny,
                size = 48.dp,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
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
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasSongs) {
                ExpressiveMorphingIconButton(
                    onClick = onPlay,
                    contentDescription = stringResource(R.string.playlists_play_named, playlist.name),
                    size = 44.dp,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                }
            }
        }
    }
}

/** Human readable total duration, e.g. 「1 小时 5 分钟」/「12 分钟」/「不足 1 分钟」. */
@Composable
internal fun playlistDurationLabel(totalMs: Long): String {
    val totalMinutes = totalMs / 60_000
    val hours = (totalMinutes / 60).toInt()
    val minutes = (totalMinutes % 60).toInt()
    return when {
        hours > 0 -> stringResource(R.string.playlists_duration_hm, hours, minutes)
        minutes > 0 -> stringResource(R.string.playlists_duration_m, minutes)
        else -> stringResource(R.string.playlists_duration_lt_minute)
    }
}

internal fun previewPlaylistSong(uri: String, title: String, artist: String?, durationMs: Long) = Song(
    uri = uri,
    title = title,
    artist = artist,
    durationMs = durationMs,
    format = MidiFileFormat.entries.first(),
    trackCount = 4,
    timeDiv = 480,
)

internal fun previewPlaylistsState(): PlaylistsUiState {
    val songs = listOf(
        previewPlaylistSong("content://demo/a.mid", "Canon in D", "Pachelbel", 312_000),
        previewPlaylistSong("content://demo/b.mid", "Gymnopédie No.1", "Satie", 198_000),
        previewPlaylistSong("content://demo/c.mid", "Clair de Lune", "Debussy", 301_000),
    )
    return PlaylistsUiState(
        loaded = true,
        playlists = listOf(
            Playlist(id = 1, name = "钢琴小品", songUris = songs.map { it.uri }),
            Playlist(id = 2, name = "睡前", songUris = listOf(songs[1].uri)),
            Playlist(id = 3, name = "新建列表"),
        ),
        songsByUri = songs.associateBy { it.uri },
    )
}

@Preview(showBackground = true)
@Composable
private fun PlaylistsScreenPreview() {
    MidiPigeonTheme(darkTheme = false, dynamicColor = false) {
        PlaylistsScreenContent(state = previewPlaylistsState())
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaylistsScreenEmptyPreview() {
    MidiPigeonTheme(darkTheme = true, dynamicColor = false) {
        PlaylistsScreenContent(state = PlaylistsUiState(loaded = true))
    }
}
