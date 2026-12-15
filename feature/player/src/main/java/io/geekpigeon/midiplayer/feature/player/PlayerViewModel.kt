// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.player

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.geekpigeon.midiplayer.core.data.DisplayPrefs
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.midi.MidiEvent
import io.geekpigeon.midiplayer.core.model.PlaybackState
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import io.geekpigeon.midiplayer.core.model.Playlist
import io.geekpigeon.midiplayer.core.model.RepeatMode
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.model.SongDisplayName
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import io.geekpigeon.midiplayer.core.synth.PcmBlock
import io.geekpigeon.midiplayer.core.synth.SynthEngine
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Resolved display item for one row in the live playback queue. */
data class QueueDisplayItem(
    val index: Int,
    val uri: String,
    val title: String,
    val subtitle: String? = null,
    val durationMs: Long? = null,
    val isCurrent: Boolean = false,
)

/**
 * UI-facing snapshot for the player screen, combining live engine playback state,
 * reactive queue items (respecting global filename preference), and saved playlists.
 */
data class PlayerUiState(
    val playback: PlaybackState = PlaybackState(),
    val resolvedTitle: String? = null,
    val resolvedSubtitle: String? = null,
    val queueItems: List<QueueDisplayItem> = emptyList(),
    val currentQueueIndex: Int = -1,
    val playlists: List<Playlist> = emptyList(),
    val showFilename: Boolean = false,
) {
    val isPlaying: Boolean
        get() = playback.status == PlaybackStatus.PLAYING

    val songTitle: String?
        get() = resolvedTitle
            ?: playback.currentSongUri?.let(SongDisplayName::filenameFromUri)
            ?: queueItems.getOrNull(currentQueueIndex)?.title
}

@HiltViewModel
class PlayerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val controller: PlaybackController,
    synthEngine: SynthEngine,
) : ViewModel() {

    private val libraryRepository: LibraryRepository = LibraryRepository.create(appContext)

    /** Controller truth + reactive queue + Room titles + global filename preference + saved playlists. */
    val uiState: StateFlow<PlayerUiState> = combine(
        controller.state,
        controller.queueState,
        libraryRepository.observeSongs(),
        libraryRepository.observePlaylists(),
        DisplayPrefs.observeShowFilename(appContext),
    ) { playback, queueState, songs, playlists, showFilename ->
        val byUri: Map<String, Song> = songs.associateBy { it.uri }
        val activeUri = playback.currentSongUri ?: queueState.currentUri
        val activeSong = activeUri?.let(byUri::get)
        val queueDisplay = queueState.items.mapIndexed { index, uri ->
            val song = byUri[uri]
            QueueDisplayItem(
                index = index,
                uri = uri,
                title = SongDisplayName.resolve(uri = uri, songTitle = song?.title, showFilename = showFilename),
                subtitle = song?.artist ?: song?.album,
                durationMs = song?.durationMs,
                isCurrent = index == queueState.currentIndex,
            )
        }
        val activeTitle = activeUri?.let { uri ->
            SongDisplayName.resolve(uri = uri, songTitle = activeSong?.title, showFilename = showFilename)
        }
        PlayerUiState(
            playback = playback.copy(
                repeatMode = queueState.repeatMode,
                shuffleEnabled = queueState.shuffleEnabled,
            ),
            resolvedTitle = activeTitle,
            resolvedSubtitle = activeSong?.let {
                listOfNotNull(it.artist, it.album).joinToString(" · ").ifBlank { null }
            },
            queueItems = queueDisplay,
            currentQueueIndex = queueState.currentIndex,
            playlists = playlists,
            showFilename = showFilename,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PlayerUiState(),
    )

    /** 【T3.4】Visualizer feeds: raw PCM blocks + current song's flat events. */
    val pcmFeed: Flow<PcmBlock> = synthEngine.pcmFeed
    val currentEvents: StateFlow<List<MidiEvent>> = controller.currentEvents

    /** Engine master volume, kept in the controller so it survives screen recreation. */
    val masterVolume: StateFlow<Float> = controller.masterVolume

    // ---- Display preferences ----

    fun toggleShowFilename() {
        DisplayPrefs.setShowFilename(appContext, !DisplayPrefs.isShowFilename(appContext))
    }

    // ---- Playback & queue commands ----

    fun openSong(uri: String) = controller.openSong(uri)

    fun playQueue(uris: List<String>, startIndex: Int = 0, shuffle: Boolean? = null) =
        controller.playQueue(uris = uris, startIndex = startIndex, shuffle = shuffle)

    fun playAtIndex(index: Int) = controller.playAtIndex(index)

    fun enqueueNext(uri: String) = controller.enqueueNext(uri)

    fun enqueueEnd(uri: String) = controller.enqueueEnd(uri)

    fun removeFromQueue(index: Int) = controller.removeFromQueue(index)

    fun moveQueueItem(fromIndex: Int, toIndex: Int) = controller.moveQueueItem(fromIndex, toIndex)

    fun clearQueue() = controller.clearQueue()

    fun cycleRepeatMode() = controller.cycleRepeatMode()

    fun setRepeatMode(mode: RepeatMode) = controller.setRepeatMode(mode)

    fun toggleShuffle() = controller.toggleShuffle()

    fun togglePlayPause() = controller.toggle()
    fun play() = controller.play()
    fun pause() = controller.pause()
    fun seekTo(ms: Long) = controller.seekTo(ms)
    fun skipToPrevious() = controller.skipToPrevious()
    fun skipToNext() = controller.skipToNext()

    fun setTempoScale(x: Float) = controller.setTempoScale(x)
    fun setTranspose(semitones: Int) = controller.setTranspose(semitones)
    fun setTransposePolicy(applyToDrums: Boolean) = controller.setTransposePolicy(applyToDrums)
    fun setMasterVolume(volume: Float) = controller.setMasterVolume(volume)

    // ---- Saved playlists ----

    fun saveCurrentQueueAsPlaylist(name: String) {
        val uris = uiState.value.queueItems.map { it.uri }
        if (uris.isEmpty() || name.isBlank()) return
        viewModelScope.launch {
            libraryRepository.createPlaylist(name = name, songUris = uris)
        }
    }

    fun playPlaylist(playlist: Playlist, shuffle: Boolean = false) {
        if (playlist.songUris.isEmpty()) return
        controller.playQueue(
            uris = playlist.songUris,
            startIndex = if (shuffle) -1 else 0,
            shuffle = shuffle,
        )
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            libraryRepository.deletePlaylist(playlistId)
        }
    }

    fun setChannel(
        ch: Int,
        mute: Boolean,
        solo: Boolean,
        volume: Int,
        pan: Int,
        programOverride: Int?,
    ) = controller.setChannel(ch, mute, solo, volume, pan, programOverride)
}
