// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.widget

import android.content.Context
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.geekpigeon.midiplayer.core.playback.PlaybackController

/**
 * Glance 小部件的 Hilt 入口（T6.2）：receiver / ActionCallback / 状态观察器
 * 均非 @AndroidEntryPoint 组件，经此 EntryPoint 取应用级 [PlaybackController]
 * 单例——与 DiagnoseActivity、SoundFontPlaybackEntryPoint 同款模式。
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetPlaybackEntryPoint {
    fun playbackController(): PlaybackController
}

/** 三个调用点（widget provideGlance / ActionCallback / 状态观察器）共用的取单例入口。 */
internal fun widgetController(context: Context): PlaybackController =
    EntryPointAccessors.fromApplication(
        context.applicationContext,
        WidgetPlaybackEntryPoint::class.java,
    ).playbackController()
