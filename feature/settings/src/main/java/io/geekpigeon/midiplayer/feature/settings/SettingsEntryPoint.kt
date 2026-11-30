// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.settings

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import io.geekpigeon.midiplayer.core.synth.SynthEngine

/**
 * 手工工厂注入的 ViewModel（同 SoundFontViewModel 约定，不经 @HiltViewModel）
 * 经此 EntryPoint 取应用级 [PlaybackController] / [SynthEngine] 单例——
 * SoundFontPlaybackEntryPoint 同款模式；本模块应用 Hilt 插件后该入口随
 * 跨模块聚合进入 app 组件。
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SettingsEntryPoint {
    fun playbackController(): PlaybackController
    fun synthEngine(): SynthEngine
}
