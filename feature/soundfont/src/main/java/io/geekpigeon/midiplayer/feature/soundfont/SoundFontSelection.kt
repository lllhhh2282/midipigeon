package io.geekpigeon.midiplayer.feature.soundfont

/**
 * 应用级内存单例：记录用户显式激活的音色库（plan §6「当前生效库」）。
 * 仅进程内有效——持久化设置（DataStore）属 T6.3 设置轨道，届时本类替换为
 * SettingsRepo 的读取点；UI 与 PlaybackController 接线不变。
 */
object SoundFontSelection {

    @Volatile var currentName: String? = null
        private set

    @Volatile var currentPath: String? = null
        private set

    fun record(name: String, path: String) {
        currentName = name
        currentPath = path
    }

    fun clear() {
        currentName = null
        currentPath = null
    }
}
