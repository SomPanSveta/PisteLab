package app.pistelab.android.data.remote.strava

import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.export.GpxGenerator
import app.pistelab.android.domain.export.GpxPayloadTooLargeException
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.repository.SkiSessionRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlin.math.pow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

sealed interface StravaUploadError {
    data object MissingCredentials : StravaUploadError
    data object Unauthorized : StravaUploadError
    data object NetworkOffline : StravaUploadError
    data object RateLimited : StravaUploadError
    data object EmptyTrack : StravaUploadError
    data class DuplicateActivity(val existingActivityId: Long? = null) : StravaUploadError
    data class ProcessingFailed(val serverMessage: String? = null) : StravaUploadError
    data class ProcessingTimeout(val uploadId: Long) : StravaUploadError
}

sealed interface StravaUploadProgress {
    data object GeneratingGpx : StravaUploadProgress
    data object UploadingGpx : StravaUploadProgress
    data class PollingStatus(val attempt: Int, val maxAttempts: Int) : StravaUploadProgress
}

sealed interface StravaUploadOutcome {
    data class Success(val activityId: Long) : StravaUploadOutcome
    data class Failure(val error: StravaUploadError) : StravaUploadOutcome
}

/**
 * Generates a GPX 1.1 payload ([GpxExportMode.FULL_DAY] or [GpxExportMode.SKIING_ONLY]), uploads it
 * via multipart `POST /api/v3/uploads` with `sport_type="AlpineSki"` and duplicate-safe
 * `external_id="pistelab_${session.id}"`, polls processing status with exponential backoff up to
 * 10 attempts, and stores the resulting `stravaActivityId` in Room DB.
 */
@Singleton
class StravaUploadManager(
    private val stravaApi: StravaApi,
    private val authManager: StravaAuthManager,
    private val gpxGenerator: GpxGenerator,
    private val descriptionFormatter: StravaDescriptionFormatter,
    private val skiSessionRepository: SkiSessionRepository,
    private val defaultDispatcher: CoroutineDispatcher,
    private val ioDispatcher: CoroutineDispatcher,
    private val backoffDelayMsProvider: (attempt: Int) -> Long
) {

    @Inject
    constructor(
        stravaApi: StravaApi,
        authManager: StravaAuthManager,
        gpxGenerator: GpxGenerator,
        descriptionFormatter: StravaDescriptionFormatter,
        skiSessionRepository: SkiSessionRepository,
        @DefaultDispatcher defaultDispatcher: CoroutineDispatcher,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ) : this(
        stravaApi = stravaApi,
        authManager = authManager,
        gpxGenerator = gpxGenerator,
        descriptionFormatter = descriptionFormatter,
        skiSessionRepository = skiSessionRepository,
        defaultDispatcher = defaultDispatcher,
        ioDispatcher = ioDispatcher,
        backoffDelayMsProvider = ::defaultExponentialBackoffMs
    )

    suspend fun uploadSession(
        session: SkiSession,
        points: List<TrackPoint>,
        segments: List<SessionSegment>,
        mode: GpxExportMode,
        preferences: UserPreferences,
        onProgress: (StravaUploadProgress) -> Unit = {}
    ): StravaUploadOutcome {
        if (!authManager.hasConfiguredCredentials()) {
            return StravaUploadOutcome.Failure(StravaUploadError.MissingCredentials)
        }

        val activityTitle = descriptionFormatter.formatActivityTitle(session, preferences)
        val activityDescription = descriptionFormatter.formatDescription(session, preferences)

        onProgress(StravaUploadProgress.GeneratingGpx)
        val (gpxDocument, encodedPayload) = try {
            withContext(defaultDispatcher) {
                val doc = gpxGenerator.generate(
                    session = session,
                    points = points,
                    segments = segments,
                    mode = mode,
                    trackDescription = activityDescription
                )
                doc to gpxGenerator.encodePayloadForStrava(doc)
            }
        } catch (e: GpxPayloadTooLargeException) {
            return StravaUploadOutcome.Failure(StravaUploadError.ProcessingFailed(e.message))
        }

        if (gpxDocument.exportedPointCount == 0) {
            return StravaUploadOutcome.Failure(StravaUploadError.EmptyTrack)
        }

        val tokenResult = authManager.getValidAccessToken()
        val accessToken = tokenResult.getOrElse { throwable ->
            val mappedError = when ((throwable as? StravaAuthException)?.error) {
                StravaAuthError.MissingCredentials -> StravaUploadError.MissingCredentials
                StravaAuthError.NetworkOffline -> StravaUploadError.NetworkOffline
                else -> StravaUploadError.Unauthorized
            }
            return StravaUploadOutcome.Failure(mappedError)
        }

        val bearerHeader = "Bearer $accessToken"
        val externalId = "$EXTERNAL_ID_PREFIX${session.id}"

        onProgress(StravaUploadProgress.UploadingGpx)

        return withContext(ioDispatcher) {
            try {
                val gpxRequestBody = encodedPayload.bytes
                    .toRequestBody(encodedPayload.mimeType.toMediaType())
                val filePart = MultipartBody.Part.createFormData(
                    "file",
                    encodedPayload.fileName,
                    gpxRequestBody
                )

                val sportType = stravaSportTypeFor(session.mode)
                val dataType = if (encodedPayload.isGzipCompressed) {
                    DATA_TYPE_GPX_GZ
                } else {
                    DATA_TYPE_GPX
                }
                val uploadResponse = stravaApi.uploadActivity(
                    authorization = bearerHeader,
                    file = filePart,
                    dataType = dataType.toPlainTextBody(),
                    sportType = sportType.toPlainTextBody(),
                    name = activityTitle.toPlainTextBody(),
                    description = activityDescription.toPlainTextBody(),
                    externalId = externalId.toPlainTextBody()
                )

                if (!uploadResponse.isSuccessful) {
                    val errorBodyText = runCatching { uploadResponse.errorBody()?.string() }.getOrNull()
                    return@withContext mapFailedHttpResponse(
                        sessionId = session.id,
                        httpCode = uploadResponse.code(),
                        rawErrorMessage = errorBodyText
                    )
                }

                val initialDto = uploadResponse.body()
                    ?: return@withContext StravaUploadOutcome.Failure(
                        StravaUploadError.ProcessingFailed()
                    )

                if (!initialDto.error.isNullOrBlank()) {
                    return@withContext mapStravaServerError(
                        sessionId = session.id,
                        serverError = initialDto.error
                    )
                }

                if (initialDto.activityId != null) {
                    skiSessionRepository.updateStravaActivityId(session.id, initialDto.activityId)
                    return@withContext StravaUploadOutcome.Success(initialDto.activityId)
                }

                val uploadId = initialDto.id
                    ?: return@withContext StravaUploadOutcome.Failure(
                        StravaUploadError.ProcessingFailed()
                    )

                pollUploadUntilReady(
                    sessionId = session.id,
                    bearerHeader = bearerHeader,
                    uploadId = uploadId,
                    onProgress = onProgress
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: IOException) {
                StravaUploadOutcome.Failure(StravaUploadError.NetworkOffline)
            } catch (_: Exception) {
                StravaUploadOutcome.Failure(StravaUploadError.ProcessingFailed())
            }
        }
    }

    private suspend fun pollUploadUntilReady(
        sessionId: String,
        bearerHeader: String,
        uploadId: Long,
        onProgress: (StravaUploadProgress) -> Unit
    ): StravaUploadOutcome {
        for (attempt in 1..MAX_POLL_ATTEMPTS) {
            val waitMs = backoffDelayMsProvider(attempt)
            if (waitMs > 0L) {
                delay(waitMs)
            }
            onProgress(StravaUploadProgress.PollingStatus(attempt, MAX_POLL_ATTEMPTS))

            val pollResponse = stravaApi.getUploadStatus(
                authorization = bearerHeader,
                uploadId = uploadId
            )

            if (!pollResponse.isSuccessful) {
                val errorBodyText = runCatching { pollResponse.errorBody()?.string() }.getOrNull()
                return mapFailedHttpResponse(
                    sessionId = sessionId,
                    httpCode = pollResponse.code(),
                    rawErrorMessage = errorBodyText
                )
            }

            val statusDto = pollResponse.body() ?: continue

            if (!statusDto.error.isNullOrBlank()) {
                return mapStravaServerError(
                    sessionId = sessionId,
                    serverError = statusDto.error
                )
            }

            val readyActivityId = statusDto.activityId
            if (readyActivityId != null) {
                skiSessionRepository.updateStravaActivityId(sessionId, readyActivityId)
                return StravaUploadOutcome.Success(readyActivityId)
            }
        }

        return StravaUploadOutcome.Failure(StravaUploadError.ProcessingTimeout(uploadId))
    }

    private suspend fun mapFailedHttpResponse(
        sessionId: String,
        httpCode: Int,
        rawErrorMessage: String?
    ): StravaUploadOutcome {
        return when {
            httpCode == 401 -> {
                authManager.clearLocalTokens()
                StravaUploadOutcome.Failure(StravaUploadError.Unauthorized)
            }
            httpCode == 403 -> {
                StravaUploadOutcome.Failure(StravaUploadError.Unauthorized)
            }
            httpCode == 429 -> {
                StravaUploadOutcome.Failure(StravaUploadError.RateLimited)
            }
            rawErrorMessage != null && isDuplicateMessage(rawErrorMessage) -> {
                val existingId = extractExistingActivityId(rawErrorMessage)
                if (existingId != null) {
                    skiSessionRepository.updateStravaActivityId(sessionId, existingId)
                }
                StravaUploadOutcome.Failure(StravaUploadError.DuplicateActivity(existingId))
            }
            else -> {
                StravaUploadOutcome.Failure(StravaUploadError.ProcessingFailed(rawErrorMessage))
            }
        }
    }

    private suspend fun mapStravaServerError(
        sessionId: String,
        serverError: String
    ): StravaUploadOutcome {
        if (isDuplicateMessage(serverError)) {
            val existingId = extractExistingActivityId(serverError)
            if (existingId != null) {
                skiSessionRepository.updateStravaActivityId(sessionId, existingId)
            }
            return StravaUploadOutcome.Failure(StravaUploadError.DuplicateActivity(existingId))
        }
        return StravaUploadOutcome.Failure(StravaUploadError.ProcessingFailed(serverError))
    }

    private fun String.toPlainTextBody(): RequestBody =
        toRequestBody(PLAIN_TEXT_MEDIA_TYPE)

    companion object {
        const val DATA_TYPE_GPX = "gpx"
        const val DATA_TYPE_GPX_GZ = "gpx.gz"
        const val SPORT_TYPE_ALPINE_SKI = "AlpineSki"
        const val SPORT_TYPE_SNOWBOARD = "Snowboard"
        const val SPORT_TYPE_BACKCOUNTRY_SKI = "BackcountrySki"
        const val SPORT_TYPE_NORDIC_SKI = "NordicSki"
        const val SPORT_TYPE_SNOWSHOE = "Snowshoe"
        const val EXTERNAL_ID_PREFIX = "pistelab_"
        const val MAX_POLL_ATTEMPTS = 10

        fun stravaSportTypeFor(mode: SkiMode): String = when (mode) {
            SkiMode.ALPINE -> SPORT_TYPE_ALPINE_SKI
            SkiMode.SNOWBOARD -> SPORT_TYPE_SNOWBOARD
            SkiMode.TELEMARK -> SPORT_TYPE_ALPINE_SKI
            SkiMode.SKITOUR -> SPORT_TYPE_BACKCOUNTRY_SKI
            SkiMode.CROSS_COUNTRY -> SPORT_TYPE_NORDIC_SKI
            SkiMode.SNOWSHOE -> SPORT_TYPE_SNOWSHOE
        }

        private val PLAIN_TEXT_MEDIA_TYPE = "text/plain; charset=UTF-8".toMediaType()
        private val DUPLICATE_ACTIVITY_ID_REGEX = Regex(
            pattern = """duplicate of (?:activity |<a [^>]*?/activities/)?(\d+)""",
            option = RegexOption.IGNORE_CASE
        )

        private fun isDuplicateMessage(message: String): Boolean =
            message.contains("duplicate", ignoreCase = true)

        private fun extractExistingActivityId(message: String): Long? =
            DUPLICATE_ACTIVITY_ID_REGEX.find(message)?.groupValues?.getOrNull(1)?.toLongOrNull()

        fun defaultExponentialBackoffMs(attempt: Int): Long {
            val clampedExponent = (attempt - 1).coerceAtLeast(0)
            val scaled = (1_500.0 * 1.5.pow(clampedExponent.toDouble())).toLong()
            return min(scaled, 8_000L)
        }
    }
}
