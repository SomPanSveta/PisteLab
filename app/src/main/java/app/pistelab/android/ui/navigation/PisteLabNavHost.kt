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
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.navigation.toRoute
import app.pistelab.android.R
import app.pistelab.android.data.remote.update.AppUpdateInstaller
import app.pistelab.android.data.remote.update.AppUpdateState
import app.pistelab.android.data.remote.update.AvailableAppUpdate
import app.pistelab.android.domain.engine.AppUpdateDownloadState
import app.pistelab.android.ui.compare.RunCompareScreen
import app.pistelab.android.ui.components.formatDownloadProgressText
import app.pistelab.android.ui.components.rememberApkInstallTrigger
import app.pistelab.android.ui.components.updateErrorMessageRes
import app.pistelab.android.ui.detail.SessionDetailScreen
import app.pistelab.android.ui.forecast.SnowForecastScreen
import app.pistelab.android.ui.group.GroupScreen
import app.pistelab.android.ui.history.HistoryScreen
import app.pistelab.android.ui.onboarding.OnboardingScreen
import app.pistelab.android.ui.onboarding.OnboardingUiState
import app.pistelab.android.ui.replay.RunReplayScreen
import app.pistelab.android.ui.resort.ResortExplorerScreen
import app.pistelab.android.ui.season.SeasonPassportScreen
import app.pistelab.android.ui.settings.SettingsScreen
import app.pistelab.android.ui.sos.SosScreen
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OnAlpineGreen
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.tracking.LiveTrackingScreen
import app.pistelab.android.ui.trim.TrimSessionScreen
import java.io.File
import kotlinx.coroutines.flow.Flow

@Composable
fun PisteLabAppScaffold(
    modifier: Modifier = Modifier,
    showOnboardingInitially: Boolean = false,
    isInActiveGroup: Boolean = false,
    openSosEvents: Flow<Unit>? = null,
    openGroupRoomEvents: Flow<String>? = null,
    appUpdateState: AppUpdateState = AppUpdateState(),
    appUpdateDownloadState: AppUpdateDownloadState = AppUpdateDownloadState.Idle,
    appUpdateInstaller: AppUpdateInstaller? = null,
    onStartUpdateDownload: (AvailableAppUpdate) -> Unit = {},
    onCancelUpdateDownload: () -> Unit = {},
    onDismissUpdateBanner: (String) -> Unit = {}
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    var showBannerInstallPermissionHint by remember { mutableStateOf(false) }
    var bannerInstallFailed by remember { mutableStateOf(false) }
    val launchApkInstall = rememberApkInstallTrigger(
        installer = appUpdateInstaller,
        onPermissionHintChanged = { showBannerInstallPermissionHint = it },
        onInstallLaunchFailed = { bannerInstallFailed = true }
    )
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val hideBottomBar = currentDestination?.hasRoute(SosRoute::class) == true ||
        currentDestination?.hasRoute(SessionDetailRoute::class) == true ||
        currentDestination?.hasRoute(TrimSessionRoute::class) == true ||
        currentDestination?.hasRoute(RunCompareRoute::class) == true ||
        currentDestination?.hasRoute(RunReplayRoute::class) == true ||
        currentDestination?.hasRoute(SeasonPassportRoute::class) == true ||
        currentDestination?.hasRoute(SnowForecastRoute::class) == true ||
        currentDestination?.hasRoute(ResortExplorerRoute::class) == true ||
        currentDestination?.hasRoute(OnboardingRoute::class) == true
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
                                if (destination == TopLevelDestination.GROUP && isInActiveGroup) {
                                    BadgedBox(
                                        badge = {
                                            Badge(containerColor = AlpineGreen)
                                        }
                                    ) {
                                        Icon(
                                            imageVector = destination.icon,
                                            contentDescription = label
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = destination.icon,
                                        contentDescription = label
                                    )
                                }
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
                    downloadState = appUpdateDownloadState,
                    showPermissionHint = showBannerInstallPermissionHint,
                    installLaunchFailed = bannerInstallFailed,
                    onDownloadClick = {
                        bannerInstallFailed = false
                        showBannerInstallPermissionHint = false
                        if (bannerUpdate.hasDirectApkAsset) {
                            onStartUpdateDownload(bannerUpdate)
                        } else {
                            val intent = Intent(Intent.ACTION_VIEW, bannerUpdate.directApkUrl.toUri())
                            runCatching { context.startActivity(intent) }
                        }
                    },
                    onCancelDownloadClick = {
                        bannerInstallFailed = false
                        showBannerInstallPermissionHint = false
                        onCancelUpdateDownload()
                    },
                    onInstallClick = { apkFile ->
                        bannerInstallFailed = false
                        launchApkInstall(apkFile, bannerUpdate.directApkUrl)
                    },
                    onOpenInBrowserClick = {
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
                startDestination = if (showOnboardingInitially) OnboardingRoute() else LiveTrackingRoute,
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
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenSessionDetail = { sessionId, openSkiCard ->
                        navController.navigate(
                            SessionDetailRoute(
                                sessionId = sessionId,
                                openSkiCard = openSkiCard
                            )
                        )
                    },
                    onOpenForecast = { lat, lon ->
                        navController.navigate(
                            SnowForecastRoute(
                                initialLat = lat ?: Double.NaN,
                                initialLon = lon ?: Double.NaN
                            )
                        ) {
                            launchSingleTop = true
                        }
                    },
                    onOpenLiveStatusSettings = {
                        navController.navigate(SettingsRoute) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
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
                    },
                    onOpenSeasonPassport = {
                        navController.navigate(SeasonPassportRoute) {
                            launchSingleTop = true
                        }
                    },
                    onOpenForecast = { resortName ->
                        navController.navigate(
                            SnowForecastRoute(initialResortName = resortName.orEmpty())
                        ) {
                            launchSingleTop = true
                        }
                    },
                    onOpenResortExplorer = { resortName ->
                        navController.navigate(
                            ResortExplorerRoute(resortName = resortName)
                        ) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable<SeasonPassportRoute> {
                SeasonPassportScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onOpenSessionDetail = { sessionId ->
                        navController.navigate(SessionDetailRoute(sessionId))
                    },
                    onOpenResortExplorer = { resortName, lat, lon ->
                        navController.navigate(
                            ResortExplorerRoute(
                                resortName = resortName,
                                latitude = lat ?: Double.NaN,
                                longitude = lon ?: Double.NaN
                            )
                        ) {
                            launchSingleTop = true
                        }
                    },
                    onOpenForecast = { resortName, lat, lon ->
                        navController.navigate(
                            SnowForecastRoute(
                                initialResortName = resortName,
                                initialLat = lat ?: Double.NaN,
                                initialLon = lon ?: Double.NaN
                            )
                        ) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable<SnowForecastRoute>(
                deepLinks = listOf(
                    navDeepLink<SnowForecastRoute>(
                        basePath = SnowForecastRoute.DEEP_LINK_URI
                    )
                )
            ) { backStackEntry ->
                val route = runCatching { backStackEntry.toRoute<SnowForecastRoute>() }
                    .getOrDefault(SnowForecastRoute())
                SnowForecastScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    initialResortName = route.initialResortName.takeIf { it.isNotBlank() },
                    initialLatitude = route.initialLat.takeIf { it.isFinite() },
                    initialLongitude = route.initialLon.takeIf { it.isFinite() },
                    initialElevationMeters = route.initialElevationM.takeIf { it > 0 },
                    onOpenResortExplorer = { resortName, lat, lon ->
                        navController.navigate(
                            ResortExplorerRoute(
                                resortName = resortName,
                                latitude = lat,
                                longitude = lon
                            )
                        ) {
                            launchSingleTop = true
                        }
                    },
                    onOpenLiveStatusSettings = {
                        navController.navigate(SettingsRoute) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }

            composable<ResortExplorerRoute>(
                deepLinks = listOf(
                    navDeepLink<ResortExplorerRoute>(
                        basePath = ResortExplorerRoute.DEEP_LINK_URI
                    )
                )
            ) { backStackEntry ->
                val route = runCatching { backStackEntry.toRoute<ResortExplorerRoute>() }
                    .getOrDefault(ResortExplorerRoute())
                ResortExplorerScreen(
                    resortName = route.resortName,
                    latitude = route.latitude.takeIf { it.isFinite() },
                    longitude = route.longitude.takeIf { it.isFinite() },
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onOpenForecast = { resortName, lat, lon ->
                        navController.navigate(
                            SnowForecastRoute(
                                initialResortName = resortName,
                                initialLat = lat,
                                initialLon = lon
                            )
                        ) {
                            launchSingleTop = true
                        }
                    },
                    onOpenLiveStatusSettings = {
                        navController.navigate(SettingsRoute) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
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
                SettingsScreen(
                    onOpenBatteryCheck = {
                        navController.navigate(
                            OnboardingRoute(
                                initialStep = OnboardingUiState.STEP_BATTERY_PROTECTION,
                                isRevisit = true
                            )
                        ) {
                            launchSingleTop = true
                        }
                    },
                    onOpenSetupGuide = {
                        navController.navigate(
                            OnboardingRoute(
                                initialStep = OnboardingUiState.STEP_UNITS_AND_PISTE,
                                isRevisit = true
                            )
                        ) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable<OnboardingRoute> { backStackEntry ->
                val route = runCatching { backStackEntry.toRoute<OnboardingRoute>() }
                    .getOrDefault(OnboardingRoute())
                OnboardingScreen(
                    onFinished = {
                        if (route.isRevisit) {
                            navController.popBackStack()
                        } else {
                            navController.navigate(LiveTrackingRoute) {
                                popUpTo<OnboardingRoute> { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    }
                )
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
                    },
                    showBackButton = false
                )
            }
        }
        }
    }
}

@Composable
internal fun AppUpdateBanner(
    update: AvailableAppUpdate,
    downloadState: AppUpdateDownloadState = AppUpdateDownloadState.Idle,
    showPermissionHint: Boolean = false,
    installLaunchFailed: Boolean = false,
    onDownloadClick: () -> Unit,
    onCancelDownloadClick: () -> Unit = {},
    onInstallClick: (File) -> Unit = {},
    onOpenInBrowserClick: () -> Unit = {},
    onDismissClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeDownloadState = when (downloadState) {
        AppUpdateDownloadState.Idle -> AppUpdateDownloadState.Idle
        is AppUpdateDownloadState.Downloading ->
            if (downloadState.versionTag.isEmpty() || downloadState.versionTag == update.tagName) {
                downloadState
            } else {
                AppUpdateDownloadState.Idle
            }
        is AppUpdateDownloadState.Verifying ->
            if (downloadState.versionTag.isEmpty() || downloadState.versionTag == update.tagName) {
                downloadState
            } else {
                AppUpdateDownloadState.Idle
            }
        is AppUpdateDownloadState.ReadyToInstall ->
            if (downloadState.versionTag.isEmpty() || downloadState.versionTag == update.tagName) {
                downloadState
            } else {
                AppUpdateDownloadState.Idle
            }
        is AppUpdateDownloadState.Error ->
            if (downloadState.versionTag.isEmpty() || downloadState.versionTag == update.tagName) {
                downloadState
            } else {
                AppUpdateDownloadState.Idle
            }
    }

    val borderColor = when (activeDownloadState) {
        is AppUpdateDownloadState.ReadyToInstall -> AlpineGreen.copy(alpha = 0.8f)
        is AppUpdateDownloadState.Error -> RescueRed.copy(alpha = 0.8f)
        else -> GlacierCyan.copy(alpha = 0.7f)
    }

    val displayVersion = "v${update.versionName}"

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = when (activeDownloadState) {
                        is AppUpdateDownloadState.ReadyToInstall -> Icons.Outlined.CheckCircle
                        is AppUpdateDownloadState.Error -> Icons.Outlined.ErrorOutline
                        else -> Icons.Outlined.SystemUpdate
                    },
                    contentDescription = null,
                    tint = when (activeDownloadState) {
                        is AppUpdateDownloadState.ReadyToInstall -> AlpineGreen
                        is AppUpdateDownloadState.Error -> RescueRed
                        else -> GlacierCyan
                    },
                    modifier = Modifier.size(20.dp)
                )

                Column(modifier = Modifier.weight(1f)) {
                    val headlineText = when (activeDownloadState) {
                        is AppUpdateDownloadState.Downloading ->
                            stringResource(R.string.update_downloading_title, displayVersion)
                        is AppUpdateDownloadState.Verifying ->
                            stringResource(R.string.update_verifying_title)
                        is AppUpdateDownloadState.ReadyToInstall ->
                            stringResource(R.string.update_ready_title, displayVersion)
                        is AppUpdateDownloadState.Error ->
                            stringResource(updateErrorMessageRes(activeDownloadState.errorKind))
                        AppUpdateDownloadState.Idle ->
                            stringResource(R.string.update_available_title, displayVersion)
                    }

                    Text(
                        text = headlineText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (activeDownloadState is AppUpdateDownloadState.Error) RescueRed else TextPrimary,
                        maxLines = if (activeDownloadState is AppUpdateDownloadState.Error) 2 else 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    when (activeDownloadState) {
                        is AppUpdateDownloadState.Downloading -> {
                            Text(
                                text = formatDownloadProgressText(activeDownloadState),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        is AppUpdateDownloadState.ReadyToInstall -> {
                            val subText = when {
                                installLaunchFailed -> stringResource(R.string.update_error_install_failed)
                                showPermissionHint -> stringResource(R.string.update_permission_required_hint)
                                else -> null
                            }
                            if (subText != null) {
                                Text(
                                    text = subText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (installLaunchFailed) RescueRed else SignalAmber,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        AppUpdateDownloadState.Idle -> {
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
                        is AppUpdateDownloadState.Verifying,
                        is AppUpdateDownloadState.Error -> Unit
                    }
                }

                when (activeDownloadState) {
                    AppUpdateDownloadState.Idle -> {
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

                    is AppUpdateDownloadState.Downloading -> {
                        TextButton(
                            onClick = onCancelDownloadClick,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.update_cancel_action),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary,
                                maxLines = 1
                            )
                        }
                    }

                    is AppUpdateDownloadState.Verifying -> Unit

                    is AppUpdateDownloadState.ReadyToInstall -> {
                        Button(
                            onClick = { onInstallClick(activeDownloadState.file) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AlpineGreen,
                                contentColor = OnAlpineGreen
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.update_install_action),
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

                    is AppUpdateDownloadState.Error -> {
                        Button(
                            onClick = onDownloadClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GlacierCyan,
                                contentColor = OnGlacierCyan
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.update_retry_action),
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

            when (activeDownloadState) {
                is AppUpdateDownloadState.Downloading -> {
                    if (activeDownloadState.isIndeterminate) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 6.dp),
                            color = GlacierCyan,
                            trackColor = BorderSubtle
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { (activeDownloadState.percent.coerceIn(0, 100)) / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 6.dp),
                            color = GlacierCyan,
                            trackColor = BorderSubtle
                        )
                    }
                }

                is AppUpdateDownloadState.Verifying -> {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 6.dp),
                        color = GlacierCyan,
                        trackColor = BorderSubtle
                    )
                }

                is AppUpdateDownloadState.Error -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onOpenInBrowserClick,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = stringResource(R.string.update_open_in_browser_action),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    }
                }

                AppUpdateDownloadState.Idle,
                is AppUpdateDownloadState.ReadyToInstall -> Unit
            }
        }
    }
}
