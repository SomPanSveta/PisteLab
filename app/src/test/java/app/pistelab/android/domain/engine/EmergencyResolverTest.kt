package app.pistelab.android.domain.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EmergencyResolverTest {

    @Test
    fun `resolves exact mountain rescue numbers for all 8 required ski resorts`() {
        // 1. Jasná, Low Tatras (Slovakia) -> 18300 / 112
        val jasna = EmergencyResolver.resolve(latitude = 48.9714, longitude = 19.5806)
        assertEquals("SK", jasna.countryIsoCode)
        assertEquals("18300", jasna.primaryNumber)
        assertEquals("112", jasna.secondaryNumber)

        // 2. Špindlerův Mlýn, Krkonoše (Czechia) -> 1210 / 112
        val spindl = EmergencyResolver.resolve(latitude = 50.7264, longitude = 15.6083)
        assertEquals("CZ", spindl.countryIsoCode)
        assertEquals("1210", spindl.primaryNumber)
        assertEquals("112", spindl.secondaryNumber)

        // 3. Zakopane / Kuźnice (Poland) -> 985 / 112
        val zakopane = EmergencyResolver.resolve(latitude = 49.2992, longitude = 19.9496)
        assertEquals("PL", zakopane.countryIsoCode)
        assertEquals("985", zakopane.primaryNumber)
        assertEquals("112", zakopane.secondaryNumber)

        // 4. Zillertal / Mayrhofen & Hintertux (Austria) -> 140 / 112
        val zillertal = EmergencyResolver.resolve(latitude = 47.1667, longitude = 11.8667)
        assertEquals("AT", zillertal.countryIsoCode)
        assertEquals("140", zillertal.primaryNumber)
        assertEquals("112", zillertal.secondaryNumber)

        val hintertux = EmergencyResolver.resolve(latitude = 47.0720, longitude = 11.6750)
        assertEquals("AT", hintertux.countryIsoCode)
        assertEquals("140", hintertux.primaryNumber)

        // 5. Dolomites: Cortina d'Ampezzo & Val Gardena (Italy) -> 118 / 112
        val cortina = EmergencyResolver.resolve(latitude = 46.5405, longitude = 12.1357)
        assertEquals("IT", cortina.countryIsoCode)
        assertEquals("118", cortina.primaryNumber)
        assertEquals("112", cortina.secondaryNumber)

        val valGardena = EmergencyResolver.resolve(latitude = 46.5560, longitude = 11.7590)
        assertEquals("IT", valGardena.countryIsoCode)
        assertEquals("118", valGardena.primaryNumber)

        // 6. Zermatt (Switzerland) -> 1414 / 112
        val zermatt = EmergencyResolver.resolve(latitude = 46.0207, longitude = 7.7491)
        assertEquals("CH", zermatt.countryIsoCode)
        assertEquals("1414", zermatt.primaryNumber)
        assertEquals("112", zermatt.secondaryNumber)

        // 7. Aspen, Colorado (USA) -> 911 / 911
        val aspen = EmergencyResolver.resolve(latitude = 39.1911, longitude = -106.8175)
        assertEquals("US", aspen.countryIsoCode)
        assertEquals("911", aspen.primaryNumber)
        assertEquals("911", aspen.secondaryNumber)

        // 8. Niseko, Hokkaido (Japan) -> 110 / 119
        val niseko = EmergencyResolver.resolve(latitude = 42.8628, longitude = 140.6874)
        assertEquals("JP", niseko.countryIsoCode)
        assertEquals("110", niseko.primaryNumber)
        assertEquals("119", niseko.secondaryNumber)
    }

    @Test
    fun `resolves global ski regions and respects confirmedIsoCountryCode override and 112 fallback`() {
        // Chamonix (France) -> 112 / 15
        val chamonix = EmergencyResolver.resolve(latitude = 45.9237, longitude = 6.8694)
        assertEquals("FR", chamonix.countryIsoCode)
        assertEquals("112", chamonix.primaryNumber)
        assertEquals("15", chamonix.secondaryNumber)

        // Garmisch-Partenkirchen (Germany) -> 112
        val garmisch = EmergencyResolver.resolve(latitude = 47.4917, longitude = 11.0955)
        assertEquals("DE", garmisch.countryIsoCode)
        assertEquals("112", garmisch.primaryNumber)

        // Kranjska Gora (Slovenia) -> 112
        val kranjska = EmergencyResolver.resolve(latitude = 46.4845, longitude = 13.7857)
        assertEquals("SI", kranjska.countryIsoCode)
        assertEquals("112", kranjska.primaryNumber)

        // Sljeme / Medvednica & Platak (Croatia) -> 112 (HGSS)
        val sljeme = EmergencyResolver.resolve(latitude = 45.9000, longitude = 15.9500)
        assertEquals("HR", sljeme.countryIsoCode)
        assertEquals("112", sljeme.primaryNumber)
        assertEquals("HGSS", sljeme.serviceName)

        val platak = EmergencyResolver.resolve(latitude = 45.4300, longitude = 14.5700)
        assertEquals("HR", platak.countryIsoCode)
        assertEquals("112", platak.primaryNumber)
        assertEquals("HGSS", platak.serviceName)

        // Whistler (Canada) -> 911
        val whistler = EmergencyResolver.resolve(latitude = 50.1163, longitude = -122.9574)
        assertEquals("CA", whistler.countryIsoCode)
        assertEquals("911", whistler.primaryNumber)

        // Yongpyong (South Korea) -> 119 / 112
        val yongpyong = EmergencyResolver.resolve(latitude = 37.6451, longitude = 128.6808)
        assertEquals("KR", yongpyong.countryIsoCode)
        assertEquals("119", yongpyong.primaryNumber)

        // Chongli / Wanlong (China) -> 110 / 120
        val chongli = EmergencyResolver.resolve(latitude = 40.9756, longitude = 115.3970)
        assertEquals("CN", chongli.countryIsoCode)
        assertEquals("110", chongli.primaryNumber)
        assertEquals("120", chongli.secondaryNumber)

        // Perisher (Australia) -> 000 / 112
        val perisher = EmergencyResolver.resolve(latitude = -36.4045, longitude = 148.4113)
        assertEquals("AU", perisher.countryIsoCode)
        assertEquals("000", perisher.primaryNumber)

        // Queenstown / Remarkables (New Zealand) -> 111 / 112
        val queenstown = EmergencyResolver.resolve(latitude = -45.0550, longitude = 168.8150)
        assertEquals("NZ", queenstown.countryIsoCode)
        assertEquals("111", queenstown.primaryNumber)

        // Valle Nevado (Chile) vs Cerro Catedral Bariloche (Argentina)
        val chile = EmergencyResolver.resolve(latitude = -33.3547, longitude = -70.2494)
        assertEquals("CL", chile.countryIsoCode)
        assertEquals("131", chile.primaryNumber)

        val argentina = EmergencyResolver.resolve(latitude = -41.1667, longitude = -71.4500)
        assertEquals("AR", argentina.countryIsoCode)
        assertEquals("911", argentina.primaryNumber)

        // Online Geocoder override on border ridge
        val geocoderOverride = EmergencyResolver.resolve(
            latitude = 49.2320,
            longitude = 19.9817,
            confirmedIsoCountryCode = "PL"
        )
        assertEquals("PL", geocoderOverride.countryIsoCode)
        assertEquals("985", geocoderOverride.primaryNumber)

        // Unknown / null GPS -> international 112 fallback
        val unknown = EmergencyResolver.resolve(latitude = null, longitude = null)
        assertEquals("112", unknown.primaryNumber)
        assertEquals("112", unknown.secondaryNumber)
    }
}
