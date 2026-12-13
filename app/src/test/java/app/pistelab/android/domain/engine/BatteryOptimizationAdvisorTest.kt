package app.pistelab.android.domain.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BatteryOptimizationAdvisorTest {

    @Test
    fun `maps Xiaomi, Redmi, POCO and BlackShark case-insensitively to XIAOMI`() {
        listOf(
            "Xiaomi" to "xiaomi",
            "XIAOMI" to "Redmi",
            "unknown" to "POCO",
            "  redmi  " to null,
            "Poco" to "",
            "BlackShark" to "blackshark",
            "Black Shark" to null
        ).forEach { (manufacturer, brand) ->
            val advice = BatteryOptimizationAdvisor.advise(manufacturer, brand)
            assertEquals(OemBatteryVendor.XIAOMI, advice.vendor, "Failed for ($manufacturer, $brand)")
            assertTrue(advice.isAggressiveOemRiskHigh)
            assertEquals(BatteryGuidanceKey.XIAOMI, advice.guidanceKey)
        }
    }

    @Test
    fun `maps Samsung devices to SAMSUNG with high risk and Samsung guidance`() {
        val advice = BatteryOptimizationAdvisor.advise("SAMSUNG", "samsung")
        assertEquals(OemBatteryVendor.SAMSUNG, advice.vendor)
        assertTrue(advice.isAggressiveOemRiskHigh)
        assertEquals(BatteryGuidanceKey.SAMSUNG, advice.guidanceKey)
    }

    @Test
    fun `maps Huawei and Honor devices to HUAWEI_HONOR`() {
        listOf(
            "HUAWEI" to "HUAWEI",
            "HONOR" to "HONOR",
            "unknown" to "Honor"
        ).forEach { (manufacturer, brand) ->
            val advice = BatteryOptimizationAdvisor.advise(manufacturer, brand)
            assertEquals(OemBatteryVendor.HUAWEI_HONOR, advice.vendor)
            assertTrue(advice.isAggressiveOemRiskHigh)
            assertEquals(BatteryGuidanceKey.HUAWEI_HONOR, advice.guidanceKey)
        }
    }

    @Test
    fun `maps OnePlus, OPPO and Realme devices to ONEPLUS_OPPO_REALME`() {
        listOf(
            "OnePlus" to "OnePlus",
            "OPPO" to "OPPO",
            "realme" to "realme",
            "unknown" to "Realme",
            "One Plus" to null
        ).forEach { (manufacturer, brand) ->
            val advice = BatteryOptimizationAdvisor.advise(manufacturer, brand)
            assertEquals(OemBatteryVendor.ONEPLUS_OPPO_REALME, advice.vendor)
            assertTrue(advice.isAggressiveOemRiskHigh)
            assertEquals(BatteryGuidanceKey.ONEPLUS_OPPO_REALME, advice.guidanceKey)
        }
    }

    @Test
    fun `maps vivo and iQOO devices to VIVO`() {
        listOf(
            "vivo" to "vivo",
            "VIVO" to "iQOO",
            "" to "iqoo"
        ).forEach { (manufacturer, brand) ->
            val advice = BatteryOptimizationAdvisor.advise(manufacturer, brand)
            assertEquals(OemBatteryVendor.VIVO, advice.vendor)
            assertTrue(advice.isAggressiveOemRiskHigh)
            assertEquals(BatteryGuidanceKey.VIVO, advice.guidanceKey)
        }
    }

    @Test
    fun `maps Google, Pixel and AOSP devices to GOOGLE_AOSP with low risk and generic guidance`() {
        listOf(
            "Google" to "google",
            "GOOGLE" to "Pixel",
            null to "pixel",
            "AOSP" to null
        ).forEach { (manufacturer, brand) ->
            val advice = BatteryOptimizationAdvisor.advise(manufacturer, brand)
            assertEquals(OemBatteryVendor.GOOGLE_AOSP, advice.vendor)
            assertFalse(advice.isAggressiveOemRiskHigh)
            assertEquals(BatteryGuidanceKey.GENERIC, advice.guidanceKey)
        }
    }

    @Test
    fun `maps unknown, blank and null OEM values to OTHER with generic guidance`() {
        listOf(
            "Sony" to "Sony",
            "motorola" to "motorola",
            "Fairphone" to "Fairphone",
            "" to "",
            null to null,
            "   " to "  "
        ).forEach { (manufacturer, brand) ->
            val advice = BatteryOptimizationAdvisor.advise(manufacturer, brand)
            assertEquals(OemBatteryVendor.OTHER, advice.vendor)
            assertFalse(advice.isAggressiveOemRiskHigh)
            assertEquals(BatteryGuidanceKey.GENERIC, advice.guidanceKey)
        }
    }
}
