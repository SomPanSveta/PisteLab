package app.pistelab.android.di

import android.content.Context
import app.pistelab.android.BuildConfig
import app.pistelab.android.data.backup.AutoBackupWorkScheduler
import app.pistelab.android.data.remote.SessionEnrichmentWorkScheduler
import app.pistelab.android.data.remote.group.HttpGroupLocationRepository
import app.pistelab.android.data.remote.osm.OsmPisteMatchingService
import app.pistelab.android.data.remote.update.AppUpdateChecker
import app.pistelab.android.data.remote.update.AppUpdateDownloader
import app.pistelab.android.data.remote.update.AppUpdateState
import app.pistelab.android.data.sensor.BarometerDataSource
import app.pistelab.android.data.sensor.TrackingSessionController
import app.pistelab.android.domain.engine.AppUpdateDownloadState
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.repository.GearRepository
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.map.MapLibreInitializer
import dagger.Lazy as DaggerLazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class ResolvedStartupSnapshot(
    val preferences: UserPreferences,
    val showOnboardingInitially: Boolean
)

/**
 * Coordinates non-blocking cold/warm app startup:
 * - Keeps `Application.onCreate` and `MainActivity.onCreate` free of synchronous disk I/O,
 *   `PackageManager` queries, TTS binding, `WorkManager` database initialization, and MapLibre
 *   native library loading on the main thread.
 * - Pre-warms DataStore preferences, initial route resolution, Gear Locker snapshot, hardware
 *   sensor metadata, and MapLibre HTTP/native caches in parallel on [ioDispatcher].
 * - Defers background sweeps (crash recovery check, OSM auto-sync, WorkManager enrichment/backup
 *   schedules, and GitHub release ETag check) until after the first UI frame commits.
 */
@Singleton
class StartupPrewarmer @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val userPreferencesRepository: DaggerLazy<UserPreferencesRepository>,
    private val gearRepository: DaggerLazy<GearRepository>,
    private val skiSessionRepository: DaggerLazy<SkiSessionRepository>,
    private val barometerDataSource: DaggerLazy<BarometerDataSource>,
    private val trackingSessionController: DaggerLazy<TrackingSessionController>,
    private val osmPisteMatchingService: DaggerLazy<OsmPisteMatchingService>,
    private val sessionEnrichmentWorkScheduler: DaggerLazy<SessionEnrichmentWorkScheduler>,
    private val autoBackupWorkScheduler: DaggerLazy<AutoBackupWorkScheduler>,
    private val appUpdateChecker: DaggerLazy<AppUpdateChecker>,
    private val appUpdateDownloader: DaggerLazy<AppUpdateDownloader>,
    private val groupLocationRepository: DaggerLazy<HttpGroupLocationRepository>
) {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val started = AtomicBoolean(false)
    private val firstFrameRendered = CompletableDeferred<Unit>()

    private val _startupSnapshot = MutableStateFlow<ResolvedStartupSnapshot?>(null)
    val startupSnapshot: StateFlow<ResolvedStartupSnapshot?> = _startupSnapshot.asStateFlow()

    private val _latestPreferences = MutableStateFlow(UserPreferences())
    val latestPreferences: StateFlow<UserPreferences> = _latestPreferences.asStateFlow()

    private val _latestGears = MutableStateFlow<List<SkiGear>>(emptyList())
    val latestGears: StateFlow<List<SkiGear>> = _latestGears.asStateFlow()

    private val _hasPrewarmedGears = MutableStateFlow(false)
    val hasPrewarmedGears: StateFlow<Boolean> = _hasPrewarmedGears.asStateFlow()

    private val _appUpdateState = MutableStateFlow(AppUpdateState())
    val appUpdateState: StateFlow<AppUpdateState> = _appUpdateState.asStateFlow()

    private val _appUpdateDownloadState =
        MutableStateFlow<AppUpdateDownloadState>(AppUpdateDownloadState.Idle)
    val appUpdateDownloadState: StateFlow<AppUpdateDownloadState> =
        _appUpdateDownloadState.asStateFlow()

    private val _activeGroupRoomCode = MutableStateFlow<String?>(null)
    val activeGroupRoomCode: StateFlow<String?> = _activeGroupRoomCode.asStateFlow()

    fun onApplicationCreated() {
        if (!started.compareAndSet(false, true)) return

        // Phase 1A: High-priority preferences & initial onboarding route resolution off Main.
        scope.launch {
            val initialPrefs = runCatching {
                withTimeoutOrNull(PREFS_PREWARM_TIMEOUT_MS) {
                    userPreferencesRepository.get().userPreferences.first()
                }
            }.getOrNull() ?: UserPreferences()

            _latestPreferences.value = initialPrefs

            var persistOnboardingValue: Boolean? = null
            val showOnboarding = if (initialPrefs.onboardingCompleted) {
                false
            } else {
                val hasExistingSessions = runCatching {
                    withTimeoutOrNull(ONBOARDING_DB_CHECK_TIMEOUT_MS) {
                        skiSessionRepository.get().observeAllSessions().first().isNotEmpty()
                    }
                }.getOrNull() ?: false
                if (hasExistingSessions) {
                    persistOnboardingValue = true
                    false
                } else {
                    // Explicitly persist false so editing units on early onboarding steps never skips onboarding.
                    persistOnboardingValue = false
                    true
                }
            }

            // Publish resolved route & theme immediately before any DataStore disk write.
            _startupSnapshot.value = ResolvedStartupSnapshot(
                preferences = initialPrefs,
                showOnboardingInitially = showOnboarding
            )

            if (persistOnboardingValue != null) {
                runCatching {
                    userPreferencesRepository.get().setOnboardingCompleted(persistOnboardingValue)
                }
            }

            runCatching {
                userPreferencesRepository.get().userPreferences.collect { prefs ->
                    _latestPreferences.value = prefs
                    val prev = _startupSnapshot.value
                    if (prev != null) {
                        _startupSnapshot.value = prev.copy(
                            preferences = prefs,
                            showOnboardingInitially = if (prefs.onboardingCompleted) {
                                false
                            } else {
                                prev.showOnboardingInitially
                            }
                        )
                    }
                }
            }
        }

        // Phase 1B: Parallel pre-warm of MapLibre caches, Gear DataStore, and core tracking graph.
        scope.launch {
            MapLibreInitializer.prewarm(appContext)
        }

        scope.launch {
            runCatching {
                gearRepository.get().gearItems.collect { gears ->
                    _latestGears.value = gears
                    _hasPrewarmedGears.value = true
                }
            }
        }

        scope.launch {
            runCatching { barometerDataSource.get().isBarometerAvailable }
            runCatching { trackingSessionController.get() }
        }

        // Phase 2: Non-critical background tasks deferred until after Frame 1 commits
        // (with a bounded fallback timeout for headless service/widget/receiver process starts).
        scope.launch {
            withTimeoutOrNull(FIRST_FRAME_FALLBACK_TIMEOUT_MS) {
                firstFrameRendered.await()
            }

            launch {
                runCatching {
                    appUpdateChecker.get().state.collect { _appUpdateState.value = it }
                }
            }
            launch {
                runCatching {
                    appUpdateDownloader.get().state.collect { _appUpdateDownloadState.value = it }
                }
            }
            launch {
                runCatching {
                    groupLocationRepository.get().activeRoomCode.collect {
                        _activeGroupRoomCode.value = it
                    }
                }
            }

            val currentPrefs = _startupSnapshot.value?.preferences
                ?: runCatching { userPreferencesRepository.get().userPreferences.first() }.getOrNull()
            if (currentPrefs == null || currentPrefs.firstInstallVersionCode == 0) {
                runCatching {
                    userPreferencesRepository.get().recordFirstInstallIfUnset(
                        versionCode = BuildConfig.VERSION_CODE,
                        timestampMs = System.currentTimeMillis()
                    )
                }
            }

            runCatching { trackingSessionController.get().detectInterruptedSessionOnStartup() }
            runCatching { osmPisteMatchingService.get().startAutoSync() }
            runCatching { sessionEnrichmentWorkScheduler.get().enqueuePendingSweep() }
            runCatching { autoBackupWorkScheduler.get().syncPeriodicScheduleOnStartup() }
            runCatching { appUpdateChecker.get().checkOnAppLaunch() }
        }
    }

    fun onFirstFrameRendered() {
        firstFrameRendered.complete(Unit)
    }

    fun onAppForegroundedAfterStartup() {
        if (!firstFrameRendered.isCompleted) return
        scope.launch {
            runCatching { appUpdateChecker.get().checkOnAppLaunch() }
        }
    }

    fun dismissUpdateBanner(tagName: String) {
        scope.launch {
            runCatching { appUpdateChecker.get().dismissBannerForVersion(tagName) }
        }
    }

    companion object {
        private const val PREFS_PREWARM_TIMEOUT_MS = 900L
        private const val ONBOARDING_DB_CHECK_TIMEOUT_MS = 700L
        private const val FIRST_FRAME_FALLBACK_TIMEOUT_MS = 2_500L
    }
}
