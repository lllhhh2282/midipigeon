// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.soundfont

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import dagger.hilt.android.EntryPointAccessors
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme

/**
 * 音色库管理页（plan §6）：列表项 = 文件名/大小/格式(sf2|sf3)/来源(files|assets)/
 * 激活态；操作 = SAF 导入（OpenDocument 复制进 files/soundfonts/）、删除
 * （assets 内置禁删）、激活（PlaybackController.setSoundFontPath + 内存记录）。
 *
 * [playbackController] 可注入以便测试/预览；默认经 [SoundFontPlaybackEntryPoint]
 * 取应用级单例，:app 导航接线零成本。ViewModel 手工工厂（同 LibraryViewModel）。
 */
@Composable
fun SoundFontScreen(
    playbackController: PlaybackController? = null,
) {
    val appContext = LocalContext.current.applicationContext
    val controller = remember(playbackController) {
        playbackController
            ?: EntryPointAccessors.fromApplication(appContext, SoundFontPlaybackEntryPoint::class.java)
                .playbackController()
    }
    val viewModel: SoundFontViewModel = viewModel(key = "soundfonts") {
        SoundFontViewModel(appContext, controller)
    }
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(viewModel::importFrom) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            snackbarHostState.showSnackbar(
                appContext.getString(event.textRes, *event.args.toTypedArray()),
            )
        }
    }

    SoundFontScreenContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onImportClick = { importLauncher.launch(arrayOf("*/*")) },
        onRefreshClick = viewModel::refresh,
        onActivate = viewModel::activate,
        onDelete = viewModel::delete,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SoundFontScreenContent(
    state: SoundFontUiState,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onImportClick: () -> Unit = {},
    onRefreshClick: () -> Unit = {},
    onActivate: (SoundFontItem) -> Unit = {},
    onDelete: (SoundFontItem) -> Unit = {},
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.soundfont_title)) },
                actions = {
                    IconButton(onClick = onRefreshClick, enabled = !state.busy) {
                        Icon(
                            Icons.Filled.Sync,
                            contentDescription = stringResource(R.string.soundfont_refresh),
                        )
                    }
                    IconButton(onClick = onImportClick, enabled = !state.busy) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = stringResource(R.string.soundfont_import),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            if (state.busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (state.items.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.soundfont_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@Scaffold
            }

            state.activeName?.let { name ->
                Text(
                    text = stringResource(R.string.soundfont_active_header, name),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            LazyColumn {
                // key 用文件名（列表内唯一：assets 被同名 files 遮蔽）——
                // 激活内置库落地后 source 翻转，行身份不变、位置不跳动。
                items(state.items, key = { it.name }) { item ->
                    SoundFontRow(
                        item = item,
                        active = item.name == state.activeName,
                        onActivate = { onActivate(item) },
                        onDelete = { onDelete(item) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun SoundFontRow(
    item: SoundFontItem,
    active: Boolean,
    onActivate: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val sourceLabel = stringResource(
        when (item.source) {
            SoundFontSource.FILES -> R.string.soundfont_source_files
            SoundFontSource.ASSETS -> R.string.soundfont_source_assets
        },
    )
    val sizeLabel = remember(item.sizeBytes) {
        Formatter.formatShortFileSize(context, item.sizeBytes)
    }
    ListItem(
        headlineContent = {
            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(
                stringResource(
                    R.string.soundfont_item_meta,
                    item.format.uppercase(),
                    sizeLabel,
                    sourceLabel,
                ),
            )
        },
        leadingContent = {
            Icon(Icons.Filled.Piano, contentDescription = null)
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (active) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = stringResource(R.string.soundfont_active),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    IconButton(onClick = onActivate) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = stringResource(R.string.soundfont_action_activate),
                        )
                    }
                }
                if (item.source == SoundFontSource.FILES) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.soundfont_action_delete),
                        )
                    }
                }
            }
        },
        modifier = Modifier.clickable(onClick = onActivate),
    )
}

private fun previewItem(
    name: String,
    size: Long,
    source: SoundFontSource,
) = SoundFontItem(
    name = name,
    sizeBytes = size,
    format = name.substringAfterLast('.').lowercase(),
    source = source,
    path = if (source == SoundFontSource.FILES) "/data/files/soundfonts/$name" else null,
)

@Preview(showBackground = true)
@Composable
private fun SoundFontScreenPreview() {
    val items = listOf(
        previewItem("FluidR3Mono_GM.sf3", 42_000_000, SoundFontSource.ASSETS),
        previewItem("GeneralUser GS.sf2", 29_800_000, SoundFontSource.FILES),
        previewItem("Scc1t2.sf2", 12_300_000, SoundFontSource.FILES),
    )
    MidiPigeonTheme {
        SoundFontScreenContent(
            state = SoundFontUiState(items = items, activeName = items[1].name),
        )
    }
}
