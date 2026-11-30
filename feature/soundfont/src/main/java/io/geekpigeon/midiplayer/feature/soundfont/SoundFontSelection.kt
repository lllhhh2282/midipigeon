// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.soundfont

import android.content.Context
import android.content.SharedPreferences

/**
 * 应用级单例：记录用户显式激活的音色库（plan §6「当前生效库」）。
 * P6 起持久化到 SharedPreferences——重启应用后恢复（用户反馈：重启后
 * 总是回到内置库）。Application.onCreate 调 [init] 完成恢复。
 */
object SoundFontSelection {

    private const val PREFS = "midipigeon_soundfont"
    private const val KEY_PATH = "active_path"
    private const val KEY_NAME = "active_name"

    private lateinit var prefs: SharedPreferences

    @Volatile var currentName: String? = null
        private set

    @Volatile var currentPath: String? = null
        private set

    /** 在 Application.onCreate 调用：装载持久化的选择。 */
    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        currentPath = prefs.getString(KEY_PATH, null)
        currentName = prefs.getString(KEY_NAME, null)
    }

    fun record(name: String, path: String) {
        currentName = name
        currentPath = path
        if (::prefs.isInitialized) {
            prefs.edit().putString(KEY_PATH, path).putString(KEY_NAME, name).apply()
        }
    }

    fun clear() {
        currentName = null
        currentPath = null
        if (::prefs.isInitialized) {
            prefs.edit().remove(KEY_PATH).remove(KEY_NAME).apply()
        }
    }
}
