package app.pistelab.android.ui.map

import app.pistelab.android.data.map.PmTilesInterceptor
import app.pistelab.android.domain.model.ResolvedPisteColorScheme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SkiMapStyleBuilderTest {

    private val jsonParser = Json { ignoreUnknownKeys = true }

    @Test
    fun `all six basemap styles produce valid Style v8 JSON with strict bottom-to-top Z-order in fallback mode`() {
        assertEquals(6, SkiMapBaseStyle.entries.size)

        SkiMapBaseStyle.entries.forEach { style ->
            val rawJson = SkiMapStyleBuilder.buildStyleJson(
                baseStyle = style,
                cartoApiKey = "",
                skiPmTilesUrl = ""
            )
            val parsed = jsonParser.parseToJsonElement(rawJson).jsonObject
            assertEquals("8", parsed["version"]?.jsonPrimitive?.content)
            assertEquals(
                SkiMapStyleBuilder.OPENFREEMAP_GLYPHS_URL,
                parsed["glyphs"]?.jsonPrimitive?.content
            )
            // MapLibre Native Android 12.3.1 must NOT emit a web-only root "terrain" mesh property
            assertNull(parsed["terrain"], "Root 3D terrain mesh is unsupported on MapLibre Android 12.3.1")
            assertFalse(rawJson.contains("tiles.openskimap.org"), "Forbidden public openskimap vector endpoint must never be called")

            val sources = parsed["sources"]!!.jsonObject
            val layers = parsed["layers"]!!.jsonArray
            val layerIds = layers.map { it.jsonObject["id"]!!.jsonPrimitive.content }

            assertTrue(sources.containsKey(SkiMapStyleBuilder.SOURCE_OPENSKIMAP))
            val skiLayerIdx = layerIds.indexOf(SkiMapStyleBuilder.LAYER_OPENSKIMAP)
            assertTrue(skiLayerIdx >= 0, "Expected OpenSnowMap fallback layer in $style")

            if (style.isVectorStyle) {
                assertTrue(sources.containsKey(SkiMapStyleBuilder.SOURCE_OPENFREEMAP))
                val peakIdx = layerIds.indexOf("ofm-peak-label")
                val hillshadeIdx = layerIds.indexOf(SkiMapStyleBuilder.LAYER_HILLSHADE)
                assertTrue(peakIdx in 1 until hillshadeIdx, "Vector base layers must sit below Terrarium hillshade in $style")
                assertTrue(hillshadeIdx < skiLayerIdx, "Terrarium hillshade must sit below ski overlay in $style")
            } else if (style != SkiMapBaseStyle.SATELLITE) {
                assertTrue(sources.containsKey(SkiMapStyleBuilder.SOURCE_BASE))
                val baseIdx = layerIds.indexOf(SkiMapStyleBuilder.LAYER_BASE)
                val hillshadeIdx = layerIds.indexOf(SkiMapStyleBuilder.LAYER_HILLSHADE)
                assertTrue(baseIdx < hillshadeIdx && hillshadeIdx < skiLayerIdx)
            }
        }
    }

    @Test
    fun `PMTiles mode replaces OpenSnowMap raster with OpenSkiData vector runs lifts and ski_areas using regional colors`() {
        val euLightJson = SkiMapStyleBuilder.buildStyleJson(
            baseStyle = SkiMapBaseStyle.WINTER_LIGHT,
            cartoApiKey = "",
            skiPmTilesUrl = "https://tiles.pistelab.app/pistelab-ski.pmtiles",
            resolvedPisteScheme = ResolvedPisteColorScheme.EUROPE
        )
        val naDarkJson = SkiMapStyleBuilder.buildStyleJson(
            baseStyle = SkiMapBaseStyle.WINTER_DARK,
            cartoApiKey = "",
            skiPmTilesUrl = "https://tiles.pistelab.app/pistelab-ski.pmtiles",
            resolvedPisteScheme = ResolvedPisteColorScheme.NORTH_AMERICA
        )

        val euParsed = jsonParser.parseToJsonElement(euLightJson).jsonObject
        val naParsed = jsonParser.parseToJsonElement(naDarkJson).jsonObject

        assertFalse(euParsed["sources"]!!.jsonObject.containsKey(SkiMapStyleBuilder.SOURCE_OPENSKIMAP))
        assertTrue(euParsed["sources"]!!.jsonObject.containsKey(SkiMapStyleBuilder.SOURCE_SKI_PMTILES))
        assertTrue(euLightJson.contains(PmTilesInterceptor.VIRTUAL_SKI_TILE_TEMPLATE))
        assertTrue(euLightJson.contains("#EEF3F8"), "WINTER_LIGHT must use cool snow-gray #EEF3F8 canvas")
        assertTrue(naDarkJson.contains("#0B1018"), "WINTER_DARK must use dark slate #0B1018 canvas")

        val layerIds = euParsed["layers"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        val hillshadeIdx = layerIds.indexOf(SkiMapStyleBuilder.LAYER_HILLSHADE)
        val runsIdx = layerIds.indexOf(SkiMapStyleBuilder.LAYER_PMTILES_RUNS)
        val liftsIdx = layerIds.indexOf(SkiMapStyleBuilder.LAYER_PMTILES_LIFTS)
        val areasIdx = layerIds.indexOf(SkiMapStyleBuilder.LAYER_PMTILES_AREAS_LABEL)
        assertTrue(hillshadeIdx < runsIdx && runsIdx < liftsIdx && liftsIdx < areasIdx)

        // Regional difficulty color mapping: EU easy=#3B82F6 / intermediate=#EF4444 vs NA easy=#22C55E / intermediate=#3B82F6
        val euRunsLayer = euParsed["layers"]!!.jsonArray
            .first { it.jsonObject["id"]?.jsonPrimitive?.content == SkiMapStyleBuilder.LAYER_PMTILES_RUNS }
            .toString()
        val naRunsLayer = naParsed["layers"]!!.jsonArray
            .first { it.jsonObject["id"]?.jsonPrimitive?.content == SkiMapStyleBuilder.LAYER_PMTILES_RUNS }
            .toString()
        assertTrue(euRunsLayer.contains("\"easy\",\"#3B82F6\""))
        assertTrue(euRunsLayer.contains("\"intermediate\",\"#EF4444\""))
        assertTrue(naRunsLayer.contains("\"easy\",\"#22C55E\""))
        assertTrue(naRunsLayer.contains("\"intermediate\",\"#3B82F6\""))
    }

    @Test
    fun `CARTO API key is appended exclusively to CARTO styles and offline mode omits fair-use restricted overlays`() {
        val sampleKey = "test_carto_key_123"
        val voyagerJson = SkiMapStyleBuilder.buildStyleJson(
            baseStyle = SkiMapBaseStyle.LIGHT_VOYAGER,
            cartoApiKey = sampleKey,
            skiPmTilesUrl = ""
        )
        val darkJson = SkiMapStyleBuilder.buildStyleJson(
            baseStyle = SkiMapBaseStyle.DARK_OLED,
            cartoApiKey = sampleKey,
            skiPmTilesUrl = ""
        )
        val winterVectorJson = SkiMapStyleBuilder.buildStyleJson(
            baseStyle = SkiMapBaseStyle.WINTER_LIGHT,
            cartoApiKey = sampleKey,
            skiPmTilesUrl = "",
            includeFairUseRestrictedRasterOverlays = false
        )

        assertTrue(voyagerJson.contains("voyager/{z}/{x}/{y}@2x.png?key=$sampleKey"))
        assertTrue(darkJson.contains("dark_all/{z}/{x}/{y}@2x.png?key=$sampleKey"))
        assertFalse(winterVectorJson.contains("?key="), "OpenFreeMap vector style must never leak CARTO key")
        assertFalse(
            winterVectorJson.contains(SkiMapStyleBuilder.SOURCE_OPENSKIMAP),
            "Bulk offline style must exclude tiles.opensnowmap.org for fair-use compliance"
        )

        val fallbackUrl = MapLibreInitializer.buildWaymarkedSlopesFallbackUrl("/pistes/13/4421/2819.png")
        assertNotNull(fallbackUrl)
        assertEquals("https://tile.waymarkedtrails.org/slopes/13/4421/2819.png", fallbackUrl.toString())
    }

    @Test
    fun `fromStoredName defaults to WINTER_LIGHT and migrates legacy TOPO cleanly`() {
        assertEquals(SkiMapBaseStyle.WINTER_LIGHT, SkiMapBaseStyle.fromStoredName(null))
        assertEquals(SkiMapBaseStyle.WINTER_LIGHT, SkiMapBaseStyle.fromStoredName(""))
        assertEquals(SkiMapBaseStyle.WINTER_LIGHT, SkiMapBaseStyle.fromStoredName("TOPO"))
        assertEquals(SkiMapBaseStyle.WINTER_DARK, SkiMapBaseStyle.fromStoredName("WINTER_DARK"))
        assertEquals(SkiMapBaseStyle.WINTER_LIGHT, SkiMapBaseStyle.fromStoredName("LIGHT_VOYAGER"))
        assertEquals(SkiMapBaseStyle.WINTER_DARK, SkiMapBaseStyle.fromStoredName("DARK_OLED"))
        assertEquals(SkiMapBaseStyle.SATELLITE, SkiMapBaseStyle.fromStoredName("SATELLITE"))
    }
}
