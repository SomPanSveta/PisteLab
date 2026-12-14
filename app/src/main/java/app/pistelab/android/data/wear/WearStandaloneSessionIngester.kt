package app.pistelab.android.data.wear

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import app.pistelab.android.MainActivity
import app.pistelab.android.R
import app.pistelab.android.data.backup.AutoBackupWorkScheduler
import app.pistelab.android.data.health.HealthConnectManager
import app.pistelab.android.data.map.TerrariumDemElevationSampler
import app.pistelab.android.data.remote.SessionEnrichmentWorkScheduler
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.GeoidModel
import app.pistelab.android.domain.engine.TrimProcessor
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.GearRepository
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.domain.wear.WearStandaloneAck
import app.pistelab.android.domain.wear.WearStandaloneSessionCodec
import app.pistelab.android.domain.wear.WearSyncCodec
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.widget.PisteLabWidgetProvider
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Outcome of ingesting a standalone Wear OS watch ski session on the phone.
 */
enum class WatchStandaloneIngestOutcome {
    IMPORTED,
    DUPLICATE,
    FAILED
}

/**
 * Ingests standalone watch GPS ski sessions transferred over Wearable Data Layer
 * (`/pistelab/standalone_session/<sessionId>`), runs PisteLab's full Physics v2 pipeline
 * (`GeoidModel` + optional AWS Terrarium DEM anchoring + `TrimProcessor`), saves atomically to
 * Room, schedules OSM/weather enrichment & Health Connect auto-sync, refreshes the widget, posts a
 * localized notification, cleans up the DataItem, and returns `/pistelab/standalone_ack` to the
 * watch.
 *
 * All ingestion executes asynchronously on a singleton IO scope so [WearPhoneListenerService]
 * callbacks never block.
 */
@Singleton
class WearStandaloneSessionIngester @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val skiSessionRepository: SkiSessionRepository,
    private val gearRepository: GearRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val terrariumDemSampler: TerrariumDemElevationSampler,
    private val sessionEnrichmentWorkScheduler: SessionEnrichmentWorkScheduler,
    private val healthConnectManager: HealthConnectManager,
    private val wearDataLayerBridge: WearDataLayerBridge,
    private val autoBackupWorkScheduler: AutoBackupWorkScheduler,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {

    private val ingestScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val inFlightMutex = Mutex()
    private val inFlightSessionIds = HashSet<String>()

    /**
     * Enqueues raw GZIP session bytes received from the watch onto the singleton IO scope.
     */
    fun enqueueIncomingSession(
        sessionId: String,
        gzipBytes: ByteArray,
        sourceNodeId: String?,
        dataItemUri: Uri? = null
    ) {
        ingestScope.launch {
            ingestSession(
                sessionId = sessionId,
                gzipBytes = gzipBytes,
                sourceNodeId = sourceNodeId,
                dataItemUri = dataItemUri
            )
        }
    }

    /**
     * Streams a Wearable [DataClient.GetFdForAssetResponse] on the singleton IO scope, releases
     * the file descriptor deterministically, and ingests the resulting GZIP payload.
     */
    fun enqueueIncomingAssetResponse(
        sessionId: String,
        fdResponse: DataClient.GetFdForAssetResponse,
        sourceNodeId: String?,
        dataItemUri: Uri? = null
    ) {
        ingestScope.launch {
            val bytes = try {
                fdResponse.inputStream.use { stream ->
                    readBoundedBytes(stream, MAX_COMPRESSED_ASSET_BYTES)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            } finally {
                runCatching { fdResponse.release() }
            }

            if (bytes == null || bytes.isEmpty()) {
                sendAckSafely(
                    sessionId = sessionId,
                    status = WearStandaloneAck.STATUS_FAILED,
                    sourceNodeId = sourceNodeId
                )
                return@launch
            }

            ingestSession(
                sessionId = sessionId,
                gzipBytes = bytes,
                sourceNodeId = sourceNodeId,
                dataItemUri = dataItemUri
            )
        }
    }

    /**
     * Manually scans the Wearable Data Layer for any pending `/pistelab/standalone_session/<id>`
     * DataItems and ingests them on demand (triggered from Settings -> "Check watch sync").
     *
     * @return Count of newly imported sessions.
     */
    suspend fun checkPendingWatchSessions(): Int = withContext(ioDispatcher) {
        wearDataLayerBridge.setWatchSyncCheckState(isChecking = true)
        if (!wearDataLayerBridge.isPlayServicesAvailable()) {
            wearDataLayerBridge.setWatchSyncCheckState(
                isChecking = false,
                resultStatus = WatchSyncCheckStatus.UNAVAILABLE
            )
            return@withContext 0
        }

        wearDataLayerBridge.refreshConnectedNodesSuspend()

        data class PendingItem(
            val sessionId: String,
            val asset: Asset,
            val sourceNodeId: String?,
            val uri: Uri
        )

        val pendingItems = runCatching {
            val prefixUri = Uri.Builder()
                .scheme("wear")
                .path(WearSyncCodec.PATH_STANDALONE_SESSION_PREFIX)
                .build()
            val dataClient = Wearable.getDataClient(appContext)
            val buffer = dataClient.getDataItems(prefixUri, DataClient.FILTER_PREFIX).await()
            try {
                val found = ArrayList<PendingItem>()
                for (item in buffer) {
                    val itemUri = item.uri
                    val path = itemUri.path ?: continue
                    if (!path.startsWith(WearSyncCodec.PATH_STANDALONE_SESSION_PREFIX)) continue
                    val dataMap = DataMapItem.fromDataItem(item).dataMap
                    val sid = dataMap.getString(WearSyncCodec.DATA_KEY_SESSION_ID)
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: path.removePrefix(WearSyncCodec.PATH_STANDALONE_SESSION_PREFIX)
                    val asset = dataMap.getAsset(WearSyncCodec.DATA_KEY_TRACK_ASSET) ?: continue
                    val hostNode = itemUri.host?.takeIf { it.isNotBlank() }
                    found.add(PendingItem(sid, asset, hostNode, itemUri))
                }
                found
            } finally {
                buffer.release()
            }
        }.getOrElse {
            wearDataLayerBridge.setWatchSyncCheckState(
                isChecking = false,
                resultStatus = WatchSyncCheckStatus.FAILED
            )
            return@withContext 0
        }

        var importedCount = 0
        var hadFailure = false
        val dataClient = Wearable.getDataClient(appContext)

        for (pending in pendingItems) {
            val gzipBytes = runCatching {
                val fdResponse = dataClient.getFdForAsset(pending.asset).await()
                try {
                    fdResponse.inputStream.use { stream ->
                        readBoundedBytes(stream, MAX_COMPRESSED_ASSET_BYTES)
                    }
                } finally {
                    runCatching { fdResponse.release() }
                }
            }.getOrNull()

            if (gzipBytes == null || gzipBytes.isEmpty()) {
                hadFailure = true
                sendAckSafely(pending.sessionId, WearStandaloneAck.STATUS_FAILED, pending.sourceNodeId)
                continue
            }

            when (
                ingestSession(
                    sessionId = pending.sessionId,
                    gzipBytes = gzipBytes,
                    sourceNodeId = pending.sourceNodeId,
                    dataItemUri = pending.uri
                )
            ) {
                WatchStandaloneIngestOutcome.IMPORTED -> importedCount++
                WatchStandaloneIngestOutcome.DUPLICATE -> Unit
                WatchStandaloneIngestOutcome.FAILED -> hadFailure = true
            }
        }

        val finalStatus = when {
            importedCount > 0 -> WatchSyncCheckStatus.SYNCED_NEW
            hadFailure -> WatchSyncCheckStatus.FAILED
            else -> WatchSyncCheckStatus.UP_TO_DATE
        }
        wearDataLayerBridge.setWatchSyncCheckState(
            isChecking = false,
            resultStatus = finalStatus
        )
        importedCount
    }

    suspend fun ingestSession(
        sessionId: String,
        gzipBytes: ByteArray,
        sourceNodeId: String?,
        dataItemUri: Uri? = null
    ): WatchStandaloneIngestOutcome = withContext(ioDispatcher) {
        val lockKey = sessionId.trim().ifBlank { "unknown" }
        val acquired = inFlightMutex.withLock {
            if (lockKey in inFlightSessionIds) {
                false
            } else {
                inFlightSessionIds.add(lockKey)
                true
            }
        }
        if (!acquired) {
            return@withContext WatchStandaloneIngestOutcome.DUPLICATE
        }

        try {
            ingestSessionInternal(
                fallbackSessionId = sessionId,
                gzipBytes = gzipBytes,
                sourceNodeId = sourceNodeId,
                dataItemUri = dataItemUri
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            sendAckSafely(
                sessionId = sessionId,
                status = WearStandaloneAck.STATUS_FAILED,
                sourceNodeId = sourceNodeId
            )
            WatchStandaloneIngestOutcome.FAILED
        } finally {
            inFlightMutex.withLock {
                inFlightSessionIds.remove(lockKey)
            }
        }
    }

    private suspend fun ingestSessionInternal(
        fallbackSessionId: String,
        gzipBytes: ByteArray,
        sourceNodeId: String?,
        dataItemUri: Uri?
    ): WatchStandaloneIngestOutcome {
        val decoded = withContext(defaultDispatcher) {
            WearStandaloneSessionCodec.decodeFromGzipBytes(gzipBytes)
        }
        if (decoded == null || decoded.points.size < MIN_VALID_POINTS) {
            sendAckSafely(
                sessionId = fallbackSessionId,
                status = WearStandaloneAck.STATUS_FAILED,
                sourceNodeId = sourceNodeId
            )
            return WatchStandaloneIngestOutcome.FAILED
        }

        val effectiveSessionId = decoded.header.sessionId.trim().ifEmpty { fallbackSessionId.trim() }
        val sortedRawPoints = decoded.points.sortedBy { it.timestampEpochMs }
        val candidateStartMs = sortedRawPoints.first().timestampEpochMs

        // Idempotent duplicate check: exact sessionId OR within 60 s of an existing session start.
        val existingById = skiSessionRepository.getSessionById(effectiveSessionId)
        val hasNearbyStart = if (existingById == null) {
            skiSessionRepository.observeAllSessions().first()
                .any { !it.isRecording && abs(it.startTimeEpochMs - candidateStartMs) <= DUPLICATE_START_TOLERANCE_MS }
        } else {
            true
        }

        if (existingById != null || hasNearbyStart) {
            cleanupDataItemSafely(effectiveSessionId, dataItemUri)
            sendAckSafely(
                sessionId = effectiveSessionId,
                status = WearStandaloneAck.STATUS_DUPLICATE,
                sourceNodeId = sourceNodeId
            )
            return WatchStandaloneIngestOutcome.DUPLICATE
        }

        val trackPoints = withContext(defaultDispatcher) {
            sortedRawPoints.map { pt ->
                val mslAltitude = if (decoded.header.isNativeMslAltitude) {
                    pt.altitudeMeters
                } else {
                    GeoidModel.ellipsoidToMslMeters(
                        latDeg = pt.latitude,
                        lonDeg = pt.longitude,
                        wgs84AltitudeMeters = pt.altitudeMeters
                    )
                }
                TrackPoint(
                    sessionId = effectiveSessionId,
                    timestampEpochMs = pt.timestampEpochMs,
                    latitude = pt.latitude,
                    longitude = pt.longitude,
                    gpsAltitudeMeters = mslAltitude,
                    fusedAltitudeMeters = mslAltitude,
                    horizontalAccuracyMeters = pt.horizontalAccuracyMeters,
                    speedMps = pt.speedMps,
                    bearingDeg = pt.bearingDeg,
                    pressureHpa = pt.pressureHpa,
                    verticalSpeedMps = 0f,
                    slopeDeg = 0f,
                    rawState = ActivityState.UNKNOWN,
                    heartRateBpm = pt.heartRateBpm,
                    hasDopplerSpeed = pt.hasSpeed
                )
            }
        }

        val demLookup = runCatching {
            terrariumDemSampler.prepareLookupForPoints(
                points = trackPoints,
                networkTimeoutMs = DEM_LOOKUP_TIMEOUT_MS
            )
        }.getOrNull()

        val defaultGearId = runCatching {
            gearRepository.getGearList().firstOrNull { it.isDefault }?.id
        }.getOrNull()

        val localizedCtx = createLocalizedContext()
        val watchModel = decoded.header.watchModel.trim()
        val sessionTitle = if (watchModel.isNotEmpty()) {
            localizedCtx.getString(R.string.wear_standalone_session_title_with_watch, watchModel)
        } else {
            localizedCtx.getString(R.string.wear_standalone_session_title)
        }

        val processingResult = withContext(defaultDispatcher) {
            val startEpochMs = trackPoints.minOf { it.timestampEpochMs }
            val endEpochMs = maxOf(
                trackPoints.maxOf { it.timestampEpochMs },
                decoded.header.endedAtEpochMs
            )
            val baseSession = SkiSession(
                id = effectiveSessionId,
                title = sessionTitle,
                resortName = null,
                mode = SkiMode.fromDbValue(decoded.header.skiMode),
                startTimeEpochMs = startEpochMs,
                endTimeEpochMs = endEpochMs,
                isRecording = false,
                gearId = defaultGearId
            )
            TrimProcessor().processSession(
                session = baseSession,
                originalPoints = trackPoints,
                recomputeElevationFusion = true,
                demLookup = demLookup
            )
        }

        val finalSession = processingResult.session
        val finalSegments = processingResult.segments
        val classifiedPoints = processingResult.classifiedPoints
        if (classifiedPoints.size < MIN_VALID_POINTS) {
            sendAckSafely(
                sessionId = effectiveSessionId,
                status = WearStandaloneAck.STATUS_FAILED,
                sourceNodeId = sourceNodeId
            )
            return WatchStandaloneIngestOutcome.FAILED
        }

        // Atomic Room persistence
        skiSessionRepository.saveImportedSession(
            session = finalSession,
            points = classifiedPoints,
            segments = finalSegments
        )

        // Post-import background enrichment, Health Connect auto-sync & home-screen widget update
        runCatching { sessionEnrichmentWorkScheduler.enqueueForSession(finalSession.id) }
        runCatching { autoBackupWorkScheduler.markDataDirtyAndSchedule() }
        runCatching { healthConnectManager.autoSyncSessionIfEnabled(finalSession.id) }
        PisteLabWidgetProvider.requestUpdate(appContext)

        // Update phone Settings sync telemetry
        wearDataLayerBridge.onStandaloneWatchSessionSynced(
            sessionId = finalSession.id,
            title = finalSession.title,
            syncedAtEpochMs = System.currentTimeMillis(),
            runsCount = finalSession.runCount,
            verticalDropMeters = finalSession.totalDescentMeters
        )

        // Post localized "Watch ski day synced" notification
        postSyncedNotification(finalSession)

        // Clean up DataItem and send ACK back to the watch
        cleanupDataItemSafely(effectiveSessionId, dataItemUri)
        sendAckSafely(
            sessionId = effectiveSessionId,
            status = WearStandaloneAck.STATUS_IMPORTED,
            sourceNodeId = sourceNodeId
        )

        return WatchStandaloneIngestOutcome.IMPORTED
    }

    private suspend fun cleanupDataItemSafely(sessionId: String, dataItemUri: Uri?) {
        if (!wearDataLayerBridge.isPlayServicesAvailable()) return
        val dataClient = Wearable.getDataClient(appContext)
        runCatching {
            val targetUri = dataItemUri ?: Uri.Builder()
                .scheme("wear")
                .path(WearSyncCodec.standaloneSessionPath(sessionId))
                .build()
            dataClient.deleteDataItems(targetUri).await()
        }
    }

    private suspend fun sendAckSafely(
        sessionId: String,
        status: String,
        sourceNodeId: String?
    ) {
        if (!wearDataLayerBridge.isPlayServicesAvailable()) return
        val ackJson = WearStandaloneSessionCodec.encodeAck(
            WearStandaloneAck(sessionId = sessionId, status = status)
        ) ?: return
        val payloadBytes = ackJson.toByteArray(StandardCharsets.UTF_8)

        runCatching {
            val messageClient = Wearable.getMessageClient(appContext)
            var deliveredToSource = false
            if (!sourceNodeId.isNullOrBlank()) {
                deliveredToSource = runCatching {
                    messageClient.sendMessage(
                        sourceNodeId,
                        WearSyncCodec.PATH_STANDALONE_ACK,
                        payloadBytes
                    ).await()
                    true
                }.getOrDefault(false)
            }
            if (!deliveredToSource) {
                val nodes = Wearable.getNodeClient(appContext).connectedNodes.await()
                for (node in nodes) {
                    runCatching {
                        messageClient.sendMessage(
                            node.id,
                            WearSyncCodec.PATH_STANDALONE_ACK,
                            payloadBytes
                        ).await()
                    }
                }
            }
        }
    }

    private suspend fun postSyncedNotification(session: SkiSession) {
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (!canPostNotifications()) return

        val locale = resolveActiveLocale()
        val ctx = createLocalizedContext(locale)

        val channel = NotificationChannel(
            CHANNEL_ID,
            ctx.getString(R.string.wear_standalone_notif_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = ctx.getString(R.string.wear_standalone_notif_channel_desc)
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)

        val measurementSystem = runCatching {
            userPreferencesRepository.userPreferences.first().measurementSystem
        }.getOrDefault(MeasurementSystem.SYSTEM_DEFAULT)

        val verticalText = UnitFormatter.formatAltitude(
            meters = session.totalDescentMeters,
            preference = measurementSystem,
            locale = locale
        ).toUiText().asString(ctx)

        val body = if (session.runCount > 0) {
            val runsText = ctx.resources.getQuantityString(
                R.plurals.wear_standalone_runs_count,
                session.runCount,
                session.runCount
            )
            ctx.getString(R.string.wear_standalone_notif_synced_body, runsText, verticalText)
        } else {
            ctx.getString(R.string.wear_standalone_notif_synced_body_no_runs, verticalText)
        }

        val openHistoryIntent = Intent(
            Intent.ACTION_VIEW,
            "pistelab://history".toUri(),
            appContext,
            MainActivity::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            appContext,
            REQUEST_CODE_OPEN_HISTORY,
            openHistoryIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pistelab)
            .setContentTitle(ctx.getString(R.string.wear_standalone_notif_synced_title))
            .setContentText(body)
            .setContentIntent(contentPi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()

        runCatching {
            manager.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return runCatching {
            NotificationManagerCompat.from(appContext).areNotificationsEnabled()
        }.getOrDefault(true)
    }

    private fun resolveActiveLocale(): Locale {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        return if (!appLocales.isEmpty) {
            appLocales[0] ?: Locale.getDefault()
        } else {
            Locale.getDefault()
        }
    }

    private fun createLocalizedContext(locale: Locale = resolveActiveLocale()): Context {
        val config = Configuration(appContext.resources.configuration)
        config.setLocale(locale)
        return appContext.createConfigurationContext(config)
    }

    companion object {
        const val CHANNEL_ID = "pistelab_watch_sync"
        private const val NOTIFICATION_ID = 1042
        private const val REQUEST_CODE_OPEN_HISTORY = 421
        private const val MIN_VALID_POINTS = 2
        private const val DEM_LOOKUP_TIMEOUT_MS = 6_000L
        private const val DUPLICATE_START_TOLERANCE_MS = 60_000L
        private const val MAX_COMPRESSED_ASSET_BYTES = 10 * 1024 * 1024 // 10 MiB compressed guard

        internal fun readBoundedBytes(inputStream: InputStream, maxBytes: Int): ByteArray? {
            val out = ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = inputStream.read(chunk)
                if (read < 0) break
                total += read
                if (total > maxBytes) return null
                out.write(chunk, 0, read)
            }
            return out.toByteArray()
        }
    }
}
