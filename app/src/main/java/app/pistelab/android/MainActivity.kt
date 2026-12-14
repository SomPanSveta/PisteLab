package app.pistelab.android

import android.content.Intent
import android.graphics.Color
import androidx.core.graphics.drawable.toDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.pistelab.android.data.remote.group.HttpGroupLocationRepository
import app.pistelab.android.data.remote.strava.StravaAuthManager
import app.pistelab.android.data.remote.update.AppUpdateChecker
import app.pistelab.android.data.remote.update.AppUpdateDownloader
import app.pistelab.android.data.remote.update.AppUpdateInstaller
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.data.sensor.TrackingNotificationHelper
import app.pistelab.android.data.sensor.TrackingSessionController
import app.pistelab.android.domain.engine.GroupRoomCrypto
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.navigation.PisteLabAppScaffold
import app.pistelab.android.ui.theme.DarkPalette
import app.pistelab.android.ui.theme.LightPalette
import app.pistelab.android.ui.theme.PisteLabTheme
import app.pistelab.android.ui.theme.rememberIsDarkTheme
import app.pistelab.android.ui.tracking.GloveHapticsHelper
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var stravaAuthManager: StravaAuthManager

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var skiSessionRepository: SkiSessionRepository

    @Inject
    lateinit var trackingSessionController: TrackingSessionController

    @Inject
    lateinit var appUpdateChecker: AppUpdateChecker

    @Inject
    lateinit var appUpdateDownloader: AppUpdateDownloader

    @Inject
    lateinit var appUpdateInstaller: AppUpdateInstaller

    @Inject
    lateinit var groupLocationRepository: HttpGroupLocationRepository

    private val openSosChannel = Channel<Unit>(capacity = Channel.BUFFERED)
    private val openSosEvents = openSosChannel.receiveAsFlow()

    private val openGroupRoomChannel = Channel<String>(capacity = Channel.BUFFERED)
    private val openGroupRoomEvents = openGroupRoomChannel.receiveAsFlow()

    @Volatile
    private var isInitialStateReady: Boolean = false
    private val startupState = MutableStateFlow(StartupUiState())

    @Volatile
    private var volumeKeysPauseResumeEnabled: Boolean = false
    private var lastVolumeKeyCode: Int = 0
    private var lastVolumeKeyDownElapsedMs: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition { !isInitialStateReady }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK)
        )
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        lifecycleScope.launch {
            try {
                val resolved = withTimeoutOrNull(INITIAL_LOAD_TIMEOUT_MS) {
                    val initialPrefs = userPreferencesRepository.userPreferences.first()
                    val showOnboarding = if (initialPrefs.onboardingCompleted) {
                        false
                    } else {
                        val hasExistingSessions = runCatching {
                            skiSessionRepository.observeAllSessions().first().isNotEmpty()
                        }.getOrDefault(false)
                        if (hasExistingSessions) {
                            userPreferencesRepository.setOnboardingCompleted(true)
                            false
                        } else {
                            // Explicitly persist false so editing units on Step 1 never skips onboarding.
                            userPreferencesRepository.setOnboardingCompleted(false)
                            true
                        }
                    }
                    StartupUiState(
                        isLoaded = true,
                        initialPrefs = initialPrefs,
                        showOnboardingInitially = showOnboarding
                    )
                }
                startupState.value = resolved ?: StartupUiState(
                    isLoaded = true,
                    initialPrefs = UserPreferences(),
                    showOnboardingInitially = false
                )
            } finally {
                isInitialStateReady = true
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                userPreferencesRepository.userPreferences.collect { prefs ->
                    volumeKeysPauseResumeEnabled = prefs.volumeKeysPauseResume
                }
            }
        }

        setContent {
            val startup by startupState.collectAsStateWithLifecycle()
            val prefs by userPreferencesRepository.userPreferences.collectAsStateWithLifecycle(
                initialValue = startup.initialPrefs
            )
            val appUpdateState by appUpdateChecker.state.collectAsStateWithLifecycle()
            val appUpdateDownloadState by appUpdateDownloader.state.collectAsStateWithLifecycle()
            val activeGroupRoomCode by groupLocationRepository.activeRoomCode.collectAsStateWithLifecycle()
            val darkTheme = rememberIsDarkTheme(prefs.themeMode)
            DisposableEffect(darkTheme) {
                val palette = if (darkTheme) DarkPalette else LightPalette
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(Color.BLACK)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                window.setBackgroundDrawable(palette.background.toArgb().toDrawable())
                onDispose { }
            }
            if (startup.isLoaded) {
                PisteLabTheme(
                    displayFontScale = prefs.displayFontScale,
                    themeMode = prefs.themeMode
                ) {
                    PisteLabAppScaffold(
                        showOnboardingInitially = startup.showOnboardingInitially,
                        isInActiveGroup = activeGroupRoomCode != null,
                        openSosEvents = openSosEvents,
                        openGroupRoomEvents = openGroupRoomEvents,
                        appUpdateState = appUpdateState,
                        appUpdateDownloadState = appUpdateDownloadState,
                        appUpdateInstaller = appUpdateInstaller,
                        onStartUpdateDownload = appUpdateDownloader::startDownload,
                        onCancelUpdateDownload = appUpdateDownloader::cancelDownload,
                        onDismissUpdateBanner = appUpdateChecker::dismissBannerForVersion
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        appUpdateChecker.checkOnAppLaunch()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            val status = trackingSessionController.snapshot.value.status
            val isActiveSession = status == RecordingLifecycleStatus.RECORDING ||
                status == RecordingLifecycleStatus.PAUSED
            if (volumeKeysPauseResumeEnabled && isActiveSession && (event?.repeatCount ?: 0) == 0) {
                val nowElapsed = SystemClock.elapsedRealtime()
                if (lastVolumeKeyCode == keyCode &&
                    nowElapsed - lastVolumeKeyDownElapsedMs in 40L..DOUBLE_VOLUME_PRESS_WINDOW_MS
                ) {
                    lastVolumeKeyDownElapsedMs = 0L
                    lastVolumeKeyCode = 0
                    if (trackingSessionController.togglePauseResume()) {
                        GloveHapticsHelper.confirmStrongDoublePulse(this)
                        return true
                    }
                } else {
                    lastVolumeKeyCode = keyCode
                    lastVolumeKeyDownElapsedMs = nowElapsed
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        val uri = intent.data
        if (uri != null && stravaAuthManager.isStravaCallbackUri(uri)) {
            // Clear consumed single-use OAuth redirect URI so screen rotation never replays it.
            intent.data = null
            stravaAuthManager.onOAuthRedirectUri(uri)
            return
        }

        val hasSosExtra = intent.getBooleanExtra(TrackingNotificationHelper.EXTRA_OPEN_SOS, false)
        val isSosDeepLink = uri?.toString()?.startsWith("pistelab://sos") == true
        if (hasSosExtra || isSosDeepLink) {
            // Clear consumed single-use SOS intent extras/URI so configuration changes never re-open SOS.
            if (hasSosExtra) {
                intent.removeExtra(TrackingNotificationHelper.EXTRA_OPEN_SOS)
            }
            if (isSosDeepLink) {
                intent.data = null
            }
            openSosChannel.trySend(Unit)
            return
        }

        val uriString = uri?.toString()
        if (GroupRoomCrypto.isGroupInviteUri(uriString)) {
            val code = GroupRoomCrypto.extractRoomCodeFromInviteUri(uriString).orEmpty()
            intent.data = null
            openGroupRoomChannel.trySend(code)
        }
    }

    private data class StartupUiState(
        val isLoaded: Boolean = false,
        val initialPrefs: UserPreferences = UserPreferences(),
        val showOnboardingInitially: Boolean = false
    )

    companion object {
        private const val DOUBLE_VOLUME_PRESS_WINDOW_MS = 450L
        private const val INITIAL_LOAD_TIMEOUT_MS = 1_500L
    }
}
