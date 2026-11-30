// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.data.saf.SafTreePermission
import io.geekpigeon.midiplayer.core.model.MidiFileFormat
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme

/**
 * T2.2 library page: 全部/专辑/艺术家/文件夹 four tabs plus 收藏/最近播放
 * filters (plan §8.3) on top of the T2.1 [LibraryRepository].
 *
 * [onSongSelected] carries the picked song URI to the player; [onSongDetail]
 * opens the T2.3 metadata detail page. Both default to no-ops so previews and
 * pre-integration runs work — :app wiring is the orchestrator's job.
 */
@Composable
fun LibraryScreen(
    onSongSelected: (String) -> Unit = {},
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
        onSongClick = { song ->
            viewModel.markPlayed(song)
            onSongSelected(song.uri)
        },
        onSongDetailClick = { song -> onSongDetail(song.uri) },
        onToggleFavorite = viewModel::toggleFavorite,
        showFilename = showFilename,
        onToggleFilenameClick = viewModel::toggleFilenameDisplay,
    )
}

private data class LibraryTab(@StringRes val labelRes: Int, val icon: ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryScreenContent(
    state: LibraryUiState,
    onGrantTreeClick: () -> Unit,
    onSyncClick: () -> Unit,
    onSongClick: (Song) -> Unit,
    onSongDetailClick: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    showFilename: Boolean = false,
    onToggleFilenameClick: () -> Unit = {},
) {
    val tabs = listOf(
        LibraryTab(R.string.library_tab_all, Icons.Filled.MusicNote),
        LibraryTab(R.string.library_tab_albums, Icons.Filled.Album),
        LibraryTab(R.string.library_tab_artists, Icons.Filled.Person),
        LibraryTab(R.string.library_tab_folders, Icons.Filled.Folder),
    )
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showFavorites by rememberSaveable { mutableStateOf(false) }
    var showRecent by rememberSaveable { mutableStateOf(false) }
    var expandedGroup by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.library_title)) },
                actions = {
                    if (state.hasGrantedTree) {
                        IconButton(onClick = onSyncClick, enabled = !state.isScanning) {
                            Icon(
                                Icons.Filled.Sync,
                                contentDescription = stringResource(R.string.library_sync),
                            )
                        }
                    }
                    IconButton(onClick = onGrantTreeClick) {
                        Icon(
                            Icons.Filled.Folder,
                            contentDescription = stringResource(R.string.library_grant),
                        )
                    }
                },
            )
        },
    ) { padding ->
        if (!state.hasGrantedTree) {
            GrantEmptyView(onGrantTreeClick, Modifier.padding(padding))
            return@Scaffold
        }

        Column(modifier = Modifier.padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { index, tab ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = {
                            selectedTab = index
                            showFavorites = false
                            showRecent = false
                            expandedGroup = null
                        },
                        text = { Text(stringResource(tab.labelRes), maxLines = 1) },
                        icon = { Icon(tab.icon, contentDescription = null) },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = showFavorites,
                    onClick = {
                        showFavorites = !showFavorites
                        if (showFavorites) showRecent = false
                    },
                    label = {
                        Text(
                            stringResource(
                                R.string.library_chip_favorites,
                                state.favorites.size,
                            ),
                        )
                    },
                )
                FilterChip(
                    selected = showRecent,
                    onClick = {
                        showRecent = !showRecent
                        if (showRecent) showFavorites = false
                    },
                    label = {
                        Text(
                            stringResource(
                                R.string.library_chip_recent,
                                state.recent.size,
                            ),
                        )
                    },
                )
                FilterChip(
                    selected = showFilename,
                    onClick = onToggleFilenameClick,
                    label = { Text(stringResource(R.string.library_chip_filename)) },
                )
            }

            if (state.isScanning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = stringResource(R.string.library_scan_found, state.scanFound),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            state.lastSync?.let { stats ->
                Text(
                    text = stringResource(
                        R.string.library_sync_summary,
                        stats.added, stats.updated, stats.removed, stats.failed,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            when {
                showFavorites -> SongList(
                    songs = state.favorites,
                    emptyText = stringResource(R.string.library_empty_favorites),
                    onSongClick = onSongClick,
                    onSongDetailClick = onSongDetailClick,
                    onToggleFavorite = onToggleFavorite,
                    showFilename = showFilename,
                )

                showRecent -> SongList(
                    songs = state.recent,
                    emptyText = stringResource(R.string.library_empty_recent),
                    onSongClick = onSongClick,
                    onSongDetailClick = onSongDetailClick,
                    onToggleFavorite = onToggleFavorite,
                    showFilename = showFilename,
                )

                selectedTab == 0 -> SongList(
                    songs = state.songs,
                    emptyText = stringResource(R.string.library_empty),
                    onSongClick = onSongClick,
                    onSongDetailClick = onSongDetailClick,
                    onToggleFavorite = onToggleFavorite,
                    showFilename = showFilename,
                )

                else -> GroupList(
                    groups = when (selectedTab) {
                        1 -> state.albums
                        2 -> state.artists
                        else -> state.folders
                    },
                    songs = state.songs,
                    expandedKey = expandedGroup,
                    onGroupToggle = { key ->
                        expandedGroup = if (expandedGroup == key) null else key
                    },
                    onSongClick = onSongClick,
                    onSongDetailClick = onSongDetailClick,
                    onToggleFavorite = onToggleFavorite,
                    showFilename = showFilename,
                )
            }
        }
    }
}

@Composable
private fun GrantEmptyView(onGrantTreeClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.library_grant_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.library_grant_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        Button(onClick = onGrantTreeClick) {
            Text(stringResource(R.string.library_grant_button))
        }
    }
}

@Composable
private fun SongList(
    songs: List<Song>,
    emptyText: String,
    onSongClick: (Song) -> Unit,
    onSongDetailClick: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    showFilename: Boolean,
) {
    if (songs.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn {
        items(songs, key = { it.uri }) { song ->
            SongListItem(
                song = song,
                onClick = { onSongClick(song) },
                onDetailClick = { onSongDetailClick(song) },
                onToggleFavorite = onToggleFavorite,
                headlineText = if (showFilename) songFilename(song) else song.title,
            )
            HorizontalDivider()
        }
    }
}

/**
 * Album/artist/folder tab content: group headers expand inline into their
 * songs (self-contained; adding nested nav routes is an :app-level decision).
 */
@Composable
private fun GroupList(
    groups: List<LibraryGroup>,
    songs: List<Song>,
    expandedKey: String?,
    onGroupToggle: (String) -> Unit,
    onSongClick: (Song) -> Unit,
    onSongDetailClick: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    showFilename: Boolean,
) {
    if (groups.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.library_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn {
        groups.forEach { group ->
            item(key = "group:${group.key}") {
                ListItem(
                    headlineContent = {
                        Text(group.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    supportingContent = {
                        Text(stringResource(R.string.library_song_count, group.count))
                    },
                    trailingContent = {
                        Icon(
                            imageVector = if (expandedKey == group.key) {
                                Icons.Filled.ExpandLess
                            } else {
                                Icons.Filled.ExpandMore
                            },
                            contentDescription = null,
                        )
                    },
                    modifier = Modifier.clickable { onGroupToggle(group.key) },
                )
            }
            if (expandedKey == group.key) {
                val groupSongs = songs.filter { song ->
                    when {
                        song.album != null && song.album == group.key -> true
                        song.artist != null && song.artist == group.key -> true
                        else -> song.folderUri == group.key
                    }
                }
                items(groupSongs, key = { "child:${it.uri}" }) { song ->
                    SongListItem(
                        song = song,
                        onClick = { onSongClick(song) },
                        onDetailClick = { onSongDetailClick(song) },
                        onToggleFavorite = onToggleFavorite,
                        headlineText = if (showFilename) songFilename(song) else song.title,
                    )
                }
            }
            item(key = "divider:${group.key}") { HorizontalDivider() }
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
private fun LibraryScreenPreview() {
    val songs = listOf(
        previewSong(1, "Canon in D", album = "Classics", artist = "Pachelbel"),
        previewSong(2, "Turkish March", album = "Classics", artist = "Mozart"),
        previewSong(3, "无专辑曲目"),
    )
    MidiPigeonTheme {
        LibraryScreenContent(
            state = LibraryUiState(
                hasGrantedTree = true,
                songs = songs,
                favorites = songs.filter { it.isFavorite },
                recent = songs.take(2),
            ),
            onGrantTreeClick = {},
            onSyncClick = {},
            onSongClick = {},
            onSongDetailClick = {},
            onToggleFavorite = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LibraryGrantPreview() {
    MidiPigeonTheme {
        LibraryScreenContent(
            state = LibraryUiState(hasGrantedTree = false),
            onGrantTreeClick = {},
            onSyncClick = {},
            onSongClick = {},
            onSongDetailClick = {},
            onToggleFavorite = {},
        )
    }
}
