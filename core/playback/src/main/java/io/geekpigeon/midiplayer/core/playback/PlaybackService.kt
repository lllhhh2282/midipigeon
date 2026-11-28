package io.geekpigeon.midiplayer.core.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import io.geekpigeon.midiplayer.core.model.PlaybackStatus
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 前台播放服务（T1.2，manifest 已声明 `foregroundServiceType="mediaPlayback"`）。
 *
 * 职责：
 * - 播放期持前台 + 播放通知；暂停/出错即退前台（最小可行，T1.6 由 W-int
 *   以 Media3 重写通知/线控）。
 * - 音频焦点：`requestAudioFocus(GAIN)` 抢占；LOSS→暂停、LOSS_TRANSIENT→
 *   暂停并记住自动恢复、CAN_DUCK→降音量（controller duck 回流）、
 *   GAIN→解除 duck 并按需恢复播放（plan §5）。
 * - 拔出耳机（ACTION_AUDIO_BECOMING_NOISY）→暂停。
 *
 * 播放编排本身在 [PlaybackController]（应用级单例）；本服务不暴露 binder，
 * 通知按钮经 action intent 回到 [onStartCommand]。
 */
@AndroidEntryPoint
class PlaybackService : Service() {

    @Inject lateinit var controller: PlaybackController

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var audioManager: AudioManager

    private var focusRequest: AudioFocusRequest? = null
    private var hasFocus = false
    private var pausedForTransientLoss = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) controller.pause()
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedForTransientLoss = false
                controller.pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                pausedForTransientLoss =
                    controller.state.value.status == PlaybackStatus.PLAYING
                controller.pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                controller.setDucked(true)
            AudioManager.AUDIOFOCUS_GAIN -> {
                controller.setDucked(false)
                if (pausedForTransientLoss) {
                    pausedForTransientLoss = false
                    controller.play()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        createNotificationChannel()
        ContextCompat.registerReceiver(
            this,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        serviceScope.launch {
            controller.state
                .map { it.status }
                .distinctUntilChanged()
                .collect { status ->
                    if (status == PlaybackStatus.PLAYING) {
                        if (ensureAudioFocus()) {
                            startForegroundWithNotification()
                        } else {
                            controller.pause()
                        }
                    } else {
                        stopForegroundAndAbandonFocus()
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> controller.play()
            ACTION_PAUSE -> controller.pause()
            else -> {
                // 被 startForegroundService 拉起：立即同步前台状态，满足 5s 时限
                if (controller.state.value.status == PlaybackStatus.PLAYING) {
                    if (ensureAudioFocus()) startForegroundWithNotification()
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(noisyReceiver)
        abandonAudioFocus()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        serviceScope.cancel()
    }

    // ---- 音频焦点 ----

    private fun ensureAudioFocus(): Boolean {
        if (hasFocus) return true
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val request = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(focusListener)
                .setWillPauseWhenDucked(false) // duck 走降音量（plan §5）
                .build()
        } else {
            null
        }
        val granted = if (request != null) {
            focusRequest = request
            audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN,
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        hasFocus = granted
        return granted
    }

    private fun abandonAudioFocus() {
        if (!hasFocus) return
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            ?: @Suppress("DEPRECATION") audioManager.abandonAudioFocus(focusListener)
        focusRequest = null
        hasFocus = false
    }

    // ---- 前台 / 通知 ----

    private fun startForegroundWithNotification() {
        val s = controller.state.value
        val notification = buildNotification(songTitle(s.currentSongUri), playing = true)
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            },
        )
    }

    private fun stopForegroundAndAbandonFocus() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        abandonAudioFocus()
    }

    private fun buildNotification(title: String, playing: Boolean): Notification {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentIntent = PendingIntent.getActivity(
            this, 0, launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val toggleIntent = PendingIntent.getService(
            this, 1,
            Intent(this, PlaybackService::class.java)
                .setAction(if (playing) ACTION_PAUSE else ACTION_PLAY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mp_notification)
            .setContentTitle(title)
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setOngoing(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                if (playing) R.drawable.ic_mp_pause else R.drawable.ic_mp_play,
                getString(if (playing) R.string.mp_playback_pause else R.string.mp_playback_play),
                toggleIntent,
            )
            .build()
    }

    private fun songTitle(uri: String?): String =
        uri?.substringAfterLast('/')?.substringBefore('?')?.takeIf { it.isNotBlank() }
            ?: getString(R.string.mp_playback_notification_title)

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.mp_playback_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        channel.setShowBadge(false)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "playback"
        private const val NOTIFICATION_ID = 0x4D50 // "MP"
        const val ACTION_PLAY = "io.geekpigeon.midiplayer.core.playback.action.PLAY"
        const val ACTION_PAUSE = "io.geekpigeon.midiplayer.core.playback.action.PAUSE"
    }
}
