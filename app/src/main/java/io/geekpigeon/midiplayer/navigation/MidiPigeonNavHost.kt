// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.navigation

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.geekpigeon.midiplayer.R
import io.geekpigeon.midiplayer.core.data.DisplayPrefs
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveHaptic
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonThemeDefaults
import io.geekpigeon.midiplayer.core.ui.theme.predictiveBack
import io.geekpigeon.midiplayer.core.ui.theme.rememberHaptics
import io.geekpigeon.midiplayer.core.ui.theme.rememberPredictiveBackProgress
import io.geekpigeon.midiplayer.core.ui.theme.rememberReducedMotion
import io.geekpigeon.midiplayer.feature.library.LibraryGroupKind
import io.geekpigeon.midiplayer.feature.library.LibraryGroupScreen
import io.geekpigeon.midiplayer.feature.library.LibraryScreen
import io.geekpigeon.midiplayer.feature.library.PlaylistDetailScreen
import io.geekpigeon.midiplayer.feature.library.PlaylistsScreen
import io.geekpigeon.midiplayer.feature.library.SongDetailScreen
import io.geekpigeon.midiplayer.feature.player.MiniPlayerBar
import io.geekpigeon.midiplayer.feature.player.PlayerScreen
import io.geekpigeon.midiplayer.feature.player.PlayerUiState
import io.geekpigeon.midiplayer.feature.player.PlayerViewModel
import io.geekpigeon.midiplayer.feature.player.hasActiveSong
import io.geekpigeon.midiplayer.feature.settings.SettingsScreen
import io.geekpigeon.midiplayer.feature.soundfont.SoundFontScreen
import kotlinx.coroutines.launch

/**
 * Information architecture (UX refactor):
 *
 * - Three tabs, each its own nested graph so the selected tab is derived from the back stack
 *   hierarchy: 曲库 (start) · 播放列表 · 设置.
 * - Playback is not a tab: a persistent [MiniPlayerBar] sits above the navigation bar and expands
 *   into a full-screen Now Playing overlay (slide up, predictive back / swipe down to collapse).
 * - SoundFonts are a sub-page of Settings; song detail exists inside the library and playlist
 *   graphs so the originating tab stays selected.
 */
object MidiPigeonRoutes {
    const val TAB_LIBRARY = "tab/library"
    const val TAB_PLAYLISTS = "tab/playlists"
    const val TAB_SETTINGS = "tab/settings"

    const val LIBRARY = "library"
    const val LIBRARY_GROUP = "library/group/{kind}/{key}"
    const val PLAYLISTS = "playlists"
    const val PLAYLIST_DETAIL = "playlists/{id}"
    const val SETTINGS = "settings"
    const val SOUNDFONT = "settings/soundfont"

    const val PREFIX_LIBRARY = "library"
    const val PREFIX_PLAYLISTS = "playlists"

    /** Placeholder key for groups that have none (favorites / recent). */
    const val NO_KEY = "_"

    /**
     * Song / folder URIs contain '/' (content://tree/.../document/...) which would break
     * single-segment matching — percent-encode them. NavController URL-decodes path arguments.
     */
    fun songDetail(prefix: String, uri: String) = "$prefix/song/${android.net.Uri.encode(uri)}"

    fun libraryGroup(kind: LibraryGroupKind, key: String) =
        "library/group/${kind.name}/${android.net.Uri.encode(key.ifEmpty { NO_KEY })}"

    fun playlistDetail(id: Long) = "playlists/$id"
}

data class TopLevelDestination(
    val graphRoute: String,
    val startRoute: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    @StringRes val labelRes: Int,
)

val topLevelDestinations = listOf(
    TopLevelDestination(
        graphRoute = MidiPigeonRoutes.TAB_LIBRARY,
        startRoute = MidiPigeonRoutes.LIBRARY,
        selectedIcon = Icons.Filled.LibraryMusic,
        unselectedIcon = Icons.Outlined.LibraryMusic,
        labelRes = R.string.nav_library,
    ),
    TopLevelDestination(
        graphRoute = MidiPigeonRoutes.TAB_PLAYLISTS,
        startRoute = MidiPigeonRoutes.PLAYLISTS,
        selectedIcon = Icons.AutoMirrored.Filled.QueueMusic,
        unselectedIcon = Icons.AutoMirrored.Outlined.QueueMusic,
        labelRes = R.string.nav_playlists,
    ),
    TopLevelDestination(
        graphRoute = MidiPigeonRoutes.TAB_SETTINGS,
        startRoute = MidiPigeonRoutes.SETTINGS,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        labelRes = R.string.nav_settings,
    ),
)

private fun NavDestination?.isInTab(dest: TopLevelDestination): Boolean =
    this?.hierarchy?.any { it.route == dest.graphRoute } == true

/**
 * Switch tabs with saved/restored per-tab state. Re-selecting the current tab pops it back to
 * its root (the familiar "tap again to go to top level" behaviour).
 */
private fun NavHostController.navigateToTab(dest: TopLevelDestination) {
    if (currentDestination.isInTab(dest)) {
        popBackStack(dest.startRoute, inclusive = false)
        return
    }
    navigate(dest.graphRoute) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

/** Playback callbacks shared by every page that can start or enqueue songs. */
private class PlaybackActions(
    val playQueue: (uris: List<String>, startIndex: Int, shuffle: Boolean) -> Unit,
    val playSong: (String) -> Unit,
    val playNext: (String) -> Unit,
    val addToQueue: (String) -> Unit,
)

@Composable
fun MidiPigeonNavHost(
    modifier: Modifier = Modifier,
    /** Incremented by the activity when an external file is opened; expands Now Playing. */
    openNowPlayingSignal: Int = 0,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isTopLevelRoute = topLevelDestinations.any { it.startRoute == currentDestination?.route }
    val context = LocalContext.current

    // Activity-scoped so the mini player, Now Playing and every tab drive the same player.
    val playerViewModel: PlayerViewModel = hiltViewModel(
        viewModelStoreOwner = navController.context as ComponentActivity,
    )
    val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val openPlayerOnPlay by DisplayPrefs.observeOpenPlayerOnPlay(context).collectAsStateWithLifecycle()
    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openNowPlayingSignal) {
        if (openNowPlayingSignal > 0) nowPlayingOpen = true
    }

    val haptic = rememberHaptics()
    val reducedMotion = rememberReducedMotion()
    val motion = MidiPigeonThemeDefaults.motionScheme

    val actions = PlaybackActions(
        playQueue = { uris, startIndex, shuffle ->
            playerViewModel.playQueue(uris = uris, startIndex = startIndex, shuffle = shuffle)
            if (openPlayerOnPlay) nowPlayingOpen = true
        },
        playSong = { uri ->
            playerViewModel.openSong(uri)
            if (openPlayerOnPlay) nowPlayingOpen = true
        },
        playNext = playerViewModel::enqueueNext,
        addToQueue = playerViewModel::enqueueEnd,
    )
    val showMiniPlayer = playerState.hasActiveSong

    val onTabClick: (TopLevelDestination) -> Unit = { dest ->
        haptic(ExpressiveHaptic.Tap)
        navController.navigateToTab(dest)
    }

    Box(modifier = modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp
            val startExpandedRail = maxWidth >= 1200.dp

            if (useRail) {
                val railState = rememberWideNavigationRailState(
                    initialValue = if (startExpandedRail) {
                        WideNavigationRailValue.Expanded
                    } else {
                        WideNavigationRailValue.Collapsed
                    },
                )
                val scope = rememberCoroutineScope()
                LaunchedEffect(startExpandedRail) {
                    if (startExpandedRail) railState.expand() else railState.collapse()
                }

                Row(modifier = Modifier.fillMaxSize()) {
                    WideNavigationRail(
                        state = railState,
                        colors = WideNavigationRailDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        header = {
                            val expanded = railState.targetValue == WideNavigationRailValue.Expanded
                            IconButton(
                                onClick = {
                                    haptic(ExpressiveHaptic.Tap)
                                    scope.launch { railState.toggle() }
                                },
                                modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                            ) {
                                Icon(
                                    imageVector = if (expanded) {
                                        Icons.AutoMirrored.Filled.MenuOpen
                                    } else {
                                        Icons.Filled.Menu
                                    },
                                    contentDescription = stringResource(
                                        if (expanded) R.string.nav_rail_collapse else R.string.nav_rail_expand,
                                    ),
                                )
                            }
                        },
                    ) {
                        val railExpanded = railState.targetValue == WideNavigationRailValue.Expanded
                        topLevelDestinations.forEach { dest ->
                            val selected = currentDestination.isInTab(dest)
                            WideNavigationRailItem(
                                railExpanded = railExpanded,
                                selected = selected,
                                onClick = { onTabClick(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = null,
                                    )
                                },
                                label = { NavLabel(dest.labelRes, selected) },
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            MidiPigeonNavGraph(
                                navController = navController,
                                actions = actions,
                                reducedMotion = reducedMotion,
                            )
                        }
                        MiniPlayerSlot(
                            visible = showMiniPlayer,
                            state = playerState,
                            playerViewModel = playerViewModel,
                            onExpand = { nowPlayingOpen = true },
                            modifier = Modifier.navigationBarsPadding(),
                        )
                    }
                }
            } else {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.surface,
                    // Inner screens own their status-bar insets; the bottom bar owns the nav bar.
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        Column {
                            MiniPlayerSlot(
                                visible = showMiniPlayer,
                                state = playerState,
                                playerViewModel = playerViewModel,
                                onExpand = { nowPlayingOpen = true },
                                modifier = if (isTopLevelRoute) Modifier else Modifier.navigationBarsPadding(),
                            )
                            AnimatedVisibility(
                                visible = isTopLevelRoute,
                                enter = if (reducedMotion) {
                                    fadeIn(motion.defaultEffectsSpec())
                                } else {
                                    expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec())
                                },
                                exit = if (reducedMotion) {
                                    fadeOut(motion.fastEffectsSpec())
                                } else {
                                    shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec())
                                },
                            ) {
                                ShortNavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    topLevelDestinations.forEach { dest ->
                                        val selected = currentDestination.isInTab(dest)
                                        ShortNavigationBarItem(
                                            selected = selected,
                                            onClick = { onTabClick(dest) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = null,
                                                )
                                            },
                                            label = { NavLabel(dest.labelRes, selected) },
                                        )
                                    }
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    MidiPigeonNavGraph(
                        navController = navController,
                        actions = actions,
                        reducedMotion = reducedMotion,
                        modifier = Modifier
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding),
                    )
                }
            }
        }

        // Full-screen Now Playing overlay, layered above the shell so the page underneath keeps
        // its state and scroll position while the player slides up.
        AnimatedVisibility(
            visible = nowPlayingOpen,
            enter = if (reducedMotion) {
                fadeIn(motion.defaultEffectsSpec())
            } else {
                slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec())
            },
            exit = if (reducedMotion) {
                fadeOut(motion.fastEffectsSpec())
            } else {
                slideOutVertically(motion.defaultSpatialSpec()) { it } + fadeOut(motion.slowEffectsSpec())
            },
        ) {
            val backProgress = rememberPredictiveBackProgress(
                enabled = nowPlayingOpen,
                onBack = { nowPlayingOpen = false },
            )
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxSize()
                    .predictiveBack(backProgress.value),
            ) {
                PlayerScreen(
                    viewModel = playerViewModel,
                    onCollapse = { nowPlayingOpen = false },
                    onOpenSongDetail = { uri ->
                        nowPlayingOpen = false
                        val prefix = if (currentDestination.isInTab(topLevelDestinations[1])) {
                            MidiPigeonRoutes.PREFIX_PLAYLISTS
                        } else {
                            MidiPigeonRoutes.PREFIX_LIBRARY
                        }
                        navController.navigate(MidiPigeonRoutes.songDetail(prefix, uri)) {
                            launchSingleTop = true
                        }
                    },
                    onOpenSoundSettings = {
                        nowPlayingOpen = false
                        val settings = topLevelDestinations[2]
                        if (!currentDestination.isInTab(settings)) navController.navigateToTab(settings)
                        navController.navigate(MidiPigeonRoutes.SOUNDFONT) { launchSingleTop = true }
                    },
                )
            }
        }
    }
}

@Composable
private fun NavLabel(@StringRes labelRes: Int, selected: Boolean) {
    Text(
        text = stringResource(labelRes),
        style = if (selected) {
            MidiPigeonThemeDefaults.expressiveType.labelMediumEmphasized
        } else {
            MaterialTheme.typography.labelMedium
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun MiniPlayerSlot(
    visible: Boolean,
    state: PlayerUiState,
    playerViewModel: PlayerViewModel,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val motion = MidiPigeonThemeDefaults.motionScheme
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (reducedMotion) {
            fadeIn(motion.defaultEffectsSpec())
        } else {
            expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec())
        },
        exit = if (reducedMotion) {
            fadeOut(motion.fastEffectsSpec())
        } else {
            shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec())
        },
    ) {
        MiniPlayerBar(
            state = state,
            onPlayPause = playerViewModel::togglePlayPause,
            onNext = playerViewModel::skipToNext,
            onExpand = onExpand,
        )
    }
}

@Composable
private fun MidiPigeonNavGraph(
    navController: NavHostController,
    actions: PlaybackActions,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = MidiPigeonThemeDefaults.motionScheme
    val fadeSpec = motion.defaultEffectsSpec<Float>()
    val detailSpatial = motion.slowSpatialSpec<IntOffset>()

    val detailEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        if (reducedMotion) {
            fadeIn(fadeSpec)
        } else {
            slideInHorizontally(detailSpatial) { it / 3 } + fadeIn(fadeSpec)
        }
    }
    val detailPopExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        if (reducedMotion) {
            fadeOut(fadeSpec)
        } else {
            slideOutHorizontally(detailSpatial) { it / 3 } + fadeOut(fadeSpec)
        }
    }

    fun NavGraphBuilder.songDetailDestination(prefix: String) {
        composable(
            route = "$prefix/song/{uri}",
            arguments = listOf(navArgument("uri") { type = NavType.StringType }),
            enterTransition = detailEnter,
            popExitTransition = detailPopExit,
        ) { entry ->
            SongDetailScreen(
                songUri = entry.arguments?.getString("uri").orEmpty(),
                onSongSelected = actions.playSong,
                onPlayNext = actions.playNext,
                onAddToQueue = actions.addToQueue,
                onBack = { navController.popBackStack() },
            )
        }
    }

    NavHost(
        navController = navController,
        startDestination = MidiPigeonRoutes.TAB_LIBRARY,
        modifier = modifier.fillMaxSize(),
        enterTransition = { fadeIn(fadeSpec) },
        exitTransition = { fadeOut(fadeSpec) },
        popEnterTransition = { fadeIn(fadeSpec) },
        popExitTransition = { fadeOut(fadeSpec) },
    ) {
        navigation(startDestination = MidiPigeonRoutes.LIBRARY, route = MidiPigeonRoutes.TAB_LIBRARY) {
            composable(MidiPigeonRoutes.LIBRARY) {
                LibraryScreen(
                    onSongSelected = actions.playSong,
                    onPlayQueue = actions.playQueue,
                    onPlayNext = actions.playNext,
                    onAddToQueue = actions.addToQueue,
                    onSongDetail = { uri ->
                        navController.navigate(MidiPigeonRoutes.songDetail(MidiPigeonRoutes.PREFIX_LIBRARY, uri))
                    },
                    onOpenGroup = { kind, key ->
                        navController.navigate(MidiPigeonRoutes.libraryGroup(kind, key))
                    },
                )
            }
            composable(
                route = MidiPigeonRoutes.LIBRARY_GROUP,
                arguments = listOf(
                    navArgument("kind") { type = NavType.StringType },
                    navArgument("key") { type = NavType.StringType },
                ),
                enterTransition = detailEnter,
                popExitTransition = detailPopExit,
            ) { entry ->
                val kind = entry.arguments?.getString("kind")
                    ?.let { name -> LibraryGroupKind.entries.firstOrNull { it.name == name } }
                    ?: LibraryGroupKind.ALBUM
                LibraryGroupScreen(
                    kind = kind,
                    key = entry.arguments?.getString("key").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onPlayQueue = actions.playQueue,
                    onPlayNext = actions.playNext,
                    onAddToQueue = actions.addToQueue,
                    onSongDetail = { uri ->
                        navController.navigate(MidiPigeonRoutes.songDetail(MidiPigeonRoutes.PREFIX_LIBRARY, uri))
                    },
                )
            }
            songDetailDestination(MidiPigeonRoutes.PREFIX_LIBRARY)
        }

        navigation(startDestination = MidiPigeonRoutes.PLAYLISTS, route = MidiPigeonRoutes.TAB_PLAYLISTS) {
            composable(MidiPigeonRoutes.PLAYLISTS) {
                PlaylistsScreen(
                    onOpenPlaylist = { id -> navController.navigate(MidiPigeonRoutes.playlistDetail(id)) },
                    onPlayQueue = actions.playQueue,
                )
            }
            composable(
                route = MidiPigeonRoutes.PLAYLIST_DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
                enterTransition = detailEnter,
                popExitTransition = detailPopExit,
            ) { entry ->
                PlaylistDetailScreen(
                    playlistId = entry.arguments?.getLong("id") ?: -1L,
                    onBack = { navController.popBackStack() },
                    onPlayQueue = actions.playQueue,
                    onPlayNext = actions.playNext,
                    onAddToQueue = actions.addToQueue,
                    onSongDetail = { uri ->
                        navController.navigate(MidiPigeonRoutes.songDetail(MidiPigeonRoutes.PREFIX_PLAYLISTS, uri))
                    },
                )
            }
            songDetailDestination(MidiPigeonRoutes.PREFIX_PLAYLISTS)
        }

        navigation(startDestination = MidiPigeonRoutes.SETTINGS, route = MidiPigeonRoutes.TAB_SETTINGS) {
            composable(MidiPigeonRoutes.SETTINGS) {
                SettingsScreen(
                    onNavigateToSoundFonts = {
                        navController.navigate(MidiPigeonRoutes.SOUNDFONT) { launchSingleTop = true }
                    },
                )
            }
            composable(
                route = MidiPigeonRoutes.SOUNDFONT,
                enterTransition = detailEnter,
                popExitTransition = detailPopExit,
            ) {
                SoundFontScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
