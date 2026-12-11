package app.pistelab.android.ui.i18n

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import app.pistelab.android.R
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.ResolvedPisteColorScheme
import java.util.Locale

enum class OsmPisteDifficulty(val osmTag: String) {
    NOVICE("novice"),
    EASY("easy"),
    INTERMEDIATE("intermediate"),
    ADVANCED("advanced"),
    EXPERT("expert"),
    FREERIDE("freeride"),
    UNKNOWN("unknown");

    companion object {
        fun fromOsmTag(rawTag: String?): OsmPisteDifficulty {
            val normalized = rawTag?.trim()?.lowercase(Locale.ROOT) ?: return UNKNOWN
            return entries.firstOrNull { it.osmTag == normalized } ?: UNKNOWN
        }
    }
}

enum class PisteMarkerShape {
    CIRCLE,
    SQUARE,
    DIAMOND,
    DIAMOND_EXCLAMATION,
    DOUBLE_DIAMOND,
    DASHED_DIAMOND,
    TRIANGLE
}

@Immutable
data class PisteVisualSpec(
    val difficulty: OsmPisteDifficulty,
    val scheme: ResolvedPisteColorScheme,
    val fillColor: Color,
    val strokeColor: Color?,
    val chartColor: Color,
    val lightMapColor: Color,
    val shape: PisteMarkerShape,
    val label: UiText
)

/**
 * Maps raw OSM `piste:difficulty` tags stored in Room (`novice`, `easy`, `intermediate`,
 * `advanced`, `expert`, `freeride`, `unknown`) to regional OLED-safe colors and colorblind-safe
 * marker shapes per `docs/I18N_SPEC.md` Section 4.
 */
object PisteDifficultyMapper {

    val PisteGreen = Color(0xFF22C55E)
    val PisteBlue = Color(0xFF3B82F6)
    val PisteRed = Color(0xFFEF4444)
    val PisteBlackOledFill = Color(0xFF1F2937)
    val PisteBlackOledStroke = Color(0xFFF9FAFB)
    val PisteBlackOledChart = Color(0xFFE5E7EB)
    val PisteBlackLightMap = Color(0xFF111827)
    val PisteFreerideOrange = Color(0xFFF97316)
    val PisteUnknownSlate = Color(0xFF6B7280)

    private val ALPINE_BLUE_NOVICE_COUNTRIES = setOf("AT", "SK", "CZ", "DE", "IT", "CH", "SI")
    private val NORTH_AMERICA_AND_OCEANIA_COUNTRIES = setOf("US", "CA", "AU", "NZ")

    fun resolveColorScheme(
        preference: PisteColorScheme,
        latitude: Double? = null,
        longitude: Double? = null,
        fallbackLocale: Locale = Locale.getDefault()
    ): ResolvedPisteColorScheme {
        return when (preference) {
            PisteColorScheme.EUROPE -> ResolvedPisteColorScheme.EUROPE
            PisteColorScheme.NORTH_AMERICA -> ResolvedPisteColorScheme.NORTH_AMERICA
            PisteColorScheme.JAPAN -> ResolvedPisteColorScheme.JAPAN
            PisteColorScheme.AUTO_BY_GPS -> resolveSchemeByGpsOrLocale(
                latitude = latitude,
                longitude = longitude,
                fallbackLocale = fallbackLocale
            )
        }
    }

    fun map(
        rawOsmTag: String?,
        schemePreference: PisteColorScheme = PisteColorScheme.AUTO_BY_GPS,
        latitude: Double? = null,
        longitude: Double? = null,
        countryCodeHint: String? = null,
        fallbackLocale: Locale = Locale.getDefault()
    ): PisteVisualSpec {
        val difficulty = OsmPisteDifficulty.fromOsmTag(rawOsmTag)
        val resolvedScheme = resolveColorScheme(
            preference = schemePreference,
            latitude = latitude,
            longitude = longitude,
            fallbackLocale = fallbackLocale
        )
        return mapResolved(
            difficulty = difficulty,
            scheme = resolvedScheme,
            countryCodeHint = countryCodeHint ?: fallbackLocale.country
        )
    }

    fun mapResolved(
        difficulty: OsmPisteDifficulty,
        scheme: ResolvedPisteColorScheme,
        countryCodeHint: String? = null
    ): PisteVisualSpec {
        val label = labelFor(difficulty)
        val normalizedCountry = countryCodeHint?.uppercase(Locale.ROOT).orEmpty()

        return when (difficulty) {
            OsmPisteDifficulty.NOVICE -> {
                val color = if (
                    scheme == ResolvedPisteColorScheme.EUROPE &&
                    normalizedCountry in ALPINE_BLUE_NOVICE_COUNTRIES
                ) {
                    PisteBlue
                } else {
                    PisteGreen
                }
                PisteVisualSpec(
                    difficulty = difficulty,
                    scheme = scheme,
                    fillColor = color,
                    strokeColor = null,
                    chartColor = color,
                    lightMapColor = color,
                    shape = PisteMarkerShape.CIRCLE,
                    label = label
                )
            }

            OsmPisteDifficulty.EASY -> {
                val color = when (scheme) {
                    ResolvedPisteColorScheme.EUROPE -> PisteBlue
                    ResolvedPisteColorScheme.NORTH_AMERICA,
                    ResolvedPisteColorScheme.JAPAN -> PisteGreen
                }
                PisteVisualSpec(
                    difficulty = difficulty,
                    scheme = scheme,
                    fillColor = color,
                    strokeColor = null,
                    chartColor = color,
                    lightMapColor = color,
                    shape = PisteMarkerShape.CIRCLE,
                    label = label
                )
            }

            OsmPisteDifficulty.INTERMEDIATE -> {
                val (color, shape) = when (scheme) {
                    ResolvedPisteColorScheme.EUROPE -> PisteRed to PisteMarkerShape.CIRCLE
                    ResolvedPisteColorScheme.NORTH_AMERICA -> PisteBlue to PisteMarkerShape.SQUARE
                    ResolvedPisteColorScheme.JAPAN -> PisteRed to PisteMarkerShape.SQUARE
                }
                PisteVisualSpec(
                    difficulty = difficulty,
                    scheme = scheme,
                    fillColor = color,
                    strokeColor = null,
                    chartColor = color,
                    lightMapColor = color,
                    shape = shape,
                    label = label
                )
            }

            OsmPisteDifficulty.ADVANCED -> {
                PisteVisualSpec(
                    difficulty = difficulty,
                    scheme = scheme,
                    fillColor = PisteBlackOledFill,
                    strokeColor = PisteBlackOledStroke,
                    chartColor = PisteBlackOledChart,
                    lightMapColor = PisteBlackLightMap,
                    shape = PisteMarkerShape.DIAMOND,
                    label = label
                )
            }

            OsmPisteDifficulty.EXPERT -> {
                val shape = when (scheme) {
                    ResolvedPisteColorScheme.EUROPE -> PisteMarkerShape.DIAMOND_EXCLAMATION
                    ResolvedPisteColorScheme.NORTH_AMERICA,
                    ResolvedPisteColorScheme.JAPAN -> PisteMarkerShape.DOUBLE_DIAMOND
                }
                PisteVisualSpec(
                    difficulty = difficulty,
                    scheme = scheme,
                    fillColor = PisteBlackOledFill,
                    strokeColor = PisteBlackOledStroke,
                    chartColor = PisteBlackOledChart,
                    lightMapColor = PisteBlackLightMap,
                    shape = shape,
                    label = label
                )
            }

            OsmPisteDifficulty.FREERIDE -> {
                val (stroke, shape) = when (scheme) {
                    ResolvedPisteColorScheme.EUROPE,
                    ResolvedPisteColorScheme.JAPAN -> null to PisteMarkerShape.DASHED_DIAMOND
                    ResolvedPisteColorScheme.NORTH_AMERICA -> PisteBlackOledFill to PisteMarkerShape.TRIANGLE
                }
                PisteVisualSpec(
                    difficulty = difficulty,
                    scheme = scheme,
                    fillColor = PisteFreerideOrange,
                    strokeColor = stroke,
                    chartColor = PisteFreerideOrange,
                    lightMapColor = PisteFreerideOrange,
                    shape = shape,
                    label = label
                )
            }

            OsmPisteDifficulty.UNKNOWN -> {
                PisteVisualSpec(
                    difficulty = difficulty,
                    scheme = scheme,
                    fillColor = PisteUnknownSlate,
                    strokeColor = null,
                    chartColor = PisteUnknownSlate,
                    lightMapColor = PisteUnknownSlate,
                    shape = PisteMarkerShape.CIRCLE,
                    label = label
                )
            }
        }
    }

    fun labelFor(difficulty: OsmPisteDifficulty): UiText {
        val resId = when (difficulty) {
            OsmPisteDifficulty.NOVICE -> R.string.piste_difficulty_novice
            OsmPisteDifficulty.EASY -> R.string.piste_difficulty_easy
            OsmPisteDifficulty.INTERMEDIATE -> R.string.piste_difficulty_intermediate
            OsmPisteDifficulty.ADVANCED -> R.string.piste_difficulty_advanced
            OsmPisteDifficulty.EXPERT -> R.string.piste_difficulty_expert
            OsmPisteDifficulty.FREERIDE -> R.string.piste_difficulty_freeride
            OsmPisteDifficulty.UNKNOWN -> R.string.piste_difficulty_unknown
        }
        return UiText.StringResource(resId)
    }

    private fun resolveSchemeByGpsOrLocale(
        latitude: Double?,
        longitude: Double?,
        fallbackLocale: Locale
    ): ResolvedPisteColorScheme {
        if (latitude != null && longitude != null) {
            return when {
                isJapan(latitude, longitude) -> ResolvedPisteColorScheme.JAPAN
                isNorthAmerica(latitude, longitude) || isAustraliaOrNewZealand(latitude, longitude) -> {
                    ResolvedPisteColorScheme.NORTH_AMERICA
                }
                else -> ResolvedPisteColorScheme.EUROPE
            }
        }
        val country = fallbackLocale.country.uppercase(Locale.ROOT)
        return when {
            country == "JP" -> ResolvedPisteColorScheme.JAPAN
            country in NORTH_AMERICA_AND_OCEANIA_COUNTRIES -> ResolvedPisteColorScheme.NORTH_AMERICA
            else -> ResolvedPisteColorScheme.EUROPE
        }
    }

    private fun isJapan(lat: Double, lon: Double): Boolean {
        val honshuKyushuShikoku = lat in 30.0..41.6 && lon in 130.0..142.5
        val hokkaido = lat in 41.3..46.0 && lon in 139.0..146.5
        return honshuKyushuShikoku || hokkaido
    }

    private fun isNorthAmerica(lat: Double, lon: Double): Boolean {
        return lat in 14.0..84.0 && lon in -170.0..-50.0
    }

    private fun isAustraliaOrNewZealand(lat: Double, lon: Double): Boolean {
        return lat in -50.0..-10.0 && lon in 112.0..180.0
    }
}
