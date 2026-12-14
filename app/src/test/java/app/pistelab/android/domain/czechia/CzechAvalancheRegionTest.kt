package app.pistelab.android.domain.czechia

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CzechAvalancheRegionTest {

    @Test
    fun `parses official Czech EAWS region codes case-insensitively`() {
        assertEquals(CzechAvalancheRegion.CZ_04, CzechAvalancheRegion.fromCode("CZ-04"))
        assertEquals(CzechAvalancheRegion.CZ_06, CzechAvalancheRegion.fromCode(" cz-06 "))
        assertEquals(CzechAvalancheRegion.CZ_07, CzechAvalancheRegion.fromCode("CZ-07"))
        assertNull(CzechAvalancheRegion.fromCode("SK-05"))
        assertNull(CzechAvalancheRegion.fromCode(""))
        assertNull(CzechAvalancheRegion.fromCode(null))
    }

    @Test
    fun `resolves monitored Czech avalanche ranges and returns null for non-avalanche ranges`() {
        // Monitored avalanche ranges
        assertEquals(CzechAvalancheRegion.CZ_04, CzechAvalancheRegion.resolveForCoordinate(50.725, 15.609)) // Špindlerův Mlýn
        assertEquals(CzechAvalancheRegion.CZ_04, CzechAvalancheRegion.resolveForCoordinate(50.692, 15.734)) // Pec pod Sněžkou
        assertEquals(CzechAvalancheRegion.CZ_04, CzechAvalancheRegion.resolveForCoordinate(50.649, 15.752)) // Černá hora
        assertEquals(CzechAvalancheRegion.CZ_06, CzechAvalancheRegion.resolveForCoordinate(50.083, 17.230)) // Praděd
        assertEquals(CzechAvalancheRegion.CZ_06, CzechAvalancheRegion.resolveForCoordinate(50.151, 16.833)) // Dolní Morava / Králický Sněžník
        assertEquals(CzechAvalancheRegion.CZ_06, CzechAvalancheRegion.resolveForCoordinate(50.098, 17.119)) // Kouty nad Desnou
        assertEquals(CzechAvalancheRegion.CZ_07, CzechAvalancheRegion.resolveForCoordinate(49.546, 18.448)) // Lysá hora
        assertEquals(CzechAvalancheRegion.CZ_07, CzechAvalancheRegion.resolveForCoordinate(49.442, 18.454)) // Ski Bílá

        // Non-avalanche Czech mountain ranges MUST return null
        assertNull(CzechAvalancheRegion.resolveForCoordinate(50.396, 12.968)) // Klínovec (Krušné hory)
        assertNull(CzechAvalancheRegion.resolveForCoordinate(48.641, 14.222)) // Lipno (Šumava)
        assertNull(CzechAvalancheRegion.resolveForCoordinate(49.068, 13.615)) // Churáňov (Šumava)
        assertNull(CzechAvalancheRegion.resolveForCoordinate(50.793, 15.142)) // Bedřichov (Jizerské hory)
        assertNull(CzechAvalancheRegion.resolveForCoordinate(50.733, 14.985)) // Ještěd
        assertNull(CzechAvalancheRegion.resolveForCoordinate(50.303, 16.352)) // Deštné (Orlické hory)

        // Outside mountain ranges / Slovakia / invalid coords
        assertNull(CzechAvalancheRegion.resolveForCoordinate(50.0755, 14.4378)) // Prague
        assertNull(CzechAvalancheRegion.resolveForCoordinate(48.9438, 19.5924)) // Jasná (SK)
        assertNull(CzechAvalancheRegion.resolveForCoordinate(Double.NaN, 15.7))
        assertNull(CzechAvalancheRegion.resolveForCoordinate(null, null))
    }

    @Test
    fun `station catalog and Variant B webcams have unique IDs HTTPS URLs and accurate helpers`() {
        val stations = CzechStationsAndWebcams.ALL_CHMU_STATIONS
        assertEquals(24, stations.size)
        assertEquals(stations.size, CzechStationsAndWebcams.CHMU_STATIONS_BY_WSI.size)

        // Mountain range detection
        assertTrue(CzechStationsAndWebcams.isInCzechMountains(50.725, 15.609)) // Špindlerův Mlýn
        assertTrue(CzechStationsAndWebcams.isInCzechMountains(50.396, 12.968)) // Klínovec
        assertTrue(CzechStationsAndWebcams.isInCzechMountains(48.641, 14.222)) // Lipno
        assertFalse(CzechStationsAndWebcams.isInCzechMountains(50.0755, 14.4378)) // Prague
        assertFalse(CzechStationsAndWebcams.isInCzechMountains(48.9438, 19.5924)) // Jasná SK

        // Preferred WSI resolution preserves order
        val preferred = CzechStationsAndWebcams.resolveChmuStations(
            preferredWsis = listOf(
                CzechStationsAndWebcams.STATION_LUCNI_BOUDA.stationWsi,
                CzechStationsAndWebcams.STATION_SNEZKA.stationWsi
            )
        )
        assertEquals(
            listOf(
                CzechStationsAndWebcams.STATION_LUCNI_BOUDA.stationWsi,
                CzechStationsAndWebcams.STATION_SNEZKA.stationWsi
            ),
            preferred.map { it.stationWsi }
        )

        // GPS proximity resolution around Klínovec picks Klínovec first
        val nearKlinovec = CzechStationsAndWebcams.resolveChmuStations(
            latitude = 50.396,
            longitude = 12.968,
            maxCount = 2
        )
        assertEquals(2, nearKlinovec.size)
        assertEquals(CzechStationsAndWebcams.STATION_KLINOVEC.stationWsi, nearKlinovec.first().stationWsi)

        // Webcams all use HTTPS and Holidayinfo attribution detector works accurately
        assertTrue(CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID.isNotEmpty())
        CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID.values.flatten().forEach { cam ->
            assertTrue(cam.previewImageUrl.startsWith("https://"), "Non-HTTPS webcam: ${cam.previewImageUrl}")
            assertTrue(cam.webPageUrl.startsWith("https://"), "Non-HTTPS webpage: ${cam.webPageUrl}")
        }
        assertTrue(CzechStationsAndWebcams.hasHolidayinfoWebcams(CzechStationsAndWebcams.WEBCAMS_SPINDLERUV_MLYN))
        assertTrue(CzechStationsAndWebcams.hasChmuWebcams(CzechStationsAndWebcams.WEBCAMS_SPINDLERUV_MLYN))
        assertFalse(CzechStationsAndWebcams.hasHolidayinfoWebcams(CzechStationsAndWebcams.WEBCAMS_DOLNI_MORAVA))
        assertTrue(CzechStationsAndWebcams.hasChmuWebcams(CzechStationsAndWebcams.WEBCAMS_DOLNI_MORAVA))
    }
}
