// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.soundfont

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 来源：files = 用户导入（files/soundfonts/，可删）；assets = 内置（禁删，plan §6）。 */
enum class SoundFontSource { FILES, ASSETS }

/** 列表项：文件名 / 大小 / 格式（读扩展名）/ 来源 / 绝对路径（assets 未落地为 null）。 */
data class SoundFontItem(
    val name: String,
    val sizeBytes: Long,
    val format: String,
    val source: SoundFontSource,
    val path: String?,
)

data class SoundFontUiState(
    val items: List<SoundFontItem> = emptyList(),
    val activeName: String? = null,
    val busy: Boolean = false,
)

/** 一次性事件（snackbar），SharedFlow 投递无需手动消费。 */
data class SoundFontEvent(@StringRes val textRes: Int, val args: List<Any> = emptyList())

/**
 * 音色库管理页 ViewModel（plan §6）。手工工厂注入（同 LibraryViewModel）：
 * 由 Screen 经 [SoundFontPlaybackEntryPoint] 取 [PlaybackController] 单例后构造。
 *
 * - 列表 = `files/soundfonts/` 扫描 + `assets/soundfonts/` 内置（同名去重：
 *   已惰性复制落地的内置库按本地文件展示，删除后内置项复现）。
 * - 激活：内置项先落地复制再取绝对路径，`PlaybackController.setSoundFontPath(path)`
 *   + `reloadSoundFont()`（热生效）并记录到 [SoundFontSelection]（内存，T6.3 持久化）。
 * - 删除仅对 files 项；若删的是当前激活库，清选择并 `setSoundFontPath(null)`
 *   恢复控制器默认解析顺序。
 * - 当前生效库回显：显式记录优先；无记录时按控制器解析顺序推断
 *   （files 首个 → 内置），与 PlaybackController.resolveSoundFontPath 一致。
 */
class SoundFontViewModel(
    private val appContext: Context,
    private val controller: PlaybackController,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SoundFontUiState())
    val uiState: StateFlow<SoundFontUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<SoundFontEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<SoundFontEvent> = _events.asSharedFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) { scan() }
            _uiState.update { it.copy(items = items, activeName = resolveActive(items)) }
        }
    }

    /** SAF OpenDocument 结果：复制进 files/soundfonts/，拒绝非 SF2/SF3。 */
    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            val result = withContext(Dispatchers.IO) { importInternal(uri) }
            _uiState.update { it.copy(busy = false) }
            when (result) {
                is ImportResult.Ok -> {
                    _events.tryEmit(SoundFontEvent(R.string.soundfont_imported, listOf(result.name)))
                    refresh()
                }
                is ImportResult.Fail ->
                    _events.tryEmit(SoundFontEvent(R.string.soundfont_import_failed, listOf(result.reason)))
            }
        }
    }

    fun activate(item: SoundFontItem) {
        viewModelScope.launch {
            val path = withContext(Dispatchers.IO) {
                when (item.source) {
                    SoundFontSource.FILES -> item.path
                    SoundFontSource.ASSETS -> runCatching { materialize(item.name) }.getOrNull()
                }
            }
            if (path == null) {
                _events.tryEmit(SoundFontEvent(R.string.soundfont_activate_failed, listOf(item.name)))
                return@launch
            }
            controller.setSoundFontPath(path)
            controller.reloadSoundFont()
            SoundFontSelection.record(item.name, path)
            _events.tryEmit(SoundFontEvent(R.string.soundfont_activated, listOf(item.name)))
            refresh()
        }
    }

    fun delete(item: SoundFontItem) {
        val path = item.path
        if (item.source != SoundFontSource.FILES || path == null) return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { File(path).delete() }
            if (ok) {
                if (SoundFontSelection.currentPath == path) {
                    SoundFontSelection.clear()
                    controller.setSoundFontPath(null)
                }
                _events.tryEmit(SoundFontEvent(R.string.soundfont_deleted, listOf(item.name)))
                refresh()
            } else {
                _events.tryEmit(SoundFontEvent(R.string.soundfont_delete_failed, listOf(item.name)))
            }
        }
    }

    // ---- internals（均在 Dispatchers.IO 调用）----

    private sealed interface ImportResult {
        data class Ok(val name: String) : ImportResult
        data class Fail(val reason: String) : ImportResult
    }

    /** 排序/去重统一键：文件名小写（Locale.getDefault），列表固定字典序。 */
    private fun sortKey(name: String): String = name.lowercase(Locale.getDefault())

    private fun scan(): List<SoundFontItem> {
        val dir = File(appContext.filesDir, SOUNDFONTS_DIR).apply { mkdirs() }
        val files = dir.listFiles { f: File -> f.isFile && f.extension.lowercase() in SOUNDFONT_EXTS }
            .orEmpty()
        val fileNames = files.map { sortKey(it.name) }.toSet()
        // 已被复制进 files 的内置库按本地文件展示（可删）；原始 assets 项被遮蔽
        val assetNames = appContext.assets.list(SOUNDFONTS_DIR).orEmpty()
            .filter { it.substringAfterLast('.').lowercase() in SOUNDFONT_EXTS }
            .filter { sortKey(it) !in fileNames }

        // files + assets 合并后按文件名小写字典序全局排序：激活/惰性复制
        // 不改变行的位置（行 key = 文件名，见 SoundFontScreen），只按序插入新行。
        val items = (files.map { f ->
            SoundFontItem(f.name, f.length(), f.extension.lowercase(), SoundFontSource.FILES, f.absolutePath)
        } + assetNames.map { name ->
            SoundFontItem(name, assetSize(name), name.substringAfterLast('.').lowercase(), SoundFontSource.ASSETS, null)
        }).sortedBy { sortKey(it.name) }

        // 激活记录指向的文件已不存在（被删/外部清理）→ 清记录并恢复默认解析
        val recorded = SoundFontSelection.currentPath
        if (recorded != null && files.none { it.absolutePath == recorded }) {
            SoundFontSelection.clear()
            controller.setSoundFontPath(null)
        }
        return items
    }

    private fun resolveActive(items: List<SoundFontItem>): String? {
        SoundFontSelection.currentPath?.let { recorded ->
            items.firstOrNull { it.path == recorded }?.let { return it.name }
        }
        // 与 PlaybackController 默认解析顺序一致：files 首个 → 内置 assets
        return items.firstOrNull { it.source == SoundFontSource.FILES }?.name
            ?: items.firstOrNull()?.name
    }

    private fun importInternal(uri: Uri): ImportResult {
        val resolver = appContext.contentResolver
        val displayName = queryDisplayName(resolver, uri)
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: return ImportResult.Fail(appContext.getString(R.string.soundfont_import_name_missing))
        val ext = displayName.substringAfterLast('.', "").lowercase()
        if (ext !in SOUNDFONT_EXTS) {
            return ImportResult.Fail(appContext.getString(R.string.soundfont_unsupported))
        }
        val dir = File(appContext.filesDir, SOUNDFONTS_DIR).apply { mkdirs() }
        val target = uniqueTarget(dir, sanitize(displayName))
        return runCatching {
            resolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IOException("openInputStream($uri) returned null")
            if (target.length() == 0L) throw IOException("empty file")
            ImportResult.Ok(target.name)
        }.getOrElse { e ->
            target.delete()
            ImportResult.Fail(e.message ?: e.toString())
        }
    }

    /** 内置 assets 音色库惰性复制到 files/soundfonts/（与控制器首开播放同款落地）。 */
    private fun materialize(assetName: String): String {
        val dir = File(appContext.filesDir, SOUNDFONTS_DIR).apply { mkdirs() }
        val out = uniqueTarget(dir, assetName)
        appContext.assets.open("$SOUNDFONTS_DIR/$assetName").use { input ->
            out.outputStream().use { input.copyTo(it) }
        }
        return out.absolutePath
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? =
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx < 0) null else c.getString(idx)
            }
        }.getOrNull()

    private fun assetSize(name: String): Long =
        runCatching { appContext.assets.open("$SOUNDFONTS_DIR/$name").use { it.available().toLong() } }
            .getOrDefault(0L)

    /** 重名追加 " (n)"，避免覆盖已导入/已落地的同名字体。 */
    private fun uniqueTarget(dir: File, name: String): File {
        val ext = name.substringAfterLast('.', "")
        val base = if (ext.isEmpty()) name else name.removeSuffix(".$ext")
        var candidate = File(dir, name)
        var n = 1
        while (candidate.exists()) {
            candidate = File(dir, if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext")
            n++
        }
        return candidate
    }

    /** 去掉路径分隔符与控制字符，保留展示名主体。 */
    private fun sanitize(name: String): String =
        name.substringAfterLast('/').substringAfterLast('\\').filter { !it.isISOControl() }

    companion object {
        private const val SOUNDFONTS_DIR = "soundfonts"
        private val SOUNDFONT_EXTS = setOf("sf2", "sf3")
    }
}
