// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import dagger.hilt.android.EntryPointAccessors
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import io.geekpigeon.midiplayer.core.synth.SynthEngine
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme

/**
 * 设置页（plan §8 页面5）：默认音色库（入口跳转音色库 Tab，当前生效回显）、
 * 「移调作用打击乐」开关（PlaybackController.setTransposePolicy）、
 * EQ 预设（内置预设表 → SynthEngine.setEq，当前生效高亮）、
 * 关于（versionName + 开源许可证页）、debug 构建「运行诊断」入口。
 *
 * [onNavigateToSoundFonts] 由 :app 导航接线到音色库 Tab；
 * [playbackController] / [synthEngine] 可注入以便预览；默认经
 * [SettingsEntryPoint] 取应用级单例（同 SoundFontScreen 模式）。
 */
@Composable
fun SettingsScreen(
    onNavigateToSoundFonts: () -> Unit = {},
    playbackController: PlaybackController? = null,
    synthEngine: SynthEngine? = null,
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

    // 从音色库 Tab 返回（ON_RESUME）时刷新「当前生效」回显。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshSoundFontEcho()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showLicenses by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showLicenses) { showLicenses = false }

    val context = LocalContext.current
    SettingsScreenContent(
        state = state,
        showLicenses = showLicenses,
        onSoundFontClick = onNavigateToSoundFonts,
        onTransposeDrumsChange = viewModel::setTransposeDrums,
        onEqPresetClick = viewModel::applyEqPreset,
        onLicensesClick = { showLicenses = true },
        onLicensesBack = { showLicenses = false },
        onDiagnoseClick = { context.startActivity(SettingsViewModel.diagnoseIntent(context)) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreenContent(
    state: SettingsUiState,
    showLicenses: Boolean = false,
    onSoundFontClick: () -> Unit = {},
    onTransposeDrumsChange: (Boolean) -> Unit = {},
    onEqPresetClick: (EqPreset) -> Unit = {},
    onLicensesClick: () -> Unit = {},
    onLicensesBack: () -> Unit = {},
    onDiagnoseClick: () -> Unit = {},
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (showLicenses) R.string.settings_licenses_title else R.string.settings_title,
                        ),
                    )
                },
                navigationIcon = {
                    if (showLicenses) {
                        IconButton(onClick = onLicensesBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.settings_back),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (showLicenses) {
            LicensesPage(licensesText = state.licensesText, padding = padding)
        } else {
            SettingsList(
                state = state,
                padding = padding,
                onSoundFontClick = onSoundFontClick,
                onTransposeDrumsChange = onTransposeDrumsChange,
                onEqPresetClick = onEqPresetClick,
                onLicensesClick = onLicensesClick,
                onDiagnoseClick = onDiagnoseClick,
            )
        }
    }
}

@Composable
private fun SettingsList(
    state: SettingsUiState,
    padding: PaddingValues,
    onSoundFontClick: () -> Unit,
    onTransposeDrumsChange: (Boolean) -> Unit,
    onEqPresetClick: (EqPreset) -> Unit,
    onLicensesClick: () -> Unit,
    onDiagnoseClick: () -> Unit,
) {
    LazyColumn(modifier = Modifier.padding(padding)) {
        item { SettingsSectionHeader(stringResource(R.string.settings_section_soundfont)) }

        item {
            ListItem(
                leadingContent = { Icon(Icons.Filled.Piano, contentDescription = null) },
                headlineContent = { Text(stringResource(R.string.settings_default_soundfont)) },
                supportingContent = {
                    Text(
                        state.soundFontName
                            ?: stringResource(R.string.settings_default_soundfont_auto),
                    )
                },
                trailingContent = {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                    )
                },
                modifier = Modifier.clickable(onClick = onSoundFontClick),
            )
        }

        item { HorizontalDivider() }
        item { SettingsSectionHeader(stringResource(R.string.settings_section_playback)) }

        item {
            ListItem(
                leadingContent = { Icon(Icons.Filled.SyncAlt, contentDescription = null) },
                headlineContent = { Text(stringResource(R.string.settings_transpose_drums)) },
                supportingContent = {
                    Text(stringResource(R.string.settings_transpose_drums_hint))
                },
                trailingContent = {
                    Switch(
                        checked = state.transposeDrums,
                        onCheckedChange = null,
                    )
                },
                modifier = Modifier.clickable { onTransposeDrumsChange(!state.transposeDrums) },
            )
        }

        item { HorizontalDivider() }
        item {
            SettingsSectionHeader(
                stringResource(R.string.settings_section_eq),
                leadingIcon = {
                    Icon(
                        Icons.Filled.GraphicEq,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                },
            )
        }

        EqPreset.entries.forEach { preset ->
            item {
                val selected = preset == state.eqPreset
                ListItem(
                    headlineContent = { Text(stringResource(preset.labelRes)) },
                    trailingContent = {
                        RadioButton(selected = selected, onClick = null)
                    },
                    modifier = Modifier.selectable(
                        selected = selected,
                        onClick = { onEqPresetClick(preset) },
                    ),
                )
            }
        }

        item { HorizontalDivider() }
        item { SettingsSectionHeader(stringResource(R.string.settings_section_about)) }

        item {
            ListItem(
                leadingContent = { Icon(Icons.Filled.Info, contentDescription = null) },
                headlineContent = { Text(stringResource(R.string.settings_version)) },
                supportingContent = {
                    Text(state.versionName ?: stringResource(R.string.settings_version_unknown))
                },
            )
        }

        item {
            ListItem(
                leadingContent = { Icon(Icons.Filled.Article, contentDescription = null) },
                headlineContent = { Text(stringResource(R.string.settings_licenses)) },
                trailingContent = {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                    )
                },
                modifier = Modifier.clickable(onClick = onLicensesClick),
            )
        }

        if (state.diagnoseAvailable) {
            item {
                ListItem(
                    leadingContent = {
                        Icon(Icons.Filled.BugReport, contentDescription = null)
                    },
                    headlineContent = { Text(stringResource(R.string.settings_diagnose)) },
                    trailingContent = {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                        )
                    },
                    modifier = Modifier.clickable(onClick = onDiagnoseClick),
                )
            }
        }
    }
}

@Composable
private fun LicensesPage(licensesText: String?, padding: PaddingValues) {
    Column(
        modifier = Modifier
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        // 文本随 NOTICE 更新，包 SelectionContainer 使许可证文本可复制
        SelectionContainer {
            Text(
                text = licensesText.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun SettingsSectionHeader(
    text: String,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            leadingIcon?.invoke()
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    MidiPigeonTheme {
        SettingsScreenContent(
            state = SettingsUiState(
                soundFontName = "FluidR3Mono_GM.sf3",
                transposeDrums = false,
                eqPreset = EqPreset.BASS_BOOST,
                versionName = "0.1.0",
                licensesText = "MIDIPigeon\n==========\n",
                diagnoseAvailable = true,
            ),
        )
    }
}
