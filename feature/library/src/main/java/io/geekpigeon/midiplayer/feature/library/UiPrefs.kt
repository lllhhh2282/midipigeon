// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import android.content.Context
import androidx.core.content.edit

/**
 * Library-page UI preferences, persisted across launches (SharedPreferences).
 * Currently holds the "文件名" display toggle only; add more view-level
 * switches here as they arrive.
 */
class UiPrefs(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** True when list rows show the decoded file name instead of song title. */
    val showFilename: Boolean
        get() = prefs.getBoolean(KEY_SHOW_FILENAME, false)

    fun setShowFilename(value: Boolean) {
        prefs.edit { putBoolean(KEY_SHOW_FILENAME, value) }
    }

    companion object {
        private const val PREFS_NAME = "midipigeon_ui"
        private const val KEY_SHOW_FILENAME = "library_show_filename"
    }
}
