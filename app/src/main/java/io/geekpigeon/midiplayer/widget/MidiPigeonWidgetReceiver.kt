// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * Glance 小部件 receiver（manifest 已声明同名类 `.widget.MidiPigeonWidgetReceiver`）。
 * 实例增删/系统回调走父类 [GlanceAppWidgetReceiver] 的 glance 更新管线；
 * 本类额外在首次回调时启动 [WidgetStateObserver]，此后播放状态变化
 * （切歌/播放/暂停/装载失败）即驱动小部件刷新。
 */
class MidiPigeonWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = MidiPigeonWidget()

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetStateObserver.ensureStarted(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetStateObserver.ensureStarted(context)
    }
}
