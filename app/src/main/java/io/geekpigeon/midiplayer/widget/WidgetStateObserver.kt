// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import io.geekpigeon.midiplayer.core.data.DisplayPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 小部件状态观察器（T6.2）：订阅 [io.geekpigeon.midiplayer.core.playback.PlaybackController]
 * 的 state，小部件关心的字段（播放状态 + 当前曲 URI）变化时刷新全部实例。
 *
 * 「只在有实例时更新」：每次推送前先经 [GlanceAppWidgetManager.getGlanceIds]
 * 查实例，为空直接返回（不触发任何 RemoteViews 写入）；进程内无实例期间
 * 也保持零 widget 写入，仅维持一条 distinct 后的流收集。
 *
 * 生命周期：由 [MidiPigeonWidgetReceiver.onUpdate]/[onEnabled] 首次触发
 * [ensureStarted]（receiver 回调跑在主线程，仅做一次 volatile 置位），
 * 收集协程在应用进程存活期内持续运行；Glance 1.3 无 updateAll，逐实例
 * [androidx.glance.appwidget.GlanceAppWidget.update]。
 */
object WidgetStateObserver {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var started = false

    fun ensureStarted(context: Context) {
        if (started) return
        synchronized(this) {
            if (started) return
            started = true
        }
        val app = context.applicationContext
        val controller = widgetController(app)
        scope.launch {
            combine(
                controller.state.map { it.status to it.currentSongUri }.distinctUntilChanged(),
                DisplayPrefs.observeShowFilename(app),
            ) { statusAndUri, showFilename ->
                Triple(statusAndUri.first, statusAndUri.second, showFilename)
            }
                .distinctUntilChanged()
                .collect { pushUpdate(app) }
        }
    }

    private suspend fun pushUpdate(context: Context) {
        val ids = runCatching {
            GlanceAppWidgetManager(context).getGlanceIds(MidiPigeonWidget::class.java)
        }.getOrDefault(emptyList())
        if (ids.isEmpty()) return
        val widget = MidiPigeonWidget()
        ids.forEach { id ->
            runCatching { widget.update(context, id) }
        }
    }
}
