package app.pistelab.android.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navDeepLink
import app.pistelab.android.ui.compare.RunCompareScreen
import app.pistelab.android.ui.detail.SessionDetailScreen
import app.pistelab.android.ui.group.GroupScreen
import app.pistelab.android.ui.history.HistoryScreen
import app.pistelab.android.ui.settings.SettingsScreen
import app.pistelab.android.ui.sos.SosScreen
import app.pistelab.android.ui.tracking.LiveTrackingScreen
import app.pistelab.android.ui.trim.TrimSessionScreen
import kotlinx.coroutines.flow.Flow

@Composable
fun PisteLabAppScaffold(
    modifier: Modifier = Modifier,
    openSosEvents: Flow<Unit>? = null,
    openGroupRoomEvents: Flow<String>? = null
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val hideBottomBar = currentDestination?.hasRoute(SosRoute::class) == true ||
        currentDestination?.hasRoute(SessionDetailRoute::class) == true ||
        currentDestination?.hasRoute(TrimSessionRoute::class) == true ||
        currentDestination?.hasRoute(RunCompareRoute::class) == true ||
        currentDestination?.hasRoute(GroupRoute::class) == true
    val isEdgeToEdgeTopScreen = currentDestination?.hasRoute(SessionDetailRoute::class) == true

    if (openSosEvents != null) {
        LaunchedEffect(openSosEvents) {
            openSosEvents.collect {
                navController.navigate(SosRoute) {
                    launchSingleTop = true
                }
            }
        }
    }

    if (openGroupRoomEvents != null) {
        LaunchedEffect(openGroupRoomEvents) {
            openGroupRoomEvents.collect { roomCode ->
                if (navController.currentDestination?.hasRoute(GroupRoute::class) == true) {
                    navController.popBackStack()
                }
                navController.navigate(GroupRoute(initialRoomCode = roomCode)) {
                    launchSingleTop = true
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!hideBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    TopLevelDestination.entries.forEach { destination ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.hasRoute(destination.route::class)
                        } == true
                        val label = stringResource(destination.labelResId)

                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(destination.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = destination.icon,
                                    contentDescription = label
                                )
                            },
                            label = {
                                Text(
                                    text = label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = LiveTrackingRoute,
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None },
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .then(
                    if (isEdgeToEdgeTopScreen) {
                        Modifier.padding(bottom = innerPadding.calculateBottomPadding())
                    } else {
                        Modifier.padding(innerPadding)
                    }
                )
        ) {
            composable<LiveTrackingRoute>(
                deepLinks = listOf(
                    navDeepLink<LiveTrackingRoute>(
                        basePath = TopLevelDestination.LIVE_TRACKING.deepLinkUriPattern
                    )
                )
            ) {
                LiveTrackingScreen(
                    onOpenSos = {
                        navController.navigate(SosRoute) {
                            launchSingleTop = true
                        }
                    },
                    onOpenGroup = {
                        navController.navigate(GroupRoute()) {
                            launchSingleTop = true
                        }
                    },
                    onOpenSessionDetail = { sessionId, openSkiCard ->
                        navController.navigate(
                            SessionDetailRoute(
                                sessionId = sessionId,
                                openSkiCard = openSkiCard
                            )
                        )
                    }
                )
            }

            composable<HistoryRoute>(
                deepLinks = listOf(
                    navDeepLink<HistoryRoute>(
                        basePath = TopLevelDestination.HISTORY.deepLinkUriPattern
                    )
                )
            ) {
                HistoryScreen(
                    onOpenSessionDetail = { sessionId ->
                        navController.navigate(SessionDetailRoute(sessionId))
                    },
                    onOpenGhostCompare = {
                        navController.navigate(
                            RunCompareRoute(
                                sessionId = "",
                                initialSegmentId = "",
                                targetSegmentBId = ""
                            )
                        )
                    }
                )
            }

            composable<SettingsRoute>(
                deepLinks = listOf(
                    navDeepLink<SettingsRoute>(
                        basePath = TopLevelDestination.SETTINGS.deepLinkUriPattern
                    )
                )
            ) {
                SettingsScreen()
            }

            composable<SosRoute>(
                deepLinks = listOf(
                    navDeepLink<SosRoute>(
                        basePath = SosRoute.DEEP_LINK_URI
                    )
                )
            ) {
                SosScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }

            composable<SessionDetailRoute> {
                SessionDetailScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onOpenTrim = { sessionId ->
                        navController.navigate(TrimSessionRoute(sessionId))
                    },
                    onOpenRunCompare = { sessionId, initialSegmentId, targetSegmentBId ->
                        navController.navigate(
                            RunCompareRoute(
                                sessionId = sessionId,
                                initialSegmentId = initialSegmentId,
                                targetSegmentBId = targetSegmentBId
                            )
                        )
                    }
                )
            }

            composable<TrimSessionRoute> {
                TrimSessionScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }

            composable<RunCompareRoute> {
                RunCompareScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }

            composable<GroupRoute>(
                deepLinks = listOf(
                    navDeepLink<GroupRoute>(
                        basePath = GroupRoute.DEEP_LINK_PREFIX
                    )
                )
            ) {
                GroupScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
        }
    }
}
