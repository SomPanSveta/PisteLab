package app.pistelab.android.data.remote.strava

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import app.pistelab.android.data.export.GpxPublicSaver
import app.pistelab.android.data.export.SavedGpxResult
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.domain.export.EncodedGpxPayload
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.export.GpxGenerator
import app.pistelab.android.domain.export.GpxPayloadTooLargeException
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.repository.SkiSessionRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

interface StravaClipboardHelper {
    fun copyPlainText(label: String, text: String)
}

@Singleton
class AndroidStravaClipboardHelper @Inject constructor(
    @param:ApplicationContext private val context: Context
) : StravaClipboardHelper {

    override fun copyPlainText(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

sealed interface PublicGpxSaveOutcome {
    data class Saved(val result: SavedGpxResult) : PublicGpxSaveOutcome
    data class RequiresSafDocument(val payload: EncodedGpxPayload) : PublicGpxSaveOutcome
    data object EmptyTrack : PublicGpxSaveOutcome
    data object PayloadTooLarge : PublicGpxSaveOutcome
    data object SaveFailed : PublicGpxSaveOutcome
}

data class PreparedStravaWebUpload(
    val savedGpx: SavedGpxResult,
    val activityTitle: String,
    val copiedDescription: String,
    val skipGuideAndOpenDirectly: Boolean,
    val uploadUrl: String = StravaWebUploadCoordinator.STRAVA_WEB_UPLOAD_URL
)

sealed interface StravaWebUploadPrepOutcome {
    data class Ready(val prepared: PreparedStravaWebUpload) : StravaWebUploadPrepOutcome
    data class RequiresSafDocument(
        val payload: EncodedGpxPayload,
        val activityTitle: String,
        val copiedDescription: String,
        val skipGuideAndOpenDirectly: Boolean
    ) : StravaWebUploadPrepOutcome

    data object EmptyTrack : StravaWebUploadPrepOutcome
    data object PayloadTooLarge : StravaWebUploadPrepOutcome
    data object SaveFailed : StravaWebUploadPrepOutcome
}

/**
 * Coordinates the 100% free assisted Strava Web GPX Upload flow (no Strava API developer subscription
 * or keys required, zero scraping, full Google Sign-In compatibility via Chrome Custom Tabs):
 * 1. Generates Strava-ready GPX 1.1 (`<type>2</type>` / `<type>3</type>`, `<name>`, `<desc>`, 25 MB gzip guard)
 *    named `PisteLab_YYYY-MM-DD_HHmm_runs.gpx` (or `_full.gpx`) and saves it into `Downloads/PisteLab/`.
 * 2. Copies the formatted telemetry summary from [StravaDescriptionFormatter] (honoring active app
 *    locale/units or forced English) directly to the system clipboard.
 * 3. Persists manual upload confirmation using [STRAVA_MANUAL_UPLOAD_ID] (`-1L`) in `SkiSessionEntity.stravaActivityId`
 *    with zero Room database schema changes (`version = 1`).
 */
@Singleton
class StravaWebUploadCoordinator @Inject constructor(
    private val gpxGenerator: GpxGenerator,
    private val publicSaver: GpxPublicSaver,
    private val descriptionFormatter: StravaDescriptionFormatter,
    private val clipboardHelper: StravaClipboardHelper,
    private val skiSessionRepository: SkiSessionRepository,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {

    suspend fun prepareAssistedWebUpload(
        session: SkiSession,
        points: List<TrackPoint>,
        segments: List<SessionSegment>,
        mode: GpxExportMode,
        preferences: UserPreferences,
        zoneId: ZoneId = ZoneId.systemDefault(),
        activeAppLocale: Locale = StravaDescriptionFormatter.resolveActiveAppLocale()
    ): StravaWebUploadPrepOutcome {
        val title = descriptionFormatter.formatActivityTitle(
            session = session,
            preferences = preferences,
            activeAppLocale = activeAppLocale
        )
        val description = descriptionFormatter.formatDescription(
            session = session,
            preferences = preferences,
            activeAppLocale = activeAppLocale
        )

        val encodedPayload = try {
            withContext(defaultDispatcher) {
                val doc = gpxGenerator.generate(
                    session = session,
                    points = points,
                    segments = segments,
                    mode = mode,
                    zoneId = zoneId,
                    trackDescription = description
                )
                if (doc.exportedPointCount == 0) {
                    null
                } else {
                    val publicName = gpxGenerator.buildPublicDownloadsFileName(
                        session = session,
                        mode = mode,
                        zoneId = zoneId
                    )
                    gpxGenerator.encodePayloadForStrava(
                        document = doc,
                        preferredFileName = publicName
                    )
                }
            }
        } catch (_: GpxPayloadTooLargeException) {
            return StravaWebUploadPrepOutcome.PayloadTooLarge
        }

        if (encodedPayload == null) {
            return StravaWebUploadPrepOutcome.EmptyTrack
        }

        if (publicSaver.requiresSafCreateDocument()) {
            clipboardHelper.copyPlainText(CLIPBOARD_LABEL, description)
            return StravaWebUploadPrepOutcome.RequiresSafDocument(
                payload = encodedPayload,
                activityTitle = title,
                copiedDescription = description,
                skipGuideAndOpenDirectly = preferences.stravaWebSkipGuide
            )
        }

        val savedGpx = try {
            publicSaver.saveToPublicDownloads(encodedPayload)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            return StravaWebUploadPrepOutcome.SaveFailed
        }

        clipboardHelper.copyPlainText(CLIPBOARD_LABEL, description)
        return StravaWebUploadPrepOutcome.Ready(
            PreparedStravaWebUpload(
                savedGpx = savedGpx,
                activityTitle = title,
                copiedDescription = description,
                skipGuideAndOpenDirectly = preferences.stravaWebSkipGuide
            )
        )
    }

    suspend fun completeSafWebUpload(
        targetUri: Uri,
        pending: StravaWebUploadPrepOutcome.RequiresSafDocument
    ): StravaWebUploadPrepOutcome {
        return try {
            val savedGpx = publicSaver.saveToSafDocumentUri(targetUri, pending.payload)
            clipboardHelper.copyPlainText(CLIPBOARD_LABEL, pending.copiedDescription)
            StravaWebUploadPrepOutcome.Ready(
                PreparedStravaWebUpload(
                    savedGpx = savedGpx,
                    activityTitle = pending.activityTitle,
                    copiedDescription = pending.copiedDescription,
                    skipGuideAndOpenDirectly = pending.skipGuideAndOpenDirectly
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            StravaWebUploadPrepOutcome.SaveFailed
        }
    }

    suspend fun saveGpxToPublicDownloads(
        session: SkiSession,
        points: List<TrackPoint>,
        segments: List<SessionSegment>,
        mode: GpxExportMode,
        preferences: UserPreferences,
        zoneId: ZoneId = ZoneId.systemDefault(),
        activeAppLocale: Locale = StravaDescriptionFormatter.resolveActiveAppLocale()
    ): PublicGpxSaveOutcome {
        val description = descriptionFormatter.formatDescription(
            session = session,
            preferences = preferences,
            activeAppLocale = activeAppLocale
        )

        val encodedPayload = try {
            withContext(defaultDispatcher) {
                val doc = gpxGenerator.generate(
                    session = session,
                    points = points,
                    segments = segments,
                    mode = mode,
                    zoneId = zoneId,
                    trackDescription = description
                )
                if (doc.exportedPointCount == 0) {
                    null
                } else {
                    val publicName = gpxGenerator.buildPublicDownloadsFileName(
                        session = session,
                        mode = mode,
                        zoneId = zoneId
                    )
                    gpxGenerator.encodePayloadForStrava(
                        document = doc,
                        preferredFileName = publicName
                    )
                }
            }
        } catch (_: GpxPayloadTooLargeException) {
            return PublicGpxSaveOutcome.PayloadTooLarge
        }

        if (encodedPayload == null) {
            return PublicGpxSaveOutcome.EmptyTrack
        }

        if (publicSaver.requiresSafCreateDocument()) {
            return PublicGpxSaveOutcome.RequiresSafDocument(encodedPayload)
        }

        return try {
            val saved = publicSaver.saveToPublicDownloads(encodedPayload)
            PublicGpxSaveOutcome.Saved(saved)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            PublicGpxSaveOutcome.SaveFailed
        }
    }

    suspend fun completeSafDownloadSave(
        targetUri: Uri,
        payload: EncodedGpxPayload
    ): PublicGpxSaveOutcome {
        return try {
            PublicGpxSaveOutcome.Saved(publicSaver.saveToSafDocumentUri(targetUri, payload))
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            PublicGpxSaveOutcome.SaveFailed
        }
    }

    fun recopySummaryToClipboard(summaryText: String) {
        if (summaryText.isNotBlank()) {
            clipboardHelper.copyPlainText(CLIPBOARD_LABEL, summaryText)
        }
    }

    suspend fun markSessionUploadedManually(sessionId: String) {
        if (sessionId.isBlank()) return
        val existing = skiSessionRepository.getSessionById(sessionId)
        // Preserve a direct positive Strava activity ID if one already exists
        if (existing?.hasDirectStravaActivityLink == true) return
        skiSessionRepository.updateStravaActivityId(sessionId, STRAVA_MANUAL_UPLOAD_ID)
    }

    companion object {
        const val STRAVA_MANUAL_UPLOAD_ID: Long = SkiSession.STRAVA_MANUAL_UPLOAD_ID
        const val STRAVA_WEB_UPLOAD_URL = "https://www.strava.com/upload/select"
        const val STRAVA_ATHLETE_TRAINING_URL = "https://www.strava.com/athlete/training"
        const val STRAVA_ACTIVITY_WEB_URL_PREFIX = "https://www.strava.com/activities/"
        private const val CLIPBOARD_LABEL = "PisteLab Strava Summary"

        fun resolveStravaTargetUrl(stravaActivityId: Long?): String? {
            return when {
                stravaActivityId == null -> null
                stravaActivityId > 0L -> "$STRAVA_ACTIVITY_WEB_URL_PREFIX$stravaActivityId"
                stravaActivityId == STRAVA_MANUAL_UPLOAD_ID -> STRAVA_ATHLETE_TRAINING_URL
                else -> null
            }
        }
    }
}
