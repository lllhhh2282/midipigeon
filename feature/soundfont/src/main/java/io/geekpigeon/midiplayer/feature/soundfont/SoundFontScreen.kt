// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.soundfont

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import dagger.hilt.android.EntryPointAccessors
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveEmptyState
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveGroupedRowSurface
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveLoadingIndicator
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveMorphingIconButton
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveSectionHeader
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeAvatar
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeKind
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveTonalBadge
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveWavyProgressIndicator
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveHaptic
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveShapes
import io.geekpigeon.midiplayer.core.ui.theme.IconMotion
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonThemeDefaults
import io.geekpigeon.midiplayer.core.ui.theme.iconMotion
import io.geekpigeon.midiplayer.core.ui.theme.rememberHaptics
import io.geekpigeon.midiplayer.core.ui.theme.statePulse

/**
 * 音色库管理页（plan §6）：列表项 = 文件名/大小/格式(sf2|sf3)/来源(files|assets)/
 * 激活态；操作 = SAF 导入（OpenDocument 复制进 files/soundfonts/）、删除
 * （assets 内置禁删）、激活（PlaybackController.setSoundFontPath + 内存记录）。
 *
 * 音色库已降为设置子页：[onBack] 非空时在顶栏显示返回箭头。
 */
@Composable
fun SoundFontScreen(
    onBack: (() -> Unit)? = null,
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
        onBack = onBack,
        onImportClick = { importLauncher.launch(arrayOf("*/*")) },
        onRefreshClick = viewModel::refresh,
        onActivate = viewModel::activate,
        onDelete = viewModel::delete,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SoundFontScreenContent(
    state: SoundFontUiState,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onBack: (() -> Unit)? = null,
    onImportClick: () -> Unit = {},
    onRefreshClick: () -> Unit = {},
    onActivate: (SoundFontItem) -> Unit = {},
    onDelete: (SoundFontItem) -> Unit = {},
) {
    val haptic = rememberHaptics()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val fabExpanded by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 40 }
    }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var pendingDelete by remember { mutableStateOf<SoundFontItem?>(null) }

    val activeItem = remember(state.items, state.activeName) {
        state.items.firstOrNull { it.name == state.activeName }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.soundfont_title),
                        style = MidiPigeonThemeDefaults.expressiveType.headlineLargeEmphasized,
                    )
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.soundfont_back),
                            )
                        }
                    }
                },
                actions = {
                    ExpressiveMorphingIconButton(
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            refreshTrigger++
                            onRefreshClick()
                        },
                        enabled = !state.busy,
                        contentDescription = stringResource(R.string.soundfont_refresh),
                        size = 44.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Sync,
                            contentDescription = null,
                            modifier = Modifier.iconMotion(refreshTrigger, IconMotion.Spin),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            if (state.items.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    expanded = fabExpanded,
                    onClick = {
                        if (!state.busy) {
                            haptic(ExpressiveHaptic.Tap)
                            onImportClick()
                        }
                    },
                    shape = ExpressiveShapes.large,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = {
                        Text(
                            text = stringResource(R.string.soundfont_import_short),
                            style = MidiPigeonThemeDefaults.expressiveType.labelLargeEmphasized,
                        )
                    },
                )
            }
        },
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = ExpressiveShapes.large,
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (state.items.isEmpty() && !state.busy) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ExpressiveEmptyState(
                        icon = Icons.Filled.Piano,
                        title = stringResource(R.string.soundfont_title),
                        supportingText = stringResource(R.string.soundfont_empty),
                        heroShape = ExpressiveShapeKind.Cookie9,
                        actionLabel = stringResource(R.string.soundfont_import_short),
                        onAction = onImportClick,
                    )
                }
                return@Scaffold
            }

            val motion = MidiPigeonThemeDefaults.motionScheme
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            ) {
                if (state.busy) {
                    item(key = "busy") {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = ExpressiveShapes.largeIncreased,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    ExpressiveLoadingIndicator(size = 32.dp)
                                    Text(
                                        text = stringResource(R.string.soundfont_busy_label),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                }
                                ExpressiveWavyProgressIndicator()
                            }
                        }
                    }
                }

                // Active SoundFont Hero Card
                if (activeItem != null) {
                    item(key = "active_hero") {
                        ActiveSoundFontHeroCard(
                            item = activeItem,
                            modifier = Modifier.padding(bottom = 18.dp),
                        )
                    }
                }

                item(key = "list_header") {
                    ExpressiveSectionHeader(
                        title = stringResource(R.string.soundfont_list_header),
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }

                // key 用文件名（列表内唯一：assets 被同名 files 遮蔽）——
                // 激活内置库落地后 source 翻转，行身份不变、位置不跳动。
                itemsIndexed(state.items, key = { _, item -> item.name }) { index, item ->
                    SoundFontRow(
                        item = item,
                        active = item.name == state.activeName,
                        index = index,
                        count = state.items.size,
                        onActivate = {
                            haptic(ExpressiveHaptic.Confirm)
                            onActivate(item)
                        },
                        onDeleteRequest = {
                            haptic(ExpressiveHaptic.Tap)
                            pendingDelete = item
                        },
                        modifier = Modifier
                            .padding(bottom = 2.dp)
                            .animateItem(placementSpec = motion.defaultSpatialSpec()),
                    )
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            shape = ExpressiveShapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.soundfont_delete_confirm_title),
                    style = MidiPigeonThemeDefaults.expressiveType.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.soundfont_delete_confirm_body, target.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                ExpressiveMorphingButton(
                    onClick = {
                        haptic(ExpressiveHaptic.Confirm)
                        val item = target
                        pendingDelete = null
                        onDelete(item)
                    },
                    minHeight = 44.dp,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.soundfont_action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.soundfont_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveSoundFontHeroCard(
    item: SoundFontItem,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val sizeLabel = remember(item.sizeBytes) {
        Formatter.formatShortFileSize(context, item.sizeBytes)
    }
    val sourceLabel = stringResource(
        when (item.source) {
            SoundFontSource.FILES -> R.string.soundfont_source_files
            SoundFontSource.ASSETS -> R.string.soundfont_source_assets
        },
    )

    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = ExpressiveShapes.extraLarge,
        modifier = modifier
            .fillMaxWidth()
            .statePulse(item.name),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ExpressiveShapeAvatar(
                shape = ExpressiveShapeKind.Cookie9,
                size = 56.dp,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(
                    imageVector = Icons.Filled.Piano,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.soundfont_active_eyebrow),
                    style = MidiPigeonThemeDefaults.expressiveType.eyebrow,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                )
                Text(
                    text = item.name,
                    style = MidiPigeonThemeDefaults.expressiveType.titleLargeEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ExpressiveTonalBadge(
                        text = item.format.uppercase(),
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    ExpressiveTonalBadge(
                        text = sizeLabel,
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    ExpressiveTonalBadge(
                        text = sourceLabel,
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoundFontRow(
    item: SoundFontItem,
    active: Boolean,
    index: Int,
    count: Int,
    onActivate: () -> Unit,
    onDeleteRequest: () -> Unit,
    modifier: Modifier = Modifier,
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
    val baseShape = when (item.source) {
        SoundFontSource.FILES -> ExpressiveShapeKind.Cookie9
        SoundFontSource.ASSETS -> ExpressiveShapeKind.Gem
    }

    ExpressiveGroupedRowSurface(
        index = index,
        count = count,
        selected = active,
        onClick = onActivate,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveShapeAvatar(
                shape = if (active) ExpressiveShapeKind.SoftBurst else baseShape,
                size = 44.dp,
                containerColor = if (active) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (active) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            ) {
                Icon(
                    imageVector = if (active) Icons.Filled.Check else Icons.Filled.Piano,
                    contentDescription = if (active) stringResource(R.string.soundfont_active) else null,
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = item.name,
                    style = if (active) {
                        MidiPigeonThemeDefaults.expressiveType.titleMediumEmphasized
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ExpressiveTonalBadge(
                        text = item.format.uppercase(),
                        containerColor = if (active) {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = if (active) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    ExpressiveTonalBadge(
                        text = sizeLabel,
                        containerColor = if (active) {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = if (active) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    ExpressiveTonalBadge(
                        text = sourceLabel,
                        containerColor = if (active) {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = if (active) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            if (item.source == SoundFontSource.FILES) {
                IconButton(onClick = onDeleteRequest) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = stringResource(R.string.soundfont_action_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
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
private fun SoundFontScreenLightPreview() {
    val items = listOf(
        previewItem("FluidR3Mono_GM.sf3", 42_000_000, SoundFontSource.ASSETS),
        previewItem("GeneralUser GS.sf2", 29_800_000, SoundFontSource.FILES),
        previewItem("Scc1t2.sf2", 12_300_000, SoundFontSource.FILES),
    )
    MidiPigeonTheme(darkTheme = false, dynamicColor = false) {
        SoundFontScreenContent(
            state = SoundFontUiState(items = items, activeName = items[1].name),
            onBack = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SoundFontScreenDarkPreview() {
    val items = listOf(
        previewItem("FluidR3Mono_GM.sf3", 42_000_000, SoundFontSource.ASSETS),
        previewItem("GeneralUser GS.sf2", 29_800_000, SoundFontSource.FILES),
    )
    MidiPigeonTheme(darkTheme = true, dynamicColor = false) {
        SoundFontScreenContent(
            state = SoundFontUiState(items = items, activeName = items[0].name),
        )
    }
}
