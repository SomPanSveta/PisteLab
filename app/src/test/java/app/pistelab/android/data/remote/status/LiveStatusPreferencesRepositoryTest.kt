package app.pistelab.android.data.remote.status

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LiveStatusPreferencesRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `togglePinnedPreset preserves pin order and unpins cleanly`() = runBlocking {
        val dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(tempFolder.newFolder("pin_ds"), "live_status.preferences_pb") }
            )
            val repo = LiveStatusPreferencesRepository(dataStore)

            assertTrue(repo.preferences.first().pinnedPresetIds.isEmpty())

            repo.togglePinnedPreset("sk_jasna")
            repo.togglePinnedPreset("it_kronplatz")
            repo.togglePinnedPreset("at_ischgl")

            assertEquals(
                listOf("sk_jasna", "it_kronplatz", "at_ischgl"),
                repo.preferences.first().pinnedPresetIds
            )

            // Unpin middle item -> order of remaining preserved
            repo.togglePinnedPreset("it_kronplatz")
            assertEquals(
                listOf("sk_jasna", "at_ischgl"),
                repo.preferences.first().pinnedPresetIds
            )

            // Re-pin appends to end
            repo.togglePinnedPreset("it_kronplatz")
            assertEquals(
                listOf("sk_jasna", "at_ischgl", "it_kronplatz"),
                repo.preferences.first().pinnedPresetIds
            )

            // Blank input is ignored
            repo.togglePinnedPreset("   ")
            assertEquals(
                listOf("sk_jasna", "at_ischgl", "it_kronplatz"),
                repo.preferences.first().pinnedPresetIds
            )
        } finally {
            dsScope.cancel()
        }
    }

    @Test
    fun `recordRecentPreset deduplicates, moves latest first, and caps at 6`() = runBlocking {
        val dsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(tempFolder.newFolder("recent_ds"), "live_status.preferences_pb") }
            )
            val repo = LiveStatusPreferencesRepository(dataStore)

            val ids = listOf("r1", "r2", "r3", "r4", "r5", "r6", "r7")
            ids.forEach { repo.recordRecentPreset(it) }

            assertEquals(
                listOf("r7", "r6", "r5", "r4", "r3", "r2"),
                repo.preferences.first().recentPresetIds
            )

            // Re-selecting an existing recent item moves it to index 0 without duplicating
            repo.recordRecentPreset("r4")
            assertEquals(
                listOf("r4", "r7", "r6", "r5", "r3", "r2"),
                repo.preferences.first().recentPresetIds
            )
        } finally {
            dsScope.cancel()
        }
    }
}
