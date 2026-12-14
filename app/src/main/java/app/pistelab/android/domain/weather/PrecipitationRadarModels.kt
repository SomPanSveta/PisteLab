package app.pistelab.android.domain.weather

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Single animated precipitation radar frame with epoch timestamp (seconds) and MapLibre raster
 * tile URL template. Pure Kotlin model (zero `android.*` imports).
 */
@Serializable
data class RadarFrame(
    val timestampEpochSec: Long,
    val tileUrlTemplate: String
)

/**
 * Timeline of recent RainViewer precipitation radar frames ready for MapLibre raster overlay
 * playback. Pure Kotlin model (zero `android.*` imports).
 */
@Serializable
data class PrecipitationRadarTimeline(
    val fetchedAtEpochMs: Long,
    val host: String,
    val frames: List<RadarFrame>,
    val isStale: Boolean = false
)

/**
 * Pure-Kotlin parser for the public RainViewer weather maps JSON endpoint
 * (`https://api.rainviewer.com/public/weather-maps.json`).
 */
object RainViewerRadarParser {

    const val MAX_PAST_FRAMES = 8

    private val parserJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Serializable
    private data class RainViewerResponseDto(
        val host: String? = null,
        val radar: RainViewerRadarDto? = null
    )

    @Serializable
    private data class RainViewerRadarDto(
        val past: List<RainViewerFrameDto> = emptyList()
    )

    @Serializable
    private data class RainViewerFrameDto(
        val time: Long? = null,
        val path: String? = null
    )

    fun parseWeatherMapsJson(
        rawJson: String,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<PrecipitationRadarTimeline> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty RainViewer weather-maps JSON payload"))
        }

        val dto = runCatching {
            parserJson.decodeFromString(RainViewerResponseDto.serializer(), trimmed)
        }.getOrElse { return Result.failure(it) }

        val cleanHost = dto.host?.trim()?.trimEnd('/').orEmpty()
        if (cleanHost.isEmpty() || (!cleanHost.startsWith("https://") && !cleanHost.startsWith("http://"))) {
            return Result.failure(IllegalArgumentException("Missing or invalid RainViewer host"))
        }

        val pastFrames = dto.radar?.past.orEmpty()
            .mapNotNull { frame ->
                val time = frame.time ?: return@mapNotNull null
                val rawPath = frame.path?.trim().orEmpty()
                if (time <= 0L || rawPath.isEmpty()) return@mapNotNull null
                val cleanPath = "/" + rawPath.trimStart('/')
                RadarFrame(
                    timestampEpochSec = time,
                    tileUrlTemplate = "$cleanHost$cleanPath/256/{z}/{x}/{y}/2/1_1.png"
                )
            }
            .sortedBy { it.timestampEpochSec }
            .distinctBy { it.timestampEpochSec }
            .takeLast(MAX_PAST_FRAMES)

        if (pastFrames.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid past radar frames in RainViewer payload"))
        }

        return Result.success(
            PrecipitationRadarTimeline(
                fetchedAtEpochMs = fetchedAtEpochMs,
                host = cleanHost,
                frames = pastFrames,
                isStale = false
            )
        )
    }
}
