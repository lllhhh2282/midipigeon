// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.player

import io.geekpigeon.midiplayer.core.midi.MidiEvent
import io.geekpigeon.midiplayer.core.synth.PcmBlock
import io.geekpigeon.midiplayer.core.synth.RenderFormat
import io.geekpigeon.midiplayer.core.synth.SynthEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Contract-B fake backing @Preview and pre-integration runs. Position advances
 * on a ticker while "playing" so the progress bar and transport reflect the
 * real StateFlow wiring; everything else is a faithful no-op.
 */
class FakeSynthEngine : SynthEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var ticker: Job? = null
    private var durationMs: Long = 180_000L

    private val _positionMs = MutableStateFlow(0L)
    override val positionMs: StateFlow<Long> = _positionMs

    override val pcmFeed: Flow<PcmBlock> = emptyFlow()

    override fun loadSoundfont(path: String): Result<Unit> = Result.success(Unit)

    override fun unloadSoundfont() = Unit

    override fun prepare(events: List<MidiEvent>) {
        durationMs = (events.lastOrNull()?.absMs ?: 0L).coerceAtLeast(60_000L)
    }

    override fun play() {
        ticker?.cancel()
        ticker = scope.launch {
            while (true) {
                delay(100)
                _positionMs.update { (it + 100).coerceAtMost(durationMs) }
            }
        }
    }

    override fun pause() {
        ticker?.cancel()
        ticker = null
    }

    override fun seekTo(ms: Long) {
        _positionMs.value = ms.coerceIn(0L, durationMs)
    }

    override fun setTempoScale(x: Float) = Unit

    override fun setTranspose(semitones: Int) = Unit

    override fun setTransposePolicy(applyToDrums: Boolean) = Unit

    override fun sendLiveEvent(event: MidiEvent) = Unit

    override fun setChannel(
        ch: Int,
        mute: Boolean,
        solo: Boolean,
        volume: Int,
        pan: Int,
        programOverride: Int?,
    ) = Unit

    override fun setReverb(room: Float, damp: Float, level: Float) = Unit

    override fun setChorus(voices: Int, level: Float) = Unit

    override fun setEq(bands: FloatArray) = Unit

    override fun setMasterVolume(volume: Float) = Unit

    override fun renderOffline(outPath: String, format: RenderFormat): Result<Unit> =
        Result.success(Unit)

    override fun renderOfflineIsolated(
        events: List<MidiEvent>,
        outPath: String,
        format: RenderFormat,
    ): Result<Unit> = Result.success(Unit)
}
