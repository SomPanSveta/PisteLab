package app.pistelab.android.domain.engine

import java.util.Locale

/**
 * Major Android OEM families with distinct background-process / battery-optimization policies.
 */
enum class OemBatteryVendor {
    XIAOMI,
    SAMSUNG,
    HUAWEI_HONOR,
    ONEPLUS_OPPO_REALME,
    VIVO,
    GOOGLE_AOSP,
    OTHER
}

/**
 * UI localization key identifying which manufacturer-specific step-by-step battery tip to show.
 */
enum class BatteryGuidanceKey {
    XIAOMI,
    SAMSUNG,
    HUAWEI_HONOR,
    ONEPLUS_OPPO_REALME,
    VIVO,
    GENERIC
}

data class BatteryOptimizationAdvice(
    val vendor: OemBatteryVendor,
    val isAggressiveOemRiskHigh: Boolean,
    val guidanceKey: BatteryGuidanceKey
)

/**
 * Pure-domain advisor mapping normalized Android device `Build.MANUFACTURER` / `Build.BRAND`
 * identifiers to OEM background-killing risk and structured guidance keys.
 *
 * Contains zero `android.*` imports so it runs directly in local JVM unit tests.
 */
object BatteryOptimizationAdvisor {

    fun resolveVendor(
        manufacturer: String?,
        brand: String? = null
    ): OemBatteryVendor {
        val m = normalize(manufacturer)
        val b = normalize(brand)
        return resolveSingle(m) ?: resolveSingle(b) ?: OemBatteryVendor.OTHER
    }

    fun isHighRiskVendor(vendor: OemBatteryVendor): Boolean = when (vendor) {
        OemBatteryVendor.XIAOMI,
        OemBatteryVendor.SAMSUNG,
        OemBatteryVendor.HUAWEI_HONOR,
        OemBatteryVendor.ONEPLUS_OPPO_REALME,
        OemBatteryVendor.VIVO -> true

        OemBatteryVendor.GOOGLE_AOSP,
        OemBatteryVendor.OTHER -> false
    }

    fun guidanceKeyFor(vendor: OemBatteryVendor): BatteryGuidanceKey = when (vendor) {
        OemBatteryVendor.XIAOMI -> BatteryGuidanceKey.XIAOMI
        OemBatteryVendor.SAMSUNG -> BatteryGuidanceKey.SAMSUNG
        OemBatteryVendor.HUAWEI_HONOR -> BatteryGuidanceKey.HUAWEI_HONOR
        OemBatteryVendor.ONEPLUS_OPPO_REALME -> BatteryGuidanceKey.ONEPLUS_OPPO_REALME
        OemBatteryVendor.VIVO -> BatteryGuidanceKey.VIVO
        OemBatteryVendor.GOOGLE_AOSP,
        OemBatteryVendor.OTHER -> BatteryGuidanceKey.GENERIC
    }

    fun advise(
        manufacturer: String?,
        brand: String? = null
    ): BatteryOptimizationAdvice {
        val vendor = resolveVendor(manufacturer = manufacturer, brand = brand)
        return BatteryOptimizationAdvice(
            vendor = vendor,
            isAggressiveOemRiskHigh = isHighRiskVendor(vendor),
            guidanceKey = guidanceKeyFor(vendor)
        )
    }

    private fun normalize(raw: String?): String =
        raw?.trim()?.lowercase(Locale.ROOT).orEmpty()

    private fun resolveSingle(token: String): OemBatteryVendor? {
        if (token.isEmpty()) return null
        return when {
            token.contains("xiaomi") ||
                token.contains("redmi") ||
                token.contains("poco") ||
                token.contains("blackshark") ||
                token.contains("black shark") -> OemBatteryVendor.XIAOMI

            token.contains("samsung") -> OemBatteryVendor.SAMSUNG

            token.contains("huawei") ||
                token.contains("honor") -> OemBatteryVendor.HUAWEI_HONOR

            token.contains("oneplus") ||
                token.contains("one plus") ||
                token.contains("oppo") ||
                token.contains("realme") -> OemBatteryVendor.ONEPLUS_OPPO_REALME

            token.contains("vivo") ||
                token.contains("iqoo") -> OemBatteryVendor.VIVO

            token.contains("google") ||
                token.contains("pixel") ||
                token == "aosp" -> OemBatteryVendor.GOOGLE_AOSP

            else -> null
        }
    }
}
