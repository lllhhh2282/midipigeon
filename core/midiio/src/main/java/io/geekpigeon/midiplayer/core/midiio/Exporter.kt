package io.geekpigeon.midiplayer.core.midiio

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.geekpigeon.midiplayer.core.model.ChannelMixerState
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import io.geekpigeon.midiplayer.core.synth.RenderFormat
import io.geekpigeon.midiplayer.core.synth.SynthEngine
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * 离线导出编排（T3.5, plan §10）：把「MIDI 文档」离线渲染成 WAV/OGG 并经 SAF
 * 写出。对外入口为挂起的 [export]；前台服务包装见 [ExportService]。
 *
 * 管线（与 PlaybackController 同款装载路径共用同一事件源/引擎，plan §3.3）：
 * 1. [PlaybackController.openSong]（autoPlay=false）走完整装载链——SAF 读字节 →
 *    `SmfParser` → 跨轨扁平化/排序/剔除 SYSEX → 音色库加载 → `SynthEngine.prepare`
 *    （引擎侧再按当前移调重变换，契约 B 实现事实）。
 * 2. 混音台（[applyMixer]）：通道参数经 `SynthEngine.setChannel` 下发，与实时播放
 *    完全同一条 cc 路径（mute/solo 求值、program 覆盖、音量/声像，NativeSynthEngine
 *    内部求值 effective mute）；导出前先复位默认通道状态，避免播放期 cc 残留。
 * 3. `SynthEngine.renderOffline` 以最大速度渲染 float PCM 到 app 缓存文件
 *    （native 侧使用已提交事件流 + 当前 synth 状态 + tempoScale，契约 C）。
 * 4. 分块（[SAF_COPY_BUFFER_BYTES]）写进 SAF 目标 uri（"wt" 截断模式）。
 *
 * 引擎占用与恢复（单例引擎事实，契约 B）：
 * - 导出开始前暂停播放；渲染会强制停掉实时输出（native 语义）。
 * - 导出结束后恢复原曲（重走装载，position 归零）并按导出前播放状态决定是否
 *   续播；通道 cc 状态复位回 controller 的混音台快照。
 * - 并发 [export] 调用经 [mutex] 串行化。
 */
@Singleton
class Exporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val controller: PlaybackController,
    private val engine: SynthEngine,
) {

    private val mutex = Mutex()

    /**
     * 导出 [uri] 指向的 MIDI 文档为 [outFormat]，写入 SAF 目标 [outUri]。
     * [applyMixer] 为 true 时应用当前混音台（mute/solo/音量/声像/program 覆盖）
     * 与变速设置；移调始终随引擎当前设置生效。
     */
    suspend fun export(
        uri: String,
        outFormat: RenderFormat,
        outUri: String,
        applyMixer: Boolean,
    ): Result<Unit> = mutex.withLock {
        runCatching { exportInternal(uri, outFormat, outUri, applyMixer) }
    }

    private suspend fun exportInternal(
        uri: String,
        outFormat: RenderFormat,
        outUri: String,
        applyMixer: Boolean,
    ) {
        val prev = controller.state.value
        val wasPlaying = prev.status == PlaybackStatus.PLAYING
        if (wasPlaying) controller.pause()
        awaitSettled()

        // 1) 同款装载路径（目标曲未装载时才触发；已装载则引擎事件流就绪）。
        if (controller.state.value.currentSongUri != uri) {
            controller.openSong(uri, autoPlay = false)
            awaitLoaded(uri)
        }
        val st = controller.state.value

        val cacheFile = File(
            File(context.cacheDir, EXPORT_CACHE_DIR),
            ExportContract.suggestedName(uri, outFormat),
        )
        try {
            // 2) 通道状态：先复位默认，再按需应用当前混音台。
            resetChannels()
            if (applyMixer) applyMixer(st.mixer)
            engine.setTempoScale(st.tempoScale)

            // 3) 离线渲染进 app 缓存（超长曲由 native 分块渲染，内存有界）。
            cacheFile.parentFile?.mkdirs()
            engine.renderOffline(cacheFile.absolutePath, outFormat).getOrThrow()

            // 4) 分块写入 SAF 目标。
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(Uri.parse(outUri), "wt")?.use { out ->
                    cacheFile.inputStream().use { it.copyTo(out, SAF_COPY_BUFFER_BYTES) }
                } ?: throw IOException("无法写入导出目标：$outUri")
            }
        } finally {
            // 5) 恢复：通道 cc 回滚到 controller 混音台；恢复原曲（重载，position 归零）。
            runCatching { applyMixer(controller.state.value.mixer) }
            runCatching { cacheFile.delete() }
            prev.currentSongUri?.let { restore ->
                runCatching { controller.openSong(restore, autoPlay = wasPlaying) }
            }
        }
    }

    /** 等待进行中的装载结束（LOADING → PLAYING/PAUSED/ERROR）。 */
    private suspend fun awaitSettled() = withTimeout(LOAD_TIMEOUT_MS) {
        while (controller.state.value.status == PlaybackStatus.LOADING) delay(POLL_MS)
    }

    /** 等待 [uri] 装载完成（autoPlay=false 成功落点为 PAUSED）。 */
    private suspend fun awaitLoaded(uri: String) = withTimeout(LOAD_TIMEOUT_MS) {
        while (true) {
            val s = controller.state.value
            if (s.currentSongUri == uri && s.status == PlaybackStatus.PAUSED) return@withTimeout
            if (s.status == PlaybackStatus.ERROR) {
                throw IOException(s.error ?: "曲目加载失败：$uri")
            }
            delay(POLL_MS)
        }
    }

    private fun resetChannels() {
        for (ch in 0..15) engine.setChannel(ch, false, false, 100, 64, null)
    }

    private fun applyMixer(mixer: List<ChannelMixerState>) {
        mixer.forEach { engine.setChannel(it.channel, it.mute, it.solo, it.volume, it.pan, it.programOverride) }
    }

    companion object {
        private const val EXPORT_CACHE_DIR = "export"
        private const val SAF_COPY_BUFFER_BYTES = 64 * 1024
        private const val LOAD_TIMEOUT_MS = 30_000L
        private const val POLL_MS = 100L
    }
}
