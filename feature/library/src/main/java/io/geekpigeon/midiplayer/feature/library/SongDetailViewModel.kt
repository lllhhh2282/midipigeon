// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.geekpigeon.midiplayer.core.data.DisplayPrefs
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.model.Playlist
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.model.TrackInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Extended song metadata as surfaced by :core:data's [LibraryRepository.observeSongDetail].
 */
data class SongMetadata(
    val lyricsLines: List<String> = emptyList(),
    val copyright: String? = null,
    /** (分子, 分母), e.g. 4 to 4. */
    val timeSignature: Pair<Int, Int>? = null,
    /** (升/降号数, 大调=true) — contract A's keySignature. */
    val keySignature: Pair<Int, Boolean>? = null,
)

data class SongDetailUiState(
    val song: Song? = null,
    val tracks: List<TrackInfo> = emptyList(),
    val metadata: SongMetadata = SongMetadata(),
    val playlists: List<Playlist> = emptyList(),
    val showFilename: Boolean = false,
)

/**
 * T2.3 detail page ViewModel + playlist assignment + global filename display preference.
 */
class SongDetailViewModel(
    private val repository: LibraryRepository,
    private val songUri: String,
    showFilenameFlow: StateFlow<Boolean> = MutableStateFlow(false),
) : ViewModel() {

    val uiState: StateFlow<SongDetailUiState> = combine(
        repository.observeSong(songUri),
        repository.observeTracks(songUri),
        repository.observeSongDetail(songUri),
        repository.observePlaylists(),
        showFilenameFlow,
    ) { song, tracks, detail, playlists, showFilename ->
        SongDetailUiState(
            song = song ?: detail?.song,
            tracks = tracks,
            metadata = SongMetadata(
                lyricsLines = detail?.lyricsLines ?: emptyList(),
                copyright = detail?.copyright,
                timeSignature = detail?.timeSignature,
                keySignature = detail?.keySignature,
            ),
            playlists = playlists,
            showFilename = showFilename,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SongDetailUiState(),
    )

    fun toggleFavorite() {
        val song = uiState.value.song ?: return
        viewModelScope.launch { repository.setFavorite(song.uri, !song.isFavorite) }
    }

    fun setRating(rating: Int) {
        viewModelScope.launch { repository.setRating(songUri, rating) }
    }

    fun markPlayed() {
        viewModelScope.launch { repository.markPlayed(songUri) }
    }

    fun addToPlaylist(playlistId: Long) {
        viewModelScope.launch { repository.addSongsToPlaylist(playlistId, listOf(songUri)) }
    }

    fun createPlaylistWithSong(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.createPlaylist(name = name, songUris = listOf(songUri)) }
    }
}
