# Architektúra aplikácie PisteLab (`v0.22.0`)

## 1. Architektonické princípy
- **Clean Architecture + MVI + 2 moduly (`:app` a `:wear`):** Prísne oddelenie čistej Kotlin doménovej vrstvy (`domain/` bez akýchkoľvek `android.*` importov), dátovej vrstvy (`data/`) a Jetpack Compose prezentačnej vrstvy (`ui/`), doplnené o samostatný Wear OS modul `:wear` zdieľajúci rovnaký `applicationId` (`app.pistelab.android`) pre Wearable Data Layer.
- **SI jednotky v jadre, lokalizácia v UI:** Všetky výpočty a Room entity pracujú výlučne v SI (`m`, `m/s`, `°C`, `degrees`, `hPa`) a surových OSM tagoch; konverzie do metrických/imperiálnych jednotiek (vrátane `cm`/`in` pre sneženie) a EU/US/JP farieb prebiehajú cez `UnitFormatter` a `PisteDifficultyMapper`.
- **Stabilita schémy Room DB (`version = 1`):** Schéma databázy sa udržiava spätne kompatibilná vo verzii `1` bez deštruktívnych migrácií (6 zimných disciplín využíva textový stĺpec `mode`, doplnkové metadáta ako fotky dňa, pripnuté strediská predpovede, cloud backup DataStore a live status DataStore sú uložené oddelene).
- **100 % bez API kľúčov out-of-the-box:** Všetky mapové podklady (OpenFreeMap, OpenTopoMap, OpenStreetMap, Esri Satellite, AWS Terrarium DEM, OpenSnowMap / Waymarked Trails), počasie & 10-dňová predpoveď snehu (Open-Meteo), Slovakia, Czechia, Austria, Germany, Switzerland & Italy Live Packs (113 živých SK+CZ+AT+DE+CH+IT zdrojov v 114 predvoľbách: Intermaps Live, ODH South Tyrol CC0, Swiss & Italian Native, SK+CZ+AT TMR, SkiResort ČERNÁ HORA – PEC Data Hub v2, SK/CZ/DE HTML/JSON, Vrátna `holidayinfo.sk`; SHMÚ stanice & okresné výstrahy 1.–3. stupňa, RainViewer animovaný zrážkový radar, ČHMÚ, GeoSphere Austria TAWES, LWD Tirol, LWD Bayern, DWD Open Data, SLF IMIS, MeteoSwiss, ODH South Tyrol, MeteoTrentino, Centro Funzionale Valle d'Aosta, ARPA Lombardia & ARPA Piemonte horské stanice; HZS `laviny.sk`, HS ČR, 7-spolkové rakúske, bavorské `DE-BY`, švajčiarske WSL SLF a talianske Euregio/AINEVA/Livigno EAWS/ALBINA lavínové bulletiny; 200+ živých webkamier), Overpass OSM, automatická cloudová záloha (SAF/WebDAV bez proprietárnych SDK), Strava Web Upload aj E2EE živé skupiny (`ntfy.sh` + AES-256-GCM) fungujú ihneď bez nastavovania kľúčov.

---

## 2. Štruktúra balíkov (`app.pistelab.android`)

```text
app.pistelab.android/
├── data/
│   ├── backup/
│   │   ├── AutoBackupWorker.kt           # WorkManager (24h periodický + 30s debounced) cloud backup scheduler
│   │   ├── AutoCloudBackupManager.kt     # SAF File, SAF Folder (3-snapshot rotácia) & HTTPS WebDAV prenos/obnova
│   │   └── AutoCloudBackupRepository.kt  # Izolovaný DataStore + Keystore AES-256-GCM heslo pre WebDAV
│   ├── export/
│   │   ├── GpxSessionImporter.kt         # Dávkový (batch) import .gpx & binárnych .fit s detekciou duplicít
│   │   ├── PublicGpxExporter.kt          # Ukladanie do Downloads/PisteLab/ a zdieľanie cez FileProvider
│   │   ├── ReplayVideoExporter.kt        # Čistý Android SDK (MediaCodec + MediaMuxer) 9:16 MP4 export
│   │   ├── SeasonBackupManager.kt        # Streamovaný export celej sezóny do .zip a bezstratový merge import
│   │   └── SkiCardGenerator.kt           # Renderovanie zdieľateľných Ski Kariet (9:16 Story & 4:5 Post)
│   ├── health/
│   │   └── HealthConnectManager.kt       # Idempotentný zápis & auto-sync pre 6 disciplín do Health Connect
│   ├── local/                            # Room DB v1 (Sessions, TrackPoints, Segments, OsmAreaCache), DataStore
│   ├── map/
│   │   ├── HistoryMapThumbnailRepository.kt # OpenTopoMap + OSM + OpenSnowMap/lokálne OSM náhľady (2-tier cache v3)
│   │   ├── PmTilesClient.kt / PmTilesInterceptor.kt # HTTP Range čítačka pre voliteľné OpenSkiData PMTiles v3
│   │   └── TerrariumDemElevationSampler.kt  # Perzistentná offline cache AWS Terrarium DEM dlaždíc (z13–14)
│   ├── remote/
│   │   ├── austria/                      # AustriaWeatherRepository (31 staníc GeoSphere TAWES, 266 staníc LWD Tirol, 7-spolkové ALBINA/EAWS bulletiny)
│   │   ├── czechia/                      # ChmuWeatherRepository (24 staníc ČHMÚ) & HsCzAvalancheRepository (HS ČR EAWS)
│   │   ├── germany/                      # GermanyWeatherRepository (20 LWD Bayern + 13 DWD POI CSV) & GermanyAvalancheRepository (DE-BY EAWS)
│   │   ├── group/                        # Zero-config AES-256-GCM E2EE relay (ntfy.sh) + Meet-up/statusy/rebríček
│   │   ├── italy/                        # ItalyWeatherRepository (1 000+ staníc: ODH/MeteoTrentino, VdA, ARPA Lombardia/Piemonte) & ItalyAvalancheRepository (Euregio/AINEVA/Livigno, 119 mikroregiónov)
│   │   ├── offline/                      # 1-klik offline sťahovanie strediska (MapLibre + DEM + Overpass OSM)
│   │   ├── osm/                          # Multi-mirror Overpass klient, OsmPisteMatchingService, ResortExplorerRepository
│   │   ├── regional/                     # RegionalMountainDataCoordinator (zjednotená SK + CZ + AT + DE + CH + IT orchestrácia staníc, lavín a webkamier)
│   │   ├── slovakia/                     # ShmuWeatherRepository (20 staníc + okresné výstrahy 1.–3. st.), HzsAvalancheRepository (SK-01..SK-08), WebcamPreviewRepository (36 SK kamier)
│   │   ├── status/                       # ResortLiveStatusRepository (113 SK+CZ+AT+DE+CH+IT zdrojov: Intermaps, ODH CC0, Swiss/Italian Native, TMR, Data Hub v2, SK/CZ/DE HTML/JSON, Vrátna holidayinfo.sk, OSM)
│   │   ├── strava/                       # Asistovaný Strava Web Upload + voliteľný Strava OAuth2 Direct API
│   │   ├── switzerland/                  # SwitzerlandWeatherRepository (207 SLF IMIS + 160 MeteoSwiss SwissMetNet) & SwitzerlandAvalancheRepository (WSL SLF 133 CH-* regiónov)
│   │   ├── update/                       # 1-klik In-App APK Self-Updater (SHA-256 overenie + FileProvider install)
│   │   ├── weather/                      # Open-Meteo historické počasie, 10-dňová SnowForecastRepository & geocoding
│   │   ├── SessionEnrichmentCoordinator.kt # Serializované obohatenie (mutex per sessionId)
│   │   └── SessionEnrichmentWorker.kt    # WorkManager (NetworkType.CONNECTED) pre odložené obohatenie po offline dni
│   ├── repository/                       # Room, DataStore & SessionPhotoRepository (filesDir/session_photos/)
│   ├── sensor/                           # FusedLocation + GNSS L1/L5, Barometer, IMU, BLE HR, NetworkStatus, Endurance, FGS, TTS
│   └── wear/
│       ├── WearDataLayerBridge.kt        # GMS-safe bridge live telemetrie, 6 disciplín & HR z hodiniek
│       ├── WearPhoneListenerService.kt   # Prijíma príkazy, tep a /pistelab/standalone_session/* Asset z hodiniek
│       └── WearStandaloneSessionIngester.kt # Dekódovanie GZIP + Geoid/DEM/TrimProcessor Physics v2 + ACK
├── domain/                               # Čistý Kotlin (0 android.* importov, iba SI jednotky)
│   ├── austria/                          # AustrianResortCatalog (24 AT stredísk), AustrianStationsAndWebcams (31 GeoSphere + 35+ webkamier), GeoSphereTawesParser, LwdSnowStationParser, AustrianAvalancheCatalog (AT-02..AT-08)
│   ├── backup/                           # AutoBackupModels, AutoBackupPolicy & WebDAV URL validácia
│   ├── czechia/                          # CzechResortCatalog (12 CZ stredísk), CzechStationsAndWebcams (24 ČHMÚ), ChmuWeatherParser, HsCzAvalancheParser, CzechAvalancheRegion
│   ├── engine/                           # ElevationFilter, SegmentationEngine (6 disciplín), MetricsCalculator,
│   │                                     # TrimProcessor, SessionMerger, LiveCarDriveDetector, LivePisteMatcher,
│   │                                     # LiveCurrentRunTracker, TurnAnalyzer, OsmPisteMatcher, GhostComparator,
│   │                                     # DayPisteAndLiftSummaryCalculator, HeartRateZoneCalculator,
│   │                                     # SeasonStatsCalculator, SessionPhotoMatcher, GroupRoomCrypto,
│   │                                     # QrMatrixGenerator, EmergencyResolver, GeoidModel, BatteryOptimizationAdvisor
│   ├── export/                           # GpxGenerator/GpxParser, FitGenerator/FitParser, SeasonBackupArchiveCodec
│   ├── germany/                          # GermanResortCatalog (18 DE stredísk), GermanStationsAndWebcams (20 LWD Bayern + 13 DWD + 40 webkamier), LwdBayernStationParser, DwdPoiCsvParser, GermanAvalancheCatalog (DE-BY-11..60)
│   ├── health/                           # HealthConnectRecordMapper (6 disciplín & MET tabuľka)
│   ├── italy/                            # ItalianResortCatalog (25 IT stredísk), ItalianStationsAndWebcams (1 000+ staníc + 50 webkamier), ItalianWeatherParsers, ItalianAvalancheCatalog (119 mikroregiónov)
│   ├── model/                            # Kanonické doménové modely (SI, 6 SkiMode, 8 GearCategory)
│   ├── regional/                         # RegionalResortCatalog (114 SK+CZ+AT+DE+CH+IT stredísk = 15 SK + 12 CZ + 24 AT + 18 DE + 20 CH + 25 IT, All/SK/CZ/AT/DE/CH/IT filter) & zdieľaný EawsCaamlv6AvalancheParser
│   ├── repository/                       # Rozhrania repozitárov
│   ├── resort/                           # ResortExplorerCalculator & modely dokončenia zjazdoviek/lanoviek
│   ├── season/                           # SeasonPassportCalculator & RFC 4180 SeasonCsvExporter
│   ├── slovakia/                         # SlovakResortCatalog (15/15 živých SK stredísk + 20 SHMÚ staníc + 36 webkamier), ShmuWeatherParser, SHMÚ okresné výstrahy, Chopok Link Guard, HzsAvalancheParser
│   ├── status/                           # BuiltInLiveFeedTarget (113 zdrojov = 15 SK + 11 CZ + 24 AT + 18 DE + 20 CH + 25 IT), IntermapsResortStatusParser, SwissNativeResortStatusParser, ItalianNativeResortStatusParser, SkiResortDataHubParser, TmrResortStatusParser, SlovakHtmlResortStatusParser, CzechHtmlResortStatusParser, GermanHtmlResortStatusParser & OSM Way ID / DE matcher
│   ├── switzerland/                      # SwissResortCatalog (20 CH stredísk), SwissStationsAndWebcams (207 SLF IMIS + 160 MeteoSwiss + 40 webkamier), SlfImisStationParser, MeteoSwissStationParser, SwissAvalancheCatalog (133 CH-* mikroregiónov)
│   ├── wear/                             # WearSyncCodec & WearStandaloneSessionCodec (NDJSON+CSV+GZIP)
│   └── weather/                          # SnowForecastCalculator (10 dní, nočný/denný sneh, 0 °C, vietor)
├── ui/
│   ├── compare/                          # Ghost Overlay porovnanie 2 jázd + sektorová mapa
│   ├── detail/                           # Detail dňa, profil výšky/rýchlosti/tepu, Top zjazdovky & lanovky, HR zóny, EXIF fotky
│   ├── forecast/                         # 10-dňová horská predpoveď snehu + okamžité vyhľadávanie v 114 strediskách (obľúbené & naposledy zobrazené prvé) + Canvas graf
│   ├── group/                            # 4. karta navigácie: „Kde ste?“ živá mapa, Meet-up Pin, statusy, rebríček
│   ├── history/                          # História dní, rozpad podľa disciplín, Personal Bests, OpenTopoMap náhľady
│   ├── i18n/                             # UiText, UnitFormatter (vrátane cm/in), PisteDifficultyMapper, SkiModeUiMapper
│   ├── map/                              # MapLibre Native, jednotný hárok Vrstvy mapy (3 tlačidlá na mape: Vycentrovať, Vrstvy, Celá obrazovka), Live Status, čakacie doby, RainViewer radar, Tap-to-Inspect
│   ├── navigation/                       # Typovo bezpečná Compose Navigation + pistelab:// deep linky
│   ├── onboarding/                       # Úvodný 3-krokový sprievodca & OEM ochrana batérie/GPS
│   ├── replay/                           # Animovaný 2D/3D Replay Flyover & 9:16 MP4 export
│   ├── resort/                           # Prieskumník strediska (% dokončenia zjazdoviek/lanoviek + mapa)
│   ├── season/                           # Sezónny pas, mapa stredísk s % odznakmi, zimný kalendár & CSV export
│   ├── settings/                         # 4 rozbaľovacie skupiny (Mapa a zobrazenie; Záznam, hodinky a bezpečnosť; Záloha, offline a integrácie; Aplikácia, aktualizácie a podpora)
│   ├── slovakia/                         # Regionálne SK+CZ+AT+DE+CH+IT UI mappery & Bento karty (All/SK/CZ/AT/DE/CH/IT filter, SHMÚ/ČHMÚ/GeoSphere/LWD/DWD/SLF/MeteoSwiss/ODH/MeteoTrentino/VdA/ARPA stanice, EAWS ružica, Webkamery)
│   ├── sos/                              # Vysoko-kontrastná offline SOS karta Horskej služby
│   ├── status/                           # Spodný hárok ResortLiveStatusSheet s okamžitým vyhľadávaním v 114 strediskách (obľúbené & naposledy zobrazené prvé) a filtrom All/SK/CZ/AT/DE/CH/IT
│   ├── theme/                            # Svetlý aj čistý OLED tmavý režim + adaptívna typografia
│   ├── tracking/                         # Zjednodušený 1-klik Pre-Start s pilom Disciplína a výbava, Live HUD / Mapa, GPS diagnostika, Pocket Lock, 10x simulátor
│   └── trim/                             # Nedeštruktívne orezanie záznamu
└── widget/                               # 4x2 widget na plochu & Quick Settings dlaždica

wear/src/main/java/app/pistelab/wear/     # Samostatná Wear OS aplikácia (minSdk = 30, standalone="true")
├── data/                                 # WearSyncCodec, WearStandaloneSessionCodec, WearStandaloneStore, WearStandaloneMetricsTracker
├── service/                              # WearStandaloneTrackingService (1 Hz GPS FGS + barometer + HR) & WearWatchListenerService
├── tile/                                 # PisteLabWearTileService (ProtoLayout Tile)
└── ui/                                   # WearMainScreen (OLED #000000: Companion + Samostatný GPS záznam na hodinkách)
```

---

## 3. Dátový model (Room Entities — DB `version = 1`)

### `SkiSessionEntity`
```kotlin
@Entity(tableName = "ski_sessions")
data class SkiSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val resortName: String? = null,
    val mode: String = "ALPINE",          // "ALPINE" | "SNOWBOARD" | "TELEMARK" | "SKITOUR" | "CROSS_COUNTRY" | "SNOWSHOE"
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long?,
    val isRecording: Boolean,

    // Časové a vzdialenostné metriky
    val skiDistanceMeters: Double = 0.0,
    val liftDistanceMeters: Double = 0.0,
    val totalDescentMeters: Double = 0.0,
    val totalAscentMeters: Double = 0.0,
    val skiDurationMs: Long = 0L,
    val liftDurationMs: Long = 0L,
    val queueDurationMs: Long = 0L,       // Čas prestáty v radoch na lanovku
    val idleDurationMs: Long = 0L,        // Čas na chate / prestávky mimo radu

    // Rýchlosť, výška, sklon, dynamika
    val maxSpeedMps: Float = 0f,
    val avgSkiSpeedMps: Float = 0f,
    val maxAltitudeMeters: Double = 0.0,
    val minAltitudeMeters: Double = 0.0,
    val maxSlopeDeg: Float = 0f,
    val avgSlopeDeg: Float = 0f,
    val maxLateralG: Float? = null,
    val totalTurns: Int? = null,
    val runCount: Int = 0,

    // Kontext počasia a snehu (Open-Meteo + užívateľský štítok, SI jednotky)
    val peakTempC: Float? = null,
    val valleyTempC: Float? = null,
    val windSpeedMps: Float? = null,
    val weatherCode: Int? = null,         // WMO kód z Open-Meteo
    val snowConditionTag: String? = null, // "CORDUROY", "ICE", "POWDER", "CHOPPY", "SLUSH"

    // Rozpad vzdialenosti podľa OSM obťažnosti (v metroch)
    val easyDistanceMeters: Double = 0.0,         // Modrá / zelená
    val intermediateDistanceMeters: Double = 0.0, // Červená
    val advancedDistanceMeters: Double = 0.0,     // Čierna
    val freerideDistanceMeters: Double = 0.0,     // Mimo zjazdovky / nezaradené

    // Integrácie a Trim
    val stravaActivityId: Long? = null,
    val gearId: String? = null,
    val trimStartTimeMs: Long? = null,
    val trimEndTimeMs: Long? = null,
    val suggestedTrimEndTimeMs: Long? = null
)
```

### `TrackPointEntity`
```kotlin
@Entity(
    tableName = "track_points",
    foreignKeys = [ForeignKey(
        entity = SkiSessionEntity::class,
        parentColumns = ["id"],
        childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("sessionId"), Index("timestampEpochMs")]
)
data class TrackPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val timestampEpochMs: Long,
    val latitude: Double,
    val longitude: Double,
    val gpsAltitudeMeters: Double,
    val fusedAltitudeMeters: Double,
    val horizontalAccuracyMeters: Float,
    val speedMps: Float,
    val bearingDeg: Float,
    val pressureHpa: Float?,
    val verticalSpeedMps: Float,
    val slopeDeg: Float,
    val lateralG: Float? = null,          // Špičkové bočné preťaženie v danom 1s okne (nie raw 50Hz!)
    val rawState: String,                 // "SKIING", "SKINNING", "LIFT", "QUEUE", "IDLE", "UNKNOWN"
    val segmentId: String? = null,
    val heartRateBpm: Int? = null         // BLE HR pás (0x180D) alebo importovaný GPX/FIT tep
)
```

### `SessionSegmentEntity`
```kotlin
@Entity(
    tableName = "session_segments",
    foreignKeys = [ForeignKey(
        entity = SkiSessionEntity::class,
        parentColumns = ["id"],
        childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("sessionId")]
)
data class SessionSegmentEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val orderIndex: Int,
    val runNumber: Int?,
    val type: String,                     // "SKIING", "SKINNING", "LIFT", "QUEUE", "IDLE"
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long,
    val pausedDurationMs: Long = 0L,      // Krátke mikro-pauzy (< 45 s) vylúčené z čistého času zjazdu
    val distanceMeters: Double,
    val startAltitudeMeters: Double? = null,
    val endAltitudeMeters: Double? = null,
    val elevationGainMeters: Double,
    val elevationLossMeters: Double,
    val maxSpeedMps: Float,
    val avgSpeedMps: Float,
    val maxSlopeDeg: Float,
    val avgSlopeDeg: Float,

    // OSM Map-Matching metadáta
    val osmFeatureId: String? = null,     // ID zjazdovky/lanovky pre párovanie Ghost Overlay
    val featureName: String? = null,      // napr. "14 Familienabfahrt" alebo "A1 Gondola"
    val pisteDifficulty: String? = null,  // "novice", "easy", "intermediate", "advanced", "freeride"

    // Technika oblúkov (IMU agregácia za celý zjazd)
    val turnCount: Int? = null,
    val leftTurnCount: Int? = null,
    val rightTurnCount: Int? = null,
    val maxLateralG: Float? = null,
    val avgTurnDurationSec: Float? = null,
    val turnSymmetryPct: Float? = null    // 100 % = perfektná rovnováha ľavých a pravých oblúkov
)
```

### `OsmAreaCacheEntity` (Lokálna cache zjazdoviek strediska)
```kotlin
@Entity(tableName = "osm_area_cache")
data class OsmAreaCacheEntity(
    @PrimaryKey val areaKey: String,      // napr. zaokrúhlený bounding box strediska
    val fetchedAtEpochMs: Long,
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
    val geoJsonPayload: String            // Geometrie tratí, lanoviek a relácií (platnosť 30 dní)
)
```

### Doplnkové lokálne úložiská mimo Room DB
- **EXIF fotky dňa:** JSON sidecar súbory v `filesDir/session_photos/<sessionId>.json` (`SessionPhotoPin`).
- **Pripnuté strediská & cache predpovede snehu:** `filesDir/favorite_resorts.json` + 2-hodinová JSON cache v `cacheDir/snow_forecast_cache/`.
- **Živý stav lanoviek a zjazdoviek:** 10-minútová pamäťová + disková cache v `cacheDir/live_status_cache/` (vrátane TMR snehu a čakania) a izolovaný DataStore `pistelab_live_status_prefs` (vylúčený z Android Auto Backup).
- **Slovakia, Czechia, Austria, Germany, Switzerland & Italy Live Packs cache (SHMÚ/ČHMÚ/GeoSphere/LWD Tirol/LWD Bayern/DWD/SLF IMIS/MeteoSwiss/ODH/MeteoTrentino/VdA/ARPA, HZS/HS ČR/AT/DE-BY/CH SLF/IT Euregio & AINEVA EAWS, Webkamery):** Disková + pamäťová cache v `cacheDir/slovakia_live_cache/`, `cacheDir/czechia_live_cache/`, `cacheDir/austria_live_cache/`, `cacheDir/germany_live_cache/`, `cacheDir/switzerland_live_cache/` a `cacheDir/italy_live_cache/` (5–15 min meteorologické stanice a webkamery, 24 h registre staníc, 1 h lavínový bulletin) s offline stale fallbackom a automatickým polnočným (UTC/CET) prechodom.
- **Automatická cloudová záloha:** Izolovaný DataStore `pistelab_cloud_backup_prefs` (vylúčený z Android Auto Backup) s AES-256-GCM šifrovaným heslom WebDAV v Android Keystore.
- **Samostatné záznamy z hodiniek (`:wear`):** Odolné inkrementálne NDJSON súbory v `filesDir/standalone_sessions/<sessionId>.ndjson` na hodinkách a GZIP `Asset` prenos cez `/pistelab/standalone_session/<id>` s ACK potvrdením `/pistelab/standalone_ack`.
- **Offline DEM reliéf:** Perzistentné AWS Terrarium PNG dlaždice v `noBackupFilesDir/terrarium_dem_tiles/`.
- **Náhľady máp v Histórii & Ghost Compare:** 2-úrovňová pamäťová `LruCache` + disková cache v `cacheDir/history_map_thumbs_v3/` a `cacheDir/history_map_tiles_v3/`.
- **Aktívna 24h skupina:** Perzistencia kódu miestnosti, mena a stabilného ID člena v `SharedPreferences` (`pistelab_group_room_prefs`).
- **Používateľské nastavenia a výbava:** Jetpack `DataStore Preferences` + citlivé Strava tokeny šifrované v Android Keystore (AES-256-GCM).
