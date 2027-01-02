package app.pistelab.android.domain.common

import app.pistelab.android.domain.croatia.DhmzWeatherXmlParser
import app.pistelab.android.domain.status.SkiResortLiveDataBatchParser
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DomainCommonSupportTest {

    @Test
    fun `TextNormalizer transliterates German Polish Croatian and Nordic letters`() {
        assertEquals(
            "grossglockner bialka tatrzanska medvednica are",
            TextNormalizer.normalizeAlphanumeric("Großglockner Białka Tatrzańska Medveđnica Åre")
        )
        assertEquals(
            "jasna nizke tatry chopok",
            TextNormalizer.normalizeAlphanumeric("Jasná – Nízke Tatry (Chopok)")
        )
        assertTrue(
            TextNormalizer.containsWholePhrase(
                haystackNorm = "jasna nizke tatry chopok",
                needleNorm = "nizke tatry"
            )
        )
        assertFalse(
            TextNormalizer.containsWholePhrase(
                haystackNorm = "jasna nizke tatry",
                needleNorm = "tatr"
            )
        )
        assertEquals(
            "ニセコ グラン ヒラフ 白馬八方尾根",
            TextNormalizer.normalizeAlphanumeric("ニセコ グラン・ヒラフ 白馬八方尾根")
        )
    }

    @Test
    fun `HtmlEntityDecoder decodes Alpine French Slavic and case-insensitive hex entities`() {
        val raw = "T&eacute;l&eacute;si&egrave;ge Crans&ndash;Montana &bull; " +
            "Kasprowy&nbsp;Wierch &lstrok;&oacute;d&zacute; &#X00E9; &#x00F9; &szlig; &dstrok;&shy;\u00ADtest"
        val decoded = HtmlEntityDecoder.decode(raw)
        assertEquals(
            "Télésiège Crans–Montana • Kasprowy Wierch łódź é ù ß đtest",
            decoded
        )
    }

    @Test
    fun `SecureXmlDomSupport parses namespaced XML and DHMZ feeds without throwing`() {
        val dhmzXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Hrvatska>
                <DatumTermin><Datum>24.12.2026</Datum><Termin>09</Termin></DatumTermin>
                <Grad autom="1">
                    <GradIme>Sljeme</GradIme>
                    <Lat>45.899</Lat>
                    <Lon>15.948</Lon>
                    <Podatci>
                        <Temp>-4.2</Temp>
                        <Vlaga>88</Vlaga>
                        <Tlak>1018.4*</Tlak>
                        <VjetarSmjer>NE</VjetarSmjer>
                        <VjetarBrzina>6.5</VjetarBrzina>
                        <Vrijeme>snijeg</Vrijeme>
                    </Podatci>
                </Grad>
            </Hrvatska>
        """.trimIndent()

        val parsed = DhmzWeatherXmlParser.parseHourlyWeatherXml(dhmzXml)
        assertTrue(parsed.isSuccess)
        val sljeme = parsed.getOrThrow().single()
        assertEquals(-4.2, sljeme.temperatureC!!, 1e-4)
        assertEquals(6.5, sljeme.windSpeedMs!!, 1e-4)
        assertEquals(45, sljeme.windDirectionDeg)
    }

    @Test
    fun `JsonFieldSupport extracts clean primitives and rejects placeholders`() {
        val obj = JsonFieldSupport.LenientJson.parseToJsonElement(
            """{"name":"  Krvavec ","empty":"--","nullLit":"null","snow":"42,5","count":"8","active":"1"}"""
        ) as JsonObject
        with(JsonFieldSupport) {
            assertEquals("Krvavec", obj.stringField("name"))
            assertNull(obj.stringField("empty"))
            assertNull(obj.stringField("nullLit"))
            assertEquals(42.5f, obj.floatField("snow"))
            assertEquals(8, obj.intField("count"))
            assertEquals(true, obj.booleanField("active"))
        }
    }

    @Test
    fun `SkiResortLiveDataBatchParser parses batch entries and converts snow cm to SI meters`() {
        val json = """
            {
              "resorts": {
                "3946": {
                  "status": "open",
                  "liftsOpen": "3",
                  "liftsTot": "4",
                  "slopeOpen": "4.2",
                  "slopeTot": "5.0",
                  "snowBase": "45",
                  "snowTop": "80",
                  "snowreportSnowquality": "Pulverschnee"
                }
              }
            }
        """.trimIndent()
        val parsed = SkiResortLiveDataBatchParser.parseBatchEntries(
            rawJson = json,
            regionLabel = "Test",
            resolveResortName = { "Sljeme" }
        ).getOrThrow()
        val entry = parsed[3946]
        assertNotNull(entry)
        val snapshot = entry!!.toResortLiveStatusSnapshot(
            providerName = "TestProvider",
            fetchedAtEpochMs = 1_700_000_000_000L
        )
        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(3, snapshot.openLiftsCount)
        assertEquals(4, snapshot.totalLiftsCount)
        assertEquals(0.45f, snapshot.minSnowDepthMeters!!, 1e-4f)
        assertEquals(0.80f, snapshot.maxSnowDepthMeters!!, 1e-4f)
    }
}
