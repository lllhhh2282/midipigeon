// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.soundfont

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.geekpigeon.midiplayer.core.playback.PlaybackController

/**
 * 手工工厂注入的 ViewModel（同 LibraryViewModel 约定，不经 @HiltViewModel）
 * 经此 EntryPoint 取应用级 [PlaybackController] 单例——与 DiagnoseActivity
 * 同款模式；本模块应用 Hilt 插件后该入口随跨模块聚合进入 app 组件。
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SoundFontPlaybackEntryPoint {
    fun playbackController(): PlaybackController
}
