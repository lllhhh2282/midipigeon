// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import io.geekpigeon.midiplayer.core.midi.EventType
import io.geekpigeon.midiplayer.core.midi.MidiEvent
import io.geekpigeon.midiplayer.core.midi.MidiFile
import io.geekpigeon.midiplayer.core.midi.SmfParser
import io.geekpigeon.midiplayer.core.model.PlayQueueEngine
import io.geekpigeon.midiplayer.core.model.PlayQueueState
import io.geekpigeon.midiplayer.core.model.PlaybackState
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import io.geekpigeon.midiplayer.core.model.RepeatMode
import io.geekpigeon.midiplayer.core.synth.SynthEngine
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 播放编排（T1.2/T1.5 + 完整播放队列）：把「打开一个 MIDI 文档」到「引擎出声」串成全链路——
 * SAF 读字节 → `SmfParser` 解析 → 扁平/排序/剔除 SYSEX → 音色库加载 →
 * `SynthEngine.prepare` → play。持有 :core:model 的 [PlaybackState] 与 [PlayQueueState]。
 *
 * - 播放队列由 [PlayQueueEngine] 管理，支持：整列替换、单曲插入、下一首播放、队尾追加、
 *   按索引跳播、上移/下移重排、移除、清空、顺序/列表循环/单曲循环、随机播放。
 * - 队列变更自动持久化到 Room `play_queue` 表，循环/随机/当前下标保存到 SharedPreferences，
 *   冷启动自动恢复队列（不自动出声，点播放即载入当前曲目）。
 * - 播放完毕按当前循环/随机策略自动步进（按 loadToken 防重入，不丢 positionMs 更新）。
 */
@Singleton
class PlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: SynthEngine,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queuePrefs by lazy {
        context.getSharedPreferences(QUEUE_PREFS, Context.MODE_PRIVATE)
    }
    private val libraryRepository by lazy { LibraryRepository.create(context) }

    private val queueLock = Any()
    private val queueEngine = PlayQueueEngine()
    @Volatile private var queueTouchedByUser = false

    private val _queueState = MutableStateFlow(PlayQueueState())
    /** 响应式播放队列状态（列表、当前下标、循环模式、随机模式）。 */
    val queueState: StateFlow<PlayQueueState> = _queueState.asStateFlow()

    private val _state = MutableStateFlow(PlaybackState())
    /** UI 订阅入口：内部状态 + 引擎 positionMs 合并。 */
    val state: StateFlow<PlaybackState> =
        combine(_state, engine.positionMs) { s, pos -> s.copy(positionMs = pos) }
            .stateIn(scope, SharingStarted.Eagerly, PlaybackState())

    private var currentFile: MidiFile? = null
    private var loadedSoundFontPath: String? = null
    private val loadTokenSeq = AtomicLong(0L)
    @Volatile private var currentLoadToken = 0L
    @Volatile private var autoAdvancedToken = -1L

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
        val savedRepeat = runCatching {
            RepeatMode.valueOf(queuePrefs.getString(KEY_REPEAT_MODE, RepeatMode.OFF.name)!!)
        }.getOrDefault(RepeatMode.OFF)
        val savedShuffle = queuePrefs.getBoolean(KEY_SHUFFLE, false)
        val savedIndex = queuePrefs.getInt(KEY_CURRENT_INDEX, -1)

        val initialQueue = synchronized(queueLock) {
            queueEngine.setRepeatMode(savedRepeat)
            queueEngine.setShuffleEnabled(savedShuffle)
        }
        _queueState.value = initialQueue
        _state.update {
            it.copy(
                repeatMode = initialQueue.repeatMode,
                shuffleEnabled = initialQueue.shuffleEnabled,
            )
        }

        // 异步恢复持久化队列（仅在用户尚未操作队列时生效，不自动播放）。
        scope.launch(Dispatchers.IO) {
            val savedEntries = runCatching { libraryRepository.getPlayQueueSnapshot() }
                .getOrDefault(emptyList())
            if (savedEntries.isEmpty()) return@launch
            val uris = savedEntries.map { it.songUri }
            val restored = synchronized(queueLock) {
                if (queueTouchedByUser) return@launch
                queueEngine.restore(
                    uris = uris,
                    savedIndex = savedIndex,
                    repeatMode = savedRepeat,
                    shuffleEnabled = savedShuffle,
                )
            }
            _queueState.value = restored
        }

        // 监听曲目播放到末尾，按循环/队列策略自动切歌（以 loadToken 去重，不再吞掉 positionMs）。
        scope.launch {
            state.collect { s ->
                val token = currentLoadToken
                if (token > 0L &&
                    s.status == PlaybackStatus.PLAYING &&
                    s.durationMs > 0L &&
                    s.positionMs >= s.durationMs - END_EPSILON_MS &&
                    autoAdvancedToken != token
                ) {
                    autoAdvancedToken = token
                    onTrackEnded()
                }
            }
        }
    }

    // ---- 打开 / 队列 ----

    /**
     * T1.5：SAF 单文件打开（`content://…` 或 `file://…`）。若曲目已在队列中则直接跳转，
     * 否则插到当前曲目之后并保留后续队列；[autoPlay] 为 true（默认）时立即播放。
     */
    fun openSong(uri: String, autoPlay: Boolean = true) {
        val current = _state.value.currentSongUri
        if (uri == current) {
            seekTo(0L)
            if (autoPlay) play()
            return
        }
        val snapshot = synchronized(queueLock) {
            queueTouchedByUser = true
            queueEngine.openSingle(uri)
        }
        publishQueue(snapshot)
        scope.launch { loadInternal(uri, autoPlay) }
    }

    /**
     * 整列替换并播放（曲库「播放全部」「随机播放」、专辑/歌单点击等入口）。
     * [shuffle] 为 null 时沿用当前随机开关；非 null 时切换随机状态。
     */
    fun playQueue(uris: List<String>, startIndex: Int = 0, shuffle: Boolean? = null) {
        if (uris.isEmpty()) return
        val snapshot = synchronized(queueLock) {
            queueTouchedByUser = true
            val effectiveShuffle = shuffle ?: queueEngine.snapshot().shuffleEnabled
            queueEngine.replace(uris = uris, startIndex = startIndex, shuffle = effectiveShuffle)
        }
        publishQueue(snapshot)
        val targetUri = snapshot.currentUri ?: return
        scope.launch { loadInternal(targetUri, autoPlay = true) }
    }

    /** 跳转到当前播放队列的指定下标并播放（支持队列中存在重复 URI）。 */
    fun playAtIndex(index: Int, autoPlay: Boolean = true) {
        val (targetUri, snapshot) = synchronized(queueLock) {
            queueTouchedByUser = true
            val uri = queueEngine.jumpTo(index)
            uri to queueEngine.snapshot()
        }
        if (targetUri == null) return
        publishQueue(snapshot)
        scope.launch { loadInternal(targetUri, autoPlay) }
    }

    /** 插入到当前播放曲目的下一首位置（「下一首播放」）。 */
    fun enqueueNext(uri: String) {
        val snapshot = synchronized(queueLock) {
            queueTouchedByUser = true
            queueEngine.enqueueNext(uri)
        }
        publishQueue(snapshot)
    }

    /** 追加单曲到队列尾部（「加入播放队列」）。 */
    fun enqueueEnd(uri: String) = enqueueEnd(listOf(uri))

    /** 批量追加曲目到队列尾部。 */
    fun enqueueEnd(uris: List<String>) {
        if (uris.isEmpty()) return
        val snapshot = synchronized(queueLock) {
            queueTouchedByUser = true
            queueEngine.enqueueEnd(uris)
        }
        publishQueue(snapshot)
    }

    /** 从队列移除指定下标；若移除的是正在播放的曲目，自动切到下一首或清空播放态。 */
    fun removeFromQueue(index: Int) {
        val wasPlaying = _state.value.status == PlaybackStatus.PLAYING
        val result = synchronized(queueLock) {
            queueTouchedByUser = true
            queueEngine.removeAt(index)
        }
        publishQueue(result.state)
        if (result.removedCurrent) {
            val next = result.nextUri
            if (next != null) {
                scope.launch { loadInternal(next, autoPlay = wasPlaying) }
            } else {
                stopAndResetIdle()
            }
        }
    }

    /** 调整队列曲目顺序（上移/下移），保持当前播放曲目索引同步。 */
    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val snapshot = synchronized(queueLock) {
            queueTouchedByUser = true
            queueEngine.move(fromIndex, toIndex)
        }
        publishQueue(snapshot)
    }

    /** 清空当前播放队列并停止播放。 */
    fun clearQueue() {
        val snapshot = synchronized(queueLock) {
            queueTouchedByUser = true
            queueEngine.clear()
        }
        publishQueue(snapshot)
        stopAndResetIdle()
    }

    fun setRepeatMode(mode: RepeatMode) {
        val snapshot = synchronized(queueLock) {
            queueEngine.setRepeatMode(mode)
        }
        publishQueue(snapshot, persistItems = false)
    }

    fun cycleRepeatMode() {
        val snapshot = synchronized(queueLock) {
            queueEngine.cycleRepeatMode()
        }
        publishQueue(snapshot, persistItems = false)
    }

    fun setShuffleEnabled(enabled: Boolean) {
        val snapshot = synchronized(queueLock) {
            queueTouchedByUser = true
            queueEngine.setShuffleEnabled(enabled)
        }
        publishQueue(snapshot)
    }

    fun toggleShuffle() {
        val next = !queueState.value.shuffleEnabled
        setShuffleEnabled(next)
    }

    /** T1.6：MediaSession Player 桥接用——队列快照（uri 列表 + 当前下标），单次加锁读取。 */
    fun queueSnapshot(): Pair<List<String>, Int> = synchronized(queueLock) {
        val snap = queueEngine.snapshot()
        snap.items to snap.currentIndex
    }

    /** 当前播放队列快照（兼容旧调用方）：(uri 列表, 当前索引)。 */
    fun queue(): Pair<List<String>, Int> = queueSnapshot()

    // ---- 传输控制 ----

    fun play() {
        val current = _state.value
        if (current.status == PlaybackStatus.LOADING) return
        if (current.currentSongUri == null) {
            // 冷启动恢复了持久化队列但尚未加载引擎：点播放时直接载入当前曲目。
            val pendingUri = _queueState.value.currentUri ?: return
            scope.launch { loadInternal(pendingUri, autoPlay = true) }
            return
        }
        engine.play()
        _state.update { it.copy(status = PlaybackStatus.PLAYING) }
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
        if (duration <= 0L || target < duration - END_EPSILON_MS) {
            autoAdvancedToken = -1L
        }
        engine.seekTo(target)
        _state.update { it.copy(positionMs = target) }
    }

    fun skipToNext() {
        val (next, snapshot) = synchronized(queueLock) {
            val uri = queueEngine.advanceNext(userInitiated = true)
            uri to queueEngine.snapshot()
        }
        publishQueue(snapshot, persistItems = false)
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
        val (prev, snapshot) = synchronized(queueLock) {
            val uri = queueEngine.advancePrevious()
            uri to queueEngine.snapshot()
        }
        publishQueue(snapshot, persistItems = false)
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
    private val _masterVolume = MutableStateFlow(1f)
    /** Last master volume pushed to the engine (process-wide, survives screen recreation). */
    val masterVolume: StateFlow<Float> = _masterVolume.asStateFlow()

    fun setMasterVolume(volume: Float) {
        val v = volume.coerceAtLeast(0f)
        _masterVolume.value = v
        engine.setMasterVolume(v)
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
            s.copy(
                mixer = s.mixer.map {
                    if (it.channel == ch) {
                        it.copy(
                            mute = mute,
                            solo = solo,
                            volume = volume,
                            pan = pan,
                            programOverride = programOverride,
                        )
                    } else {
                        it
                    }
                },
            )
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
            if (_state.value.status == PlaybackStatus.PLAYING) engine.play()
        }
    }

    // ---- internals ----

    private fun onTrackEnded() {
        val currentMode = _queueState.value.repeatMode
        if (currentMode == RepeatMode.ONE) {
            seekTo(0L)
            play()
            return
        }
        val (next, snapshot) = synchronized(queueLock) {
            val uri = queueEngine.advanceNext(userInitiated = false)
            uri to queueEngine.snapshot()
        }
        publishQueue(snapshot, persistItems = false)
        if (next != null) {
            scope.launch { loadInternal(next, autoPlay = true) }
        } else {
            seekTo(0L)
            pause()
        }
    }

    private fun stopAndResetIdle() {
        engine.pause()
        currentFile = null
        currentLoadToken = 0L
        autoAdvancedToken = -1L
        _currentEvents.value = emptyList()
        _state.update {
            it.copy(
                status = PlaybackStatus.IDLE,
                currentSongUri = null,
                positionMs = 0L,
                durationMs = 0L,
                error = null,
            )
        }
    }

    private fun publishQueue(snapshot: PlayQueueState, persistItems: Boolean = true) {
        _queueState.value = snapshot
        _state.update {
            it.copy(
                repeatMode = snapshot.repeatMode,
                shuffleEnabled = snapshot.shuffleEnabled,
            )
        }
        queuePrefs.edit()
            .putInt(KEY_CURRENT_INDEX, snapshot.currentIndex)
            .putString(KEY_REPEAT_MODE, snapshot.repeatMode.name)
            .putBoolean(KEY_SHUFFLE, snapshot.shuffleEnabled)
            .apply()
        if (persistItems) {
            val urisCopy = snapshot.items
            scope.launch(Dispatchers.IO) {
                runCatching { libraryRepository.replacePlayQueue(urisCopy) }
            }
        }
    }

    private suspend fun loadInternal(uri: String, autoPlay: Boolean) {
        val token = loadTokenSeq.incrementAndGet()
        currentLoadToken = token
        autoAdvancedToken = -1L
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
        if (currentLoadToken != token) return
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

        if (currentLoadToken != token) return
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
        if (autoPlay) play()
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
        private const val QUEUE_PREFS = "midipigeon_queue_prefs"
        private const val KEY_CURRENT_INDEX = "current_index"
        private const val KEY_REPEAT_MODE = "repeat_mode"
        private const val KEY_SHUFFLE = "shuffle_enabled"

        private const val SOUNDFONTS_DIR = "soundfonts"
        private val SOUNDFONT_EXTS = setOf("sf2", "sf3")
        private const val DUCK_FACTOR = 0.3f
        private const val END_EPSILON_MS = 250L
        private const val PREVIOUS_RESTART_THRESHOLD_MS = 3_000L
        private const val MIN_TEMPO_SCALE = 0.25f
        private const val MAX_TEMPO_SCALE = 4f
    }
}
