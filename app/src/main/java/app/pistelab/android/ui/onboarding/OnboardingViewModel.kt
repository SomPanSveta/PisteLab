package app.pistelab.android.ui.onboarding

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.pistelab.android.domain.engine.BatteryOptimizationAdvice
import app.pistelab.android.domain.engine.BatteryOptimizationAdvisor
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.navigation.OnboardingRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class OnboardingUiState(
    val currentStep: Int = 0,
    val totalSteps: Int = TOTAL_STEPS,
    val isRevisit: Boolean = false,
    val measurementSystem: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
    val pisteColorScheme: PisteColorScheme = PisteColorScheme.AUTO_BY_GPS,
    val hasLocationPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val batteryAdvice: BatteryOptimizationAdvice = BatteryOptimizationAdvisor.advise(
        manufacturer = Build.MANUFACTURER,
        brand = Build.BRAND
    )
) {
    val allPermissionsGranted: Boolean
        get() = hasLocationPermission && hasNotificationPermission

    companion object {
        const val TOTAL_STEPS = 6
        const val STEP_TOUR_RECORD = 0
        const val STEP_TOUR_HISTORY = 1
        const val STEP_TOUR_SNOW = 2
        const val STEP_UNITS_AND_PISTE = 3
        const val STEP_GPS_AND_PRIVACY = 4
        const val STEP_BATTERY_PROTECTION = 5
    }
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @param:ApplicationContext private val context: Context,
    private val userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val route: OnboardingRoute = runCatching {
        savedStateHandle.toRoute<OnboardingRoute>()
    }.getOrDefault(OnboardingRoute())

    private val currentStepFlow = MutableStateFlow(
        route.initialStep.coerceIn(0, OnboardingUiState.TOTAL_STEPS - 1)
    )
    private val systemStatusFlow = MutableStateFlow(readSystemStatus())
    private val batteryAdvice: BatteryOptimizationAdvice = BatteryOptimizationAdvisor.advise(
        manufacturer = Build.MANUFACTURER,
        brand = Build.BRAND
    )

    val uiState: StateFlow<OnboardingUiState> = combine(
        currentStepFlow,
        userPreferencesRepository.userPreferences,
        systemStatusFlow
    ) { step, prefs, sys ->
        OnboardingUiState(
            currentStep = step,
            totalSteps = OnboardingUiState.TOTAL_STEPS,
            isRevisit = route.isRevisit,
            measurementSystem = prefs.measurementSystem,
            pisteColorScheme = prefs.pisteColorScheme,
            hasLocationPermission = sys.hasLocationPermission,
            hasNotificationPermission = sys.hasNotificationPermission,
            isIgnoringBatteryOptimizations = sys.isIgnoringBatteryOptimizations,
            batteryAdvice = batteryAdvice
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = OnboardingUiState(
            currentStep = route.initialStep.coerceIn(0, OnboardingUiState.TOTAL_STEPS - 1),
            isRevisit = route.isRevisit,
            hasLocationPermission = systemStatusFlow.value.hasLocationPermission,
            hasNotificationPermission = systemStatusFlow.value.hasNotificationPermission,
            isIgnoringBatteryOptimizations = systemStatusFlow.value.isIgnoringBatteryOptimizations,
            batteryAdvice = batteryAdvice
        )
    )

    fun onNextStep() {
        currentStepFlow.value = (currentStepFlow.value + 1)
            .coerceAtMost(OnboardingUiState.TOTAL_STEPS - 1)
    }

    fun onPreviousStep() {
        currentStepFlow.value = (currentStepFlow.value - 1).coerceAtLeast(0)
    }

    fun onSelectStep(step: Int) {
        currentStepFlow.value = step.coerceIn(0, OnboardingUiState.TOTAL_STEPS - 1)
    }

    fun onSelectMeasurementSystem(system: MeasurementSystem) {
        viewModelScope.launch {
            userPreferencesRepository.setMeasurementSystem(system)
        }
    }

    fun onSelectPisteColorScheme(scheme: PisteColorScheme) {
        viewModelScope.launch {
            userPreferencesRepository.setPisteColorScheme(scheme)
        }
    }

    fun refreshSystemStatus() {
        systemStatusFlow.value = readSystemStatus()
    }

    fun onFinishOnboarding(onCompleted: () -> Unit) {
        viewModelScope.launch {
            if (!route.isRevisit) {
                userPreferencesRepository.setOnboardingCompleted(true)
            }
            onCompleted()
        }
    }

    private fun readSystemStatus(): SystemStatusSnapshot = SystemStatusSnapshot(
        hasLocationPermission = BatteryOptimizationHelper.hasLocationPermission(context),
        hasNotificationPermission = BatteryOptimizationHelper.hasNotificationPermission(context),
        isIgnoringBatteryOptimizations = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
    )

    private data class SystemStatusSnapshot(
        val hasLocationPermission: Boolean,
        val hasNotificationPermission: Boolean,
        val isIgnoringBatteryOptimizations: Boolean
    )
}
