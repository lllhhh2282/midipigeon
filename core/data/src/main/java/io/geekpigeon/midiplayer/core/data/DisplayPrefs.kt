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
 *
 * Also holds the "open Now Playing after tapping a song" behaviour (default off: playback
 * starts and the user stays on the current page, with the mini player as feedback).
 */
object DisplayPrefs {

    private const val PREFS_NAME = "midipigeon_ui"
    private const val KEY_SHOW_FILENAME = "library_show_filename"
    private const val KEY_OPEN_PLAYER_ON_PLAY = "open_player_on_play"

    @Volatile
    private var showFilenameFlow: MutableStateFlow<Boolean>? = null

    @Volatile
    private var openPlayerOnPlayFlow: MutableStateFlow<Boolean>? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun ensureFlow(context: Context): MutableStateFlow<Boolean> =
        showFilenameFlow ?: synchronized(this) {
            showFilenameFlow ?: MutableStateFlow(prefs(context).getBoolean(KEY_SHOW_FILENAME, false)).also {
                showFilenameFlow = it
            }
        }

    private fun ensureOpenPlayerFlow(context: Context): MutableStateFlow<Boolean> =
        openPlayerOnPlayFlow ?: synchronized(this) {
            openPlayerOnPlayFlow ?: MutableStateFlow(prefs(context).getBoolean(KEY_OPEN_PLAYER_ON_PLAY, false)).also {
                openPlayerOnPlayFlow = it
            }
        }

    fun observeShowFilename(context: Context): StateFlow<Boolean> =
        ensureFlow(context).asStateFlow()

    fun isShowFilename(context: Context): Boolean = ensureFlow(context).value

    fun setShowFilename(context: Context, value: Boolean) {
        val flow = ensureFlow(context)
        prefs(context).edit { putBoolean(KEY_SHOW_FILENAME, value) }
        flow.value = value
    }

    /** Whether tapping a song should also expand the full-screen Now Playing page. */
    fun observeOpenPlayerOnPlay(context: Context): StateFlow<Boolean> =
        ensureOpenPlayerFlow(context).asStateFlow()

    fun isOpenPlayerOnPlay(context: Context): Boolean = ensureOpenPlayerFlow(context).value

    fun setOpenPlayerOnPlay(context: Context, value: Boolean) {
        val flow = ensureOpenPlayerFlow(context)
        prefs(context).edit { putBoolean(KEY_OPEN_PLAYER_ON_PLAY, value) }
        flow.value = value
    }
}
