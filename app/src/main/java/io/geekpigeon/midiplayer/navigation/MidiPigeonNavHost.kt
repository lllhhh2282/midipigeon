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
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.geekpigeon.midiplayer.R
import io.geekpigeon.midiplayer.ui.PlaceholderScreen

// T0.1 navigation shell. Destination screens are placeholders; W-ui (T1.4+)
// replaces each with the real :feature:* screen, keeping routes/labels stable.

object MidiPigeonRoutes {
    const val PLAYER = "player"
    const val LIBRARY = "library"
    const val SOUNDFONT = "soundfont"
    const val SETTINGS = "settings"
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
            composable(MidiPigeonRoutes.PLAYER) { PlaceholderScreen(R.string.nav_player) }
            composable(MidiPigeonRoutes.LIBRARY) { PlaceholderScreen(R.string.nav_library) }
            composable(MidiPigeonRoutes.SOUNDFONT) { PlaceholderScreen(R.string.nav_soundfont) }
            composable(MidiPigeonRoutes.SETTINGS) { PlaceholderScreen(R.string.nav_settings) }
        }
    }
}
