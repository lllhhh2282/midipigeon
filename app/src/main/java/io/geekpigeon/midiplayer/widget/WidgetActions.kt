// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback

/**
 * 小部件可访问文案常量（中文字面量内聚在本包内：strings.xml 属 orchestrator
 * 看管的共享文件，不在本任务写入范围内）。
 */
internal object WidgetStrings {
    const val PREVIOUS = "上一首"
    const val PLAY = "播放"
    const val PAUSE = "暂停"
    const val NEXT = "下一首"
}

/** [androidx.glance.action.Action] 工厂，供小部件组合使用。 */
internal object WidgetActions {
    fun previous(): Action = actionRunCallback<WidgetPreviousAction>()
    fun toggle(): Action = actionRunCallback<WidgetToggleAction>()
    fun next(): Action = actionRunCallback<WidgetNextAction>()
}

/**
 * 播放/暂停切换。PlaybackController.toggle() 自带状态守卫
 * （LOADING/IDLE 时 play() 短路），回调内无需再判。
 */
class WidgetToggleAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        widgetController(context).toggle()
    }
}

/** 上一首：复用控制器「播放超 3 秒先回开头」语义。 */
class WidgetPreviousAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        widgetController(context).skipToPrevious()
    }
}

class WidgetNextAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        widgetController(context).skipToNext()
    }
}
