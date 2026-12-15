// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.playback

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import dagger.hilt.android.AndroidEntryPoint
import io.geekpigeon.midiplayer.core.data.DisplayPrefs
import io.geekpigeon.midiplayer.core.data.LibraryRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** 1.11.1 中 [MediaLibrarySession] 为 [MediaLibraryService] 的嵌套类型。 */
private typealias MediaLibrarySession = MediaLibraryService.MediaLibrarySession

/**
 * Media3 `MediaLibraryService`（T1.6，plan §9；manifest 已声明并带
 * `androidx.media3.session.MediaLibraryService` intent-filter）。
 *
 * 职责：
 * - 持有 [MidiPigeonPlayer]（桥接 [PlaybackController]）与 `MediaLibrarySession`；
 *   通知栏、蓝牙/线控媒体键、锁屏控制全部由 media3 一套实现覆盖
 *   （`DefaultMediaNotificationProvider` + 系统媒体键路由到活跃 session）。
 * - **替换 T1.2 最小通知**：前台/通知生命周期由 media3 按播放状态自动管理
 *   （播放中 startForeground，暂停后通知保留、退前台）。
 * - 音频焦点/拔耳机守护仍由 T1.2 的 [PlaybackService] 持有；本服务以
 *   BIND_AUTO_CREATE 绑定它，使其随会话服务同生共死（进程内同一 controller）。
 *
 * 注意：UI 直连 [PlaybackController]（不经 MediaController），播放可能在没有
 * 外部控制器绑定时开始，因此 onCreate 里显式 `addSession(session)`——否则
 * media3 的通知/前台机制（MediaNotificationManager 的内部控制器）不会启动
 * （裸 startForegroundService 不会触发 onGetSession 的自动注册路径）。
 *
 * Library 浏览节点（onGetLibraryRoot/onGetItem/onGetChildren，Android Auto 用，
 * plan §9）由 [MediaLibraryBrowseCallback] 提供（T6.1）；数据经
 * [LibraryRepository.create] 直连，不经 Hilt（保持服务现有注入面不变）。
 */
@AndroidEntryPoint
class MidiPigeonMediaSessionService : MediaLibraryService() {

    @Inject
    lateinit var controller: PlaybackController

    private lateinit var player: MidiPigeonPlayer
    private lateinit var session: MediaLibrarySession

    /** 焦点守护服务绑定（见类 KDoc）。 */
    private var focusGuardBinder: IBinder? = null
    private val focusGuardConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            focusGuardBinder = service
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            focusGuardBinder = null
        }
    }

    /** T6.1：Android Auto 库浏览（最近/收藏/全部/专辑/艺术家 → Song 叶子）。 */
    private lateinit var libraryCallback: MediaLibraryBrowseCallback

    override fun onCreate() {
        super.onCreate()
        // 系统侧（通知/锁屏/Auto）显示的歌名：根据全局「显示文件名」偏好决定。
        val libraryRepo = LibraryRepository.create(this)
        val showFilenameFlow = DisplayPrefs.observeShowFilename(this)
        player = MidiPigeonPlayer(
            controller = controller,
            resolveTitle = { uri -> libraryRepo.observeSong(uri).first()?.title },
            showFilename = showFilenameFlow,
        )
        libraryCallback = MediaLibraryBrowseCallback(
            library = libraryRepo,
            showFilenameProvider = { showFilenameFlow.value },
        )
        val builder = MediaLibrarySession.Builder(this, player, libraryCallback)
        buildSessionActivity()?.let { builder.setSessionActivity(it) }
        session = builder.build()
        addSession(session)
        bindService(
            Intent(this, PlaybackService::class.java),
            focusGuardConnection,
            Context.BIND_AUTO_CREATE,
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession =
        session

    override fun onDestroy() {
        libraryCallback.shutdown()
        unbindService(focusGuardConnection)
        session.release()
        super.onDestroy()
    }

    /** 点击通知回到应用（等价 T1.2 通知的 contentIntent）。 */
    private fun buildSessionActivity(): PendingIntent? =
        packageManager.getLaunchIntentForPackage(packageName)?.let { launchIntent ->
            PendingIntent.getActivity(
                this,
                0,
                launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
}
