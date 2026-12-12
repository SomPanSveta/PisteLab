package app.pistelab.android.data.remote

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SessionEnrichmentWorkerEntryPoint {
    fun sessionEnrichmentCoordinator(): SessionEnrichmentCoordinator
}

/**
 * Persistent `WorkManager` worker constrained to [NetworkType.CONNECTED] that survives app/process
 * termination and automatically enriches offline-saved ski sessions (weather, Terrarium DEM,
 * temperature-compensated barometric re-fusion, and OSM piste matching) as soon as connectivity
 * returns.
 */
class SessionEnrichmentWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            SessionEnrichmentWorkerEntryPoint::class.java
        )
        val coordinator = entryPoint.sessionEnrichmentCoordinator()

        val explicitSessionId = inputData.getString(KEY_SESSION_ID)?.takeIf { it.isNotBlank() }
        if (explicitSessionId != null) {
            val completed = runCatching { coordinator.enrichSession(explicitSessionId) }
                .getOrDefault(false)
            return if (completed || runAttemptCount >= MAX_RETRY_ATTEMPTS) {
                Result.success()
            } else {
                Result.retry()
            }
        }

        // Sweep mode: heal recent offline sessions needing enrichment
        val pendingIds = runCatching { coordinator.findSessionsNeedingEnrichment() }
            .getOrDefault(emptyList())
        var anyTransientFailure = false
        for (sessionId in pendingIds) {
            val ok = runCatching { coordinator.enrichSession(sessionId) }.getOrDefault(false)
            if (!ok) anyTransientFailure = true
        }
        return if (!anyTransientFailure || runAttemptCount >= MAX_RETRY_ATTEMPTS) {
            Result.success()
        } else {
            Result.retry()
        }
    }

    companion object {
        const val KEY_SESSION_ID = "session_id"
        private const val MAX_RETRY_ATTEMPTS = 4
    }
}

@Singleton
class SessionEnrichmentWorkScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context
) {

    private val connectedConstraints: Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun enqueueForSession(sessionId: String) {
        if (sessionId.isBlank()) return
        runCatching {
            val request = OneTimeWorkRequestBuilder<SessionEnrichmentWorker>()
                .setConstraints(connectedConstraints)
                .setInputData(
                    Data.Builder()
                        .putString(SessionEnrichmentWorker.KEY_SESSION_ID, sessionId)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .addTag(TAG_ENRICHMENT)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                "enrich_session_$sessionId",
                ExistingWorkPolicy.KEEP,
                request
            )
        }
    }

    fun enqueuePendingSweep() {
        runCatching {
            val request = OneTimeWorkRequestBuilder<SessionEnrichmentWorker>()
                .setConstraints(connectedConstraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 60, TimeUnit.SECONDS)
                .addTag(TAG_ENRICHMENT)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_SWEEP_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request
            )
        }
    }

    companion object {
        private const val TAG_ENRICHMENT = "pistelab_session_enrichment"
        private const val UNIQUE_SWEEP_WORK_NAME = "pistelab_enrich_pending_sweep"
    }
}
