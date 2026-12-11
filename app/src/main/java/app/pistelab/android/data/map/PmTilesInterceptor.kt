package app.pistelab.android.data.map

import java.util.Locale
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * Intercepts MapLibre Native vector tile requests targeting the virtual PMTiles host
 * (`https://pmtiles.local/ski/{z}/{x}/{y}.pbf`) and serves uncompressed Mapbox Vector Tiles (MVT)
 * streamed via HTTP `Range` requests through [PmTilesClient].
 */
class PmTilesInterceptor(
    private val pmTilesClientProvider: () -> PmTilesClient?
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.url.host.equals(VIRTUAL_HOST, ignoreCase = true)) {
            return chain.proceed(request)
        }

        val coords = parseSkiTilePath(request.url.encodedPath)
            ?: return buildEmptyResponse(request, code = 404, message = "Invalid PMTiles path")

        val client = pmTilesClientProvider()
            ?: return buildEmptyResponse(request, code = 204, message = "PMTiles unconfigured")

        return try {
            when (val result = client.getTile(coords.first, coords.second, coords.third)) {
                is PmTilesTileResult.Hit -> {
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Type", MVT_CONTENT_TYPE)
                        .header("Cache-Control", "public, max-age=86400")
                        .body(result.mvtBytes.toResponseBody(MVT_MEDIA_TYPE))
                        .build()
                }

                PmTilesTileResult.Empty -> {
                    buildEmptyResponse(request, code = 204, message = "No Content")
                }
            }
        } catch (e: Exception) {
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(503)
                .message(e.message ?: "PMTiles fetch failed")
                .body(ByteArray(0).toResponseBody(MVT_MEDIA_TYPE))
                .build()
        }
    }

    private fun buildEmptyResponse(request: okhttp3.Request, code: Int, message: String): Response {
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(message)
            .body(ByteArray(0).toResponseBody(MVT_MEDIA_TYPE))
            .build()
    }

    companion object {
        const val VIRTUAL_HOST = "pmtiles.local"
        const val VIRTUAL_SKI_TILE_TEMPLATE = "https://pmtiles.local/ski/{z}/{x}/{y}.pbf"
        private const val MVT_CONTENT_TYPE = "application/x-protobuf"
        private val MVT_MEDIA_TYPE = MVT_CONTENT_TYPE.toMediaType()
        private val TILE_PATH_REGEX = Regex("""^/ski/(\d+)/(\d+)/(\d+)\.pbf$""", RegexOption.IGNORE_CASE)

        fun parseSkiTilePath(encodedPath: String): Triple<Int, Int, Int>? {
            val match = TILE_PATH_REGEX.matchEntire(encodedPath.lowercase(Locale.ROOT)) ?: return null
            val z = match.groupValues[1].toIntOrNull() ?: return null
            val x = match.groupValues[2].toIntOrNull() ?: return null
            val y = match.groupValues[3].toIntOrNull() ?: return null
            return Triple(z, x, y)
        }
    }
}
