package app.pistelab.android.ui.navigation

import android.content.Intent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navDeepLink
import app.pistelab.android.R
import app.pistelab.android.data.remote.update.AppUpdateState
import app.pistelab.android.data.remote.update.AvailableAppUpdate
import app.pistelab.android.ui.compare.RunCompareScreen
import app.pistelab.android.ui.detail.SessionDetailScreen
import app.pistelab.android.ui.group.GroupScreen
import app.pistelab.android.ui.history.HistoryScreen
import app.pistelab.android.ui.replay.RunReplayScreen
import app.pistelab.android.ui.settings.SettingsScreen
import app.pistelab.android.ui.sos.SosScreen
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.tracking.LiveTrackingScreen
import app.pistelab.android.ui.trim.TrimSessionScreen
import kotlinx.coroutines.flow.Flow

@Composable
fun PisteLabAppScaffold(
    modifier: Modifier = Modifier,
    openSosEvents: Flow<Unit>? = null,
    openGroupRoomEvents: Flow<String>? = null,
    appUpdateState: AppUpdateState = AppUpdateState(),
    onDismissUpdateBanner: (String) -> Unit = {}
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val hideBottomBar = currentDestination?.hasRoute(SosRoute::class) == true ||
        currentDestination?.hasRoute(SessionDetailRoute::class) == true ||
        currentDestination?.hasRoute(TrimSessionRoute::class) == true ||
        currentDestination?.hasRoute(RunCompareRoute::class) == true ||
        currentDestination?.hasRoute(RunReplayRoute::class) == true ||
        currentDestination?.hasRoute(GroupRoute::class) == true
    val isEdgeToEdgeTopScreen = currentDestination?.hasRoute(SessionDetailRoute::class) == true ||
        currentDestination?.hasRoute(RunReplayRoute::class) == true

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
        val showUpdateBanner = !hideBottomBar && appUpdateState.shouldShowInAppBanner
        val bannerUpdate = appUpdateState.availableUpdate
        Column(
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
            if (showUpdateBanner && bannerUpdate != null) {
                AppUpdateBanner(
                    update = bannerUpdate,
                    onDownloadClick = {
                        val intent = Intent(Intent.ACTION_VIEW, bannerUpdate.directApkUrl.toUri())
                        runCatching { context.startActivity(intent) }
                    },
                    onDismissClick = { onDismissUpdateBanner(bannerUpdate.tagName) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            NavHost(
                navController = navController,
                startDestination = LiveTrackingRoute,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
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
                    },
                    onOpenReplay = { sessionId, segmentId, segmentIdsCsv ->
                        navController.navigate(
                            RunReplayRoute(
                                sessionId = sessionId,
                                segmentId = segmentId,
                                segmentIdsCsv = segmentIdsCsv
                            )
                        )
                    }
                )
            }

            composable<RunReplayRoute> {
                RunReplayScreen(
                    onNavigateBack = {
                        navController.popBackStack()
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
}

@Composable
private fun AppUpdateBanner(
    update: AvailableAppUpdate,
    onDownloadClick: () -> Unit,
    onDismissClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.SystemUpdate,
                contentDescription = null,
                tint = GlacierCyan,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.update_available_title, "v${update.versionName}"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (update.releaseSummary.isNotBlank()) {
                    Text(
                        text = update.releaseSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Button(
                onClick = onDownloadClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = stringResource(R.string.update_download_action),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
            IconButton(
                onClick = onDismissClick,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.update_dismiss_desc),
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
