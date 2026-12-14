package app.pistelab.android.domain.status

import app.pistelab.android.data.remote.osm.OverpassApiClient
import app.pistelab.android.di.NetworkModule
import app.pistelab.android.domain.engine.OsmFeatureKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import okhttp3.OkHttpClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiftieAndResortStatusParserTest {

    @Test
    fun `parses standard Liftie JSON format with open, closed, hold, and scheduled statuses`() {
        val liftieJson = """
            {
              "name": "Jasna Chopok",
              "timestamp": 1765400000000,
              "lifts": {
                "status": {
                  "A1 Priehyba - Chopok": "hold",
                  "B3 Biela Put": "open",
                  "C2 Otupne": "closed",
                  "D1 Lucky": "scheduled"
                },
                "stats": {
                  "open": 1,
                  "hold": 1,
                  "scheduled": 1,
                  "closed": 1
                }
              }
            }
        """.trimIndent()

        val snap = LiftieAndResortStatusParser.parse(
            rawJson = liftieJson,
            providerNameHint = "liftie.info"
        ).getOrThrow()

        assertEquals("Jasna Chopok", snap.resortName)
        assertEquals(1765400000000L, snap.fetchedAtEpochMs)
        assertTrue(snap.isLiveOperatorFeed)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(4, snap.totalLiftsCount)
        assertEquals(1, snap.windHoldCount)
        assertEquals(1, snap.closedCount)
        assertEquals(1, snap.scheduledCount)

        val byName = snap.facilities.associateBy { it.name }
        assertEquals(OperationalStatus.WIND_HOLD, byName.getValue("A1 Priehyba - Chopok").status)
        assertEquals("A1", byName.getValue("A1 Priehyba - Chopok").ref)
        assertEquals(OperationalStatus.OPEN, byName.getValue("B3 Biela Put").status)
        assertEquals(OperationalStatus.CLOSED, byName.getValue("C2 Otupne").status)
        assertEquals(OperationalStatus.SCHEDULED, byName.getValue("D1 Lucky").status)
    }

    @Test
    fun `parses generic PisteLab Open Resort JSON with lifts and pistes arrays and ISO timestamp`() {
        val genericJson = """
            {
              "resort": "Štrbské Pleso",
              "provider": "OpenResort API",
              "updatedAt": "2026-01-18T08:30:00Z",
              "lifts": [
                {"name": "Solisko Express", "ref": "A", "status": "open"},
                {"name": "Furkota", "ref": "B", "status": "wind_hold", "reason": "Strong wind gusts"}
              ],
              "pistes": [
                {"name": "1 Turistická", "ref": "1", "status": "open"},
                {"name": "2 Solisko", "ref": "2", "status": "closed", "message": "Snowmaking"}
              ]
            }
        """.trimIndent()

        val snap = LiftieAndResortStatusParser.parse(genericJson).getOrThrow()

        assertEquals("Štrbské Pleso", snap.resortName)
        assertEquals("OpenResort API", snap.providerName)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(1, snap.openPistesCount)
        assertEquals(2, snap.totalPistesCount)

        val furkota = snap.facilities.first { it.name == "Furkota" }
        assertEquals(OsmFeatureKind.AERIALWAY, furkota.kind)
        assertEquals(OperationalStatus.WIND_HOLD, furkota.status)
        assertEquals("Strong wind gusts", furkota.reasonMessage)

        val piste2 = snap.facilities.first { it.name == "2 Solisko" }
        assertEquals(OsmFeatureKind.PISTE, piste2.kind)
        assertEquals(OperationalStatus.CLOSED, piste2.status)
        assertEquals("Snowmaking", piste2.reasonMessage)
    }

    @Test
    fun `parses Czech and EU public Data Hub JSON formats including boolean flags and Czech keywords`() {
        val czechDataHubJson = """
            {
              "stredisko": "SkiResort Černá Hora – Pec",
              "lanovky": [
                {"nazev": "Černohorský Express", "cislo": "A1", "provoz": "v provozu"},
                {"nazev": "Hofmanky Express", "cislo": "A2", "inOperation": false, "poznamka": "Silný vítr na hřebeni"}
              ],
              "sjezdovky": [
                {"nazev": "Anděl", "cislo": "1a", "isOpen": true},
                {"nazev": "Černohorská", "cislo": "2a", "stav": "uzavřeno"}
              ]
            }
        """.trimIndent()

        val snap = LiftieAndResortStatusParser.parse(
            rawJson = czechDataHubJson,
            providerNameHint = "skiresort.cz"
        ).getOrThrow()

        assertEquals("SkiResort Černá Hora – Pec", snap.resortName)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(1, snap.openPistesCount)
        assertEquals(2, snap.totalPistesCount)

        val hofmanky = snap.facilities.first { it.name == "Hofmanky Express" }
        assertEquals(OperationalStatus.WIND_HOLD, hofmanky.status)
        assertEquals("A2", hofmanky.ref)

        val andel = snap.facilities.first { it.name == "Anděl" }
        assertEquals(OsmFeatureKind.PISTE, andel.kind)
        assertEquals(OperationalStatus.OPEN, andel.status)

        val cernohorska = snap.facilities.first { it.name == "Černohorská" }
        assertEquals(OperationalStatus.CLOSED, cernohorska.status)
    }

    @Test
    fun `OverpassApiClient preserves optional OSM operational status tags in cached GeoJSON round-trip`() {
        val overpassJson = """
            {
              "version": 0.6,
              "elements": [
                {
                  "type": "way",
                  "id": 4001,
                  "tags": {
                    "piste:type": "downhill",
                    "ref": "5",
                    "name": "Luková",
                    "piste:difficulty": "intermediate",
                    "piste:status": "closed"
                  },
                  "geometry": [
                    {"lat": 48.9500, "lon": 19.5900},
                    {"lat": 48.9560, "lon": 19.5900}
                  ]
                },
                {
                  "type": "way",
                  "id": 4002,
                  "tags": {
                    "aerialway": "chair_lift",
                    "ref": "B1",
                    "name": "Záhradky",
                    "aerialway:status": "open"
                  },
                  "geometry": [
                    {"lat": 48.9600, "lon": 19.5850},
                    {"lat": 48.9520, "lon": 19.5850}
                  ]
                },
                {
                  "type": "way",
                  "id": 4003,
                  "tags": {
                    "aerialway": "drag_lift",
                    "name": "Old Poma",
                    "disused:aerialway": "drag_lift"
                  },
                  "geometry": [
                    {"lat": 48.9610, "lon": 19.5820},
                    {"lat": 48.9580, "lon": 19.5820}
                  ]
                }
              ]
            }
        """.trimIndent()

        val client = OverpassApiClient(
            baseOkHttpClient = OkHttpClient(),
            json = NetworkModule.provideNetworkJson(),
            ioDispatcher = UnconfinedTestDispatcher(),
            endpointUrls = emptyList()
        )

        val dataset = client.parseOverpassResponse(overpassJson)
        val geoJson = client.encodeDatasetToGeoJson(dataset)

        assertTrue(geoJson.contains("\"piste:status\":\"closed\""))
        assertTrue(geoJson.contains("\"aerialway:status\":\"open\""))
        assertTrue(geoJson.contains("\"disused:aerialway\":\"drag_lift\""))

        val extracted = client.extractOperationalStatusesFromGeoJson(geoJson)
        assertEquals(3, extracted.size)

        val byName = extracted.associateBy { it.name }
        assertEquals(OperationalStatus.CLOSED, byName.getValue("5 Luková").status)
        assertEquals(OperationalStatus.OPEN, byName.getValue("B1 Záhradky").status)
        assertEquals(OperationalStatus.CLOSED, byName.getValue("Old Poma").status)

        // Ensure decodeDatasetFromGeoJson remains 100% backward compatible
        val decoded = client.decodeDatasetFromGeoJson(geoJson)
        assertEquals(3, decoded.features.size)
    }

    @Test
    fun `rejects empty or invalid JSON payloads cleanly`() {
        assertTrue(LiftieAndResortStatusParser.parse("").isFailure)
        assertTrue(LiftieAndResortStatusParser.parse("{not valid json").isFailure)
        assertTrue(LiftieAndResortStatusParser.parse("""{"name":"EmptyResort"}""").isFailure)
    }
}
