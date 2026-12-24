package app.pistelab.android.ui.onboarding

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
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
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.ResolvedMeasurementSystem
import app.pistelab.android.domain.model.ResolvedPisteColorScheme
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.i18n.OsmPisteDifficulty
import app.pistelab.android.ui.i18n.PisteDifficultyMapper
import app.pistelab.android.ui.i18n.PisteMarkerShape
import app.pistelab.android.ui.i18n.PisteVisualSpec
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.GlacierCyanContainer
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnAlpineGreen
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.OnGlacierCyanContainer
import app.pistelab.android.ui.theme.OnSignalAmberContainer
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SignalAmberContainer
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshSystemStatus()
    }

    OnboardingContent(
        state = state,
        showNotificationPermissionRow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        onSelectStep = viewModel::onSelectStep,
        onNextStep = viewModel::onNextStep,
        onPreviousStep = viewModel::onPreviousStep,
        onSkipOrFinish = { viewModel.onFinishOnboarding(onFinished) },
        onSelectMeasurementSystem = viewModel::onSelectMeasurementSystem,
        onSelectPisteColorScheme = viewModel::onSelectPisteColorScheme,
        onRequestPermissionsClick = {
            permissionsLauncher.launch(BatteryOptimizationHelper.requiredOnboardingPermissions())
        },
        onOpenBatteryOptimizationClick = {
            BatteryOptimizationHelper.openBatteryOptimizationSettings(context)
        },
        onOpenAppDetailsClick = {
            BatteryOptimizationHelper.openAppDetailsSettings(context)
        },
        modifier = modifier
    )
}

@Composable
internal fun OnboardingContent(
    state: OnboardingUiState,
    onSelectStep: (Int) -> Unit,
    onNextStep: () -> Unit,
    onPreviousStep: () -> Unit,
    onSkipOrFinish: () -> Unit,
    onSelectMeasurementSystem: (MeasurementSystem) -> Unit,
    onSelectPisteColorScheme: (PisteColorScheme) -> Unit,
    onRequestPermissionsClick: () -> Unit,
    onOpenBatteryOptimizationClick: () -> Unit,
    onOpenAppDetailsClick: () -> Unit,
    modifier: Modifier = Modifier,
    showNotificationPermissionRow: Boolean = true
) {
    val isLastStep = state.currentStep >= state.totalSteps - 1

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OledBlack)
            .padding(
                horizontal = PisteLabDimens.ScreenHorizontalPadding,
                vertical = PisteLabDimens.ScreenVerticalPadding
            )
    ) {
        // Top header: step label, Skip/Close button, and horizontal step progress pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(
                    R.string.onboarding_step_indicator,
                    state.currentStep + 1,
                    state.totalSteps
                ),
                style = MaterialTheme.typography.labelLarge,
                color = GlacierCyan,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            TextButton(
                onClick = onSkipOrFinish,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (state.isRevisit) {
                        stringResource(R.string.onboarding_done_action)
                    } else {
                        stringResource(R.string.onboarding_skip_action)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        StepProgressIndicator(
            currentStep = state.currentStep,
            totalSteps = state.totalSteps,
            onSelectStep = onSelectStep,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 14.dp)
        )

        // Scrollable step body
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (state.currentStep) {
                OnboardingUiState.STEP_TOUR_RECORD -> {
                    TourStepContent(
                        icon = Icons.Outlined.GpsFixed,
                        title = stringResource(R.string.onboarding_tour_record_title),
                        subtitle = stringResource(R.string.onboarding_tour_record_subtitle),
                        bullets = listOf(
                            stringResource(R.string.onboarding_tour_record_bullet1),
                            stringResource(R.string.onboarding_tour_record_bullet2)
                        )
                    )
                }

                OnboardingUiState.STEP_TOUR_HISTORY -> {
                    TourStepContent(
                        icon = Icons.Outlined.History,
                        title = stringResource(R.string.onboarding_tour_history_title),
                        subtitle = stringResource(R.string.onboarding_tour_history_subtitle),
                        bullets = listOf(
                            stringResource(R.string.onboarding_tour_history_bullet1),
                            stringResource(R.string.onboarding_tour_history_bullet2)
                        )
                    )
                }

                OnboardingUiState.STEP_TOUR_SNOW -> {
                    TourStepContent(
                        icon = Icons.Outlined.AcUnit,
                        title = stringResource(R.string.onboarding_tour_snow_title),
                        subtitle = stringResource(R.string.onboarding_tour_snow_subtitle),
                        bullets = listOf(
                            stringResource(R.string.onboarding_tour_snow_bullet1),
                            stringResource(R.string.onboarding_tour_snow_bullet2)
                        )
                    )
                }

                OnboardingUiState.STEP_UNITS_AND_PISTE -> {
                    UnitsAndPisteStepContent(
                        measurementSystem = state.measurementSystem,
                        pisteColorScheme = state.pisteColorScheme,
                        onSelectMeasurementSystem = onSelectMeasurementSystem,
                        onSelectPisteColorScheme = onSelectPisteColorScheme
                    )
                }

                OnboardingUiState.STEP_GPS_AND_PRIVACY -> {
                    GpsPrivacyStepContent(
                        hasLocationPermission = state.hasLocationPermission,
                        hasNotificationPermission = state.hasNotificationPermission,
                        showNotificationPermissionRow = showNotificationPermissionRow,
                        onRequestPermissionsClick = onRequestPermissionsClick
                    )
                }

                else -> {
                    BatteryProtectionStepContent(
                        isProtected = state.isIgnoringBatteryOptimizations,
                        advice = state.batteryAdvice,
                        onOpenBatteryOptimizationClick = onOpenBatteryOptimizationClick,
                        onOpenAppDetailsClick = onOpenAppDetailsClick
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }

        // Glove-friendly bottom navigation bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.currentStep > 0) {
                OutlinedButton(
                    onClick = onPreviousStep,
                    modifier = Modifier
                        .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    border = BorderStroke(1.dp, BorderSubtle),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.onboarding_back_action),
                        tint = TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.onboarding_back_action),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Button(
                onClick = {
                    if (isLastStep) {
                        onSkipOrFinish()
                    } else {
                        onNextStep()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isLastStep) AlpineGreen else GlacierCyan,
                    contentColor = if (isLastStep) OnAlpineGreen else OnGlacierCyan
                )
            ) {
                val primaryLabel = when {
                    isLastStep && state.isRevisit -> stringResource(R.string.onboarding_done_action)
                    isLastStep -> stringResource(R.string.onboarding_finish_action)
                    else -> stringResource(R.string.onboarding_next_action)
                }
                Text(
                    text = primaryLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!isLastStep) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StepProgressIndicator(
    currentStep: Int,
    totalSteps: Int,
    onSelectStep: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (step in 0 until totalSteps) {
            val targetColor = when {
                step == currentStep -> GlacierCyan
                step < currentStep -> AlpineGreen
                else -> BorderSubtle
            }
            val animatedColor by animateColorAsState(
                targetValue = targetColor,
                label = "onboardingStepColor"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(animatedColor)
                    .clickable { onSelectStep(step) }
            )
        }
    }
}

@Composable
private fun StepHeroHeader(
    icon: ImageVector,
    iconTint: Color,
    iconContainerColor: Color,
    title: String,
    subtitle: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = iconContainerColor,
            modifier = Modifier.size(52.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
    }
}

@Composable
private fun TourStepContent(
    icon: ImageVector,
    title: String,
    subtitle: String,
    bullets: List<String>
) {
    StepHeroHeader(
        icon = icon,
        iconTint = OnGlacierCyanContainer,
        iconContainerColor = GlacierCyanContainer,
        title = title,
        subtitle = subtitle
    )
    BentoCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            bullets.forEach { bullet ->
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = AlpineGreen,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(20.dp)
                    )
                    Text(
                        text = bullet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnitsAndPisteStepContent(
    measurementSystem: MeasurementSystem,
    pisteColorScheme: PisteColorScheme,
    onSelectMeasurementSystem: (MeasurementSystem) -> Unit,
    onSelectPisteColorScheme: (PisteColorScheme) -> Unit
) {
    StepHeroHeader(
        icon = Icons.Outlined.Straighten,
        iconTint = OnGlacierCyanContainer,
        iconContainerColor = GlacierCyanContainer,
        title = stringResource(R.string.onboarding_step1_title),
        subtitle = stringResource(R.string.onboarding_step1_subtitle)
    )

    val resolvedUnits = UnitFormatter.resolveMeasurementSystem(measurementSystem)
    val isMetricSelected = resolvedUnits == ResolvedMeasurementSystem.METRIC

    BentoCard {
        Text(
            text = stringResource(R.string.onboarding_units_label),
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 10.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SelectableOptionTile(
                title = stringResource(R.string.onboarding_units_metric_title),
                subtitle = stringResource(R.string.onboarding_units_metric_detail),
                selected = isMetricSelected,
                onClick = { onSelectMeasurementSystem(MeasurementSystem.METRIC) },
                modifier = Modifier.weight(1f)
            )
            SelectableOptionTile(
                title = stringResource(R.string.onboarding_units_imperial_title),
                subtitle = stringResource(R.string.onboarding_units_imperial_detail),
                selected = !isMetricSelected,
                onClick = { onSelectMeasurementSystem(MeasurementSystem.IMPERIAL) },
                modifier = Modifier.weight(1f)
            )
        }
    }

    val resolvedPisteScheme = PisteDifficultyMapper.resolveColorScheme(pisteColorScheme)

    BentoCard {
        Text(
            text = stringResource(R.string.onboarding_piste_style_label),
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 10.dp)
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PisteSchemeOptionRow(
                title = stringResource(R.string.onboarding_piste_style_eu_title),
                subtitle = stringResource(R.string.onboarding_piste_style_eu_desc),
                selected = resolvedPisteScheme == ResolvedPisteColorScheme.EUROPE,
                onClick = { onSelectPisteColorScheme(PisteColorScheme.EUROPE) }
            )
            PisteSchemeOptionRow(
                title = stringResource(R.string.onboarding_piste_style_na_title),
                subtitle = stringResource(R.string.onboarding_piste_style_na_desc),
                selected = resolvedPisteScheme == ResolvedPisteColorScheme.NORTH_AMERICA,
                onClick = { onSelectPisteColorScheme(PisteColorScheme.NORTH_AMERICA) }
            )
            PisteSchemeOptionRow(
                title = stringResource(R.string.onboarding_piste_style_jp_title),
                subtitle = stringResource(R.string.onboarding_piste_style_jp_desc),
                selected = resolvedPisteScheme == ResolvedPisteColorScheme.JAPAN,
                onClick = { onSelectPisteColorScheme(PisteColorScheme.JAPAN) }
            )
        }

        BentoHairlineDivider(modifier = Modifier.padding(vertical = 12.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Terrain,
                contentDescription = null,
                tint = GlacierCyan,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(R.string.onboarding_piste_style_preview_label),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        val previewDifficulties = listOf(
            OsmPisteDifficulty.EASY,
            OsmPisteDifficulty.INTERMEDIATE,
            OsmPisteDifficulty.ADVANCED,
            OsmPisteDifficulty.EXPERT
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            previewDifficulties.forEach { difficulty ->
                val spec = PisteDifficultyMapper.mapResolved(
                    difficulty = difficulty,
                    scheme = resolvedPisteScheme
                )
                PistePreviewPill(spec = spec)
            }
        }
    }
}

@Composable
private fun SelectableOptionTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = modifier
            .heightIn(min = 76.dp)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (selected) GlacierCyanContainer else SurfaceElevated,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) GlacierCyan else BorderSubtle
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) OnGlacierCyanContainer else TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) OnGlacierCyanContainer.copy(alpha = 0.85f) else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PisteSchemeOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (selected) GlacierCyanContainer else SurfaceElevated,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) GlacierCyan else BorderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) OnGlacierCyanContainer else TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) OnGlacierCyanContainer.copy(alpha = 0.85f) else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = GlacierCyan,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun PistePreviewPill(spec: PisteVisualSpec) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PisteShapeMarker(spec = spec)
            Text(
                text = spec.label.asString(),
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PisteShapeMarker(spec: PisteVisualSpec) {
    val fillColor = spec.fillColor
    val strokeColor = spec.strokeColor
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        when (spec.shape) {
            PisteMarkerShape.CIRCLE -> {
                drawCircle(color = fillColor, radius = minOf(w, h) * 0.44f)
            }

            PisteMarkerShape.SQUARE -> {
                val inset = w * 0.12f
                drawRect(
                    color = fillColor,
                    topLeft = Offset(inset, inset),
                    size = Size(w - inset * 2f, h - inset * 2f)
                )
            }

            PisteMarkerShape.DIAMOND,
            PisteMarkerShape.DIAMOND_EXCLAMATION,
            PisteMarkerShape.DASHED_DIAMOND -> {
                val path = Path().apply {
                    moveTo(w * 0.5f, h * 0.06f)
                    lineTo(w * 0.94f, h * 0.5f)
                    lineTo(w * 0.5f, h * 0.94f)
                    lineTo(w * 0.06f, h * 0.5f)
                    close()
                }
                drawPath(path = path, color = fillColor)
                if (strokeColor != null) {
                    drawPath(path = path, color = strokeColor, style = Stroke(width = 1.6f))
                }
            }

            PisteMarkerShape.DOUBLE_DIAMOND -> {
                val leftDiamond = Path().apply {
                    moveTo(w * 0.34f, h * 0.14f)
                    lineTo(w * 0.60f, h * 0.5f)
                    lineTo(w * 0.34f, h * 0.86f)
                    lineTo(w * 0.08f, h * 0.5f)
                    close()
                }
                val rightDiamond = Path().apply {
                    moveTo(w * 0.66f, h * 0.14f)
                    lineTo(w * 0.92f, h * 0.5f)
                    lineTo(w * 0.66f, h * 0.86f)
                    lineTo(w * 0.40f, h * 0.5f)
                    close()
                }
                drawPath(path = leftDiamond, color = fillColor)
                drawPath(path = rightDiamond, color = fillColor)
                if (strokeColor != null) {
                    drawPath(path = leftDiamond, color = strokeColor, style = Stroke(width = 1.4f))
                    drawPath(path = rightDiamond, color = strokeColor, style = Stroke(width = 1.4f))
                }
            }

            PisteMarkerShape.TRIANGLE -> {
                val path = Path().apply {
                    moveTo(w * 0.5f, h * 0.10f)
                    lineTo(w * 0.92f, h * 0.88f)
                    lineTo(w * 0.08f, h * 0.88f)
                    close()
                }
                drawPath(path = path, color = fillColor)
            }
        }
    }
}

@Composable
private fun GpsPrivacyStepContent(
    hasLocationPermission: Boolean,
    hasNotificationPermission: Boolean,
    showNotificationPermissionRow: Boolean,
    onRequestPermissionsClick: () -> Unit
) {
    StepHeroHeader(
        icon = Icons.Outlined.VerifiedUser,
        iconTint = OnGlacierCyanContainer,
        iconContainerColor = GlacierCyanContainer,
        title = stringResource(R.string.onboarding_step2_title),
        subtitle = stringResource(R.string.onboarding_step2_subtitle)
    )

    BentoCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PrivacyPromiseRow(
                icon = Icons.Outlined.Lock,
                title = stringResource(R.string.onboarding_privacy_local_title),
                description = stringResource(R.string.onboarding_privacy_local_desc)
            )
            BentoHairlineDivider()
            PrivacyPromiseRow(
                icon = Icons.Outlined.PersonOff,
                title = stringResource(R.string.onboarding_privacy_no_account_title),
                description = stringResource(R.string.onboarding_privacy_no_account_desc)
            )
            BentoHairlineDivider()
            PrivacyPromiseRow(
                icon = Icons.Outlined.CloudOff,
                title = stringResource(R.string.onboarding_privacy_offline_title),
                description = stringResource(R.string.onboarding_privacy_offline_desc)
            )
        }
    }

    BentoCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PermissionStatusRow(
                icon = Icons.Outlined.GpsFixed,
                label = stringResource(R.string.onboarding_perm_location_label),
                granted = hasLocationPermission
            )
            if (showNotificationPermissionRow) {
                BentoHairlineDivider()
                PermissionStatusRow(
                    icon = Icons.Outlined.NotificationsActive,
                    label = stringResource(R.string.onboarding_perm_notifications_label),
                    granted = hasNotificationPermission
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            val allGranted = hasLocationPermission &&
                (!showNotificationPermissionRow || hasNotificationPermission)

            if (allGranted) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AlpineGreen.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = AlpineGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.onboarding_perm_all_granted_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = AlpineGreen,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                OutlinedButton(
                    onClick = onRequestPermissionsClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    border = BorderStroke(1.5.dp, GlacierCyan)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.GpsFixed,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.onboarding_perm_grant_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = GlacierCyan,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PrivacyPromiseRow(
    icon: ImageVector,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SurfaceElevated,
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = GlacierCyan,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun PermissionStatusRow(
    icon: ImageVector,
    label: String,
    granted: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) AlpineGreen else GlacierCyan,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (granted) AlpineGreen.copy(alpha = 0.16f) else SignalAmberContainer,
            border = BorderStroke(
                width = 1.dp,
                color = if (granted) AlpineGreen else SignalAmber
            )
        ) {
            Text(
                text = stringResource(
                    if (granted) R.string.onboarding_perm_status_granted
                    else R.string.onboarding_perm_status_needed
                ),
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) AlpineGreen else OnSignalAmberContainer,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun BatteryProtectionStepContent(
    isProtected: Boolean,
    advice: app.pistelab.android.domain.engine.BatteryOptimizationAdvice,
    onOpenBatteryOptimizationClick: () -> Unit,
    onOpenAppDetailsClick: () -> Unit
) {
    StepHeroHeader(
        icon = if (isProtected) Icons.Outlined.BatteryChargingFull else Icons.Outlined.BatteryAlert,
        iconTint = if (isProtected) AlpineGreen else OnSignalAmberContainer,
        iconContainerColor = if (isProtected) AlpineGreen.copy(alpha = 0.16f) else SignalAmberContainer,
        title = stringResource(R.string.onboarding_step3_title),
        subtitle = stringResource(R.string.onboarding_step3_subtitle)
    )

    // Live protection status BentoCard
    BentoCard(
        borderColor = if (isProtected) AlpineGreen.copy(alpha = 0.65f) else SignalAmber.copy(alpha = 0.75f)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isProtected) Icons.Outlined.CheckCircle else Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = if (isProtected) AlpineGreen else SignalAmber,
                        modifier = Modifier.size(22.dp)
                    )
                    BatteryStatusBadge(isProtected = isProtected)
                }
            }

            Text(
                text = stringResource(
                    if (isProtected) R.string.onboarding_battery_status_protected_desc
                    else R.string.onboarding_battery_status_unprotected_desc
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            if (!isProtected) {
                Button(
                    onClick = onOpenBatteryOptimizationClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GlacierCyan,
                        contentColor = OnGlacierCyan
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.onboarding_battery_open_settings_action),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = onOpenAppDetailsClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Icon(
                    imageVector = Icons.Outlined.PhoneAndroid,
                    contentDescription = null,
                    tint = TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.onboarding_battery_open_app_info_action),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    // Manufacturer-specific step-by-step tip card
    val vendorName = stringResource(BatteryOptimizationHelper.vendorLabelRes(advice.guidanceKey))
    BentoCard(containerColor = SurfaceCard) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.onboarding_battery_oem_tip_header, vendorName),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )

                if (advice.isAggressiveOemRiskHigh) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = SignalAmberContainer,
                        border = BorderStroke(1.dp, SignalAmber)
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_battery_oem_risk_high_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = OnSignalAmberContainer,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Text(
                text = stringResource(BatteryOptimizationHelper.guidanceBodyRes(advice.guidanceKey)),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
internal fun BatteryStatusBadge(
    isProtected: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = if (isProtected) AlpineGreen.copy(alpha = 0.16f) else SignalAmberContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (isProtected) AlpineGreen else SignalAmber
        )
    ) {
        Text(
            text = stringResource(
                if (isProtected) R.string.onboarding_battery_status_protected
                else R.string.onboarding_battery_status_action_recommended
            ),
            style = MaterialTheme.typography.labelMedium,
            color = if (isProtected) AlpineGreen else OnSignalAmberContainer,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
