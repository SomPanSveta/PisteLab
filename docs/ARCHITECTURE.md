## 2. Doplnená štruktúra balíkov
```text
app.pistelab.android/
├── data/
│   ├── local/          # Room DB (Sessions, TrackPoints, Segments, OsmAreaCache)
│   ├── remote/
│   │   ├── strava/     # Strava OAuth2 & Upload API
│   │   ├── weather/    # Open-Meteo API client (bez API kľúča)
│   │   ├── osm/        # Overpass API client pre zjazdovky a lanovky
│   │   └── group/      # Rozhranie GroupLocationRepository (Fáza 2: Firebase/Supabase)
│   ├── repository/     # Room & DataStore implementácie repozitárov
│   └── sensor/
│       ├── LocationDataSource.kt
│       ├── BarometerDataSource.kt
│       ├── ImuDataSource.kt       # Akcelerometer + Rotačný vektor (aktívny len pri SKIING)
│       └── VoiceAnnouncer.kt      # Android TTS (dynamický jazyk aplikácie) s AudioFocus duckingom
├── domain/
│   ├── engine/
│   │   ├── ElevationFilter.kt
│   │   ├── SegmentationEngine.kt  # SKIING, LIFT, QUEUE, IDLE
│   │   ├── TurnAnalyzer.kt        # Spracovanie IMU okna -> oblúky, G-force, symetria
│   │   ├── OsmPisteMatcher.kt     # Map-matching segmentov na OSM zjazdovky/lanovky
│   │   ├── GhostComparator.kt     # Normalizácia 2 jázd podľa nadmorskej výšky
│   │   ├── EmergencyResolver.kt   # Offline mapovanie polohy -> číslo Horskej služby
│   │   ├── MetricsCalculator.kt
│   │   └── TrimProcessor.kt
└── ui/
    ├── tracking/       # Live obrazovka + rýchly prepínač TTS + SOS tlačidlo
    ├── sos/            # Vysoko-kontrastná SOS obrazovka (GPS, výška, priame volanie)
    ├── detail/         # Detail dňa, mapa, rozpad obťažností, počasie, zoznam jázd
    ├── compare/        # Ghost Overlay porovnanie 2 jázd
    ├── group/          # Fáza 2: „Kde ste?“ mapa partie a správa kódu skupiny
    ├── trim/
    ├── history/
    └── settings/
```

## 3. Aktualizovaný dátový model (Room Entities)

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
    val rawState: String,                 // "SKIING", "LIFT", "QUEUE", "IDLE", "UNKNOWN"
    val segmentId: String? = null,
    val heartRateBpm: Int? = null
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
    val type: String,                     // "SKIING", "LIFT", "QUEUE", "IDLE"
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
    val featureName: String? = null,      // napr. "1a Pretekárska" alebo "B1 Záhradky"
    val pisteDifficulty: String? = null,  // "easy", "intermediate", "advanced", "freeride"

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
    val geoJsonPayload: String            // Zjednodušené geometrie tratí a lanoviek (platnosť 30 dní)
)
```