// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveGroupedRowSurface
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeAvatar
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeKind
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveTonalBadge
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveHaptic
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveShapes
import io.geekpigeon.midiplayer.core.ui.theme.IconMotion
import io.geekpigeon.midiplayer.core.ui.theme.iconMotion
import io.geekpigeon.midiplayer.core.ui.theme.rememberHaptics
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
 * M3E grouped song row: Clover4/SoftBurst shape avatar, bold title, supporting meta + tabular
 * duration pill, animated favorite heart toggle, and overflow detail menu.
 */
@Composable
fun SongListItem(
    song: Song,
    onClick: () -> Unit,
    onDetailClick: () -> Unit,
    onToggleFavorite: (Song) -> Unit,
    modifier: Modifier = Modifier,
    headlineText: String = song.title,
    index: Int = 0,
    count: Int = 1,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    val haptic = rememberHaptics()
    var menuOpen by remember { mutableStateOf(false) }
    var favTapTrigger by remember { mutableIntStateOf(0) }
    val secondaryMeta = song.artist ?: song.album

    ExpressiveGroupedRowSurface(
        index = index,
        count = count,
        containerColor = containerColor,
        onClick = onClick,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveShapeAvatar(
                shape = if (song.isFavorite) {
                    ExpressiveShapeKind.SoftBurst
                } else {
                    ExpressiveShapeKind.Clover4
                },
                size = 44.dp,
                containerColor = if (song.isFavorite) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                contentColor = if (song.isFavorite) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
            ) {
                Icon(
                    imageVector = Icons.Filled.MusicNote,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = headlineText,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!secondaryMeta.isNullOrBlank()) {
                        Text(
                            text = secondaryMeta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    ExpressiveTonalBadge(
                        text = formatDurationMs(song.durationMs),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        haptic(ExpressiveHaptic.Tap)
                        favTapTrigger++
                        onToggleFavorite(song)
                    },
                ) {
                    Icon(
                        imageVector = if (song.isFavorite) {
                            Icons.Filled.Favorite
                        } else {
                            Icons.Filled.FavoriteBorder
                        },
                        contentDescription = stringResource(
                            if (song.isFavorite) {
                                R.string.library_action_unfavorite
                            } else {
                                R.string.library_action_favorite
                            },
                        ),
                        tint = if (song.isFavorite) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.iconMotion(favTapTrigger, IconMotion.Wiggle),
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.library_action_more),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        shape = ExpressiveShapes.large,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(Icons.Filled.Info, contentDescription = null)
                            },
                            text = { Text(stringResource(R.string.library_action_detail)) },
                            onClick = {
                                menuOpen = false
                                onDetailClick()
                            },
                        )
                    }
                }
            }
        }
    }
}
