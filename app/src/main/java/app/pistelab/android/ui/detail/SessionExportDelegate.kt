package app.pistelab.android.ui.detail

import android.graphics.Bitmap
import app.pistelab.android.R
import app.pistelab.android.data.export.GpxPublicSaver
import app.pistelab.android.data.export.GpxShareHelper
import app.pistelab.android.data.export.SkiCardGenerator
import app.pistelab.android.data.export.SkiCardRenderSpec
import app.pistelab.android.data.remote.strava.PublicGpxSaveOutcome
import app.pistelab.android.data.remote.strava.StravaDescriptionFormatter
import app.pistelab.android.data.remote.strava.StravaWebUploadCoordinator
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.domain.export.EncodedGpxPayload
import app.pistelab.android.domain.export.FitGenerator
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.export.GpxGenerator
import app.pistelab.android.domain.export.GpxPayloadTooLargeException
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.i18n.UiText
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Encapsulates GPX 1.1, binary FIT 2.0, and SkiCard export/share flows extracted from
 * [SessionDetailViewModel] to keep the ViewModel focused on presentation state.
 */
class SessionExportDelegate @Inject constructor(
    private val skiSessionRepository: SkiSessionRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val gpxGenerator: GpxGenerator,
    private val gpxShareHelper: GpxShareHelper,
    private val gpxPublicSaver: GpxPublicSaver,
    private val skiCardGenerator: SkiCardGenerator,
    private val stravaDescriptionFormatter: StravaDescriptionFormatter,
    private val stravaWebUploadCoordinator: StravaWebUploadCoordinator,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {
    private val fitGenerator = FitGenerator()

    suspend fun renderSkiCardBitmap(spec: SkiCardRenderSpec): Bitmap =
        skiCardGenerator.renderPreviewBitmap(spec)

    fun shareSkiCard(
        scope: CoroutineScope,
        bitmap: Bitmap,
        spec: SkiCardRenderSpec,
        eventChannel: Channel<SessionDetailEvent>
    ) {
        scope.launch {
            runCatching {
                val chooser = skiCardGenerator.prepareShareIntent(bitmap = bitmap, spec = spec)
                eventChannel.trySend(SessionDetailEvent.LaunchShareChooser(chooser))
            }
        }
    }

    internal fun exportGpx(
        scope: CoroutineScope,
        sessionId: String,
        mode: GpxExportMode,
        localControls: MutableStateFlow<LocalDetailControls>,
        eventChannel: Channel<SessionDetailEvent>
    ) {
        if (localControls.value.isGeneratingGpx || sessionId.isBlank()) return
        scope.launch {
            localControls.update { it.copy(isGeneratingGpx = true, gpxErrorText = null) }
            try {
                val session = skiSessionRepository.getSessionById(sessionId)
                if (session == null) {
                    localControls.update { it.copy(isGeneratingGpx = false) }
                    return@launch
                }
                val points = skiSessionRepository.getTrackPoints(sessionId)
                val segments = skiSessionRepository.getSegmentsForSession(sessionId)
                val prefs = userPreferencesRepository.userPreferences.first()
                val description = stravaDescriptionFormatter.formatDescription(session, prefs)

                val (gpxDoc, encodedPayload) = withContext(defaultDispatcher) {
                    val doc = gpxGenerator.generate(
                        session = session,
                        points = points,
                        segments = segments,
                        mode = mode,
                        trackDescription = description
                    )
                    doc to gpxGenerator.encodePayloadForStrava(doc)
                }

                if (gpxDoc.exportedPointCount == 0) {
                    localControls.update {
                        it.copy(
                            isGeneratingGpx = false,
                            gpxErrorText = UiText.StringResource(R.string.export_error_empty_track)
                        )
                    }
                    return@launch
                }

                val chooserIntent = gpxShareHelper.prepareShareChooserIntent(encodedPayload)
                localControls.update { it.copy(isGeneratingGpx = false) }
                eventChannel.trySend(SessionDetailEvent.LaunchShareChooser(chooserIntent))
            } catch (_: GpxPayloadTooLargeException) {
                localControls.update {
                    it.copy(
                        isGeneratingGpx = false,
                        gpxErrorText = UiText.StringResource(R.string.export_error_payload_too_large)
                    )
                }
            } catch (_: Exception) {
                localControls.update {
                    it.copy(
                        isGeneratingGpx = false,
                        gpxErrorText = UiText.StringResource(R.string.export_error_empty_track)
                    )
                }
            }
        }
    }

    internal fun saveGpxToDownloads(
        scope: CoroutineScope,
        sessionId: String,
        mode: GpxExportMode,
        localControls: MutableStateFlow<LocalDetailControls>,
        eventChannel: Channel<SessionDetailEvent>,
        onPendingSafOperation: (PendingSafGpxOperation) -> Unit
    ) {
        if (localControls.value.isSavingPublicGpx || sessionId.isBlank()) return
        scope.launch {
            localControls.update { it.copy(isSavingPublicGpx = true, gpxErrorText = null) }
            val session = skiSessionRepository.getSessionById(sessionId)
            if (session == null) {
                localControls.update { it.copy(isSavingPublicGpx = false) }
                return@launch
            }
            val points = skiSessionRepository.getTrackPoints(sessionId)
            val segments = skiSessionRepository.getSegmentsForSession(sessionId)
            val prefs = userPreferencesRepository.userPreferences.first()

            when (
                val outcome = stravaWebUploadCoordinator.saveGpxToPublicDownloads(
                    session = session,
                    points = points,
                    segments = segments,
                    mode = mode,
                    preferences = prefs
                )
            ) {
                is PublicGpxSaveOutcome.Saved -> {
                    localControls.update {
                        it.copy(
                            isSavingPublicGpx = false,
                            showExportSheet = false,
                            gpxErrorText = null
                        )
                    }
                    eventChannel.trySend(
                        SessionDetailEvent.ShowSnackbar(
                            UiText.StringResource(
                                resId = R.string.export_downloads_saved_format,
                                args = listOf(outcome.result.displayPath)
                            )
                        )
                    )
                }

                is PublicGpxSaveOutcome.RequiresSafDocument -> {
                    onPendingSafOperation(PendingSafGpxOperation.PublicDownloadOnly(outcome.payload))
                    localControls.update { it.copy(isSavingPublicGpx = false) }
                    eventChannel.trySend(
                        SessionDetailEvent.LaunchSafCreateGpxDocument(outcome.payload.fileName)
                    )
                }

                PublicGpxSaveOutcome.EmptyTrack -> {
                    localControls.update {
                        it.copy(
                            isSavingPublicGpx = false,
                            gpxErrorText = UiText.StringResource(R.string.export_error_empty_track)
                        )
                    }
                }

                PublicGpxSaveOutcome.PayloadTooLarge -> {
                    localControls.update {
                        it.copy(
                            isSavingPublicGpx = false,
                            gpxErrorText = UiText.StringResource(R.string.export_error_payload_too_large)
                        )
                    }
                }

                PublicGpxSaveOutcome.SaveFailed -> {
                    localControls.update {
                        it.copy(
                            isSavingPublicGpx = false,
                            gpxErrorText = UiText.StringResource(R.string.export_downloads_save_failed)
                        )
                    }
                }
            }
        }
    }

    internal fun exportFit(
        scope: CoroutineScope,
        sessionId: String,
        mode: GpxExportMode,
        localControls: MutableStateFlow<LocalDetailControls>,
        eventChannel: Channel<SessionDetailEvent>
    ) {
        if (localControls.value.isGeneratingFit || sessionId.isBlank()) return
        scope.launch {
            localControls.update { it.copy(isGeneratingFit = true, gpxErrorText = null) }
            try {
                val session = skiSessionRepository.getSessionById(sessionId)
                if (session == null) {
                    localControls.update { it.copy(isGeneratingFit = false) }
                    return@launch
                }
                val points = skiSessionRepository.getTrackPoints(sessionId)
                val segments = skiSessionRepository.getSegmentsForSession(sessionId)

                val fitDoc = withContext(defaultDispatcher) {
                    fitGenerator.generate(
                        session = session,
                        points = points,
                        segments = segments,
                        mode = mode
                    )
                }

                if (fitDoc.exportedPointCount == 0) {
                    localControls.update {
                        it.copy(
                            isGeneratingFit = false,
                            gpxErrorText = UiText.StringResource(R.string.export_error_empty_track)
                        )
                    }
                    return@launch
                }

                val payload = EncodedGpxPayload(
                    fileName = fitDoc.fileName,
                    mimeType = "application/vnd.ant.fit",
                    bytes = fitDoc.bytes,
                    isGzipCompressed = false
                )
                val chooserIntent = gpxShareHelper.prepareShareChooserIntent(
                    payload = payload,
                    chooserTitleResId = R.string.export_fit_chooser_title
                )
                localControls.update { it.copy(isGeneratingFit = false) }
                eventChannel.trySend(SessionDetailEvent.LaunchShareChooser(chooserIntent))
            } catch (_: Exception) {
                localControls.update {
                    it.copy(
                        isGeneratingFit = false,
                        gpxErrorText = UiText.StringResource(R.string.export_error_empty_track)
                    )
                }
            }
        }
    }

    internal fun saveFitToDownloads(
        scope: CoroutineScope,
        sessionId: String,
        mode: GpxExportMode,
        localControls: MutableStateFlow<LocalDetailControls>,
        eventChannel: Channel<SessionDetailEvent>,
        onPendingSafOperation: (PendingSafGpxOperation) -> Unit
    ) {
        if (localControls.value.isSavingPublicFit || sessionId.isBlank()) return
        scope.launch {
            localControls.update { it.copy(isSavingPublicFit = true, gpxErrorText = null) }
            try {
                val session = skiSessionRepository.getSessionById(sessionId)
                if (session == null) {
                    localControls.update { it.copy(isSavingPublicFit = false) }
                    return@launch
                }
                val points = skiSessionRepository.getTrackPoints(sessionId)
                val segments = skiSessionRepository.getSegmentsForSession(sessionId)

                val fitDoc = withContext(defaultDispatcher) {
                    fitGenerator.generate(
                        session = session,
                        points = points,
                        segments = segments,
                        mode = mode
                    )
                }

                if (fitDoc.exportedPointCount == 0) {
                    localControls.update {
                        it.copy(
                            isSavingPublicFit = false,
                            gpxErrorText = UiText.StringResource(R.string.export_error_empty_track)
                        )
                    }
                    return@launch
                }

                val payload = EncodedGpxPayload(
                    fileName = fitDoc.fileName,
                    mimeType = "application/vnd.ant.fit",
                    bytes = fitDoc.bytes,
                    isGzipCompressed = false
                )

                if (gpxPublicSaver.requiresSafCreateDocument()) {
                    onPendingSafOperation(PendingSafGpxOperation.PublicDownloadOnly(payload))
                    localControls.update { it.copy(isSavingPublicFit = false) }
                    eventChannel.trySend(
                        SessionDetailEvent.LaunchSafCreateGpxDocument(payload.fileName)
                    )
                    return@launch
                }

                val saved = gpxPublicSaver.saveToPublicDownloads(payload)
                localControls.update {
                    it.copy(
                        isSavingPublicFit = false,
                        showExportSheet = false,
                        gpxErrorText = null
                    )
                }
                eventChannel.trySend(
                    SessionDetailEvent.ShowSnackbar(
                        UiText.StringResource(
                            resId = R.string.export_downloads_saved_format,
                            args = listOf(saved.displayPath)
                        )
                    )
                )
            } catch (_: Exception) {
                localControls.update {
                    it.copy(
                        isSavingPublicFit = false,
                        gpxErrorText = UiText.StringResource(R.string.export_downloads_save_failed)
                    )
                }
            }
        }
    }
}
