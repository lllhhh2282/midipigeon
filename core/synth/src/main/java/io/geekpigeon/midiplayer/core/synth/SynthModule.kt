// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.synth

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * 契约 B Hilt binding（T1.1）：全应用唯一的 [SynthEngine] 单例。
 * UI 轨道拿到 @HiltViewModel 后即可注入 `SynthEngine`（替换 FakeSynthEngine）。
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SynthModule {

    @Binds
    @Singleton
    abstract fun bindSynthEngine(impl: NativeSynthEngine): SynthEngine
}
