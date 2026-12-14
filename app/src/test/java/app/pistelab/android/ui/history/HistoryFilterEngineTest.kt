package app.pistelab.android.ui.history

import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class HistoryFilterEngineTest {

    private fun sampleSession(
        id: String,
        mode: SkiMode = SkiMode.ALPINE,
        resortName: String? = null
    ): SkiSession = SkiSession(
        id = id,
        startTimeEpochMs = 1_700_000_000_000L,
        endTimeEpochMs = 1_700_010_000_000L,
        title = "Ski Day",
        resortName = resortName,
        mode = mode,
        isRecording = false
    )

    @Test
    fun `extractResorts deduplicates case-insensitively and sorts alphabetically`() {
        val sessions = listOf(
            sampleSession("1", resortName = "Zermatt"),
            sampleSession("2", resortName = "  jasná  "),
            sampleSession("3", resortName = "Jasná"),
            sampleSession("4", resortName = null),
            sampleSession("5", resortName = "   "),
            sampleSession("6", resortName = "Aspen")
        )

        val resorts = HistoryFilterEngine.extractResorts(sessions)

        assertEquals(listOf("Aspen", "jasná", "Zermatt"), resorts)
    }

    @Test
    fun `filterSessions filters by discipline mode and resort together`() {
        val sessions = listOf(
            sampleSession("s1", mode = SkiMode.ALPINE, resortName = "Jasná"),
            sampleSession("s2", mode = SkiMode.SKITOUR, resortName = "Jasná"),
            sampleSession("s3", mode = SkiMode.SNOWBOARD, resortName = "Zermatt"),
            sampleSession("s4", mode = SkiMode.CROSS_COUNTRY, resortName = null),
            sampleSession("s5", mode = SkiMode.SNOWSHOE, resortName = "Jasná")
        )

        assertEquals(
            listOf("s1", "s2", "s3", "s4", "s5"),
            HistoryFilterEngine.filterSessions(sessions, selectedMode = null, resortFilter = null).map { it.id }
        )
        assertEquals(
            listOf("s1"),
            HistoryFilterEngine.filterSessions(sessions, selectedMode = SkiMode.ALPINE, resortFilter = null).map { it.id }
        )
        assertEquals(
            listOf("s3"),
            HistoryFilterEngine.filterSessions(sessions, selectedMode = SkiMode.SNOWBOARD, resortFilter = null).map { it.id }
        )
        assertEquals(
            listOf("s4"),
            HistoryFilterEngine.filterSessions(sessions, selectedMode = SkiMode.CROSS_COUNTRY, resortFilter = null).map { it.id }
        )
        assertEquals(
            listOf("s1", "s2", "s5"),
            HistoryFilterEngine.filterSessions(sessions, selectedMode = null, resortFilter = "jasná").map { it.id }
        )
        assertEquals(
            listOf("s5"),
            HistoryFilterEngine.filterSessions(sessions, selectedMode = SkiMode.SNOWSHOE, resortFilter = "Jasná").map { it.id }
        )
    }

    @Test
    fun `history default selected mode is alpine skiing`() {
        assertEquals(SkiMode.ALPINE, HistoryUiState().selectedMode)
    }
}
