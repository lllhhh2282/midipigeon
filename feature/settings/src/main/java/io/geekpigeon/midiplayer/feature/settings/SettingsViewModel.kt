// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.geekpigeon.midiplayer.core.data.DisplayPrefs
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import io.geekpigeon.midiplayer.core.synth.SynthEngine
import io.geekpigeon.midiplayer.feature.soundfont.SoundFontSelection
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 设置页状态（plan §8 页面5）。
 *
 * - [soundFontName]：默认音色库当前生效回显；null = 自动（控制器默认解析顺序）。
 *   显式选择以 [SoundFontSelection] 为准；否则按控制器解析顺序推断
 *   （files/soundfonts/ 首个 → 内置 assets），与 PlaybackController 一致。
 * - [openPlayerOnPlay]：点歌后是否展开全屏播放页（[DisplayPrefs]，默认关闭）。
 * - [transposeDrums]：「移调作用打击乐」开关（契约 B setTransposePolicy，默认豁免=false）。
 * - [eqPreset]：当前生效 EQ 预设（高亮用；记录于 [EqPresetSelection]）。
 * - [versionName] / [licensesText]：关于页数据。
 * - [diagnoseAvailable]：debug 构建可解析 `.debug.DiagnoseActivity` 时为 true（§13.1）。
 */
data class SettingsUiState(
    val soundFontName: String? = null,
    val transposeDrums: Boolean = false,
    val showFilename: Boolean = false,
    val openPlayerOnPlay: Boolean = false,
    val eqPreset: EqPreset = EqPreset.FLAT,
    val versionName: String? = null,
    val licensesText: String? = null,
    val diagnoseAvailable: Boolean = false,
)

/**
 * 设置页 ViewModel（T6.3）。手工工厂注入（同 SoundFontViewModel）：
 * 由 Screen 经 [SettingsEntryPoint] 取 [PlaybackController] / [SynthEngine]
 * 单例后构造。设置均为进程内生效：写入单例即生效（同 SoundFontSelection
 * 策略；DataStore 持久化未在本任务范围）。
 */
class SettingsViewModel(
    private val appContext: Context,
    private val controller: PlaybackController,
    private val synthEngine: SynthEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            showFilename = DisplayPrefs.isShowFilename(appContext),
            openPlayerOnPlay = DisplayPrefs.isOpenPlayerOnPlay(appContext),
            eqPreset = EqPresetSelection.current,
        ),
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        refreshSoundFontEcho()
        viewModelScope.launch {
            DisplayPrefs.observeShowFilename(appContext).collect { enabled ->
                _uiState.update { it.copy(showFilename = enabled) }
            }
        }
        viewModelScope.launch {
            DisplayPrefs.observeOpenPlayerOnPlay(appContext).collect { enabled ->
                _uiState.update { it.copy(openPlayerOnPlay = enabled) }
            }
        }
        viewModelScope.launch {
            val about = withContext(Dispatchers.IO) {
                Triple(readVersionName(), readLicensesText(), isDiagnoseResolvable())
            }
            _uiState.update {
                it.copy(
                    versionName = about.first,
                    licensesText = about.second,
                    diagnoseAvailable = about.third,
                )
            }
        }
    }

    /** 回到前台/从音色库页返回时由 Screen 调用，刷新「当前生效」回显。 */
    fun refreshSoundFontEcho() {
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { resolveSoundFontName() }
            _uiState.update { it.copy(soundFontName = name) }
        }
    }

    /** 「移调作用打击乐」：直通 PlaybackController.setTransposePolicy。 */
    fun setTransposeDrums(applyToDrums: Boolean) {
        controller.setTransposePolicy(applyToDrums)
        _uiState.update { it.copy(transposeDrums = applyToDrums) }
    }

    /** 「优先显示文件名」：持久化并同步至曲库、播放列表、标题、系统播放通知与桌面小部件。 */
    fun setShowFilename(enabled: Boolean) {
        DisplayPrefs.setShowFilename(appContext, enabled)
    }

    /** 「点歌后打开播放页」：关闭时点歌留在当前页面，由底部迷你播放器控制。 */
    fun setOpenPlayerOnPlay(enabled: Boolean) {
        DisplayPrefs.setOpenPlayerOnPlay(appContext, enabled)
    }

    /** 应用 EQ 预设：经 SynthEngine.setEq 下发 10 段增益并记录高亮。 */
    fun applyEqPreset(preset: EqPreset) {
        synthEngine.setEq(preset.bands)
        EqPresetSelection.record(preset)
        _uiState.update { it.copy(eqPreset = preset) }
    }

    // ---- internals（除注明外均在 Dispatchers.IO 调用）----

    /** 与 PlaybackController.resolveSoundFontPath 同序：显式 → files 首个 → 内置。 */
    private fun resolveSoundFontName(): String? {
        SoundFontSelection.currentName?.let { return it }
        File(appContext.filesDir, SOUNDFONTS_DIR)
            .listFiles { f: File -> f.isFile && f.extension.lowercase() in SOUNDFONT_EXTS }
            ?.sortedBy { it.name }
            ?.firstOrNull()
            ?.let { return it.name }
        return appContext.assets.list(SOUNDFONTS_DIR)
            ?.firstOrNull { it.substringAfterLast('.').lowercase() in SOUNDFONT_EXTS }
    }

    private fun readVersionName(): String? = runCatching {
        val pm = appContext.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                appContext.packageName,
                PackageManager.PackageInfoFlags.of(0),
            ).versionName
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(appContext.packageName, 0).versionName
        }
    }.getOrNull()

    private fun readLicensesText(): String? = runCatching {
        appContext.resources.openRawResource(R.raw.licenses).bufferedReader().use { it.readText() }
    }.getOrNull()

    /**
     * debug 构建（src/debug manifest）声明 `.debug.DiagnoseActivity`；
     * 类名按 namespace 全限定（applicationIdSuffix 不影响代码包名），
     * Intent 包部分用运行时包名（debug = io.geekpigeon.midiplayer.debug），
     * release 无此类 → resolveActivity 返回 null → 入口隐藏。
     */
    private fun isDiagnoseResolvable(): Boolean = runCatching {
        val intent = diagnoseIntent(appContext)
        val pm = appContext.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
            ) != null
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
        }
    }.getOrDefault(false)

    companion object {
        private const val SOUNDFONTS_DIR = "soundfonts"
        private val SOUNDFONT_EXTS = setOf("sf2", "sf3")

        private const val DIAGNOSE_CLASS = "io.geekpigeon.midiplayer.debug.DiagnoseActivity"

        fun diagnoseIntent(context: Context): Intent =
            Intent().setClassName(context.packageName, DIAGNOSE_CLASS)
    }
}
