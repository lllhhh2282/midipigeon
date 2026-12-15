// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.navigation

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Piano
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.geekpigeon.midiplayer.R
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveHaptic
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonThemeDefaults
import io.geekpigeon.midiplayer.core.ui.theme.rememberHaptics
import io.geekpigeon.midiplayer.core.ui.theme.rememberReducedMotion
import io.geekpigeon.midiplayer.feature.library.LibraryScreen
import io.geekpigeon.midiplayer.feature.library.SongDetailScreen
import io.geekpigeon.midiplayer.feature.player.PlayerScreen
import io.geekpigeon.midiplayer.feature.player.PlayerViewModel
import io.geekpigeon.midiplayer.feature.settings.SettingsScreen
import io.geekpigeon.midiplayer.feature.soundfont.SoundFontScreen
import kotlinx.coroutines.launch

object MidiPigeonRoutes {
    const val PLAYER = "player"
    const val LIBRARY = "library"
    const val SOUNDFONT = "soundfont"
    const val SETTINGS = "settings"
    const val LIBRARY_DETAIL = "library/detail/{uri}"

    /**
     * The song URI contains '/' (content://tree/.../document/...) which would
     * break single-segment route matching — percent-encode it. NavController
     * URL-decodes path arguments, so the detail screen receives the raw URI.
     */
    fun libraryDetail(uri: String) = "library/detail/${android.net.Uri.encode(uri)}"
}

data class TopLevelDestination(
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    @StringRes val labelRes: Int,
)

val topLevelDestinations = listOf(
    TopLevelDestination(
        route = MidiPigeonRoutes.PLAYER,
        selectedIcon = Icons.Filled.MusicNote,
        unselectedIcon = Icons.Outlined.MusicNote,
        labelRes = R.string.nav_player,
    ),
    TopLevelDestination(
        route = MidiPigeonRoutes.LIBRARY,
        selectedIcon = Icons.Filled.LibraryMusic,
        unselectedIcon = Icons.Outlined.LibraryMusic,
        labelRes = R.string.nav_library,
    ),
    TopLevelDestination(
        route = MidiPigeonRoutes.SOUNDFONT,
        selectedIcon = Icons.Filled.Piano,
        unselectedIcon = Icons.Outlined.Piano,
        labelRes = R.string.nav_soundfont,
    ),
    TopLevelDestination(
        route = MidiPigeonRoutes.SETTINGS,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        labelRes = R.string.nav_settings,
    ),
)

private fun NavHostController.navigateToTopLevel(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun MidiPigeonNavHost(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isTopLevelRoute = topLevelDestinations.any { it.route == currentRoute }
    val activeNavRoute = when (currentRoute) {
        MidiPigeonRoutes.LIBRARY_DETAIL -> MidiPigeonRoutes.LIBRARY
        else -> currentRoute
    }

    // Activity-scoped so library tap-to-play drives the same player instance
    // that the start destination renders.
    val playerViewModel: PlayerViewModel = hiltViewModel(
        viewModelStoreOwner = navController.context as androidx.activity.ComponentActivity,
    )
    val haptic = rememberHaptics()
    val reducedMotion = rememberReducedMotion()
    val motion = MidiPigeonThemeDefaults.motionScheme

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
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
                        val selected = activeNavRoute == dest.route
                        WideNavigationRailItem(
                            railExpanded = railExpanded,
                            selected = selected,
                            onClick = {
                                if (currentRoute != dest.route) {
                                    haptic(ExpressiveHaptic.Tap)
                                    navController.navigateToTopLevel(dest.route)
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                    contentDescription = null,
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(dest.labelRes),
                                    style = if (selected) {
                                        MidiPigeonThemeDefaults.expressiveType.labelMediumEmphasized
                                    } else {
                                        MaterialTheme.typography.labelMedium
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    MidiPigeonNavGraph(
                        navController = navController,
                        playerViewModel = playerViewModel,
                        reducedMotion = reducedMotion,
                    )
                }
            }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surface,
                bottomBar = {
                    AnimatedVisibility(
                        visible = isTopLevelRoute,
                        enter = if (reducedMotion) {
                            fadeIn(motion.defaultEffectsSpec())
                        } else {
                            slideInVertically(motion.defaultSpatialSpec()) { it } +
                                fadeIn(motion.defaultEffectsSpec())
                        },
                        exit = if (reducedMotion) {
                            fadeOut(motion.fastEffectsSpec())
                        } else {
                            slideOutVertically(motion.fastSpatialSpec()) { it } +
                                fadeOut(motion.fastEffectsSpec())
                        },
                    ) {
                        ShortNavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            topLevelDestinations.forEach { dest ->
                                val selected = activeNavRoute == dest.route
                                ShortNavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        if (currentRoute != dest.route) {
                                            haptic(ExpressiveHaptic.Tap)
                                            navController.navigateToTopLevel(dest.route)
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) {
                                                dest.selectedIcon
                                            } else {
                                                dest.unselectedIcon
                                            },
                                            contentDescription = null,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(dest.labelRes),
                                            style = if (selected) {
                                                MidiPigeonThemeDefaults.expressiveType.labelMediumEmphasized
                                            } else {
                                                MaterialTheme.typography.labelMedium
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                MidiPigeonNavGraph(
                    navController = navController,
                    playerViewModel = playerViewModel,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.padding(innerPadding),
                )
            }
        }
    }
}

@Composable
private fun MidiPigeonNavGraph(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = MidiPigeonThemeDefaults.motionScheme
    val fadeSpec = motion.defaultEffectsSpec<Float>()
    val detailSpatial = motion.slowSpatialSpec<IntOffset>()

    NavHost(
        navController = navController,
        startDestination = MidiPigeonRoutes.PLAYER,
        modifier = modifier.fillMaxSize(),
        enterTransition = { fadeIn(fadeSpec) },
        exitTransition = { fadeOut(fadeSpec) },
        popEnterTransition = { fadeIn(fadeSpec) },
        popExitTransition = { fadeOut(fadeSpec) },
    ) {
        composable(MidiPigeonRoutes.PLAYER) { PlayerScreen() }
        composable(MidiPigeonRoutes.LIBRARY) {
            LibraryScreen(
                onSongSelected = { uri ->
                    playerViewModel.openSong(uri)
                    navController.navigateToTopLevel(MidiPigeonRoutes.PLAYER)
                },
                onPlayQueue = { uris, startIndex, shuffle ->
                    playerViewModel.playQueue(uris = uris, startIndex = startIndex, shuffle = shuffle)
                    navController.navigateToTopLevel(MidiPigeonRoutes.PLAYER)
                },
                onPlayNext = { uri -> playerViewModel.enqueueNext(uri) },
                onAddToQueue = { uri -> playerViewModel.enqueueEnd(uri) },
                onSongDetail = { uri ->
                    navController.navigate(MidiPigeonRoutes.libraryDetail(uri))
                },
            )
        }
        composable(
            route = MidiPigeonRoutes.LIBRARY_DETAIL,
            arguments = listOf(navArgument("uri") { type = NavType.StringType }),
            enterTransition = {
                if (reducedMotion) {
                    fadeIn(fadeSpec)
                } else {
                    slideInHorizontally(detailSpatial) { it / 3 } + fadeIn(fadeSpec)
                }
            },
            popExitTransition = {
                if (reducedMotion) {
                    fadeOut(fadeSpec)
                } else {
                    slideOutHorizontally(detailSpatial) { it / 3 } + fadeOut(fadeSpec)
                }
            },
        ) { entry ->
            SongDetailScreen(
                songUri = entry.arguments?.getString("uri").orEmpty(),
                onSongSelected = { uri ->
                    playerViewModel.openSong(uri)
                    navController.navigateToTopLevel(MidiPigeonRoutes.PLAYER)
                },
                onPlayNext = { uri -> playerViewModel.enqueueNext(uri) },
                onAddToQueue = { uri -> playerViewModel.enqueueEnd(uri) },
                onBack = { navController.popBackStack() },
            )
        }
        composable(MidiPigeonRoutes.SOUNDFONT) { SoundFontScreen() }
        composable(MidiPigeonRoutes.SETTINGS) {
            SettingsScreen(
                onNavigateToSoundFonts = {
                    // Same options as the bottom bar so tab state restores cleanly.
                    navController.navigateToTopLevel(MidiPigeonRoutes.SOUNDFONT)
                },
            )
        }
    }
}
