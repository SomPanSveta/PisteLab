# PisteLab

[![Latest Release](https://img.shields.io/github/v/release/SomPanSveta/PisteLab?style=for-the-badge&label=Latest%20Release&color=00E5FF)](https://github.com/SomPanSveta/PisteLab/releases/latest)
[![Total Downloads](https://img.shields.io/github/downloads/SomPanSveta/PisteLab/total?style=for-the-badge&label=Total%20Downloads&color=00C853)](https://github.com/SomPanSveta/PisteLab/releases)
[![Latest Release Downloads](https://img.shields.io/github/downloads/SomPanSveta/PisteLab/latest/total?style=for-the-badge&label=Latest%20Release&color=2979FF)](https://github.com/SomPanSveta/PisteLab/releases/latest)
[![Android CI](https://img.shields.io/github/actions/workflow/status/SomPanSveta/PisteLab/ci.yml?branch=main&style=for-the-badge&label=CI)](https://github.com/SomPanSveta/PisteLab/actions/workflows/ci.yml)
[![Release APK](https://img.shields.io/github/actions/workflow/status/SomPanSveta/PisteLab/release-apk.yml?style=for-the-badge&label=Release%20APK)](https://github.com/SomPanSveta/PisteLab/actions/workflows/release-apk.yml)

[![Support on Ko-fi](https://img.shields.io/badge/Ko--fi-Buy%20me%20a%20coffee-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white)](https://ko-fi.com/sompansveta)

**PisteLab** is a native Android alpine skiing and ski-touring telemetry application built with Kotlin, Jetpack Compose, Material 3, Room, Hilt, and MapLibre Native. Designed for high-contrast visibility on snow in direct sunlight (both Light Mode and pure `#000000` OLED Dark Mode) and glove-friendly operation in freezing temperatures, PisteLab delivers barometric + DEM sensor fusion, automatic run/lift/queue/skinning segmentation, interactive 2D/3D vector ski maps, turn-technique IMU analytics, BLE heart-rate zones, zero-config end-to-end encrypted live ski groups, and free Strava / GPX / FIT import & export.

- **Website & 2-Step Install Guide:** [sompansveta.github.io/PisteLab](https://sompansveta.github.io/PisteLab/)
- **Download Latest APK:** [GitHub Releases](https://github.com/SomPanSveta/PisteLab/releases/latest) *(built & published automatically by [`.github/workflows/release-apk.yml`](.github/workflows/release-apk.yml) on every `v*` tag)*
- **Automatic Updates (In-App, Obtainium & IzzyOnDroid-Ready):** PisteLab includes a built-in 1-tap in-app APK updater (with live progress & SHA-256 verification), supports [Obtainium](https://obtainium.imranr.dev/) (`https://github.com/SomPanSveta/PisteLab` or [`obtainium-pistelab.json`](https://sompansveta.github.io/PisteLab/obtainium-pistelab.json)), and ships clean `dependenciesInfo`-free APKs with Fastlane metadata ready for [IzzyOnDroid / F-Droid](docs/IZZYONDROID_SUBMISSION.md).
- **Per-Asset Download Stats (JSON):** [GitHub Releases API](https://api.github.com/repos/SomPanSveta/PisteLab/releases) (`download_count` per `.apk`) · [Repository Traffic](https://github.com/SomPanSveta/PisteLab/graphs/traffic) · [Report a Bug / Feature Request](https://github.com/SomPanSveta/PisteLab/issues)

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

> See [`docs/SCREENSHOTS.md`](docs/SCREENSHOTS.md) for full-size screenshots and detailed feature descriptions.

---

## Key Features

### Telemetry, Sensor Fusion & Analytics (`domain/engine/`)
- **Precision Elevation & Cliff Protection (`ElevationFilter`, `GeoidModel`, `TerrariumDemElevationSampler`):** Complementary fusion of barometric pressure (`TYPE_PRESSURE`), EGM96 geoid-corrected GPS altitude, and ground-contact-only AWS Terrarium DEM anchoring (`SKIING` / `QUEUE` / `IDLE`; never applied on `LIFT`), with causal vertical cliff rejection and 3D speed guards against valley-floor GPS glitches.
- **Automatic 5-State Segmentation (`SegmentationEngine`):** Real-time sliding-window state machine with hysteresis and IMU-assisted ZUPT distinguishing **Skiing**, **Lift**, **Lift Queue**, **Break / Idle**, and **Skinning** (ski touring with live VAM `m/h` & avalanche slope tiers). Merges mid-lift stops (`< 120 s`), excludes short mid-run pauses (`< 45 s`), filters transfers (`< 25 m` drop / `< 150 m`), and flags forgotten car drives (`> 65 km/h` on flat ground).
- **Live Piste & Lift HUD + Current-Run Metrics (`LivePisteMatcher`, `LiveCurrentRunTracker`, `LivePisteHudCard`):** Real-time offline-first OSM spatial matching with anti-flicker hysteresis showing the active piste or lift name, regional EU/US/JP difficulty badge, live current-run vertical/distance/max-speed with `DAY BEST` badge, lock-screen notification updates, and Wear OS sync.
- **Top Pistes & Lifts + Per-Lift Queue Attribution (`DayPisteAndLiftSummaryCalculator`):** Groups repeated runs per OSM piste (count, distance, max speed) and rides per lift with automatic `QUEUE -> LIFT` total & average wait-time attribution.
- **Personal Bests & Season Stats (`SeasonStatsCalculator`):** All-time records card in History (top speed, longest single run, biggest vertical day, steepest slope, favorite resort) with 1-tap jump to the record day.
- **Turn Technique Analytics (`TurnAnalyzer` & `ImuDataSource`):** In-memory rotation-vector + linear-acceleration processing (active exclusively while `SKIING`, zero raw 50 Hz SQLite storage) computing carved turn count, L/R symmetry %, average turn duration, and peak lateral G-force.
- **Native BLE Heart-Rate Strap & 5 HR Zones (`BleHeartRateDataSource`, `HeartRateZoneCalculator`):** Scans, pairs, and auto-reconnects standard BLE HR straps (`0x180D` / `0x2A37`), displaying live `♥ BPM`, optional HR curve overlay in individual run profiles, and 5-zone (Z1–Z5) analytics comparing skiing vs. lift recovery HR.
- **Ghost Overlay Run Comparison (`GhostComparator`):** Elevation-normalized (5 m grid) speed & split-time comparison between any two runs, plus a sector-colored speed-advantage map overlay.
- **Non-Destructive Trim (`TrimProcessor`):** Interactive `RangeSlider` trimming with live map preview and full metric recalculation without deleting raw track points.

### 100% API-Key-Free Vector, 3D & Alpine Ski Maps (`ui/map/`, `data/map/`)
- **OpenFreeMap Winter Vector Basemaps:** Custom `WINTER_LIGHT` and `WINTER_DARK` OLED vector styles with summit elevations, 3D alpine buildings, plus Satellite (Esri World Imagery) and classic OpenStreetMap fallbacks — **zero map API keys required**.
- **Relief & 2D/3D Pitch Toggle:** Native AWS Terrain Tiles (`Mapzen Terrarium`) `raster-dem` hillshade relief and smooth `2D / 3D` (`0°` ↔ `52°`) camera pitch toggle with 2-finger tilt & rotate gestures.
- **Ski Pistes & Lifts:** Self-hosted `OpenSkiData` PMTiles v3 HTTP `Range` reader (`PmTilesClient` + 64 MB disk LRU cache) with automatic zero-backend fallback to OpenSnowMap Pistes / Waymarked Trails + interactive local Overpass OSM GeoJSON (`OsmAreaCache`) supporting full piste names (`name` / `piste:name` + parent `route=piste` relations).
- **Alpine OpenTopoMap Thumbnails (`HistoryMapThumbnailRepository`):** Fast 2-tier cached static thumbnails for History cards and Ghost Compare using **OpenTopoMap** (contour lines, hillshade, summits; OSM fallback) + local offline OSM piste vectors or **OpenSnowMap** ski overlay, rendered cleanly on a crisp light alpine basemap in both Light and Dark Mode.
- **One-Tap Offline Resort Packs & Deferred Enrichment (`ResortOfflineManager`, `SessionEnrichmentWorker`):** Caches valley maps, Terrarium DEM tiles (z13–14), and OSM pistes/lifts offline; `WorkManager` automatically completes historical weather, DEM re-fusion, and OSM matching once connectivity returns.

### Live Group Sharing, Photos, Safety & Integrations
- **Zero-Config E2EE Live Ski Groups — "Where are you?" (`GroupRoomCrypto`, `HttpGroupLocationRepository`, `GroupScreen`):** Temporary 24-hour ski group rooms with 6-character codes, scannable ISO/IEC 18004 QR codes, `pistelab://group/{code}` deep links, live interactive Group Map + main map member pins, tap-member-to-focus camera, and foreground/background adaptive GPS publishing. Uses **AES-256-GCM end-to-end encryption** over a zero-config serverless HTTPS relay (`ntfy.sh`) by default (with optional custom `GROUP_SYNC_URL` override).
- **EXIF Geo-Tagged Day Photos (`SessionPhotoMatcher`, `SessionPhotoRepository`):** Attach gallery photos to any ski day — EXIF GPS (`<= 2.5 km`) or capture timestamp (`<= 15 min`) pins them onto the ski map and allows 1-tap use as **Ski Card** background.
- **Wear OS Companion App & Glanceable Tile (`:wear`, `WearDataLayerBridge`, `PisteLabWearTileService`):** Pure `#000000` OLED Wear OS companion showing giant live speed, active piste/lift name, vertical drop, runs, max speed, and wrist heart rate (`BODY_SENSORS` automatic fallback when no BLE chest strap is paired), with remote Start/Pause/Resume/Stop controls and a ProtoLayout Tile — wrapped safely so non-GMS phones never crash.
- **First-Launch Onboarding, OEM Battery Protection & Android 12+ Splash (`OnboardingScreen`, `BatteryOptimizationAdvisor`, `Theme.PisteLab.Starting`):** Glove-friendly 3-step setup guide (units/piste style, privacy & permissions, live battery exemption check with Xiaomi/Samsung/Huawei/OnePlus/vivo guidance), Android 12+ Splash Screen, and Material You monochrome adaptive icon.
- **Home Screen Widget & Quick Settings Tile (`PisteLabWidgetProvider`, `TrackingQuickSettingsTileService`):** Glanceable 4×2 home widget with live status / latest ski day KPIs + 1-tap Tracking & SOS shortcuts, plus an Android Quick Settings Tile for glove-friendly start/pause/resume.
- **Glove-Ready UI, Endurance Mode & Live GNSS (`EnduranceMonitor`, `LocationDataSource`):** Light & pure `#000000` OLED Dark themes, tabular numerals (`tnum`), `>= 64 dp` primary buttons, Long-Press Stop, Pocket Touch Lock, double-press volume pause/resume, `S` / `M` / `L` display scaling, live GNSS satellite / L1+L5 carrier diagnostics, and Cold-Weather Endurance Mode for all-day sub-zero battery life.
- **Dynamic Voice Announcements (`VoiceAnnouncer`) & Global Offline Mountain Rescue SOS (`EmergencyResolver`):** Per-app-locale TTS run summaries (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`) and offline GPS-to-country rescue number lookup (SK `18300`, CZ `1210`, AT `140`, IT `118`, CH `1414`, PL `985`, US/CA `911`, JP `110`, AU `000`, NZ `111`, fallback `112`) with DD + DMS coordinates and `ACTION_DIAL`.
- **GPX 1.1 & Native Binary `.fit` Batch Import/Export + Free Strava Upload + Full `.zip` Backup:** Multi-file batch import of `.gpx` and Garmin/Wahoo binary `.fit` files (`FitParser`, `GpxParser`, `GpxSessionImporter`) with 60 s duplicate detection; lossless GPX 1.1 export (`<pistelab:speed/accuracy/pressure>` + Garmin `TrackPointExtension v2`); assisted 1-click **Strava Web Upload** (from both Session Detail and History `⋮` menu) + optional Strava OAuth 2.0 API upload; portable full-season `.zip` export & merge restore (`SeasonBackupManager`).
- **10-Language Localization (`Per-App Language`):** Full CLDR `<plurals>` and UI support for **English**, **Slovenčina**, **Čeština**, **Polski**, **Deutsch**, **Français**, **Italiano**, **Español**, **日本語**, and **简体中文**, verified by `LocalizationIntegrityTest`.

---

## Architecture

PisteLab follows Clean Architecture + MVI with strict separation of concerns (Room DB schema remains stably at `version = 1` with zero destructive migrations):

```text
app/src/main/java/app/pistelab/android/
├── data/
│   ├── backup/         # Portable full-season .zip backup & merge restore (SeasonBackupManager)
│   ├── export/         # Batch GPX/FIT importer, PublicGpxExporter, SkiCardGenerator
│   ├── local/          # Room DB (v1), DAOs, Entities, Mappers, DataStore Preferences
│   ├── map/            # PMTiles v3 Range reader, Terrarium DEM sampler, OpenTopoMap thumbnail stitcher
│   ├── remote/
│   │   ├── group/      # Zero-config E2EE live group relay & optional REST client
│   │   ├── offline/    # One-tap offline resort packs (tiles + DEM + OSM)
│   │   ├── osm/        # Overpass API multi-mirror client & piste matching service
│   │   ├── strava/     # Assisted Strava Web Upload & optional OAuth 2.0 direct upload
│   │   └── weather/    # Open-Meteo historical peak/valley weather client
│   ├── repository/     # Room, DataStore & JSON sidecar (session_photos/) repositories
│   └── sensor/         # FusedLocation + GNSS L1/L5, Barometer, IMU, BLE HR, EnduranceMonitor, FGS, TTS
├── domain/
│   ├── engine/         # Pure Kotlin (0 android.* imports, SI units only): ElevationFilter,
│   │                   # SegmentationEngine, MetricsCalculator, TrimProcessor, TurnAnalyzer,
│   │                   # OsmPisteMatcher, GhostComparator, DayPisteAndLiftSummaryCalculator,
│   │                   # HeartRateZoneCalculator, SeasonStatsCalculator, SessionPhotoMatcher,
│   │                   # GroupRoomCrypto, QrMatrixGenerator, EmergencyResolver, GeoidModel
│   ├── export/         # Pure Kotlin GPX 1.1 generator, streaming SAX GpxParser & binary FitParser
│   ├── model/          # Canonical SI domain models
│   └── repository/     # Repository interfaces
├── ui/
│   ├── compare/        # Ghost Overlay run comparison + sector-colored map
│   ├── detail/         # Session detail, elevation/speed/HR chart, Top Pistes & Lifts, HR Zones,
│   │                   # EXIF Day Photos, Ski Cards, SessionExportDelegate, SessionStravaDelegate
│   ├── group/          # "Where are you?" live E2EE ski group map, QR invite & member list
│   ├── history/        # Season stats, Personal Bests, OpenTopoMap thumbnails, batch GPX/FIT import
│   ├── i18n/           # UiText, UnitFormatter, PisteDifficultyMapper (EU/US/JP)
│   ├── map/            # MapLibre Native view, API-key-free vector styles, Tap-to-Inspect, pins
│   ├── navigation/     # Type-safe Compose Navigation routes & pistelab:// deep links
│   ├── settings/       # Per-app language, theme, units, BLE HR, Endurance Mode, Strava, Gear, .zip backup
│   ├── sos/            # High-contrast offline Mountain Rescue SOS card
│   ├── theme/          # Light & OLED Dark palettes + adaptive telemetry typography
│   ├── tracking/       # Live HUD / Map screen, Pocket Lock, Debug 10x Ski Simulator
│   └── trim/           # Non-destructive RangeSlider trim screen
└── widget/             # Home Screen 4x2 summary widget & Quick Settings Tile
```

See also:
- [`docs/PRD.md`](docs/PRD.md) – Product requirements & feature delivery status
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) – Architecture, packages & Room data model
- [`docs/SEGMENTATION_ENGINE.md`](docs/SEGMENTATION_ENGINE.md) – Sensor fusion, segmentation, IMU & export algorithms
- [`docs/I18N_SPEC.md`](docs/I18N_SPEC.md) – 10-language localization, SI units, regional piste colors, TTS & SOS tables
- [`docs/SCREENSHOTS.md`](docs/SCREENSHOTS.md) – Full-size UI showcase
- [`docs/IZZYONDROID_SUBMISSION.md`](docs/IZZYONDROID_SUBMISSION.md) – IzzyOnDroid / F-Droid Fastlane metadata checklist & Anti-Features audit

---

## Tech Stack

- **Language & UI:** Kotlin 2.2, Jetpack Compose, Material 3, Type-Safe Compose Navigation
- **DI & Persistence:** Hilt, Room (v1 with schema export), DataStore Preferences, Android Keystore (AES-256-GCM), `ExifInterface`
- **Maps & Networking:** MapLibre Native Android (`12.3.1`), OkHttp 4, Retrofit 2, Kotlinx Serialization, Chrome Custom Tabs, WorkManager
- **Release Optimization:** R8 Full Mode code & resource shrinking + Startup Baseline Profile (`androidx.profileinstaller`)
- **Testing:** JUnit 5, Kotlinx Coroutines Test, Robolectric Compose UI Tests (100% offline Gradle-managed SDK 35), `LocalizationIntegrityTest`

---

## Getting Started

### Prerequisites
- Android Studio Ladybug / Meerkat or newer (JDK 17+)
- Android SDK API 35 (`minSdk = 26`, `targetSdk = 35`)

### Optional Local Configuration (`local.properties`)
The project compiles and runs **100% out of the box without any API keys** (including maps, weather, OSM pistes, Strava Web Upload, and E2EE live ski groups). Optional overrides can be added to the git-ignored `local.properties` in the project root:

```properties
# Optional: Self-hosted OpenSkiData PMTiles v3 archive (see tools/ski-tiles/README.md)
SKI_PMTILES_URL=https://tiles.pistelab.app/pistelab-ski.pmtiles

# Optional: Custom REST/Supabase endpoint for "Where are you?" groups
# (when blank, PisteLab automatically uses built-in AES-256-GCM E2EE relay)
GROUP_SYNC_URL=https://your-group-sync.example
GROUP_SYNC_API_KEY=optional_bearer_or_apikey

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

## Support PisteLab

PisteLab is developed independently, completely free, and ad-free. If it makes your ski days better, you can voluntarily support future updates:

- **Ko-fi (card / PayPal / Apple Pay / Google Pay):** [ko-fi.com/sompansveta](https://ko-fi.com/sompansveta)
- **Revolut:** [revolut.me/markomico](https://revolut.me/markomico)

---

## Versioning & Changelog

PisteLab follows [Semantic Versioning](https://semver.org/). Every code change bumps `versionCode` and `versionName` in [`app/build.gradle.kts`](app/build.gradle.kts) and documents changes in [`CHANGELOG.md`](CHANGELOG.md).

---

## Map & Data Attributions

- Map data: `© OpenStreetMap contributors` (ODbL)
- Vector basemaps: `© OpenFreeMap`
- Alpine topographic thumbnails: `© OpenTopoMap` (CC-BY-SA)
- Ski pistes & aerialways: `© OpenSkiData / OpenSnowMap` (CC-BY-SA) · `Waymarked Trails`
- Satellite imagery: `© Esri • Maxar • Earthstar Geographics`
- Elevation data: `AWS Terrain Tiles (Mapzen Terrarium)`
- Weather data: `Open-Meteo`
