// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midiio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import io.geekpigeon.midiplayer.core.synth.RenderFormat
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 离线导出前台服务（T3.5, plan §10；manifest 已声明
 * `foregroundServiceType="mediaPlayback"`）。
 *
 * - 经 [start] 以 startForegroundService 拉起，[onStartCommand] 同步进前台
 *   （满足 5s 时限），导出本身在 [serviceScope]（Dispatchers.IO）执行，
 *   编排逻辑全部在 [Exporter]。
 * - 并发请求：单实例串行处理，忙时直接回失败通知（导出为分钟级任务，排队
 *   无意义）。
 * - 结束（成功/失败）发通知并退前台；不持音频焦点（导出期间暂停播放）。
 */
@AndroidEntryPoint
class ExportService : Service() {

    @Inject lateinit var exporter: Exporter

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var busy = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val uri = intent?.getStringExtra(EXTRA_URI)
        val outUri = intent?.getStringExtra(EXTRA_OUT_URI)
        val format = intent?.getStringExtra(EXTRA_FORMAT)
            ?.let { runCatching { RenderFormat.valueOf(it) }.getOrNull() }
        if (uri == null || outUri == null || format == null) {
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        if (busy) {
            notifyResult(success = false, message = getString(R.string.mp_export_busy))
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        busy = true
        val applyMixer = intent.getBooleanExtra(EXTRA_APPLY_MIXER, true)
        val displayName = intent.getStringExtra(EXTRA_DISPLAY_NAME)
            ?: ExportContract.suggestedName(uri, format)

        startForegroundWithNotification(displayName)
        serviceScope.launch {
            val result = exporter.export(uri, format, outUri, applyMixer)
            busy = false
            result
                .onSuccess { notifyResult(true, getString(R.string.mp_export_done, displayName)) }
                .onFailure { e -> notifyResult(false, e.message ?: e.toString()) }
            ServiceCompat.stopForeground(this@ExportService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelfResult(startId)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    // ---- 前台 / 通知 ----

    private fun startForegroundWithNotification(displayName: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mp_export)
            .setContentTitle(getString(R.string.mp_export_foreground_title, displayName))
            .setContentIntent(launchContentIntent())
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(0, 0, true) // 渲染为单次 JNI 调用，无细粒度进度
            .build()
        ServiceCompat.startForeground(
            this,
            FOREGROUND_NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            },
        )
    }

    private fun notifyResult(success: Boolean, message: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mp_export)
            .setContentTitle(getString(if (success) R.string.mp_export_done_title else R.string.mp_export_failed_title))
            .setContentText(message)
            .setContentIntent(launchContentIntent())
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java)
            .notify(DONE_NOTIFICATION_ID, notification)
    }

    private fun launchContentIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        packageManager.getLaunchIntentForPackage(packageName),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.mp_export_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        channel.setShowBadge(false)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "export"
        private const val FOREGROUND_NOTIFICATION_ID = 0x4D51 // "MP" + 1（避开 PlaybackService 的 0x4D50）
        private const val DONE_NOTIFICATION_ID = 0x4D52

        private const val EXTRA_URI = "io.geekpigeon.midiplayer.core.midiio.extra.URI"
        private const val EXTRA_OUT_URI = "io.geekpigeon.midiplayer.core.midiio.extra.OUT_URI"
        private const val EXTRA_FORMAT = "io.geekpigeon.midiplayer.core.midiio.extra.FORMAT"
        private const val EXTRA_APPLY_MIXER = "io.geekpigeon.midiplayer.core.midiio.extra.APPLY_MIXER"
        private const val EXTRA_DISPLAY_NAME = "io.geekpigeon.midiplayer.core.midiio.extra.DISPLAY_NAME"

        /**
         * UI 入口：以前台服务发起离线导出（plan §10 全链路：
         * CreateDocument 取 [outUri] → 此处 → 完成/失败通知）。
         */
        fun start(
            context: Context,
            uri: String,
            outFormat: RenderFormat,
            outUri: String,
            applyMixer: Boolean,
            displayName: String? = null,
        ) {
            val intent = Intent(context, ExportService::class.java).apply {
                putExtra(EXTRA_URI, uri)
                putExtra(EXTRA_OUT_URI, outUri)
                putExtra(EXTRA_FORMAT, outFormat.name)
                putExtra(EXTRA_APPLY_MIXER, applyMixer)
                displayName?.let { putExtra(EXTRA_DISPLAY_NAME, it) }
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
