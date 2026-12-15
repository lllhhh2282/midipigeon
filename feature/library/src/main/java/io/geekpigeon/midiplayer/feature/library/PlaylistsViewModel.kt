// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.geekpigeon.midiplayer.core.data.DisplayPrefs
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.model.Playlist
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.model.SongDisplayName
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Playlists tab / playlist detail state. [loaded] distinguishes "no data yet" from
 * "playlist really missing" so the detail page only pops itself after the first emission.
 */
data class PlaylistsUiState(
    val loaded: Boolean = false,
    val playlists: List<Playlist> = emptyList(),
    val songsByUri: Map<String, Song> = emptyMap(),
    val showFilename: Boolean = false,
) {
    fun playlist(id: Long): Playlist? = playlists.firstOrNull { it.id == id }

    /** Sum of known song durations (songs no longer in the library count as 0). */
    fun totalDurationMs(playlist: Playlist): Long =
        playlist.songUris.sumOf { songsByUri[it]?.durationMs ?: 0L }

    fun displayTitle(uri: String): String = SongDisplayName.resolve(
        uri = uri,
        songTitle = songsByUri[uri]?.title,
        showFilename = showFilename,
    )
}

/**
 * Plain (non-Hilt) ViewModel for the playlists tab and playlist detail page; constructed via
 * `viewModel(key = ...) { PlaylistsViewModel(...) }`.
 */
class PlaylistsViewModel(
    private val repository: LibraryRepository,
    appContext: Context,
) : ViewModel() {

    val uiState: StateFlow<PlaylistsUiState> = combine(
        repository.observePlaylists(),
        repository.observeSongs(),
        DisplayPrefs.observeShowFilename(appContext),
    ) { playlists, songs, showFilename ->
        PlaylistsUiState(
            loaded = true,
            playlists = playlists,
            songsByUri = songs.associateBy { it.uri },
            showFilename = showFilename,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PlaylistsUiState(showFilename = DisplayPrefs.isShowFilename(appContext)),
    )

    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.createPlaylist(name = name) }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch { repository.renamePlaylist(playlistId, newName) }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch { repository.deletePlaylist(playlistId) }
    }

    fun removeSong(playlistId: Long, orderIndex: Int) {
        viewModelScope.launch { repository.removeSongFromPlaylist(playlistId, orderIndex) }
    }

    /** Undo for [removeSong]: re-append [songUri] and move it back to [orderIndex]. */
    fun restoreSong(playlistId: Long, songUri: String, orderIndex: Int) {
        viewModelScope.launch {
            repository.addSongsToPlaylist(playlistId, listOf(songUri))
            val size = repository.observePlaylists().first()
                .firstOrNull { it.id == playlistId }?.songCount ?: return@launch
            val last = size - 1
            val target = orderIndex.coerceIn(0, last)
            if (target != last) repository.moveSongInPlaylist(playlistId, last, target)
        }
    }

    fun moveSong(playlistId: Long, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch { repository.moveSongInPlaylist(playlistId, fromIndex, toIndex) }
    }

    fun markPlayed(uri: String) {
        viewModelScope.launch { repository.markPlayed(uri) }
    }
}
