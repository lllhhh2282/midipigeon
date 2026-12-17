// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.navigation

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.util.lerp as lerpFloat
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
import io.geekpigeon.midiplayer.feature.player.MiniPlayerMorphHeader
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
    val sheetScope = rememberCoroutineScope()
    val density = LocalDensity.current

    val haptic = rememberHaptics()
    val reducedMotion = rememberReducedMotion()
    val motion = MidiPigeonThemeDefaults.motionScheme

    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    val expandFraction = remember { Animatable(if (nowPlayingOpen) 1f else 0f) }
    var isSheetDragging by remember { mutableStateOf(false) }
    var crossedDetent by remember { mutableStateOf(false) }
    var rootCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var miniCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var miniPlayerBounds by remember { mutableStateOf(Rect.Zero) }

    fun refreshMiniBounds() {
        // Only snapshot the resting mini-player geometry while the background shell is unscaled.
        if (expandFraction.value > 0.001f || isSheetDragging) return
        val root = rootCoords
        val mini = miniCoords
        if (root != null && mini != null && root.isAttached && mini.isAttached) {
            miniPlayerBounds = root.localBoundingBoxOf(mini, clipBounds = false)
        }
    }

    fun animateSheetTo(targetOpen: Boolean, initialVelocity: Float = 0f) {
        nowPlayingOpen = targetOpen
        isSheetDragging = false
        sheetScope.launch {
            val spec = if (reducedMotion) {
                if (targetOpen) motion.defaultEffectsSpec<Float>() else motion.fastEffectsSpec<Float>()
            } else if (targetOpen) {
                // High-damping expressive spring: lively response with no bottom-edge gap.
                spring<Float>(dampingRatio = 0.88f, stiffness = 380f)
            } else {
                spring<Float>(dampingRatio = 0.90f, stiffness = 420f)
            }
            expandFraction.animateTo(
                targetValue = if (targetOpen) 1f else 0f,
                animationSpec = spec,
                initialVelocity = initialVelocity,
            )
            if (!targetOpen) refreshMiniBounds()
        }
    }

    LaunchedEffect(openNowPlayingSignal) {
        if (openNowPlayingSignal > 0) animateSheetTo(true)
    }

    val actions = PlaybackActions(
        playQueue = { uris, startIndex, shuffle ->
            playerViewModel.playQueue(uris = uris, startIndex = startIndex, shuffle = shuffle)
            if (openPlayerOnPlay) animateSheetTo(true)
        },
        playSong = { uri ->
            playerViewModel.openSong(uri)
            if (openPlayerOnPlay) animateSheetTo(true)
        },
        playNext = playerViewModel::enqueueNext,
        addToQueue = playerViewModel::enqueueEnd,
    )
    val showMiniPlayer = playerState.hasActiveSong

    val onTabClick: (TopLevelDestination) -> Unit = { dest ->
        haptic(ExpressiveHaptic.Tap)
        navController.navigateToTab(dest)
    }

    val surfaceColor = MaterialTheme.colorScheme.surface
    val miniCardColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val scrimColor = MaterialTheme.colorScheme.scrim

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootCoords = coords
                refreshMiniBounds()
            }
            .drawBehind {
                val p = expandFraction.value.coerceIn(0f, 1f)
                val backdrop = if (!reducedMotion && p > 0f) {
                    lerpColor(surfaceColor, scrimColor, (p * 0.92f).coerceIn(0f, 1f))
                } else {
                    surfaceColor
                }
                drawRect(backdrop)
            },
    ) {
        val rootWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val rootHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val useRail = maxWidth >= 600.dp
        val startExpandedRail = maxWidth >= 1200.dp

        val hasMiniBounds = miniPlayerBounds.width > 0f && miniPlayerBounds.height > 0f
        val startTopYPx = if (hasMiniBounds) miniPlayerBounds.top else rootHeightPx * 0.85f
        val dragTravelPx = startTopYPx.coerceAtLeast(with(density) { 260.dp.toPx() })

        fun startSheetDrag() {
            isSheetDragging = true
            crossedDetent = false
            sheetScope.launch { expandFraction.stop() }
        }

        fun updateSheetDrag(deltaYPx: Float, opening: Boolean) {
            val next = (expandFraction.value - deltaYPx / dragTravelPx).coerceIn(0f, 1f)
            if (opening && !crossedDetent && next >= 0.22f) {
                crossedDetent = true
                haptic(ExpressiveHaptic.Tick)
            } else if (!opening && !crossedDetent && next <= 0.78f) {
                crossedDetent = true
                haptic(ExpressiveHaptic.Tick)
            }
            sheetScope.launch { expandFraction.snapTo(next) }
        }

        fun endSheetDrag(velocityYPxPerSec: Float, opening: Boolean) {
            val velocityP = (-velocityYPxPerSec / dragTravelPx).coerceIn(-8f, 8f)
            val p = expandFraction.value
            val targetOpen = if (opening) {
                velocityP > 0.75f || (velocityP >= -0.45f && p >= 0.22f)
            } else {
                !(velocityP < -0.75f || (velocityP <= 0.45f && p <= 0.78f))
            }
            animateSheetTo(targetOpen = targetOpen, initialVelocity = velocityP)
        }

        fun cancelSheetDrag() {
            animateSheetTo(targetOpen = expandFraction.value >= 0.5f)
        }

        // Background navigation shell recedes gently in scale and rounds its corners as the
        // Now Playing sheet rises, creating crisp M3E spatial depth.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = expandFraction.value.coerceIn(0f, 1f)
                    if (!reducedMotion && p > 0f) {
                        val scale = lerpFloat(1f, 0.94f, p)
                        scaleX = scale
                        scaleY = scale
                        translationY = -10.dp.toPx() * p
                        shape = RoundedCornerShape(lerpDp(0.dp, 24.dp, (p * 1.4f).coerceIn(0f, 1f)))
                        clip = true
                    }
                },
        ) {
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
                            expandProgress = { expandFraction.value },
                            onExpand = { animateSheetTo(true) },
                            onCardPositioned = { coords ->
                                miniCoords = coords
                                refreshMiniBounds()
                            },
                            onDragStart = ::startSheetDrag,
                            onDragDelta = { dy -> updateSheetDrag(dy, opening = true) },
                            onDragEnd = { vy -> endSheetDrag(vy, opening = true) },
                            onDragCancel = ::cancelSheetDrag,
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
                                expandProgress = { expandFraction.value },
                                onExpand = { animateSheetTo(true) },
                                onCardPositioned = { coords ->
                                    miniCoords = coords
                                    refreshMiniBounds()
                                },
                                onDragStart = ::startSheetDrag,
                                onDragDelta = { dy -> updateSheetDrag(dy, opening = true) },
                                onDragEnd = { vy -> endSheetDrag(vy, opening = true) },
                                onDragCancel = ::cancelSheetDrag,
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

        val isSheetVisibleByFraction by remember {
            derivedStateOf { expandFraction.value > 0.001f }
        }
        val showMiniMorphHeader by remember(reducedMotion) {
            derivedStateOf { !reducedMotion && expandFraction.value < 0.34f }
        }
        val showNowPlayingSheet = nowPlayingOpen || isSheetDragging || isSheetVisibleByFraction

        // Dimming scrim layered between the receding navigation shell and the expanding sheet.
        if (showNowPlayingSheet) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val p = expandFraction.value.coerceIn(0f, 1f)
                        if (p > 0f) {
                            drawRect(scrimColor.copy(alpha = 0.46f * p))
                        }
                    }
                    .then(
                        if (nowPlayingOpen) {
                            Modifier.pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        awaitPointerEvent().changes.forEach { it.consume() }
                                    }
                                }
                            }
                        } else {
                            Modifier
                        },
                    ),
            )
        }

        // Interactive full-screen Now Playing sheet morphing seamlessly out of the MiniPlayerBar.
        if (showNowPlayingSheet) {
            val backProgress = rememberPredictiveBackProgress(
                enabled = nowPlayingOpen,
                onBack = { animateSheetTo(false) },
            )
            val collapseNestedScroll = remember(dragTravelPx, reducedMotion) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (reducedMotion || source != NestedScrollSource.UserInput) return Offset.Zero
                        if (expandFraction.value < 0.999f) {
                            if (!isSheetDragging) {
                                isSheetDragging = true
                                crossedDetent = false
                            }
                            val cur = expandFraction.value
                            val next = (cur - available.y / dragTravelPx).coerceIn(0f, 1f)
                            val consumedY = (cur - next) * dragTravelPx
                            if (!crossedDetent && next <= 0.78f) {
                                crossedDetent = true
                                haptic(ExpressiveHaptic.Tick)
                            }
                            sheetScope.launch { expandFraction.snapTo(next) }
                            return Offset(0f, consumedY)
                        }
                        return Offset.Zero
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource,
                    ): Offset {
                        if (reducedMotion || source != NestedScrollSource.UserInput) return Offset.Zero
                        if (available.y > 0f && nowPlayingOpen) {
                            if (!isSheetDragging) {
                                isSheetDragging = true
                                crossedDetent = false
                            }
                            val next = (expandFraction.value - available.y / dragTravelPx).coerceIn(0f, 1f)
                            if (!crossedDetent && next <= 0.78f) {
                                crossedDetent = true
                                haptic(ExpressiveHaptic.Tick)
                            }
                            sheetScope.launch { expandFraction.snapTo(next) }
                            return Offset(0f, available.y)
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (isSheetDragging || expandFraction.value < 0.999f) {
                            endSheetDrag(velocityYPxPerSec = available.y, opening = false)
                            return available
                        }
                        return Velocity.Zero
                    }
                }
            }

            val startLeftPx = if (hasMiniBounds) miniPlayerBounds.left else with(density) { 12.dp.toPx() }
            val startRightPx = if (hasMiniBounds) miniPlayerBounds.right else rootWidthPx - with(density) { 12.dp.toPx() }
            val startHeightPx = if (hasMiniBounds) miniPlayerBounds.height else with(density) { 74.dp.toPx() }
            val miniStartInsetDp = with(density) { startLeftPx.coerceAtLeast(0f).toDp() }
            val miniEndInsetDp = with(density) { (rootWidthPx - startRightPx).coerceAtLeast(0f).toDp() }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(collapseNestedScroll)
                    .graphicsLayer {
                        val p = expandFraction.value.coerceIn(0f, 1f)
                        val bp = backProgress.value * p
                        if (bp > 0f) {
                            val s = 1f - 0.08f * bp
                            scaleX = s
                            scaleY = s
                            translationX = 12.dp.toPx() * bp
                            shape = RoundedCornerShape(lerpDp(0.dp, 28.dp, bp))
                            clip = true
                        }
                    }
                    .graphicsLayer {
                        val p = expandFraction.value.coerceIn(0f, 1f)
                        if (reducedMotion) {
                            alpha = p
                        } else {
                            translationY = lerpFloat(startTopYPx, 0f, p).coerceAtLeast(0f)
                            shape = MorphingSheetShape(
                                progress = p,
                                startLeftPx = startLeftPx,
                                startRightPx = startRightPx,
                                startHeightPx = startHeightPx,
                            )
                            clip = p < 0.999f
                            val elevationT = 1f - ((p - 0.70f) / 0.30f).coerceIn(0f, 1f)
                            shadowElevation = (10.dp * elevationT).toPx()
                        }
                    }
                    .drawBehind {
                        val p = expandFraction.value.coerceIn(0f, 1f)
                        val toneT = if (reducedMotion) 1f else ((p - 0.08f) / 0.55f).coerceIn(0f, 1f)
                        drawRect(lerpColor(miniCardColor, surfaceColor, toneT))
                    },
            ) {
                // Full Now Playing content fades and drifts smoothly into place as the sheet opens.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = expandFraction.value.coerceIn(0f, 1f)
                            val contentT = if (reducedMotion) {
                                p
                            } else {
                                ((p - 0.14f) / 0.56f).coerceIn(0f, 1f)
                            }
                            alpha = contentT
                            if (!reducedMotion && contentT < 1f) {
                                val s = lerpFloat(0.965f, 1f, contentT)
                                scaleX = s
                                scaleY = s
                                translationY = (1f - contentT) * 28.dp.toPx()
                            }
                        },
                ) {
                    PlayerScreen(
                        viewModel = playerViewModel,
                        containerColor = Color.Transparent,
                        onCollapse = { animateSheetTo(false) },
                        onHeaderDragStart = ::startSheetDrag,
                        onHeaderDragDelta = { dy -> updateSheetDrag(dy, opening = false) },
                        onHeaderDragEnd = { vy -> endSheetDrag(vy, opening = false) },
                        onHeaderDragCancel = ::cancelSheetDrag,
                        onOpenSongDetail = { uri ->
                            animateSheetTo(false)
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
                            animateSheetTo(false)
                            val settings = topLevelDestinations[2]
                            if (!currentDestination.isInTab(settings)) navController.navigateToTab(settings)
                            navController.navigate(MidiPigeonRoutes.SOUNDFONT) { launchSingleTop = true }
                        },
                    )
                }

                // Pixel-matched MiniPlayer mirror dissolving across the first ~24% of travel.
                if (showMiniMorphHeader) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = miniStartInsetDp, end = miniEndInsetDp)
                            .graphicsLayer {
                                val p = expandFraction.value.coerceIn(0f, 1f)
                                val fadeT = (p / 0.24f).coerceIn(0f, 1f)
                                alpha = 1f - fadeT
                                translationY = -8.dp.toPx() * fadeT
                            },
                    ) {
                        MiniPlayerMorphHeader(state = playerState)
                    }
                }
            }
        }
    }
}

/**
 * Value-typed clip outline for the morphing mini-player -> Now Playing container.
 * Uses a uniform corner radius so Android's hardware `Outline.setRoundRect` fast-path handles
 * both clipping and elevation shadows at 120fps with zero relayout.
 */
private data class MorphingSheetShape(
    val progress: Float,
    val startLeftPx: Float,
    val startRightPx: Float,
    val startHeightPx: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val p = progress.coerceIn(0f, 1f)
        if (p >= 0.999f) {
            return Outline.Rectangle(Rect(0f, 0f, size.width, size.height))
        }
        val horizT = FastOutSlowInEasing.transform((p * 1.45f).coerceIn(0f, 1f))
        val heightT = FastOutSlowInEasing.transform((p * 1.15f).coerceIn(0f, 1f))

        val left = lerpFloat(startLeftPx, 0f, horizT)
        val right = lerpFloat(startRightPx, size.width, horizT)
        val bottom = lerpFloat(startHeightPx, size.height, heightT).coerceAtLeast(startHeightPx)

        // Corner radius morph: 20dp (mini card) -> peaks at 28dp (sheet in flight) -> 0dp (docked).
        val radiusDp = if (p < 0.30f) {
            lerpDp(20.dp, 28.dp, p / 0.30f)
        } else {
            lerpDp(28.dp, 0.dp, ((p - 0.30f) / 0.70f).coerceIn(0f, 1f))
        }
        val r = with(density) { radiusDp.toPx() }

        return Outline.Rounded(
            RoundRect(
                left = left,
                top = 0f,
                right = right,
                bottom = bottom,
                cornerRadius = CornerRadius(r, r),
            ),
        )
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
    expandProgress: () -> Float,
    onExpand: () -> Unit,
    onCardPositioned: (LayoutCoordinates) -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onDragCancel: () -> Unit,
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
            onCardPositioned = onCardPositioned,
            onDragStart = onDragStart,
            onDragDelta = onDragDelta,
            onDragEnd = onDragEnd,
            onDragCancel = onDragCancel,
            modifier = Modifier.graphicsLayer {
                val p = expandProgress().coerceIn(0f, 1f)
                alpha = if (reducedMotion) 1f - p else if (p > 0.001f) 0f else 1f
            },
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
