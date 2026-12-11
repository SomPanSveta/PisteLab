package app.pistelab.android.ui.sos

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SosOfflineLookupTest {

    @Test
    fun `finds nearest LineString piste even when preceded by Polygon and malformed feature`() {
        val geoJson = """
            {
              "type": "FeatureCollection",
              "features": [
                {
                  "type": "Feature",
                  "properties": { "name": "Far Resort Area" },
                  "geometry": {
                    "type": "Polygon",
                    "coordinates": [[[19.100, 48.100], [19.110, 48.100], [19.110, 48.110], [19.100, 48.100]]]
                  }
                },
                {
                  "type": "Feature",
                  "properties": { "name": "Broken Feature" },
                  "geometry": {
                    "type": "LineString",
                    "coordinates": "invalid-not-an-array"
                  }
                },
                {
                  "type": "Feature",
                  "properties": { "name": "1a Pretekarska" },
                  "geometry": {
                    "type": "LineString",
                    "coordinates": [[19.5830, 48.9440], [19.5835, 48.9445]]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = findNearestPisteNameInGeoJson(
            geoJsonPayload = geoJson,
            latitude = 48.9441,
            longitude = 19.5831
        )

        assertEquals("1a Pretekarska", result)
    }

    @Test
    fun `supports MultiLineString cached piste geometry`() {
        val geoJson = """
            {
              "type": "FeatureCollection",
              "features": [
                {
                  "type": "Feature",
                  "properties": { "piste:name": "Majova" },
                  "geometry": {
                    "type": "MultiLineString",
                    "coordinates": [
                      [[19.5000, 48.9000], [19.5010, 48.9010]],
                      [[19.5830, 48.9440], [19.5836, 48.9446]]
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = findNearestPisteNameInGeoJson(
            geoJsonPayload = geoJson,
            latitude = 48.9442,
            longitude = 19.5832
        )

        assertEquals("Majova", result)
    }

    @Test
    fun `returns null when all cached pistes exceed max distance`() {
        val geoJson = """
            {
              "type": "FeatureCollection",
              "features": [
                {
                  "type": "Feature",
                  "properties": { "name": "Distant Run" },
                  "geometry": {
                    "type": "LineString",
                    "coordinates": [[19.9000, 49.2000], [19.9050, 49.2050]]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = findNearestPisteNameInGeoJson(
            geoJsonPayload = geoJson,
            latitude = 48.9441,
            longitude = 19.5831,
            maxDistanceMeters = 300.0
        )

        assertNull(result)
    }
}
