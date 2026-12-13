# Architektúra aplikácie PisteLab (`v0.10.0`)

## 1. Architektonické princípy
- **Clean Architecture + MVI:** Prísne oddelenie čistej Kotlin doménovej vrstvy (`domain/` bez akýchkoľvek `android.*` importov), dátovej vrstvy (`data/`) a Jetpack Compose prezentačnej vrstvy (`ui/`).
- **SI jednotky v jadre, lokalizácia v UI:** Všetky výpočty a Room entity pracujú výlučne v SI (`m`, `m/s`, `°C`, `degrees`, `hPa`) a surových OSM tagoch; konverzie do metrických/imperiálnych jednotiek a EU/US/JP farieb prebiehajú cez `UnitFormatter` a `PisteDifficultyMapper`.
- **Stabilita schémy Room DB (`version = 1`):** Schéma databázy sa udržiava spätne kompatibilná vo verzii `1` bez deštruktívnych migrácií; doplnkové metadáta (napr. pripnuté EXIF fotky dňa v `filesDir/session_photos/<sessionId>.json`, preferencie výbavy v DataStore, aktívna 24h skupina v `SharedPreferences`) sú uložené oddelene.
- **100 % bez API kľúčov out-of-the-box:** Všetky mapové podklady (OpenFreeMap, OpenTopoMap, OpenStreetMap, Esri Satellite, AWS Terrarium DEM, OpenSnowMap / Waymarked Trails), počasie (Open-Meteo), Overpass OSM, Strava Web Upload aj E2EE živé skupiny (`ntfy.sh` + AES-256-GCM) fungujú ihneď bez nastavovania kľúčov.

---

## 2. Štruktúra balíkov (`app.pistelab.android`)

```text
app.pistelab.android/
├── data/
│   ├── backup/
│   │   └── SeasonBackupManager.kt        # Prenosný export celej sezóny do .zip a bezstratový merge import
│   ├── export/
│   │   ├── GpxSessionImporter.kt         # Dávkový (batch) import .gpx & binárnych .fit s detekciou duplicít
│   │   ├── PublicGpxExporter.kt          # Ukladanie do Downloads/PisteLab/ a zdieľanie cez FileProvider
│   │   └── SkiCardGenerator.kt           # Renderovanie zdieľateľných Ski Kariet (9:16 Story & 4:5 Post)
│   ├── local/                            # Room DB v1 (Sessions, TrackPoints, Segments, OsmAreaCache), DataStore
│   ├── map/
│   │   ├── HistoryMapThumbnailRepository.kt # OpenTopoMap + OSM + OpenSnowMap/lokálne OSM náhľady (2-tier cache v3)
│   │   ├── PmTilesClient.kt / PmTilesInterceptor.kt # HTTP Range čítačka pre voliteľné OpenSkiData PMTiles v3
│   │   └── TerrariumDemElevationSampler.kt  # Perzistentná offline cache AWS Terrarium DEM dlaždíc (z13–14)
│   ├── remote/
│   │   ├── group/
│   │   │   └── HttpGroupLocationRepository.kt # Zero-config AES-256-GCM E2EE relay (ntfy.sh) + voliteľný REST backend
│   │   ├── offline/
│   │   │   └── ResortOfflineManager.kt   # 1-klik offline sťahovanie strediska (MapLibre + DEM + Overpass OSM)
│   │   ├── osm/
│   │   │   ├── OverpassApiClient.kt      # Multi-mirror Overpass klient + parent route=piste relácie
│   │   │   └── OsmPisteMatchingService.kt
│   │   ├── strava/                       # Asistovaný Strava Web Upload + voliteľný Strava OAuth2 Direct API
│   │   ├── weather/                      # Open-Meteo hodinové historické počasie (vrchol/dolina, bez API kľúča)
│   │   ├── SessionEnrichmentCoordinator.kt # Serializované obohatenie (mutex per sessionId)
│   │   └── SessionEnrichmentWorker.kt    # WorkManager (NetworkType.CONNECTED) pre odložené obohatenie po offline dni
│   ├── repository/                       # Room, DataStore & SessionPhotoRepository (filesDir/session_photos/)
│   └── sensor/
│       ├── LocationDataSource.kt         # FusedLocation + živá GNSS L1/L5 diagnostika + foreground preview
│       ├── BarometerDataSource.kt        # TYPE_PRESSURE barometrický výškomer
│       ├── ImuDataSource.kt              # Akcelerometer + Rotačný vektor (aktívny len pri SKIING) + ZUPT
│       ├── BleHeartRateDataSource.kt     # Natívny Bluetooth LE HR pás (0x180D / 0x2A37)
│       ├── EnduranceMonitor.kt           # Cold-Weather Endurance Mode pre celodennú výdrž v mraze
│       ├── TrackingForegroundService.kt  # Perzistentná foreground služba s adaptívnym vzorkovaním
│       ├── TrackingSessionController.kt  # Centrálny koordinátor živého záznamu, widgetu, QS dlaždice a skupiny
│       └── VoiceAnnouncer.kt             # Android TTS (dynamický jazyk aplikácie) s AudioFocus duckingom
├── domain/
│   ├── engine/                           # Čistý Kotlin (0 android.* importov, iba SI jednotky)
│   │   ├── AvalancheSlopeClassifier.kt   # Lavínové sklonové pásma (30°+) a skialp VAM (m/h)
│   │   ├── DayEfficiencyCalculator.kt    # Rozpad efektivity dňa (Skiing / Lift / Queue / Break)
│   │   ├── DayPisteAndLiftSummaryCalculator.kt # Top zjazdovky & lanovky + priradenie QUEUE -> LIFT čakania
│   │   ├── ElevationFilter.kt            # Baro+GPS+DEM fúzia, cliff rejection a 3D speed guard
│   │   ├── EmergencyResolver.kt          # Offline GPS -> lokálne číslo Horskej služby
│   │   ├── GeoidModel.kt                 # EGM96 korekcia elipsoidálnej GPS výšky na nadmorskú výšku MSL
│   │   ├── GhostComparator.kt            # Normalizácia 2 jázd podľa výšky (5 m mriežka) + sektorové GPS body
│   │   ├── GroupRoomCrypto.kt            # AES-256-GCM E2EE šifrovanie a SHA-256 téma pre 24h skupiny
│   │   ├── HeartRateZoneCalculator.kt    # 5 tepových zón (Z1–Z5) + priemer lyžovanie vs. lanovka
│   │   ├── MetricsCalculator.kt          # Peak-to-Trough hysterézia, 3s vyhladené maximum, čisté priemery
│   │   ├── OsmPisteMatcher.kt            # Map-matching segmentov na OSM zjazdovky a lanovky
│   │   ├── QrMatrixGenerator.kt          # Čistý Kotlin ISO/IEC 18004 QR generátor pre pozvánky do skupiny
│   │   ├── SeasonStatsCalculator.kt      # Sezónne agregácie + Personal Bests (rekordy)
│   │   ├── SegmentationEngine.kt         # 5-stavový automat (SKIING, SKINNING, LIFT, QUEUE, IDLE)
│   │   ├── SessionPhotoMatcher.kt        # Párovanie fotiek podľa EXIF GPS (<= 2.5 km) alebo času (<= 15 min)
│   │   ├── TrackDecimator.kt             # RDP a LTTB decimácia pre plynulé grafy a mapy
│   │   ├── TrimProcessor.kt              # Nedeštruktívny orez záznamu s kompletným prepočtom
│   │   └── TurnAnalyzer.kt               # Spracovanie IMU okna -> oblúky, G-force, L/P symetria
│   ├── export/
│   │   ├── FitParser.kt                  # Binárny Garmin/Wahoo .fit parser (FIT 1.0/2.0, dev fields, HR)
│   │   ├── GpxGenerator.kt               # GPX 1.1 export + PisteLab extensions + Garmin TrackPointExtension v2
│   │   └── GpxParser.kt                  # Streamovací SAX GPX parser + sub-sekundový filter šumu
│   ├── model/                            # Kanonické doménové modely (SI)
│   └── repository/                       # Rozhrania repozitárov
├── ui/
│   ├── compare/                          # Ghost Overlay porovnanie 2 jázd + sektorová mapa
│   ├── detail/                           # Detail dňa, SessionExportDelegate, SessionStravaDelegate,
│   │                                     # profil výšky/rýchlosti/tepu, Top zjazdovky & lanovky, HR zóny, EXIF fotky
│   ├── group/                            # „Kde ste?“ živá mapa skupiny, QR kód, pozvánky a zoznam členov
│   ├── history/                          # História dní, sezónne štatistiky, Personal Bests, OpenTopoMap náhľady
│   ├── i18n/                             # UiText, UnitFormatter, PisteDifficultyMapper (EU/US/JP)
│   ├── map/                              # MapLibre Native, API-key-free štýly, Tap-to-Inspect, piny (fotky/skupina)
│   ├── navigation/                       # Typovo bezpečná Compose Navigation + pistelab:// deep linky
│   ├── settings/                         # Jazyk, téma, jednotky, BLE HR, Endurance, Strava, výbava, .zip záloha
│   ├── sos/                              # Vysoko-kontrastná offline SOS karta Horskej služby
│   ├── theme/                            # Svetlý aj čistý OLED tmavý režim + adaptívna typografia
│   ├── tracking/                         # Live HUD / Mapa, Pocket Lock, 10x simulátor zjazdu
│   └── trim/                             # Nedeštruktívne orezanie záznamu
└── widget/
    ├── PisteLabWidgetProvider.kt         # 4x2 widget na plochu (live stav / posledný deň + Štart & SOS)
    └── TrackingQuickSettingsTileService.kt # Dlaždica v hornej lište Androidu (Quick Settings)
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
    val mode: String = "ALPINE",          // "ALPINE" | "SKITOUR"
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
- **Offline DEM reliéf:** Perzistentné AWS Terrarium PNG dlaždice v `noBackupFilesDir/terrarium_dem_tiles/`.
- **Náhľady máp v Histórii & Ghost Compare:** 2-úrovňová pamäťová `LruCache` + disková cache v `cacheDir/history_map_thumbs_v3/` a `cacheDir/history_map_tiles_v3/`.
- **Aktívna 24h skupina:** Perzistencia kódu miestnosti, mena a stabilného ID člena v `SharedPreferences` (`pistelab_group_room_prefs`).
- **Používateľské nastavenia a výbava:** Jetpack `DataStore Preferences` + citlivé Strava tokeny šifrované v Android Keystore (AES-256-GCM).
