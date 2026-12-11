# Changelog

All notable changes to **PisteLab** are documented in this file.
This project adheres to [Semantic Versioning](https://semver.org/) and follows the [Keep a Changelog](https://keepachangelog.com/) format.

## [0.5.2] - 2026-12-11

### Fixed
- **Offline Resort Map Download stall at 20% (`ResortOfflineManager`, `MapLibreInitializer`):**
  - Served the offline style JSON over a virtual HTTPS endpoint (`https://offline.pistelab.local/style.json`) intercepted by MapLibre's OkHttp client instead of `file://` (which MapLibre Native C++ `HTTPFileSource` rejected, stalling progress at 20%).
  - Set `includeIdeographs = false` and `maxZoom = 14.0` on `OfflineTilePyramidRegionDefinition` (matching OpenFreeMap's native maxzoom and skipping ~768 unused CJK glyph PBF ranges for 10× faster downloads).
  - Moved Overpass OSM piste caching to run in parallel (15 s cap) instead of blocking map tile downloading, and added a 45 s stall watchdog so failed downloads never hang indefinitely.

## [0.5.1] - 2026-12-11

### Fixed
- **Idle / sparse GPS deadlock (`SegmentationEngine`, `LocationDataSource`, `TrackingSessionController`):** Allowed the 10 s sliding window to classify sparse cadences (e.g. 5 s `LONG_IDLE` after sitting at lunch or 3–5 s GPX imports) once spanning ≥ 4 s, and woke GPS immediately from `LONG_IDLE` to 1 Hz on detected movement (`≥ 1.2 m/s`).
- **SOS border accuracy, live position & offline piste (`EmergencyResolver`, `SosViewModel`, `SosScreen`):** Refined Alpine border polygons so Ischgl resolves to AT `140`, Val d'Isère to FR `112`, and Oberstdorf to DE `112`. Prefer fresh live GPS fix when paused/idle (with fix age indicator when > 60 s old) and emit cached offline piste names immediately without waiting on Android 13+ online `Geocoder`.
- **Crash / OS kill session recovery (`TrackingSessionController`, `PisteLabApp`):** Automatically recovers and finalizes any orphaned `isRecording = true` session left behind after process death so recorded ski days never disappear from History.
- **Precise location requirement (`LocationDataSource`, `LiveTrackingViewModel`, `LiveTrackingScreen`):** Require `ACCESS_FINE_LOCATION` before starting a recording so coarse-only permission no longer discards all GPS fixes and silently deletes the day.
- **History performance (`TrackPointDao`, `RoomSkiSessionRepository`):** Replaced full-table live trackpoint streaming with per-session decimated silhouette caching triggered only when completed sessions change (zero reloads per GPS point during recording).
- **Custom title preservation (`RoomSkiSessionRepository`):** Removed unconditional title overwrite during OSM matching so user-renamed sessions keep their custom names.
- **Manual pauses, fast gondolas & downhill lifts (`SegmentationEngine`, `OsmPisteMatcher`):** Split segments across > 30 s manual pause gaps so lunch breaks are never counted into skiing duration; raised lift speed cap to `13.5 m/s` (~48.6 km/h) for fast 3S gondolas; reclassified downhill gondola rides matched to an OSM `aerialway` as `LIFT`.
- **MSL orthometric elevation (`LocationDataSource`, `GeoidOffsetModel`):** Use `Location.mslAltitudeMeters` on Android 14+ (API 34+) and a pure-Kotlin EGM96 geoid offset model on older APIs, fixing the +40–50 m WGS84 ellipsoid offset in the Alps and Tatras.
- **CI, security & repo hygiene:** Added `.github/workflows/ci.yml` for unit tests on every push/PR, removed `STRAVA_CLIENT_SECRET` from public release APK builds, added a clear CI warning when `ANDROID_KEYSTORE_BASE64` is missing, replaced `maps.mail.ru` Overpass mirror with `lz4.overpass-api.de`, removed accidental `.idsig` file, added `*.idsig` to `.gitignore`, and added MIT `LICENSE`.
- Added `sos_fix_age_format` across all 10 languages and comprehensive regression tests (`ReviewFixesRegressionTest`).

## [0.5.0] - 2026-12-11

### Added
- **Light mode & Appearance setting:** new Settings → Appearance card with **System default / Dark (OLED) / Light** (default: System). The choice applies instantly without restart and also drives the status/navigation bar style and launch window background. The light "snow" palette uses darkened accents (cyan, green, amber, violet, red) so they keep readable contrast on white surfaces in bright sun; the OLED dark theme is unchanged.
- **Semantic palette:** all theme colours now come from `PisteLabPalette` (`DarkPalette` / `LightPalette`) via a composition local; map overlay controls and the live map HUD pill stay dark on any map style (`ForceDarkPalette`); "black" pistes swap to a dark variant on light surfaces.
- `ThemePaletteTest` verifies WCAG contrast of text, accent and on-accent colours in both palettes. New strings in all 10 languages.

## [0.4.1] - 2026-12-11

### Changed
- **High-contrast switches:** new `PisteLabSwitch` replaces the default Material 3 switch in Settings and the Strava upload guide. ON is a solid cyan track with a dark thumb and a check mark; OFF has a light-grey outlined track and thumb, clearly visible on the OLED black and card surfaces in bright sun.

## [0.4.0] - 2026-12-11

### Added
- **Context-aware live HUD (`LiveTrackingScreen`):** While skiing the HUD shows only the giant speed, vertical descent and clean distance; on the lift it switches to a last-run recap card (`Run #4`: distance, max speed, descent, with a `PR!` / `Best today` badge); in a lift queue it shows a running queue timer plus the recap. Ski-touring, paused and idle keep the full overview.
- **Escalating glove haptics:** Long-Press Stop and Pocket-Lock unlock now emit progressively longer and stronger pulses at 25 / 50 / 75 % of the hold (`HoldHapticRamp`), before the strong confirmation pattern. Start, pause and volume-key double-press keep their short confirmation pulse.
- **Misfire-proof SOS button:** the dock SOS now needs a 0.5 s hold (with fill indicator and strong confirmation haptic), has extra spacing from Pause / Stop, shows a hint when tapped too briefly, and still activates in one step for TalkBack / switch access.
- **Share my location (`SosScreen`):** one button sends a prefilled message (GPS decimal coordinates, maps link, elevation in metres and nearest cached piste) via the system share sheet to SMS, WhatsApp, etc.
- Full 10-language translations and `ContextualHudTest` unit tests.

## [0.3.1] - 2026-12-11

### Fixed
- **Fully automatic piste matching after saving a day:** OSM piste & lift matching previously ran only once after saving/importing and silently stayed empty if the phone was offline or Overpass failed. It now retries transient failures (offline, rate limit, overloaded/erroring server) with backoff, and a background sweep (`OsmPisteMatchingService.startAutoSync`) matches the most recent days that never got piste data on every app launch and whenever internet connectivity returns. Added `ACCESS_NETWORK_STATE` permission and `OsmAutoMatchPolicyTest`.

## [0.3.0] - 2026-12-11

### Added
- **Post-Session Celebration Summary & Snow Tag Sheet (`LiveTrackingScreen`):** Finishing a ski day now presents an immediate OLED Bento day summary (clean ski distance, vertical drop, runs count, top speed), 1-tap selectable snow condition chips, and direct CTAs to **View Day Detail** or **Create Ski Card** (auto-opening Ski Card Studio).
- **Synchronized Map + Chart Split-View (`SessionDetailScreen`):** Switching to the `Analytics` tab or scrubbing the speed/elevation profile smoothly adjusts the pinned hero map height so both the live moving rider puck on the map and the interactive chart stay simultaneously visible without scrolling.
- **Auto Resort & Locality Naming (`OsmPisteMatchingService`):** Automatically resolves the resort name from OSM or falls back to Android `Geocoder` locality naming, replacing generic `"Ski Day"` titles while preserving custom and GPX-imported titles.
- **History Filters & Cross-Day Ghost Compare (`HistoryScreen`):** Added mode filter chips (`All` / `Alpine` / `Skitour`), dynamic resort filter chips (when 2+ resorts exist), filter-reset empty state, and a one-tap **Ghost** compare launcher across saved days.
- **Visual 2×3 Basemap Preview Grid (`SkiMapView`):** Replaced the text-only basemap list with a 2×3 visual preview card grid rendering stylized Canvas map swatches for all 6 map styles (`Winter Light`, `Winter Dark`, `Carto Voyager`, `OLED Dark`, `Satellite`, `OpenStreetMap`).
- **Live Background OSM Matching Indicators:** Exposed `OsmPisteMatchingService.matchingSessionIds` so both `HistoryScreen` cards (pulsing cyan badge) and `SessionDetailScreen` reflect active background piste matching immediately.
- **Direct Auto-Navigation After GPX Import:** Importing a GPX file in `HistoryScreen` now automatically navigates straight into the newly created `SessionDetailScreen`.
- **Localization & Tests:** Added full 10-language translations (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`) and JUnit 5 tests (`HistoryFilterEngineTest`).

## [0.2.0] - 2026-12-11

### Added
- **Automated GitHub Releases CI/CD (`.github/workflows/release-apk.yml`):** Automatically runs JUnit 5 unit tests, builds and signs `PisteLab-v<version>-release.apk` and `PisteLab-v<version>-debug.apk`, extracts release notes from `CHANGELOG.md`, and publishes them to GitHub Releases on every `v*` tag push (and supports manual `workflow_dispatch` runs).

## [0.1.0] - 2026-12-11

### Added
- **Core Architecture & Room Database (Milestone 1):** Native Android Gradle Kotlin DSL project (`app.pistelab.android`, `minSdk = 26`, `targetSdk = 35`), Jetpack Compose Material 3 OLED Dark theme, Hilt DI, Room DB (`version = 1`), DataStore Preferences, and Per-App Language infrastructure (`res/xml/locales_config.xml`, `UiText`, `UnitFormatter`, `PisteDifficultyMapper`).
- **Pure-Kotlin Telemetry & Segmentation Engine (Milestone 2):** `ElevationFilter` (barometer + GPS complementary fusion, calibrated rolling slope filter), `SegmentationEngine` (`SKIING`, `LIFT`, `QUEUE`, `IDLE`, `SKINNING`, car-drive detection), `MetricsCalculator`, `TrimProcessor`, and `SyntheticSkiDayGenerator` JUnit 5 test suite.
- **Live Tracking, Voice TTS, Offline SOS & Weather (Milestone 3):** Adaptive `TrackingForegroundService`, glove-ready `LiveTrackingScreen` with Long-Press Stop, `VoiceAnnouncer` (per-app locale TTS + AudioFocus ducking), offline `EmergencyResolver` + `SosScreen`, Open-Meteo weather snapshot, snow condition tags, "Apex Carve" adaptive launcher icon, and `debug`-only 10× ski day simulator.
- **Interactive Maps, Session Detail, Trim & History (Milestone 4):** MapLibre Native integration, `SessionDetailScreen` with elevation/speed profile chart, interactive `TrimSessionScreen`, and `HistoryScreen` with winter season statistics and gradient track silhouettes.
- **GPX 1.1 Export/Import & Strava Integration (Milestones 5 & 6.11):** `GpxGenerator` (GPX 1.1 with Strava `<type>2</type>` / `<type>3</type>` and 25 MB `.gpx.gz` compression), streaming SAX `GpxParser` (compatible with Ski Tracks, Garmin, Suunto, Strava, Apple Watch), `PublicGpxExporter` (`Downloads/PisteLab/` via MediaStore + SAF fallback), free assisted Strava Web Upload via Chrome Custom Tabs, and optional Strava OAuth 2.0 API upload (`/oauth/revoke` 2026 endpoint + Android Keystore AES-256-GCM token storage).
- **Pro Analytics & Sport UI Polish (Milestones 6, 6.8, 6.9):** Overpass API OSM piste & lift map-matching with 30-day local cache, `GhostComparator` + `RunCompareScreen`, `TurnAnalyzer` + `ImuDataSource` (carved turns, L/R symmetry, lateral G), Bento OLED UI redesign, `DisplayFontScale` (`S`/`M`/`L`), Ski Tour mode (VAM, avalanche slope warnings), Pocket Touch Lock, volume-key pause/resume, Ski Card Studio, Gear Locker, and offline resort pack downloads.
- **Full 10-Language Localization (Milestone 6.5):** 100% key and CLDR `<plurals>` parity across `en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, and `zh-CN`, enforced by `LocalizationIntegrityTest`.
- **Production Vector & 3D Ski Map Engine (Milestone 6.10):** Custom OpenFreeMap winter vector styles (`WINTER_LIGHT` / `WINTER_DARK`), AWS Terrarium `raster-dem` hillshade relief, `2D / 3D` (`0°` ↔ `52°`) camera pitch toggle, pure-Kotlin PMTiles v3 HTTP `Range` reader (`PmTilesClient` + `PmTilesInterceptor`) with OpenSnowMap + local OSM GeoJSON fallback, Tap-to-Inspect piste & lift bottom sheet (`SkiFeatureInspector`), mandatory `ⓘ` map attribution dialog, and reproducible `tools/ski-tiles/` PMTiles build scripts.

### Fixed
- **Android GPX Import (`GpxParser`):** Replaced DOM `DocumentBuilderFactory` (`isXIncludeAware = false` threw `UnsupportedOperationException` on Android Harmony XML) with streaming `SAXParserFactory` + UTF-8 BOM stripping.
- **Overpass OSM Matching (`OverpassApiClient` & `OsmPisteMatchingService`):** Simplified Overpass QL to fast strict-bbox `out body geom;` (`Locale.US` decimal dots, `[timeout:25];`), updated mirrors (`overpass-api.de`, `overpass.private.coffee`, `maps.mail.ru`), detected HTML HTTP 200 runtime errors, and separated `NoInternet`, `RateLimited`, `ServerOverloaded`, `BadRequest`, `ParseError`, and `ServerError` states with debug details in `BuildConfig.DEBUG`.
