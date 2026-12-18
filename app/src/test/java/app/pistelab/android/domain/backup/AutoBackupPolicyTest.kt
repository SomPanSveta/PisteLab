package app.pistelab.android.domain.backup

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.pistelab.android.data.backup.AutoCloudBackupRepository
import app.pistelab.android.data.remote.strava.TokenCipher
import app.pistelab.android.domain.export.SeasonBackupArchiveCodec
import app.pistelab.android.domain.export.SeasonBackupManifest
import app.pistelab.android.domain.export.SeasonBackupMapper
import app.pistelab.android.domain.export.SessionBackupPayload
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.GearCategory
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.model.UserPreferences
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class AutoBackupPolicyTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // ── Dirty / Debounce Gating ──────────────────────────────────────────────

    @Test
    fun `isBackupDue returns false when disabled, unconfigured, or already running`() {
        val configured = AutoBackupConfig(
            enabled = true,
            destinationType = CloudBackupDestinationType.SAF_FILE,
            destinationUriOrUrl = "content://com.google.android.apps.docs.storage/document/123",
            destinationDisplayName = "PisteLab_AutoBackup.zip"
        )
        val dirtyStatus = AutoBackupStatus(
            lastBackupEpochMs = null,
            lastMutationEpochMs = 1_000_000L,
            isRunning = false
        )

        assertFalse(
            AutoBackupPolicy.isBackupDue(
                config = configured.copy(enabled = false),
                status = dirtyStatus,
                nowEpochMs = 2_000_000L
            )
        )
        assertFalse(
            AutoBackupPolicy.isBackupDue(
                config = configured.copy(destinationType = CloudBackupDestinationType.NONE),
                status = dirtyStatus,
                nowEpochMs = 2_000_000L
            )
        )
        assertFalse(
            AutoBackupPolicy.isBackupDue(
                config = configured.copy(destinationUriOrUrl = "   "),
                status = dirtyStatus,
                nowEpochMs = 2_000_000L
            )
        )
        assertFalse(
            AutoBackupPolicy.isBackupDue(
                config = configured,
                status = dirtyStatus.copy(isRunning = true),
                nowEpochMs = 2_000_000L
            )
        )
    }

    @Test
    fun `isBackupDue gates cleanly on first backup, clean state, dirty state, and minInterval`() {
        val config = AutoBackupConfig(
            enabled = true,
            destinationType = CloudBackupDestinationType.WEBDAV,
            destinationUriOrUrl = "https://cloud.example.com/dav/PisteLab_AutoBackup.zip",
            destinationDisplayName = "cloud.example.com/dav/PisteLab_AutoBackup.zip"
        )

        // Never backed up yet -> due immediately
        assertTrue(
            AutoBackupPolicy.isBackupDue(
                config = config,
                status = AutoBackupStatus(lastBackupEpochMs = null, lastMutationEpochMs = null),
                nowEpochMs = 10_000L,
                minIntervalMs = 60_000L
            )
        )

        // Backed up at 10_000, no mutations -> not due
        assertFalse(
            AutoBackupPolicy.isBackupDue(
                config = config,
                status = AutoBackupStatus(lastBackupEpochMs = 10_000L, lastMutationEpochMs = null),
                nowEpochMs = 999_000L,
                minIntervalMs = 60_000L
            )
        )

        // Mutation older than or equal to last backup -> not due
        assertFalse(
            AutoBackupPolicy.isBackupDue(
                config = config,
                status = AutoBackupStatus(lastBackupEpochMs = 10_000L, lastMutationEpochMs = 10_000L),
                nowEpochMs = 999_000L,
                minIntervalMs = 60_000L
            )
        )

        // Dirty mutation at 15_000, but minInterval (60_000) not elapsed yet at 69_999 -> throttled
        val dirtyAfterBackup = AutoBackupStatus(
            lastBackupEpochMs = 10_000L,
            lastMutationEpochMs = 15_000L
        )
        assertTrue(dirtyAfterBackup.hasPendingChanges)
        assertFalse(
            AutoBackupPolicy.isBackupDue(
                config = config,
                status = dirtyAfterBackup,
                nowEpochMs = 69_999L,
                minIntervalMs = 60_000L
            )
        )

        // Exact minInterval boundary at 70_000 -> due
        assertTrue(
            AutoBackupPolicy.isBackupDue(
                config = config,
                status = dirtyAfterBackup,
                nowEpochMs = 70_000L,
                minIntervalMs = 60_000L
            )
        )
    }

    // ── Snapshot Pruning & Sorting ───────────────────────────────────────────

    @Test
    fun `selectSnapshotsToPrune keeps newest N and prunes oldest tail`() {
        val newestFirst = listOf(
            "PisteLab_AutoBackup_2026-02-20_1800.zip",
            "PisteLab_AutoBackup_2026-02-19_1700.zip",
            "PisteLab_AutoBackup_2026-02-18_1600.zip",
            "PisteLab_AutoBackup_2026-02-17_1500.zip",
            "PisteLab_AutoBackup_2026-02-16_1400.zip"
        )

        assertEquals(emptyList<String>(), AutoBackupPolicy.selectSnapshotsToPrune(newestFirst.take(3), 3))
        assertEquals(emptyList<String>(), AutoBackupPolicy.selectSnapshotsToPrune(newestFirst.take(2), 3))
        assertEquals(
            listOf(
                "PisteLab_AutoBackup_2026-02-17_1500.zip",
                "PisteLab_AutoBackup_2026-02-16_1400.zip"
            ),
            AutoBackupPolicy.selectSnapshotsToPrune(newestFirst, maxSnapshots = 3)
        )
        // Guardrail: never prune the single newest snapshot even when maxSnapshots <= 0
        assertEquals(
            newestFirst.drop(1),
            AutoBackupPolicy.selectSnapshotsToPrune(newestFirst, maxSnapshots = 0)
        )
    }

    @Test
    fun `sortSnapshotsNewestFirst filters non-backup files and breaks timestamp ties by name`() {
        val mixed = listOf(
            BackupSnapshotDescriptor("id-noise", "family_photo.jpg", 9_999_999L),
            BackupSnapshotDescriptor("id-other-zip", "export.zip", 9_999_999L),
            BackupSnapshotDescriptor("id-old", "PisteLab_AutoBackup_2026-01-10_0900.zip", 1_000L),
            BackupSnapshotDescriptor("id-tie-a", "PisteLab_AutoBackup_2026-01-12_0900.zip", 2_000L),
            BackupSnapshotDescriptor("id-tie-b", "PisteLab_AutoBackup_2026-01-12_1800.zip", 2_000L),
            BackupSnapshotDescriptor("id-newest", "PisteLab_AutoBackup_2026-01-14_1630.zip", 3_000L)
        )

        val sorted = AutoBackupPolicy.sortSnapshotsNewestFirst(mixed)
        assertEquals(
            listOf("id-newest", "id-tie-b", "id-tie-a", "id-old"),
            sorted.map { it.id }
        )
        assertEquals(
            listOf("id-old"),
            AutoBackupPolicy.selectSnapshotsToPrune(sorted, maxSnapshots = 3).map { it.id }
        )
    }

    // ── WebDAV URL Validation ────────────────────────────────────────────────

    @Test
    fun `validateWebDavUrl rejects blank, http, embedded creds, and invalid hosts`() {
        assertEquals(
            WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.BLANK),
            AutoBackupPolicy.validateWebDavUrl("")
        )
        assertEquals(
            WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.BLANK),
            AutoBackupPolicy.validateWebDavUrl("   ")
        )
        assertEquals(
            WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.HTTPS_REQUIRED),
            AutoBackupPolicy.validateWebDavUrl("http://cloud.example.com/dav/backup.zip")
        )
        assertEquals(
            WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.HTTPS_REQUIRED),
            AutoBackupPolicy.validateWebDavUrl("ftp://cloud.example.com/backup.zip")
        )
        assertEquals(
            WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.HTTPS_REQUIRED),
            AutoBackupPolicy.validateWebDavUrl("cloud.example.com/dav/backup.zip")
        )
        assertEquals(
            WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.EMBEDDED_CREDENTIALS_NOT_ALLOWED),
            AutoBackupPolicy.validateWebDavUrl("https://alice:secret@cloud.example.com/dav/backup.zip")
        )
        assertEquals(
            WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.INVALID_SYNTAX),
            AutoBackupPolicy.validateWebDavUrl("https://cloud.example.com/dav/my backup.zip")
        )
        assertEquals(
            WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.INVALID_SYNTAX),
            AutoBackupPolicy.validateWebDavUrl("https://cloud.example.com/dav/backup.zip#frag")
        )
        assertEquals(
            WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.INVALID_HOST),
            AutoBackupPolicy.validateWebDavUrl("https:///dav/backup.zip")
        )
        assertEquals(
            WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.INVALID_HOST),
            AutoBackupPolicy.validateWebDavUrl("https://localhost/dav/backup.zip")
        )
        assertEquals(
            WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.INVALID_HOST),
            AutoBackupPolicy.validateWebDavUrl("https://-bad.example.com/dav/backup.zip")
        )
        assertEquals(
            WebDavUrlValidation.Invalid(WebDavUrlInvalidReason.INVALID_HOST),
            AutoBackupPolicy.validateWebDavUrl("https://999.168.1.1/dav/backup.zip")
        )
    }

    @Test
    fun `validateWebDavUrl accepts valid https file, directory, IPv4, and IPv6 targets`() {
        val fileResult = AutoBackupPolicy.validateWebDavUrl(
            "  https://cloud.example.com/remote.php/dav/files/alex/PisteLab.zip  "
        )
        val validFile = assertInstanceOf(WebDavUrlValidation.Valid::class.java, fileResult)
        assertEquals(
            "https://cloud.example.com/remote.php/dav/files/alex/PisteLab.zip",
            validFile.normalizedUrl
        )
        assertEquals(
            "cloud.example.com/remote.php/dav/files/alex/PisteLab.zip",
            validFile.displayLabel
        )

        val dirResult = AutoBackupPolicy.validateWebDavUrl(
            "https://nextcloud.alps.org/remote.php/dav/files/maja/Backups/"
        )
        val validDir = assertInstanceOf(WebDavUrlValidation.Valid::class.java, dirResult)
        assertEquals(
            "https://nextcloud.alps.org/remote.php/dav/files/maja/Backups/PisteLab_AutoBackup.zip",
            validDir.normalizedUrl
        )

        val ipv4Result = AutoBackupPolicy.validateWebDavUrl("https://192.168.1.50:8443/webdav/")
        val validIpv4 = assertInstanceOf(WebDavUrlValidation.Valid::class.java, ipv4Result)
        assertEquals(
            "https://192.168.1.50:8443/webdav/PisteLab_AutoBackup.zip",
            validIpv4.normalizedUrl
        )
        assertEquals(
            "192.168.1.50:8443/webdav/PisteLab_AutoBackup.zip",
            validIpv4.displayLabel
        )

        val ipv6Result = AutoBackupPolicy.validateWebDavUrl("https://[2001:db8::1]/dav/backup.zip")
        assertInstanceOf(WebDavUrlValidation.Valid::class.java, ipv6Result)
    }

    // ── Snapshot Filename Formatting ─────────────────────────────────────────

    @Test
    fun `buildSnapshotFileName formats deterministic ISO-sortable filename`() {
        val t1 = Instant.parse("2026-01-05T08:04:00Z").toEpochMilli()
        val t2 = Instant.parse("2026-02-19T17:45:00Z").toEpochMilli()

        val name1 = AutoBackupPolicy.buildSnapshotFileName(t1, ZoneOffset.UTC)
        val name2 = AutoBackupPolicy.buildSnapshotFileName(t2, ZoneOffset.UTC)

        assertEquals("PisteLab_AutoBackup_2026-01-05_0804.zip", name1)
        assertEquals("PisteLab_AutoBackup_2026-02-19_1745.zip", name2)
        assertTrue(AutoBackupPolicy.isAutoBackupSnapshotName(name1))
        assertTrue(AutoBackupPolicy.isAutoBackupSnapshotName(name2))
        assertTrue(name2 > name1, "Snapshot filenames must sort chronologically")
    }

    // ── Stream Export / Restore Archive Codec ────────────────────────────────

    @Test
    fun `SeasonBackupArchiveCodec round-trips streaming ZIP export and restore cleanly`() = runTest {
        val prefs = UserPreferences(
            measurementSystem = MeasurementSystem.METRIC,
            enduranceModeEnabled = true,
            pairedHrDeviceName = "Garmin HRM-Pro"
        )
        val gear = SkiGear(
            id = "gear-cloud-1",
            name = "Salomon QST 98",
            category = GearCategory.ALPINE,
            lengthCm = 183,
            serviceIntervalMeters = 600_000.0,
            lastServicedAtEpochMs = 1_736_000_000_000L,
            isDefault = true
        )
        val session = SkiSession(
            id = "sess-stream-1",
            title = "Jasná Chopok",
            resortName = "Jasná",
            mode = SkiMode.ALPINE,
            startTimeEpochMs = 1_737_000_000_000L,
            endTimeEpochMs = 1_737_014_400_000L,
            isRecording = true,
            skiDistanceMeters = 28_400.0,
            totalDescentMeters = 5_120.0,
            snowCondition = SnowCondition.CORDUROY,
            gearId = gear.id
        )
        val segment = SessionSegment(
            id = "seg-stream-1",
            sessionId = session.id,
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            startTimeEpochMs = 1_737_000_000_000L,
            endTimeEpochMs = 1_737_000_420_000L,
            distanceMeters = 3_250.0,
            elevationGainMeters = 0.0,
            elevationLossMeters = 780.0,
            maxSpeedMps = 25.1f,
            avgSpeedMps = 15.8f,
            maxSlopeDeg = 32.5f,
            avgSlopeDeg = 18.2f,
            featureName = "Majstrovská 1a"
        )
        val point = TrackPoint(
            id = 42_001L,
            sessionId = session.id,
            timestampEpochMs = 1_737_000_001_000L,
            latitude = 48.9438,
            longitude = 19.5931,
            gpsAltitudeMeters = 2004.0,
            fusedAltitudeMeters = 2002.4,
            horizontalAccuracyMeters = 3.1f,
            speedMps = 19.4f,
            bearingDeg = 12f,
            pressureHpa = 795.2f,
            verticalSpeedMps = -4.9f,
            slopeDeg = 19.8f,
            rawState = ActivityState.SKIING,
            segmentId = segment.id,
            heartRateBpm = 154
        )

        val manifest = SeasonBackupManifest(
            schemaVersion = SeasonBackupManifest.CURRENT_SCHEMA_VERSION,
            appVersionName = "0.14.0",
            exportedAtEpochMs = 1_737_015_000_000L,
            sessionIds = listOf(session.id),
            gearItems = listOf(gear),
            preferences = SeasonBackupMapper.toDto(prefs)
        )
        val payload = SessionBackupPayload(
            session = SeasonBackupMapper.toDto(session),
            segments = listOf(SeasonBackupMapper.toDto(segment)),
            trackPoints = listOf(SeasonBackupMapper.toDto(point))
        )

        val zipBuffer = ByteArrayOutputStream()
        SeasonBackupArchiveCodec.writeArchive(
            outputStream = zipBuffer,
            manifest = manifest,
            json = json
        ) { id -> if (id == session.id) payload else null }

        val zipBytes = zipBuffer.toByteArray()
        assertTrue(zipBytes.isNotEmpty())

        var restoredManifest: SeasonBackupManifest? = null
        val restoredPayloads = mutableListOf<SessionBackupPayload>()

        SeasonBackupArchiveCodec.readArchive(
            inputStream = ByteArrayInputStream(zipBytes),
            json = json,
            onManifest = { restoredManifest = it },
            onSessionPayload = { restoredPayloads += it }
        )

        assertNotNull(restoredManifest)
        assertEquals(listOf("sess-stream-1"), restoredManifest!!.sessionIds)
        assertEquals("Salomon QST 98", restoredManifest!!.gearItems.single().name)
        assertEquals("Garmin HRM-Pro", restoredManifest!!.preferences?.pairedHrDeviceName)

        assertEquals(1, restoredPayloads.size)
        val restoredSession = SeasonBackupMapper.toDomain(restoredPayloads.single().session)
        val restoredPoint = SeasonBackupMapper.toDomain(
            restoredSession.id,
            restoredPayloads.single().trackPoints.single()
        )
        assertFalse(restoredSession.isRecording)
        assertEquals("Jasná Chopok", restoredSession.title)
        assertEquals(0L, restoredPoint.id)
        assertEquals(154, restoredPoint.heartRateBpm)
    }

    @Test
    fun `SeasonBackupArchiveCodec blocks zip-slip, future schema, oversized entries, and empty zips`() =
        runTest {
            assertFalse(SeasonBackupArchiveCodec.isSafeArchiveEntryName("../manifest.json"))
            assertFalse(SeasonBackupArchiveCodec.isSafeArchiveEntryName("/etc/passwd"))
            assertFalse(SeasonBackupArchiveCodec.isSafeArchiveEntryName("sessions\\bad.json"))
            assertTrue(SeasonBackupArchiveCodec.isSafeArchiveEntryName("sessions/sess_1.json"))

            // Empty / unrelated archive rejected
            val emptyZip = ByteArrayOutputStream().apply {
                ZipOutputStream(this).use { zos ->
                    zos.putNextEntry(ZipEntry("unrelated.txt"))
                    zos.write("hello".toByteArray())
                    zos.closeEntry()
                }
            }.toByteArray()

            assertThrows(IOException::class.java) {
                kotlinx.coroutines.runBlocking {
                    SeasonBackupArchiveCodec.readArchive(
                        inputStream = ByteArrayInputStream(emptyZip),
                        json = json,
                        onManifest = {},
                        onSessionPayload = {}
                    )
                }
            }

            // Unsupported future schema rejected
            val futureManifest = SeasonBackupManifest(
                schemaVersion = 99,
                appVersionName = "9.0.0",
                exportedAtEpochMs = 1_737_000_000_000L,
                sessionIds = emptyList()
            )
            val futureZip = ByteArrayOutputStream()
            SeasonBackupArchiveCodec.writeArchive(futureZip, futureManifest, json) { null }

            assertThrows(IOException::class.java) {
                kotlinx.coroutines.runBlocking {
                    SeasonBackupArchiveCodec.readArchive(
                        inputStream = ByteArrayInputStream(futureZip.toByteArray()),
                        json = json,
                        onManifest = {},
                        onSessionPayload = {}
                    )
                }
            }

            // Oversized entry rejected by byte budget
            assertThrows(IOException::class.java) {
                kotlinx.coroutines.runBlocking {
                    SeasonBackupArchiveCodec.readArchive(
                        inputStream = ByteArrayInputStream(futureZip.toByteArray()),
                        json = json,
                        maxSingleEntryBytes = 8,
                        maxTotalUncompressedBytes = 8L,
                        onManifest = {},
                        onSessionPayload = {}
                    )
                }
            }
        }

    // ── Repository Persistence & Credential Encryption ───────────────────────

    @Test
    fun `AutoCloudBackupRepository encrypts WebDAV password and manages backup status lifecycle`(
        @TempDir tempDir: File
    ) = runTest {
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStoreFile = File(tempDir, "test_cloud_backup.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { dataStoreFile }
        )
        val fakeCipher = object : TokenCipher {
            override fun encrypt(plaintext: String): String = "ENC:${plaintext.reversed()}"
            override fun decrypt(ciphertext: String): String? =
                ciphertext.removePrefix("ENC:").takeIf { ciphertext.startsWith("ENC:") }?.reversed()
        }

        try {
            val repo = AutoCloudBackupRepository(dataStore = dataStore, tokenCipher = fakeCipher)

            repo.configureWebDav(
                url = "https://cloud.example.com/dav/",
                username = "skier",
                password = "my-secret-password"
            )

            val afterWebDav = repo.getState()
            assertTrue(afterWebDav.config.enabled)
            assertEquals(CloudBackupDestinationType.WEBDAV, afterWebDav.config.destinationType)
            assertEquals(
                "https://cloud.example.com/dav/PisteLab_AutoBackup.zip",
                afterWebDav.config.destinationUriOrUrl
            )
            assertEquals("skier", afterWebDav.config.webDavUsername)
            assertTrue(afterWebDav.hasWebDavPassword)
            assertEquals("my-secret-password", repo.getWebDavPassword())

            // Verify plaintext password is never persisted raw on disk
            val rawDiskContent = dataStoreFile.readText(Charsets.ISO_8859_1)
            assertFalse(rawDiskContent.contains("my-secret-password"))
            assertNotEquals("my-secret-password", fakeCipher.encrypt("my-secret-password"))

            // Updating WebDAV username while preserving existing password when blank
            repo.configureWebDav(
                url = "https://cloud.example.com/dav/",
                username = "skier2",
                password = "",
                preserveExistingPasswordIfBlank = true
            )
            assertEquals("skier2", repo.getState().config.webDavUsername)
            assertEquals("my-secret-password", repo.getWebDavPassword())

            // Dirty + running + success + failure lifecycle
            repo.markDataDirty(5_000L)
            assertTrue(repo.getState().status.hasPendingChanges)

            repo.setRunning(true)
            assertTrue(repo.getState().status.isRunning)

            repo.recordSuccess(completedAtEpochMs = 6_000L, backedUpSessionCount = 7)
            repo.setRunning(false)
            val afterSuccess = repo.getState().status
            assertFalse(afterSuccess.isRunning)
            assertFalse(afterSuccess.hasPendingChanges)
            assertEquals(6_000L, afterSuccess.lastBackupEpochMs)
            assertEquals(7, afterSuccess.lastBackedUpSessionCount)
            assertNull(afterSuccess.lastErrorKind)

            repo.recordFailure(AutoBackupErrorKind.AUTH_FAILED)
            assertEquals(AutoBackupErrorKind.AUTH_FAILED, repo.getState().status.lastErrorKind)

            // Disconnect wipes credentials & destination
            repo.clearDestination()
            val afterClear = repo.getState()
            assertFalse(afterClear.config.enabled)
            assertFalse(afterClear.config.isConfigured)
            assertEquals(CloudBackupDestinationType.NONE, afterClear.config.destinationType)
            assertFalse(afterClear.hasWebDavPassword)
            assertNull(repo.getWebDavPassword())
        } finally {
            dataStoreScope.cancel()
        }
    }

    // ── Storage Provider Classification & Local Path Detection ───────────────

    @Test
    fun `describeDestination classifies Google Drive, OneDrive, Dropbox, Nextcloud, and WebDAV`() {
        val gdrive = AutoBackupPolicy.describeDestination(
            CloudBackupDestinationType.SAF_FILE,
            "content://com.google.android.apps.docs.storage/document/acc%3D1%3Bdoc%3Dencoded%3Dabc"
        )
        assertEquals(CloudStorageProvider.GOOGLE_DRIVE, gdrive.provider)
        assertNull(gdrive.relativePathHint)
        assertFalse(gdrive.provider.isLocalOnly)

        val gdriveLegacy = AutoBackupPolicy.describeDestination(
            CloudBackupDestinationType.SAF_FILE,
            "content://com.google.android.apps.docs.storage.legacy/enc%3D123"
        )
        assertEquals(CloudStorageProvider.GOOGLE_DRIVE, gdriveLegacy.provider)

        val onedrive = AutoBackupPolicy.describeDestination(
            CloudBackupDestinationType.SAF_FILE,
            "content://com.microsoft.skydrive.content.StorageAccessProvider/document/123"
        )
        assertEquals(CloudStorageProvider.ONEDRIVE, onedrive.provider)

        val dropbox = AutoBackupPolicy.describeDestination(
            CloudBackupDestinationType.SAF_FILE,
            "content://com.dropbox.android.provider/document/456"
        )
        assertEquals(CloudStorageProvider.DROPBOX, dropbox.provider)

        val nextcloud = AutoBackupPolicy.describeDestination(
            CloudBackupDestinationType.SAF_FOLDER,
            "content://org.nextcloud.documents/tree/user%40cloud/Backups"
        )
        assertEquals(CloudStorageProvider.NEXTCLOUD, nextcloud.provider)

        val webdav = AutoBackupPolicy.describeDestination(
            CloudBackupDestinationType.WEBDAV,
            "https://cloud.example.com/dav/PisteLab_AutoBackup.zip"
        )
        assertEquals(CloudStorageProvider.WEBDAV, webdav.provider)
        assertFalse(AutoBackupPolicy.isLocalOnlySafDestination(CloudBackupDestinationType.WEBDAV, "https://cloud.example.com/dav/PisteLab_AutoBackup.zip"))

        val other = AutoBackupPolicy.describeDestination(
            CloudBackupDestinationType.SAF_FILE,
            "content://com.proton.drive.documents/document/789"
        )
        assertEquals(CloudStorageProvider.OTHER_CLOUD, other.provider)

        val none = AutoBackupPolicy.describeDestination(CloudBackupDestinationType.NONE, null)
        assertEquals(CloudStorageProvider.NONE, none.provider)
    }

    @Test
    fun `describeDestination flags local device storage and extracts clean relative path`() {
        val localDownloadFile = AutoBackupPolicy.describeDestination(
            CloudBackupDestinationType.SAF_FILE,
            "content://com.android.externalstorage.documents/document/primary%3ADownload%2FPisteLab_AutoBackup.zip"
        )
        assertEquals(CloudStorageProvider.LOCAL_DEVICE, localDownloadFile.provider)
        assertTrue(localDownloadFile.provider.isLocalOnly)
        assertEquals("Download/PisteLab_AutoBackup.zip", localDownloadFile.relativePathHint)
        assertTrue(
            AutoBackupPolicy.isLocalOnlySafDestination(
                CloudBackupDestinationType.SAF_FILE,
                "content://com.android.externalstorage.documents/document/primary%3ADownload%2FPisteLab_AutoBackup.zip"
            )
        )

        val localTree = AutoBackupPolicy.describeDestination(
            CloudBackupDestinationType.SAF_FOLDER,
            "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FPisteLab+Backups"
        )
        assertEquals(CloudStorageProvider.LOCAL_DEVICE, localTree.provider)
        assertEquals("Documents/PisteLab+Backups", localTree.relativePathHint)

        val downloadsRaw = AutoBackupPolicy.describeDestination(
            CloudBackupDestinationType.SAF_FILE,
            "content://com.android.providers.downloads.documents/document/raw%3A%2Fstorage%2Femulated%2F0%2FDownload%2FPisteLab_AutoBackup.zip"
        )
        assertEquals(CloudStorageProvider.LOCAL_DEVICE, downloadsRaw.provider)
        assertEquals("Download/PisteLab_AutoBackup.zip", downloadsRaw.relativePathHint)

        val downloadsOpaque = AutoBackupPolicy.describeDestination(
            CloudBackupDestinationType.SAF_FILE,
            "content://com.android.providers.downloads.documents/document/msf%3A1000042"
        )
        assertEquals(CloudStorageProvider.LOCAL_DEVICE, downloadsOpaque.provider)
        assertNull(downloadsOpaque.relativePathHint)
    }
}
