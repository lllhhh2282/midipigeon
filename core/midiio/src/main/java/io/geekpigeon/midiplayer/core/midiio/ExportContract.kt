// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midiio

import android.content.Intent
import android.net.Uri
import io.geekpigeon.midiplayer.core.synth.RenderFormat

/**
 * 离线导出的 SAF CreateDocument 契约封装（T3.5, plan §10）。
 *
 * 冻结事实：
 * - WAV 导出的 MIME 固定为 [MIME_WAV]（"audio/wav"），OGG 为 [MIME_OGG]
 *   （"audio/ogg"）；UI 侧用标准 `ActivityResultContracts.CreateDocument(mime)`
 *   或 [createDocumentIntent] 拉起系统保存对话框后，把返回的 uri 交给
 *   [ExportService.start]。
 * - 建议文件名由源 MIDI uri 推导（[suggestedName]），UI 可覆盖。
 */
object ExportContract {

    const val MIME_WAV = "audio/wav"
    const val MIME_OGG = "audio/ogg"

    fun mimeFor(format: RenderFormat): String = when (format) {
        RenderFormat.WAV -> MIME_WAV
        RenderFormat.OGG -> MIME_OGG
    }

    /** MIME → 导出格式；无法识别（含为空）时返回 null。 */
    fun formatFor(mime: String?): RenderFormat? = when (mime) {
        MIME_WAV -> RenderFormat.WAV
        MIME_OGG -> RenderFormat.OGG
        else -> null
    }

    /**
     * `ACTION_CREATE_DOCUMENT` Intent 工厂（plan §10：SAF 选保存位置）。
     * 与标准 CreateDocument 契约等价，供不便使用 ActivityResultContract
     * 的调用点直接使用。
     */
    fun createDocumentIntent(suggestedName: String, format: RenderFormat): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mimeFor(format)
            putExtra(Intent.EXTRA_TITLE, suggestedName)
        }

    /**
     * 默认导出文件名：取源 uri 最后一段路径的 stem（去扩展名），清洗文件系统
     * 非法字符，追加导出格式扩展名；推导不出有效 stem 时回退 "export.<ext>"。
     */
    fun suggestedName(sourceUri: String, format: RenderFormat): String {
        val last = Uri.parse(sourceUri).lastPathSegment
            ?: sourceUri.substringAfterLast('/', "export")
        val stem = last.substringBeforeLast('.')
            .replace(ILLEGAL_FILE_NAME_CHARS, "_")
            .ifBlank { "export" }
        return "$stem.${format.name.lowercase()}"
    }

    private val ILLEGAL_FILE_NAME_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
}
