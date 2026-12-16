package app.pistelab.android.ui.group

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreTime
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.data.remote.group.GroupSyncConnectionState
import app.pistelab.android.data.remote.group.HttpGroupLocationRepository
import app.pistelab.android.domain.engine.QrMatrixGenerator
import app.pistelab.android.domain.group.GroupQuickStatus
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.FloatingMapCircleButton
import app.pistelab.android.ui.map.MapAttributionButton
import app.pistelab.android.ui.map.MapBasemapPickerButton
import app.pistelab.android.ui.map.SkiMapView
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.ForceDarkPalette
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.QueueViolet
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = false,
    viewModel: GroupViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copiedMessage = stringResource(R.string.group_code_copied_snackbar)

    LaunchedEffect(viewModel, context) {
        viewModel.snackbarEvents.collect { message ->
            snackbarHostState.showSnackbar(message.asString(context))
        }
    }

    var fitAllTrigger by remember { mutableIntStateOf(0) }
    var focusedCoordinate by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var focusTrigger by remember { mutableIntStateOf(0) }
    var isFullscreenMapOpen by rememberSaveable { mutableStateOf(false) }
    var showDropMeetupDialog by rememberSaveable { mutableStateOf(false) }
    var showQrExpanded by rememberSaveable { mutableStateOf(true) }
    var isSharingInvite by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.onLocationPermissionResult(granted)
    }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onScreenResumedChanged(true)
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> viewModel.onScreenResumedChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewModel.onScreenResumedChanged(
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        )
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onScreenResumedChanged(false)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = OledBlack,
        contentWindowInsets = WindowInsets(0.dp),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0.dp),
                title = {
                    Text(
                        text = stringResource(R.string.group_screen_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.detail_back_desc)
                            )
                        }
                    }
                },
                actions = {
                    if (state.activeRoomCode != null) {
                        IconButton(
                            onClick = viewModel::onRefreshAndPublishNowClicked,
                            enabled = !state.isRefreshing
                        ) {
                            if (state.isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = GlacierCyan
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = stringResource(R.string.group_refresh_action),
                                    tint = GlacierCyan
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = OledBlack,
                    titleContentColor = TextPrimary,
                    navigationIconContentColor = TextPrimary
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = PisteLabDimens.ScreenHorizontalPadding),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.activeRoomCode == null) {
                item(key = "create_or_join") {
                    BentoCard {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Groups,
                                    contentDescription = null,
                                    tint = GlacierCyan,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = stringResource(R.string.group_subtitle_24h),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SurfaceElevated,
                                border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = AlpineGreen,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.group_e2ee_notice),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = state.displayNameInput,
                                onValueChange = viewModel::onDisplayNameChanged,
                                label = { Text(stringResource(R.string.group_display_name_label)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = viewModel::onCreateRoomClicked,
                                enabled = !state.isBusy,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GlacierCyan,
                                    contentColor = OnGlacierCyan
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.group_create_room_action),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }

                            OutlinedTextField(
                                value = state.joinCodeInput,
                                onValueChange = viewModel::onJoinCodeChanged,
                                label = { Text(stringResource(R.string.group_join_code_label)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedButton(
                                onClick = viewModel::onJoinRoomClicked,
                                enabled = !state.isBusy &&
                                    state.joinCodeInput.length >= HttpGroupLocationRepository.MIN_JOIN_CODE_LENGTH,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, GlacierCyan),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.group_join_room_action),
                                    color = GlacierCyan,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            } else {
                val roomCode = state.activeRoomCode!!

                if (!state.hasLocationPermission) {
                    item(key = "location_permission_banner") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.group_location_permission_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        locationPermissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GlacierCyan,
                                        contentColor = OnGlacierCyan
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.tracking_permission_grant_action),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // 1. Live Interactive Group Ski Map right at the top
                item(key = "group_live_map") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(270.dp)
                            .clip(RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius))
                            .background(SurfaceCard)
                            .border(
                                width = 1.dp,
                                color = BorderSubtle,
                                shape = RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius)
                            )
                    ) {
                        SkiMapView(
                            allPoints = emptyList(),
                            segments = emptyList(),
                            referenceMaxSpeedMps = 12f,
                            hideLifts = false,
                            recenterTrigger = fitAllTrigger,
                            liveUserLocation = state.liveUserLocation,
                            annotationPins = state.mapPins,
                            focusCoordinate = focusedCoordinate,
                            focusTrigger = focusTrigger,
                            includeFinishMarker = false,
                            followUserLocation = false,
                            onMapTapCoordinate = if (state.isPickingMeetupOnMap) {
                                viewModel::onMapCoordinateTappedForMeetup
                            } else {
                                null
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        // Top-start Live E2EE status pill
                        ForceDarkPalette {
                            GroupSyncStatusPill(
                                connectionState = state.connectionState,
                                lastSyncTimeText = state.lastSyncTimeText,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(10.dp)
                            )
                        }

                        // Bottom-start discreet map attribution
                        MapAttributionButton(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(10.dp)
                        )

                        // Right-edge floating map controls
                        Column(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FloatingMapCircleButton(
                                icon = Icons.Outlined.CenterFocusStrong,
                                contentDescription = stringResource(R.string.group_fit_all_map_desc),
                                onClick = {
                                    focusedCoordinate = null
                                    fitAllTrigger += 1
                                }
                            )
                            MapBasemapPickerButton()
                            FloatingMapCircleButton(
                                icon = Icons.Outlined.Fullscreen,
                                contentDescription = stringResource(R.string.map_action_fullscreen),
                                onClick = { isFullscreenMapOpen = true }
                            )
                        }
                    }
                }

                // 1b. Meet-up Pin live banner & Drop/Move/Clear controls
                item(key = "group_meetup_pin") {
                    GroupMeetupPinSection(
                        meetupBanner = state.meetupBanner,
                        isPickingOnMap = state.isPickingMeetupOnMap,
                        onFocusMeetupPin = {
                            state.meetupBanner?.let { meetup ->
                                focusedCoordinate = meetup.latitude to meetup.longitude
                                focusTrigger += 1
                            }
                        },
                        onOpenDropDialog = { showDropMeetupDialog = true },
                        onClearMeetupPin = viewModel::onClearMeetupPinClicked,
                        onCancelPickOnMap = viewModel::onCancelPickingMeetupOnMap
                    )
                }

                // 1c. 1-Tap Glove-Friendly Quick Status Strip
                item(key = "group_quick_status_strip") {
                    GroupQuickStatusStrip(
                        activeStatus = state.activeQuickStatus,
                        onStatusClick = viewModel::onQuickStatusTapped
                    )
                }

                // 2. Segmented Toggle: Members | Leaderboard
                item(key = "group_panel_tabs") {
                    GroupPanelSegmentedToggle(
                        selectedTab = state.selectedTab,
                        memberCount = state.members.size,
                        onSelectTab = viewModel::onSelectTab
                    )
                }

                if (state.selectedTab == GroupPanelTab.MEMBERS) {
                    item(key = "members_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.group_members_section_title, state.members.size),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                onClick = viewModel::onRefreshAndPublishNowClicked,
                                shape = RoundedCornerShape(10.dp),
                                color = SurfaceElevated,
                                border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.6f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.MyLocation,
                                        contentDescription = null,
                                        tint = GlacierCyan,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.group_update_my_location_action),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GlacierCyan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (state.members.size <= 1) {
                        item(key = "waiting_for_peers_hint") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = SurfaceCard,
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.group_waiting_for_buddies_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    items(state.members, key = { it.memberId }) { member ->
                        GroupMemberCard(
                            member = member,
                            onClick = {
                                focusedCoordinate = member.latitude to member.longitude
                                focusTrigger += 1
                            }
                        )
                    }
                } else {
                    // Opt-In Daily Group Leaderboard tab
                    item(key = "leaderboard_opt_in") {
                        GroupLeaderboardOptInCard(
                            isSharingEnabled = state.shareDailyStatsWithGroup,
                            onToggleSharing = viewModel::onToggleShareDailyStats
                        )
                    }

                    item(key = "leaderboard_metric_bar") {
                        GroupLeaderboardMetricBar(
                            selectedMetric = state.leaderboardMetric,
                            onSelectMetric = viewModel::onSelectLeaderboardMetric
                        )
                    }

                    if (state.leaderboardEntries.isEmpty()) {
                        item(key = "leaderboard_empty") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = SurfaceCard,
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.group_leaderboard_empty_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    } else {
                        items(state.leaderboardEntries, key = { "lb_${it.memberId}" }) { entry ->
                            GroupLeaderboardRowCard(entry = entry)
                        }
                    }
                }

                // 3. Active Room Invite Code, QR & Leave Controls
                item(key = "active_room") {
                    BentoCard {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = stringResource(R.string.group_active_room_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextSecondary
                                    )
                                    Text(
                                        text = roomCode,
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = GlacierCyan,
                                        maxLines = 1
                                    )
                                }
                                Surface(
                                    onClick = { showQrExpanded = !showQrExpanded },
                                    shape = RoundedCornerShape(10.dp),
                                    color = SurfaceElevated,
                                    border = BorderStroke(1.dp, BorderSubtle)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.QrCode2,
                                            contentDescription = null,
                                            tint = TextPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "QR",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = TextPrimary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            state.roomRemainingText?.let { remainingText ->
                                val timerAccent = if (state.isRoomExpiringSoon) SignalAmber else TextSecondary
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SurfaceElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (state.isRoomExpiringSoon) {
                                            SignalAmber.copy(alpha = 0.7f)
                                        } else {
                                            BorderSubtle
                                        }
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Schedule,
                                            contentDescription = null,
                                            tint = timerAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = remainingText.asString(),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (state.isRoomExpiringSoon) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Medium
                                            },
                                            color = if (state.isRoomExpiringSoon) SignalAmber else TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedButton(
                                            onClick = viewModel::onExtendRoom24hClicked,
                                            enabled = state.canExtendRoom && !state.isExtendingRoom && !state.isBusy,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                if (state.canExtendRoom) {
                                                    GlacierCyan.copy(alpha = 0.8f)
                                                } else {
                                                    BorderSubtle
                                                }
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier.height(40.dp)
                                        ) {
                                            if (state.isExtendingRoom) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                    color = GlacierCyan
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Outlined.MoreTime,
                                                    contentDescription = null,
                                                    tint = if (state.canExtendRoom) GlacierCyan else TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.size(6.dp))
                                                Text(
                                                    text = stringResource(
                                                        if (state.canExtendRoom) {
                                                            R.string.group_extend_room_24h_action
                                                        } else {
                                                            R.string.group_extend_room_max_reached
                                                        }
                                                    ),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (state.canExtendRoom) GlacierCyan else TextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            val matrix = state.qrMatrix
                            if (showQrExpanded && matrix != null) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, BorderSubtle)
                                ) {
                                    QrCodeCanvas(
                                        matrix = matrix,
                                        modifier = Modifier
                                            .padding(14.dp)
                                            .size(156.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("PisteLab Group", state.inviteDeepLink))
                                        scope.launch { snackbarHostState.showSnackbar(copiedMessage) }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(
                                        text = stringResource(R.string.group_copy_link_action),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                val shareText = stringResource(
                                    R.string.group_share_invite_text,
                                    roomCode,
                                    state.inviteDeepLink
                                )
                                val shareCardSubtitle = stringResource(R.string.group_screen_title)
                                Button(
                                    onClick = {
                                        if (isSharingInvite) return@Button
                                        scope.launch {
                                            isSharingInvite = true
                                            try {
                                                val chooserIntent = if (matrix != null) {
                                                    runCatching {
                                                        GroupQrShareHelper.buildQrAndLinkShareIntent(
                                                            context = context,
                                                            roomCode = roomCode,
                                                            qrMatrix = matrix,
                                                            subtitle = shareCardSubtitle,
                                                            shareText = shareText
                                                        )
                                                    }.getOrElse {
                                                        GroupQrShareHelper.buildFallbackTextShareIntent(shareText)
                                                    }
                                                } else {
                                                    GroupQrShareHelper.buildFallbackTextShareIntent(shareText)
                                                }
                                                runCatching {
                                                    context.startActivity(chooserIntent)
                                                }
                                            } finally {
                                                isSharingInvite = false
                                            }
                                        }
                                    },
                                    enabled = !isSharingInvite,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GlacierCyan,
                                        contentColor = OnGlacierCyan
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Share,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(
                                        text = stringResource(R.string.group_share_action),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = viewModel::onLeaveRoomClicked,
                                enabled = !state.isBusy,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, RescueRed.copy(alpha = 0.7f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Logout,
                                    contentDescription = null,
                                    tint = RescueRed,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = stringResource(R.string.group_leave_room_action),
                                    color = RescueRed,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isFullscreenMapOpen && state.activeRoomCode != null) {
        GroupFullscreenMapDialog(
            liveUserLocation = state.liveUserLocation,
            mapPins = state.mapPins,
            meetupBanner = state.meetupBanner,
            isPickingMeetupOnMap = state.isPickingMeetupOnMap,
            onMapTapForMeetup = viewModel::onMapCoordinateTappedForMeetup,
            onOpenDropMeetupDialog = { showDropMeetupDialog = true },
            onClearMeetupPin = viewModel::onClearMeetupPinClicked,
            onCancelPickOnMap = viewModel::onCancelPickingMeetupOnMap,
            onDismiss = { isFullscreenMapOpen = false }
        )
    }

    if (showDropMeetupDialog && state.activeRoomCode != null) {
        DropMeetupPinDialog(
            initialLabel = state.meetupBanner?.label.orEmpty(),
            hasGpsLocation = state.liveUserLocation != null || state.hasLocationPermission,
            onDropAtCurrentGps = { label ->
                showDropMeetupDialog = false
                viewModel.onDropMeetupPinAtCurrentLocation(label)
            },
            onPickOnMap = { label ->
                showDropMeetupDialog = false
                viewModel.onStartPickingMeetupOnMap(label)
            },
            onDismiss = { showDropMeetupDialog = false }
        )
    }
}

@Composable
private fun GroupSyncStatusPill(
    connectionState: GroupSyncConnectionState,
    lastSyncTimeText: String?,
    modifier: Modifier = Modifier
) {
    val (dotColor, labelText) = when (connectionState) {
        GroupSyncConnectionState.LIVE -> {
            val base = stringResource(R.string.group_status_live_e2ee)
            AlpineGreen to if (lastSyncTimeText != null) "$base • $lastSyncTimeText" else base
        }
        GroupSyncConnectionState.OFFLINE -> {
            SignalAmber to stringResource(R.string.group_status_offline_retrying)
        }
        GroupSyncConnectionState.CONNECTING,
        GroupSyncConnectionState.IDLE -> {
            GlacierCyan to stringResource(R.string.group_status_connecting)
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = OledBlack.copy(alpha = 0.82f),
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GroupMemberCard(
    member: GroupMemberRowUi,
    onClick: () -> Unit
) {
    val dotColor = when (member.state) {
        ActivityState.SKIING -> GlacierCyan
        ActivityState.SKINNING -> AlpineGreen
        ActivityState.LIFT -> SignalAmber
        ActivityState.QUEUE -> QueueViolet
        ActivityState.IDLE,
        ActivityState.UNKNOWN -> IdleSlate
    }

    BentoCard(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (member.isSelf) {
                        stringResource(R.string.group_member_self_format, member.displayName)
                    } else {
                        member.displayName
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${member.stateLabel.asString()} • ${member.altitude.toUiText().asString()} • ${member.freshnessText.asString()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (member.quickStatus != GroupQuickStatus.NONE && member.quickStatusLabel != null) {
                    val statusAccent = member.quickStatus.toAccentColor()
                    val freshnessSuffix = member.quickStatusFreshness?.asString()
                    val pillText = if (freshnessSuffix != null) {
                        "${member.quickStatusLabel.asString()} • $freshnessSuffix"
                    } else {
                        member.quickStatusLabel.asString()
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = statusAccent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, statusAccent.copy(alpha = 0.65f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = member.quickStatus.toIcon(),
                                contentDescription = null,
                                tint = statusAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = pillText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = statusAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            if (member.distanceFromMe != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Text(
                        text = member.distanceFromMe.toUiText().asString(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = GlacierCyan,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun QrCodeCanvas(
    matrix: QrMatrixGenerator.QrMatrix,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cellW = size.width / matrix.size.toFloat()
        val cellH = size.height / matrix.size.toFloat()
        for (y in 0 until matrix.size) {
            for (x in 0 until matrix.size) {
                if (matrix.isDark(x, y)) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(x * cellW, y * cellH),
                        size = Size(cellW + 0.5f, cellH + 0.5f)
                    )
                }
            }
        }
    }
}
