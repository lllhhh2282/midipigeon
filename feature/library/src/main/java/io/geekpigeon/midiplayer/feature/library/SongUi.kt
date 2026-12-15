// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.library

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.geekpigeon.midiplayer.core.model.Playlist
import io.geekpigeon.midiplayer.core.model.Song
import io.geekpigeon.midiplayer.core.model.SongDisplayName
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveGroupedRowSurface
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingTonalButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeAvatar
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeKind
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveTonalBadge
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveHaptic
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveShapes
import io.geekpigeon.midiplayer.core.ui.theme.IconMotion
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonThemeDefaults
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

/** 文件名显示：解码 URI 末段并去扩展名与 `primary:` 前缀；失败回退歌曲标题。 */
fun songFilename(song: Song): String =
    SongDisplayName.filenameFromUri(song.uri) ?: song.title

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
 * duration pill, animated favorite heart toggle, and overflow menu (play next, add to queue,
 * add to playlist, song detail).
 *
 * Multi-select (optional): pass [onLongClick] to let a long-press enter selection mode (exposed to
 * TalkBack as a custom long-click action). While [selectionMode] is true the row toggles on tap,
 * shows a check indicator instead of the favorite/overflow actions, tints to the selected
 * container and reports the `selected` semantics state.
 */
@OptIn(ExperimentalFoundationApi::class)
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
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    selectionMode: Boolean = false,
    selected: Boolean = false,
) {
    val haptic = rememberHaptics()
    var menuOpen by remember { mutableStateOf(false) }
    var favTapTrigger by remember { mutableIntStateOf(0) }
    val secondaryMeta = song.artist ?: song.album
    val useCombinedClick = onLongClick != null || selectionMode
    val isSelected = selectionMode && selected
    val longClickLabel = stringResource(R.string.library_select_action)

    ExpressiveGroupedRowSurface(
        index = index,
        count = count,
        containerColor = containerColor,
        selected = isSelected,
        onClick = if (useCombinedClick) null else onClick,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (useCombinedClick) {
                        Modifier.combinedClickable(
                            onClick = onClick,
                            onLongClick = onLongClick,
                            onLongClickLabel = if (onLongClick != null && !selectionMode) longClickLabel else null,
                            hapticFeedbackEnabled = false,
                        )
                    } else {
                        Modifier
                    },
                )
                .then(
                    if (selectionMode) Modifier.semantics { this.selected = isSelected } else Modifier,
                )
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveShapeAvatar(
                shape = when {
                    isSelected -> ExpressiveShapeKind.Cookie6
                    song.isFavorite -> ExpressiveShapeKind.SoftBurst
                    else -> ExpressiveShapeKind.Clover4
                },
                size = 44.dp,
                containerColor = when {
                    isSelected -> MaterialTheme.colorScheme.primary
                    song.isFavorite -> MaterialTheme.colorScheme.tertiaryContainer
                    else -> MaterialTheme.colorScheme.secondaryContainer
                },
                contentColor = when {
                    isSelected -> MaterialTheme.colorScheme.onPrimary
                    song.isFavorite -> MaterialTheme.colorScheme.onTertiaryContainer
                    else -> MaterialTheme.colorScheme.onSecondaryContainer
                },
            ) {
                Icon(
                    imageVector = if (isSelected) Icons.Filled.Check else Icons.Filled.MusicNote,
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

            if (selectionMode) {
                // Decorative check indicator; the selected state is announced via row semantics.
                Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                return@Row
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
                        if (onPlayNext != null) {
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(Icons.Filled.QueuePlayNext, contentDescription = null)
                                },
                                text = { Text(stringResource(R.string.library_action_play_next)) },
                                onClick = {
                                    menuOpen = false
                                    onPlayNext()
                                },
                            )
                        }
                        if (onAddToQueue != null) {
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(Icons.Filled.AddToQueue, contentDescription = null)
                                },
                                text = { Text(stringResource(R.string.library_action_add_to_queue)) },
                                onClick = {
                                    menuOpen = false
                                    onAddToQueue()
                                },
                            )
                        }
                        if (onAddToPlaylist != null) {
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null)
                                },
                                text = { Text(stringResource(R.string.library_action_add_to_playlist)) },
                                onClick = {
                                    menuOpen = false
                                    onAddToPlaylist()
                                },
                            )
                        }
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

/** Shared M3E modal bottom sheet for picking a target playlist or creating a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddToPlaylistBottomSheet(
    playlists: List<Playlist>,
    onPickPlaylist: (Playlist) -> Unit,
    onCreateNewPlaylist: (String) -> Unit,
    onDismiss: () -> Unit,
    /** Number of songs being added; when > 1 the eyebrow reads "已选 n 首" (multi-select batch). */
    songCount: Int = 1,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = rememberHaptics()
    var showCreateDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (songCount > 1) {
                        stringResource(R.string.library_selection_count, songCount)
                    } else {
                        stringResource(R.string.library_picker_eyebrow)
                    },
                    style = MidiPigeonThemeDefaults.expressiveType.eyebrow,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.library_picker_title),
                    style = MidiPigeonThemeDefaults.expressiveType.headlineSmallEmphasized,
                )
            }

            ExpressiveMorphingTonalButton(
                onClick = {
                    haptic(ExpressiveHaptic.Tap)
                    showCreateDialog = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.library_playlist_new))
            }

            if (playlists.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    itemsIndexed(playlists, key = { _, p -> p.id }) { idx, playlist ->
                        ExpressiveGroupedRowSurface(
                            index = idx,
                            count = playlists.size,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            onClick = {
                                haptic(ExpressiveHaptic.Confirm)
                                onPickPlaylist(playlist)
                            },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                ExpressiveShapeAvatar(
                                    shape = ExpressiveShapeKind.Sunny,
                                    size = 40.dp,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.QueueMusic,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = stringResource(R.string.library_song_count, playlist.songCount),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = stringResource(R.string.library_playlist_new),
            initialName = "",
            confirmLabel = stringResource(R.string.library_playlist_create_confirm),
            onConfirm = { name ->
                showCreateDialog = false
                onCreateNewPlaylist(name)
            },
            onDismiss = { showCreateDialog = false },
        )
    }
}

/** Shared M3E dialog for creating or renaming a playlist. */
@Composable
internal fun PlaylistNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = rememberHaptics()
    var name by remember(initialName) { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = ExpressiveShapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = title,
                style = MidiPigeonThemeDefaults.expressiveType.titleLargeEmphasized,
            )
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.library_playlist_name_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            ExpressiveMorphingButton(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isNotEmpty()) {
                        haptic(ExpressiveHaptic.Confirm)
                        onConfirm(trimmed)
                    }
                },
                enabled = name.isNotBlank(),
                minHeight = 44.dp,
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.library_playlist_cancel))
            }
        },
    )
}
