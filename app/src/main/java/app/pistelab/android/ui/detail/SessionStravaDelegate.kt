package app.pistelab.android.ui.detail

import android.net.Uri
import app.pistelab.android.R
import app.pistelab.android.data.remote.strava.PreparedStravaWebUpload
import app.pistelab.android.data.remote.strava.PublicGpxSaveOutcome
import app.pistelab.android.data.remote.strava.StravaAuthManager
import app.pistelab.android.data.remote.strava.StravaUploadError
import app.pistelab.android.data.remote.strava.StravaUploadManager
import app.pistelab.android.data.remote.strava.StravaUploadOutcome
import app.pistelab.android.data.remote.strava.StravaUploadProgress
import app.pistelab.android.data.remote.strava.StravaWebUploadCoordinator
import app.pistelab.android.data.remote.strava.StravaWebUploadPrepOutcome
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.i18n.UiText
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Encapsulates Strava OAuth credentials, Direct API upload, and Assisted Web Upload flows
 * extracted from [SessionDetailViewModel].
 */
class SessionStravaDelegate @Inject constructor(
    private val skiSessionRepository: SkiSessionRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val stravaAuthManager: StravaAuthManager,
    private val stravaUploadManager: StravaUploadManager,
    private val stravaWebUploadCoordinator: StravaWebUploadCoordinator
) {
    internal fun startAssistedWebUpload(
        scope: CoroutineScope,
        sessionId: String,
        mode: GpxExportMode,
        localControls: MutableStateFlow<LocalDetailControls>,
        eventChannel: Channel<SessionDetailEvent>,
        onPendingSafOperation: (PendingSafGpxOperation) -> Unit
    ) {
        if (localControls.value.isPreparingWebUpload || sessionId.isBlank()) return
        scope.launch {
            localControls.update {
                it.copy(
                    isPreparingWebUpload = true,
                    gpxErrorText = null,
                    stravaUploadErrorText = null
                )
            }
            val session = skiSessionRepository.getSessionById(sessionId)
            if (session == null) {
                localControls.update { it.copy(isPreparingWebUpload = false) }
                return@launch
            }
            val points = skiSessionRepository.getTrackPoints(sessionId)
            val segments = skiSessionRepository.getSegmentsForSession(sessionId)
            val prefs = userPreferencesRepository.userPreferences.first()

            when (
                val outcome = stravaWebUploadCoordinator.prepareAssistedWebUpload(
                    session = session,
                    points = points,
                    segments = segments,
                    mode = mode,
                    preferences = prefs
                )
            ) {
                is StravaWebUploadPrepOutcome.Ready -> {
                    presentPreparedWebUpload(outcome.prepared, localControls, eventChannel)
                }

                is StravaWebUploadPrepOutcome.RequiresSafDocument -> {
                    onPendingSafOperation(PendingSafGpxOperation.AssistedWebUpload(outcome))
                    localControls.update { it.copy(isPreparingWebUpload = false) }
                    eventChannel.trySend(
                        SessionDetailEvent.LaunchSafCreateGpxDocument(outcome.payload.fileName)
                    )
                }

                StravaWebUploadPrepOutcome.EmptyTrack -> {
                    localControls.update {
                        it.copy(
                            isPreparingWebUpload = false,
                            stravaUploadErrorText = UiText.StringResource(R.string.export_error_empty_track)
                        )
                    }
                }

                StravaWebUploadPrepOutcome.PayloadTooLarge -> {
                    localControls.update {
                        it.copy(
                            isPreparingWebUpload = false,
                            stravaUploadErrorText = UiText.StringResource(R.string.export_error_payload_too_large)
                        )
                    }
                }

                StravaWebUploadPrepOutcome.SaveFailed -> {
                    localControls.update {
                        it.copy(
                            isPreparingWebUpload = false,
                            stravaUploadErrorText = UiText.StringResource(R.string.export_downloads_save_failed)
                        )
                    }
                }
            }
        }
    }

    internal fun handleSafDocumentCreated(
        scope: CoroutineScope,
        uri: Uri,
        op: PendingSafGpxOperation,
        localControls: MutableStateFlow<LocalDetailControls>,
        eventChannel: Channel<SessionDetailEvent>
    ) {
        scope.launch {
            when (op) {
                is PendingSafGpxOperation.AssistedWebUpload -> {
                    when (val res = stravaWebUploadCoordinator.completeSafWebUpload(uri, op.pending)) {
                        is StravaWebUploadPrepOutcome.Ready -> {
                            presentPreparedWebUpload(res.prepared, localControls, eventChannel)
                        }
                        else -> {
                            eventChannel.trySend(
                                SessionDetailEvent.ShowSnackbar(
                                    UiText.StringResource(R.string.export_downloads_save_failed)
                                )
                            )
                        }
                    }
                }

                is PendingSafGpxOperation.PublicDownloadOnly -> {
                    when (val res = stravaWebUploadCoordinator.completeSafDownloadSave(uri, op.payload)) {
                        is PublicGpxSaveOutcome.Saved -> {
                            localControls.update { it.copy(showExportSheet = false) }
                            eventChannel.trySend(
                                SessionDetailEvent.ShowSnackbar(
                                    UiText.StringResource(
                                        resId = R.string.export_downloads_saved_format,
                                        args = listOf(res.result.displayPath)
                                    )
                                )
                            )
                        }
                        else -> {
                            eventChannel.trySend(
                                SessionDetailEvent.ShowSnackbar(
                                    UiText.StringResource(R.string.export_downloads_save_failed)
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun presentPreparedWebUpload(
        prepared: PreparedStravaWebUpload,
        localControls: MutableStateFlow<LocalDetailControls>,
        eventChannel: Channel<SessionDetailEvent>
    ) {
        val initialPhase = if (prepared.skipGuideAndOpenDirectly) {
            StravaWebDialogPhase.AWAITING_CONFIRMATION
        } else {
            StravaWebDialogPhase.PRE_LAUNCH_GUIDE
        }
        localControls.update {
            it.copy(
                isPreparingWebUpload = false,
                showExportSheet = false,
                webUploadDialog = StravaWebUploadDialogUi(
                    phase = initialPhase,
                    savedDisplayPath = prepared.savedGpx.displayPath,
                    copiedDescription = prepared.copiedDescription,
                    uploadUrl = prepared.uploadUrl
                )
            )
        }
        if (prepared.skipGuideAndOpenDirectly) {
            eventChannel.trySend(
                SessionDetailEvent.OpenExternalUrl(
                    url = prepared.uploadUrl,
                    preferCustomTab = true
                )
            )
        }
    }

    fun toggleWebSkipGuide(scope: CoroutineScope, enabled: Boolean) {
        scope.launch { userPreferencesRepository.setStravaWebSkipGuide(enabled) }
    }

    internal fun launchWebUploaderFromDialog(
        localControls: MutableStateFlow<LocalDetailControls>,
        eventChannel: Channel<SessionDetailEvent>
    ) {
        val currentDialog = localControls.value.webUploadDialog ?: return
        localControls.update {
            it.copy(
                webUploadDialog = currentDialog.copy(
                    phase = StravaWebDialogPhase.AWAITING_CONFIRMATION
                )
            )
        }
        eventChannel.trySend(
            SessionDetailEvent.OpenExternalUrl(
                url = currentDialog.uploadUrl,
                preferCustomTab = true
            )
        )
    }

    internal fun recopyWebDescriptionFromDialog(
        localControls: MutableStateFlow<LocalDetailControls>,
        eventChannel: Channel<SessionDetailEvent>
    ) {
        val currentDialog = localControls.value.webUploadDialog ?: return
        stravaWebUploadCoordinator.recopySummaryToClipboard(currentDialog.copiedDescription)
        eventChannel.trySend(
            SessionDetailEvent.ShowSnackbar(
                UiText.StringResource(R.string.export_strava_web_copied_check)
            )
        )
    }

    internal fun confirmManualUploaded(
        scope: CoroutineScope,
        sessionId: String,
        localControls: MutableStateFlow<LocalDetailControls>,
        eventChannel: Channel<SessionDetailEvent>
    ) {
        if (sessionId.isBlank()) return
        localControls.update { it.copy(webUploadDialog = null) }
        scope.launch {
            stravaWebUploadCoordinator.markSessionUploadedManually(sessionId)
            eventChannel.trySend(
                SessionDetailEvent.ShowSnackbar(
                    UiText.StringResource(R.string.export_strava_marked_uploaded_snackbar)
                )
            )
        }
    }

    internal fun connectDirectApiFromSheet(
        scope: CoroutineScope,
        localControls: MutableStateFlow<LocalDetailControls>,
        eventChannel: Channel<SessionDetailEvent>
    ) {
        stravaAuthManager.clearAuthError()
        scope.launch {
            if (stravaAuthManager.hasConfiguredCredentials()) {
                val url = stravaAuthManager.prepareAuthorizationUrl()
                if (!url.isNullOrBlank()) {
                    eventChannel.trySend(
                        SessionDetailEvent.OpenExternalUrl(url = url, preferCustomTab = true)
                    )
                }
            } else {
                localControls.update { it.copy(showStravaCredentialsDialog = true) }
            }
        }
    }

    internal fun saveCredentialsAndConnect(
        scope: CoroutineScope,
        clientId: String,
        clientSecret: String,
        localControls: MutableStateFlow<LocalDetailControls>,
        eventChannel: Channel<SessionDetailEvent>
    ) {
        localControls.update { it.copy(showStravaCredentialsDialog = false) }
        scope.launch {
            stravaAuthManager.saveCustomCredentials(clientId = clientId, clientSecret = clientSecret)
            val url = stravaAuthManager.prepareAuthorizationUrl()
            if (!url.isNullOrBlank()) {
                eventChannel.trySend(
                    SessionDetailEvent.OpenExternalUrl(url = url, preferCustomTab = true)
                )
            }
        }
    }

    internal fun clearCustomCredentials(
        scope: CoroutineScope,
        localControls: MutableStateFlow<LocalDetailControls>
    ) {
        localControls.update { it.copy(showStravaCredentialsDialog = false) }
        scope.launch { stravaAuthManager.clearCustomCredentials() }
    }

    internal fun uploadDirectApi(
        scope: CoroutineScope,
        sessionId: String,
        mode: GpxExportMode,
        localControls: MutableStateFlow<LocalDetailControls>
    ) {
        if (localControls.value.isUploadingToStrava || sessionId.isBlank()) return
        scope.launch {
            localControls.update {
                it.copy(
                    isUploadingToStrava = true,
                    stravaUploadStatusText = UiText.StringResource(
                        R.string.export_strava_progress_generating
                    ),
                    stravaUploadErrorText = null
                )
            }

            val session = skiSessionRepository.getSessionById(sessionId)
            if (session == null) {
                localControls.update {
                    it.copy(isUploadingToStrava = false, stravaUploadStatusText = null)
                }
                return@launch
            }

            val points = skiSessionRepository.getTrackPoints(sessionId)
            val segments = skiSessionRepository.getSegmentsForSession(sessionId)
            val prefs = userPreferencesRepository.userPreferences.first()

            val outcome = stravaUploadManager.uploadSession(
                session = session,
                points = points,
                segments = segments,
                mode = mode,
                preferences = prefs,
                onProgress = { progress ->
                    val statusUi = when (progress) {
                        StravaUploadProgress.GeneratingGpx -> UiText.StringResource(
                            R.string.export_strava_progress_generating
                        )
                        StravaUploadProgress.UploadingGpx -> UiText.StringResource(
                            R.string.export_strava_progress_uploading
                        )
                        is StravaUploadProgress.PollingStatus -> UiText.StringResource(
                            resId = R.string.export_strava_progress_polling,
                            args = listOf(progress.attempt, progress.maxAttempts)
                        )
                    }
                    localControls.update { it.copy(stravaUploadStatusText = statusUi) }
                }
            )

            when (outcome) {
                is StravaUploadOutcome.Success -> {
                    localControls.update {
                        it.copy(
                            isUploadingToStrava = false,
                            stravaUploadStatusText = null,
                            stravaUploadErrorText = null
                        )
                    }
                }

                is StravaUploadOutcome.Failure -> {
                    localControls.update {
                        it.copy(
                            isUploadingToStrava = false,
                            stravaUploadStatusText = null,
                            stravaUploadErrorText = mapStravaUploadError(outcome.error)
                        )
                    }
                }
            }
        }
    }

    fun openOnStrava(
        stravaActivityId: Long?,
        eventChannel: Channel<SessionDetailEvent>
    ) {
        val activityId = stravaActivityId ?: return
        val url = StravaWebUploadCoordinator.resolveStravaTargetUrl(activityId) ?: return
        val useCustomTab = activityId == StravaWebUploadCoordinator.STRAVA_MANUAL_UPLOAD_ID
        eventChannel.trySend(
            SessionDetailEvent.OpenExternalUrl(url = url, preferCustomTab = useCustomTab)
        )
    }

    private fun mapStravaUploadError(error: StravaUploadError): UiText {
        return when (error) {
            StravaUploadError.MissingCredentials -> {
                UiText.StringResource(R.string.settings_strava_missing_keys_note)
            }
            StravaUploadError.Unauthorized -> {
                UiText.StringResource(R.string.export_error_unauthorized)
            }
            StravaUploadError.NetworkOffline -> {
                UiText.StringResource(R.string.export_error_offline)
            }
            StravaUploadError.RateLimited -> {
                UiText.StringResource(R.string.export_error_rate_limited)
            }
            StravaUploadError.EmptyTrack -> {
                UiText.StringResource(R.string.export_error_empty_track)
            }
            is StravaUploadError.DuplicateActivity -> {
                UiText.StringResource(R.string.export_error_duplicate)
            }
            is StravaUploadError.ProcessingTimeout -> {
                UiText.StringResource(R.string.export_error_timeout)
            }
            is StravaUploadError.ProcessingFailed -> {
                val msg = error.serverMessage?.trim()?.takeIf { it.isNotEmpty() }
                if (msg != null) {
                    UiText.StringResource(
                        resId = R.string.export_error_processing_failed_detail,
                        args = listOf(msg)
                    )
                } else {
                    UiText.StringResource(R.string.export_error_processing_failed)
                }
            }
        }
    }
}
