// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.synth

import android.content.Context
import android.media.AudioManager
import dagger.hilt.android.qualifiers.ApplicationContext
import io.geekpigeon.midiplayer.core.midi.EventTransform
import io.geekpigeon.midiplayer.core.midi.MidiEvent
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 契约 B 的 native 实现（T1.1）：薄封装 `NativeEngine`（契约 C JNI 边界）。
 *
 * - 单例（Hilt `@Singleton`，见 [SynthModule]）；换音色库先 `unloadSoundfont()`
 *   再 `loadSoundfont()`（契约 B 实现事实）。
 * - `positionMs`：≥10Hz 轮询 `mp_get_position_ms()` 发布到 StateFlow
 *   （契约 B 实现事实）。
 * - `pcmFeed`：~60Hz 轮询 `mp_read_pcm` 取环形缓冲块；仅在有订阅者时读取。
 *   `startFrame` 为本次进程内引擎实例的累计帧号（可视化横轴时钟）。
 * - `setTranspose`：JNI 无对应入口（契约 C 冻结），实现为在 Kotlin 侧用
 *   `EventTransform.transpose` 重变换已 `prepare` 的事件流并重新提交，
 *   保持当前播放位置（打击乐豁免默认生效，契约 A 补充）。
 * - `setChannel`：SOLO 在 Kotlin 侧求值为 effective mute 后下发（plan §5）。
 * - 采样率：AudioManager 输出采样率，取不到回退 44100（PcmBlock 元数据用）。
 */
@Singleton
class NativeSynthEngine @Inject constructor(
    @ApplicationContext context: Context,
) : SynthEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val sampleRate: Int =
        (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)
            ?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
            ?.takeIf { it > 0 }
            ?: FALLBACK_SAMPLE_RATE

    private val _positionMs = MutableStateFlow(0L)
    override val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _pcmFeed = MutableSharedFlow<PcmBlock>(
        extraBufferCapacity = PCM_FEED_BUFFER,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    override val pcmFeed: Flow<PcmBlock> = _pcmFeed.asSharedFlow()

    @Volatile private var preparedEvents: List<MidiEvent> = emptyList()
    @Volatile private var transposeSemis: Int = 0
    @Volatile private var soundFontLoaded: Boolean = false

    /**
     * 重新提交事件流期间（submit 会把 native 位置归零再 seek 回来）对外
     * 报告的位置覆盖值；≥0 时 positionMs 轮询不再读 native（避免 UI 看到
     * 一帧 0 导致瀑布/进度抽搐。
     */
    @Volatile private var positionOverrideMs: Long = -1L

    private val channels = ConcurrentHashMap<Int, ChannelParams>()

    init {
        check(NativeEngine.mp_engine_init()) { "mp_engine_init() failed" }
        scope.launch {
            while (isActive) {
                delay(POSITION_POLL_MS)
                val override = positionOverrideMs
                val pos = if (override >= 0) {
                    override
                } else {
                    runCatching { NativeEngine.mp_get_position_ms() }.getOrNull() ?: break
                }
                _positionMs.value = pos
            }
        }
        scope.launch {
            val buf = FloatArray(PCM_MAX_FRAMES * 2) // interleaved stereo
            var startFrame = 0L
            while (isActive) {
                delay(PCM_POLL_MS)
                if (_pcmFeed.subscriptionCount.value == 0) continue
                val frames = runCatching { NativeEngine.mp_read_pcm(buf) }.getOrNull() ?: break
                if (frames <= 0) continue
                _pcmFeed.tryEmit(PcmBlock(buf.copyOf(frames * 2), frames, startFrame, sampleRate))
                startFrame += frames
            }
        }
    }

    override fun loadSoundfont(path: String): Result<Unit> = runCatching {
        check(NativeEngine.mp_load_sf(path)) { "mp_load_sf($path) returned false" }
        soundFontLoaded = true
    }

    override fun unloadSoundfont() {
        runCatching { NativeEngine.mp_all_notes_off() }
        soundFontLoaded = false
        // 契约 C 无 sfunload 入口：fluid_synth_sfload 本身即替换语义，
        // 下次 loadSoundfont 直接覆盖。
    }

    override fun prepare(events: List<MidiEvent>) {
        preparedEvents = events
        NativeEngine.mp_submit_events(EventPacker.pack(transformedEvents()))
    }

    override fun play() {
        NativeEngine.mp_play()
    }

    override fun pause() {
        NativeEngine.mp_all_notes_off()
        NativeEngine.mp_pause()
    }

    override fun seekTo(ms: Long) {
        NativeEngine.mp_all_notes_off()
        NativeEngine.mp_seek_ms(ms.coerceAtLeast(0L))
    }

    override fun setTempoScale(x: Float) {
        NativeEngine.mp_set_tempo_scale(x)
    }

    override fun setTranspose(semitones: Int) {
        transposeSemis = semitones
        resubmitPreservingPosition()
    }

    @Volatile private var transposeDrums = false

    override fun setTransposePolicy(applyToDrums: Boolean) {
        transposeDrums = applyToDrums
        if (transposeSemis != 0) resubmitPreservingPosition()
    }

    override fun sendLiveEvent(event: MidiEvent) {
        if (event.type == io.geekpigeon.midiplayer.core.midi.EventType.SYSEX) return
        NativeEngine.mp_submit_live(EventPacker.pack(listOf(event)))
    }

    override fun setChannel(
        ch: Int,
        mute: Boolean,
        solo: Boolean,
        volume: Int,
        pan: Int,
        programOverride: Int?,
    ) {
        if (ch !in 0..15) return
        channels[ch] = ChannelParams(mute, solo, volume, pan, programOverride)
        applyChannel(ch)
    }

    override fun setReverb(room: Float, damp: Float, level: Float) {
        NativeEngine.mp_cc(FX_CHANNEL, CTL_REVERB_ROOM, unitToByte(room))
        NativeEngine.mp_cc(FX_CHANNEL, CTL_REVERB_DAMP, unitToByte(damp))
        NativeEngine.mp_cc(FX_CHANNEL, CTL_REVERB_LEVEL, unitToByte(level))
    }

    override fun setChorus(voices: Int, level: Float) {
        NativeEngine.mp_cc(FX_CHANNEL, CTL_CHORUS_VOICES, voices.coerceIn(0, 127))
        NativeEngine.mp_cc(FX_CHANNEL, CTL_CHORUS_LEVEL, unitToByte(level))
    }

    override fun setEq(bands: FloatArray) {
        bands.take(10).forEachIndexed { band, db ->
            NativeEngine.mp_cc(FX_CHANNEL, CTL_EQ_BASE + band, dbToByte(db))
        }
    }

    override fun setMasterVolume(volume: Float) {
        NativeEngine.mp_set_master_gain(volume)
    }

    override fun renderOffline(outPath: String, format: RenderFormat): Result<Unit> = runCatching {
        val rc = NativeEngine.mp_render_offline(outPath, format.ordinal) // 0=WAV 1=OGG
        check(rc == 0) { "mp_render_offline returned $rc" }
    }

    override fun renderOfflineIsolated(
        events: List<MidiEvent>,
        outPath: String,
        format: RenderFormat,
    ): Result<Unit> = runCatching {
        val rc = NativeEngine.mp_render_offline_isolated(
            EventPacker.pack(events), outPath, format.ordinal,
        )
        check(rc == 0) { "mp_render_offline_isolated returned $rc" }
    }

    // ---- internals ----

    private data class ChannelParams(
        val mute: Boolean = false,
        val solo: Boolean = false,
        val volume: Int = 100,
        val pan: Int = 64,
        val programOverride: Int? = null,
    )

    /** SOLO 求值：任一 solo 生效时，非 solo 通道等效静音（plan §5）。 */
    private fun applyChannel(ch: Int) {
        val p = channels[ch] ?: ChannelParams()
        val anySolo = channels.values.any { it.solo }
        val effectiveMute = p.mute || (anySolo && !p.solo)
        NativeEngine.mp_cc(ch, CTL_MUTE, if (effectiveMute) 1 else 0)
        NativeEngine.mp_cc(ch, CC_VOLUME, p.volume.coerceIn(0, 127))
        NativeEngine.mp_cc(ch, CC_PAN, p.pan.coerceIn(0, 127))
        NativeEngine.mp_cc(ch, CTL_PROGRAM_OVERRIDE, p.programOverride?.coerceIn(0, 127) ?: 255)
    }

    private fun transformedEvents(): List<MidiEvent> {
        val base = preparedEvents
        return if (transposeSemis == 0) base
        else EventTransform.transpose(base, transposeSemis, applyToDrums = transposeDrums)
    }

    private fun resubmitPreservingPosition() {
        if (preparedEvents.isEmpty()) return
        val pos = NativeEngine.mp_get_position_ms()
        positionOverrideMs = pos
        try {
            NativeEngine.mp_submit_events(EventPacker.pack(transformedEvents()))
            NativeEngine.mp_seek_ms(pos)
        } finally {
            positionOverrideMs = -1L
        }
    }

    private fun unitToByte(x: Float): Int = (x.coerceIn(0f, 1f) * 127f).roundToInt()

    private fun dbToByte(db: Float): Int =
        ((db.coerceIn(-12f, 12f) + 12f) / 24f * 127f).roundToInt()

    companion object {
        private const val FALLBACK_SAMPLE_RATE = 44100
        private const val POSITION_POLL_MS = 100L // ≥10Hz（契约 B）
        private const val PCM_POLL_MS = 16L // ~60Hz（契约 B）
        private const val PCM_MAX_FRAMES = 2048
        private const val PCM_FEED_BUFFER = 4

        private const val FX_CHANNEL = 0
        private const val CC_VOLUME = 7
        private const val CC_PAN = 10
        private const val CTL_MUTE = 0x70
        private const val CTL_PROGRAM_OVERRIDE = 0x71
        private const val CTL_REVERB_ROOM = 0x72
        private const val CTL_REVERB_DAMP = 0x73
        private const val CTL_REVERB_LEVEL = 0x74
        private const val CTL_CHORUS_VOICES = 0x75
        private const val CTL_CHORUS_LEVEL = 0x76
        private const val CTL_EQ_BASE = 0x80
    }
}
