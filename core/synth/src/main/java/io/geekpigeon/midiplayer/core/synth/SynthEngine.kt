// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.synth

import io.geekpigeon.midiplayer.core.midi.MidiEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Frozen contract B — see docs/CONTRACTS.md.
 *
 * The interface is owned by the orchestrator as the parallel-development anchor;
 * W-playback (:core:playback) provides the singleton implementation and the
 * Hilt binding in a later milestone. UI tracks code against this contract
 * with fakes until then.
 */
enum class RenderFormat { WAV, OGG }

data class PcmBlock(
    val samples: FloatArray,   // interleaved stereo (2 x frames)
    val frames: Int,
    val startFrame: Long,      // absolute frame index since play start
    val sampleRate: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PcmBlock) return false
        return frames == other.frames && startFrame == other.startFrame &&
            sampleRate == other.sampleRate && samples.contentEquals(other.samples)
    }

    override fun hashCode(): Int {
        var result = samples.contentHashCode()
        result = 31 * result + frames
        result = 31 * result + startFrame.hashCode()
        result = 31 * result + sampleRate
        return result
    }
}

interface SynthEngine {
    fun loadSoundfont(path: String): Result<Unit>
    fun unloadSoundfont()
    fun prepare(events: List<MidiEvent>)      // flattened, transform-applied, SYSEX-free
    fun play()
    fun pause()
    fun seekTo(ms: Long)
    fun setTempoScale(x: Float)
    fun setTranspose(semitones: Int)          // drum exemption applied in transform layer
    fun setTransposePolicy(applyToDrums: Boolean)  // P6 setting "transpose affects drums", default false
    fun sendLiveEvent(event: MidiEvent)       // P4 live injection (MIDI IO input), immediate
    fun setChannel(
        ch: Int,
        mute: Boolean,
        solo: Boolean,
        volume: Int,
        pan: Int,
        programOverride: Int?,
    )
    fun setReverb(room: Float, damp: Float, level: Float)
    fun setChorus(voices: Int, level: Float)
    fun setEq(bands: FloatArray)              // 10 band gains in dB (-12..+12)
    fun setMasterVolume(volume: Float)        // P6 主音量 0..2（1=原始电平）

    fun renderOffline(outPath: String, format: RenderFormat): Result<Unit>

    /**
     * P6 新增：快照隔离离线渲染——渲染 [events]（从 0 开始），调用前后活跃的
     * 事件流/播放位置/通道状态保持一致，在播歌曲不中断、不归零。导出场景专用。
     */
    fun renderOfflineIsolated(events: List<MidiEvent>, outPath: String, format: RenderFormat): Result<Unit>

    val positionMs: StateFlow<Long>
    val pcmFeed: Flow<PcmBlock>
}
