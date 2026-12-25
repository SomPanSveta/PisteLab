package app.pistelab.android.data.health

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.health.HealthConnectRecordMapper
import app.pistelab.android.domain.health.HealthExerciseKind
import app.pistelab.android.domain.health.HealthWorkoutPayload
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    UNAVAILABLE
}

data class HealthConnectStatusSnapshot(
    val availability: HealthConnectAvailability = HealthConnectAvailability.UNAVAILABLE,
    val hasWritePermissions: Boolean = false,
    val syncedSessionIds: Set<String> = emptySet()
)

sealed interface HealthConnectSyncResult {
    data class Success(val sessionId: String, val recordsWritten: Int) : HealthConnectSyncResult
    data object Unavailable : HealthConnectSyncResult
    data object MissingPermissions : HealthConnectSyncResult
    data object SessionNotFound : HealthConnectSyncResult
    data class Failure(val reason: String?) : HealthConnectSyncResult
}

/**
 * Coordinates Android Health Connect SDK availability checks, runtime health permissions,
 * idempotent workout writes (`clientRecordId`), and optional post-session auto-sync.
 */
@Singleton
class HealthConnectManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val skiSessionRepository: SkiSessionRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val _status = MutableStateFlow(HealthConnectStatusSnapshot())
    val status: StateFlow<HealthConnectStatusSnapshot> = _status.asStateFlow()

    init {
        scope.launch {
            val availability = checkAvailability()
            val syncedIds = loadSyncedSessionIds()
            _status.update { current ->
                current.copy(
                    availability = availability,
                    syncedSessionIds = current.syncedSessionIds + syncedIds
                )
            }
        }
    }

    fun checkAvailability(): HealthConnectAvailability {
        val sdkStatus = runCatching {
            HealthConnectClient.getSdkStatus(context, PROVIDER_PACKAGE_NAME)
        }.getOrDefault(HealthConnectClient.SDK_UNAVAILABLE)

        return when (sdkStatus) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                HealthConnectAvailability.UPDATE_REQUIRED
            }
            else -> HealthConnectAvailability.UNAVAILABLE
        }
    }

    suspend fun refreshStatus(): HealthConnectStatusSnapshot = withContext(ioDispatcher) {
        val availability = checkAvailability()
        val hasPermissions = if (availability == HealthConnectAvailability.AVAILABLE) {
            hasAllWritePermissionsInternal()
        } else {
            false
        }
        val next = HealthConnectStatusSnapshot(
            availability = availability,
            hasWritePermissions = hasPermissions,
            syncedSessionIds = loadSyncedSessionIds()
        )
        _status.value = next
        next
    }

    suspend fun hasAllWritePermissions(): Boolean = withContext(ioDispatcher) {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) return@withContext false
        hasAllWritePermissionsInternal()
    }

    fun isSessionSynced(sessionId: String): Boolean = sessionId in _status.value.syncedSessionIds

    fun createRequestPermissionsContract(): ActivityResultContract<Set<String>, Set<String>> =
        PermissionController.createRequestPermissionResultContract()

    fun buildInstallOrSettingsIntent(): Intent {
        val availability = checkAvailability()
        if (availability == HealthConnectAvailability.AVAILABLE) {
            val settingsIntent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
            if (settingsIntent.resolveActivity(context.packageManager) != null) {
                return settingsIntent
            }
        }

        val playStoreIntent = Intent(
            Intent.ACTION_VIEW,
            "market://details?id=$PROVIDER_PACKAGE_NAME&url=healthconnect%3A%2F%2Fonboarding".toUri()
        ).apply {
            setPackage("com.android.vending")
            putExtra("overlay", true)
            putExtra("callerId", context.packageName)
        }
        if (playStoreIntent.resolveActivity(context.packageManager) != null) {
            return playStoreIntent
        }

        return Intent(
            Intent.ACTION_VIEW,
            "https://play.google.com/store/apps/details?id=$PROVIDER_PACKAGE_NAME".toUri()
        )
    }

    suspend fun syncSession(sessionId: String): HealthConnectSyncResult = withContext(ioDispatcher) {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) {
            refreshStatus()
            return@withContext HealthConnectSyncResult.Unavailable
        }

        if (!hasAllWritePermissionsInternal()) {
            refreshStatus()
            return@withContext HealthConnectSyncResult.MissingPermissions
        }

        val session = skiSessionRepository.getSessionById(sessionId)
            ?: return@withContext HealthConnectSyncResult.SessionNotFound
        val trackPoints = skiSessionRepository.getTrackPoints(sessionId)
        val payload = HealthConnectRecordMapper.map(
            session = session,
            trackPoints = trackPoints
        )

        val records = buildHealthConnectRecords(payload)
        val outcome = runCatching {
            val client = HealthConnectClient.getOrCreate(context)
            client.insertRecords(records)
        }

        outcome.fold(
            onSuccess = {
                markSessionSynced(sessionId)
                HealthConnectSyncResult.Success(
                    sessionId = sessionId,
                    recordsWritten = records.size
                )
            },
            onFailure = { error ->
                HealthConnectSyncResult.Failure(error.message)
            }
        )
    }

    suspend fun autoSyncSessionIfEnabled(sessionId: String) {
        val autoSync = runCatching {
            userPreferencesRepository.userPreferences.first().healthConnectAutoSync
        }.getOrDefault(false)
        if (!autoSync) return
        runCatching {
            syncSession(sessionId)
        }
    }

    private suspend fun hasAllWritePermissionsInternal(): Boolean {
        return runCatching {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            granted.containsAll(REQUIRED_WRITE_PERMISSIONS)
        }.getOrDefault(false)
    }

    private fun buildHealthConnectRecords(payload: HealthWorkoutPayload): List<Record> {
        val zoneId = ZoneId.systemDefault()
        val startInstant = Instant.ofEpochMilli(payload.startTimeEpochMs)
        val endInstant = Instant.ofEpochMilli(payload.endTimeEpochMs)
        val startOffset = zoneId.rules.getOffset(startInstant)
        val endOffset = zoneId.rules.getOffset(endInstant)

        val device = Device(
            manufacturer = Build.MANUFACTURER?.takeIf { it.isNotBlank() },
            model = Build.MODEL?.takeIf { it.isNotBlank() },
            type = Device.TYPE_PHONE
        )

        val exerciseType = exerciseTypeFor(payload.exerciseKind)

        val records = ArrayList<Record>(5)
        records.add(
            ExerciseSessionRecord(
                startTime = startInstant,
                startZoneOffset = startOffset,
                endTime = endInstant,
                endZoneOffset = endOffset,
                metadata = buildActivelyRecordedMetadata(
                    device = device,
                    clientRecordId = payload.clientRecordId
                ),
                exerciseType = exerciseType,
                title = payload.title,
                notes = payload.notes
            )
        )

        if (payload.cleanSkiDistanceMeters > 0.0) {
            records.add(
                DistanceRecord(
                    startTime = startInstant,
                    startZoneOffset = startOffset,
                    endTime = endInstant,
                    endZoneOffset = endOffset,
                    distance = Length.meters(payload.cleanSkiDistanceMeters),
                    metadata = buildActivelyRecordedMetadata(
                        device = device,
                        clientRecordId = payload.distanceClientRecordId
                    )
                )
            )
        }

        if (payload.estimatedTotalCaloriesKcal > 0.0) {
            records.add(
                TotalCaloriesBurnedRecord(
                    startTime = startInstant,
                    startZoneOffset = startOffset,
                    endTime = endInstant,
                    endZoneOffset = endOffset,
                    energy = Energy.kilocalories(payload.estimatedTotalCaloriesKcal),
                    metadata = buildActivelyRecordedMetadata(
                        device = device,
                        clientRecordId = payload.caloriesClientRecordId
                    )
                )
            )
        }

        if (payload.elevationGainedMeters > 0.0) {
            records.add(
                ElevationGainedRecord(
                    startTime = startInstant,
                    startZoneOffset = startOffset,
                    endTime = endInstant,
                    endZoneOffset = endOffset,
                    elevation = Length.meters(payload.elevationGainedMeters),
                    metadata = buildActivelyRecordedMetadata(
                        device = device,
                        clientRecordId = payload.elevationClientRecordId
                    )
                )
            )
        }

        if (payload.heartRateSamples.isNotEmpty()) {
            records.add(
                HeartRateRecord(
                    startTime = startInstant,
                    startZoneOffset = startOffset,
                    endTime = endInstant,
                    endZoneOffset = endOffset,
                    samples = payload.heartRateSamples.map { sample ->
                        HeartRateRecord.Sample(
                            time = Instant.ofEpochMilli(sample.timestampEpochMs),
                            beatsPerMinute = sample.bpm.toLong()
                        )
                    },
                    metadata = buildActivelyRecordedMetadata(
                        device = device,
                        clientRecordId = payload.heartRateClientRecordId
                    )
                )
            )
        }

        return records
    }

    private fun buildActivelyRecordedMetadata(
        device: Device,
        clientRecordId: String
    ): Metadata = Metadata.activelyRecorded(
        device = device,
        clientRecordId = clientRecordId
    )

    private fun loadSyncedSessionIds(): Set<String> {
        return prefs.getStringSet(KEY_SYNCED_SESSION_IDS, emptySet())
            ?.toSet()
            .orEmpty()
    }

    private fun markSessionSynced(sessionId: String) {
        val updated = loadSyncedSessionIds() + sessionId
        prefs.edit {
            putStringSet(KEY_SYNCED_SESSION_IDS, updated)
        }
        _status.update { current ->
            current.copy(
                availability = HealthConnectAvailability.AVAILABLE,
                hasWritePermissions = true,
                syncedSessionIds = updated
            )
        }
    }

    companion object {
        const val PROVIDER_PACKAGE_NAME: String = "com.google.android.apps.healthdata"
        private const val PREFS_NAME: String = "pistelab_health_connect_prefs"
        private const val KEY_SYNCED_SESSION_IDS: String = "synced_session_ids"

        val REQUIRED_WRITE_PERMISSIONS: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
            setOf(
                HealthPermission.getWritePermission(ExerciseSessionRecord::class),
                HealthPermission.getWritePermission(DistanceRecord::class),
                HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class),
                HealthPermission.getWritePermission(ElevationGainedRecord::class),
                HealthPermission.getWritePermission(HeartRateRecord::class)
            )
        }

        fun exerciseTypeFor(kind: HealthExerciseKind): Int = when (kind) {
            HealthExerciseKind.ALPINE_SKIING,
            HealthExerciseKind.TELEMARK_SKIING,
            HealthExerciseKind.SKI_TOURING,
            HealthExerciseKind.CROSS_COUNTRY_SKIING -> ExerciseSessionRecord.EXERCISE_TYPE_SKIING
            HealthExerciseKind.SNOWBOARDING -> ExerciseSessionRecord.EXERCISE_TYPE_SNOWBOARDING
            HealthExerciseKind.SNOWSHOEING -> ExerciseSessionRecord.EXERCISE_TYPE_SNOWSHOEING
        }
    }
}
