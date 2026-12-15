// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.model

import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Pure URI filename extraction and display-title resolution shared by UI, Media3 system playback
 * metadata, Android Auto browsing, and the home screen widget.
 */
object SongDisplayName {

    /**
     * Extracts a clean file name (without path segments, SAF root prefix like `primary:`, query
     * string, or file extension) from a `content://` or `file://` URI string.
     */
    fun filenameFromUri(uri: String): String? {
        if (uri.isBlank()) return null
        val decoded = decodePercentSafely(uri)
            .substringBefore('?')
            .trimEnd('/')
        val segment = decoded
            .substringAfterLast('/')
            .substringAfterLast(':')
            .trim()
        if (segment.isEmpty()) return null
        val withoutExt = segment.substringBeforeLast('.', missingDelimiterValue = segment).trim()
        return withoutExt.ifEmpty { segment }
    }

    /**
     * Resolves what title to show for a song given [showFilename]:
     * - When [showFilename] is true: prefers the decoded filename from [uri], falling back to [songTitle].
     * - When [showFilename] is false: prefers [songTitle], falling back to the decoded filename.
     */
    fun resolve(
        uri: String,
        songTitle: String?,
        showFilename: Boolean,
    ): String {
        val filename = filenameFromUri(uri)
        val cleanTitle = songTitle?.trim()?.takeIf { it.isNotEmpty() }
        return if (showFilename) {
            filename ?: cleanTitle ?: uri
        } else {
            cleanTitle ?: filename ?: uri
        }
    }

    private fun decodePercentSafely(raw: String): String {
        // Preserve literal '+' signs (URLDecoder converts '+' to space; RFC 3986 URIs keep '+').
        val safe = raw.replace("+", "%2B")
        return runCatching { URLDecoder.decode(safe, StandardCharsets.UTF_8.name()) }
            .getOrDefault(raw)
    }
}
