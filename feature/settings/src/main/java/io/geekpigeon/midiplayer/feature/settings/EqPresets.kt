// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.settings

import androidx.annotation.StringRes

/**
 * EQ 预设表（plan §5：10 段参量 EQ 的预设；预设值内置本模块）。
 * 每预设 = 10 段增益（dB，-12..+12），段序约定见 [BAND_HZ]。
 */
enum class EqPreset(@StringRes val labelRes: Int) {
    FLAT(R.string.eq_preset_flat),
    POP(R.string.eq_preset_pop),
    CLASSICAL(R.string.eq_preset_classical),
    BASS_BOOST(R.string.eq_preset_bass_boost),
    VOCAL(R.string.eq_preset_vocal),
    ;

    /** 10 段增益（dB）。 */
    val bands: FloatArray
        get() = PRESET_TABLE[name]!!.copyOf()

    companion object {
        /** 10 段中心频率（展示用；引擎侧 band 序与此一致，ctl=0x80+band）。 */
        val BAND_HZ = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

        private val PRESET_TABLE: Map<String, FloatArray> = mapOf(
            FLAT.name to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            POP.name to floatArrayOf(-1f, 3f, 4f, 3f, 0f, -1f, -1f, 1f, 2f, 3f),
            CLASSICAL.name to floatArrayOf(4f, 3f, 0f, 0f, 0f, 0f, -2f, -2f, 0f, 4f),
            BASS_BOOST.name to floatArrayOf(7f, 6f, 5f, 3f, 1f, 0f, 0f, 0f, 0f, 0f),
            VOCAL.name to floatArrayOf(-4f, -2f, 0f, 2f, 4f, 4f, 2f, 1f, 0f, -1f),
        )
    }
}

/**
 * 应用级内存单例：记录当前生效的 EQ 预设（供设置页高亮），
 * 与 SoundFontSelection 同策略；进程内有效，重启后回到引擎默认（平直）。
 */
object EqPresetSelection {

    @Volatile var current: EqPreset = EqPreset.FLAT
        private set

    fun record(preset: EqPreset) {
        current = preset
    }
}
