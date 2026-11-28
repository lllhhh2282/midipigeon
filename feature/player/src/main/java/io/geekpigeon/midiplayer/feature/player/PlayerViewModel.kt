package io.geekpigeon.midiplayer.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.geekpigeon.midiplayer.core.model.PlaybackState
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import io.geekpigeon.midiplayer.core.synth.SynthEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * UI-facing snapshot for the player screen.
 *
 * [playback] is the :core:model domain state enriched with the engine's live
 * position (contract B [SynthEngine.positionMs]). Title resolution from the
 * library database lands with :core:data (T2.x); until then a loaded song is
 * identified by the last URI segment.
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
 * T1.4 player page ViewModel — consumes frozen contract B ([SynthEngine])
 * directly. The real engine singleton + Hilt binding are delivered by
 * W-playback (T1.1/T1.2); until then the screen builds this ViewModel with a
 * [FakeSynthEngine] default (see PlayerScreen). Not annotated @HiltViewModel
 * on purpose: :app already aggregates Hilt view models app-wide, and a
 * SynthEngine @Inject binding does not exist yet — annotating now would break
 * :app compilation. Switch to @HiltViewModel + hiltViewModel() once the
 * :core:playback binding lands.
 */
class PlayerViewModel(
    private val synthEngine: SynthEngine,
) : ViewModel() {

    private val _playbackState = MutableStateFlow(PlaybackState())

    /** Engine truth (positionMs) merged over the locally tracked status. */
    val uiState: StateFlow<PlayerUiState> =
        combine(_playbackState, synthEngine.positionMs) { state, positionMs ->
            PlayerUiState(playback = state.copy(positionMs = positionMs))
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlayerUiState(),
        )

    fun togglePlayPause() {
        if (uiState.value.isPlaying) pause() else play()
    }

    fun play() {
        synthEngine.play()
        _playbackState.update { it.copy(status = PlaybackStatus.PLAYING) }
    }

    fun pause() {
        synthEngine.pause()
        _playbackState.update { it.copy(status = PlaybackStatus.PAUSED) }
    }

    fun seekTo(ms: Long) {
        synthEngine.seekTo(ms)
        _playbackState.update { it.copy(positionMs = ms) }
    }

    /** Restarts the current song; queue navigation arrives with :core:playback. */
    fun skipToPrevious() = seekTo(0L)

    /** Play-queue stepping is owned by :core:playback (T1.2); no-op until wired. */
    fun skipToNext() = Unit
}
