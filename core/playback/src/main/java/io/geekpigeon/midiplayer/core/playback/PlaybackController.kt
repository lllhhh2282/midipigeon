// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.geekpigeon.midiplayer.core.midi.EventType
import io.geekpigeon.midiplayer.core.midi.MidiEvent
import io.geekpigeon.midiplayer.core.midi.MidiFile
import io.geekpigeon.midiplayer.core.midi.SmfParser
import io.geekpigeon.midiplayer.core.model.PlaybackState
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import io.geekpigeon.midiplayer.core.synth.SynthEngine
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 播放编排（T1.2/T1.5）：把「打开一个 MIDI 文档」到「引擎出声」串成全链路——
 * SAF 读字节 → `SmfParser` 解析 → 扁平/排序/剔除 SYSEX → 音色库加载 →
 * `SynthEngine.prepare` → play。持有 :core:model 的 [PlaybackState]，供 UI 订阅。
 *
 * - 播放队列为进程内最小实现（T1.2 DoD：play/pause/seek/上下曲）：`openSong`
 *   追加在播放位置之后，`playQueue` 整列替换。
 * - 变速/变调直通引擎（`mp_set_tempo_scale` native 侧生效；移调走事件重变换）。
 * - SOLO/duck 在 [setChannel] 内求值 effective volume 后下发（plan §5）。
 * - 音色库解析顺序：显式路径（[setSoundFontPath]，设置项/测试注入）→
 *   `files/soundfonts/`（plan §6 落地位）→ 内置 assets `soundfonts/`
 *   （orchestrator 后续打包 FluidR3Mono 时的落地位，惰性复制到 files）。
 * - 播放完毕自动下一首：position 接近 duration 时步进。
 *
 * 前台/通知/媒体键由 [MidiPigeonMediaSessionService]（Media3）承担；音频焦点与
 * 拔耳机守护由 [PlaybackService] 持有（随会话服务绑定存活）。本类在 play 时
 * `startForegroundService` 拉起会话服务，焦点回调通过 [pause]/[setDucked] 回流。
 */
@Singleton
class PlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: SynthEngine,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(PlaybackState())
    /** UI 订阅入口：内部状态 + 引擎 positionMs 合并。 */
    val state: StateFlow<PlaybackState> =
        combine(_state, engine.positionMs) { s, pos -> s.copy(positionMs = pos) }
            .stateIn(scope, SharingStarted.Eagerly, PlaybackState())

    private val queue = mutableListOf<String>()
    private var queueIndex = -1

    private var currentFile: MidiFile? = null
    private var loadedSoundFontPath: String? = null

    /** 【T3.4 可视化】当前曲目扁平事件流（已剔除 SYSEX、absMs 排序）。 */
    private val _currentEvents = MutableStateFlow<List<MidiEvent>>(emptyList())
    val currentEvents: StateFlow<List<MidiEvent>> = _currentEvents.asStateFlow()

    @Volatile private var explicitSoundFontPath: String? = null
    @Volatile private var ducked = false

    /**
     * 【P4 输出路由】prepare 时的事件流副本回调（W-io 接线）：设置为非空后，
     * 每次成功装载曲目都会收到完整扁平事件序列（含移调/变速变换后），
     * 由订阅方自行做实时外发调度。null = 不外发。
     */
    @Volatile var eventTap: ((List<MidiEvent>) -> Unit)? = null

    init {
        scope.launch {
            state
                .distinctUntilChanged { a, b ->
                    (a.status to a.currentSongUri) == (b.status to b.currentSongUri)
                }
                .collect { s ->
                    if (s.status == PlaybackStatus.PLAYING && s.durationMs > 0 &&
                        s.positionMs >= s.durationMs - END_EPSILON_MS
                    ) {
                        skipToNext()
                    }
                }
        }
    }

    // ---- 打开 / 队列 ----

    /**
     * T1.5：SAF 单文件打开（`content://…` 或 `file://…`）。读取、解析、
     * 装载音色库、prepare；[autoPlay] 为 true（默认）时立即播放。
     */
    fun openSong(uri: String, autoPlay: Boolean = true) {
        val current = _state.value.currentSongUri
        if (uri == current) {
            seekTo(0L)
            if (autoPlay) play()
            return
        }
        synchronized(queue) {
            when {
                queueIndex < 0 || queue.isEmpty() -> {
                    queue.clear(); queue.add(uri); queueIndex = 0
                }
                uri in queue -> queueIndex = queue.indexOf(uri)
                else -> {
                    // 点播新歌：插到当前之后，截掉其后旧尾部
                    queue.subList(queueIndex + 1, queue.size).clear()
                    queue.add(uri)
                    queueIndex = queue.lastIndex
                }
            }
        }
        scope.launch { loadInternal(uri, autoPlay) }
    }

    /** 整列替换并播放（曲库「播放全部」等入口的接线点）。 */
    fun playQueue(uris: List<String>, startIndex: Int = 0) {
        if (uris.isEmpty()) return
        synchronized(queue) {
            queue.clear()
            queue.addAll(uris)
            queueIndex = startIndex.coerceIn(0, uris.lastIndex)
        }
        scope.launch { loadInternal(uris[queueIndex], autoPlay = true) }
    }

    /** T1.6：MediaSession Player 桥接用——队列快照（uri 列表 + 当前下标），单次加锁读取。 */
    fun queueSnapshot(): Pair<List<String>, Int> = synchronized(queue) { queue.toList() to queueIndex }

    // ---- 传输控制 ----

    fun play() {
        if (_state.value.currentSongUri == null || _state.value.status == PlaybackStatus.LOADING) return
        engine.play()
        _state.update { it.copy(status = PlaybackStatus.PLAYING) }
        // T1.6：通知/前台/媒体键由 Media3 MediaLibraryService 承担（替换 T1.2 最小通知）；
        // 音频焦点/拔耳机守护仍由 PlaybackService 持有，随会话服务绑定存活。
        ContextCompat.startForegroundService(
            context,
            Intent(context, MidiPigeonMediaSessionService::class.java),
        )
    }

    fun pause() {
        if (_state.value.status != PlaybackStatus.PLAYING) return
        engine.pause()
        _state.update { it.copy(status = PlaybackStatus.PAUSED) }
    }

    fun toggle() {
        if (_state.value.status == PlaybackStatus.PLAYING) pause() else play()
    }

    fun seekTo(ms: Long) {
        val duration = _state.value.durationMs
        val target = if (duration > 0) ms.coerceIn(0L, duration) else ms.coerceAtLeast(0L)
        engine.seekTo(target)
        _state.update { it.copy(positionMs = target) }
    }

    fun skipToNext() {
        val next: String?
        synchronized(queue) {
            next = if (queueIndex in 0 until queue.lastIndex) queue[++queueIndex] else null
        }
        if (next != null) {
            scope.launch { loadInternal(next, autoPlay = true) }
        } else {
            seekTo(0L)
            pause()
        }
    }

    fun skipToPrevious() {
        if (_state.value.positionMs > PREVIOUS_RESTART_THRESHOLD_MS) {
            seekTo(0L)
            return
        }
        val prev: String?
        synchronized(queue) {
            prev = if (queueIndex > 0) queue[--queueIndex] else null
        }
        if (prev != null) {
            scope.launch { loadInternal(prev, autoPlay = true) }
        } else {
            seekTo(0L)
        }
    }

    // ---- 播放参数 / 混音台 ----

    fun setTempoScale(x: Float) {
        val scale = x.coerceIn(MIN_TEMPO_SCALE, MAX_TEMPO_SCALE)
        engine.setTempoScale(scale)
        _state.update { it.copy(tempoScale = scale) }
    }

    fun setTranspose(semitones: Int) {
        val semis = semitones.coerceIn(-24, 24)
        engine.setTranspose(semis)
        _state.update { it.copy(transpose = semis) }
    }

    /** 设置项「移调作用打击乐」（契约 B P6 新增；默认豁免）。 */
    fun setTransposePolicy(applyToDrums: Boolean) {
        engine.setTransposePolicy(applyToDrums)
    }

    /** 主音量（P6 播放页音量滑杆；0..2，1=原始电平）。 */
    fun setMasterVolume(volume: Float) {
        engine.setMasterVolume(volume)
    }

    /** 当前播放队列快照（播放列表 UI 用）：(uri 列表, 当前索引)。 */
    fun queue(): Pair<List<String>, Int> = synchronized(queue) {
        queue.toList() to queueIndex
    }

    fun setChannel(
        ch: Int,
        mute: Boolean,
        solo: Boolean,
        volume: Int,
        pan: Int,
        programOverride: Int?,
    ) {
        _state.update { s ->
            s.copy(mixer = s.mixer.map { if (it.channel == ch) it.copy(
                mute = mute, solo = solo, volume = volume, pan = pan,
                programOverride = programOverride,
            ) else it })
        }
        applyChannel(ch, volume)
    }

    /** 音频焦点 duck 回流（PlaybackService → CAN_DUCK/GAIN）。 */
    fun setDucked(ducked: Boolean) {
        if (this.ducked == ducked) return
        this.ducked = ducked
        _state.value.mixer.forEach { applyChannel(it.channel, it.volume) }
    }

    /** 注入显式音色库路径（设置页 / 测试）；null 恢复默认解析顺序。 */
    fun setSoundFontPath(path: String?) {
        explicitSoundFontPath = path
    }

    /**
     * 音色库热生效：已有曲目加载时，按 [setSoundFontPath] 后的解析结果立即换音色——
     * 重新装载音色库、prepare 当前事件流、恢复混音台与播放进度/状态；
     * 无已加载歌曲、装载中或解析路径未变化时为 no-op。
     */
    fun reloadSoundFont() {
        if (currentFile == null || _state.value.status == PlaybackStatus.LOADING) return
        val position = _state.value.positionMs
        scope.launch {
            val sfPath = resolveSoundFontPath() ?: return@launch
            if (sfPath == loadedSoundFontPath) return@launch
            // 先停输出流再换库：消除 prepare(rewind-0) 与 seek(原位置) 之间
            // 音频回调从 0 重新派发的破绽窗口（用户反馈：切换音效后抽搐/复读）。
            if (_state.value.status == PlaybackStatus.PLAYING) engine.pause()
            engine.unloadSoundfont()
            engine.loadSoundfont(sfPath).onFailure { e ->
                _state.update {
                    it.copy(status = PlaybackStatus.ERROR, error = e.message ?: e.toString())
                }
                return@launch
            }
            loadedSoundFontPath = sfPath
            engine.prepare(_currentEvents.value)
            reapplyMixer()
            seekTo(position)
            // 末尾重新读取状态：换库期间用户可能点了暂停——用陈旧标志会
            // 把刚暂停的歌重新播起来（用户反馈"暂停的时候还在播放"）。
            if (_state.value.status == PlaybackStatus.PLAYING) engine.play()
        }
    }

    // ---- internals ----

    private suspend fun loadInternal(uri: String, autoPlay: Boolean) {
        _state.update { it.copy(status = PlaybackStatus.LOADING, error = null) }
        engine.pause()

        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val file = readAndParse(uri)
                val events = flatten(file)
                val sfPath = resolveSoundFontPath()
                    ?: throw IOException("未找到音色库（请将 SF2/SF3 放入 files/soundfonts/）")
                Triple(file, events, sfPath)
            }
        }
        loaded.onFailure { e ->
            engine.pause()
            _state.update {
                it.copy(status = PlaybackStatus.ERROR, error = e.message ?: e.toString())
            }
            return@loadInternal
        }

        val (file, events, sfPath) = loaded.getOrThrow()
        currentFile = file

        if (loadedSoundFontPath != sfPath) {
            engine.unloadSoundfont()
            engine.loadSoundfont(sfPath).onFailure { e ->
                _state.update {
                    it.copy(status = PlaybackStatus.ERROR, error = e.message ?: e.toString())
                }
                return@loadInternal
            }
            loadedSoundFontPath = sfPath
        }

        engine.prepare(events)
        eventTap?.invoke(events)
        _currentEvents.value = events
        reapplyMixer()
        _state.update {
            it.copy(
                status = if (autoPlay) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                currentSongUri = uri,
                durationMs = file.durationMs,
                positionMs = 0L,
            )
        }
        if (autoPlay) play() // 会再次 engine.play()（幂等）并拉起前台服务
    }

    private fun readAndParse(uri: String): MidiFile {
        val bytes = context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
            ?: throw IOException("无法打开 $uri")
        return SmfParser.parse(bytes)
    }

    /** 跨轨扁平化 + absMs 排序 + 剔除 SYSEX（契约 A 补充：v1 引擎流不含 SYSEX）。 */
    private fun flatten(file: MidiFile): List<MidiEvent> =
        file.tracks
            .asSequence()
            .flatMap { it.events.asSequence() }
            .filter { it.type != EventType.SYSEX }
            .sortedWith(compareBy(MidiEvent::absMs))
            .toList()

    private fun resolveSoundFontPath(): String? {
        explicitSoundFontPath
            ?.takeIf { File(it).isFile }
            ?.let { return it }

        val dir = File(context.filesDir, SOUNDFONTS_DIR)
        dir.listFiles { f -> f.isFile && f.extension.lowercase() in SOUNDFONT_EXTS }
            ?.sortedBy { it.name }
            ?.firstOrNull()
            ?.let { return it.absolutePath }

        // 内置默认音色库（DP-5 FluidR3Mono，orchestrator 打包 assets）：
        // 命中则惰性复制到 files/soundfonts/ 后走常规路径。
        val assetName = context.assets.list(SOUNDFONTS_DIR)
            ?.firstOrNull { it.substringAfterLast('.').lowercase() in SOUNDFONT_EXTS }
            ?: return null
        return runCatching {
            dir.mkdirs()
            val out = File(dir, assetName)
            context.assets.open("$SOUNDFONTS_DIR/$assetName").use { input ->
                out.outputStream().use { input.copyTo(it) }
            }
            out.absolutePath
        }.getOrNull()
    }

    private fun applyChannel(ch: Int, baseVolume: Int) {
        val s = _state.value.mixer.firstOrNull { it.channel == ch } ?: return
        val effectiveVolume = if (ducked) (baseVolume * DUCK_FACTOR).roundToInt() else baseVolume
        engine.setChannel(ch, s.mute, s.solo, effectiveVolume, s.pan, s.programOverride)
    }

    private fun reapplyMixer() = _state.value.mixer.forEach { applyChannel(it.channel, it.volume) }

    companion object {
        private const val SOUNDFONTS_DIR = "soundfonts"
        private val SOUNDFONT_EXTS = setOf("sf2", "sf3")
        private const val DUCK_FACTOR = 0.3f
        private const val END_EPSILON_MS = 250L
        private const val PREVIOUS_RESTART_THRESHOLD_MS = 3_000L
        private const val MIN_TEMPO_SCALE = 0.25f
        private const val MAX_TEMPO_SCALE = 4f
    }
}
