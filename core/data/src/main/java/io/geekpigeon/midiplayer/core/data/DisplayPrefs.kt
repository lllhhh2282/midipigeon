// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide reactive UI display preferences persisted in SharedPreferences.
 *
 * Reuses the legacy `"midipigeon_ui"` / `"library_show_filename"` key so existing users'
 * library toggle migrates seamlessly into the global filename-display option covering
 * library, playlists, player title, queue, Media3 system playback state, and home widget.
 */
object DisplayPrefs {

    private const val PREFS_NAME = "midipigeon_ui"
    private const val KEY_SHOW_FILENAME = "library_show_filename"

    @Volatile
    private var showFilenameFlow: MutableStateFlow<Boolean>? = null

    private fun ensureFlow(context: Context): MutableStateFlow<Boolean> =
        showFilenameFlow ?: synchronized(this) {
            showFilenameFlow ?: run {
                val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                MutableStateFlow(prefs.getBoolean(KEY_SHOW_FILENAME, false)).also {
                    showFilenameFlow = it
                }
            }
        }

    fun observeShowFilename(context: Context): StateFlow<Boolean> =
        ensureFlow(context).asStateFlow()

    fun isShowFilename(context: Context): Boolean = ensureFlow(context).value

    fun setShowFilename(context: Context, value: Boolean) {
        val app = context.applicationContext
        val flow = ensureFlow(app)
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_SHOW_FILENAME, value)
        }
        flow.value = value
    }
}
