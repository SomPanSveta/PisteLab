package app.pistelab.android.data.local

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Guards the PisteLab Room database schema contract (`version = 1`) so accidental entity changes
 * never ship without an intentional, tested Room migration.
 */
class RoomSchemaIntegrityTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `exported Room v1 schema preserves expected tables, identity hash, and heartRateBpm column`() {
        val candidates = listOf(
            File("schemas/app.pistelab.android.data.local.PisteLabDatabase/1.json"),
            File("app/schemas/app.pistelab.android.data.local.PisteLabDatabase/1.json")
        )
        val schemaFile = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate Room schema 1.json from working dir ${File(".").absolutePath}")

        val root = json.parseToJsonElement(schemaFile.readText()).jsonObject
        val database = root["database"]!!.jsonObject

        assertEquals(1, database["version"]!!.jsonPrimitive.int, "Room DB version must remain 1")
        assertEquals(
            "d4388e877cf601e0643806c882e725a7",
            database["identityHash"]!!.jsonPrimitive.content,
            "Room schema identityHash changed unexpectedly without a migration"
        )

        val entities = database["entities"]!!.jsonArray
        val tableNames = entities.map { it.jsonObject["tableName"]!!.jsonPrimitive.content }.toSet()
        assertEquals(
            setOf("ski_sessions", "session_segments", "track_points", "osm_area_cache"),
            tableNames
        )

        val trackPointsEntity = entities.first {
            it.jsonObject["tableName"]!!.jsonPrimitive.content == "track_points"
        }.jsonObject
        val trackPointColumns = trackPointsEntity["fields"]!!.jsonArray
            .map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
            .toSet()

        assertTrue("heartRateBpm" in trackPointColumns, "track_points must include heartRateBpm column")
        assertTrue("fusedAltitudeMeters" in trackPointColumns, "track_points must include fusedAltitudeMeters column")
        assertTrue("pressureHpa" in trackPointColumns, "track_points must include pressureHpa column")
    }
}
