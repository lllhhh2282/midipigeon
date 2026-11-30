// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.model.TrackInfo
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * §7.3 metadata as surfaced by :core:data's [LibraryRepository.observeSongDetail]
 * (SongDetail domain model added in T2.3-补).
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
)

/**
 * T2.3 detail page ViewModel — all data through [LibraryRepository]
 * (observeSong / observeTracks / observeSongDetail); the temporary
 * AppDatabase bypass is gone after W-data shipped the detail API.
 */
class SongDetailViewModel(
    private val repository: LibraryRepository,
    private val songUri: String,
) : ViewModel() {

    val uiState: StateFlow<SongDetailUiState> = combine(
        repository.observeSong(songUri),
        repository.observeTracks(songUri),
        repository.observeSongDetail(songUri),
    ) { song, tracks, detail ->
        SongDetailUiState(
            song = song ?: detail?.song,
            tracks = tracks,
            metadata = SongMetadata(
                lyricsLines = detail?.lyricsLines ?: emptyList(),
                copyright = detail?.copyright,
                timeSignature = detail?.timeSignature,
                keySignature = detail?.keySignature,
            ),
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

    /** Feeds 最近播放 when the user plays from the detail page. */
    fun markPlayed() {
        viewModelScope.launch { repository.markPlayed(songUri) }
    }
}
