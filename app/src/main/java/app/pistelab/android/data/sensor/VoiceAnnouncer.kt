package app.pistelab.android.data.sensor

import android.content.Context
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.appcompat.app.AppCompatDelegate
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

sealed interface TtsAvailability {
    data object Initializing : TtsAvailability
    data class Ready(val locale: Locale) : TtsAvailability
    data class MissingVoiceData(val locale: Locale) : TtsAvailability
    data object EngineUnavailable : TtsAvailability
}

/**
 * Dynamic multi-language voice run announcer implementing `docs/I18N_SPEC.md` Section 5:
 * - Synchronizes voice locale with `AppCompatDelegate.getApplicationLocales()`.
 * - Uses full-word spoken templates (`tts_run_summary_metric` / `tts_run_summary_imperial`).
 * - Requests transient audio ducking (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`) so background music is
 *   gently lowered and restored immediately upon utterance completion.
 */
@Singleton
class VoiceAnnouncer @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val userPreferencesRepository: UserPreferencesRepository
) {

    private val audioManager: AudioManager? =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _availability = MutableStateFlow<TtsAvailability>(TtsAvailability.Initializing)
    val availability: StateFlow<TtsAvailability> = _availability.asStateFlow()

    @Volatile
    private var ttsEngine: TextToSpeech? = null

    @Volatile
    private var isEngineInitialized: Boolean = false

    @Volatile
    private var activeFocusRequest: AudioFocusRequest? = null

    init {
        initializeEngineSafely()
    }

    fun refreshLanguageAvailability() {
        val engine = ttsEngine
        if (!isEngineInitialized || engine == null) return
        val targetLocale = resolveActiveAppLocale()
        applyLocaleAndUpdateState(engine, targetLocale)
    }

    suspend fun announceCompletedRun(
        runNumber: Int,
        distanceMeters: Double,
        maxSpeedMps: Float,
        verticalDropMeters: Double
    ) {
        val prefs = userPreferencesRepository.userPreferences.first()
        if (!prefs.ttsEnabled) return

        val engine = ttsEngine
        if (!isEngineInitialized || engine == null) return

        val desiredLocale = resolveActiveAppLocale()
        val spokenLocale = if (applyLocaleAndUpdateState(engine, desiredLocale)) {
            desiredLocale
        } else if (prefs.ttsFallbackToEnglish) {
            val fallbackLocale = Locale.US
            val enResult = runCatching { engine.setLanguage(fallbackLocale) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (enResult == TextToSpeech.LANG_MISSING_DATA ||
                enResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                return
            }
            fallbackLocale
        } else {
            return
        }

        val localizedContext = createLocalizedContext(spokenLocale)
        val spokenUiText = UnitFormatter.buildSpokenRunSummary(
            runNumber = runNumber,
            distanceMeters = distanceMeters,
            maxSpeedMps = maxSpeedMps,
            verticalDropMeters = verticalDropMeters,
            preference = prefs.measurementSystem,
            locale = spokenLocale
        )
        val utteranceText = spokenUiText.asString(localizedContext)
        if (utteranceText.isBlank()) return

        requestTransientDuckingAudioFocus()
        val utteranceId = "pistelab-run-$runNumber-${UUID.randomUUID()}"
        val speakResult = runCatching {
            engine.speak(utteranceText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }.getOrDefault(TextToSpeech.ERROR)

        if (speakResult == TextToSpeech.ERROR) {
            abandonAudioFocus()
        }
    }

    private fun initializeEngineSafely() {
        runCatching {
            ttsEngine = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isEngineInitialized = true
                    ttsEngine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            abandonAudioFocus()
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            abandonAudioFocus()
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            abandonAudioFocus()
                        }

                        override fun onStop(utteranceId: String?, interrupted: Boolean) {
                            abandonAudioFocus()
                        }
                    })
                    refreshLanguageAvailability()
                } else {
                    isEngineInitialized = false
                    _availability.value = TtsAvailability.EngineUnavailable
                }
            }
        }.onFailure {
            isEngineInitialized = false
            _availability.value = TtsAvailability.EngineUnavailable
        }
    }

    private fun applyLocaleAndUpdateState(
        engine: TextToSpeech,
        locale: Locale
    ): Boolean {
        val result = runCatching { engine.setLanguage(locale) }
            .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        return if (result == TextToSpeech.LANG_MISSING_DATA ||
            result == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            _availability.value = TtsAvailability.MissingVoiceData(locale)
            false
        } else {
            _availability.value = TtsAvailability.Ready(locale)
            true
        }
    }

    private fun resolveActiveAppLocale(): Locale {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        val rawLocale = if (!appLocales.isEmpty) {
            appLocales[0] ?: Locale.getDefault()
        } else {
            Locale.getDefault()
        }
        return normalizeAppResourceLocale(rawLocale)
    }

    private fun normalizeAppResourceLocale(locale: Locale): Locale {
        if (locale.language.equals("zh", ignoreCase = true) &&
            locale.country.isEmpty() &&
            !locale.script.equals("Hant", ignoreCase = true)
        ) {
            return Locale.SIMPLIFIED_CHINESE
        }
        return locale
    }

    private fun createLocalizedContext(locale: Locale): Context {
        val config = Configuration(appContext.resources.configuration)
        config.setLocale(locale)
        return appContext.createConfigurationContext(config)
    }

    private fun requestTransientDuckingAudioFocus() {
        val manager = audioManager ?: return
        abandonAudioFocus()

        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener { /* Transient ducking only */ }
            .build()

        val granted = runCatching { manager.requestAudioFocus(request) }
            .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        if (granted == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            activeFocusRequest = request
        }
    }

    private fun abandonAudioFocus() {
        val request = activeFocusRequest ?: return
        activeFocusRequest = null
        runCatching { audioManager?.abandonAudioFocusRequest(request) }
    }
}
