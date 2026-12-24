package app.pistelab.android.domain.common

import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * Shared pure-Kotlin `kotlinx.serialization.json` primitive extractors used across live status,
 * weather station, and EAWS avalanche parsers.
 */
object JsonFieldSupport {

    val LenientJson: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun JsonObject.stringField(key: String): String? =
        (this[key] as? JsonPrimitive)
            ?.contentOrNull
            ?.trim()
            ?.takeIf {
                it.isNotEmpty() &&
                    !it.equals("null", ignoreCase = true) &&
                    it != "-" &&
                    it != "--"
            }

    fun JsonObject.firstNonBlankString(vararg keys: String): String? {
        for (key in keys) {
            stringField(key)?.let { return it }
        }
        return null
    }

    fun JsonObject.doubleField(key: String): Double? =
        stringField(key)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() }

    fun JsonObject.floatField(key: String): Float? =
        stringField(key)?.replace(',', '.')?.toFloatOrNull()?.takeIf { it.isFinite() }

    fun JsonObject.intField(key: String): Int? =
        doubleField(key)?.roundToInt()

    fun JsonObject.booleanField(key: String): Boolean? {
        val prim = this[key] as? JsonPrimitive ?: return null
        prim.booleanOrNull?.let { return it }
        return when (prim.contentOrNull?.trim()?.lowercase()) {
            "true", "1", "yes" -> true
            "false", "0", "no" -> false
            else -> null
        }
    }
}
