# Changelog

All notable changes to **PisteLab** are documented in this file.
This project adheres to [Semantic Versioning](https://semver.org/) and follows the [Keep a Changelog](https://keepachangelog.com/) format.

## [0.41.0] - 2027-01-02

### Added
- **Japan Live Pack (`JP` — 18 Flagship Hokkaido, Nagano, Niigata & Tohoku Ski Resorts)**:
  - Expanded PisteLab's regional catalog from 13 countries (229 resorts) to **14 countries across Europe & Asia (247 resorts, 246 built-in live feeds)** by adding 18 iconic Japanese ski resorts: Niseko United, Hakuba Happo-One, Shiga Kogen Mountain Resort, Rusutsu Resort, Furano Ski Resort, Nozawa Onsen, Zao Onsen, Kiroro Snow World, Hoshino Resorts Tomamu, Naeba (Mt. Naeba), Tsugaike Mountain Resort (Hakuba), Hakuba Cortina, Myoko Suginohara, Appi Kogen, Geto Kogen, Sahoro Resort, Kamui Ski Links, and Daisetsuzan Kurodake.
  - Added pure-Kotlin `JapaneseResortCatalog` (with native Japanese Kanji/Katakana aliases), `JapaneseLiveFeedParser`, and `JapanResortStatusRepository` backed by the single-request SkiResort.info `livedatalist.json` batch feed (15-minute memory/disk cache) plus 20 binary-verified HTTPS live JPEG webcams across 13 resorts and automatic 10-day Open-Meteo snow forecasts.
  - Added `ResortCountry.JP` country filter chip localized across all 12 app languages (`en`, `sk`, `cs`, `pl`, `sl`, `hr`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`), prioritizing Japan first for `ja` / `ja-JP` and `zh` / `zh-CN` locales, plus unit tests in `JapaneseLivePackTest` and `RegionalResortCatalogTest`.

### Fixed
- **Unicode/Japanese Resort Search, Live Snow Quality & Regional Guard Hardening (`FR`/`NO`/`SE`/`ES`/`JP`)**:
  - Updated `TextNormalizer` to preserve Unicode letters/digits (`[^\p{L}\p{N}]+`) and NFC-recompose voiced Kana marks so Japanese Kanji/Katakana queries work in `RegionalResortCatalog.searchPresets` and `matchPreset`.
  - Mapped `"Neuschnee"` / `"new snow"` / `"fresh"` in `SkiResortLiveDataBatchParser` to `SnowConditionGrade.VERY_GOOD` (fixing missing grade badges for live Japanese feeds).
  - Added language routing (`nb`/`nn`/`no` vs `en`) and duplicate-text suppression in `VarsomAvalancheParser`, `NorwayAvalancheRepository`, and `RegionalMountainDataCoordinator` so English Varsom bulletins no longer show Norwegian fallback paragraphs alongside English `MainText`.
  - Added 85 km nearest-resort proximity guards to `isInFrenchMountains`, `isInNorwegianMountains`, `isInSwedishMountains`, `isInSpanishMountains`, and `isInJapaneseMountains` so neighboring foreign resorts (e.g. Levi, Finland) are not misclassified.

## [0.40.0] - 2027-01-02

### Added
- **Spain Live Pack (`ES` — 15 Flagship Pyrenees, Sierra Nevada & Cantabrian Ski Resorts)**:
  - Expanded PisteLab's regional catalog from 12 countries (214 resorts) to **13 European countries (229 resorts, 228 built-in live feeds)** by adding 15 flagship Spanish resorts: Baqueira Beret, Aramón Formigal, Aramón Panticosa, La Molina – Masella (Alp 2500), Sierra Nevada – Pradollano, Aramón Cerler, Candanchú, Astún, Port Ainé, Port del Comte, Valdezcaray, Alto Campoo, Vallter 2000, Vall de Núria, and Fuentes de Invierno.
  - Added pure-Kotlin `SpanishResortCatalog`, `SpanishLiveFeedParser`, and `SpainResortStatusRepository` backed by the single-request SkiResort.info `livedatalist.json` batch feed (15-minute memory/disk cache) plus 24 binary-verified HTTPS live JPEG webcams across 13 resorts and automatic 10-day Open-Meteo snow forecasts.
  - Added `ResortCountry.ES` country filter chip localized across all 12 app languages (`en`, `sk`, `cs`, `pl`, `sl`, `hr`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`), prioritizing Spain first for `es` / `es-ES` locales, plus unit tests in `SpanishLivePackTest` and `RegionalResortCatalogTest`.

## [0.39.0] - 2027-01-02

### Added
- **Sweden Live Pack (`SE` — 18 Flagship Ski Resorts)**:
  - Expanded PisteLab's regional catalog from 11 countries (196 resorts) to **12 European countries (214 resorts, 213 built-in live feeds)** — completing full Scandinavian coverage alongside Norway by adding 18 iconic Swedish resorts: Åre, Sälen (Lindvallen / Högfjället & Tandådalen / Hundfjället), Idre Fjäll, Vemdalen (Vemdalsskalet, Klövsjö / Storhogna & Björnrike), Tänndalen (Funäsfjällen), Ramundberget, Stöten i Sälen, Kläppen Ski Resort, Branäs, Hemavan, Tärnaby, Riksgränsen, Romme Alpin, Lofsdalen, and Kåbdalis.
  - Added pure-Kotlin `SwedishResortCatalog`, `SwedishLiveFeedParser`, and `SwedenResortStatusRepository` backed by the single-request SkiResort.info `livedatalist.json` batch feed (15-minute memory/disk cache) plus 20 binary-verified HTTPS live JPEG webcams and automatic 10-day Open-Meteo snow forecasts.
  - Added `ResortCountry.SE` country filter chip localized across all 12 app languages (`en`, `sk`, `cs`, `pl`, `sl`, `hr`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`), prioritizing Sweden first for `sv` / `sv-SE` locales, plus unit tests in `SwedishLivePackTest` and `RegionalResortCatalogTest`.

## [0.38.0] - 2027-01-02

### Added
- **Norway Live Pack (`NO` — 20 Flagship Ski Resorts + Official NVE Varsom EAWS Avalanche Bulletins)**:
  - Expanded PisteLab's regional catalog from 10 countries (176 resorts) to **11 European countries (196 resorts, 195 built-in live feeds)** by adding 20 iconic Norwegian resorts from Telemark & Hallingdal to the Western Fjords and Arctic Narvik: Trysil, Hemsedal, Hafjell, Kvitfjell, Voss Resort, Geilo, Myrkdalen, Hovden, Skeikampen, Gausta – Rjukan, Skimore Oslo – Tryvann, Oppdal, Beitostølen, Strandafjellet, Bjorli, Vrådal Panorama, Narvikfjellet, Norefjell, Rauland Skisenter, and Røldal.
  - Added official **NVE Varsom (`api01.nve.no`)** EAWS daily avalanche warning integration (`VarsomAvalancheParser`, `NorwayAvalancheRepository`) with zero API keys required — delivering EAWS 1–5 danger levels, avalanche problem types, 8-sector compass rose dangerous aspects, elevation thresholds, official highlights, snowpack notes, and 1-hour memory/disk caching with stale-cache fallback.
  - Added pure-Kotlin `NorwegianResortCatalog`, `NorwegianLiveFeedParser`, and `NorwayResortStatusRepository` backed by the single-request SkiResort.info `livedatalist.json` batch feed (15-minute cache) plus 18 binary-verified HTTPS live JPEG webcams and automatic 10-day Open-Meteo snow forecasts.
  - Added `ResortCountry.NO` filter chip and Varsom avalanche UI labels localized across all 12 app languages (`en`, `sk`, `cs`, `pl`, `sl`, `hr`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`), plus comprehensive unit tests in `NorwegianLivePackTest` and `RegionalResortCatalogTest`.

## [0.37.0] - 2027-01-02

### Added
- **France Live Pack (`FR` — 20 Flagship Alpine & Pyrenean Ski Resorts)**:
  - Expanded PisteLab's regional catalog from 9 countries (156 resorts) to **10 European countries (176 resorts, 175 built-in live feeds)** by adding 20 iconic French resorts: Les 3 Vallées (Val Thorens / Méribel / Courchevel), Tignes – Val d'Isère, La Plagne, Les Arcs, Portes du Soleil (Avoriaz / Morzine), Alpe d'Huez, Les 2 Alpes, Chamonix – Mont-Blanc, Serre Chevalier, Le Grand Massif (Flaine), Megève – Saint-Gervais, La Clusaz – Manigod, Les Sybelles, Val Cenis, Vars – Risoul, Galibier-Thabor (Valloire / Valmeinier), Chamrousse, Isola 2000, Grand Tourmalet, and Saint-Lary-Soulan.
  - Added pure-Kotlin `FrenchResortCatalog`, `FrenchLiveFeedParser`, and `FranceResortStatusRepository` backed by the single-request SkiResort.info `livedatalist.json` batch feed (15-minute memory/disk cache) for live open/closed lift counts, slope km, snow depths (SI meters), and snow quality grades.
  - Added 33 binary-verified HTTPS live JPEG webcams across 19/20 French resorts (`trinum.com` and official resort feeds) plus full Open-Meteo 10-day snow forecasts.
  - Added `ResortCountry.FR` country filter chip localized across all 12 app languages (`en`, `sk`, `cs`, `pl`, `sl`, `hr`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`), prioritizing France first for `fr` / `fr-FR` locales, plus unit tests in `FrenchLivePackTest` and `RegionalResortCatalogTest`.

### Changed
- **Public Google Play Launch Links & 3D Studio Showcase Screenshots (`README.md`, `docs/index.html`, `docs/i18n.js`, `docs/screenshots/promo/`)**:
  - Added official Google Play badges, primary download CTA, structured data, and updated install/FAQ guidance across all 10 landing-page languages following public Google Play release across 178 countries.
  - Generated 6 studio-grade `1080x1920` 3D smartphone showcase cards (EN & SK) for Google Play Store and upgraded the GitHub Pages website & `README.md` to a 3×2 showcase gallery with automatic EN/SK switching.
  - Fixed recursive screenshot staging (`cp -r`) in `.github/workflows/pages.yml` so `docs/screenshots/promo/` deploys cleanly to GitHub Pages.

## [0.36.0] - 2026-12-31

### Added
- **OLED Piste Difficulty Distribution Donut Card (`PisteDifficultyStatsCalculator`, `PisteDistributionCard`, `SessionDetailScreen`, `SeasonPassportScreen`)**:
  - Upgraded the Day Detail difficulty breakdown into a high-contrast OLED circular donut chart displaying total classified ski distance in the center, regional piste difficulty markers (EU / North America / Japan), distance, duration-weighted average speed, peak speed, and share percentage for every piste color.
  - Added the same full-season / all-seasons Piste Distribution Donut Card to the Season Passport screen so skiers can see their distance, average speed, and top speed per piste difficulty across the entire season.
  - Added pure-Kotlin `PisteDifficultyStatsCalculator` unit tests and localized speed/distance formatting across all 12 app languages.

## [0.35.0] - 2026-12-29

### Added
- **1-Click Strava Export Immediately After Saving an Activity (`PostSessionSummaryAndSnowSheet`, `LiveTrackingViewModel`, `LiveTrackingScreen`)**:
  - Added a prominent 1-tap **Upload to Strava** button directly inside the post-session summary sheet shown right after finishing and saving a ski day.
  - When Strava Direct OAuth API is connected, 1 tap uploads the clean GPX track straight to Strava with live inline progress and switches the button to **Open on Strava** upon completion.
  - When Direct API is not connected, 1 tap launches the free Assisted Strava Web GPX upload (saves the clean GPX, copies the localized ski summary to clipboard, and opens Strava's upload page).

### Changed
- **Safer Post-Save Resource Teardown & Cross-Country Enrichment Guard (`TrackingSessionController`, `SessionEnrichmentCoordinator`)**:
  - Added a 3-second settle delay after saving an activity before launching online weather/DEM/OSM enrichment and Health Connect auto-sync so foreground service teardown, sensor unregistration, UI summary rendering, and GC complete cleanly without double RAM/SQLite spikes.
  - Skipped automatic alpine OSM piste-difficulty matching for flat/rolling Nordic disciplines (`CROSS_COUNTRY`, `SNOWSHOE`) to avoid oversized Overpass bounding-box queries on long cross-country loops.

## [0.34.3] - 2026-12-28

### Fixed
- **Startup Crash (`NullPointerException` in `CombineKt` / `LiveTrackingViewModel`)**:
  - Moved `LiveTrackingViewModel`'s `init` block below all `Flow` property declarations (`fastPreferencesFlow`, `fastGearItemsFlow`, `offlineDownloadStateFlow`, `uiState`) so background coroutines launched on `defaultDispatcher` (specifically `observeChopokLinkGuard()`) can no longer race with `<init>` and pass a `null` `fastPreferencesFlow` into `combine(...)` on cold start.
- **CI Crash Symbol Archiving (`.github/workflows/release-apk.yml`)**:
  - Archived `app/build/outputs/mapping/githubRelease/mapping.txt` into the GitHub Actions build artifacts (`mapping-github-v*.txt`) for instant deobfuscation of GitHub release APK stack traces.

## [0.34.2] - 2026-12-25

### Fixed
- **Bottom-Bar Tab Switching Layout Jump (`PisteLabNavHost`, `SnowForecastScreen`, `HistoryViewModel`, `HistoryScreen`)**:
  - Removed `SnowForecastRoute` from `isEdgeToEdgeTopScreen` in `PisteLabAppScaffold` and zeroed nested `Scaffold`/`TopAppBar` window insets in `SnowForecastScreen` so all 4 bottom navigation tabs share identical top/bottom padding bounds without shifting vertically by the status-bar height during tab switches.
  - Guarded `NavigationBarItem` clicks with `if (!selected)` to avoid redundant navigation on active-tab re-taps.
  - Added `HistoryUiState.isInitialLoading` so `HistoryScreen` no longer flashes the empty-state card on Frame 1 before Room emits recorded sessions.

## [0.34.1] - 2026-12-25

### Changed
- **Cold/Warm App Startup & Frame-1 UI Boot Optimizations (`PisteLabApp`, `MainActivity`, `StartupPrewarmer`, `MapLibreInitializer`, `PisteLabNavHost`, `HealthConnectManager`, `PlatformPlayTipJarManager`, `LiveTrackingViewModel`, `LiveTrackingScreen`)**:
  - Eliminated synchronous main-thread disk I/O, DataStore blocking reads, `PackageManager` IPC, TTS engine binding, `WorkManager` database initialization, Play Billing client construction, and MapLibre native library loading from `Application.onCreate` and `MainActivity.onCreate`.
  - Added `StartupPrewarmer` to pre-warm `UserPreferences`, onboarding route resolution, Gear Locker snapshots, barometer availability, and MapLibre HTTP/PMTiles/offline style caches in parallel on `Dispatchers.IO`, while deferring crash recovery, OSM auto-sync, enrichment/backup sweeps, and GitHub release ETag checks until after Frame 1 commits.
  - Built synchronous Frame-1 `LiveTrackingUiState` from pre-warmed preferences, gear snapshots, and cached preview telemetry while deferring passive preview GPS/GNSS callbacks and moving nearest-resort, slope-weather, and historical speed lookups onto background dispatchers.
- **Regional Resort Catalog, Snow Forecast, Live Status & Resort Explorer Loading Speed (`RegionalResortCatalog`, `LiveStatusFeatureMatcher`, `SnowForecastRepository`, `SnowForecastViewModel`, `ResortLiveStatusRepository`, `ResortLiveStatusSheet`, `OverpassApiClient`, `ResortExplorerRepository`, `ResortExplorerViewModel`)**:
  - Converted `RegionalResortCatalog` (156 Central European resorts) to thread-safe `PUBLICATION` lazy properties with pre-computed normalized search indexes, O(1) exact-match/ID maps, locale-sorted preset caches, and latitude bounding-box pre-filters, alongside reusable `PreparedFacilitiesIndex` lookup tables in `LiveStatusFeatureMatcher`.
  - Decoupled `SnowForecastRepository.observeAvailableResorts()` from `track_points` silhouette scans and added stale-while-revalidate memory + disk cache-first rendering across Snow Forecast, decoded webcam preview bitmaps (`WebcamPreviewRepository`), and Resort Live Status (`CachedBatchHttpLoader`, `ResortLiveStatusViewModel`) with decoupled station, avalanche, and SHMÚ warning updates.
  - Added digest-keyed decoded `OsmAreaDataset` LRU caching in `OverpassApiClient` and two-stage fast preview + shared session track caching in `ResortExplorerRepository` / `ResortExplorerViewModel`.
- **History, Session Detail, Season Passport & Room Cache Latency (`TrackPointDao`, `RoomSkiSessionRepository`, `RoomOsmAreaCacheRepository`, `HistoryMapThumbnailRepository`, `HistoryViewModel`, `TrackSilhouetteBuilder`, `SessionDetailViewModel`, `ElevationSpeedProfileChart`, `SeasonPassportViewModel`)**:
  - Decoupled initial `HistoryUiState` rendering from track-point silhouette and Personal Best queries, added strided untrimmed silhouette SQL queries with early top-8 batch emission and `TrackSilhouetteBuilder` caching, deferred startup `runCount` verification, and made `HistoryMapThumbnailRepository` main-thread lookups lock-free with `RGB_565` fast disk-cache probing prior to Room/GeoJSON reads.
  - Loaded session photo pins and day notes concurrently with in-memory sidecar caches, decoupled initial `SessionDetailUiState` header/KPI rendering from `TrackPoint` analytics, unified point telemetry into a single linear scan, lazy-computed run elevation profiles on expansion, and reduced `buildProfileSamples` allocations from `O(N)` to `O(maxSamples)`.
  - Unified `SeasonPassportCalculator` passes into a single shared background snapshot flow with cached session centroids, parallelized resort badge completion, and instant warm re-entry.

## [0.34.0] - 2026-12-24

### Added
- **Day Notes & Tags in Session Detail & Shareable Ski Card (`SessionNoteRepository`, `SessionDetailScreen`, `SkiCardShareDialog`, `SkiCardGenerator`)**:
  - Added a custom day note / tag (up to 120 characters, e.g. *"Knee-deep powder"*) editable directly from the Session Detail overview and live inside Ski Card Studio, complete with 1-tap preset chips (*Knee-deep powder*, *Bluebird day*, *First tracks*, *Fresh groomers*) across all 12 app languages.
  - Added a quick-pick strip of photos attached to the ski day directly inside Ski Card Studio so users can set any day photo as the card background in 1 tap.
  - Rendered the custom day note as a crisp, high-contrast OLED pill directly on exported 9:16 Story and 4:5 Post Ski Cards (stored as lightweight per-session sidecar files with zero Room schema migration).

### Changed
- **Dependency Updates (`gradle/libs.versions.toml`)**:
  - Updated AndroidX Core (`1.17.0`), Splashscreen (`1.2.0`), AppCompat (`1.8.0`), Lifecycle (`2.10.0`), Activity Compose (`1.13.1`), Browser (`1.10.0`), ExifInterface (`1.4.2`), DataStore (`1.3.0`), WorkManager (`2.12.0`), Concurrent Futures (`1.3.0`), Hilt Navigation Compose (`1.3.0`), Health Connect (`1.1.0` stable, migrated `Metadata.activelyRecorded`), Play Services Location (`21.4.0`) & Wearable (`20.0.1`), Wear Compose (`1.5.0`), Wear Tiles (`1.6.2`), Wear ProtoLayout (`1.4.2`), Play Billing (`9.2.1`), Retrofit (`3.0.0`), OkHttp (`5.3.2`), MapLibre (`13.8.1`), Coroutines (`1.11.0`), and test/ASM tooling — keeping full `compileSdk = 36` compatibility.

## [0.33.2] - 2026-12-24

### Changed
- **Modularized Oversized Compose & MapLibre UI Files**:
  - Split `SkiMapView.kt` (4,155 lines) into focused modules (`SkiMapView.kt`, `SkiMapOverlayInstaller.kt`, `SkiMapControlsAndLegends.kt`, `SkiMapLayersSheet.kt`, `SkiFeatureDetailSheet.kt`).
  - Split `SnowForecastScreen.kt` (2,181 lines), `SettingsScreen.kt` (2,001 lines), and `HistoryScreen.kt` (1,778 lines) into clean, cohesive screen and card modules.
- **Unified Pure-Kotlin Domain & Network Utilities**:
  - Added shared `SecureXmlDomSupport`, `TextNormalizer` (`ß`, `ł`, `đ`, `ø`, `æ`, `œ` transliteration), `HtmlEntityDecoder` (extended European named entities + hex/soft-hyphen cleanup), `JsonFieldSupport`, `SkiResortLiveDataBatchParser`, and `CachedBatchHttpLoader` across regional parsers and repositories.
  - Added shared `GeoBoundingBox` containment/point helpers in `OsmPisteMatcher` across OSM, offline, and replay engines.
- **Database, 1 Hz Tracking, Wear OS, Network & UI Rendering Optimizations**:
  - **Room DB & Flows**: Eliminated 2×–3× full-table `track_points` write amplification during session recalculation, GPX import, and session merge; added lightweight SQL projections (`getValidSkiRunEndpoints`, `getMatchingRunsByOsmFeatures`, `getMaxValidSkiRunSpeedMps`, `getSessionCentroid`, `getPointCountsForSessions`); lazy-loaded `RunCompareViewModel` track points only for the two compared runs; added `.distinctUntilChanged()` across Room and DataStore flows.
  - **1 Hz Live Tracking & Wear OS**: Moved `LiveElevationProfileCalculator` off the multi-Hz `uiState` combine onto a background `DefaultDispatcher` flow, switched `BarometerDataSource` to a zero-allocation ring buffer + insertion sort, eliminated allocations in `TurnAnalyzer.commitLobeIfValid`, deduplicated dual 1 Hz UI wakeups in `WearStandaloneTrackingService`, and switched `WearStandaloneSessionCodec` to zero-`String.format` fixed-point serialization with direct UTF-8 GZIP compression.
  - **ViewModels, Webcams & Parallel HTTP**: Decoupled heavy session analytics from UI control state in `SessionDetailViewModel`, eliminated duplicate session collectors in `HistoryViewModel`, added `inSampleSize` downsampling + 8 MiB `LruCache` + request coalescing in `WebcamPreviewRepository`, unified MapLibre's OkHttp pool, and parallelized independent HTTP requests in `OpenMeteoWeatherService`, `SessionEnrichmentCoordinator`, `TerrariumDemElevationSampler`, `HistoryMapThumbnailRepository`, `ItalyWeatherRepository`, and `SwitzerlandWeatherRepository`.
  - **Compose Canvas & MapLibre JNI**: Cached `Path`/`Brush` construction via `Modifier.drawWithCache` across `ElevationSpeedProfileChart` (with O(log N) binary-search scrubbing), `RunCompareScreen`, `LiveDayElevationProfileCard`, `TenDaySnowfallChartCard`, and `SpeedGradientTrackSilhouette`; deferred 60 Hz recording-dot alpha reads to `graphicsLayer`; replaced `SettingsScreen` accordion `mutableStateMapOf` layout writes with `IntArray`; added `LazyColumn` `contentType` keys; and switched RainViewer radar frames to opacity-toggled layers instead of native source teardown.

### Fixed
- **Android Safe DOM XML Configuration (`DhmzWeatherXmlParser`, `SecureXmlDomSupport`)**: Guarded `DocumentBuilderFactory.isXIncludeAware` and XXE features with `runCatching` so Android's Harmony XML parser never throws `UnsupportedOperationException` when parsing Croatian DHMZ weather/snow feeds.
- **Paused 3D Replay Continuous 60–120 FPS GeoJSON Loop (`RunReplayMapView`)**: Removed the pulsing cursor `haloRadius` from the progressive trail `LaunchedEffect` key so pausing 3D Run Replay no longer rebuilds GeoJSON trails and crosses MapLibre JNI 180–360 times per second.
- **Android Lint & Unused Resources Cleanup**: Resolved Modifier parameter ordering, version catalog (`libs.play.billing.ktx`), KTX `.toUri()`, `LocationDataSource` GNSS `SwitchIntDef`, widget layout baseline/text-size warnings, and removed 5 unused string keys across all 12 locales.

## [0.33.1] - 2026-12-20

### Fixed
- **Settings Category Auto-Scroll (`SettingsScreen`)**: Expanding any settings category group (e.g. switching from *Map & Display* to *Tracking, Watch & Safety* while scrolled down) now automatically scrolls smoothly to the top of the newly opened category so its first setting is immediately visible.
- **Faster Back Navigation to Recording Map (`SkiMapView`)**: Added an in-memory cache for parsed offline OSM GeoJSON overlays and generated MapLibre style JSON, deferred native `MapView` EGL mounting by 2 Compose frames, and skipped redundant empty `setGeoJson` JNI calls so pressing Back from Weather / Snow Forecast to Recording responds smoothly without re-parsing cached resort maps.

## [0.33.0] - 2026-12-19

### Added
- **Shareable Season Card (`SeasonCardGenerator`, `SeasonCardSupport`)**: New **Share season card** button on the Season Passport screen renders a high-resolution `1080x1350` OLED Bento PNG with your ski days, clean distance, total drop, runs, top speed, active ski time, your top resorts and a monthly distance mini chart for the selected season (units follow your km/mi setting, fully localized) and opens the Android share sheet.
- **"Have a backup?" Restore Offer on a Fresh Install (`HistoryScreen`)**: When the ski history is empty, the History tab now offers **Restore backup** next to **Import GPX**, letting you merge a PisteLab `.zip` backup from Google Drive, Files or the phone without opening Settings. Existing ski days are never overwritten.
- **First-Run Guide: Record → History → Snow (`OnboardingScreen`)**: The onboarding now starts with three short guide screens explaining the Record, History and Snow tabs, followed by the existing units (km/mi), piste color system (EU / North America / Japan), GPS and battery steps (6 steps in total). All texts are translated into the 12 app languages.

## [0.32.1] - 2026-12-19

### Fixed
- **Google Play Console "Direct links" (App Links) Errors**: Removed the two unverifiable `https` App Link intent filters (`sompansveta.github.io/PisteLab/group` and `pistelab.app/group`) from `AndroidManifest.xml` that failed Digital Asset Links verification. Ski group invites keep working: the shared HTTPS invite link opens the `docs/group` landing page, which auto-launches `pistelab://group/<CODE>` on Android; the `pistelab://` scheme and pasting invite links in the app are unchanged.

## [0.32.0] - 2026-12-18

### Added
- **Smart Cloud Backup Location Detection & Local-Storage Warning (`AutoBackupPolicy.describeDestination`)**: Classifies configured SAF destinations (Google Drive, OneDrive, Dropbox, Nextcloud / ownCloud, WebDAV, or local device storage) and displays the exact provider + relative path (e.g. `Google Drive` vs. `On this device (not cloud)`). When a backup is accidentally saved locally (e.g. phone `Downloads`), PisteLab displays an actionable amber warning with a 1-tap **Choose Google Drive** button.
- **Google Drive Setup Guide & Link Existing `.zip` Flow (`SettingsAutoCloudBackupSection`)**: Tapping *Google Drive / Cloud File* now shows a clear tip (`☰ → Google Drive → My Drive`) and lets users either **Create new backup file** or **Link existing `.zip` file** (ideal when switching phones or reusing an uploaded archive).
- **"New Phone or Existing `.zip` Backup?" Quick Guide**: Added an inline guide card inside Automatic Cloud Backup explaining that auto-backup only uploads new ski days (never overwriting cloud backups from an empty app) with a direct 1-tap **Import existing `.zip` backup** button across all 12 languages.

### Fixed
- **Visible, Actionable Cloud Backup Errors (`SettingsAutoCloudBackupSection`)**: Manual **Back up now** failures (including `EMPTY_HISTORY` on a fresh install) are no longer silently cleared (`feedbackMessage = null`). They now render a prominent high-contrast bordered warning/error banner directly above the action button with clear guidance and 1-tap **Restore from cloud** or **Reconnect** actions.
- **Empty History Filter Button Bug (`HistoryViewModel`, `HistoryScreen`)**: Fixed an issue where an empty ski history (0 recorded days) erroneously showed a **Reset filters** button instead of **Import GPX** because the default `SkiMode.ALPINE` filter was counted as active even with zero sessions.
- **Instant Tab Switching Back to Recording Screen (`SkiMapView`)**: Deferred native MapLibre `MapView` + OpenGL surface creation by 1 Compose frame (`withFrameNanos`) so switching from History (especially after deleting large GPX sessions) back to Recording renders immediately without UI stutter.

## [0.31.0] - 2026-12-17

### Added
- **Live Day Elevation Profile, Max/Min Altitude & Max Slope (`OverviewHudBody`, `LiveElevationProfileCalculator`)**: Added a live OLED elevation profile chart (with extrema-preserving sawtooth downsampling) plus daily **Max / Min altitude** and **Max slope** (`°` or `%`) directly on the active recording overview screen.

### Changed
- **Clearer Recording Mode Label (`HUD` → `Stats` / `Dáta`)**: Renamed the live recording view toggle from `HUD` to localized **Stats** / **Dáta** / **Data** / **Dane** / **Podatki** / **Podaci** / **Daten** / **Données** / **Dati** / **Datos** / **データ** / **数据** across all 12 app languages so everyday skiers immediately understand the Stats vs. Map toggle.
- **GitHub README, Wiki & Landing Page Refresh**: Updated `README.md`, `docs/index.html`, `docs/i18n.js`, and GitHub Wiki to full 9-country / 156-resort / 12-language parity (incl. Poland, Slovenia, and Croatia Live Packs).

## [0.30.0] - 2026-12-17

### Added
- **Croatia Live Pack (`HR` — 6 Active Ski Resorts, 15 DHMZ Mountain Stations & 16 Verified Webcams)**:
  - **6 Built-In Active Croatian Ski Resort Presets — ALL 6 with Live Lift, Slope & Snow Status**: *Platak* (Gorski Kotar / Rijeka), *Sljeme – Medvednica* (Zagreb), *Čelimbaša – Mrkopalj*, *Mukinje – Plitvice*, *Vučići – Ogulin*, and *Petehovac – Delnice* — backed by a single 15-minute cached batch feed (`skiresort.info/livedatalist.json`) reporting live open/total lifts, open/total piste km, valley/summit snow depth, snow quality, and operating status (abandoned/permanently closed sites such as Bjelolasica are intentionally excluded).
  - **15 Official DHMZ Mountain, Highland & Ski-Area Weather & Snow Stations**: Real-time hourly XML observations (`vrijeme.hr/hrvatska_n.xml`) merged with daily snow depth & 24h new snow XML (`vrijeme.hr/snijeg_n.xml`) across Zavižan (1,594 m), RC Puntijarka / Sljeme (988 m), Parg-Čabar (863 m), Crni Lug – NP Risnjak, NP Plitvička jezera, Gospić, Otočac, Ogulin, Plaški, Bosiljevo, Ličko Lešće, Knin, Rijeka, Zagreb-Maksimir, and Karlovac (SI units, mountain station pressure `*` normalization, 10-min cache with offline stale fallback).
  - **16 Binary-Verified Live HTTPS JPEG Webcams**: Live resort & mountain cameras across Platak (Radeševo, Parking), Sljeme – Medvednica (3 views), Petehovac – Delnice, Fužine, Skrad – Zeleni Vir, Kamačnik, Ogulin (3 views), Korenica / Plitvice, Japetić, and Plešivica.
  - **Honest Avalanche Handling**: Croatia publishes no official daily EAWS / CAAMLv6 avalanche bulletin, so PisteLab displays no fabricated avalanche banner for `HR` resorts.
  - **Unified 9-Country Regional Coverage (`SK`, `CZ`, `AT`, `DE`, `CH`, `IT`, `PL`, `SI`, `HR`)**: Total catalog expanded to **156 resort presets** and **155 built-in live feeds** with `Croatia` (`HR`) filter chips and `hr-*` locale-prioritized country ordering.
- **Croatian App Language (`hr` / Hrvatski — 12th Language) & HGSS Mountain Rescue**:
  - Added complete `res/values-hr/strings.xml` with 100% key parity, natural Croatian skiing/mountaineering terminology, and full CLDR Croatian `<plurals>` (`one`, `few`, `other`).
  - Wired `hr` into `locales_config.xml`, Settings language selector, `EmergencyResolver` (Croatia polygon + `112` / HGSS), and `LocalizationIntegrityTest` (verifying all 12 languages).

## [0.29.0] - 2026-12-17

### Added
- **Slovenia Live Pack (`SI` — 16 Ski Resorts, 24 ARSO Stations, EAWS Avalanche Bulletins & 46 Webcams)**:
  - **16 Built-In Slovenian Ski Resort Presets — ALL 16 with Live Lift, Slope & Snow Status**: *Kranjska Gora*, *Krvavec*, *Vogel – Bohinj*, *Rogla*, *Mariborsko Pohorje – Areh*, *Golte*, *Cerkno*, *Kope*, *Kanin – Sella Nevea*, *Stari Vrh*, *Soriška Planina*, *Velika Planina*, *Trije Kralji*, *Ribniško Pohorje*, *Straža Bled*, and *Gače* — backed by a single 15-minute cached batch feed (`skiresort.info/livedatalist.json`) reporting live open/total lifts, open/total piste km, valley/summit snow depth, snow quality, and operating status.
  - **24 Official ARSO Mountain Weather & Snow Stations**: Real-time 10-minute AMS + Synoptic XML observations (`meteo.arso.gov.si`) across Kredarica (2,514 m), Kanin (2,260 m), Krvavec (1,740 m), Uršlja gora, Vršič, Vogel, Rogla, Rudno polje, Pavličevo sedlo, Rateče, and more (temperature, humidity, wind, gusts, pressure, and snow depth in SI units).
  - **Official ARSO / EAWS Slovenia Avalanche Bulletins (CAAMLv6 JSON)**: Daily danger levels, elevation bands, avalanche problems, dangerous aspects, and snowpack comments across all 8 Slovenian Alpine micro-regions (`SI-1`..`SI-4`, `SI-6`..`SI-8`, `SI-10`), automatically loaded in Slovenian (`sl`) or English (`en`).
  - **46 Binary-Verified Live HTTPS JPEG Webcams**: Direct resort and ARSO mountain webcams across 13 Slovenian resorts plus 5 high-alpine peaks (Kredarica, Pokljuka, Zelenica, Uršlja gora, Pavličevo sedlo).
  - **Unified 8-Country Regional Coverage (`SK`, `CZ`, `AT`, `DE`, `CH`, `IT`, `PL`, `SI`)**: Total catalog expanded to **150 resort presets** and **149 built-in live feeds** with `Slovenia` (`SI`) filter chips and `sl-*` locale-prioritized country ordering.
- **Slovenian App Language (`sl` / Slovenščina — 11th Language)**:
  - Added complete `res/values-sl/strings.xml` with 100% key parity, idiomatic Slovenian skiing/mountaineering terminology, and full CLDR Slovenian `<plurals>` (`one`, `two` dual, `few`, `other`).
  - Wired `sl` into `locales_config.xml`, Settings language selector, and `LocalizationIntegrityTest` (verifying all 11 languages).

## [0.28.3] - 2026-12-16

### Fixed
- **GitHub Repository & CI Polish**: Refreshed `README.md` with a concise 7-country Live Coverage table (134 resorts / 133 live feeds incl. Poland), updated build/flavor instructions (`github` vs. `play`, API 36), added `CONTRIBUTING.md`, `SECURITY.md`, and `.github/PULL_REQUEST_TEMPLATE.md`, and optimized `.github/workflows/ci.yml` with `paths-ignore` for docs/markdown plus explicit flavor tasks.
- **GitHub Pages Privacy Policy Deployment**: Added `docs/privacy.html` to `.github/workflows/pages.yml` so `https://sompansveta.github.io/PisteLab/privacy.html` is published live for Google Play Console verification.
- **Release CI Timeout & Build Speedup**: Increased GitHub Actions release job timeout from `25` to `45` minutes, reused the warm Gradle daemon across steps, and dropped redundant debug APK + Play APK + duplicate lint passes so release builds (GitHub APK + Play AAB + Wear APK/AAB) complete roughly 2× faster without hitting timeouts.

## [0.28.2] - 2026-12-16

### Changed
- **Google Play 2026 Requirements (API 36 + Billing 8.0.0)**: Upgraded `compileSdk` and `targetSdk` to **36** (Android 16) in `:app` and `:wear`, and upgraded Google Play Billing Library in the `play` flavor from `7.1.1` to **`8.0.0`** (`QueryProductDetailsResult` API).

## [0.28.1] - 2026-12-16

### Fixed
- **GitHub Releases APK Asset Selection (Legacy Updater Safety)**: Removed `PisteLab-play-vX.Y.Z-release.apk` from public GitHub Release assets (keeping `PisteLab-play-vX.Y.Z-release.aab` for Google Play Console and the Play APK inside CI workflow artifacts) so older app versions (`<= v0.25.0`) and Obtainium always select the standard GitHub release APK with in-app self-updates enabled.

## [0.28.0] - 2026-12-16

### Added
- **Ski Group Room +24h Extension (`Group`)**: Added a live remaining-time indicator and **Extend +24 h** button in the active ski group room card so multi-day ski trips can keep the same room code and members without creating a new room or re-inviting everyone (repeatable up to 7 days from now).
- **E2EE Peer-Synced Room Expiry**: Extending a room automatically broadcasts the new encrypted expiration timestamp (`roomExpiresAtMs` in beacons and standalone `GroupRoomExtensionEventPayload` when no GPS fix is active yet) so all connected peers in the room automatically receive the +24h extension with 100% backward compatibility.
- **10-Language Localization Parity**: Added all 7 room-expiry and +24h extension strings across all 10 locales (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`).

## [0.27.0] - 2026-12-15

### Added
- **Google Play In-App Tip Jar (`play` flavor only)**: Integrated **Google Play Billing Library v7.1.1** (`playImplementation`, zero Billing SDK footprint in the `github` APK) supporting 3 repeatable consumable tips (`tip_coffee`, `tip_beer`, `tip_skipass`) with localized Play Store pricing, immediate `consumeAsync`, unconsumed purchase reconciliation, and a **PisteLab Supporter** badge in Settings.
- **Early-Adopter Grandfathering**: Persists `firstInstallVersionCode`, `firstInstallTimestampMs`, `isEarlyAdopter`, and `isSupporter` in DataStore (backed up via Android Auto Backup) so early adopters and supporters can automatically keep Pro features free in future releases.
- **10-Language Localization Parity**: Added all 8 Tip Jar strings across all 10 locales (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`).

### Fixed
- **Snow Tab Startup Flash**: Initialized `SnowForecastUiState.isLoadingForecast = true` so opening the **Snow** tab shows a clean loading state instead of briefly flashing the "Search resort" empty state before the last/default resort loads.

## [0.26.0] - 2026-12-15

### Added
- **Google Play Distribution Flavor (`play` vs. `github`)**: Added `distribution` Gradle product flavors so the same codebase builds both:
  - **`github`** (default): retains the built-in GitHub Releases APK self-updater (`REQUEST_INSTALL_PACKAGES`) and Ko-fi/Revolut support links for GitHub Releases & Obtainium.
  - **`play`** (100% Google Play compliant): strips `REQUEST_INSTALL_PACKAGES` from the merged `AndroidManifest.xml`, disables the in-app APK downloader/updater (`ENABLE_SELF_UPDATER = false`), and hides external payment links (`ENABLE_EXTERNAL_DONATIONS = false`).
- **Google Play Privacy Policy Page (`docs/privacy.html`)**: Published bilingual (EN/SK) Privacy Policy for Google Play Console (`https://sompansveta.github.io/PisteLab/privacy.html`).
- **Automated Play Store CI Packaging**: Updated `.github/workflows/release-apk.yml` to build and sign `PisteLab-play-vX.Y.Z-release.aab`, `PisteLab-play-vX.Y.Z-release.apk`, and `PisteLab-wear-vX.Y.Z-release.aab` alongside the standard GitHub Release APKs.

## [0.25.0] - 2026-12-15

### Added
- **Smart Morning Brief (`Snow` tab)**: One-line human summary at the top of the Snow Forecast tab synthesizing fresh powder, summit wind warnings, and open lift counts from live data.
- **Quick "Wow" Action Bar (`SessionDetail`)**: Added 1-tap **3D Replay**, **Ghost Compare**, and **Ski Card** buttons directly under the main KPI strip on every ski day.
- **Resort Explorer Quick Entry (`History`)**: Surfaced a direct 1-tap **Resort Explorer** entry card in History so skiers immediately discover piste completion percentages.

### Changed
- **Bottom Navigation Bar (`Track · History · Snow · Settings`)**: Replaced the duplicate `Group` tab with **Snow** (3-tab forecast, mountains/avalanches, cameras/lifts) and placed **History** right beside **Track**; Group remains 1 tap away from the Track top bar with a back button.
- **Post-Session Celebration & Auto Car-Drive Trim**: Promoted **Share Ski Card** as the primary action on the post-session summary sheet, and wired normal long-press **Stop** to automatically trim trailing car-drive segments whenever driving was detected.
- **Cleaner Settings & Live Status**: Collapsed technical display options (**Slope unit** & **Piste color scheme**) behind an expandable **Advanced display options** toggle, and removed technical API provider names from the Live Status header subtitle.
- **10-Language Localization Parity**: Added all new strings across all 10 supported locales (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`).

## [0.24.0] - 2026-12-15

### Changed
- **Shared Resort Picker Bottom Sheet (`RegionalResortPickerSheet`)**: Replaced the 3 always-visible top rows (country filter, search field, and resort chip strip) in both **Live Resort Status** and **Snow Forecast** with a single clickable resort title pill (`Resort Name ▾`) that opens a clean, searchable resort picker sheet with country filters, favorites, and GPS quick-select.
- **Cleaner Live Resort Status Sheet**: Moved the "Show on map" toggle into a compact header icon button, shortened summary tile labels (`Lifts`, `Slopes`, `Snow`) with adaptive typography so snow depth ranges never truncate, and condensed the summit high-wind advisory into a crisp 1–2 line alert strip.
- **3-Tab Snow Forecast Screen**: Organized the long single-column forecast scroll into 3 focused tabs — **Forecast** (hero summary, snowfall chart, 7–10 day list), **Mountains** (live regional stations, weather alerts, EAWS avalanche bulletin with alert indicator dot), and **Cameras & Lifts** (live lift summary + verified webcams).
- **Decluttered Track Map & History**: Removed the duplicate floating "Lift status" badge from the pre-start map (keeping a single consistent resort/lift status pill beside the discipline selector), and collapsed **Discipline breakdown** and **Personal bests** behind a compact expandable **Records & stats** row in History so ski days appear immediately above the fold.
- **10-Language Localization Parity**: Added all new UI labels across all 10 supported locales (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`).

## [0.23.0] - 2026-12-15

### Added
- **Poland Live Pack (`PL`):**
  - **20 Live Polish Ski Resorts:** Full coverage across Tatry/Podhale, Pieniny, Beskidy, and Sudety — including **Szczyrk Mountain Resort** (TMR Live), 8 **Tatry Super Ski** JSON resorts (*Kotelnica Białczańska*, *Rusiń-Ski*, *Jurgów*, *Szymoszkowa*, *Harenda*, *Czorsztyn-Ski*, *GrapaSki*, *Ski Suche*), 3 **PKL** resorts (*Kasprowy Wierch*, *Jaworzyna Krynicka*, *Mosorny Groń*), plus *Zieleniec*, *Czarna Góra*, *Szrenica*, *Karpacz Kopa*, *Świeradów Ski & Sun*, *Wisła Soszów*, *Wisła Nowa Osada*, and *Korbielów Pilsko*.
  - **Official IMGW-PIB Mountain Weather Stations:** 30+ live Polish mountain weather stations powered by official IMGW-PIB `/synop` and `/meteo` feeds with wind gusts and SI telemetry.
  - **Official Polish EAWS Avalanche Bulletins (TOPR & GOPR):** Daily official EAWS avalanche bulletins across all 4 Polish mountain regions — **TOPR** (`PL-12` Tatry) and **GOPR** (`PL-01` Karkonosze, `PL-02` Babia Góra, `PL-03` Bieszczady) — with expandable details and direct portal links.
  - **Verified Live Webcams & `Poland` (`PL`) Filter:** Verified live HTTPS webcams and a new **Poland (`PL`)** regional country filter across **Live Status**, **Snow Forecast**, and **Resort Explorer** with full 10-language localization parity.

## [0.22.5] - 2026-12-14

### Fixed & Changed
- **Snow Forecast — Full-Screen Edge-to-Edge Layout:** Removed double top/bottom system-bar padding caused by nesting `SnowForecastScreen`'s own `Scaffold` inside the root `PisteLabNavHost` `Scaffold` so Snow Forecast now fills the entire screen cleanly.
- **Track Screen — Restored Compact Discipline Pill & Nearest Resort + Open Lifts Badge:** Restored the sleek compact pill design for the pre-start discipline selector (with instant-close bottom sheet picker) and added a live **Nearest Resort + Open Lifts** pill (e.g. `Jasná · 14/18`) right beside it based on GPS position (tapping opens **Live Status**).
- **Track Screen — Removed Duplicate Snowflake Icon:** Removed the redundant top-right snowflake icon from `LiveCompactTopBar` (Snow Forecast is now opened directly by tapping the **Slope weather** card below the map).

## [0.22.4] - 2026-12-14

### Removed & Cleaned Up
- **Obsolete Code & Dead Facades:** Removed the unused `GeoidOffsetModel` compatibility facade (migrated test references directly to `GeoidModel`), removed unused `PisteLabConfig` constants (`APP_NAME`, `DEEP_LINK_SCHEME`, empty `PAYPAL_SUPPORT_URL`), removed the dead PayPal support button branch in Settings, removed the unused `onOpenForecastClick` callback parameter on `ActiveLiveMapBody`, removed the obsolete `Build.VERSION.SDK_INT >= Build.VERSION_CODES.O` check in `AppUpdateInstaller` (`minSdk = 26`), and eliminated the redundant `else` compiler warning in `ItalianNativeResortStatusParser`.
- **Unused Resources & Imports:** Pruned **16 unused string keys** across all **10 locales** (160 XML entries) flagged by Android Lint and cleaned **463 unused/duplicate imports** across 24 Kotlin source files.

## [0.22.3] - 2026-12-14

### Changed
- **Modern Unified Discipline Picker (Track & History):** Redesigned the pre-start discipline selector into a sleek accented capsule pill (`ModernDisciplineTriggerPill`) with a circular icon badge and switcher chevron, backed by a 2-column tactile card-grid `ModalBottomSheet` (`DisciplinePickerBottomSheet`) with instant selection and smooth auto-close.
- **History Discipline Filter — Bottom Sheet Instead of Dropdown:** Replaced the History tab's discipline dropdown menu with the exact same modern bottom-sheet picker (including the *All* option) for a consistent experience across **Track** and **History**.

## [0.22.2] - 2026-12-14

### Fixed & Changed
- **Live Status Sheet — Unified Full-Sheet Scrolling:** Refactored `ResortLiveStatusSheetContent` into a single unified `LazyColumn` below the compact resort title bar so the entire sheet (filters, search, alerts, summary tiles, and all lifts/pistes) scrolls smoothly instead of trapping the facility list in a small bottom strip.
- **Track Screen — Pre-Start Slope Weather Card (Temp & Wind):** Removed the duplicate GPS status pill from below the map (GPS status remains solely in the top-right bar) and added a dedicated **Slope weather** card next to **Altitude** showing live temperature and wind speed (tapping opens the snow forecast; respects the *Weather* visibility toggle in Settings).
- **Pre-Start Discipline Picker — Instant Auto-Close:** Selecting a winter discipline in the pre-start setup sheet now immediately applies the selection and smoothly dismisses the sheet without requiring a tap on the close (`×`) button.
- **GPS Signal Detail Sheet — Smooth Close Animation:** Frozen live 1 Hz diagnostic updates while `ModalBottomSheet` is animating or being dragged to dismiss (plus added `navigationBarsPadding()`), eliminating the bounce/stutter glitch during dismissal.
- **Settings — Standalone Collapsible Support Category:** Moved **Support Development** (Ko-fi / Revolut) into its own collapsible 5th category card at the bottom of **Settings** (collapsed by default like the other categories).

## [0.22.1] - 2026-12-14

### Changed
- **Settings — Always-Visible Support Card:** Moved the **Support Development** (Ko-fi / Revolut) card out of the collapsible *App & Updates* accordion so it is always immediately visible at the bottom of **Settings**.
- **Track Screen — Text-Only GPS Status:** Replaced numeric GPS accuracy (`±m`) and satellite counts (`sat L5`) on the main Track screen and pre-start strip with a clear text-only GPS status label (*GPS Strong / Good / Weak / Searching*); tapping the status pill still opens the full **GPS Signal Detail** sheet with all coordinates, satellites, and sensor metrics.
- **Map & History Cleanup:** Removed the **Forecast** badge from the pre-start/active ski map and from the **History** tab header, and moved **Live Status** to the top-start map row directly alongside **Save offline** (with **Live Status** placed first).

## [0.22.0] - 2026-12-14

### Changed
- **UX & Glove-Ergonomics Simplification (`A1`–`A4`):**
  - **A1 — Collapsible Settings Reorganization:** Reorganized Settings into 4 clean collapsible groups (*Map & Display*, *Tracking, Watch & Safety*, *Backup, Offline & Integrations*, *App, Updates & Support*) for faster navigation and less visual clutter.
  - **A2 — Unified Map Layers Sheet & Decluttered Map Canvas:** Consolidated Base Map, 3D Terrain Tilt, Live Lifts/Pistes/Queues, and Precipitation Radar into a single **Map Layers** bottom sheet, decluttering the map canvas to 3 glove-friendly buttons (**Recenter**, **Layers**, **Fullscreen**).
  - **A3 — Instant 114-Resort Search, Pinned Favorites & Recently Viewed:** Added instant search across all 114 built-in ski resorts (`SK`, `CZ`, `AT`, `DE`, `CH`, `IT`), with **Pinned Favorites** and **Recently Viewed** resorts always shown first in **Live Status** and **Snow Forecast**.
  - **A4 — Streamlined 1-Tap Pre-Start Screen:** Simplified the pre-recording screen to a 1-tap start with a compact remembered **Discipline & Gear** pill that opens a quick picker bottom sheet on demand.

## [0.21.0] - 2026-12-14

### Added
- **Slovakia Pro Pack — 15/15 (100%) Live Slovak Resorts, SHMÚ Warnings, Animated Radar, Queue Badges & Chopok Link Guard:**
  - **Vrátna Malá Fatra Live Feed (3 Sectors):** Added live lift, slope & snow depth feed across **Paseky**, **Chleb**, and **Poludňový Grúň** (`holidayinfo.sk`), bringing Slovakia to **15/15 (100%) live resorts** and raising the global total to **113 built-in live feeds** across **114 regional presets** (`15/15 SK`, `11 CZ`, `24 AT`, `18 DE`, `20 CH`, `25 IT`) and **200+ verified live webcams**.
  - **Official SHMÚ District Weather Warnings & Animated Precipitation Radar:** Added 1st–3rd degree official SHMÚ weather warnings (mountain wind, snow/ice, snow drifts, low temperatures) mapped to all 15 Slovak ski resorts, plus an animated live precipitation radar overlay (**RainViewer**) with Play/Pause and timeline scrubber directly on the ski map.
  - **Live Lift Queue Wait Badges on Map & Fastest Lift Tip:** Added color-coded wait-time pills (`0–5m` green, `6–15m` amber, `15m+` red) rendered at lift bottom stations directly on the ski map (Jasná, Tatranská Lomnica, Štrbské Pleso, Starý Smokovec, and other reporting resorts) alongside a live **"Fastest nearby lift"** recommendation.
  - **Chopok North ↔ South Link Guard & Last-Lift Alert (Phone & Wear OS):** Automatically detects your session start side in Jasná (**North** vs. **South**) and triggers clear alerts with tactile haptic vibration on both your Android phone and **Wear OS** watch if you are on the opposite side when the return link (`A1`/`A2`) goes on wind hold or closes, Chopok ridge wind exceeds the safety threshold, or the last lift (`15:30`) is within 45 minutes.
  - **10-Language Localization & Docs:** Localized all new Slovakia Pro Pack strings across all 10 Android locales (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`) and updated the 10-language landing page, Obtainium manifest, and GitHub Wiki.

## [0.20.0] - 2026-12-14

### Added
- **Italy Live Pack — 25 Built-In Italian Resorts & 25 Live Lift/Slope/Snow Feeds (`ItalianResortCatalog`, `BuiltInLiveFeedTarget`, `IntermapsResortStatusParser`, `ItalianNativeResortStatusParser`, `ResortLiveStatusRepository`):**
  - Added **25 built-in Italian ski resort presets — ALL 25 with live lift, slope & snow operational status (zero API keys, 10-minute memory + disk cache with offline stale fallback)**:
    - *6 Intermaps Live JSON feeds:* **Kronplatz – Plan de Corones**, **3 Zinnen Dolomites**, **Sulden am Ortler – Solda**, **Meran 2000**, **Ratschings–Jaufen**, and **Tarvisio – Monte Lussari**.
    - *11 Open Data Hub South Tyrol CC0 JSON feeds (`ItalianNativeResortStatusParser`):* **Val Gardena – Alpe di Siusi**, **Alta Badia**, **Cortina d'Ampezzo**, **Arabba – Marmolada**, **Val di Fassa – Carezza**, **Val di Fiemme – Obereggen**, **Ski Civetta**, **San Martino di Castrozza – Rolle**, **Rio Pusteria – Gitschberg Jochtal / Plose**, **Schnalstal Glacier – Val Senales**, and **Skiworld Ahrntal**.
    - *8 Tier-1 native feeds (`ItalianNativeResortStatusParser`):* **Madonna di Campiglio – Pinzolo – Folgarida**, **Ponte di Legno – Tonale – Presena**, **Paganella Ski**, **Livigno**, **Bormio Ski**, **Breuil-Cervinia – Valtournenche**, **La Thuile – Espace San Bernardo**, and **Pila**.
  - Expanded `RegionalResortCatalog` and `RegionalCountryFilterRow` to **`All / SK / CZ / AT / DE / CH / IT`** across **114 built-in regional presets** (`15 SK + 12 CZ + 24 AT + 18 DE + 20 CH + 25 IT`) and **112 built-in live feeds** (`14 SK + 11 CZ + 24 AT + 18 DE + 20 CH + 25 IT`) with locale-prioritized ordering in **Snow Forecast**, **Resort Explorer**, and the **Live Status Bottom Sheet** (auto-seeded to the active resort's country).
- **Official Italian Alpine Weather & Snow Stations — 1,000+ Live Stations (`ItalyWeatherModels`, `ItalianStationsAndWebcams`, `OdhSouthTyrolStationParser`, `VdaCentroFunzionaleStationParser`, `ArpaLombardiaStationParser`, `ArpaPiemonteStationParser`, `ItalyWeatherRepository`):**
  - Added region-targeted official Italian alpine station networks with 15-minute telemetry cache (`cacheDir/italy_live_cache/`), 24-hour station registry cache, and offline stale fallback in strict SI units (`°C`, `m/s`, `m`, `hPa`, `%`, `degrees`, with `>= 18 m/s` wind-hold risk highlight):
    - **Open Data Hub South Tyrol + MeteoTrentino:** **274 live stations** + **81 ski snow points** + **55 Trentino snow fields**.
    - **Centro Funzionale Valle d'Aosta:** **92 stations** up to 3,100 m.
    - **ARPA Lombardia:** **317 active stations / 50 snow sensors**.
    - **ARPA Piemonte:** **374 stations / 79 snow sensors**.
- **Official Italian EAWS CAAMLv6 Avalanche Bulletins — 119 Alpine Micro-Regions (`ItalianAvalancheCatalog`, `ItalianAvalancheScope`, `ItalyAvalancheRepository`, `EawsCaamlv6AvalancheParser`):**
  - Added daily EAWS CAAMLv6 JSON avalanche bulletins covering **119 Italian Alpine micro-regions** across **Euregio Tirol–South Tyrol–Trentino** (`IT-32-BZ` 29 + `IT-32-TN` 21 = 50 micro-regions), **AINEVA** (`IT-21` Piedmont, `IT-23` Valle d'Aosta, `IT-25` Lombardy, `IT-34` Veneto, `IT-36` Friuli-Venezia Giulia, `IT-57` Marche = 68 micro-regions), and **Livigno** (`IT-25-SO-LI`, with automatic AINEVA Lombardy fallback), parsed via the shared `EawsCaamlv6AvalancheParser` with 1-hour offline cache, off-season expiration handling, and official provider attributions.
- **50 Binary-Verified Direct HTTPS JPEG Italian Webcams (`ItalianStationsAndWebcams`, `WebcamPreviewRepository`):**
  - Added **50 binary-verified live HTTPS JPEG webcams** (2 per resort across all 25 Italian resorts: **Panomax**, **Feratel**, **`foto-webcam.eu`**, and official resort cameras — **200+ verified live webcams total** across SK, CZ, AT, DE, CH & IT) with 5-minute preview cache and Chrome Custom Tabs live launch.
- **Architecture, Shared Coordinator & 10-Language Localization:**
  - Extended `RegionalMountainDataCoordinator`, `SlovakiaLiveUiMappers`, and `ResortLiveStatusSheet` with `ResortCountry.IT` while keeping Room database schema unchanged at `version = 1` and pure-Kotlin `domain/italy/` strictly in SI units.
  - Localized all new Italy & `SK + CZ + AT + DE + CH + IT` regional strings across all 10 Android locales (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`) and updated the 10-language landing page, Obtainium manifest, and GitHub Wiki.

## [0.19.0] - 2026-12-14

### Added
- **Switzerland Live Pack (Variant B) — 20 Built-In Swiss Resorts & 20 Live Lift/Slope/Snow Feeds (`SwissResortCatalog`, `BuiltInLiveFeedTarget`, `IntermapsResortStatusParser`, `SwissNativeResortStatusParser`, `ResortLiveStatusRepository`):**
  - Added **20 built-in Swiss ski resort presets — ALL 20 with live lift, slope & snow operational status (zero API keys, 10-minute memory + disk cache with offline stale fallback)**:
    - *16 Intermaps Live JSON feeds:* **Verbier – 4 Vallées**, **Jungfrau Region**, **Davos Klosters**, **Arosa Lenzerheide**, **Samnaun – Silvretta Arena**, **Gstaad**, **Saas-Fee / Saastal**, **Aletsch Arena**, **Andermatt–Sedrun–Disentis**, **Toggenburg**, **Engelberg–Titlis**, **Engadin St. Moritz**, **Corvatsch / Furtschellas**, **Hoch-Ybrig**, **Grächen**, and **Lauchernalp – Lötschental**.
    - *4 Tier-1 native feeds (`SwissNativeResortStatusParser`):* **Zermatt – Matterhorn**, **Flims Laax Falera**, **Adelboden–Lenk**, and **Flumserberg**.
  - Expanded `RegionalResortCatalog` and `RegionalCountryFilterRow` to **`All / SK / CZ / AT / DE / CH`** across **89 built-in regional presets** (`15 SK + 12 CZ + 24 AT + 18 DE + 20 CH`) and **87 built-in live feeds** (`14 SK + 11 CZ + 24 AT + 18 DE + 20 CH`) with locale-prioritized ordering in **Snow Forecast**, **Resort Explorer**, and the **Live Status Bottom Sheet** (auto-seeded to the active resort's country).
- **Official Swiss Mountain Weather & Alpine Snow Stations (`SwitzerlandWeatherModels`, `SwissStationsAndWebcams`, `SlfImisStationParser`, `MeteoSwissStationParser`, `SwitzerlandWeatherRepository`):**
  - Added **207 high-alpine SLF IMIS stations** (`measurement-api.slf.ch`) and **160 MeteoSwiss 10-minute SwissMetNet stations** (`data.geo.admin.ch` `VQHA80.csv`) providing live air temperature, wind speed & gusts (`>= 18 m/s` wind-hold risk highlight), wind direction, and daily total/new snow depth in SI units with offline stale fallback.
- **Official Swiss EAWS CAAMLv6 Avalanche Bulletins (`SwissAvalancheCatalog`, `SwitzerlandAvalancheRepository`, `EawsCaamlv6AvalancheParser`):**
  - Added official **WSL SLF Davos** daily EAWS CAAMLv6 JSON bulletins (`aws.slf.ch/api/bulletin/caaml/{en,de,fr,it}/json`) covering all **133 Swiss micro-regions (`CH-*`)** in 4 native languages (`en`, `de`, `fr`, `it`), parsed via the shared `EawsCaamlv6AvalancheParser` with 1-hour offline cache, off-season expiration handling, and mandatory WSL SLF Davos attribution.
- **40 Binary-Verified Direct HTTPS JPEG Swiss Webcams (`SwissStationsAndWebcams`, `WebcamPreviewRepository`):**
  - Added **40 binary-verified live HTTPS JPEG webcams** across Switzerland combining **Roundshot**, **Feratel**, **Panomax**, **`sky-cam.ch`**, and official resort cameras (**150+ verified live webcams total** across SK, CZ, AT, DE & CH) with 5-minute preview cache and Chrome Custom Tabs live launch.
- **Architecture, Shared Coordinator & 10-Language Localization:**
  - Extended `RegionalMountainDataCoordinator`, `SlovakiaLiveUiMappers`, and `ResortLiveStatusSheet` with `ResortCountry.CH` while keeping Room database schema unchanged at `version = 1` and pure-Kotlin `domain/switzerland/` strictly in SI units.
  - Localized all new Switzerland & `SK + CZ + AT + DE + CH` regional strings across all 10 Android locales (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`) and updated the 10-language landing page, Obtainium manifest, and GitHub Wiki.

### Changed
- **Settings Cleanup (`SettingsScreen`, `SettingsViewModel`, `LiveStatusPreferencesRepository`, `ResortLiveStatusRepository`, `ResortLiveStatusSheet`):** Removed the custom Liftie / JSON resort feed URL configuration section and moved the **Show status overlay on map** toggle up into the **Mountain Data Display** category alongside the Weather, Avalanche, Open lifts, and Open pistes switches.

## [0.18.0] - 2026-12-14

### Added
- **Germany Live Pack (Variant B) — 18 Built-In German Resorts & 18 Live Lift/Slope/Snow Feeds (`GermanResortCatalog`, `BuiltInLiveFeedTarget`, `IntermapsResortStatusParser`, `GermanHtmlResortStatusParser`, `ResortLiveStatusRepository`):**
  - Added **18 built-in German ski resort presets — ALL 18 with live lift, slope & snow operational status (zero API keys, 10-minute memory + disk cache with offline stale fallback)** across the Bavarian Alps (12) and German Mittelgebirge (6):
    - *13 Intermaps Live JSON feeds:* **Zugspitze (Zugspitzplatt)**, **Garmisch-Classic**, **Oberstdorf-Kleinwalsertal**, **Brauneck-Lenggries**, **Spitzingsee-Tegernsee**, **Sudelfeld-Bayrischzell**, **Balderschwang**, **Grasgehren**, **Jenner**, **Feldberg (Schwarzwald)**, **Großer Arber**, **Winterberg Skiliftkarussell**, and **Fichtelberg / Oberwiesenthal**.
    - *5 pure-Kotlin SSR HTML feeds (`GermanHtmlResortStatusParser`):* **Winklmoosalm-Steinplatte**, **Oberjoch (Bad Hindelang)**, **Willingen (Sauerland)**, **Wurmberg / Braunlage**, and **Wendelstein** (handling German HTML entities, soft hyphens, wind-hold notices, slope difficulties, and SI snow depths).
  - Expanded `RegionalResortCatalog` and `RegionalCountryFilterRow` to **`All / SK / CZ / AT / DE`** across **69 built-in regional presets** (`15 SK + 12 CZ + 24 AT + 18 DE`) and **67 built-in live feeds** (`14 SK + 11 CZ + 24 AT + 18 DE`) with locale-prioritized ordering in **Snow Forecast**, **Resort Explorer**, and the **Live Status Bottom Sheet** (auto-seeded to the active resort's country).
- **33 Official German Mountain Weather & Alpine Snow Stations (`GermanyWeatherModels`, `GermanStationsAndWebcams`, `LwdBayernStationParser`, `DwdPoiCsvParser`, `GermanyWeatherRepository`):**
  - Added **20 LWD Bayern high-alpine 10-minute stations** (`api-la-dok.bayern.de/public/weatherWeb/{id}` — including *Zugspitze*, *Nebelhorn*, *Fellhorn*, *Brauneck*, *Spitzingsee*, *Wendelstein*, *Schneibsteinhaus/Jenner*, *Reiteralpe*, and more) providing measured total snow depth (`HS`), computed 24-hour new snow (`HSD24`), air temperature, wind speed & gusts (`>= 18 m/s` wind-hold risk highlight), and wind direction in SI units with paired wind/snow tick-lag resilience.
  - Added **13 DWD Open Data mountain stations** (`opendata.dwd.de/weather/weather_reports/poi/{wmoId}-BEOB.csv`, CC BY 4.0 / GeoNutzV — including *Zugspitze 10961*, *Feldberg 10908*, *Großer Arber 10791*, *Fichtelberg 10578*, *Brocken 10453*, *Kahler Asten / Winterberg 10427*, *Oberstdorf 10948*, *Garmisch-Partenkirchen 10963*, *Hohenpeißenberg 10962*, *Wasserkuppe 10544*, *Schmücke 10552*, *Zinnwald-Georgenfeld 10582*, and *Kleiner Feldberg 10635*) with concurrent fetch, co-located station merging, and offline stale fallback.
- **Official Bavarian EAWS CAAMLv6 Avalanche Bulletins (`GermanAvalancheCatalog`, `GermanyAvalancheRepository`, `EawsCaamlv6AvalancheParser`):**
  - Added official **Lawinenwarndienst Bayern** daily EAWS CAAMLv6 JSON bulletins (`static.de-by.lawinen-warnung.eu/bulletins/latest/DE-BY_{de,en}_CAAMLv6.json` with EAWS daily archive fallback) covering all **10 Bavarian micro-regions (`DE-BY-11`..`DE-BY-60`)** in native German (`de`) and English (`en`), parsed via the shared `EawsCaamlv6AvalancheParser` with 1-hour offline cache, off-season expiration handling, zero network calls for non-alpine Mittelgebirge, and mandatory Lawinenwarndienst Bayern attribution.
- **40 Verified Direct HTTPS JPEG German Webcams (`GermanStationsAndWebcams`, `WebcamPreviewRepository`):**
  - Added **40 binary-verified direct HTTPS JPEG webcams** across Bavarian Alps and Mittelgebirge resorts combining **`foto-webcam.eu`** (compliant 16:9 uncropped `ContentScale.Fit` rendering with clickable attribution), **Feratel**, and official resort cameras with 5-minute preview cache and Chrome Custom Tabs live launch.
- **Architecture, Shared Coordinator & 10-Language Localization:**
  - Extended `RegionalMountainDataCoordinator`, `SlovakiaLiveUiMappers`, and `ResortLiveStatusSheet` with `ResortCountry.DE` while keeping Room database schema unchanged at `version = 1` and pure-Kotlin `domain/germany/` strictly in SI units.
  - Localized all new Germany & `SK + CZ + AT + DE` regional strings across all 10 Android locales (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`) and updated the 10-language landing page, Fastlane changelogs, Obtainium manifest, and GitHub Wiki.
- **Mountain Data Visibility Toggles in Settings (`UserPreferences`, `SettingsScreen`, `SkiMapView`, `ResortLiveStatusSheet`, `SnowForecastScreen`, `SessionDetailViewModel`):**
  - Added 4 individual visibility switches in Settings (**Weather**, **Avalanche information**, **Open lifts**, and **Open pistes**, all enabled by default) persisted in DataStore and included in backup restore, allowing users to independently hide or show weather/stations/forecasts, avalanche bulletins, live lift status, and live piste status across the map overlays, Tap-to-Inspect, Live Status sheet, Snow Forecast, and Session Detail.

### Changed
- **Landing Page Copy & Formatting Overhaul (`docs/index.html`, `docs/i18n.js`):** Simplified all website text across all 10 languages to focus on clear user benefits instead of internal technical jargon, streamlined feature cards to a balanced 8-card grid, balanced both spotlight sections, and added structured bullet/numbered-step formatting to FAQ answers (supported resorts and Wear OS setup).

## [0.17.0] - 2026-12-14

### Added
- **Austria Live Pack — 24 Built-In Austrian Resorts & Unified Live Lift/Slope Feeds (`AustrianResortCatalog`, `BuiltInLiveFeedTarget`, `IntermapsResortStatusParser`, `TmrResortStatusParser`, `LiveStatusFeatureMatcher`, `ResortLiveStatusRepository`):**
  - Added **24 built-in Austrian ski resort presets — ALL 24 with live lift & slope operational status (zero API keys, 10-minute memory + disk cache with offline stale fallback)** spanning three Alpine clusters:
    - *East Austria (8):* **Stuhleck**, **Semmering – Hirschenkogel**, **Hochkar**, **Lackenhof am Ötscher**, **Schladming – Dachstein (Planai / 4-Berge)**, **Kreischberg**, **Dachstein West**, **Hinterstoder**.
    - *Salzburg & Kärnten (8):* **Obertauern**, **Snow Space Salzburg (Ski amadé)**, **Saalbach Hinterglemm Leogang Fieberbrunn**, **Kitzsteinhorn – Kaprun**, **Zell am See – Kaprun**, **Nassfeld**, **Mölltaler Gletscher** (TMR), **Ankogel – Mallnitz** (TMR).
    - *Tirol & Vorarlberg (8):* **Kitzbühel (KitzSki)**, **Sölden**, **Ischgl – Silvretta Arena**, **Ski Arlberg**, **Zillertal Arena**, **Hintertuxer Gletscher**, **SkiWelt Wilder Kaiser – Brixental**, **Muttereralm** (TMR).
  - Added unified **Intermaps Live JSON** (`IntermapsResortStatusParser`) for 21 Austrian resorts via `winter.intermaps.com` & `zillertal.intermaps.com` (live `OPEN` / `CLOSED` / wind-hold `closed_atmos` -> `WIND_HOLD` / `SCHEDULED` / avalanche closure states) plus 3 **TMR Austria** live feeds (`Mölltaler Gletscher`, `Ankogel – Mallnitz`, `Muttereralm`) with snow depth & surface quality grade, enhanced with German `ß -> ss` normalization and German lift/piste keyword matching in `LiveStatusFeatureMatcher`.
  - Expanded `RegionalResortCatalog` and `RegionalCountryFilterRow` to **`All / SK / CZ / AT`** across **51 built-in regional presets** (`15 SK + 12 CZ + 24 AT`) and **49 built-in live feeds** (`14 SK + 11 CZ + 24 AT`) with locale-prioritized ordering in **Snow Forecast**, **Resort Explorer**, and the **Live Status Bottom Sheet** (auto-seeded to the active resort's country).
- **Slovakia Live Pack v2 — 15 Resort Presets, 14 Live Feeds, 20 SHMÚ Stations & 36 Verified Webcams (`SlovakResortCatalog`, `BuiltInLiveFeedTarget.SlovakHtmlResort`, `SlovakHtmlResortStatusParser`, `ResortLiveStatusRepository`):**
  - Expanded `SlovakResortCatalog` from 9 to **15 Slovak ski resort presets**, adding **Snowparadise Veľká Rača**, **Malinô Brdo – Ružomberok**, **Winter Park Martinky**, **Orava Snow**, **Snowland Valčianska dolina**, and **Ski Telgárt** alongside the 9 existing resorts (**Jasná – Nízke Tatry**, **Tatranská Lomnica**, **Štrbské Pleso**, **Starý Smokovec – Hrebienok**, **Donovaly**, **Roháče – Spálená**, **Bachledka**, **Kubínska hoľa**, and **Vrátna**).
  - Expanded Slovak live lift, slope, and snow status coverage from 4 to **14 built-in zero-config Slovak live feeds** by adding `BuiltInLiveFeedTarget.SlovakHtmlResort` (`SlovakHtmlResortKey`) and pure-Kotlin **`SlovakHtmlResortStatusParser`** wired into `ResortLiveStatusRepository` (with parallel optional `snowUrl`/`liftsUrl` fetch, dual-endpoint partial-failure resilience, and non-poisoning stale cache) for **10 additional resorts**: **Donovaly** (`parksnow.sk` live JSON), **Roháče – Spálená**, **Bachledka**, **Kubínska hoľa**, **Snowparadise Veľká Rača**, **Malinô Brdo – Ružomberok**, **Winter Park Martinky**, **Orava Snow**, **Snowland Valčianska dolina**, and **Ski Telgárt** (joining the 4 TMR feeds; **Vrátna** stays preset-only due to commented-out upstream HTML).
  - Expanded `SlovakResortCatalog.ALL_SHMU_STATIONS` from 8 to **20 verified SHMÚ Open Data 1-minute AWS stations** (adding *Kojšovská hoľa*, *Tatranská Javorina*, *Podbanské*, *Donovaly*, *Tatranská Lomnica*, *Oravice*, *Liptovská Osada*, *Oravský Podzámok*, *Ružomberok – Štiavnička*, *Žabokreky pri Martine*, *Čadca*, and *Žilina* from the existing single-request 1-minute JSON feed) while keeping HZS EAWS avalanche coverage across all 8 mountain ranges (`SK-01`..`SK-08`).
  - Added **22 new verified direct HTTPS JPEG webcam snapshots** (**36 SK webcams total**) across **Donovaly** (IPCamLive & Feratel), **Bachledka**, **Malinô Brdo**, **Winter Park Martinky**, and **Ski Telgárt** with proper Feratel / official resort attribution.
- **Official Austrian Mountain Weather & High-Alpine Snow Stations (`AustriaWeatherModels`, `AustrianStationsAndWebcams`, `GeoSphereTawesParser`, `LwdSnowStationParser`, `AustriaWeatherRepository`):**
  - Added official **GeoSphere Austria Open Data Hub** (`tawes-v1-10min`, CC BY 4.0) covering **31 verified alpine stations across all 7 Austrian Alpine federal states** (*Brunnenkogel 3,437 m*, *Sonnblick 3,109 m*, *Pitztaler Gletscher 2,864 m*, *Valluga 2,805 m*, *Dachstein-Hunerkogel 2,700 m*, *Rudolfshütte 2,317 m*, *Ischgl/Idalpe 2,327 m*, *Patscherkofel 2,251 m*, *Galzig 2,079 m*, *Schmittenhöhe 1,956 m*, *Obertauern 1,772 m*, *Rax 1,547 m*, and 19 more) with live 10-minute temperature, wind speed & gusts (`>= 18 m/s` wind-hold risk highlight), humidity, pressure, precipitation, and snow depth.
  - Added **LWD Tirol High-Alpine Snow & Wind Stations** (`static.avalanche.report/weather_stations/stations.geojson`, CC BY 4.0) indexing **266 live Tyrolean summit stations** with measured total snow depth (`HS`) and **24-hour new snow (`HSD24`)** in SI meters.
- **Official 7-State Austrian EAWS / ALBINA Avalanche Bulletins (`AustrianFederalState`, `AustrianAvalancheCatalog`, `EawsCaamlv6AvalancheParser`):**
  - Added daily EAWS / ALBINA CAAMLv6 JSON avalanche bulletins covering all **7 Austrian Alpine federal states** — **Kärnten (`AT-02`)**, **Niederösterreich (`AT-03`)**, **Oberösterreich (`AT-04`)**, **Salzburg (`AT-05`)**, **Steiermark (`AT-06`)**, **Tirol (`AT-07`)**, and **Vorarlberg (`AT-08`)** — encompassing **141 micro-regions** in native German (`de`) & English (`en`) (plus `it`/`fr`/`es` in Tirol & Kärnten), rendered with EAWS 1–5 shields, avalanche problems, critical elevations, and `AvalancheAspectRose`.
- **35+ Verified Live Austrian Webcams (`AustrianStationsAndWebcams`, `WebcamSourceProvider`, `WebcamPreviewRepository`):**
  - Added 35+ verified live Austrian mountain webcams with 5-minute cached JPEG previews + Chrome Custom Tabs launch: **`foto-webcam.eu`** (compliant 16:9 uncropped `ContentScale.Fit` rendering with clickable `www.foto-webcam.eu` attribution), direct resort & TMR cameras (*Muttereralm, Saalbach, Ischgl, SkiWelt*), and **Feratel / Panomax** snapshots with provider attribution.
- **Architecture, Shared Coordinator & 10-Language Localization:**
  - Extracted shared pure-Kotlin **`EawsCaamlv6AvalancheParser`** (shared by CZ & AT) and **`RegionalMountainDataCoordinator`** unifying SK + CZ + AT station, avalanche, and webcam orchestration; Room database remains unchanged at `version = 1`; pure Kotlin `domain/` (`domain/austria/`, `domain/regional/`, `domain/status/`) strictly uses SI units.
  - Localized all new Austria & `SK + CZ + AT` regional strings across all 10 Android locales (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`) and updated the 10-language landing page, Fastlane changelogs, Obtainium manifest, and GitHub Wiki.

### Changed
- **History Discipline Dropdown (`HistoryScreen`, `HistoryViewModel`):** Replaced the horizontally scrolling winter-discipline chip bar with a compact dropdown selector defaulting to Alpine Skiing (`SkiMode.ALPINE`), while keeping all 6 winter disciplines and *All* one tap away.
- **Every-Launch Update Check (`AppUpdateChecker`, `MainActivity`, `PisteLabApp`):** Removed the 6-hour startup update-check cooldown and hooked `MainActivity.onStart()` so PisteLab checks GitHub Releases on every app launch using conditional `If-None-Match` ETags (`HTTP 304 Not Modified`) to stay fast and rate-limit safe.

## [0.16.0] - 2026-12-14

### Added
- **Czechia Live Pack — Built-In Live Lift, Slope & Snow Feeds (`BuiltInLiveFeedTarget`, `SkiResortDataHubParser`, `CzechHtmlResortStatusParser`, `TmrResortStatusParser`, `LiveStatusFeatureMatcher`, `ResortLiveStatusRepository`):**
  - Added **11 built-in zero-config Czech resort live operational feeds** (zero API keys, 10-minute memory + disk cache with offline stale fallback, auto-loaded on MapLibre map pan & `ResortLiveStatusSheet`):
    - **SkiResort ČERNÁ HORA – PEC** (5 areas: **Černá hora – Janské Lázně**, **Pec pod Sněžkou**, **Velká Úpa**, **Černý Důl**, and **Svoboda nad Úpou**) via the official OpenAPI 3.1 JSON Data Hub (`data.skiresort.cz/api/v2/{status,lifts,slopes,weather}`) featuring **Priority 0 deterministic OSM Way ID matching (`externalIds.osm[]`)**, live open/partial/wind-hold/closed/scheduled states, closure reasons, operating hours, SI snow depth (`m`), and mandatory provider attribution (`Data Hub SkiResort ČERNÁ HORA – PEC · Zdroj dat: www.holidayinfo.cz, (c) Sitour CZ`).
    - **Špindlerův Mlýn** (`laravel.skiareal.cz`) and **Ski Ještěd** (`laravel.skijested.cz`) via generalized TMR Live feeds (`BuiltInLiveFeedTarget.TmrSite`) with `Open restricted` handling, snow depth, and surface quality grades.
    - **Klínovec**, **Dolní Morava**, **Skiareál Lipno**, **Tanvaldský Špičák**, and **Ski Bílá** via resilient pure-Kotlin HTML parsers (`CzechHtmlResortStatusParser`) with graceful fallback on layout/network errors.
- **Live Official ČHMÚ Mountain Weather Stations (`ChmuWeatherModels`, `ChmuWeatherParser`, `ChmuWeatherRepository`, `CzechStationsAndWebcams`):**
  - Added official **ČHMÚ Open Data** (CC BY 4.0) 10-minute automatic station telemetry (`opendata.chmi.cz/meteorology/climate/now/`) across **24 verified Czech mountain stations** spanning Krkonoše (*Sněžka, Luční bouda, Labská bouda, Černá hora, Pec pod Sněžkou, Harrachov*), Jeseníky & Králický Sněžník (*Praděd, Malý Děd, Šerák, Dolní Morava – Slaměnka, Červenohorské sedlo*), Krušné hory (*Klínovec, Měděnec*), Šumava (*Churáňov, Horská Kvilda, Volary*), Beskydy (*Lysá hora, Bílý Kříž, Bílá – Salajka*), Jizerské hory (*Kořenov – Jizerka, Bedřichov, Desná – Souš, Liberec*), and Orlické hory (*Velká Deštná*).
  - Displays live temperature, wind speed & gusts (with `>= 18 m/s` wind-hold risk highlight), wind direction, humidity, pressure, 10-min precipitation, and ultrasonic snow depth (`SCEa`, converted to SI `m`) with automatic UTC midnight rollover and a 5-minute memory + disk cache (`cacheDir/czechia_live_cache/`).
- **Official Horská služba ČR / EAWS Daily Avalanche Bulletins (`CzechAvalancheRegion`, `HsCzAvalancheParser`, `HsCzAvalancheRepository`):**
  - Added pure-Kotlin EAWS CAAMLv6 JSON (`static.avalanche.report/eaws_bulletins/{date}/{date}-CZ.json`) + HS ČR raw JSON (`{date}-CZ.raw.json`) parsing covering **Krkonoše (`CZ-04`)**, **Jeseníky (`CZ-06`)**, and **Beskydy (`CZ-07`)** (cleanly returning `null` with 0 HTTP calls for non-avalanche ranges).
  - Surfaces official 1–5 EAWS danger shields, 3-day danger trend (`d1 → d2 → d3`) and EAWS danger patterns (`DP1`..`DP10`), avalanche problems, critical elevation thresholds, dangerous aspects on `AvalancheAspectRose`, CET (`Europe/Prague`) rollover fallback, and a 1-hour offline cache.
- **12 Built-In Czech Ski Resort Presets, `SK + CZ` Regional Architecture & Live Czech Webcams (`CzechResortCatalog`, `RegionalResortCatalog`, `RegionalCountryFilterRow`, `SnowForecastScreen`, `ResortExplorerScreen`, `ResortLiveStatusSheet`):**
  - Added 12 built-in 1-tap Czech ski resort presets (**Špindlerův Mlýn**, **Černá hora – Janské Lázně**, **Pec pod Sněžkou**, **Velká Úpa**, **Černý Důl**, **Ski Ještěd**, **Klínovec**, **Dolní Morava**, **Skiareál Lipno**, **Tanvaldský Špičák**, **Kouty nad Desnou**, **Ski Bílá**) unified with the 9 Slovak presets under `RegionalResortCatalog` with OLED **`All / SK / CZ`** country filter chips and locale-prioritized ordering (`cs` puts CZ first, other locales put SK first).
  - Added verified live Czech webcams combining official **ČHMÚ** CC BY 4.0 observatory cameras (`produkty.chmi.cz`), native `kouty.cz` JPEGs, and resort-embedded slope cameras via `exports.holidayinfo.cz` with explicit Sitour CZ / ČHMÚ attributions.
- **Architecture, Stability & 10-Language Localization:**
  - Room database schema remains unchanged at `version = 1`; all new parsers and catalogs live in pure Kotlin `domain/` (`domain/czechia/`, `domain/regional/`, `domain/status/`) using strict SI units (`m`, `m/s`, `°C`, `degrees`, `hPa`).
  - Localized all new Czechia & SK+CZ regional strings across all 10 Android languages (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`) and updated the 10-language landing page, Fastlane metadata, and GitHub Wiki.

## [0.15.0] - 2026-12-14

### Added
- **Slovakia Live Pack — Built-In TMR Live Lift, Slope, Snow & Wait Time Feeds (`TmrResortStatusParser`, `ResortLiveStatusRepository`, `LiveStatusModels`, `SkiFeatureInspector`, `SkiMapView`, `ResortLiveStatusSheet`):**
  - Added zero-config live operational feeds for **Jasná – Nízke Tatry** (`laravel.jasna.sk/api/jasna/lanovky`, `snehove-zjazdovky`) and **Vysoké Tatry** (`laravel.vt.sk/api/vt/lanovky`, `snehove-zjazdovky` with clean sub-resort section splitting for **Tatranská Lomnica**, **Štrbské Pleso**, and **Starý Smokovec**).
  - Parsed and cached (10-min memory + disk cache with offline stale fallback) live open/closed/wind-hold states, SI snow depth (`m`, displayed in `cm`/`in`), snow condition grade (`Very good` / `Good` / `Limited` / `Unsuitable`), slope difficulty, elevations, and lift queue wait times (`min` / range / `+`).
  - Integrated directly into MapLibre live status overlays (automatic TMR fetch when viewing a Slovak TMR resort), Tap-to-Inspect (`InspectedLiveStatusCard` with snow depth, condition & wait time pills), and `ResortLiveStatusSheet` (with 1-tap Slovak TMR switcher chips, Open Lifts/Pistes/Snow tiles, and compact SHMÚ/HZS badges).
- **Real-Time SHMÚ High-Mountain Weather Stations (`ShmuWeatherModels`, `ShmuWeatherParser`, `ShmuWeatherRepository`, `ShmuLiveStationsCard`):**
  - Added official **SHMÚ Open Data** real-time 1-minute AWS station integration (`https://opendata.shmu.sk/meteorology/climate/now/data/`) covering **Chopok (`11916`)**, **Lomnický štít (`11930`)**, **Skalnaté pleso (`11931`)**, **Štrbské Pleso (`11933`)**, **Poprad – Tatry (`11934`)**, **Liesek (`11918`)**, **Oravská Lesná (`11868`)**, and **Telgárt (`11938`)**.
  - Displays live measured temperature (`°C`/`°F`), wind speed & gusts (`km/h`/`mph` + compass direction + wind-hold risk highlight `>= 18 m/s`), air pressure (`hPa`), humidity (`%`), measured snow depth (`cm`/`in`), visibility (`m`/`km`/`mi`), and observation time with a 5-minute memory + disk cache and stale fallback.
- **Official Daily HZS Avalanche Bulletin (`HzsAvalancheModels`, `HzsAvalancheParser`, `HzsAvalancheRepository`, `HzsAvalancheBulletinCard`, `AvalancheAspectRose`):**
  - Added XXE-safe pure-Kotlin EAWS CAAML v5 XML parsing for `https://static.laviny.sk/bulletins/latest/sk.xml` (`sk`/`cs`) and `en.xml` (all other locales with cross-language fallback) across all 8 official Slovak regions (`SK-01`..`SK-08`: High Tatras East/West, Western Tatras, Low Tatras East/West, Veľká Fatra, Krivánska & Lúčanská Malá Fatra).
  - Displays official EAWS danger level shields (1–5) by elevation band, avalanche problem chips, a custom Canvas 8-sector **Aspect Compass Rose**, danger trend, expandable official HZS activity & snowpack commentary, and direct `laviny.sk` link with 1-hour offline disk cache.
- **Built-In Slovak Ski Resort Presets & Live Resort Webcams (`SlovakResortCatalog`, `WebcamPreviewRepository`, `ResortWebcamsCard`, `SnowForecastRepository`, `SnowForecastScreen`, `ResortExplorerScreen`):**
  - Added 9 built-in 1-tap Slovak ski resort presets (**Jasná – Nízke Tatry**, **Tatranská Lomnica**, **Štrbské Pleso**, **Starý Smokovec – Hrebienok**, **Donovaly**, **Roháče – Spálená**, **Bachledka**, **Kubínska hoľa**, **Vrátna**) with verified summit/base coordinates & elevations surfaced directly in **Snow Forecast**, local offline search, and **Resort Explorer** (plus 1-tap cross-navigation between Snow Forecast and Resort Explorer).
  - Added live JPEG thumbnail previews (5-minute memory/disk cache + Custom Tabs live launch) for **Jasná** (*Chopok, Priehyba, Biela Púť, Kosodrevina, Luková*) and **Vysoké Tatry** (*Lomnické sedlo, Skalnaté pleso, Lomnický štít, Štart, Tatranská Lomnica, Solisko, Štrbské Pleso, Hrebienok, Starý Smokovec*).
- **10-Language Localization & Fixes:**
  - Localized all 71 new Slovakia Live Pack strings across all 10 Android locales (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`) and added unit + Robolectric Compose UI tests covering TMR parsing, SHMÚ parsing, HZS CAAML XML parsing, catalog matching, Tap-to-Inspect, and Light/Dark UI rendering.
  - Fixed a duplicate `InspectedLiveStatusCard` render inside `InspectedSkiFeature.Lift` in `SkiMapView.kt`.

## [0.14.0] - 2026-12-14

### Added
- **Expanded Winter Sports Disciplines (`SkiMode`, `SegmentationEngine`, `MetricsCalculator`, `SkiModeUiMapper`, `FitGenerator`, `FitParser`, `GpxGenerator`, `GpxParser`, `HealthConnectRecordMapper`, `StravaUploadManager`):**
  - Expanded `SkiMode` from 2 to **6 winter disciplines**: **Alpine Skiing**, **Snowboard**, **Telemark**, **Ski Touring**, **Cross-Country (Nordic)**, and **Snowshoeing** — with zero Room schema migration (`version = 1`).
  - Added discipline-aware segmentation & metrics (lift-served Mode A for Alpine/Snowboard/Telemark; human-powered Mode B for Ski Touring; continuous endurance active-travel tracking for Cross-Country `>= 0.90 m/s` and Snowshoe `>= 0.45 m/s` with suppressed false lift/queue segments and active climb+flat aggregation).
  - Updated GPX 1.1 (`<pistelab:mode>` + Strava `<type>`), binary FIT (`sport`/`sub_sport`), Health Connect exercise types & METs, Strava sport types, Gear Locker categories, scrollable 6-discipline pre-start selector, History **By discipline** breakdown & filter chips, post-recording discipline editor (with segment recalculation), and Wear OS discipline sync.
- **Automatic Cloud Backup (`AutoBackupModels`, `SeasonBackupArchiveCodec`, `AutoCloudBackupManager`, `AutoBackupWorker`, `SettingsAutoCloudBackupSection`):**
  - Added zero-SDK, zero-account Automatic Cloud Backup supporting **SAF Google Drive / Cloud File** (in-place `.zip`), **SAF Synced Folder** (timestamped `.zip` with 3-snapshot rotation and newest-snapshot restore), and **HTTPS WebDAV** (Nextcloud, ownCloud, Synology) with Android Keystore AES-256-GCM password encryption.
  - Added WorkManager 24h periodic sync + 30s debounced backup scheduling automatically triggered after session finalization, GPX/FIT import, standalone watch sync, trim, merge, delete, discipline edit, and gear updates, with Wi-Fi-only constraint and empty-history clobber protection.
- **7–10 Day Mountain Snow Forecast (`SnowForecastModels`, `SnowForecastCalculator`, `OpenMeteoApi`, `OpenMeteoGeocodingApi`, `SnowForecastRepository`, `SnowForecastScreen`, `SnowForecastViewModel`):**
  - Added a dedicated **Snow Forecast** screen (`pistelab://forecast`) powered by Open-Meteo (zero API keys) showing 10-day overnight (`16:00–08:00`) vs. daytime snowfall, powder alerts, snow depth, summit freezing level (`0 °C`), summit wind & wind-hold risk, and interactive Canvas stacked snowfall + freezing-level chart.
  - Added worldwide mountain resort search & pinned favorites merged with visited resorts, downloaded offline packs, and Current GPS, backed by a 2-hour JSON offline cache with stale-cache fallback and metric/imperial snowfall units (`cm`/`in`), reachable from Track, History, Season Passport, and Resort Explorer.
- **Resort Explorer / Piste Completion % (`ResortExplorerModels`, `ResortExplorerCalculator`, `ResortExplorerRepository`, `ResortExplorerScreen`, `ResortExplorerViewModel`):**
  - Added a dedicated **Resort Explorer** screen (`pistelab://resort`) tracking piste & lift completion percentage across the selected season or All-Time, deduplicating fragmented OSM ways into logical pistes/lifts and matching rides via hybrid OSM feature IDs and spatial proximity (`<= 35 m` / `<= 25 m`).
  - Added per-difficulty completion bars, interactive completed-vs-unskied MapLibre piste overlay, 1-tap ~6 km Overpass trail refresh, cached-only `"completed/total · %%"` badges on Season Passport resort cards, and 1-tap Resort Explorer shortcuts from History and Season Passport.
- **Live Open/Closed Lift & Piste Status Overlay (`LiveStatusModels`, `LiftieAndResortStatusParser`, `LiveStatusFeatureMatcher`, `ResortLiveStatusRepository`, `ResortLiveStatusSheet`, `SettingsLiveStatusFeedSection`, `SkiMapView`):**
  - Added real-time open/closed/wind-hold lift and piste status overlays rendered on MapLibre (`OPEN` green solid, `WIND_HOLD` amber dashed, `CLOSED` red dashed) plus operational status pills in Tap-to-Inspect (`SkiFeatureInspector`) and a filterable `ResortLiveStatusSheet` reachable from Live Tracking and Resort Explorer.
  - Supports custom Liftie / open resort JSON endpoints (with `{resort}` slug substitution and Settings test button), cached OSM operational tags (`piste:status`, `aerialway:status`, `disused:*`), honest no-feed fallback (never fabricates status), and Open-Meteo summit wind advisories (`>= 18 m/s`).
- **Standalone Wear OS Watch GPS Recording & Automatic Phone Ingestion (`:wear` `WearStandaloneTrackingService`, `WearStandaloneStore`, `WearStandaloneMetricsTracker`, `WearStandaloneSessionCodec`, `:app` `WearStandaloneSessionIngester`, `WearPhoneListenerService`, `SettingsWearOsSection`):**
  - Upgraded `:wear` to `standalone="true"` so skiers can leave their phone in the cabin or car and record directly on the watch with 1 Hz GPS (`FusedLocationProviderClient` + `LocationManager.GPS_PROVIDER` fallback), optional barometer, wrist heart rate, 6-discipline selector, crash-safe incremental NDJSON storage, and pure `#000000` OLED live HUD.
  - Added GZIP `Asset` transfer over Wearable Data Layer (`/pistelab/standalone_session/<id>`) with automatic phone ingestion through PisteLab's full Physics v2 pipeline (`GeoidModel` + AWS Terrarium DEM + `TrimProcessor` + OSM/weather enrichment + Health Connect + cloud backup), idempotent duplicate protection, localized sync notification, `/pistelab/standalone_ack` cleanup, and manual **Check watch sync** in Settings.
- **Full 10-Language Localization & Packaging Fixes:**
  - Consolidated all 241 new strings and 6 CLDR plural sets across all 10 Android locales (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`) and added `:wear` EN/SK standalone strings.
  - Updated `docs/obtainium-pistelab.json` regex to `^PisteLab-v.*-release\.apk$` so Obtainium strictly selects the phone APK and ignores the Wear OS APK, and prepended Google's Maven Central mirror in `settings.gradle.kts` for resilient Gradle builds.

## [0.13.3] - 2026-12-14

### Added
- **Interactive GPS & Signal Diagnostics Sheet (`GpsSignalDetailSheet`, `GpsDiagnosticsFormatter`, `NetworkStatusDataSource`, `LiveTrackingViewModel`, `LiveTrackingTopAndPreStart`):**
  - Made the top-right GPS status pill on the Track home screen clickable (both before and during recording) to open a live **GPS & Signal** bottom sheet.
  - Added live GNSS telemetry even before starting a session: horizontal & vertical accuracy (metric/imperial), satellites used/visible, mean signal strength (`dB-Hz`) with visual strength bar, dual-band `L1 + L5` indicator, per-constellation satellite counts (`GPS`, `Galileo`, `GLONASS`, `BeiDou`, `QZSS`), and live fix age.
  - Added **Position & Elevation** (1-tap copyable coordinates, elevation with source indicator `Barometer + GPS` / `Native MSL GPS` / `GPS (EGM96)`, speed & compass heading) and **Sensors & Connections** (GPS receiver & permission state, live barometer pressure in `hPa`, Wi-Fi / mobile / offline internet status, BLE heart rate strap, Wear OS watch, and active ski group) plus 1-tap **Refresh** and contextual GPS/permission quick actions, localized across all 10 languages.

- **Wear OS Dual-APK Release Pipeline, Updater Hardening & Website FAQ (`.github/workflows/release-apk.yml`, `AppVersionComparator`, `docs/index.html`, `docs/i18n.js`):**
  - Updated GitHub Actions release workflow to zipalign, sign with the exact same release keystore, verify (`apksigner verify`), and publish both `PisteLab-vX.Y.Z-release.apk` (phone) and `PisteLab-wear-vX.Y.Z-release.apk` (Wear OS watch) on every release tag so Wearable Data Layer pairing works out of the box.
  - Hardened in-app phone updater (`AppVersionComparator.selectPreferredDownloadUrl`) and landing page release resolver (`docs/index.html`) to strictly exclude Wear OS companion APKs when selecting the phone APK, and added `selectWearDownloadUrl` + direct Wear OS APK link.
  - Added a 10-language Wear OS watch installation guide to the website FAQ (both visible accordion and `FAQPage` JSON-LD) and applied European/Slovak/Czech typography rules (replaced em-dashes `—` with en-dashes `–`, joined `100%` without line breaks, and bound single-letter `sk`/`cs` prepositions & conjunctions `a, i, k, o, s, u, v, z` with non-breaking spaces `\u00A0`).

## [0.13.2] - 2026-12-13

### Added
- **Bottom Navigation — Dedicated Group Tab (`TopLevelDestination.GROUP`, `PisteLabNavHost`, `GroupScreen`, `MainActivity`):**
  - Promoted live E2EE ski groups ("Where are you?") to a 4th top-level bottom navigation tab (**Track · Group · History · Settings**) for 1-tap glove-friendly access to the group map, Meet-up pin, quick statuses, and daily leaderboard.
  - Added a live green active-room indicator badge on the **Group** tab icon whenever the skier is in an active 24h room, localized across all 10 languages (`nav_group`).

- **Landing Page & Group Invite Web (`docs/favicon.svg`, `docs/index.html`, `docs/i18n.js`, `docs/group/index.html`):**
  - Replaced web favicon and navbar logo with the exact Android adaptive app icon vector (`#070B12` topographic background, white alpine peak, Glacier Cyan carved S-turn).
  - Added a 10-language (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`) **Features Showcase** and accessible country-flag dropdown language picker (`docs/i18n.js`, inline SVG flags for crisp rendering on Windows/macOS/Android/iOS, browser auto-detection, `?lang=` support, and `localStorage` persistence), refined editorial typography (`text-wrap: balance/pretty`, section dividers, structured bold spotlight highlights, localized footer), and polished copy across all 10 locales.

## [0.13.1] - 2026-12-13

### Changed
- **Season Passport (`SeasonPassportScreen`, `SeasonPassportViewModel`, `SeasonPassportCalculator`):**
  - Focused Season Passport metrics strictly on clean ski distance (`Čisté km` / `km` or `mi`): removed vertical drop from the hero summary KPI, season-to-season comparison, monthly bar chart (removed the redundant metric toggle chips so monthly breakdown always displays clean distance), and resort passport rows, and aligned calendar intensity shading with daily clean distance.
- **History Season Card (`HistoryScreen`):**
  - Moved the **Season** (`Sezóna`) Passport action button out of the top screen header into the top-right corner of the **Season** (`Sezóna 2026/27`) summary card for a cleaner header layout.

## [0.13.0] - 2026-12-13

### Added
- **Live Piste & Lift HUD + Live Current-Run Metrics (`LivePisteMatcher`, `LiveCurrentRunTracker`, `LivePisteHudCard`, `TrackingSessionController`, `TrackingNotificationHelper`, `LiveTrackingActiveMap`):**
  - Added pure-domain real-time OSM spatial matching with bounding-box pre-filtering (`<=45 m` pistes / `<=55 m` lifts) and anti-flicker hysteresis (2-fix confirmation / significant closer margin), loading cached offline resort data first with opportunistic Overpass refresh on start and `>2 km` movement.
  - Added live current-run vertical drop, distance, max speed, and day-best detection (`DAY BEST`) with clean reset on lift/queue/prolonged idle, displayed on both the live HUD card (`LivePisteHudCard`) and map overlay pill (`LivePisteMapOverlayPill`) with regional EU/US/JP difficulty colors and shapes.
  - Updated the persistent lock-screen tracking notification (`TrackingNotificationHelper`, `TrackingForegroundService`) to show the active piste/lift name, difficulty, and live speed immediately on piste change, and wired `livePisteContext.displayLabel` directly to Wear OS telemetry (`WearLiveTelemetrySnapshot.currentPisteLabel`).
- **First-Launch Onboarding & OEM Background GPS/Battery Protection (`BatteryOptimizationAdvisor`, `OnboardingScreen`, `OnboardingViewModel`, `BatteryOptimizationHelper`, `SettingsBatteryProtectionSection`):**
  - Added a 3-step glove-friendly first-launch onboarding flow (Units & Piste Style with live color/shape preview, 100% on-device privacy + skippable Location/Notification permissions, and live Background GPS Battery Check) persisted in DataStore (`onboardingCompleted`) with automatic skip for existing users.
  - Added pure-domain OEM battery advisor covering Xiaomi/Redmi/POCO, Samsung One UI, Huawei/Honor, OnePlus/OPPO/Realme, vivo/iQOO, and standard Android, plus a compact live status card in **Settings** with 1-tap jump to battery check or Setup Guide.
- **Android 12+ Splash Screen & Material You Monochrome Icon (`MainActivity`, `themes.xml`, `ic_splash_logo.xml`, `ic_launcher_monochrome.xml`):**
  - Added `androidx.core:core-splashscreen` with Light (`#F8FAFC`) and OLED Night (`#000000`) `Theme.PisteLab.Starting` themes, theme-aware splash logo, and bounded initial-load `setKeepOnScreenCondition` (1.5 s safety guard).
  - Verified Material You monochrome adaptive icon (`ic_launcher_monochrome.xml`) wired across both `ic_launcher.xml` and `ic_launcher_round.xml`.
- **Wear OS Companion App (`:wear` Module, Wear OS Tile, Watch HR Streaming & Phone Data Layer Bridge):**
  - Added pure-domain `WearSyncCodec` (SI units, compact JSON, physiological `30..240` BPM HR validation) and GMS-safe phone bridge (`WearDataLayerBridge`, `WearPhoneListenerService`) so non-GMS devices never crash.
  - Wired Wear OS wrist heart rate into `TrackingSessionController` as an automatic fallback whenever no BLE chest strap is connected (recorded into trackpoints, HUD, 5 HR zones, and Health Connect), and added a **Wear OS Watch** status card in **Settings** (`SettingsWearOsSection`).
  - Created the standalone `:wear` module (`app.pistelab.android`, `minSdk = 30`) featuring pure `#000000` OLED Wear Compose UI (`WearMainScreen`), giant speed, live piste/lift label, 2×2 KPI grid (`Vertical`, `Runs`, `Max`, `♥ HR`), remote Start/Pause/Resume/Stop controls, wrist `BODY_SENSORS` HR streaming (`WearHeartRateMonitor`), glanceable ProtoLayout Tile (`PisteLabWearTileService`), and EN/SK Wear localization.
- **Full 10-Language Localization (`app/src/main/res/values*/strings.xml`):**
  - Localized Live Piste HUD, Onboarding & OEM Battery Protection, and Wear OS Companion strings across all 10 supported languages (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`).

## [0.12.0] - 2026-12-13

### Added
- **In-App 1-Tap APK Self-Updater (`ApkIntegrityVerifier`, `AppUpdateDownloader`, `AppUpdateInstaller`, `AppUpdateUiSupport`, `PisteLabNavHost`, `SettingsScreen`):**
  - Upgraded the update flow to download GitHub release APKs directly inside the app to `cacheDir/updates/` with live MB/% progress bar, cancellation, verified-cache reuse, ZIP/APK header validation, and SHA-256 checksum verification (`digest` / `.sha256` companion asset).
  - Added 1-tap Android `FileProvider` package-installer handoff (`REQUEST_INSTALL_PACKAGES`) with guided Android 8+ "Install unknown apps" auto-resume and browser fallback across both the top `AppUpdateBanner` and the Settings **App updates** card.
- **Merge Split Sessions & Post-Recording Resort / Gear Editor (`SessionMerger`, `MergeSessionsDialog`, `EditSessionMetadataDialog`, `RoomSkiSessionRepository`, `HistoryScreen`, `SessionDetailScreen`):**
  - Added atomic Room transaction merging of 2+ split ski sessions (`mergeSessions`) with chronological point merging, overlapping timestamp deduplication, photo sidecar migration, and full `TrimProcessor` / OSM / IMU metric recalculation, accessible via History `⋮` -> **Merge sessions**.
  - Added post-recording **Resort & Gear** metadata editing directly from Session Detail (tappable Resort / Gear pills and `⋮` menu) and History (`⋮` menu).
- **Live Car-Drive Auto-Stop / Auto-Trim Protection (`LiveCarDriveDetector`, `TrackingForegroundService`, `TrackingNotificationHelper`, `CarDriveAlertBanner`, `SettingsCarDriveProtectionSection`):**
  - Added a real-time streaming car-drive detector (`>55 km/h` sustained on flat `<4%` gradient for `>=90 s`, immune to steep downhill skiing and brief tunnels) that backtracks the exact drive start timestamp.
  - Triggers a high-priority localized alert notification (`pistelab_car_drive_alert`) and live in-app banner with **Stop & Trim Car Drive** (stops and trims out the drive automatically) and **Keep Recording** (20-minute snooze), plus an opt-out toggle in Settings persisted in DataStore and Season Backup.
- **E2EE Live Ski Groups v2 (`GroupV2Models`, `GroupBeaconCodec`, `GroupMeetupNavigator`, `GroupLeaderboardCalculator`, `HttpGroupLocationRepository`, `GroupScreen`, `LiveTrackingScreen`):**
  - Added shared **Meet-up Pin** (drop by GPS or tap-on-map, move, or clear with last-write-wins sync) with live distance, rotating compass bearing arrow, cardinal direction, and high-contrast MapLibre marker on both `GroupScreen` and `LiveTrackingScreen`.
  - Added 1-tap glove-friendly **Quick Statuses** (*Waiting at bottom*, *On lift*, *Coffee break*, *Wait for me*, *Heading to meet-up*) displayed on member cards and map pins, plus an opt-in **Daily Group Leaderboard** (Vertical / Runs / Max Speed) over backward-compatible AES-256-GCM beacons.
- **Animated 2D/3D Run & Day Replay Flyover + 9:16 MP4 Video Export (`ReplayTimelineEngine`, `RunReplayScreen`, `RunReplayMapView`, `ReplayVideoExporter`):**
  - Added interactive full-screen 2D/3D MapLibre flyover replay reachable for both the full ski day (hero header) and individual runs, with `1x`–`16x` playback speeds, scrub slider, live OLED telemetry HUD (speed, altitude, vertical drop, optional G-force & HR), and progressive speed-colored trail.
  - Added pure Android SDK (`MediaCodec` + Canvas + `MediaMuxer`, zero FFmpeg) 9:16 vertical MP4 video export with offline-capable alpine map tiles, HUD overlay, live progress/cancel, and `FileProvider` Share Sheet integration.
- **Season Overview, Resort Passport Map, Ski Calendar & CSV Export (`SeasonPassportCalculator`, `SeasonCsvExporter`, `SeasonPassportScreen`, `SeasonPassportViewModel`):**
  - Added a dedicated **Season Passport** screen reachable from `HistoryScreen` with winter season selector (`YYYY/YYYY` + All Seasons), season-vs-previous deltas, toggleable Canvas monthly bar chart (Vertical / Distance), interactive MapLibre **Resort Passport Map** with tappable resort cards, interactive **Winter Ski Calendar** linking straight to each ski day, and RFC 4180 **CSV export**.
- **Android Health Connect Sync (`HealthConnectRecordMapper`, `HealthConnectManager`, `HealthConnectRationaleActivity`, `HealthConnectUiComponents`):**
  - Added Android Health Connect (`androidx.health.connect:connect-client`) integration writing idempotent (`clientRecordId`) Alpine Skiing / Ski Touring `ExerciseSessionRecord`, `DistanceRecord`, `TotalCaloriesBurnedRecord`, `ElevationGainedRecord`, and decimated `HeartRateRecord` workouts.
  - Added Settings Health Connect card (availability, runtime permissions, Play Store/settings fallback, and post-session **Auto-sync** toggle persisted in DataStore & Season Backup) plus a 1-tap **Sync to Health Connect** button in `SessionDetailScreen`.
- **IzzyOnDroid / F-Droid Ecosystem Readiness (`app/build.gradle.kts`, `fastlane/metadata/android/`, `docs/IZZYONDROID_SUBMISSION.md`):**
  - Disabled Google Play `dependenciesInfo` signing blocks in release APKs/bundles (`includeInApk = false`, `includeInBundle = false`), added complete Fastlane `en-US` and `sk-SK` metadata + screenshots + changelog `30.txt`, and documented IzzyOnDroid submission & Anti-Features audit.
- **Full 10-Language Localization (`res/values*/strings.xml`):**
  - Localized all 8 new features across all 10 supported languages (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`).

## [0.11.0] - 2026-12-13

### Added
- **Automatic App Update Notifications & 1-Tap Direct APK Download (`AppVersionComparator`, `AppUpdateChecker`, `UpdateNotificationHelper`, `PisteLabNavHost`, `SettingsScreen`):**
  - Added automatic GitHub Releases update checking (`SomPanSveta/PisteLab`, throttled to every 6 hours on startup) comparing semantic versions against the installed build and selecting the direct `*-release.apk` asset URL.
  - Added a dedicated localized Android notification channel (`pistelab_app_updates`) that posts a notification once per new release version with direct **Download** and **Release notes** actions.
  - Added a dismissible high-contrast in-app **Update Available** banner on top-level tabs with 1-tap APK download, plus an **App updates** card in **Settings** showing the installed version, status, direct download link, and manual **Check for updates** trigger (localized across all 10 supported languages).
- **Voluntary Support Development Card (`PisteLabConfig`, `SettingsSensorsAndBackupSection`, `SettingsScreen`, `.github/FUNDING.yml`, `README.md`):**
  - Added a non-intrusive **Support development** OLED Bento card in **Settings** (localized across all 10 languages, guarded by `PisteLabConfig.ENABLE_EXTERNAL_TIPS`) with direct **Ko-fi** (`ko-fi.com/sompansveta`) and **Revolut** (`revolut.me/markomico`) buttons plus a collapsible scannable **Revolut QR code** (and ready-to-enable `PAYPAL_SUPPORT_URL` hook).
  - Added GitHub Sponsor funding metadata (`.github/FUNDING.yml`) and Ko-fi / Revolut support links to `README.md`.
- **PisteLab Landing Page, Obtainium Auto-Update Config & GitHub Issue Templates (`docs/index.html`, `docs/obtainium-pistelab.json`, `.github/workflows/pages.yml`, `.github/ISSUE_TEMPLATE/`):**
  - Built a responsive OLED dark-mode landing page deployed automatically to GitHub Pages (`https://sompansveta.github.io/PisteLab/`) with automatic EN/SK switching, live GitHub Releases direct APK download button, 4 interactive lightbox screenshots (2D/3D ski map, turn analytics, Ghost mode, run & day profile), 2-step Android APK install guide, Obtainium 1-tap add + JSON import, and Ko-fi / Revolut support links.
  - Added structured GitHub Issue templates (`bug_report.yml`, `feature_request.yml`, `config.yml`) for user bug reports and feature requests.
  - Added full technical SEO pack to GitHub Pages (`docs/robots.txt`, `docs/sitemap.xml`, `docs/favicon.svg`, Google Search Console HTML file & meta verification, canonical URL, `SoftwareApplication` + `FAQPage` JSON-LD structured data, and bilingual EN/SK FAQ section), split `.github/workflows/pages.yml` into `build` + `deploy` jobs, and optimized all 4 landing page screenshots as lightweight JPEGs with eager loading and automatic cold-CDN retry.

## [0.10.1] - 2026-12-13

### Improved
- **Clickable Group Invite Links & QR Code PNG Sharing (`GroupRoomCrypto`, `GroupQrShareHelper`, `GroupViewModel`, `GroupScreen`, `MainActivity`, `AndroidManifest.xml`, `docs/group/index.html`):**
  - Upgraded Group Share invites to use a clickable HTTPS link (`https://sompansveta.github.io/PisteLab/group/?code=<CODE>`) that auto-links in WhatsApp, Messenger, Telegram, and SMS and opens PisteLab directly via Android intent filters or the GitHub Pages redirect fallback (`docs/group/index.html` + `.github/workflows/pages.yml`), while maintaining full backward compatibility with `pistelab://group/<CODE>` and `https://pistelab.app/group/<CODE>`.
  - Updated the Group **Share** action to generate and attach a high-contrast, camera-scannable **QR code PNG card** (`768×960`, `FileProvider` `image/png`) alongside the clickable invite text (`Intent.EXTRA_STREAM` + `Intent.EXTRA_TEXT`).
  - Improved `PisteLabNavHost` group deep-link navigation so opening a new invite link while already on `GroupScreen` cleanly pre-fills the incoming room code.

### Fixed
- **ISO/IEC 18004 QR Second Format Strip (`QrMatrixGenerator`):**
  - Fixed a 1-bit offset in the redundant second format information strip (bottom-left/top-right copy) so generated QR codes are 100% spec-compliant across all camera scanners.

## [0.10.0] - 2026-12-13

### Documentation
- Added 5 app screenshots to `docs/screenshots/`, created a detailed visual walkthrough in `docs/SCREENSHOTS.md`, and embedded a screenshot gallery with feature descriptions in `README.md`.
- Synchronized `README.md`, `docs/PRD.md`, `docs/ARCHITECTURE.md`, `docs/SEGMENTATION_ENGINE.md`, and `docs/I18N_SPEC.md` with the full `v0.10.0` feature set and package layout.

### Added
- **Zero-Config End-to-End Encrypted Live Ski Groups — "Where are you?" (`GroupRoomCrypto`, `HttpGroupLocationRepository`, `GroupViewModel`, `GroupScreen`, `SkiMapView`):**
  - Replaced Local Demo Mode with real multi-device live location sharing out of the box via an **End-to-End Encrypted (AES-256-GCM)** serverless HTTPS relay (`ntfy.sh`) with SHA-256 derived unguessable topic IDs, incremental `since=<id>` polling, encrypted leave tombstones, and adaptive movement/state-change throttling (optional custom `GROUP_SYNC_URL` override remains supported).
  - Persisted active 24-hour room membership, display name, and stable skier ID across app restarts in `SharedPreferences`.
  - Added a live interactive **Group Map** directly inside `GroupScreen` (plus fullscreen map and tap-member-to-focus camera animation) alongside live member pins and active peer counter on `LiveTrackingScreen` (including fullscreen live map).
  - Added foreground GPS publishing when in a group even before starting a recording, plus 1-tap **Update my location** and runtime location permission handling.

### Improved
- **Alpine OpenTopoMap + Ski Pistes Overlay & Light Basemap for History & Ghost Thumbnails (`HistoryMapThumbnailRepository`, `HistoryScreen`, `RunCompareScreen`):**
  - Switched static map thumbnails to 100% API-key-free **OpenTopoMap** alpine relief tiles (contour lines, hillshade, summits) with automatic **OpenStreetMap** fallback, composited with cached local OSM piste & lift vectors (offline-capable) or transparent **OpenSnowMap / Waymarked Trails** ski piste overlay tiles.
  - Updated History and Ghost Compare map thumbnails to always render the crisp light alpine basemap (`useDarkMapTiles = false`) with `#E8EFF6` placeholder and high-contrast dark track casing in both Light Mode and Dark Mode, migrating cache to `history_map_thumbs_v3` / `history_map_tiles_v3`.

## [0.9.2] - 2026-12-13

### Fixed
- **Offline Robolectric SDK Resolution for CI (`app/build.gradle.kts`, `gradle/libs.versions.toml`):**
  - Declared `org.robolectric:android-all-instrumented:15-robolectric-12650502-i7` in a Gradle-managed `robolectricRuntimeSdk` configuration synced to `build/robolectric-deps` with `-Drobolectric.offline=true`, preventing flaky runtime `HttpURLConnection` failures in `MavenArtifactFetcher` on GitHub Actions runners.
- **GitHub Actions Modernization (`.github/workflows/release-apk.yml`, `.github/workflows/ci.yml`):**
  - Upgraded `actions/checkout` and `actions/setup-java` to `v5` (eliminating Node.js 20 deprecation warnings) and removed obsolete `CARTO_API_KEY` workflow environment variables.

## [0.9.1] - 2026-12-13

### Removed
- **CARTO & API-Key-Dependent Map Basemaps (`HistoryMapThumbnailRepository`, `SkiMapStyleBuilder`, `MapLibreInitializer`, `SkiMapView`, `app/build.gradle.kts`):**
  - Completely removed CARTO (`*.basemaps.cartocdn.com`), `CARTO_API_KEY`, `SkiMapBaseStyle.LIGHT_VOYAGER`, `SkiMapBaseStyle.DARK_OLED`, and CARTO attribution so every map and thumbnail in PisteLab works 100% out-of-the-box with zero map API keys.

### Fixed
- **API-Key-Free History & Ghost Map Thumbnails (`HistoryMapThumbnailRepository`):**
  - Switched History and Ghost Compare static map thumbnails to 100% free **OpenStreetMap** raster tiles (with **OpenTopoMap** fallback) plus cached local OSM pistes & lifts overlay and OLED dark-mode tone adaptation.
  - Migrated thumbnail/tile cache directories to `history_map_thumbs_v2` / `history_map_tiles_v2` and automatically purged legacy cached CARTO tiles so stale API-key watermark tiles disappear immediately after upgrade.

## [0.9.0] - 2026-12-13

### Added
- **Top Pistes & Lifts Summary with Per-Lift Queue Attribution (`DayPisteAndLiftSummaryCalculator`, `SessionDetailOverviewSection`):**
  - Added a day-level **Top Pistes & Lifts** Bento card on the Session Detail Overview tab aggregating repeated runs per piste (count, distance, max speed) and rides per lift with automatic `QUEUE -> LIFT` wait-time attribution (total & average wait time per lift).
- **Personal Bests in History (`SeasonStatsCalculator`, `HistoryViewModel`, `HistoryScreen`):**
  - Added an expandable **Personal Bests** card in History highlighting all-time top speed, longest single run, biggest vertical drop day, steepest slope, and favorite resort — tapping any record opens that ski day directly.
- **Heart-Rate Curve & 5-Zone HR Analytics (`HeartRateZoneCalculator`, `ElevationSpeedProfileChart`, `SessionDetailAnalyticsSection`):**
  - Added an optional **HR** (`Tep`) curve toggle to individual run profiles when BLE heart-rate data is recorded (while keeping the full-day **Elevation Profile** on Analytics clean without checkboxes).
  - Added a **Heart-Rate Zones (Z1–Z5)** card on Analytics comparing average skiing HR vs. lift recovery HR.
- **Offline OSM Piste & Lift Overlay on History Thumbnails (`HistoryMapThumbnailMath`, `HistoryMapThumbnailRepository`):**
  - Extended History card map thumbnails to project cached local OSM pistes (difficulty-colored) and lifts (dashed) directly onto the thumbnail canvas, ensuring rich resort previews even when completely offline.
- **Sector-Colored Map Overlay in Ghost Compare (`GhostComparator`, `RunCompareViewModel`, `RunCompareScreen`):**
  - Added an interactive speed-advantage sector map in Ghost Compare coloring segments green where Run A leads, red where Run B leads, and slate when even over cached basemap tiles and OSM pistes.
- **Native Binary `.fit` Parser & Multi-File Batch GPX/FIT Import (`FitParser`, `GpxSessionImporter`, `HistoryScreen`):**
  - Added a pure-Kotlin binary Garmin/Wahoo `.fit` parser (FIT 1.0/2.0, little/big-endian, developer fields, compressed timestamps, enhanced altitude/speed, heart rate, backcountry sport detection).
  - Upgraded History import to multi-file selection (`OpenMultipleDocuments`) supporting mixed `.gpx` and `.fit` batches with automatic 60-second duplicate skipping and summary snackbars.
- **EXIF Geo-Tagged Day Photos on Map & Ski Card (`SessionPhotoModels`, `SessionPhotoMatcher`, `SessionPhotoRepository`, `SkiMapView`, `SkiCardShareDialog`):**
  - Added **Day photos** on Session Detail allowing multi-photo attachment via Android Photo Picker; EXIF GPS coordinates (`<= 2.5 km`) or capture timestamps (`<= 15 min`) automatically pin photos onto the MapLibre track map and offer 1-tap use as Ski Card background (persisted per session without Room schema migration).
- **Home Screen Widget & Quick Settings Tile (`PisteLabWidgetProvider`, `TrackingQuickSettingsTileService`):**
  - Added a glove-friendly 4×2 Home Screen widget displaying live recording status or latest ski day KPIs with 1-tap **Start / Track** and **SOS** shortcuts.
  - Added an Android Quick Settings Tile for 1-tap live tracking start/pause/resume straight from the notification shade.
- **Temporary 24h Group Location Sharing — "Where are you?" (`HttpGroupLocationRepository`, `QrMatrixGenerator`, `GroupViewModel`, `GroupScreen`):**
  - Added 24-hour temporary ski group rooms with 6-character codes, scannable ISO/IEC 18004 QR codes, `pistelab://group/{code}` deep links, live MapLibre member pins, and 20-second background publishing while tracking.
  - Supports configurable REST/Supabase sync (`GROUP_SYNC_URL` + optional `GROUP_SYNC_API_KEY`) with automatic zero-config Local Demo Mode fallback.
- **Automated Robolectric Compose UI Test Suite (`PisteLabComposeUiTest`):**
  - Added headless JVM Compose UI regression tests covering Light/Dark themes and `sk`/`de` locales for Elevation/Run Profile charts, long German/Slovak piste names, Top Pistes & Lifts, HR Zones, and Personal Bests.

### Improved
- **Session Detail ViewModel Modularization & Import Hygiene (`SessionExportDelegate`, `SessionStravaDelegate`, `SessionDetailViewModel`):**
  - Extracted GPX/FIT/SkiCard export and Strava OAuth/upload orchestration into dedicated Hilt delegates and pruned 626 unused imports across Session Detail UI files.
- **Assisted 1-Click Strava Upload from History Menu (`HistoryViewModel`, `HistoryScreen`):**
  - Upgraded the History day card `⋮ -> Upload to Strava` action to run the assisted `StravaWebUploadCoordinator` workflow (saves GPX to `Downloads/PisteLab/`, copies formatted ski summary to clipboard, and opens the guided upload dialog).

## [0.8.0] - 2026-12-13

### Added
- **Cached Basemap Thumbnails in History Cards (`HistoryMapThumbnailMath`, `HistoryMapThumbnailRepository`, `TrackSilhouetteBuilder`, `HistoryScreen`):**
  - Replaced the blank solid-background GPS track silhouette on `HistoryScreen` day cards with a real geo-aligned static basemap preview centered on each session's Web Mercator bounding box with 16% padding.
  - Renders theme-matched CARTO Voyager (light mode) and CARTO Dark Matter (dark mode) raster tiles with automatic OpenStreetMap fallback, 2-tier in-memory `LruCache` + disk PNG caching (for both stitched thumbnails and shared raw resort tiles), and zero MapLibre GL overhead during `LazyColumn` scrolling.
- **Upload to Strava Action in History Menu (`HistoryScreen`):**
  - Added localized **Upload to Strava** (`Nahrať na Stravu` across all 10 locales) with `Icons.Outlined.CloudUpload` between Rename and Delete in each day card's overflow menu (`⋮`), opening `https://www.strava.com/upload/select` in the default browser with safe `ActivityNotFoundException` handling.
- **Lossless GPX Sensor Round-Trip (`GpxGenerator`, `GpxParser`):**
  - Exported native per-point `<pistelab:speed>` (`m/s`), `<pistelab:accuracy>` (`m`), and `<pistelab:pressure>` (`hPa`) in PisteLab GPX extensions, and upgraded Garmin `TrackPointExtension` to `v2` emitting both `<gpxtpx:hr>` and `<gpxtpx:speed>` for external interoperability.
  - Updated `GpxParser` to parse `<pistelab:speed>`, `<pistelab:accuracy>`, `<pistelab:pressure>`, and external `<gpxtpx:speed>` (tagging external speed as `hasDopplerSpeed = true` while preserving PisteLab 3D speed without double-adding `vz`, and applying the same `horizontalAccuracyMeters <= 25 m` quality gate as live tracking).

### Improved
- **Full OSM Piste Names in Run Detail Cards (`OverpassApiClient`, `OsmPisteMatchingService`, `SessionDetailViewModel`, `SessionDetailRunsSection`):**
  - Enriched Overpass piste fetching with lightweight parent `route=piste|ski` relation tags (`rel(bw.features)` without heavy geometry expansion), alternate OSM name tags (`piste:name`, `name`, `official_name`, `loc_name`, `alt_name`, `short_name`), and unambiguous resort-local sibling-way name inheritance, while preserving `ref` fallback and fixing ref prefix-boundary matching.
  - Displayed descriptive piste names (e.g., `14 Familienabfahrt`) as a legible 2-line ellipsized subtitle under `Run #N` while keeping bare short refs compact inline (`Run #2 – 14`) and protecting right-aligned KPI metrics (`km`, vertical drop, `Max km/h`) with `softWrap = false`.
- **Clean Full-Day Elevation Profile Chart on Analytics Tab (`ElevationSpeedProfileChart`, `SessionDetailScreen`):**
  - Parameterized `ElevationSpeedProfileChartCard` with `allowSpeedSeries` so the full-day chart on the **Analytics** (`Analýza`) tab renders directly as **Elevation Profile** (`Výškový profil`, localized across all 10 languages) without the `Speed` / `Elevation` checkboxes or speed curve, preventing title truncation while preserving both toggles intact on individual run detail cards (**Runs** -> **Run Profile**).

### Fixed
- **Sub-Second GPX Jitter Suppression (`GpxParser`):**
  - Added a `>= 1.0 s` 2D horizontal chord window for fallback kinematic speed derivation on GPX files without explicit `<speed>` tags, preventing sub-second timestamp bursts (`0.45–0.9 s`) from amplifying GPS noise into false speed spikes.
- **Live Vertical Cliff & Re-Anchor Guard (`ElevationFilter`):**
  - Brought causal vertical cliff rejection and physical reachability bounds (`max(60 m, elapsed * 9 m/s)`) to live `ElevationFilter.process()` (`stepLiveAltimeterKalman`), ensuring sustained valley-floor GPS altitude glitches (`2,000 m -> 720 m`) with low horizontal error can no longer force a live Kalman re-anchor during recording.

## [0.7.2] - 2026-12-12

### Fixed
- **Vertical Cliff Rejection & 3D Speed Guard (`ElevationFilter`, `MetricsCalculator`):**
  - Added pre-Kalman corrupted GPS altitude cliff detection (`max(40 m, elapsed * 12 m/s)`) plus DEM disagreement gating (`> 80 m`) and safe `gatedStreak` re-anchor bounds so multi-minute GPS altitude drops (e.g., `-1,300 m` valley-floor glitches mid-run) can no longer fabricate thousands of meters of fake vertical drop or break lift/run classification.
  - Guarded 3D speed computation in `ElevationFilter.resolveRaw3dSpeedMps` and `MetricsCalculator.computeSmoothedMaxSpeedMps` against physically impossible vertical velocities (`|vz| > horiz * tan(55°) + 2 m/s`) so altitude glitches never inflate realistic skiing speeds into 100+ km/h spikes.

### Documentation
- Added dynamic GitHub Releases download counters (`Total Downloads`, `Latest Downloads`), latest release badge, CI/Release workflow status badges, and direct download/stats links to `README.md`.

## [0.7.1] - 2026-12-12

### Improved
- **GPX Import Post-Processing Parity (`GpxSessionImporter`):**
  - Routed imported GPX tracks through the full `TrimProcessor` pipeline with ground-contact-only AWS Terrarium DEM anchoring (`SKIING`, `QUEUE`, `IDLE`; never applied on `LIFT`) and best-effort 6 s tile lookup with graceful offline fallback.
  - Enqueued `SessionEnrichmentWorkScheduler` (`WorkManager`) after GPX import so imported sessions automatically receive serialized historical Open-Meteo weather (up to 7 days), offline-deferred DEM anchoring if imported without connectivity, and OSM piste/lift matching without segment UUID race conditions.

## [0.7.0] - 2026-12-12

### Added
- **Release R8 Shrinking & Startup Baseline Profile (`app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/baseline-prof.txt`):**
  - Enabled R8 Full Mode code minification and resource shrinking (`isMinifyEnabled = true`, `isShrinkResources = true`) with complete keep rules for MapLibre (`ModuleProviderImpl`), Room, Retrofit, Kotlinx Serialization, and Navigation Compose routes.
  - Added `androidx.profileinstaller` and a curated `baseline-prof.txt` for faster cold startup on the slopes.
- **100% Offline DEM Pre-Fetch & Persistent WorkManager Deferred Enrichment (`TerrariumDemElevationSampler`, `ResortOfflineManager`, `SessionEnrichmentCoordinator`, `SessionEnrichmentWorker`):**
  - Moved cached AWS Terrarium DEM tiles from volatile `cacheDir` to persistent `noBackupFilesDir/terrarium_dem_tiles` and pre-fetched zoom 13–14 DEM tiles during One-Tap Offline Resort downloads.
  - Added per-session mutex serialization (`SessionEnrichmentCoordinator`) and a `WorkManager` (`NetworkType.CONNECTED`) background worker that automatically completes historical hourly Open-Meteo weather, DEM barometric re-fusion, and OSM piste matching whenever a ski day recorded offline regains connectivity.
- **Live GNSS Diagnostics, Native BLE Heart-Rate Strap (`0x180D`), IMU-Assisted ZUPT & Cold-Weather Endurance Mode (`LocationDataSource`, `BleHeartRateDataSource`, `ImuDataSource`, `EnduranceMonitor`, `TrackingForegroundService`, `TrackingSessionController`):**
  - Added live `GnssStatus` satellite count and dual-frequency L1+L5 carrier diagnostics to the live HUD pill and pre-start sensor strip.
  - Added native Bluetooth LE Heart Rate Service (`0x180D` / `0x2A37`) scanning, pairing, auto-reconnect, live `♥ BPM` HUD badges, Session Detail HR summary, and persistence in Room (`TrackPoint.heartRateBpm`, Room schema unchanged at `version = 1`).
  - Added ultra-low-power (`SENSOR_DELAY_NORMAL`) accelerometer stationary variance detection for faster multipath-resistant ZUPT.
  - Added manual + automatic Cold-Weather / Low-Battery / Thermal Endurance Mode (`EndurancePolicy`) that keeps 1 Hz `SKIING` GPS intact while throttling idle/map/DB/notification wakeups.
- **Native Garmin / Strava Binary `.FIT` 2.0 Export & Full-Season Streaming `.zip` Backup (`FitGenerator`, `SeasonBackupManager`, `SessionDetailSheetsAndDialogs`, `SettingsSensorsAndBackupSection`):**
  - Implemented pure-Kotlin Garmin/Strava FIT 2.0 binary encoding (14-byte header + dual CRC-16, barometric altimeter `device_info` flag, 1 Hz `record` telemetry with HR & grade, native per-run `lap`, `session`, and `activity`) with Save to `Downloads/PisteLab` and Share actions.
  - Implemented streaming SAF `.zip` full-season export and non-destructive merge restore (sessions, segments, track points, gear locker, and preferences; excludes encrypted Strava OAuth tokens; protected against zip-slip and zip-bomb inputs).
- **UI Modularization, Zero-Warning Lint Cleanup & Expanded Test Suite:**
  - Split `SessionDetailScreen.kt` (3,711 lines) and `LiveTrackingScreen.kt` (2,558 lines) into 12 cohesive UI files plus `SettingsSensorsAndBackupSection.kt`.
  - Removed 4 unused legacy map-style strings across all 10 languages, moved adaptive launcher icons from `mipmap-anydpi-v26` to `mipmap-anydpi`, and replaced raw `android.util.Log` calls with release-safe `AppLogger`.
  - Maintained 100% 10-language i18n parity (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`), added JUnit 5 tests (`FitGeneratorTest`, `SeasonBackupCodecTest`, `BleHeartRateParserTest`, `EnduranceAndImuZuptTest`, `RoomSchemaIntegrityTest`), and added Compose UI tests (`LiveTrackingUiTest`, `SessionDetailComponentsUiTest`).

## [0.6.4] - 2026-12-12

### Added
- **True MSL Geoid Elevation (`GeoidModel`, `LocationDataSource`):**
  - Embedded pure-Kotlin offline **EGM96** geoid undulation model (`5°` global grid + `1°` regional mountain sub-grids across the Alps, Carpathians, Rockies, Japan, NZ, and Australia with `Double` bilinear interpolation, `< 1 m` resort accuracy).
  - Uses native `Location.mslAltitudeMeters` / `mslAltitudeAccuracyMeters` on Android 14+ (API 34+) and automatically applies `GeoidModel.ellipsoidToMslMeters(...)` on API 26–33 so all stored and displayed elevations represent true meters above Mean Sea Level.
- **Monotonic Clock, Zero-Velocity Update (ZUPT) & Gondola/Tunnel Dropout Bridging (`GeoMath`, `ElevationFilter`, `SegmentationEngine`, `MetricsCalculator`):**
  - Uses monotonic `location.elapsedRealtimeNanos` for live `dt` integration (immune to NTP/cellular clock jumps) while preserving UTC `timestampEpochMs` for Room DB and GPX exports.
  - Added ZUPT stationary lock when Doppler speed `< 0.4 m/s` for `>= 3 s`, freezing 2D ENU horizontal coordinate drift (`< 2 m` over 5 minutes of `±4 m` GPS noise) and anchoring 3-state barometric drift at lift stations.
  - Hardened `dt > 15 s` signal dropouts against false speed/slope spikes and bridged metallic gondola / underground funicular dropouts (`15 s < dt <= 10 min`, climb `>= 30 m`) into continuous `LIFT` segments.
- **AWS Terrarium DEM Ground Anchoring & Station Weather Drift Calibration (`TerrariumDemElevationSampler`, `ElevationFilter`, `TrimProcessor`):**
  - Added cached bilinearly interpolated AWS Terrarium DEM elevation sampling (`(R * 256 + G + B / 256) - 32768`) applied strictly to ground-contact states (`SKIING`, `SKINNING`, `QUEUE`, `IDLE`, `sigma = 3 m`) and never during `LIFT`.
  - Added synoptic weather pressure drift calibration across repeated visits (`> 20 min` apart) to the same `< 25 m` spatial station cluster.
- **8-Hour Performance, Batched Room Writes, Crash Recovery & Fast Decimation (`TrackingSessionController`, `TrackDecimator`, `LiveTrackingScreen`, `SessionDetailScreen`):**
  - Replaced per-second single-row SQLite inserts with batched `@Transaction` writes every `20` points or `15 s` (with immediate `flush()` on `PAUSE`, `STOP`, `onTaskRemoved`, `onDestroy`, and `onTrimMemory`), removed `O(N)` list copies from the 1 Hz live loop, and upgraded 25 m spatial slope lookbacks to strict `O(N)` monotone two-pointer scans.
  - Added OLED **Unfinished recording found** crash-recovery dialog (*Resume recording* vs *Finish & save*) on `LiveTrackingScreen`.
  - Added `TrackDecimator` (iterative ENU Ramer–Douglas–Peucker `epsilon = 1.5 m` for MapLibre and peak/extrema-preserving LTTB `~320` samples for `ElevationSpeedProfileChart`) and an expandable **Signal & sensor quality** Bento card on `SessionDetailScreen` (`Analytics` tab) across all 10 languages.

## [0.6.3] - 2026-12-12

### Added
- **PisteLab Physics Engine v2 (`GeoMath`, `ElevationFilter`, `MetricsCalculator`, `SegmentationEngine`, `TurnAnalyzer`, `TrimProcessor`, `LocationDataSource`):**
  - **Local WGS-84 ENU Geodesy & 2D Kalman/RTS Smoother:** Projects `(lat, lon, alt)` into local Cartesian `(E, N, U)` using prime-vertical (`R_N`) and meridional (`R_M`) curvature radii with `(R + h0)` elevation scaling, removing horizontal GPS zig-zag before computing 3D distances and slopes.
  - **Temperature- & Wind-Compensated 3-State Altimeter (`[h, v_z, b_p]^T`):** Replaces summer ISA barometry with a `0.25 Hz` pressure low-pass filter, differential winter hypsometry interpolated from Open-Meteo `peakTempC` / `valleyTempC` (`-3 °C` fallback), wind-adaptive barometer variance `R_baro = sigma_0^2 + (k_wind * v_3D^2)^2`, `3-sigma` Mahalanobis GNSS gating, Joseph-form covariance updates, and bidirectional Rauch–Tung–Striebel (RTS) post-processing.
  - **Noise-Free Vertical Drop & Ascent:** Replaces `0.5 m` step-deadband accumulation (~14 % noise inflation) with velocity-compensated 3–5 s boundary medians (*Per-Run Net Drop* for `ALPINE`, `0 m` false ski climb) and *Peak-to-Trough Directional Hysteresis* (`H = 4.0 m` baro / `8.0 m` GPS) for `SKITOUR` and live HUD counters.
  - **3D GNSS Doppler Speed, Savitzky–Golay Max Speed & Run-Out Trimming:** Reads `speedAccuracyMetersPerSecond` and `verticalAccuracyMeters`, upgrades 2D GNSS Doppler to true 3D slope-tangent speed `sqrt(v_h^2 + v_z^2)` with tangential acceleration gating `[-15.0, g_0*sin(alpha) + 4.5] m/s^2`, 3-point median + 5-point quadratic Savitzky–Golay max-speed filtering, and automatic trimming of slow flat run-outs (`< 1.8 m/s`, `|slope| < 2°`, `>= 5 s`) before lift queues.
  - **25 m Spatial Chord Slope & Upgraded Carving Turn Physics:** Evaluates piste steepness over an interpolated `25 m` spatial arc chord, upgrades `TurnAnalyzer` with zero-allocation Rodrigues rotation, a 2nd-order Butterworth `1.5 Hz` biquad, GNSS yaw-rate cross-validation (`v_h > 4 m/s`, `>= 18°`), effective lean angle `theta_lean`, turn radius `R`, and L/R `gSymmetryPct`.
- **1-Click Metric Recalculation (`SessionDetailScreen`, `SessionDetailViewModel`):**
  - Added **Recalculate metrics** (*Prepočítať metriky*) to the Session Detail top-right `⋮` menu across all 10 languages to re-run Physics Engine v2 and RTS smoothing non-destructively over any previously recorded or imported ski day (Room schema unchanged at `version = 1`).

## [0.6.2] - 2026-12-12

### Fixed
- **History shows full runs (`HistoryViewModel`):** season stats and session cards now report the full top-to-bottom run count. Sessions saved earlier with the fragmented per-piste count are repaired automatically from their stored segments (no schema change).

## [0.6.1] - 2026-12-11

### Fixed
- **Zero-API-Key Map Basemaps Only (`SkiMapStyleBuilder`, `SkiMapView`):**
  - Removed API-key-requiring CARTO basemaps (`LIGHT_VOYAGER`, `DARK_OLED`) from the basemap picker UI and automatically mapped any previously stored CARTO selection to the free OpenFreeMap `WINTER_LIGHT` / `WINTER_DARK` styles (with free `STANDARD_OSM` raster fallback).
- **Turn Technique Always Populated (`TurnAnalyzer`, `MetricsCalculator`, `SessionDetailViewModel`, `SessionDetailScreen`):**
  - Added pure-Kotlin `TurnAnalyzer.estimateTurnsFromGps()` fallback computing signed left/right carving turns, symmetry %, average turn duration, and centripetal lateral G (`v * ω / g`) directly from GPS trajectories whenever 50 Hz IMU data is unavailable (GPX imports, trimmed sessions, devices without a gyroscope, and existing Room DB sessions).
  - Upgraded the Analytics tab `DayTurnsAnalyticsBentoCard` to display the full Left/Right turn split, symmetry percentage, visual L/R balance bar, and average turn duration.
- **Full Runs as Default Run Count (`MetricsCalculator`, `SessionDetailViewModel`):**
  - Standardized `SkiSession.runCount` and `SessionDetailUiState.validRunsNumber` to always report the full top-to-bottom descent count (`RunGroupingEngine.groupIntoFullDescents`) by default across History, Season Stats, and Session Detail.
- **Slovak Terminology (`res/values-sk/strings.xml`):**
  - Updated all Slovak run labels and plurals from *zjazd / zjazdy / zjazdov* to natural Slovak *jazda / jazdy / jázd* (`1 jazda`, `2–4 jazdy`, `5+ jázd`, `Počet jázd`, `Celé jazdy`, `Jazda #N`), preserving *zjazdovka* for pistes.
- **Hardened Max-Slope Calculation (`MetricsCalculator`, `SessionDetailViewModel`):**
  - Fixed false `60°` max-slope readings caused by uphill GPS altitude glitches and EMA recovery tails inside `SKIING` segments by enforcing downhill-only direction for `SKIING`, widening the rolling window to `8 s` / `25 m` horizontal, rejecting single-step vertical spikes (`> 10 m/s` or `> 1.25×` horizontal step) and GPS gaps (`> 5 s`), and recomputing clean max slope on-the-fly for already-saved sessions.
- **UI Cleanups (`SessionDetailScreen`, `LiveTrackingScreen`, `ContextualHud`, `strings.xml`):**
  - Removed the avalanche terrain / critical slope warning banners from Live HUD and Session Detail (and cleaned up unused strings across all 10 locales).
  - Renamed the Dark theme option from `Dark (OLED)` / `Tmavý (OLED)` to `Dark` / `Tmavý` across all 10 languages.

## [0.6.0] - 2026-12-11

### Added
- **Interactive Chart Series Checkboxes (`ElevationSpeedProfileChart`):**
  - Added compact toggleable checkboxes (`Elevation` / `Speed`) directly in the header of both the Day Profile chart (*By Time* / *By Distance*) and individual Run Profile charts so skiers can inspect a single curve without visual clutter.
  - Dynamically hides unused Y-axis labels, scrub marker dots, and scrub readout values while guaranteeing at least one data series remains active.
- **Full Top-to-Bottom Runs Mode (`RunGroupingEngine`, `SessionDetailScreen`, `SkiMapView`):**
  - Added pure-Kotlin `RunGroupingEngine` that merges consecutive `SKIING` segments across multiple pistes and brief mid-run pauses into continuous top-to-bottom descents (splitting only on real lift/skinning ascents `>= 25 m`, long lodge breaks `>= 15 min`, or missed-lift altitude jumps `>= 40 m`).
  - Added a 2-way `Full runs (N)` / `By segments (M)` switcher at the top of the `Runs` tab in `SessionDetailScreen`, displaying traversed piste chains (e.g. `1a → 2 → 5`), combined vertical/distance/speed/turn metrics, and multi-segment highlighting on MapLibre (`SkiMapTrackBuilder` / `SkiMapView`).
  - Added full 10-language localization parity (`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`) and JUnit 5 unit tests (`RunGroupingEngineTest`).

## [0.5.6] - 2026-12-11

### Fixed
- **Light Mode Contrast & Accessibility (`LiveTrackingScreen`, `PisteLabSwitch`, `SessionDetailScreen`, `HistoryScreen`, `SkiMapView`, `ContextualHud`):**
  - Fixed `LongPressStopButton` and `HoldToSosButton` resting contrast in Light Mode by switching to `OnRescueRedContainer` / `RescueRedContainer` until pressed, and added TalkBack / Switch Access `onClick` semantics to `LongPressStopButton` and `LongPressUnlockButton`.
  - Wrapped `PocketTouchLockOverlay` in `ForceDarkPalette` so Pocket Lock always stays pure OLED `#000000` even when Light Mode is active.
  - Updated `PisteLabSwitch` OFF-state track/thumb/border colors to adapt to Light Mode instead of using dark OLED slate.
  - Fixed `PisteBadgeDot` run numbers vanishing on dark-charcoal black-piste badges in Light Mode (always `Color.White`) and adapted `PisteShapeMarker` / `PisteDifficultyGlyph` diamond outlines for Light Mode.
  - Improved `SpeedGradientTrackSilhouette` contrast in Light Mode with a crisp dark casing (`#1E293B`), and removed the duplicated OSM matching badge accidentally rendered inside the History card 3-dot `DropdownMenu`.
  - Updated `LastRunHeroCard` to use `rememberAdaptiveKpiColumns(maxColumns = 3)` so `DisplayFontScale.LARGE` never clips KPIs.
- **SOS Altitude, Offline Piste Lookup & Deep-Link Lifecycle (`SosViewModel`, `MainActivity`):**
  - Fixed `"0 m"` altitude bug on 2D GPS fixes without altitude (`altitudeText` now reports unavailable instead of `0 m`).
  - Made offline cached piste lookup run immediately from last-known / active snapshot coordinates without waiting 5 s on `getFreshCurrentLocation()`, and hardened GeoJSON feature scanning (`findNearestPisteNameInGeoJson`) with per-feature `runCatching` plus `MultiLineString`/`Polygon` coordinate traversal.
  - Cleared consumed `EXTRA_OPEN_SOS` / `pistelab://sos` intents in `MainActivity` and stabilized `openSosEvents` flow so screen rotation never re-opens SOS.
- **Map Fallback, Replay Performance & Notification Throttling (`SkiMapView`, `SessionDetailViewModel`, `TrackingForegroundService`):**
  - Fixed `SkiMapView` `OnDidFailLoadingMapListener` capturing stale `effectiveBaseStyle` / `vectorFallbackOverride` via `rememberUpdatedState`.
  - Decoupled `replayCursorFlow` from `SessionDetailViewModel.baseUiStateFlow` so 20× map replay and chart scrubbing no longer recompute full-day/run profile downsampling and track silhouettes 40×/sec.
  - Extracted `shouldEmitTrackingNotification()` with a `3 s` throttle window (bypassed immediately on state, run count, or preference changes) and added unit tests (`SosOfflineLookupTest`, `TrackingNotificationThrottleTest`).

## [0.5.5] - 2026-12-11

### Fixed
- **GPX Import & GPS-Only Elevation Glitch Speed Inflation (`GpxParser`, `GeoMath`, `ElevationFilter`, `MetricsCalculator`):**
  - Fixed unrealistic max speeds (e.g. `178 km/h` right below the `50 m/s` spike cutoff) when importing GPX files containing raw GPS altitude dropouts/cliffs (`-250 m/s` to `-49 m/s`).
  - Added `GeoMath.clampedDistance3dMeters()` clamping vertical displacement to a physical mountain-slope bound (`|Δalt| <= horiz * tan(60°)`) and applied it in `GpxParser` (alongside a `25 m/s` vertical rate cap) and `MetricsCalculator` so vertical-only elevation spikes can no longer fabricate impossible speeds or distances or cause `ElevationFilter` to drop valid horizontal trackpoints.
  - Added a `maxGpsVerticalRateMps` (`25.0 m/s`) rate clamp to `ElevationFilter`'s GPS-only EMA fallback (matching the barometric branch) to prevent sudden GPS altitude dropouts from creating steep elevation cliffs during recording or import.
  - Added regression test in `GpxParserTest` reproducing a `-253 m` elevation cliff and `-49.4 m/s` decay tail during a normal descent.

## [0.5.4] - 2026-12-11

### Fixed
- **Offline Map & PMTiles hardening (`ResortOfflineManager`, `PmTilesClient`):**
  - Tolerate up to 5 consecutive transient per-tile errors during MapLibre offline downloads instead of aborting on the first hiccup, and delete partially created `OfflineRegion` packs on failure/timeout/quota errors so broken packs never leak into the 12,000-tile quota.
  - Pass `BuildConfig.SKI_PMTILES_URL` into offline pack styles when configured (keeping fair-use restricted raster overlays disabled).
  - Fixed `PmTilesBinaryParser.findEntry()` scanning backwards into unrelated earlier leaf directories when a tile falls inside a gap, and hardened the `200 OK` Range fallback against out-of-bounds offsets.
- **GPX Import/Export & Overpass cancellation (`GpxSessionImporter`, `GpxGenerator`, `PublicGpxExporter`, `RoomSkiSessionRepository`, `OverpassApiClient`):**
  - Enforced `MAX_GPX_BYTES` incrementally while streaming input bytes to prevent OOM crashes on oversized files, and wrapped imported session + trackpoints + segments persistence in a single Room transaction (`saveImportedSession`).
  - Updated `GpxGenerator.escapeXml` to iterate Unicode code points so valid UTF-16 emoji surrogate pairs (`🎿`, `🏔️`) are preserved instead of stripped.
  - Fixed `PublicGpxExporter.saveToSafDocumentUri()` not to fabricate a `Downloads/PisteLab/` prefix for user-chosen SAF folders on API 26–28.
  - Rethrew `CancellationException` across `GpxSessionImporter`, `OverpassApiClient`, `StravaAuthManager`, `StravaUploadManager`, and `StravaWebUploadCoordinator`.
- **Strava Keystore, Auth, Upload & Titles (`TokenCipher`, `StravaAuthManager`, `StravaUploadManager`, `StravaDescriptionFormatter`):**
  - Added automatic Android Keystore recovery in `AndroidKeystoreTokenCipher.encrypt()` when a key is invalidated or corrupted.
  - Guarded `StravaAuthManager.disconnect()` with `refreshMutex` and best-effort token refresh before calling `POST /oauth/revoke`.
  - Handled `GpxPayloadTooLargeException` cleanly in `StravaUploadManager` and cleared stored local tokens on HTTP `401 Unauthorized`.
  - Updated `StravaDescriptionFormatter.formatActivityTitle()` to respect custom user-renamed session titles over `resortName` while still preferring `resortName` for generic default titles.
- **Android Auto Backup & CI/Build hardening (`AndroidManifest.xml`, `backup_rules.xml`, `data_extraction_rules.xml`, `app/build.gradle.kts`, `ci.yml`, `release-apk.yml`):**
  - Excluded MapLibre's `mbgl-offline.db*` and Keystore-bound `pistelab_strava_auth.preferences_pb` from Android Auto Backup and Device-to-Device transfer so offline tiles never blow past the 25 MB backup quota.
  - Forced `STRAVA_CLIENT_SECRET` to `""` in `release` builds, added `lintDebug` and `assembleDebug` to `.github/workflows/ci.yml`, added `lintDebug` to `release-apk.yml`, and published only the signed `release.apk` in public GitHub Releases.
- Added `Package3HardeningTest` covering PMTiles gap lookup, bounded GPX reading, emoji XML escaping, custom Strava titles, disconnect token refresh, and 401 token cleanup.

## [0.5.3] - 2026-12-11

### Fixed
- **Domain Engine accuracy & edge cases (`MetricsCalculator`, `SegmentationEngine`, `TurnAnalyzer`, `OsmPisteMatcher`, `ElevationFilter`, `TrimProcessor`):**
  - Fixed `computeSmoothedMaxSpeedMps` returning `0f` on 1.5–2.0 s GPS cadences by peeking `points[left + 1]` before advancing the sliding window.
  - Added missing `ActivityState.SKINNING` hysteresis (`10 s`) in batch `SegmentationEngine.analyze()` and enforced `maxRecordingGapSplitMs` (`30 s`) across all post-processing merge stages so runs never merge across manual pauses.
  - Fixed `TurnAnalyzer` dropping valid turns followed by long straight traverses, corrected deadband zero-crossing interpolation, and added finite-value guards against `NaN`/`Infinity` IMU samples.
  - Prevented `OsmPisteMatcher` from reclassifying freeride runs with detected ski turns or runs under surface lifts (`t-bar`, `drag_lift`, `platter`, `magic_carpet`) as `LIFT`, cleared stale turn/pause metadata on reclassified lifts, and stopped counting `"unknown"` groomed pistes as freeride.
  - Fixed `ElevationFilter` barometer spike residual offset, clean 2D-baro-only → 3D GPS re-anchoring without fake drift, and `filterAll` 2D fix detection; prevented `TrimProcessor` crash when trim bounds fall outside filtered points.
- **Tracking Foreground Service stability & battery (`TrackingForegroundService`, `TrackingSessionController`, `LocationDataSource`):**
  - Switched service to `START_NOT_STICKY` with null-intent cleanup, added duplicate-start / double-stop guards (`finalizeMutex` + `cancelAndJoin`), synchronized `TurnAnalyzer` access across IMU/GPS/main threads, and added a `CoroutineExceptionHandler`.
  - Throttled foreground notification updates (max 1× per 2 s unless state/run changes) to eliminate Android `NotificationService` shedding, and cancelled `notificationSyncJob` cleanly before `stopForeground`.
  - Added `LocationSamplingMode.PAUSED` and paused barometer streaming during lodge breaks, added a 15 s GPS staleness timeout in tunnels/gondolas, and recovered all orphaned `isRecording = true` sessions on startup.
- **OSM matching & Room DB races (`OsmPisteMatchingService`, `RoomSkiSessionRepository`, `TrackPointDao`):**
  - Re-read the latest `SkiSession` row after Overpass I/O before persisting reclassified OSM matches so concurrent user edits (custom title, snow tag, gear, weather, Strava ID, trim) are never overwritten, and serialized manual vs. automatic matching per session.
  - Filtered History silhouettes by `trimStartTimeMs`/`trimEndTimeMs` using a strided SQL query to avoid N+1 full-table loads, and wrapped `insertTrackPoints` in a Room transaction.
- Added `DomainPackage2RegressionTest` covering all domain fixes.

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
