// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.playback

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * DiagnoseActivity「模拟按键回调」检查体（plan §13.1「Diagnose 加模拟按键回调检查项」，
 * T1.6 激活）。放在 :core:playback 而非 debug 源码，是为让 :app 免于直接依赖
 * media3-session（依赖只经本模块传递）。
 *
 * 验证链路（与蓝牙耳机/线控按键同一条会话命令路径）：
 * 1. 用 [PlaybackController.openSong] 装载调用方合成的 SMF（autoPlay=false）；
 * 2. 绑定 [MidiPigeonMediaSessionService] 的 `MediaController`（等价外部控制器）；
 * 3. `client.play()/pause()` → session → [MidiPigeonPlayer] → [PlaybackController]，
 *    客户端命令经会话送达播放器、controller 状态翻转即线控通路成立的证明；
 * 4. 断言 media3 传输通知已发布（CATEGORY_TRANSPORT）——即 T1.2 最小通知已被
 *    Media3 通知取代的旁证。
 *
 * 线程模型（media3 约束实测结论，勿凭直觉改）：
 * - [MediaController] 必须在其创建线程的 Looper 上使用；经实测，本应用进程内
 *   只有主线程 Looper 能完成连接握手（专用 HandlerThread 上 future 10s 不完成，
 *   原因在 media3 内部连接分发，不深究）。因此：controller 的创建与一切
 *   client 方法调用一律 post 到主线程 Handler；
 * - 本函数自身运行在 Diagnose 后台线程：所有阻塞等待发生在后台线程，
 *   [PlaybackController.state] 是线程安全 StateFlow，可跨线程轮询。
 */
object MediaSessionSelfCheck {

    private val mainHandler = Handler(Looper.getMainLooper())

    fun run(context: Context, controller: PlaybackController, songUri: String): String {
        controller.openSong(songUri, autoPlay = false)
        // Await the terminal states of loadInternal (autoPlay=false):
        // PAUSED on success, ERROR on failure. Polling `!= LOADING` would
        // pass instantly at the initial IDLE before the loader coroutine runs.
        await("song load", SONG_LOAD_TIMEOUT_MS) {
            val s = controller.state.value.status
            s == PlaybackStatus.PAUSED || s == PlaybackStatus.ERROR
        }
        val loaded = controller.state.value
        check(loaded.status == PlaybackStatus.PAUSED && loaded.durationMs > 0) {
            "song load failed: status=${loaded.status} error=${loaded.error}"
        }

        val clientFuture = connectOnMainThread(context)
        val futureLatch = CountDownLatch(1)
        var client: MediaController? = null
        var connectError: Throwable? = null
        clientFuture.addListener({
            try {
                client = clientFuture.get()
            } catch (t: Throwable) {
                connectError = t
            } finally {
                futureLatch.countDown()
            }
        }, { it.run() }) // inline executor: caller (diagnose background) thread
        try {
            check(futureLatch.await(CONTROLLER_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                "MediaController connect timed out after ${CONTROLLER_CONNECT_TIMEOUT_MS}ms"
            }
            connectError?.let {
                throw IllegalStateException(
                    "MediaController connect failed: ${it.javaClass.simpleName} ${it.message}"
                )
            }
            val c = client!!

            // play command → session → MidiPigeonPlayer → controller PLAYING
            postAndWait("client.play()", COMMAND_TIMEOUT_MS) { c.play() }
            await("play command", COMMAND_TIMEOUT_MS) {
                controller.state.value.status == PlaybackStatus.PLAYING
            }

            postAndWait("client.pause()", COMMAND_TIMEOUT_MS) { c.pause() }
            await("pause command", COMMAND_TIMEOUT_MS) {
                controller.state.value.status == PlaybackStatus.PAUSED
            }

            await("transport notification", NOTIFICATION_TIMEOUT_MS) {
                transportNotificationPosted(context)
            }
            return "play->PLAYING pause->PAUSED transportNotification=posted"
        } finally {
            releaseOnMainThread(clientFuture)
        }
    }

    /** buildAsync() must run on the main thread so the controller binds to the main Looper. */
    private fun connectOnMainThread(context: Context): com.google.common.util.concurrent.ListenableFuture<MediaController> {
        val slot = java.util.concurrent.CompletableFuture<com.google.common.util.concurrent.ListenableFuture<MediaController>>()
        mainHandler.post {
            try {
                val token = SessionToken(
                    context.applicationContext,
                    ComponentName(context, MidiPigeonMediaSessionService::class.java),
                )
                slot.complete(MediaController.Builder(context.applicationContext, token).buildAsync())
            } catch (t: Throwable) {
                slot.completeExceptionally(t)
            }
        }
        return slot.get(CONTROLLER_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    }

    private fun releaseOnMainThread(
        future: com.google.common.util.concurrent.ListenableFuture<MediaController>,
    ) {
        val released = CountDownLatch(1)
        mainHandler.post {
            try {
                MediaController.releaseFuture(future)
            } finally {
                released.countDown()
            }
        }
        released.await(CONTROLLER_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    }

    /** Post a client command to the main thread and give the session a moment to route it. */
    private fun postAndWait(what: String, timeoutMs: Long, command: () -> Unit) {
        val done = CountDownLatch(1)
        mainHandler.post {
            try {
                command()
            } finally {
                done.countDown()
            }
        }
        check(done.await(timeoutMs, TimeUnit.MILLISECONDS)) { "$what was not executed" }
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
    private const val CONTROLLER_CONNECT_TIMEOUT_MS = 15_000L
    private const val COMMAND_TIMEOUT_MS = 5_000L
    private const val NOTIFICATION_TIMEOUT_MS = 5_000L
}
