// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.playback

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.geekpigeon.midiplayer.core.model.PlaybackState
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import io.geekpigeon.midiplayer.core.model.RepeatMode
import io.geekpigeon.midiplayer.core.model.SongDisplayName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Media3 `Player` 桥（T1.6，plan §9）：把 [PlaybackController] 的状态/能力镜像成一个
 * Media3 [Player]，供 `MediaLibrarySession` 使用——通知栏、蓝牙耳机/线控按键（AVRCP）、
 * 锁屏控制全部经 session → 本类 → [PlaybackController] 这一条路径。
 *
 * 设计要点（对照 `androidx.media3.common.SimpleBasePlayer` 源码语义）：
 * - **Timeline = 播放队列快照**：`BasePlayer.seekToNext/seekToPrevious` 只在
 *   timeline 存在下/上一窗口时才路由到 `handleSeek`（队尾/队首走 `ignoreSeek` 空转），
 *   因此把 [PlaybackController.queueSnapshot] 整队放进 `State.playlist`，
 *   蓝牙「下一首」按键才会到达本类，再映射回 controller 的 skipTo*。
 * - **状态镜像**：订阅 [PlaybackState]（含引擎 positionMs ≥10Hz），在主线程重建
 *   [State] 快照并 `invalidateState()`；播放中位置由 State 自动外推
 *   （`playWhenReady && STATE_READY` → extrapolating supplier），无需高频推送。
 * - **命令直通**：play/pause/seek/上下曲/setMediaItems 全部同步转发到 controller
 *   （controller 自身是异步装载的），返回 immediateVoidFuture()。
 *
 * 实例生命周期跟随 [MidiPigeonMediaSessionService]（service onCreate 构建、
 * onDestroy 随 session 释放）。
 */
@OptIn(UnstableApi::class)
class MidiPigeonPlayer(
    private val controller: PlaybackController,
    /**
     * 曲库标题解析（mediaId/URI → 歌曲标题），由 service 经 LibraryRepository
     * 提供；null = 始终回退文件名。系统侧（通知/锁屏/Auto）显示的是这里的
     * MediaMetadata.title。
     */
    private val resolveTitle: (suspend (String) -> String?)? = null,
    /** 全局「显示文件名」状态流：为 true 时系统通知/锁屏优先显示解码文件名。 */
    private val showFilename: StateFlow<Boolean> = MutableStateFlow(false),
) : SimpleBasePlayer(Looper.getMainLooper()) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // 注意声明顺序：snapshot 的初始化（buildSnapshot → displayTitle）会读取
    // titles/lastQueue，它们必须先于 snapshot 初始化，否则拿到 null（字段
    // 初始化按声明顺序执行）。

    /** 最近一次快照的队列（handleSeek 按 index 取 uri 用，替代高版本已移除的 mediaItemAt）。 */
    @Volatile
    private var lastQueue: List<String> = emptyList()

    /** 已解析的媒体标题缓存（uri → title），解析完成后 invalidateState 刷新。 */
    @Volatile
    private var titles: Map<String, String> = emptyMap()

    /** 主线程写入、任意线程读取的 State 快照（getState 可能非主线程被问）。 */
    @Volatile
    private var snapshot: State = buildSnapshot(controller.state.value)

    init {
        scope.launch {
            combine(controller.state, controller.queueState, showFilename) { s, _, _ -> s }.collect { s ->
                snapshot = buildSnapshot(s)
                invalidateState()
                resolvePendingTitles()
            }
        }
    }

    /** 后台解析队列里尚未解析的标题（IO 线程），完成一次状态刷新让系统侧看到。 */
    private suspend fun resolvePendingTitles() {
        val resolver = resolveTitle ?: return
        val (queue, _) = controller.queueSnapshot()
        val missing = queue.filter { it !in titles }
        if (missing.isEmpty()) return
        val resolved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            missing.mapNotNull { uri -> resolver(uri)?.takeIf { it.isNotBlank() }?.let { uri to it } }
        }
        if (resolved.isNotEmpty()) {
            titles = titles + resolved
            snapshot = buildSnapshot(controller.state.value)
            invalidateState()
        }
    }

    override fun getState(): State = snapshot

    // ---- SimpleBasePlayer 命令处理：全部直通 PlaybackController ----

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) controller.play() else controller.pause()
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int,
    ): ListenableFuture<*> {
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            -> controller.skipToNext()

            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            -> controller.skipToPrevious()

            Player.COMMAND_SEEK_BACK ->
                controller.seekTo((controller.state.value.positionMs - seekBackIncrement).coerceAtLeast(0))

            Player.COMMAND_SEEK_FORWARD ->
                controller.seekTo(controller.state.value.positionMs + seekForwardIncrement)

            else -> when {
                // 队尾 ignoreSeek 等情况：无明确目标，不动作。
                mediaItemIndex == C.INDEX_UNSET -> Unit
                mediaItemIndex != currentMediaItemIndex && mediaItemIndex in lastQueue.indices ->
                    controller.playAtIndex(mediaItemIndex)
                positionMs == C.TIME_UNSET -> controller.seekTo(0L)
                else -> controller.seekTo(positionMs)
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetMediaItems(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<*> {
        if (mediaItems.isNotEmpty()) {
            controller.playQueue(mediaItems.map { it.mediaId }, startIndex)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        val mapped = when (repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatMode.ONE
            Player.REPEAT_MODE_ALL -> RepeatMode.ALL
            else -> RepeatMode.OFF
        }
        controller.setRepeatMode(mapped)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        controller.setShuffleEnabled(shuffleModeEnabled)
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        controller.pause()
        controller.seekTo(0L)
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        scope.cancel()
        return Futures.immediateVoidFuture()
    }

    // ---- 快照构建 ----

    private fun buildSnapshot(s: PlaybackState): State {
        val queueState = controller.queueState.value
        val queue = queueState.items
        val queueIndex = queueState.currentIndex
        lastQueue = queue
        val currentIndex = when {
            queueIndex in queue.indices -> queueIndex
            s.currentSongUri != null -> queue.indexOf(s.currentSongUri).takeIf { it >= 0 } ?: C.INDEX_UNSET
            else -> C.INDEX_UNSET
        }

        val playlist = ImmutableList.builder<MediaItemData>()
        queue.forEachIndexed { index, uri ->
            val item = MediaItem.Builder()
                .setMediaId(uri)
                .setUri(uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(displayTitle(uri))
                        .setIsPlayable(true)
                        .setIsBrowsable(false)
                        .build()
                )
                .build()
            playlist.add(
                MediaItemData.Builder("$index:$uri")
                    .setMediaItem(item)
                    .setDurationUs(
                        if (index == currentIndex && s.durationMs > 0) s.durationMs * 1000
                        else C.TIME_UNSET
                    )
                    .setIsSeekable(true)
                    .build()
            )
        }

        val (playbackState, playWhenReady, isLoading) = when (s.status) {
            PlaybackStatus.LOADING -> Triple(Player.STATE_BUFFERING, false, true)
            PlaybackStatus.PLAYING -> Triple(Player.STATE_READY, true, false)
            PlaybackStatus.PAUSED -> Triple(Player.STATE_READY, false, false)
            PlaybackStatus.IDLE, PlaybackStatus.ERROR ->
                // 空队列时 State 校验要求 IDLE/ENDED；有队列时 ERROR 也降级为 IDLE。
                Triple(Player.STATE_IDLE, false, false)
        }

        val commands = Player.Commands.Builder()
            .add(Player.COMMAND_PLAY_PAUSE)
            .add(Player.COMMAND_STOP)
            .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_BACK)
            .add(Player.COMMAND_SEEK_FORWARD)
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_DEFAULT_POSITION)
            .add(Player.COMMAND_SET_MEDIA_ITEM)
            .add(Player.COMMAND_CHANGE_MEDIA_ITEMS)
            .add(Player.COMMAND_SET_REPEAT_MODE)
            .add(Player.COMMAND_SET_SHUFFLE_MODE)
            .add(Player.COMMAND_GET_METADATA)
            .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
            .add(Player.COMMAND_GET_TIMELINE)
            .build()

        val media3Repeat = when (queueState.repeatMode) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }

        return State.Builder()
            .setAvailableCommands(commands)
            .setPlaylist(playlist.build())
            .setCurrentMediaItemIndex(currentIndex)
            .setRepeatMode(media3Repeat)
            .setShuffleModeEnabled(queueState.shuffleEnabled)
            .setPlayWhenReady(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(playbackState)
            .setIsLoading(isLoading)
            .setContentPositionMs(s.positionMs.coerceAtLeast(0L))
            .setSeekBackIncrementMs(SEEK_BACK_INCREMENT_MS)
            .setSeekForwardIncrementMs(SEEK_FORWARD_INCREMENT_MS)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build()
            )
            .build()
    }

    private fun displayTitle(uri: String): String =
        SongDisplayName.resolve(
            uri = uri,
            songTitle = titles[uri],
            showFilename = showFilename.value,
        )

    companion object {
        private const val SEEK_BACK_INCREMENT_MS = 10_000L
        private const val SEEK_FORWARD_INCREMENT_MS = 10_000L
    }
}
