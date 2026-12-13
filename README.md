# PisteLab

[![Latest Release](https://img.shields.io/github/v/release/SomPanSveta/PisteLab?style=for-the-badge&label=Latest%20Release&color=00E5FF)](https://github.com/SomPanSveta/PisteLab/releases/latest)
[![Total Downloads](https://img.shields.io/github/downloads/SomPanSveta/PisteLab/total?style=for-the-badge&label=Total%20Downloads&color=00C853)](https://github.com/SomPanSveta/PisteLab/releases)
[![Latest Release Downloads](https://img.shields.io/github/downloads/SomPanSveta/PisteLab/latest/total?style=for-the-badge&label=Latest%20Downloads&color=2979FF)](https://github.com/SomPanSveta/PisteLab/releases/latest)
[![Android CI](https://img.shields.io/github/actions/workflow/status/SomPanSveta/PisteLab/ci.yml?branch=main&style=for-the-badge&label=CI)](https://github.com/SomPanSveta/PisteLab/actions/workflows/ci.yml)
[![Release APK](https://img.shields.io/github/actions/workflow/status/SomPanSveta/PisteLab/release-apk.yml?style=for-the-badge&label=Release%20APK)](https://github.com/SomPanSveta/PisteLab/actions/workflows/release-apk.yml)

**PisteLab** is a native Android alpine skiing and ski-touring telemetry application built with Kotlin, Jetpack Compose, Material 3, Room, Hilt, and MapLibre Native. Designed for high-contrast visibility on snow in direct sunlight and glove-friendly operation in freezing temperatures, PisteLab delivers precision sensor fusion, automatic run/lift/queue segmentation, interactive 2D/3D vector ski maps, turn-technique IMU analytics, and free Strava/GPX/FIT export.

- **Download Latest APK:** [GitHub Releases](https://github.com/SomPanSveta/PisteLab/releases/latest) *(built & published automatically by [`.github/workflows/release-apk.yml`](.github/workflows/release-apk.yml) on every `v*` tag)*
- **Per-Asset Download Stats (JSON):** [GitHub Releases API](https://api.github.com/repos/SomPanSveta/PisteLab/releases) (`download_count` per `.apk`) · [Repository Traffic](https://github.com/SomPanSveta/PisteLab/graphs/traffic)

---

## Screenshots

| Live Tracking & Ski Map | Session Overview & Efficiency | Top Pistes & Lifts |
| :---: | :---: | :---: |
| <img src="docs/screenshots/01-live-tracking-map.jpg" alt="Live Tracking and Ski Map" width="240" /> | <img src="docs/screenshots/02-session-overview-efficiency.jpg" alt="Session Overview and Day Efficiency" width="240" /> | <img src="docs/screenshots/03-top-pistes-and-lifts.jpg" alt="Top Pistes and Lifts with Queue Waits" width="240" /> |
| *Alpine/Ski Tour switcher, OpenFreeMap 2D/3D ski map, 1-tap offline resort download, E2EE group sharing & glove-ready SOS dock.* | *Speed-gradient GPS track, dashed lifts, Open-Meteo weather, clean ski KPIs & Skiing / Lift / Queue / Break efficiency bar.* | *OSM-matched pistes with difficulty badges, run counts, peak speeds & automatic per-lift `QUEUE -> LIFT` wait attribution.* |

| Run Detail & Turn Technique | Ghost Run Comparison |
| :---: | :---: |
| <img src="docs/screenshots/04-run-detail-turn-technique.png" alt="Run Detail and Turn Technique Analytics" width="240" /> | <img src="docs/screenshots/05-ghost-run-comparison.png" alt="Ghost Run Comparison" width="240" /> |
| *Focused run highlight on map, speed/slope stats & IMU carved turn count, L/R symmetry %, turn duration & peak lateral G-force.* | *Side-by-side Run A vs. Run B on the same piste with shared-elevation time verdict & interactive 5 m grid speed comparison.* |

> See [docs/SCREENSHOTS.md](docs/SCREENSHOTS.md) for full-size screenshots and detailed feature descriptions.

---

## Key Features

### Telemetry & Segmentation Engine (`domain/engine/`)
- **Sensor Fusion (`ElevationFilter`):** Complementary fusion of barometric pressure (`TYPE_PRESSURE`) and GPS altitude (`alpha = 0.02`), with median + EMA fallback when no barometer is present, plus calibrated 5-second rolling terrain-slope calculation (`°` or `%`).
- **Automatic 4-State Segmentation (`SegmentationEngine`):** Real-time sliding-window state machine with hysteresis distinguishing **Skiing**, **Lift**, **Lift Queue**, **Break / Idle**, and **Skinning** (ski touring). Post-processing merges mid-lift stops (`< 120 s`), excludes short mid-run pauses (`< 45 s`) from net ski time/average speed, filters transfers below `25 m` vertical drop / `150 m` length, and detects forgotten car drives (`> 65 km/h` on flat ground).
- **Non-Destructive Trim (`TrimProcessor`):** Interactive `RangeSlider` trimming with live map preview and full metric recalculation without deleting raw track points.
- **Turn Technique Analytics (`TurnAnalyzer` & `ImuDataSource`):** In-memory rotation-vector + linear-acceleration processing (active exclusively while `SKIING`, zero raw 50 Hz SQLite storage) computing carved turn count, L/R symmetry %, average turn duration, and peak lateral G-force.
- **Ghost Overlay Run Comparison (`GhostComparator`):** Elevation-normalized (5 m grid) speed and split-time comparison between any two ski runs.

### Production Vector & 3D Ski Map Engine (`ui/map/`)
- **OpenFreeMap Winter Vector Basemaps:** Custom `WINTER_LIGHT` and `WINTER_DARK` OLED vector styles with highlighted summit elevations, 3D alpine building extrusions, plus Satellite and classic OpenStreetMap fallbacks (100% API-key-free).
- **Relief & 2D/3D Pitch Toggle:** Native AWS Terrain Tiles (`Mapzen Terrarium`) `raster-dem` hillshade relief and smooth `2D / 3D` (`0°` ↔ `52°`) camera pitch toggle with 2-finger tilt and rotate gestures.
- **Ski Pistes & Lifts:** Self-hosted `OpenSkiData` PMTiles v3 HTTP `Range` reader (`PmTilesClient` + 64 MB disk LRU cache) with automatic zero-backend fallback to OpenSnowMap Pistes + interactive local Overpass OSM GeoJSON (`OsmAreaCache`).
- **Tap-to-Inspect & Offline Resort Packs:** Tap any piste or lift to inspect its name, `ref`, regional difficulty badge (**EU / North America / Japan**), length/capacity, and your run/ride stats for the day. One-tap offline resort caching for valley coverage.

### On-Slope Safety, Comfort & Integrations
- **Glove-Ready OLED UI:** Pure `#000000` OLED canvas, tabular numerals (`tnum`), `>= 64 dp` primary buttons, Long-Press Stop protection, Pocket Touch Lock, double-press volume pause/resume, and customizable `S` / `M` / `L` display scaling (`DisplayFontScale`).
- **Dynamic Voice Announcements (`VoiceAnnouncer`):** Per-app-locale Android `TextToSpeech` run summaries with `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`.
- **Global Offline Mountain Rescue SOS (`EmergencyResolver` & `SosScreen`):** Offline GPS-to-country rescue number lookup (SK `18300`, CZ `1210`, AT `140`, IT `118`, CH `1414`, PL `985`, US/CA `911`, JP `110`, AU `000`, NZ `111`, fallback `112`), simultaneous DD + DMS coordinates, dual elevation always including meters, and `ACTION_DIAL` launching.
- **Weather, Snow & Gear Locker:** Automatic Open-Meteo peak/valley weather fetch, one-tap snow condition tags, ski gear kilometer tracking & wax/edge service reminders, and shareable OLED **Ski Cards** (9:16 Story & 4:5 Post).
- **GPX 1.1 Import/Export & Free Strava Upload:** Streaming SAX GPX importer (compatible with Ski Tracks, Garmin, Suunto, Strava, Apple Watch), GPX 1.1 exporter (`Full Day` or `Clean Runs Only` with separate `<trkseg>`), public `Downloads/PisteLab/` saving, free assisted **Strava Web Upload** (Chrome Custom Tabs + auto-copied summary), and optional Strava OAuth 2.0 direct API upload.
- **10-Language Localization (`Per-App Language`):** Full CLDR `<plurals>` and UI support for **English**, **Slovenčina**, **Čeština**, **Polski**, **Deutsch**, **Français**, **Italiano**, **Español**, **日本語**, and **简体中文**, verified by `LocalizationIntegrityTest`.

---

## Architecture

PisteLab follows Clean Architecture + MVI with strict separation of concerns:

```text
app/src/main/java/app/pistelab/android/
├── data/
│   ├── export/         # Streaming GPX importer, PublicGpxExporter, SkiCardGenerator
│   ├── local/          # Room DB (v1), DAOs, Entities, Mappers, DataStore Preferences
│   ├── map/            # PMTiles v3 Range reader & OkHttp virtual-host interceptor
│   ├── remote/         # Overpass API (OSM), Open-Meteo weather, Strava OAuth/Web Upload, Offline maps
│   ├── repository/     # Room & DataStore repository implementations
│   └── sensor/         # FusedLocation, Barometer, IMU (SKIING-only), Foreground Service, TTS
├── domain/
│   ├── engine/         # Pure Kotlin (0 android.* imports, SI units only)
│   ├── export/         # Pure Kotlin GPX 1.1 generator & streaming SAX parser
│   ├── model/          # Canonical SI domain models
│   └── repository/     # Repository interfaces
└── ui/
    ├── compare/        # Ghost Overlay run comparison
    ├── detail/         # Session detail, elevation/speed chart, run replay, OSM breakdown
    ├── history/        # Season stats, gradient track silhouettes, GPX import
    ├── i18n/           # UiText, UnitFormatter, PisteDifficultyMapper (EU/US/JP)
    ├── map/            # MapLibre Native view, vector styles, Tap-to-Inspect, attribution
    ├── settings/       # Per-app language, units, font scale, Strava, gear, offline packs
    ├── sos/            # High-contrast offline Mountain Rescue SOS card
    ├── theme/          # High-contrast OLED Dark palette & adaptive telemetry typography
    ├── tracking/       # Live HUD / Map screen, Pocket Lock, Debug 10x Ski Simulator
    └── trim/           # Non-destructive RangeSlider trim screen
```

---

## Tech Stack

- **Language & UI:** Kotlin 2.2, Jetpack Compose, Material 3, Compose Navigation
- **DI & Persistence:** Hilt, Room (with schema export), DataStore Preferences, Android Keystore (AES-256-GCM)
- **Maps & Networking:** MapLibre Native Android (`12.3.1`), OkHttp 4, Retrofit 2, Kotlinx Serialization, Chrome Custom Tabs
- **Testing:** JUnit 5, Kotlinx Coroutines Test, `LocalizationIntegrityTest`

---

## Getting Started

### Prerequisites
- Android Studio Ladybug / Meerkat or newer (JDK 17+)
- Android SDK API 35 (`minSdk = 26`, `targetSdk = 35`)

### Optional Local Configuration (`local.properties`)
The project compiles and runs out of the box without any API keys. Optional keys can be added to the git-ignored `local.properties` in the project root:

```properties
# Optional: Self-hosted OpenSkiData PMTiles v3 archive (see tools/ski-tiles/README.md)
SKI_PMTILES_URL=https://tiles.pistelab.app/pistelab-ski.pmtiles

# Optional: Direct Strava OAuth 2.0 API upload (free Strava Web Upload works without keys)
STRAVA_CLIENT_ID=your_strava_client_id
STRAVA_CLIENT_SECRET=your_strava_client_secret
```

### Build & Verification
Run Gradle tasks sequentially:

```bash
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
./gradlew assembleRelease
```

### Self-Hosted Ski Vector Tiles (Optional)
See [`tools/ski-tiles/README.md`](tools/ski-tiles/README.md) for the reproducible `tippecanoe` scripts (`build_ski_pmtiles.sh` and `build_ski_pmtiles.ps1`) and Cloudflare R2 CORS/Range hosting guide.

---

## Versioning & Changelog

PisteLab follows [Semantic Versioning](https://semver.org/). Every change bumps `versionCode` and `versionName` in [`app/build.gradle.kts`](app/build.gradle.kts) and documents changes in [`CHANGELOG.md`](CHANGELOG.md).

---

## Map & Data Attributions

- Map data: `© OpenStreetMap contributors` (ODbL)
- Vector basemaps: `© OpenFreeMap`
- Ski pistes & aerialways: `© OpenSkiData / OpenSnowMap` (CC-BY-SA)
- Elevation data: `AWS Terrain Tiles (Mapzen Terrarium)`
- Weather data: `Open-Meteo`
