// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import io.geekpigeon.midiplayer.core.model.Song
import java.util.Locale

/** m:ss */
fun formatDurationMs(ms: Long): String {
    val totalSeconds = ms / 1_000
    return String.format(Locale.US, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
    bytes >= 1L shl 10 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

/** Shortens a SAF document URI to its last path segment, e.g. "Music/Sub". */
fun folderDisplayName(folderUri: String): String =
    runCatching { Uri.decode(Uri.parse(folderUri).lastPathSegment) ?: folderUri }
        .getOrDefault(folderUri)
        .substringAfterLast('/')

/** 文件名显示：解码 URI 末段并去扩展名（"primary:Music/x.mid" → "x"）；失败回退歌曲标题。 */
fun songFilename(song: Song): String =
    runCatching { Uri.decode(Uri.parse(song.uri).lastPathSegment) ?: song.uri }
        .getOrDefault(song.uri)
        .substringAfterLast('/')
        .substringBeforeLast('.')
        .ifEmpty { song.title }

/** 1-based MIDI channel numbers used by [mask] (bit0..bit15), e.g. "1, 10". */
fun formatChannelMask(mask: Int): String =
    (0..15).filter { (mask shr it) and 1 == 1 }.joinToString { (it + 1).toString() }

/**
 * Circle-of-fifths display for contract A's key signature: (sharps+/flats-, major).
 * E.g. (2, true) → "D 大调", (-3, false) → "C 小调". Out-of-range values are clamped.
 */
fun formatKeySignature(sf: Int, major: Boolean, majorLabel: String, minorLabel: String): String {
    val sharp = arrayOf("", "G", "D", "A", "E", "B", "F♯", "C♯")
    val flat = arrayOf("", "F", "B♭", "E♭", "A♭", "D♭", "G♭", "C♭")
    val minorSharp = arrayOf("", "E", "B", "F♯", "C♯", "G♯", "D♯", "A♯")
    val minorFlat = arrayOf("", "D", "G", "C", "F", "B♭", "E♭", "A♭")
    val clamped = sf.coerceIn(-7, 7)
    val name = when {
        clamped > 0 -> (if (major) sharp else minorSharp)[clamped]
        clamped < 0 -> (if (major) flat else minorFlat)[-clamped]
        else -> if (major) "C" else "A"
    }
    return "$name ${if (major) majorLabel else minorLabel}"
}

/**
 * One library row: title + artist/album + duration, heart toggle and an
 * overflow menu leading to the metadata detail page (T2.3).
 *
 * [headlineText] is resolved by the screen/VM layer (song title by default,
 * decoded file name when the 文件名 toggle is on).
 */
@Composable
fun SongListItem(
    song: Song,
    onClick: () -> Unit,
    onDetailClick: () -> Unit,
    onToggleFavorite: (Song) -> Unit,
    modifier: Modifier = Modifier,
    headlineText: String = song.title,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val subtitle = listOfNotNull(song.artist ?: song.album, formatDurationMs(song.durationMs))
        .joinToString(" · ")

    ListItem(
        headlineContent = {
            Text(headlineText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = {
            Row {
                IconButton(onClick = { onToggleFavorite(song) }) {
                    Icon(
                        imageVector = if (song.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = stringResource(
                            if (song.isFavorite) R.string.library_action_unfavorite else R.string.library_action_favorite,
                        ),
                        tint = if (song.isFavorite) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.library_action_more),
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.library_action_detail)) },
                            onClick = {
                                menuOpen = false
                                onDetailClick()
                            },
                        )
                    }
                }
            }
        },
        modifier = modifier.clickable(onClick = onClick),
    )
}
