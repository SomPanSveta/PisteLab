package app.pistelab.android.data.remote.osm

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OsmAutoMatchPolicyTest {

    @Test
    fun `network and server failures are transient and retried`() {
        assertTrue(OsmAutoMatchPolicy.isTransientFailure(OsmSyncOutcome.NoInternet()))
        assertTrue(OsmAutoMatchPolicy.isTransientFailure(OsmSyncOutcome.RateLimited()))
        assertTrue(OsmAutoMatchPolicy.isTransientFailure(OsmSyncOutcome.ServerOverloaded()))
        assertTrue(OsmAutoMatchPolicy.isTransientFailure(OsmSyncOutcome.ServerError()))
    }

    @Test
    fun `success empty and parse outcomes are final`() {
        assertFalse(OsmAutoMatchPolicy.isTransientFailure(OsmSyncOutcome.NoFeaturesMatched))
        assertFalse(OsmAutoMatchPolicy.isTransientFailure(OsmSyncOutcome.EmptySession))
        assertFalse(OsmAutoMatchPolicy.isTransientFailure(OsmSyncOutcome.BadRequest()))
        assertFalse(OsmAutoMatchPolicy.isTransientFailure(OsmSyncOutcome.ParseError()))
        assertFalse(
            OsmAutoMatchPolicy.isTransientFailure(
                OsmSyncOutcome.Matched(3, 1, "Jasná", fromLocalCache = false)
            )
        )
    }

    @Test
    fun `sweep aborts only when offline or rate limited`() {
        assertTrue(OsmAutoMatchPolicy.shouldAbortSweep(OsmSyncOutcome.NoInternet()))
        assertTrue(OsmAutoMatchPolicy.shouldAbortSweep(OsmSyncOutcome.RateLimited()))
        assertFalse(OsmAutoMatchPolicy.shouldAbortSweep(OsmSyncOutcome.ServerError()))
    }

    @Test
    fun `session needs matching only when runs exist and none is classified`() {
        assertFalse(OsmAutoMatchPolicy.needsMatching(emptyList()))
        assertTrue(OsmAutoMatchPolicy.needsMatching(listOf(null, "", " ")))
        assertFalse(OsmAutoMatchPolicy.needsMatching(listOf(null, "freeride")))
        assertFalse(OsmAutoMatchPolicy.needsMatching(listOf("easy", "advanced")))
    }

    @Test
    fun `retry backoff is bounded`() {
        assertEquals(2, OsmAutoMatchPolicy.RETRY_DELAYS_MS.size)
        assertTrue(OsmAutoMatchPolicy.RETRY_DELAYS_MS.all { it in 1_000L..120_000L })
    }
}
