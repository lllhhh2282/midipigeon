// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import io.geekpigeon.midiplayer.feature.soundfont.SoundFontSelection
import javax.inject.Inject

@HiltAndroidApp
class MidiPigeonApp : Application() {

    @Inject
    lateinit var playbackController: PlaybackController

    override fun onCreate() {
        super.onCreate()
        // 恢复用户上次激活的音色库（持久化于 SoundFontSelection）。
        SoundFontSelection.init(this)
        SoundFontSelection.currentPath?.let(playbackController::setSoundFontPath)
    }
}
