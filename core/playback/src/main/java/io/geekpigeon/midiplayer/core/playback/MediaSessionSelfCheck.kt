package io.geekpigeon.midiplayer.core.playback

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import java.util.concurrent.TimeUnit

/**
 * DiagnoseActivity「模拟按键回调」检查体（plan §13.1「Diagnose 加模拟按键回调检查项」，
 * T1.6 激活）。放在 :core:playback 而非 debug 源码，是为让 :app 免于直接依赖
 * media3-session（依赖只经本模块传递）。
 *
 * 验证链路（与蓝牙耳机/线控按键同一条会话命令路径）：
 * 1. 用 [PlaybackController.openSong] 装载调用方合成的 SMF（autoPlay=false）；
 * 2. 绑定 [MidiPigeonMediaSessionService] 的 `MediaController`（等价外部控制器）；
 * 3. `controller.play()/pause()` → session → [MidiPigeonPlayer] → [PlaybackController]，
 *    两侧状态（客户端可见 + controller 实际）均断言翻转；
 * 4. 断言 media3 传输通知已发布（CATEGORY_TRANSPORT）——即 T1.2 最小通知已被
 *    Media3 通知取代的旁证。
 *
 * 在诊断后台线程调用（含阻塞等待），勿上主线程。
 */
object MediaSessionSelfCheck {

    fun run(context: Context, controller: PlaybackController, songUri: String): String {
        controller.openSong(songUri, autoPlay = false)
        await("song load", SONG_LOAD_TIMEOUT_MS) {
            controller.state.value.status != PlaybackStatus.LOADING
        }
        val loaded = controller.state.value
        check(loaded.status == PlaybackStatus.PAUSED && loaded.durationMs > 0) {
            "song load failed: status=${loaded.status} error=${loaded.error}"
        }

        val token = SessionToken(
            context,
            ComponentName(context, MidiPigeonMediaSessionService::class.java),
        )
        val future = MediaController.Builder(context, token).buildAsync()
        val client = try {
            future.get(CONTROLLER_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            throw IllegalStateException(
                "MediaController connect failed: ${e.javaClass.simpleName} ${e.message}"
            )
        }
        try {
            client.play()
            await("play command", COMMAND_TIMEOUT_MS) {
                client.isPlaying && controller.state.value.status == PlaybackStatus.PLAYING
            }
            client.pause()
            await("pause command", COMMAND_TIMEOUT_MS) {
                !client.isPlaying && controller.state.value.status == PlaybackStatus.PAUSED
            }
            await("transport notification", NOTIFICATION_TIMEOUT_MS) {
                transportNotificationPosted(context)
            }
            return "play->PLAYING pause->PAUSED transportNotification=posted"
        } finally {
            MediaController.releaseFuture(future)
        }
    }

    /** media3 通知（DefaultMediaNotificationProvider）的 category 即 CATEGORY_TRANSPORT。 */
    private fun transportNotificationPosted(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return nm.activeNotifications.any {
            it.notification.category == NotificationCompat.CATEGORY_TRANSPORT
        }
    }

    private fun await(what: String, timeoutMs: Long, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            Thread.sleep(POLL_INTERVAL_MS)
        }
        error("timeout waiting for $what after ${timeoutMs}ms")
    }

    private const val POLL_INTERVAL_MS = 50L
    private const val SONG_LOAD_TIMEOUT_MS = 20_000L
    private const val CONTROLLER_CONNECT_TIMEOUT_MS = 10_000L
    private const val COMMAND_TIMEOUT_MS = 5_000L
    private const val NOTIFICATION_TIMEOUT_MS = 5_000L
}
