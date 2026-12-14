package app.pistelab.android.domain.italy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ItalianWeatherParsersTest {

    @Test
    fun `OdhSouthTyrolStationParser parses Mobility v2 SI wind and cm-to-m snow`() {
        val payload = """
            {
              "data": [
                {
                  "scode": "BZ001",
                  "sname": "Kronplatz Summit",
                  "sorigin": "SIAG",
                  "sactive": true,
                  "scoordinate": {"x": 11.9577, "y": 46.7391},
                  "tname": "air-temperature",
                  "tunit": "°C",
                  "mvalidtime": "2026-12-14 10:00:00.000+0000",
                  "mvalue": -6.5
                },
                {
                  "scode": "BZ001",
                  "sname": "Kronplatz Summit",
                  "sorigin": "SIAG",
                  "sactive": true,
                  "scoordinate": {"x": 11.9577, "y": 46.7391},
                  "tname": "wind-speed",
                  "tunit": "m/s",
                  "mvalidtime": "2026-12-14 10:00:00.000+0000",
                  "mvalue": 12.4
                },
                {
                  "scode": "BZ001",
                  "sname": "Kronplatz Summit",
                  "sorigin": "SIAG",
                  "sactive": true,
                  "scoordinate": {"x": 11.9577, "y": 46.7391},
                  "tname": "snow-level",
                  "tunit": "cm",
                  "mvalidtime": "2026-12-14 10:00:00.000+0000",
                  "mvalue": 85.0
                },
                {
                  "scode": "T0405",
                  "sname": "Passo Rolle",
                  "sorigin": "meteotrentino",
                  "sactive": true,
                  "scoordinate": {"x": 11.7812, "y": 46.2272},
                  "tname": "snow_depth",
                  "tunit": "cm",
                  "mvalidtime": "2026-12-14 10:00:00.000+0000",
                  "mvalue": 110.0
                }
              ]
            }
        """.trimIndent()

        val result = OdhSouthTyrolStationParser.parseMobilityLatest(
            jsonPayload = payload,
            elevationByCode = mapOf("BZ001" to 2275, "T0405" to 1984)
        ).getOrThrow()

        assertEquals(2, result.size)
        val bz = result["BZ001"]!!
        assertEquals(ItalyWeatherSource.ODH_SOUTH_TYROL, bz.source)
        assertEquals(2275, bz.elevationMeters)
        assertEquals(-6.5f, bz.temperatureC!!, 0.01f)
        assertEquals(12.4f, bz.windSpeedMps!!, 0.01f)
        assertEquals(0.85f, bz.snowDepthMeters!!, 0.001f)

        val tn = result["T0405"]!!
        assertEquals(ItalyWeatherSource.METEO_TRENTINO, tn.source)
        assertEquals(1984, tn.elevationMeters)
        assertEquals(1.10f, tn.snowDepthMeters!!, 0.001f)
    }

    @Test
    fun `OdhSouthTyrolStationParser parses Tourism Measuringpoint and MeteoTrentino XML`() {
        val tourismJson = """
            {
              "Items": [
                {
                  "Id": "MP1",
                  "Active": true,
                  "Shortname": "1.600 m - Falzeben",
                  "GpsInfo": [{"Latitude": 46.6663, "Longitude": 11.2415, "Altitude": 1640.0}],
                  "SnowHeight": "45",
                  "newSnowHeight": "12",
                  "Temperature": "-3.5",
                  "LastUpdate": "2026-12-14T08:00:00+01:00"
                }
              ]
            }
        """.trimIndent()

        val mpMap = OdhSouthTyrolStationParser.parseTourismMeasuringPoints(tourismJson).getOrThrow()
        val mp = mpMap.values.single()
        assertEquals(1640, mp.elevationMeters)
        assertEquals(0.45f, mp.snowDepthMeters!!, 0.001f)
        assertEquals(0.12f, mp.newSnow24hMeters!!, 0.001f)
        assertEquals(-3.5f, mp.temperatureC!!, 0.01f)

        val fieldsJson = """
            {"listacampineve":[{"codice":"23MC","nome":"MADONNA DI CAMPIGLIO","quota":2015,"lat":46.227,"lon":10.801}]}
        """.trimIndent()
        val fields = OdhSouthTyrolStationParser.parseMeteoTrentinoSnowFieldsList(fieldsJson).getOrThrow()

        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <ArrayOfRilievo_neve>
              <rilievo_neve>
                <dataMis>14/12/2026 00:00:00</dataMis>
                <codStaz>23MC</codStaz>
                <oraDB>900</oraDB>
                <ta>-5 </ta>
                <hs>072</hs>
                <hn>015</hn>
              </rilievo_neve>
            </ArrayOfRilievo_neve>
        """.trimIndent()

        val snowObs = OdhSouthTyrolStationParser.parseMeteoTrentinoSnowObservationsXml(xml, fields).getOrThrow()
        val obs = snowObs["23MC"]!!
        assertEquals(2015, obs.elevationMeters)
        assertEquals(-5f, obs.temperatureC!!, 0.01f)
        assertEquals(0.72f, obs.snowDepthMeters!!, 0.001f)
        assertEquals(0.15f, obs.newSnow24hMeters!!, 0.001f)
    }

    @Test
    fun `VdaCentroFunzionaleStationParser converts kmh to mps and cm to m and picks latest tick`() {
        val anagCsv = """
            IDRETE,CODSTAZ,DENOMINAZIONE,LAT,LON,TIPO,ISTAT,COMUNE,PROVINCIA,SIGLA_PROVINCIA,REGIONE,QUOTA
            "VDA",1040,"Bionaz - Place Moulin",45.8997,7.49137,"THPVN","02007010","Bionaz","Aosta","AO","Valle d'Aosta",1979
        """.trimIndent()
        val specs = VdaCentroFunzionaleStationParser.parseStationRegistryCsv(anagCsv).getOrThrow()

        val datiCsv = """
            IDRETE,CODSTAZ,DATA,ORA,T,RH,P_1H,P_3H,P_6H,P_12H,P_24H,VV,DD,VVR,DDR,HS,I,I_STATO
            "VDA","1040",2026-12-14,08:00,-4.0,70,0,0,0,0,0,36.0,270,72.0,275,120,,0
            "VDA","1040",2026-12-14,08:30,-3.2,68,0,0,0,0,0,54.0,280,90.0,285,125,,0
        """.trimIndent()

        val readings = VdaCentroFunzionaleStationParser.parseStationDataCsv(datiCsv, specs).getOrThrow()
        val r = readings["1040"]!!
        assertEquals(ItalyWeatherSource.VDA_CENTRO_FUNZIONALE, r.source)
        assertEquals(1979, r.elevationMeters)
        assertEquals(-3.2f, r.temperatureC!!, 0.01f)
        assertEquals(68, r.relativeHumidityPct)
        assertEquals(15.0f, r.windSpeedMps!!, 0.01f) // 54 km/h / 3.6
        assertEquals(25.0f, r.windGustMps!!, 0.01f)  // 90 km/h / 3.6
        assertEquals(280f, r.windDirectionDeg!!, 0.01f)
        assertEquals(1.25f, r.snowDepthMeters!!, 0.001f) // 125 cm / 100
    }

    @Test
    fun `ArpaLombardiaStationParser filters VA status rejects -999 sentinel and keeps SI mps`() {
        val regJson = """
            [
              {"idsensore":"101","tipologia":"Temperatura","unit_dimisura":"°C","idstazione":"50","nomestazione":"Livigno Monte Mine","quota":"2430","provincia":"SO","storico":"N","lng":"10.1357","lat":"46.5386"},
              {"idsensore":"102","tipologia":"Velocità Vento","unit_dimisura":"m/s","idstazione":"50","nomestazione":"Livigno Monte Mine","quota":"2430","provincia":"SO","storico":"N","lng":"10.1357","lat":"46.5386"},
              {"idsensore":"103","tipologia":"Altezza Neve","unit_dimisura":"cm","idstazione":"50","nomestazione":"Livigno Monte Mine","quota":"2430","provincia":"SO","storico":"N","lng":"10.1357","lat":"46.5386"},
              {"idsensore":"104","tipologia":"Temperatura","unit_dimisura":"°C","idstazione":"50","nomestazione":"Old","quota":"2430","provincia":"SO","storico":"S","lng":"10.1357","lat":"46.5386"}
            ]
        """.trimIndent()
        val sensors = ArpaLombardiaStationParser.parseSensorRegistry(regJson).getOrThrow()
        assertEquals(3, sensors.size) // storico="S" filtered out

        val valJson = """
            [
              {"idsensore":"101","data":"2026-12-14T10:00:00.000","valore":"-999","stato":"VA"},
              {"idsensore":"101","data":"2026-12-14T09:50:00.000","valore":"-7.4","stato":"VA"},
              {"idsensore":"102","data":"2026-12-14T10:00:00.000","valore":"8.5","stato":"VA"},
              {"idsensore":"103","data":"2026-12-14T10:00:00.000","valore":"140","stato":"VA"},
              {"idsensore":"103","data":"2026-12-14T10:10:00.000","valore":"999","stato":"NA"}
            ]
        """.trimIndent()

        val readings = ArpaLombardiaStationParser.parseSensorValues(
            valJson,
            sensors.associateBy { it.sensorId }
        ).getOrThrow()

        val r = readings["50"]!!
        assertEquals(ItalyWeatherSource.ARPA_LOMBARDIA, r.source)
        assertEquals(2430, r.elevationMeters)
        assertEquals(-7.4f, r.temperatureC!!, 0.01f)
        assertEquals(8.5f, r.windSpeedMps!!, 0.01f)
        assertEquals(1.40f, r.snowDepthMeters!!, 0.001f)
    }

    @Test
    fun `ArpaPiemonteStationParser converts kmh wind and cm snow to SI`() {
        val anagJson = """
            [{"station_code":"001","name":"COLLE LOMBARDA","lat":44.2078,"lng":7.14778,"province_code":"CN","quote":2305.0}]
        """.trimIndent()
        val specs = ArpaPiemonteStationParser.parseStationRegistry(anagJson).getOrThrow()

        val dataJson = """
            {
              "data": [
                {"station_code":"001","date":"2026-12-14T09:00:00+01:00","air_temperature":-2.5,"humidity":45,"wind":18.0,"wind_direction":110,"gust_of_wind":36.0,"snow_height":65}
              ]
            }
        """.trimIndent()
        val readings = ArpaPiemonteStationParser.parseStationData(dataJson, specs).getOrThrow()
        val r = readings["001"]!!
        assertEquals(ItalyWeatherSource.ARPA_PIEMONTE, r.source)
        assertEquals(2305, r.elevationMeters)
        assertEquals(-2.5f, r.temperatureC!!, 0.01f)
        assertEquals(5.0f, r.windSpeedMps!!, 0.01f)
        assertEquals(10.0f, r.windGustMps!!, 0.01f)
        assertEquals(0.65f, r.snowDepthMeters!!, 0.001f)
        assertNotNull(r.windDirectionDeg)
        assertNull(r.pressureHpa)
        assertTrue(r.observedAtEpochMs > 0L)
    }
}
