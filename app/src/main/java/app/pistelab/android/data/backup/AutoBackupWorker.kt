package app.pistelab.android.data.backup

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.pistelab.android.R
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.backup.AutoBackupConfig
import app.pistelab.android.domain.backup.AutoBackupPolicy
import app.pistelab.android.domain.backup.AutoBackupResult
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AutoBackupWorkerEntryPoint {
    fun autoCloudBackupManager(): AutoCloudBackupManager
}

/**
 * Background `WorkManager` worker for Automatic Cloud Backup.
 *
 * Uses Hilt [EntryPointAccessors] (matching `SessionEnrichmentWorker`) so no `hilt-work`
 * dependency or custom `WorkManager` `Configuration.Provider` is required.
 */
class AutoBackupWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            AutoBackupWorkerEntryPoint::class.java
        )
        val manager = entryPoint.autoCloudBackupManager()
        val isImmediate = inputData.getBoolean(KEY_IMMEDIATE, false)

        val backupResult = manager.runBackupNow(
            onlyIfDue = !isImmediate,
            minIntervalMs = if (isImmediate) 0L else AutoBackupPolicy.DEFAULT_MIN_INTERVAL_MS
        )

        return when (backupResult) {
            is AutoBackupResult.Success,
            is AutoBackupResult.Skipped -> Result.success()

            is AutoBackupResult.Failure -> {
                if (backupResult.isTransient && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    Result.retry()
                } else {
                    Result.success()
                }
            }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        ensureNotificationChannel()
        val notification = NotificationCompat.Builder(applicationContext, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pistelab)
            .setContentTitle(applicationContext.getString(R.string.cloud_backup_notification_title))
            .setContentText(applicationContext.getString(R.string.cloud_backup_notification_running))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification)
    }

    private fun ensureNotificationChannel() {
        val manager = applicationContext.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(NOTIFICATION_CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            applicationContext.getString(R.string.cloud_backup_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val KEY_IMMEDIATE = "immediate"
        private const val MAX_RETRY_ATTEMPTS = 4
        private const val NOTIFICATION_CHANNEL_ID = "pistelab_cloud_backup"
        private const val NOTIFICATION_ID = 4108
    }
}

@Singleton
class AutoBackupWorkScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: AutoCloudBackupRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    /**
     * Marks local ski history / gear / preferences dirty and enqueues a 30-second debounced
     * one-time backup if Automatic Cloud Backup is currently enabled and configured.
     */
    fun markDataDirtyAndSchedule(nowMs: Long = System.currentTimeMillis()) {
        scope.launch {
            runCatching {
                repository.markDataDirty(nowMs)
                val config = repository.getState().config
                if (config.enabled && config.isConfigured) {
                    enqueueDebouncedBackup(config)
                }
            }
        }
    }

    /**
     * Enqueues an immediate expedited cloud backup job via WorkManager.
     */
    fun triggerImmediateBackup() {
        runCatching {
            val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setInputData(
                    Data.Builder()
                        .putBoolean(AutoBackupWorker.KEY_IMMEDIATE, true)
                        .build()
                )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .addTag(TAG_AUTO_BACKUP)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    /**
     * Synchronizes the 24-hour periodic backup schedule with [config] (cancels work if disabled
     * or unconfigured).
     */
    fun syncPeriodicSchedule(config: AutoBackupConfig) {
        runCatching {
            val workManager = WorkManager.getInstance(context)
            if (!config.enabled || !config.isConfigured) {
                workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
                workManager.cancelUniqueWork(UNIQUE_DEBOUNCED_WORK_NAME)
                return
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(
                    if (config.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                )
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(
                AutoBackupPolicy.PERIODIC_INTERVAL_HOURS,
                TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .addTag(TAG_AUTO_BACKUP)
                .build()

            workManager.enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }

    /**
     * Reconciles periodic WorkManager schedule at app startup from persisted configuration.
     */
    fun syncPeriodicScheduleOnStartup() {
        scope.launch {
            runCatching {
                val config = repository.getState().config
                syncPeriodicSchedule(config)
            }
        }
    }

    fun cancelAllScheduledWork() {
        runCatching {
            val workManager = WorkManager.getInstance(context)
            workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
            workManager.cancelUniqueWork(UNIQUE_DEBOUNCED_WORK_NAME)
            workManager.cancelUniqueWork(UNIQUE_IMMEDIATE_WORK_NAME)
        }
    }

    private fun enqueueDebouncedBackup(config: AutoBackupConfig) {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(
                    if (config.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                )
                .build()

            val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
                .setInitialDelay(AutoBackupPolicy.DEFAULT_DEBOUNCE_MS, TimeUnit.MILLISECONDS)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 60, TimeUnit.SECONDS)
                .addTag(TAG_AUTO_BACKUP)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_DEBOUNCED_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    companion object {
        const val TAG_AUTO_BACKUP = "pistelab_auto_cloud_backup"
        private const val UNIQUE_PERIODIC_WORK_NAME = "pistelab_auto_cloud_backup_periodic"
        private const val UNIQUE_DEBOUNCED_WORK_NAME = "pistelab_auto_cloud_backup_debounced"
        private const val UNIQUE_IMMEDIATE_WORK_NAME = "pistelab_auto_cloud_backup_immediate"
    }
}
