// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import android.content.Context
import io.geekpigeon.midiplayer.core.data.DisplayPrefs
import kotlinx.coroutines.flow.StateFlow

/**
 * Facade over global [DisplayPrefs] kept for source compatibility within :feature:library.
 * Toggling filename display here immediately updates library, playlists, player, system
 * Media3 notification/lock-screen metadata, and the home screen widget.
 */
class UiPrefs(context: Context) {

    private val appContext = context.applicationContext

    val showFilenameFlow: StateFlow<Boolean>
        get() = DisplayPrefs.observeShowFilename(appContext)

    val showFilename: Boolean
        get() = DisplayPrefs.isShowFilename(appContext)

    fun setShowFilename(value: Boolean) {
        DisplayPrefs.setShowFilename(appContext, value)
    }
}
