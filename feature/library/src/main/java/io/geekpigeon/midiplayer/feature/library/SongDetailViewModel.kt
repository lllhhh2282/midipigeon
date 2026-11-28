package io.geekpigeon.midiplayer.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.data.db.AppDatabase
import io.geekpigeon.midiplayer.core.data.db.SongEntity
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.model.TrackInfo
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * §7.3 metadata as persisted by the importer (plan): lyrics are stored
 * newline-joined, time signature as "n/d", key signature as "sf:major".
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
 * T2.3 detail page ViewModel.
 *
 * Base song info, tracks, favorite and rating all go through
 * [LibraryRepository]. The §7.3 metadata columns (lyrics / copyright / time &
 * key signature) are not surfaced by the repository facade yet, so they are
 * read straight from the Room row via :core:data's public [AppDatabase].
 * Once W-data exposes a detail API this class drops its [db] dependency.
 */
class SongDetailViewModel(
    private val repository: LibraryRepository,
    private val db: AppDatabase,
    private val songUri: String,
) : ViewModel() {

    val uiState: StateFlow<SongDetailUiState> = combine(
        repository.observeSong(songUri),
        repository.observeTracks(songUri),
        db.songDao().observeByUri(songUri),
    ) { song, tracks, entity ->
        SongDetailUiState(
            song = song,
            tracks = tracks,
            metadata = entity.toMetadata(),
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

    private fun SongEntity?.toMetadata(): SongMetadata {
        if (this == null) return SongMetadata()
        return SongMetadata(
            lyricsLines = lyrics?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }
                ?: emptyList(),
            copyright = copyright,
            timeSignature = timeSignature?.let { raw ->
                val n = raw.substringBefore('/').toIntOrNull()
                val d = raw.substringAfter('/', "").toIntOrNull()
                if (n != null && d != null) n to d else null
            },
            keySignature = keySignature?.let { raw ->
                val sf = raw.substringBefore(':').toIntOrNull()
                val major = raw.substringAfter(':', "true").toBooleanStrictOrNull()
                if (sf != null && major != null) sf to major else null
            },
        )
    }
}
