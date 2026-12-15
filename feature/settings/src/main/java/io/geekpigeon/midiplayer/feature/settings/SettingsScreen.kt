// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import dagger.hilt.android.EntryPointAccessors
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import io.geekpigeon.midiplayer.core.synth.SynthEngine
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveGroupedRowSurface
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveSectionHeader
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeAvatar
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeKind
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveTonalBadge
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveHaptic
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveShapes
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonMotionSchemes
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonThemeDefaults
import io.geekpigeon.midiplayer.core.ui.theme.predictiveBack
import io.geekpigeon.midiplayer.core.ui.theme.rememberHaptics
import io.geekpigeon.midiplayer.core.ui.theme.rememberPredictiveBackProgress
import io.geekpigeon.midiplayer.core.ui.theme.rememberReducedMotion
import io.geekpigeon.midiplayer.core.ui.theme.statePulse

/**
 * 设置页（plan 三.5）：分组 = 音频（音色库管理入口 + 当前生效回显、EQ 预设曲线与药丸、
 * 「移调作用打击乐」）· 播放与曲库（优先显示文件名、点歌后打开播放页）· 关于
 * （versionName + 开源许可证页、debug 构建「运行诊断」入口）。
 *
 * [contentPadding] 由应用外壳传入（底部迷你播放器占位），叠加到列表底部留白。
 */
@Composable
fun SettingsScreen(
    onNavigateToSoundFonts: () -> Unit = {},
    playbackController: PlaybackController? = null,
    synthEngine: SynthEngine? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val appContext = LocalContext.current.applicationContext
    val controller = remember(playbackController) {
        playbackController
            ?: EntryPointAccessors.fromApplication(appContext, SettingsEntryPoint::class.java)
                .playbackController()
    }
    val engine = remember(synthEngine) {
        synthEngine
            ?: EntryPointAccessors.fromApplication(appContext, SettingsEntryPoint::class.java)
                .synthEngine()
    }
    val viewModel: SettingsViewModel = viewModel {
        SettingsViewModel(appContext, controller, engine)
    }
    val state by viewModel.uiState.collectAsState()

    // 从音色库子页返回（返回栈条目重新 ON_RESUME）或回到前台时刷新「当前生效」回显。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshSoundFontEcho()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showLicenses by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    SettingsScreenContent(
        state = state,
        showLicenses = showLicenses,
        onSoundFontClick = onNavigateToSoundFonts,
        onTransposeDrumsChange = viewModel::setTransposeDrums,
        onShowFilenameChange = viewModel::setShowFilename,
        onOpenPlayerOnPlayChange = viewModel::setOpenPlayerOnPlay,
        onEqPresetClick = viewModel::applyEqPreset,
        onLicensesClick = { showLicenses = true },
        onLicensesBack = { showLicenses = false },
        onDiagnoseClick = { context.startActivity(SettingsViewModel.diagnoseIntent(context)) },
        contentPadding = contentPadding,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreenContent(
    state: SettingsUiState,
    showLicenses: Boolean = false,
    onSoundFontClick: () -> Unit = {},
    onTransposeDrumsChange: (Boolean) -> Unit = {},
    onShowFilenameChange: (Boolean) -> Unit = {},
    onOpenPlayerOnPlayChange: (Boolean) -> Unit = {},
    onEqPresetClick: (EqPreset) -> Unit = {},
    onLicensesClick: () -> Unit = {},
    onLicensesBack: () -> Unit = {},
    onDiagnoseClick: () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val backProgress = rememberPredictiveBackProgress(
        enabled = showLicenses,
        onBack = onLicensesBack,
    )
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val bottomInset = contentPadding.calculateBottomPadding()

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (showLicenses) {
                    Modifier.predictiveBack(backProgress.value)
                } else {
                    Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                },
            ),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            if (showLicenses) {
                TopAppBar(
                    title = { Text(stringResource(R.string.settings_licenses_title)) },
                    navigationIcon = {
                        IconButton(onClick = onLicensesBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.settings_back),
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                )
            } else {
                LargeTopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MidiPigeonThemeDefaults.expressiveType.headlineLargeEmphasized,
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    scrollBehavior = scrollBehavior,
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
            if (showLicenses) {
                LicensesPage(
                    licensesText = state.licensesText,
                    bottomInset = bottomInset,
                    modifier = Modifier.widthIn(max = 760.dp),
                )
            } else {
                SettingsList(
                    state = state,
                    onSoundFontClick = onSoundFontClick,
                    onTransposeDrumsChange = onTransposeDrumsChange,
                    onShowFilenameChange = onShowFilenameChange,
                    onOpenPlayerOnPlayChange = onOpenPlayerOnPlayChange,
                    onEqPresetClick = onEqPresetClick,
                    onLicensesClick = onLicensesClick,
                    onDiagnoseClick = onDiagnoseClick,
                    bottomInset = bottomInset,
                    modifier = Modifier.widthIn(max = 760.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsList(
    state: SettingsUiState,
    onSoundFontClick: () -> Unit,
    onTransposeDrumsChange: (Boolean) -> Unit,
    onShowFilenameChange: (Boolean) -> Unit,
    onOpenPlayerOnPlayChange: (Boolean) -> Unit,
    onEqPresetClick: (EqPreset) -> Unit,
    onLicensesClick: () -> Unit,
    onDiagnoseClick: () -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val haptic = rememberHaptics()
    val eqPresetLabel = stringResource(state.eqPreset.labelRes)
    val aboutItemCount = if (state.diagnoseAvailable) 3 else 2
    val soundFontLabel = state.soundFontName
        ?: stringResource(R.string.settings_default_soundfont_auto)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 8.dp,
            bottom = 28.dp + bottomInset,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Pattern 7 hero summary card
        item(key = "hero") {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = ExpressiveShapes.extraLarge,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ExpressiveShapeAvatar(
                        shape = ExpressiveShapeKind.Clover4,
                        size = 54.dp,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_brand_name),
                                style = MidiPigeonThemeDefaults.expressiveType.titleLargeEmphasized,
                            )
                            state.versionName?.let { ver ->
                                ExpressiveTonalBadge(
                                    text = "v$ver",
                                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            ExpressiveTonalBadge(
                                text = soundFontLabel,
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            ExpressiveTonalBadge(
                                text = eqPresetLabel,
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        }

        // 音频分组：音色库管理入口 · EQ 预设 · 移调作用打击乐（2dp 分组卡片栈）
        item(key = "section_audio") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ExpressiveSectionHeader(title = stringResource(R.string.settings_section_audio))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ExpressiveGroupedRowSurface(
                        index = 0,
                        count = 3,
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            onSoundFontClick()
                        },
                    ) {
                        SettingsNavigationRowContent(
                            icon = Icons.Filled.Piano,
                            iconShape = ExpressiveShapeKind.Cookie9,
                            title = stringResource(R.string.settings_soundfont_manage),
                            subtitle = soundFontLabel,
                        )
                    }

                    // EQ 预设（实时 10 段均衡器曲线 + 单选药丸预设组）
                    ExpressiveGroupedRowSurface(index = 1, count = 3) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                ExpressiveShapeAvatar(
                                    shape = ExpressiveShapeKind.SoftBurst,
                                    size = 42.dp,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.primary,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.GraphicEq,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_section_eq),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_eq_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                ExpressiveTonalBadge(
                                    text = eqPresetLabel,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }

                            EqCurvePreview(
                                preset = state.eqPreset,
                                contentDescription = stringResource(
                                    R.string.settings_eq_curve_description,
                                    eqPresetLabel,
                                ),
                            )

                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                EqPreset.entries.forEach { preset ->
                                    val selected = preset == state.eqPreset
                                    EqPresetPill(
                                        label = stringResource(preset.labelRes),
                                        selected = selected,
                                        onClick = {
                                            haptic(ExpressiveHaptic.Tap)
                                            onEqPresetClick(preset)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    ExpressiveGroupedRowSurface(
                        index = 2,
                        count = 3,
                        modifier = Modifier.statePulse(state.transposeDrums, squash = 0.985f),
                    ) {
                        SettingsSwitchRowContent(
                            icon = Icons.Filled.SyncAlt,
                            iconShape = ExpressiveShapeKind.Pebble,
                            title = stringResource(R.string.settings_transpose_drums),
                            subtitle = stringResource(R.string.settings_transpose_drums_hint),
                            checked = state.transposeDrums,
                            onCheckedChange = { checked ->
                                haptic(ExpressiveHaptic.Tap)
                                onTransposeDrumsChange(checked)
                            },
                        )
                    }
                }
            }
        }

        // 播放与曲库分组：优先显示文件名 · 点歌后打开播放页
        item(key = "section_playback_library") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ExpressiveSectionHeader(title = stringResource(R.string.settings_section_playback_library))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ExpressiveGroupedRowSurface(
                        index = 0,
                        count = 2,
                        modifier = Modifier.statePulse(state.showFilename, squash = 0.985f),
                    ) {
                        SettingsSwitchRowContent(
                            icon = Icons.Filled.Description,
                            iconShape = ExpressiveShapeKind.Cookie6,
                            title = stringResource(R.string.settings_show_filename),
                            subtitle = stringResource(R.string.settings_show_filename_hint),
                            checked = state.showFilename,
                            onCheckedChange = { checked ->
                                haptic(ExpressiveHaptic.Tap)
                                onShowFilenameChange(checked)
                            },
                        )
                    }

                    ExpressiveGroupedRowSurface(
                        index = 1,
                        count = 2,
                        modifier = Modifier.statePulse(state.openPlayerOnPlay, squash = 0.985f),
                    ) {
                        SettingsSwitchRowContent(
                            icon = Icons.Filled.OpenInFull,
                            iconShape = ExpressiveShapeKind.Clover4,
                            title = stringResource(R.string.settings_open_player_on_play),
                            subtitle = stringResource(R.string.settings_open_player_on_play_hint),
                            checked = state.openPlayerOnPlay,
                            onCheckedChange = { checked ->
                                haptic(ExpressiveHaptic.Tap)
                                onOpenPlayerOnPlayChange(checked)
                            },
                        )
                    }
                }
            }
        }

        // 关于分组（无分割线，2dp 分组卡片栈）
        item(key = "section_about") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ExpressiveSectionHeader(title = stringResource(R.string.settings_section_about))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ExpressiveGroupedRowSurface(index = 0, count = aboutItemCount) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            ExpressiveShapeAvatar(
                                shape = ExpressiveShapeKind.Circle,
                                size = 42.dp,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Info,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Text(
                                text = stringResource(R.string.settings_version),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            ExpressiveTonalBadge(
                                text = state.versionName
                                    ?: stringResource(R.string.settings_version_unknown),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    ExpressiveGroupedRowSurface(
                        index = 1,
                        count = aboutItemCount,
                        onClick = {
                            haptic(ExpressiveHaptic.Tap)
                            onLicensesClick()
                        },
                    ) {
                        SettingsNavigationRowContent(
                            icon = Icons.AutoMirrored.Filled.Article,
                            iconShape = ExpressiveShapeKind.Arch,
                            title = stringResource(R.string.settings_licenses),
                            subtitle = stringResource(R.string.settings_licenses_hint),
                        )
                    }

                    if (state.diagnoseAvailable) {
                        ExpressiveGroupedRowSurface(
                            index = 2,
                            count = aboutItemCount,
                            onClick = {
                                haptic(ExpressiveHaptic.Tap)
                                onDiagnoseClick()
                            },
                        ) {
                            SettingsNavigationRowContent(
                                icon = Icons.Filled.BugReport,
                                iconShape = ExpressiveShapeKind.Gem,
                                title = stringResource(R.string.settings_diagnose),
                                subtitle = stringResource(R.string.settings_diagnose_hint),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSwitchRowContent(
    icon: ImageVector,
    iconShape: ExpressiveShapeKind,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ExpressiveShapeAvatar(
            shape = iconShape,
            size = 42.dp,
            containerColor = if (checked) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            contentColor = if (checked) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            thumbContent = if (checked) {
                {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun SettingsNavigationRowContent(
    icon: ImageVector,
    iconShape: ExpressiveShapeKind,
    title: String,
    subtitle: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ExpressiveShapeAvatar(
            shape = iconShape,
            size = 42.dp,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.primary,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EqPresetPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val standardMotion = remember { MidiPigeonMotionSchemes.standard() }
    val bg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = standardMotion.defaultEffectsSpec(),
        label = "eqPillBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = standardMotion.defaultEffectsSpec(),
        label = "eqPillFg",
    )
    Surface(
        color = bg,
        contentColor = fg,
        shape = CircleShape,
        modifier = Modifier
            .clip(CircleShape)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = if (selected) {
                    MidiPigeonThemeDefaults.expressiveType.labelLargeEmphasized
                } else {
                    MaterialTheme.typography.labelLarge
                },
                maxLines = 1,
            )
        }
    }
}

/** 10 段 EQ 响应曲线平滑预览：切换预设时使用标准弹簧（无多余过冲）平滑插值。 */
@Composable
private fun EqCurvePreview(
    preset: EqPreset,
    contentDescription: String,
) {
    val standardMotion = remember { MidiPigeonMotionSchemes.standard() }
    val reduced = rememberReducedMotion()
    val rawBands = remember(preset) { preset.bands }
    val animatedBands = List(rawBands.size) { index ->
        if (reduced) {
            rawBands[index]
        } else {
            animateFloatAsState(
                targetValue = rawBands[index],
                animationSpec = standardMotion.defaultSpatialSpec(),
                label = "eqBand$index",
            ).value
        }
    }

    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val stageColor = MaterialTheme.colorScheme.surfaceContainerHigh

    Surface(
        color = stageColor,
        shape = ExpressiveShapes.largeIncreased,
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .semantics { this.contentDescription = contentDescription },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val midY = h / 2f

            // 0 dB 参考中线与频段竖点线
            drawLine(
                color = gridColor.copy(alpha = 0.65f),
                start = Offset(0f, midY),
                end = Offset(w, midY),
                strokeWidth = 1.dp.toPx(),
            )
            val count = animatedBands.size
            val pts = List(count) { i ->
                val x = if (count > 1) w * i / (count - 1) else w / 2f
                val norm = (animatedBands[i] / 10f).coerceIn(-1f, 1f)
                val y = midY - norm * (h * 0.42f)
                Offset(x, y)
            }

            val curvePath = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                for (i in 0 until pts.lastIndex) {
                    val p0 = pts[i]
                    val p1 = pts[i + 1]
                    val midX = (p0.x + p1.x) / 2f
                    cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                }
            }
            val fillPath = Path().apply {
                addPath(curvePath)
                lineTo(pts.last().x, midY)
                lineTo(pts.first().x, midY)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.24f), lineColor.copy(alpha = 0.04f)),
                ),
            )
            drawPath(
                path = curvePath,
                color = lineColor,
                style = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            pts.forEach { p ->
                drawCircle(
                    color = lineColor,
                    radius = 3.dp.toPx(),
                    center = p,
                )
            }
        }
    }
}

@Composable
private fun LicensesPage(
    licensesText: String?,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = ExpressiveShapes.extraLarge,
            modifier = Modifier.fillMaxWidth(),
        ) {
            // 文本随 NOTICE 更新，包 SelectionContainer 使许可证文本可复制
            SelectionContainer {
                Text(
                    text = licensesText.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        Spacer(Modifier.height(20.dp + bottomInset))
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenLightPreview() {
    MidiPigeonTheme(darkTheme = false, dynamicColor = false) {
        SettingsScreenContent(
            state = SettingsUiState(
                soundFontName = "FluidR3Mono_GM.sf3",
                transposeDrums = true,
                showFilename = true,
                eqPreset = EqPreset.BASS_BOOST,
                versionName = "1.0.0",
                licensesText = "MIDIPigeon\n==========\n",
                diagnoseAvailable = true,
            ),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenDarkPreview() {
    MidiPigeonTheme(darkTheme = true, dynamicColor = false) {
        SettingsScreenContent(
            state = SettingsUiState(
                soundFontName = "GeneralUser GS.sf2",
                transposeDrums = false,
                openPlayerOnPlay = true,
                eqPreset = EqPreset.CLASSICAL,
                versionName = "1.0.0",
                licensesText = "MIDIPigeon\n==========\n",
                diagnoseAvailable = false,
            ),
        )
    }
}
