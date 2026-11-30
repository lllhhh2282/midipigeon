package io.geekpigeon.midiplayer.core.midiio

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.geekpigeon.midiplayer.core.midi.EventTransform
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import io.geekpigeon.midiplayer.core.synth.RenderFormat
import io.geekpigeon.midiplayer.core.synth.SynthEngine
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 离线导出编排（T3.5, plan §10；P6 重写为快照隔离渲染）：
 * 把「当前已装载的 MIDI 曲目」离线渲染成 WAV/OGG 并经 SAF 写出。
 *
 * 管线（用户反馈驱动的三处硬约束）：
 * 1. **不打断播放**：事件流直接取 `PlaybackController.currentEvents`（已装载曲目），
 *    经 `SynthEngine.renderOfflineIsolated` 渲染——native 在单把锁内快照/恢复
 *    活跃事件流、播放位置与通道状态，在播歌曲从原位置继续，**不归零**。
 * 2. **速度稳定**：渲染期间没有任何 UI 状态对引擎的写入（旧实现会在导出前后
 *    openSong/通道复位/重载，是"导出音频忽快忽慢"的根源类别）。
 * 3. **应用当前效果**：移调（Kotlin 变换层重放，打击乐豁免默认生效）与
 *    变速/混音台（引擎实时状态即当前值，隔离渲染会快照并在导出时沿用）
 *    随导出生效。
 *
 * 限制：仅导出**当前已装载**的曲目（导出按钮也只在这种情况下可用）；
 * 并发 [export] 经 [mutex] 串行化。
 */
@Singleton
class Exporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val controller: PlaybackController,
    private val engine: SynthEngine,
) {

    private val mutex = Mutex()

    /**
     * 导出当前已装载的曲目为 [outFormat]，写入 SAF 目标 [outUri]。
     * 请求 [uri] 不是当前装载曲目时失败（避免为导出去劫持活跃引擎状态）。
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
        @Suppress("UNUSED_PARAMETER") applyMixer: Boolean,
    ) {
        val st = controller.state.value
        if (st.currentSongUri != uri) {
            throw IOException("请先播放该曲目再导出（当前导出基于已装载的事件流）")
        }
        val events = controller.currentEvents.value
        if (events.isEmpty()) throw IOException("当前曲目没有可导出的事件")

        // 移调在 Kotlin 变换层重放（引擎隔离渲染吃原始打包流）。
        val transpose = st.transpose
        val exportEvents = if (transpose != 0) {
            EventTransform.transpose(events, transpose)
        } else {
            events
        }

        val wasPlaying = st.status == PlaybackStatus.PLAYING
        if (wasPlaying) controller.pause()

        val cacheFile = File(
            File(context.cacheDir, EXPORT_CACHE_DIR),
            ExportContract.suggestedName(uri, outFormat),
        )
        try {
            cacheFile.parentFile?.mkdirs()
            // 隔离渲染：活跃状态快照→渲染→恢复；在播歌曲暂停期间无状态扰动。
            engine.renderOfflineIsolated(exportEvents, cacheFile.absolutePath, outFormat).getOrThrow()

            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(Uri.parse(outUri), "wt")?.use { out ->
                    cacheFile.inputStream().use { it.copyTo(out, SAF_COPY_BUFFER_BYTES) }
                } ?: throw IOException("无法写入导出目标：$outUri")
            }
        } finally {
            runCatching { cacheFile.delete() }
            // 恢复播放：引擎状态未被导出污染（隔离渲染保证），直接续播。
            if (wasPlaying) controller.play()
        }
    }

    companion object {
        private const val EXPORT_CACHE_DIR = "export"
        private const val SAF_COPY_BUFFER_BYTES = 64 * 1024
    }
}
