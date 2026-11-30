// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.geekpigeon.midiplayer.R
import io.geekpigeon.midiplayer.feature.library.LibraryScreen
import io.geekpigeon.midiplayer.feature.library.SongDetailScreen
import io.geekpigeon.midiplayer.feature.player.PlayerScreen
import io.geekpigeon.midiplayer.feature.player.PlayerViewModel
import io.geekpigeon.midiplayer.feature.settings.SettingsScreen
import io.geekpigeon.midiplayer.feature.soundfont.SoundFontScreen

// T0.1 navigation shell; P1 integration: player/library wired to real
// :feature:* screens (T1.4/T2.2), soundfont/settings remain placeholders
// until their tracks land.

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
    val icon: ImageVector,
    @StringRes val labelRes: Int,
)

val topLevelDestinations = listOf(
    TopLevelDestination(MidiPigeonRoutes.PLAYER, Icons.Filled.MusicNote, R.string.nav_player),
    TopLevelDestination(MidiPigeonRoutes.LIBRARY, Icons.Filled.LibraryMusic, R.string.nav_library),
    TopLevelDestination(MidiPigeonRoutes.SOUNDFONT, Icons.Filled.Piano, R.string.nav_soundfont),
    TopLevelDestination(MidiPigeonRoutes.SETTINGS, Icons.Filled.Settings, R.string.nav_settings),
)

@Composable
fun MidiPigeonNavHost(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // Activity-scoped so library tap-to-play drives the same player instance
    // that the start destination renders.
    val playerViewModel: PlayerViewModel = hiltViewModel(
        viewModelStoreOwner = navController.context as androidx.activity.ComponentActivity,
    )

    Scaffold(
        modifier = modifier,
        bottomBar = {
            NavigationBar {
                topLevelDestinations.forEach { dest ->
                    NavigationBarItem(
                        selected = currentRoute == dest.route,
                        onClick = {
                            navController.navigate(dest.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(dest.icon, contentDescription = null) },
                        label = { Text(stringResource(dest.labelRes)) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = MidiPigeonRoutes.PLAYER,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(MidiPigeonRoutes.PLAYER) { PlayerScreen() }
            composable(MidiPigeonRoutes.LIBRARY) {
                LibraryScreen(
                    onSongSelected = { uri ->
                        playerViewModel.openSong(uri)
                        navController.navigate(MidiPigeonRoutes.PLAYER)
                    },
                    onSongDetail = { uri ->
                        navController.navigate(MidiPigeonRoutes.libraryDetail(uri))
                    },
                )
            }
            composable(
                route = MidiPigeonRoutes.LIBRARY_DETAIL,
                arguments = listOf(navArgument("uri") { type = NavType.StringType }),
            ) { entry ->
                SongDetailScreen(
                    songUri = entry.arguments?.getString("uri").orEmpty(),
                    onSongSelected = { uri ->
                        playerViewModel.openSong(uri)
                        navController.navigate(MidiPigeonRoutes.PLAYER)
                    },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(MidiPigeonRoutes.SOUNDFONT) { SoundFontScreen() }
            composable(MidiPigeonRoutes.SETTINGS) {
                SettingsScreen(
                    onNavigateToSoundFonts = {
                        // Same options as the bottom bar: settings' state is saved
                        // and restored, so tapping 设置 in the nav bar returns
                        // here. A plain navigate() left the graph in a state where
                        // the tab switch misbehaved (user-reported).
                        navController.navigate(MidiPigeonRoutes.SOUNDFONT) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        }
    }
}
