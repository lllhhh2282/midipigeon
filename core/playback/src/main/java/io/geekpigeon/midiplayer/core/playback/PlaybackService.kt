// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.playback

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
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
 * 音频焦点守护服务（T1.2 创建；T1.6 起瘦身——**前台与通知由 Media3
 * [MidiPigeonMediaSessionService] 承担**，本类不再起前台、不再发通知）。
 *
 * 职责：
 * - 音频焦点：`requestAudioFocus(GAIN)` 抢占；LOSS→暂停、LOSS_TRANSIENT→
 *   暂停并记住自动恢复、CAN_DUCK→降音量（controller duck 回流）、
 *   GAIN→解除 duck 并按需恢复播放（plan §5）。
 * - 拔出耳机（ACTION_AUDIO_BECOMING_NOISY）→暂停。
 *
 * 生命周期：由 [MidiPigeonMediaSessionService] 以 BIND_AUTO_CREATE 绑定
 * （onBind 返回本地占位 Binder），随会话服务同生共死。播放编排本身在
 * [PlaybackController]（应用级单例）。
 */
@AndroidEntryPoint
class PlaybackService : Service() {

    @Inject lateinit var controller: PlaybackController

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var audioManager: AudioManager

    private var focusRequest: AudioFocusRequest? = null
    private var hasFocus = false
    private var pausedForTransientLoss = false

    /** 本地占位 Binder：仅让 BIND_AUTO_CREATE 的连接有确定语义（无跨进程 IPC）。 */
    private val localBinder = Binder()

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
                        if (!ensureAudioFocus()) controller.pause()
                    } else {
                        abandonAudioFocus()
                    }
                }
        }
    }

    override fun onBind(intent: Intent?): IBinder = localBinder

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(noisyReceiver)
        abandonAudioFocus()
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
}
