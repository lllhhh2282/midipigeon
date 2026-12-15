// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.data.saf.SafTreePermission
import io.geekpigeon.midiplayer.core.model.Playlist
import io.geekpigeon.midiplayer.core.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

/** One browsable group on the album / artist / folder tabs. */
data class LibraryGroup(
    /** Stable identity: album/artist name, or the folder URI for folders. */
    val key: String,
    /** User-facing label (folder URIs are shortened to their last segment). */
    val name: String,
    val count: Int,
)

/**
 * T2.2 library page state. Group lists are derived from the flat song list so
 * the four tabs stay consistent with the ALL tab without extra DAO queries.
 */
data class LibraryUiState(
    val hasGrantedTree: Boolean = false,
    val isScanning: Boolean = false,
    val scanFound: Int = 0,
    val lastSync: LibraryRepository.SyncStats? = null,
    val songs: List<Song> = emptyList(),
    val favorites: List<Song> = emptyList(),
    val recent: List<Song> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    /** False until the first database emission, so pages can avoid flashing an empty state. */
    val isLoaded: Boolean = true,
) {
    val albums: List<LibraryGroup>
        get() = songs.mapNotNull { it.album }
            .groupBy { it }
            .map { (name, list) -> LibraryGroup(name, name, list.size) }
            .sortedBy { it.name.lowercase() }

    val artists: List<LibraryGroup>
        get() = songs.mapNotNull { it.artist }
            .groupBy { it }
            .map { (name, list) -> LibraryGroup(name, name, list.size) }
            .sortedBy { it.name.lowercase() }

    val folders: List<LibraryGroup>
        get() = songs.mapNotNull { it.folderUri }
            .groupBy { it }
            .map { (uri, list) -> LibraryGroup(uri, folderDisplayName(uri), list.size) }
            .sortedBy { it.name.lowercase() }
}

/**
 * T2.2/T2.3 library ViewModel + custom playlists CRUD.
 */
class LibraryViewModel(
    private val repository: LibraryRepository,
    private val saf: SafTreePermission,
    private val uiPrefs: UiPrefs,
) : ViewModel() {

    private data class ScanState(
        val hasGrantedTree: Boolean,
        val active: Boolean = false,
        val found: Int = 0,
        val lastSync: LibraryRepository.SyncStats? = null,
    )

    private val _scan = MutableStateFlow(ScanState(hasGrantedTree = saf.hasGrantedTree()))

    /** 全局「显示文件名」状态流（只读；开关位于设置页）。 */
    val showFilename: StateFlow<Boolean> = uiPrefs.showFilenameFlow

    val uiState: StateFlow<LibraryUiState> = combine(
        _scan,
        repository.observeSongs(),
        repository.observeFavorites(),
        repository.observeRecent(),
        repository.observePlaylists(),
    ) { scan, songs, favorites, recent, playlists ->
        LibraryUiState(
            hasGrantedTree = scan.hasGrantedTree,
            isScanning = scan.active,
            scanFound = scan.found,
            lastSync = scan.lastSync,
            songs = songs,
            favorites = favorites,
            recent = recent,
            playlists = playlists,
            isLoaded = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState(hasGrantedTree = saf.hasGrantedTree(), isLoaded = false),
    )

    /** Persist a tree picked via ACTION_OPEN_DOCUMENT_TREE, then sync it. */
    fun grantTree(uri: Uri) {
        saf.rememberTree(uri)
        _scan.update { it.copy(hasGrantedTree = true, lastSync = null) }
        syncLibrary()
    }

    /** Rescan the granted tree (incremental: upsert + prune, plan §7.1). */
    fun syncLibrary() {
        if (_scan.value.active) return
        val tree = saf.rememberedTree ?: return
        viewModelScope.launch {
            _scan.update { it.copy(active = true, found = 0) }
            val stats = repository.syncLibrary(tree) { found ->
                _scan.update { s -> s.copy(found = found) }
            }
            _scan.update { it.copy(active = false, lastSync = stats) }
        }
    }

    fun toggleFavorite(song: Song) {
        viewModelScope.launch { repository.setFavorite(song.uri, !song.isFavorite) }
    }

    /** Batch favorite / unfavorite (multi-select). */
    fun setFavorite(uris: List<String>, favorite: Boolean) {
        if (uris.isEmpty()) return
        viewModelScope.launch { uris.forEach { repository.setFavorite(it, favorite) } }
    }

    fun markPlayed(song: Song) {
        viewModelScope.launch { repository.markPlayed(song.uri) }
    }

    fun markPlayedUri(uri: String) {
        viewModelScope.launch { repository.markPlayed(uri) }
    }

    // ---- Custom playlists CRUD ----

    fun createPlaylist(name: String, initialSongUris: List<String> = emptyList()) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createPlaylist(name = name, songUris = initialSongUris)
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            repository.renamePlaylist(playlistId, newName)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
        }
    }

    fun addSongToPlaylist(playlistId: Long, songUri: String) {
        viewModelScope.launch {
            repository.addSongsToPlaylist(playlistId, listOf(songUri))
        }
    }

    /** Batch add (multi-select), preserving [songUris] order. */
    fun addSongsToPlaylist(playlistId: Long, songUris: List<String>) {
        if (songUris.isEmpty()) return
        viewModelScope.launch {
            repository.addSongsToPlaylist(playlistId, songUris)
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, orderIndex: Int) {
        viewModelScope.launch {
            repository.removeSongFromPlaylist(playlistId, orderIndex)
        }
    }

    fun moveSongInPlaylist(playlistId: Long, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            repository.moveSongInPlaylist(playlistId, fromIndex, toIndex)
        }
    }
}

/** Sort options for the 歌曲 view and search results. */
enum class LibrarySortOrder(@StringRes val labelRes: Int) {
    TITLE(R.string.library_sort_title),
    ARTIST(R.string.library_sort_artist),
    DURATION(R.string.library_sort_duration),
    RECENTLY_ADDED(R.string.library_sort_added),
    RATING(R.string.library_sort_rating),
    ;

    companion object {
        fun fromName(name: String?): LibrarySortOrder =
            entries.firstOrNull { it.name == name } ?: TITLE
    }
}

/**
 * Sorts songs for display. Text keys use a Chinese collator (pinyin order) and respect the
 * global filename display preference so the visible headline is what gets sorted.
 * Title / artist / duration are ascending; recently added and rating put the newest/highest first.
 */
internal fun List<Song>.sortedFor(order: LibrarySortOrder, showFilename: Boolean): List<Song> {
    val collator = Collator.getInstance(Locale.CHINESE)
    val nameOf: (Song) -> String = { if (showFilename) songFilename(it) else it.title }
    val byName = Comparator<Song> { a, b -> collator.compare(nameOf(a), nameOf(b)) }
    return when (order) {
        LibrarySortOrder.TITLE -> sortedWith(byName)
        LibrarySortOrder.ARTIST -> sortedWith(
            compareBy<Song> { it.artist.isNullOrBlank() }
                .thenComparator { a, b -> collator.compare(a.artist.orEmpty(), b.artist.orEmpty()) }
                .then(byName),
        )
        LibrarySortOrder.DURATION -> sortedWith(compareBy<Song> { it.durationMs }.then(byName))
        LibrarySortOrder.RECENTLY_ADDED -> sortedWith(compareByDescending<Song> { it.addedAt }.then(byName))
        LibrarySortOrder.RATING -> sortedWith(compareByDescending<Song> { it.rating }.then(byName))
    }
}

/**
 * Case-insensitive library search across title, artist, album and decoded file name.
 * Whitespace-separated terms must all match (each term may match a different field).
 */
internal fun List<Song>.filterByQuery(query: String): List<Song> {
    val terms = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (terms.isEmpty()) return this
    return filter { song ->
        val fields = listOfNotNull(song.title, song.artist, song.album, songFilename(song))
        terms.all { term -> fields.any { it.contains(term, ignoreCase = true) } }
    }
}
