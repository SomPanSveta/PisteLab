package app.pistelab.android

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.pistelab.android.data.remote.strava.StravaAuthManager
import app.pistelab.android.data.remote.update.AppUpdateDownloader
import app.pistelab.android.data.remote.update.AppUpdateInstaller
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.data.sensor.TrackingNotificationHelper
import app.pistelab.android.data.sensor.TrackingSessionController
import app.pistelab.android.di.ResolvedStartupSnapshot
import app.pistelab.android.di.StartupPrewarmer
import app.pistelab.android.domain.engine.GroupRoomCrypto
import app.pistelab.android.ui.navigation.PisteLabAppScaffold
import app.pistelab.android.ui.theme.DarkPalette
import app.pistelab.android.ui.theme.LightPalette
import app.pistelab.android.ui.theme.PisteLabTheme
import app.pistelab.android.ui.theme.rememberIsDarkTheme
import app.pistelab.android.ui.tracking.GloveHapticsHelper
import dagger.Lazy as DaggerLazy
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var startupPrewarmer: StartupPrewarmer

    @Inject
    lateinit var stravaAuthManager: DaggerLazy<StravaAuthManager>

    @Inject
    lateinit var trackingSessionController: DaggerLazy<TrackingSessionController>

    @Inject
    lateinit var appUpdateDownloader: DaggerLazy<AppUpdateDownloader>

    @Inject
    lateinit var appUpdateInstaller: DaggerLazy<AppUpdateInstaller>

    private val openSosChannel = Channel<Unit>(capacity = Channel.BUFFERED)
    private val openSosEvents = openSosChannel.receiveAsFlow()

    private val openGroupRoomChannel = Channel<String>(capacity = Channel.BUFFERED)
    private val openGroupRoomEvents = openGroupRoomChannel.receiveAsFlow()

    @Volatile
    private var isInitialStateReady: Boolean = false
    private val splashTimedOutFlow = MutableStateFlow(false)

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
        startupPrewarmer.onApplicationCreated()
        handleIncomingIntent(intent)

        volumeKeysPauseResumeEnabled = startupPrewarmer.latestPreferences.value.volumeKeysPauseResume
        if (startupPrewarmer.startupSnapshot.value != null) {
            isInitialStateReady = true
        } else {
            lifecycleScope.launch {
                try {
                    val resolved = withTimeoutOrNull(INITIAL_LOAD_TIMEOUT_MS) {
                        startupPrewarmer.startupSnapshot.filterNotNull().first()
                    }
                    if (resolved == null) {
                        splashTimedOutFlow.value = true
                    }
                } finally {
                    isInitialStateReady = true
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                startupPrewarmer.latestPreferences.collect { prefs ->
                    volumeKeysPauseResumeEnabled = prefs.volumeKeysPauseResume
                }
            }
        }

        setContent {
            val prewarmedSnapshot by startupPrewarmer.startupSnapshot.collectAsStateWithLifecycle()
            val splashTimedOut by splashTimedOutFlow.collectAsStateWithLifecycle()
            val prefs by startupPrewarmer.latestPreferences.collectAsStateWithLifecycle()
            val appUpdateState by startupPrewarmer.appUpdateState.collectAsStateWithLifecycle()
            val appUpdateDownloadState by startupPrewarmer.appUpdateDownloadState.collectAsStateWithLifecycle()
            val activeGroupRoomCode by startupPrewarmer.activeGroupRoomCode.collectAsStateWithLifecycle()

            val effectiveSnapshot = prewarmedSnapshot ?: if (splashTimedOut) {
                ResolvedStartupSnapshot(
                    preferences = prefs,
                    showOnboardingInitially = false
                )
            } else {
                null
            }

            val darkTheme = rememberIsDarkTheme(prefs.themeMode)
            var lastAppliedDarkBarStyle by remember { mutableStateOf<Boolean?>(true) }
            DisposableEffect(darkTheme) {
                if (lastAppliedDarkBarStyle != darkTheme) {
                    val barStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.BLACK)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                    lastAppliedDarkBarStyle = darkTheme
                }
                val palette = if (darkTheme) DarkPalette else LightPalette
                window.setBackgroundDrawable(palette.background.toArgb().toDrawable())
                onDispose { }
            }

            if (effectiveSnapshot != null) {
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    startupPrewarmer.onFirstFrameRendered()
                }
                PisteLabTheme(
                    displayFontScale = prefs.displayFontScale,
                    themeMode = prefs.themeMode
                ) {
                    PisteLabAppScaffold(
                        showOnboardingInitially = effectiveSnapshot.showOnboardingInitially,
                        isInActiveGroup = activeGroupRoomCode != null,
                        openSosEvents = openSosEvents,
                        openGroupRoomEvents = openGroupRoomEvents,
                        appUpdateState = appUpdateState,
                        appUpdateDownloadState = appUpdateDownloadState,
                        appUpdateInstaller = if (appUpdateState.shouldShowInAppBanner) {
                            appUpdateInstaller.get()
                        } else {
                            null
                        },
                        onStartUpdateDownload = { update ->
                            appUpdateDownloader.get().startDownload(update)
                        },
                        onCancelUpdateDownload = {
                            appUpdateDownloader.get().cancelDownload()
                        },
                        onDismissUpdateBanner = startupPrewarmer::dismissUpdateBanner
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        startupPrewarmer.onAppForegroundedAfterStartup()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (volumeKeysPauseResumeEnabled &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            (event?.repeatCount ?: 0) == 0
        ) {
            val controller = trackingSessionController.get()
            val status = controller.snapshot.value.status
            val isActiveSession = status == RecordingLifecycleStatus.RECORDING ||
                status == RecordingLifecycleStatus.PAUSED
            if (isActiveSession) {
                val nowElapsed = SystemClock.elapsedRealtime()
                if (lastVolumeKeyCode == keyCode &&
                    nowElapsed - lastVolumeKeyDownElapsedMs in 40L..DOUBLE_VOLUME_PRESS_WINDOW_MS
                ) {
                    lastVolumeKeyDownElapsedMs = 0L
                    lastVolumeKeyCode = 0
                    if (controller.togglePauseResume()) {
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
        if (isStravaCallbackUriFast(uri)) {
            // Clear consumed single-use OAuth redirect URI so screen rotation never replays it.
            intent.data = null
            if (uri != null) {
                stravaAuthManager.get().onOAuthRedirectUri(uri)
            }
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

    private fun isStravaCallbackUriFast(uri: Uri?): Boolean {
        if (uri == null) return false
        return uri.scheme.equals(StravaAuthManager.CALLBACK_SCHEME, ignoreCase = true) &&
            uri.host.equals(StravaAuthManager.CALLBACK_HOST, ignoreCase = true) &&
            uri.path == StravaAuthManager.CALLBACK_PATH
    }

    companion object {
        private const val DOUBLE_VOLUME_PRESS_WINDOW_MS = 450L
        private const val INITIAL_LOAD_TIMEOUT_MS = 750L
    }
}
