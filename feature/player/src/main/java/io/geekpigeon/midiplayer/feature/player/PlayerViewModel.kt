package io.geekpigeon.midiplayer.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.geekpigeon.midiplayer.core.model.PlaybackState
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * UI-facing snapshot for the player screen.
 *
 * [playback] is the :core:model domain state enriched with the engine's live
 * position (already merged inside [PlaybackController.state]). Title
 * resolution from the library database lands with :core:data (T2.x); until
 * then a loaded song is identified by the last URI segment.
 */
data class PlayerUiState(
    val playback: PlaybackState = PlaybackState(),
) {
    val isPlaying: Boolean
        get() = playback.status == PlaybackStatus.PLAYING

    val songTitle: String?
        get() = playback.currentSongUri
            ?.substringAfterLast('/')
            ?.substringBefore('?')
            ?.takeIf { it.isNotBlank() }
}

/**
 * T1.4 player page ViewModel — Hilt-wired against :core:playback's
 * [PlaybackController] singleton (T1.2). W-playback integration replaced the
 * pre-integration FakeSynthEngine default (T1.4); the fake stays in this
 * module for previews of lower-level components.
 */
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val controller: PlaybackController,
) : ViewModel() {

    /** Controller truth: internal status + engine positionMs merged. */
    val uiState: StateFlow<PlayerUiState> =
        controller.state.map(::PlayerUiState).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlayerUiState(),
        )

    /** Library tap-to-play entry (wired from :feature:library via NavHost). */
    fun openSong(uri: String) = controller.openSong(uri)

    fun togglePlayPause() = controller.toggle()
    fun play() = controller.play()
    fun pause() = controller.pause()
    fun seekTo(ms: Long) = controller.seekTo(ms)
    fun skipToPrevious() = controller.skipToPrevious()
    fun skipToNext() = controller.skipToNext()

    fun setTempoScale(x: Float) = controller.setTempoScale(x)
    fun setTranspose(semitones: Int) = controller.setTranspose(semitones)
    fun setChannel(
        ch: Int,
        mute: Boolean,
        solo: Boolean,
        volume: Int,
        pan: Int,
        programOverride: Int?,
    ) = controller.setChannel(ch, mute, solo, volume, pan, programOverride)
}
