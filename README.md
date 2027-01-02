# PisteLab

[![Get it on Google Play](https://img.shields.io/badge/Google_Play-Download-34A853?style=for-the-badge&logo=google-play&logoColor=white)](https://play.google.com/store/apps/details?id=app.pistelab.android)
[![Latest Release](https://img.shields.io/github/v/release/SomPanSveta/PisteLab?style=for-the-badge&label=Latest%20Release&color=00E5FF)](https://github.com/SomPanSveta/PisteLab/releases/latest)
[![Total Downloads](https://img.shields.io/github/downloads/SomPanSveta/PisteLab/total?style=for-the-badge&label=GitHub%20Downloads&color=00C853)](https://github.com/SomPanSveta/PisteLab/releases)
[![Android CI](https://img.shields.io/github/actions/workflow/status/SomPanSveta/PisteLab/ci.yml?branch=main&style=for-the-badge&label=CI)](https://github.com/SomPanSveta/PisteLab/actions/workflows/ci.yml)
[![Release APK](https://img.shields.io/github/actions/workflow/status/SomPanSveta/PisteLab/release-apk.yml?style=for-the-badge&label=Release%20APK)](https://github.com/SomPanSveta/PisteLab/actions/workflows/release-apk.yml)

[![Support on Ko-fi](https://img.shields.io/badge/Ko--fi-Buy%20me%20a%20coffee-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white)](https://ko-fi.com/sompansveta)

**PisteLab** is a native Android & Wear OS winter sports tracker (**Alpine Skiing, Snowboard, Telemark, Ski Touring, Cross-Country, and Snowshoeing**) built with Kotlin, Jetpack Compose, Material 3, Room, Hilt, and MapLibre Native. Designed for high-contrast visibility on snow (Light Mode & pure `#000000` OLED Dark Mode) and glove-friendly operation in freezing temperatures, it combines precision barometric + DEM telemetry, offline 2D/3D ski maps, 10-day snow forecasts, **155 live European resort feeds across 9 countries**, standalone Wear OS recording, and zero-account E2EE ski groups — **100% free, ad-free, and private by design**.

- **Get it on Google Play (Recommended):** [PisteLab: Ski Tracker on Google Play](https://play.google.com/store/apps/details?id=app.pistelab.android) *(official public release across 178 countries — 100% free, ad-free, automatic updates)*
- **Website & Install Guide:** [sompansveta.github.io/PisteLab](https://sompansveta.github.io/PisteLab/) · [Privacy Policy](https://sompansveta.github.io/PisteLab/privacy.html)
- **Direct APK & Wear OS:** [GitHub Releases](https://github.com/SomPanSveta/PisteLab/releases/latest) *(phone APK, Wear OS APK, and Google Play AABs built automatically on every `v*` tag)*
- **Distribution Flavors:** Ships two Gradle flavors from one codebase — `play` (official Google Play release with Play Billing voluntary Tip Jar) and `github` (built-in 1-tap APK updater + SHA-256 verification, [Obtainium](https://obtainium.imranr.dev/), and [IzzyOnDroid / F-Droid](docs/IZZYONDROID_SUBMISSION.md)).
- **Community & Feedback:** [Report a Bug / Request a Resort](https://github.com/SomPanSveta/PisteLab/issues) · [Contributing Guide](CONTRIBUTING.md) · [Security Policy](SECURITY.md)

### Live European Mountain Coverage (156 Resorts · 155 Live Feeds · Zero API Keys)

| Country | Resorts (Live) | Mountain Weather & Snow Stations | Official Avalanche Bulletins | Verified Webcams |
| :--- | :---: | :--- | :--- | :---: |
| **Slovakia (`SK`)** | 15 (15 live) | 20 SHMÚ 1-min stations + district warnings | HZS (`laviny.sk`, 8 regions) | 36 |
| **Czechia (`CZ`)** | 12 (11 live) | 24 ČHMÚ 10-min stations | HS ČR / EAWS (3 regions) | 12+ |
| **Austria (`AT`)** | 24 (24 live) | 31 GeoSphere TAWES + 266 LWD Tirol | ALBINA / EAWS (7 states, 141 micro-regions) | 35+ |
| **Germany (`DE`)** | 18 (18 live) | 20 LWD Bayern + 13 DWD Open Data | LWD Bayern EAWS (`DE-BY-11..60`) | 40 |
| **Switzerland (`CH`)** | 20 (20 live) | 207 SLF IMIS + 160 MeteoSwiss | WSL SLF EAWS (133 `CH-*` micro-regions) | 40 |
| **Italy (`IT`)** | 25 (25 live) | 1,000+ ODH / MeteoTrentino / VdA / ARPA | Euregio + AINEVA + Livigno (119 micro-regions) | 50 |
| **Poland (`PL`)** | 20 (20 live) | 37 IMGW-PIB mountain stations | TOPR (`PL-12`) & GOPR (`PL-01..03`) EAWS | 36 |
| **Slovenia (`SI`)** | 16 (16 live) | 24 ARSO 10-min mountain & snow stations | ARSO / EAWS (8 `SI-*` micro-regions, SL/EN) | 46 |
| **Croatia (`HR`)** | 6 (6 live) | 15 DHMZ hourly weather + daily snow stations | *None published officially in HR* | 16 |

---

## Screenshots

| Live Tracking & Ski Map | Session Overview & Efficiency | Snow Forecast & Morning Brief |
| :---: | :---: | :---: |
| <img src="docs/screenshots/promo/en/01-live-tracking-map.png" alt="Live Tracking and Ski Map" width="240" /> | <img src="docs/screenshots/promo/en/02-session-overview-efficiency.png" alt="Session Overview and Day Efficiency" width="240" /> | <img src="docs/screenshots/promo/en/03-snow-forecast-morning-brief.png" alt="10-Day Snow Forecast and Morning Brief" width="240" /> |
| *6-discipline selector, live resort lift badge, offline ski map, slope weather, GPS status & glove-ready SOS dock.* | *Speed-gradient GPS track, dashed lifts, 1-tap 3D Replay / Ghost / Ski Card bar & Skiing / Lift / Queue / Break efficiency.* | *Smart Morning Brief, 10-day overnight vs. daytime snowfall, freezing level, summit wind, mountain stations & webcams.* |

| Top Pistes & Lift Queues | Run Detail & Turn Technique | Ghost Run Comparison |
| :---: | :---: | :---: |
| <img src="docs/screenshots/promo/en/04-top-pistes-and-lifts.png" alt="Top Pistes and Lifts with Queue Waits" width="240" /> | <img src="docs/screenshots/promo/en/05-run-detail-turn-technique.png" alt="Run Detail and Turn Technique Analytics" width="240" /> | <img src="docs/screenshots/promo/en/06-ghost-run-comparison.png" alt="Ghost Run Comparison" width="240" /> |
| *OSM-matched pistes with difficulty badges, run counts, peak speeds & automatic per-lift `QUEUE -> LIFT` wait attribution.* | *Focused run highlight on map, elevation/speed telemetry chart & IMU carved turn count, L/R symmetry & peak lateral G.* | *Side-by-side Run A vs. Run B on the same piste with shared-elevation time verdict & interactive 5 m grid speed comparison.* |

> See [`docs/SCREENSHOTS.md`](docs/SCREENSHOTS.md) for full-size screenshots and detailed feature descriptions.

---

## Key Features

### Telemetry, Sensor Fusion & Analytics (`domain/engine/`)
- **Precision Elevation & Cliff Protection (`ElevationFilter`, `GeoidModel`, `TerrariumDemElevationSampler`):** Complementary fusion of barometric pressure (`TYPE_PRESSURE`), EGM96 geoid-corrected GPS altitude, and ground-contact-only AWS Terrarium DEM anchoring (`SKIING` / `QUEUE` / `IDLE`; never applied on `LIFT`), with causal vertical cliff rejection and 3D speed guards against valley-floor GPS glitches.
- **6 Winter Sports Disciplines & Automatic 5-State Segmentation (`SkiMode`, `SegmentationEngine`):** Supports **Alpine Skiing**, **Snowboard**, **Telemark**, **Ski Touring**, **Cross-Country (Nordic)**, and **Snowshoeing** with discipline-aware state transitions (lift-served Mode A, human-powered Mode B with live VAM `m/h` & avalanche slope tiers, and continuous endurance active-travel tracking for Cross-Country/Snowshoe). Merges mid-lift stops (`< 120 s`), excludes short mid-run pauses (`< 45 s`), filters transfers (`< 25 m` drop / `< 150 m`), and flags forgotten car drives (`LiveCarDriveDetector`).
- **Live Piste & Lift HUD + Current-Run Metrics (`LivePisteMatcher`, `LiveCurrentRunTracker`, `LivePisteHudCard`):** Real-time offline-first OSM spatial matching with anti-flicker hysteresis showing the active piste or lift name, regional EU/US/JP difficulty badge, live current-run vertical/distance/max-speed with `DAY BEST` badge, lock-screen notification updates, and Wear OS sync.
- **Interactive GPS & Signal Diagnostics (`GpsSignalDetailSheet`, `GpsDiagnosticsFormatter`):** Tap the live GPS pill anytime to inspect horizontal/vertical accuracy, satellites used/visible, mean `dB-Hz` signal strength, dual-band `L1 + L5` carrier status, per-constellation breakdown (`GPS`, `Galileo`, `GLONASS`, `BeiDou`, `QZSS`), live altitude source, barometer `hPa`, and BLE/Wear/Group connection health.
- **Top Pistes & Lifts + Per-Lift Queue Attribution (`DayPisteAndLiftSummaryCalculator`):** Groups repeated runs per OSM piste (count, distance, max speed) and rides per lift with automatic `QUEUE -> LIFT` total & average wait-time attribution.
- **Resort Explorer / Piste Completion % (`ResortExplorerCalculator`, `ResortExplorerScreen`):** Tracks seasonal and All-Time piste & lift completion percentage per resort by deduplicating fragmented OSM ways into logical runs/lifts, with per-difficulty progress bars, interactive completed-vs-unskied map overlay, and cached badges on **Season Passport** resort cards.
- **Season Passport, Piste Difficulty Donut Charts & Shareable Cards (`SeasonPassportScreen`, `PisteDistributionCard`, `SeasonCardGenerator`, `SkiCardGenerator`):** Interactive visited-resorts map, OLED circular **Piste Difficulty Donut Charts** (distance, avg speed & max speed per piste color) in both Day Detail and Season Passport, monthly clean-distance chart, winter ski calendar, custom **Day Notes & photo quick-pick** on 9:16/4:5 Ski Cards, shareable Season Passport Card, CSV export, multi-discipline breakdown in History, and all-time Personal Bests.
- **Turn Technique Analytics (`TurnAnalyzer` & `ImuDataSource`):** In-memory rotation-vector + linear-acceleration processing (active exclusively while `SKIING`, zero raw 50 Hz SQLite storage) computing carved turn count, L/R symmetry %, average turn duration, and peak lateral G-force.
- **Native BLE Heart-Rate Strap & 5 HR Zones (`BleHeartRateDataSource`, `HeartRateZoneCalculator`):** Scans, pairs, and auto-reconnects standard BLE HR straps (`0x180D` / `0x2A37`), displaying live `♥ BPM`, optional HR curve overlay in individual run profiles, and 5-zone (Z1–Z5) analytics comparing skiing vs. lift recovery HR.
- **Ghost Overlay Run Comparison (`GhostComparator`):** Elevation-normalized (5 m grid) speed & split-time comparison between any two runs, plus a sector-colored speed-advantage map overlay.
- **Non-Destructive Trim (`TrimProcessor`):** Interactive `RangeSlider` trimming with live map preview and full metric recalculation without deleting raw track points.

### 100% API-Key-Free Vector, 3D & Alpine Ski Maps (`ui/map/`, `data/map/`)
- **OpenFreeMap Winter Vector Basemaps & Unified Map Layers Sheet:** Custom `WINTER_LIGHT` and `WINTER_DARK` OLED vector styles with summit elevations, 3D alpine buildings, plus Satellite (Esri World Imagery) and classic OpenStreetMap fallbacks — **zero map API keys required**. Base Map, 3D Terrain Tilt, Live Lifts/Pistes/Queues, and Precipitation Radar are consolidated into a single **Map Layers** bottom sheet, keeping the map canvas decluttered with just 3 glove-friendly buttons (**Recenter, Layers, Fullscreen**).
- **Relief & 2D/3D Pitch Toggle:** Native AWS Terrain Tiles (`Mapzen Terrarium`) `raster-dem` hillshade relief and smooth `2D / 3D` (`0°` ↔ `52°`) camera pitch toggle with 2-finger tilt & rotate gestures.
- **Ski Pistes & Lifts:** Self-hosted `OpenSkiData` PMTiles v3 HTTP `Range` reader (`PmTilesClient` + 64 MB disk LRU cache) with automatic zero-backend fallback to OpenSnowMap Pistes / Waymarked Trails + interactive local Overpass OSM GeoJSON (`OsmAreaCache`) supporting full piste names (`name` / `piste:name` + parent `route=piste` relations).
- **Alpine OpenTopoMap Thumbnails (`HistoryMapThumbnailRepository`):** Fast 2-tier cached static thumbnails for History cards and Ghost Compare using **OpenTopoMap** (contour lines, hillshade, summits; OSM fallback) + local offline OSM piste vectors or **OpenSnowMap** ski overlay, rendered cleanly on a crisp light alpine basemap in both Light and Dark Mode.
- **10-Day Mountain Snow Forecast (`SnowForecastScreen`, `SnowForecastCalculator`, `OpenMeteoApi`):** Dedicated **Snow** bottom tab (`pistelab://forecast`) with Smart Morning Brief, overnight (`16:00–08:00`) vs. daytime snowfall, powder alerts, snow depth, summit freezing level (`0 °C`), summit wind-hold risk, instant search across all **156 built-in regional resorts (`All / SK / CZ / AT / DE / CH / IT / PL / SI / HR`)** plus worldwide mountain search, **Pinned Favorites & Recently Viewed** resorts always shown first, live SHMÚ/ČHMÚ/GeoSphere/LWD Tirol/LWD Bayern/DWD/SLF IMIS/MeteoSwiss/ODH/MeteoTrentino/VdA/ARPA/IMGW-PIB/ARSO/DHMZ stations, HZS/HS ČR/AT/DE-BY/CH SLF/IT Euregio & AINEVA/TOPR & GOPR/ARSO EAWS avalanche bulletins & **300+ verified live webcams**, and 2-hour offline cache (zero API keys).
- **Live Open/Closed Lift & Piste Status Overlay, Queue Wait Badges & Animated Precipitation Radar (`ResortLiveStatusRepository`, `BuiltInLiveFeedTarget`, `IntermapsResortStatusParser`, `SwissNativeResortStatusParser`, `ItalianNativeResortStatusParser`, `PolishNativeResortStatusParser`, `SlovenianLiveFeedParser`, `CroatianLiveFeedParser`, `SkiResortDataHubParser`, `TmrResortStatusParser`, `SlovakHtmlResortStatusParser`, `CzechHtmlResortStatusParser`, `GermanHtmlResortStatusParser`, `LiveStatusFeatureMatcher`, `ResortLiveStatusSheet`, `SkiMapView`):** Color-coded MapLibre overlay (`OPEN` green solid, `WIND_HOLD` amber dashed, `CLOSED` red dashed) with **deterministic OSM Way ID matching (`externalIds.osm[]`)**, German `ß -> ss` lift/piste matching, color-coded **live lift queue wait badges** (`0–5m` green, `6–15m` amber, `15m+` red) at lift bottom stations with a **"Fastest nearby lift"** tip, an **animated RainViewer precipitation radar overlay** with Play/Pause & timeline scrubber, tap-to-inspect operational pills (`InspectedLiveStatusCard` with snow depth, snow grade & lift queue wait times), filterable status sheet with locale-prioritized **`All / SK / CZ / AT / DE / CH / IT / PL / SI / HR`** 1-tap resort switcher chips (auto-seeded to the active resort's country), **155 built-in zero-config European operator feeds**, OSM operational tag fallback, and Open-Meteo summit wind advisories — never fabricating statuses.
- **9-Country European Live Packs (`SK`, `CZ`, `AT`, `DE`, `CH`, `IT`, `PL`, `SI`, `HR` — `RegionalResortCatalog`, `RegionalMountainDataCoordinator`, `EawsCaamlv6AvalancheParser`, `WebcamPreviewRepository`):** Zero-config live mountain data across 9 countries (**156 presets**, **155 built-in live feeds**, **300+ verified live webcams**) with **`All / SK / CZ / AT / DE / CH / IT / PL / SI / HR`** filter chips, memory + disk caching, and offline stale fallback:
  - **Slovakia Live & Pro Pack:** **15/15 (100%) built-in Slovak live resort feeds** — 4 TMR feeds (**Jasná – Nízke Tatry**, **Tatranská Lomnica**, **Štrbské Pleso**, **Starý Smokovec**) + 10 verified Slovak resort feeds via `SlovakHtmlResortStatusParser` (**Donovaly**, **Roháče – Spálená**, **Bachledka**, **Kubínska hoľa**, **Snowparadise Veľká Rača**, **Malinô Brdo – Ružomberok**, **Winter Park Martinky**, **Orava Snow**, **Snowland Valčianska dolina**, and **Ski Telgárt**) + **Vrátna Malá Fatra** 3-sector live feed (**Paseky**, **Chleb**, **Poludňový Grúň** via `holidayinfo.sk`); **20 verified SHMÚ Open Data** 1-minute high-mountain & valley weather stations; **official 1st–3rd degree SHMÚ district weather warnings** (mountain wind, snow/ice, snow drifts, low temperatures) mapped to all 15 Slovak resorts; **animated live precipitation radar** (`RainViewer`) on the ski map; **live lift queue wait badges** (`0–5m` / `6–15m` / `15m+`) + **"Fastest nearby lift"** tip; **Chopok North ↔ South Link Guard & Last-Lift Alert** (`A1`/`A2` wind hold/closure, Chopok wind threshold, `15:30` last-lift 45-min countdown with haptic alerts on Phone & Wear OS); official daily **HZS** avalanche bulletins (`laviny.sk` EAWS CAAML v5 XML across `SK-01`..`SK-08` with 8-sector Aspect Rose); and **36 verified live webcams**.
  - **Czechia Live Pack:** **11 built-in Czech live resort feeds** — **SkiResort ČERNÁ HORA – PEC** (5 areas via official OpenAPI 3.1 JSON Data Hub `data.skiresort.cz/api/v2/` with deterministic OSM Way ID matching), **Špindlerův Mlýn** & **Ski Ještěd** (TMR Live), plus **Klínovec**, **Dolní Morava**, **Skiareál Lipno**, **Tanvaldský Špičák**, and **Ski Bílá** (resilient HTML parsers); **24 verified ČHMÚ Open Data** 10-minute mountain weather stations across Krkonoše, Jeseníky, Krušné hory, Šumava, Beskydy, Jizerské & Orlické hory (temp, wind/gusts, pressure, precip & ultrasonic snow depth `SCEa`); official **Horská služba ČR / EAWS** daily avalanche bulletins (`static.avalanche.report` CAAMLv6 + raw JSON for Krkonoše `CZ-04`, Jeseníky `CZ-06`, Beskydy `CZ-07` with 3-day `d1/d2/d3` trend & Aspect Rose); **12 built-in Czech resort presets** & live webcams (ČHMÚ CC BY 4.0, native `kouty.cz`, and resort-embedded Holidayinfo cameras).
  - **Austria Live Pack:** **24 built-in Austrian ski resort presets — ALL 24 with live lift & slope status** (21 via unified **Intermaps Live JSON** `winter.intermaps.com` / `zillertal.intermaps.com` + 3 **TMR Austria** feeds: *Mölltaler Gletscher*, *Ankogel – Mallnitz*, *Muttereralm*) covering East Austria (*Stuhleck, Semmering – Hirschenkogel, Hochkar, Lackenhof am Ötscher, Schladming – Dachstein, Kreischberg, Dachstein West, Hinterstoder*), Salzburg & Kärnten (*Obertauern, Snow Space Salzburg, Saalbach Hinterglemm Leogang Fieberbrunn, Kitzsteinhorn – Kaprun, Zell am See – Kaprun, Nassfeld, Mölltaler Gletscher, Ankogel*), and Tirol & Vorarlberg (*Kitzbühel, Sölden, Ischgl, Ski Arlberg, Zillertal Arena, Hintertuxer Gletscher, SkiWelt, Muttereralm*); **31 verified GeoSphere Austria TAWES** alpine stations (`tawes-v1-10min`, CC BY 4.0) across all 7 Alpine states + **266 live LWD Tirol** high-alpine snow & wind stations (`HS` snow depth + `HSD24` 24h new snow); official **7-state Austrian EAWS / ALBINA** avalanche bulletins (`AT-02`..`AT-08`, **141 micro-regions**, native `de`/`en` + `it`/`fr`/`es` in Tirol & Kärnten); and **35+ verified live Austrian webcams** (`foto-webcam.eu` compliant 16:9 uncropped with clickable attribution, direct resort/TMR cameras, Feratel & Panomax).
  - **Germany Live Pack:** **18 built-in German ski resort presets — ALL 18 with live lift, slope & snow status** (13 **Intermaps Live JSON**: *Zugspitze*, *Garmisch-Classic*, *Oberstdorf-Kleinwalsertal*, *Brauneck-Lenggries*, *Spitzingsee-Tegernsee*, *Sudelfeld-Bayrischzell*, *Balderschwang*, *Grasgehren*, *Jenner*, *Feldberg*, *Großer Arber*, *Winterberg Skiliftkarussell*, *Fichtelberg* + 5 pure-Kotlin SSR HTML via `GermanHtmlResortStatusParser`: *Winklmoosalm-Steinplatte*, *Oberjoch*, *Willingen*, *Wurmberg*, *Wendelstein*); **33 official German mountain weather & alpine snow stations** (**20 LWD Bayern** high-alpine 10-min stations at `api-la-dok.bayern.de` + **13 DWD Open Data** mountain stations via `opendata.dwd.de` POI CSV); official **Lawinenwarndienst Bayern EAWS CAAMLv6** avalanche bulletins (`DE-BY-11`..`DE-BY-60`, all 10 Bavarian micro-regions in DE/EN); and **40 verified direct HTTPS JPEG webcams** (`foto-webcam.eu`, Feratel, and official resort cameras).
  - **Switzerland Live Pack:** **20 built-in Swiss ski resort presets — ALL 20 with live lift, slope & snow status** (16 **Intermaps Live JSON**: *Verbier – 4 Vallées*, *Jungfrau Region*, *Davos Klosters*, *Arosa Lenzerheide*, *Samnaun – Silvretta Arena*, *Gstaad*, *Saas-Fee / Saastal*, *Aletsch Arena*, *Andermatt–Sedrun–Disentis*, *Toggenburg*, *Engelberg–Titlis*, *Engadin St. Moritz*, *Corvatsch / Furtschellas*, *Hoch-Ybrig*, *Grächen*, *Lauchernalp – Lötschental* + 4 Tier-1 native feeds via `SwissNativeResortStatusParser`: *Zermatt – Matterhorn*, *Flims Laax Falera*, *Adelboden–Lenk*, *Flumserberg*); **367 official Swiss mountain weather & snow stations** (**207 high-alpine SLF IMIS** stations via `measurement-api.slf.ch` + **160 MeteoSwiss 10-min SwissMetNet** stations via `data.geo.admin.ch` `VQHA80.csv` + daily total/new snow depth); official **WSL SLF Davos EAWS CAAMLv6** avalanche bulletins (`aws.slf.ch/api/bulletin/caaml/{en,de,fr,it}/json`, all **133 `CH-*` micro-regions** in EN/DE/FR/IT); and **40 binary-verified live HTTPS JPEG webcams** (Roundshot, Feratel, Panomax, `sky-cam.ch`, and official resort cameras).
  - **Italy Live Pack:** **25 built-in Italian ski resort presets — ALL 25 with live lift, slope & snow status** (6 **Intermaps Live JSON**: *Kronplatz – Plan de Corones*, *3 Zinnen Dolomites*, *Sulden am Ortler – Solda*, *Meran 2000*, *Ratschings–Jaufen*, *Tarvisio – Monte Lussari* + 11 **Open Data Hub South Tyrol CC0 JSON**: *Val Gardena – Alpe di Siusi*, *Alta Badia*, *Cortina d'Ampezzo*, *Arabba – Marmolada*, *Val di Fassa – Carezza*, *Val di Fiemme – Obereggen*, *Ski Civetta*, *San Martino di Castrozza – Rolle*, *Rio Pusteria – Gitschberg Jochtal / Plose*, *Schnalstal Glacier – Val Senales*, *Skiworld Ahrntal* + 8 Tier-1 native feeds via `ItalianNativeResortStatusParser`: *Madonna di Campiglio – Pinzolo – Folgarida*, *Ponte di Legno – Tonale – Presena*, *Paganella Ski*, *Livigno*, *Bormio Ski*, *Breuil-Cervinia – Valtournenche*, *La Thuile – Espace San Bernardo*, *Pila*); **1,000+ official Italian alpine weather & snow stations** (**Open Data Hub South Tyrol + MeteoTrentino**: 274 live stations + 81 ski snow points + 55 Trentino snow fields; **Centro Funzionale Valle d'Aosta**: 92 stations up to 3,100 m; **ARPA Lombardia**: 317 active stations / 50 snow sensors; **ARPA Piemonte**: 374 stations / 79 snow sensors); official **Italian EAWS CAAMLv6** avalanche bulletins (**119 Alpine micro-regions**: **Euregio Tirol–South Tyrol–Trentino** `IT-32-BZ` 29 + `IT-32-TN` 21 = 50, **AINEVA** `IT-21`/`IT-23`/`IT-25`/`IT-34`/`IT-36`/`IT-57` = 68, plus **Livigno** `IT-25-SO-LI`); and **50 binary-verified live HTTPS JPEG webcams** (2 per resort: Panomax, Feratel, `foto-webcam.eu`, and official resort cameras).
  - **Poland Live Pack:** **20 built-in Polish ski resort presets — ALL 20 with live lift, slope & snow status** (1 **TMR Live**: *Szczyrk Mountain Resort* + 19 native feeds via `PolishNativeResortStatusParser` covering **Tatry Super Ski** JSON API: *Kotelnica Białczańska*, *Rusiń-Ski*, *Jurgów Ski*, *Czarna Góra Koziniec*, *Długa Polana*, *Polana Szymoszkowa*, *Harenda*, *Witów-Ski*, *Suche*, *Meander*, **PKL** HTML tables: *Kasprowy Wierch*, *Jaworzyna Krynicka*, *Mosorny Groń*, *Palenica*, and Sudety/Beskidy SSR feeds: *Zieleniec Sport Arena*, *Czarna Góra Resort*, *Ski Arena Szrenica*, *Karpacz Ski Arena*, *Słotwiny Arena*, *Wisła Nowa Osada*); **37 official IMGW-PIB** mountain & sub-mountain weather/snow stations (Kasprowy Wierch, Śnieżka, Hala Gąsienicowa, Zakopane, Bielsko-Biała, etc.); official **TOPR (`PL-12` Tatry)** & **GOPR (`PL-01` Karkonosze, `PL-02` Babia Góra, `PL-03` Bieszczady)** EAWS CAAMLv6 avalanche bulletins; and **36 binary-verified live HTTPS JPEG webcams**.
  - **Slovenia Live Pack:** **16 built-in Slovenian ski resort presets — ALL 16 with live lift, slope & snow status** (*Kranjska Gora*, *Krvavec*, *Vogel – Bohinj*, *Rogla*, *Mariborsko Pohorje – Areh*, *Golte*, *Cerkno*, *Kope*, *Kanin – Sella Nevea*, *Stari Vrh*, *Soriška Planina*, *Velika Planina*, *Trije Kralji*, *Ribniško Pohorje*, *Straža Bled*, *Gače*) via a single 15-min cached batch feed; **24 official ARSO** 10-min AMS + Synoptic mountain & snow stations (Kredarica 2,514 m, Kanin 2,260 m, Krvavec 1,740 m, Vogel, Rogla, Vršič, Rateče, etc.); official **ARSO / EAWS Slovenia** CAAMLv6 avalanche bulletins across all **8 Slovenian Alpine micro-regions (`SI-1`..`SI-4`, `SI-6`..`SI-8`, `SI-10`, SL/EN)**; and **46 binary-verified live HTTPS JPEG webcams** (resort + ARSO Alpine peak cameras).
  - **Croatia Live Pack:** **6 built-in active Croatian ski resort presets — ALL 6 with live lift, slope & snow status** (*Platak*, *Sljeme – Medvednica*, *Čelimbaša – Mrkopalj*, *Mukinje – Plitvice*, *Vučići – Ogulin*, *Petehovac – Delnice*) via a single 15-min cached batch feed; **15 official DHMZ** (`vrijeme.hr`) hourly mountain/highland weather & daily snow depth stations (Zavižan 1,594 m, RC Puntijarka / Sljeme 988 m, Parg-Čabar 863 m, Crni Lug – NP Risnjak, NP Plitvička jezera, Gospić, Ogulin, etc.); honest non-fabricated avalanche handling (Croatia publishes no daily EAWS bulletin); and **16 binary-verified live HTTPS JPEG webcams**.
- **One-Tap Offline Resort Packs & Deferred Enrichment (`ResortOfflineManager`, `SessionEnrichmentWorker`):** Caches valley maps, Terrarium DEM tiles (z13–14), and OSM pistes/lifts offline; `WorkManager` automatically completes historical weather, DEM re-fusion, and OSM matching once connectivity returns.

### Live Group Sharing, Photos, Safety & Integrations
- **Zero-Config E2EE Live Ski Groups — "Where are you?" (`GroupRoomCrypto`, `HttpGroupLocationRepository`, `GroupScreen`):** Temporary 24-hour ski group rooms with **1-tap `+24 h` extension** (repeatable up to 7 days with E2EE peer sync so multi-day trips never need re-inviting), 6-character codes, scannable ISO/IEC 18004 QR codes, `pistelab://group/{code}` deep links, shared Meet-up Pin with compass direction, glove-friendly quick statuses, opt-in daily leaderboard, and AES-256-GCM end-to-end encryption over a zero-config serverless HTTPS relay (`ntfy.sh`) by default (with optional custom `GROUP_SYNC_URL` override).
- **EXIF Geo-Tagged Day Photos (`SessionPhotoMatcher`, `SessionPhotoRepository`):** Attach gallery photos to any ski day — EXIF GPS (`<= 2.5 km`) or capture timestamp (`<= 15 min`) pins them onto the ski map and allows 1-tap use as **Ski Card** background.
- **Standalone Wear OS Watch Recording, Companion & Tile (`:wear`, `WearStandaloneTrackingService`, `WearStandaloneSessionIngester`, `WearDataLayerBridge`, `PisteLabWearTileService`):** `standalone="true"` pure `#000000` OLED Wear OS app supporting both phone-companion control (giant speed, piste/lift HUD, remote Start/Pause/Stop, wrist HR fallback) AND phone-free standalone 1 Hz GPS + barometer + wrist HR recording with crash-safe local storage, 6-discipline selection, automatic GZIP sync over Wearable Data Layer into PisteLab's full phone Physics v2 pipeline, and a glanceable ProtoLayout Tile — wrapped safely so non-GMS phones never crash.
- **Automatic Cloud Backup (`AutoCloudBackupManager`, `AutoBackupWorker`, `SettingsAutoCloudBackupSection`):** Zero-SDK, zero-account background WorkManager backup (24h periodic + 30s debounced on mutations) supporting **SAF Google Drive / Cloud File**, **SAF Synced Folder** (3-snapshot rotation), and **HTTPS WebDAV** (Nextcloud/ownCloud/Synology with Android Keystore AES-256-GCM password encryption), Wi-Fi-only constraint, empty-history clobber guard, and merge restore.
- **First-Launch Onboarding, OEM Battery Protection & Android 12+ Splash (`OnboardingScreen`, `BatteryOptimizationAdvisor`, `Theme.PisteLab.Starting`):** Glove-friendly 3-step setup guide (units/piste style, privacy & permissions, live battery exemption check with Xiaomi/Samsung/Huawei/OnePlus/vivo guidance), Android 12+ Splash Screen, and Material You monochrome adaptive icon.
- **Home Screen Widget & Quick Settings Tile (`PisteLabWidgetProvider`, `TrackingQuickSettingsTileService`):** Glanceable 4×2 home widget with live status / latest ski day KPIs + 1-tap Tracking & SOS shortcuts, plus an Android Quick Settings Tile for glove-friendly start/pause/resume.
- **Glove-Ready UI, 1-Tap Pre-Start, Collapsible Settings, Endurance Mode & Live GNSS (`EnduranceMonitor`, `LocationDataSource`):** Light & pure `#000000` OLED Dark themes, tabular numerals (`tnum`), streamlined **1-tap Pre-Start screen** with a compact remembered **Discipline & Gear** pill (quick picker sheet on demand), Settings organized into **4 clean collapsible groups** (*Map & Display*, *Tracking, Watch & Safety*, *Backup, Offline & Integrations*, *App, Updates & Support*), `>= 64 dp` primary buttons, Long-Press Stop, Pocket Touch Lock, double-press volume pause/resume, `S` / `M` / `L` display scaling, live GNSS satellite / L1+L5 carrier diagnostics, and Cold-Weather Endurance Mode for all-day sub-zero battery life.
- **Dynamic Voice Announcements (`VoiceAnnouncer`) & Global Offline Mountain Rescue SOS (`EmergencyResolver`):** Per-app-locale TTS run summaries (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`) and offline GPS-to-country rescue number lookup (SK `18300`, CZ `1210`, AT `140`, IT `118`, CH `1414`, PL `985`, SI `112` GRS, HR `112` HGSS, US/CA `911`, JP `110`, AU `000`, NZ `111`, fallback `112`) with DD + DMS coordinates and `ACTION_DIAL`.
- **GPX 1.1 & Native Binary `.fit` Batch Import/Export + 1-Click Post-Save Strava Export + Full `.zip` Backup:** Multi-file batch import of `.gpx` and Garmin/Wahoo binary `.fit` files (`FitParser`, `GpxParser`, `GpxSessionImporter`) with 60 s duplicate detection; lossless GPX 1.1 export (`<pistelab:speed/accuracy/pressure>` + Garmin `TrackPointExtension v2`); **1-click Strava export immediately after saving** (plus Session Detail and History `⋮` menu) via free assisted Web Upload or optional Strava OAuth 2.0 direct API; portable full-season `.zip` export & merge restore (`SeasonBackupManager`).
- **12-Language Localization (`Per-App Language`):** Full CLDR `<plurals>` and UI support for **English**, **Slovenčina**, **Čeština**, **Polski**, **Slovenščina**, **Hrvatski**, **Deutsch**, **Français**, **Italiano**, **Español**, **日本語**, and **简体中文**, verified by `LocalizationIntegrityTest`.

---

## Architecture

PisteLab follows Clean Architecture + MVI with strict separation of concerns (Room DB schema remains stably at `version = 1` with zero destructive migrations):

```text
app/src/main/java/app/pistelab/android/
├── data/
│   ├── backup/         # Automatic Cloud Backup (SAF File, SAF Folder 3-snapshot rotation, HTTPS WebDAV, WorkManager)
│   ├── export/         # Batch GPX/FIT importer, SeasonBackupManager, PublicGpxExporter, SkiCardGenerator, ReplayVideoExporter
│   ├── health/         # Android Health Connect write & auto-sync (6 winter disciplines)
│   ├── local/          # Room DB (v1), DAOs, Entities, Mappers, DataStore Preferences
│   ├── map/            # PMTiles v3 Range reader, Terrarium DEM sampler, OpenTopoMap thumbnail stitcher
│   ├── remote/
│   │   ├── austria/    # GeoSphere Austria TAWES (31 stations), LWD Tirol (266 snow stations) & 7-state ALBINA/EAWS bulletins
│   │   ├── croatia/    # DHMZ hourly weather + daily snow XML (15 stations) & 6-resort batch live feed
│   │   ├── czechia/    # ČHMÚ Open Data 10-min mountain stations & HS ČR / EAWS CAAMLv6 avalanche bulletins
│   │   ├── germany/    # LWD Bayern (20 stations), DWD Open Data POI CSV (13 stations) & DE-BY EAWS avalanche bulletins
│   │   ├── group/      # Zero-config E2EE live group relay (+24h peer-synced extension) & optional REST client
│   │   ├── italy/      # ODH South Tyrol + MeteoTrentino, Centro Funzionale VdA, ARPA Lombardia & Piemonte (1,000+ stations) & Euregio/AINEVA/Livigno EAWS bulletins (119 regions)
│   │   ├── offline/    # One-tap offline resort packs (tiles + DEM + OSM)
│   │   ├── osm/        # Overpass API multi-mirror client, piste matching & ResortExplorerRepository
│   │   ├── poland/     # IMGW-PIB mountain stations (37) & TOPR/GOPR EAWS avalanche bulletins (PL-01..03, PL-12)
│   │   ├── regional/   # RegionalMountainDataCoordinator unifying 9 countries (SK, CZ, AT, DE, CH, IT, PL, SI, HR)
│   │   ├── slovakia/   # SHMÚ high-mountain stations & district warnings, HZS laviny.sk CAAML XML, Chopok link guard & live webcam previews
│   │   ├── slovenia/   # ARSO 10-min AMS + Synoptic XML (24 stations), ARSO/EAWS bulletins (8 SI-* regions) & 16-resort batch live feed
│   │   ├── status/     # Live lift/piste status (155 European feeds across 9 countries + OSM operational tag fallback)
│   │   ├── strava/     # Assisted Strava Web Upload & optional OAuth 2.0 direct upload
│   │   ├── switzerland/ # SLF IMIS (207 stations), MeteoSwiss SwissMetNet (160 stations) & WSL SLF EAWS bulletins (133 CH-* regions)
│   │   ├── update/     # In-app 1-tap GitHub Releases APK downloader & SHA-256 verifier
│   │   └── weather/    # Open-Meteo historical weather, 10-day SnowForecastRepository & geocoding
│   ├── repository/     # Room, DataStore & JSON sidecar (session_photos/) repositories
│   ├── sensor/         # FusedLocation + GNSS L1/L5, Barometer, IMU, BLE HR, EnduranceMonitor, FGS, TTS
│   └── wear/           # GMS-safe WearDataLayerBridge, WearPhoneListenerService & WearStandaloneSessionIngester
├── domain/
│   ├── austria/        # Pure Kotlin AustrianResortCatalog (24 AT presets), AustrianStationsAndWebcams (31 GeoSphere + 35+ cams), GeoSphereTawesParser, LwdSnowStationParser, AustrianAvalancheCatalog (AT-02..AT-08)
│   ├── backup/         # Pure Kotlin Automatic Cloud Backup models, policy & WebDAV URL validation
│   ├── croatia/        # Pure Kotlin CroatianResortCatalog (6 HR presets), CroatianStationsAndWebcams (15 DHMZ + 16 cams), DhmzWeatherXmlParser, CroatianLiveFeedParser
│   ├── czechia/        # Pure Kotlin CzechResortCatalog (12 CZ presets), CzechStationsAndWebcams (24 ČHMÚ), ChmuWeatherParser, HsCzAvalancheParser
│   ├── engine/         # Pure Kotlin (0 android.* imports, SI units only): ElevationFilter,
│   │                   # SegmentationEngine (6 disciplines), MetricsCalculator, TrimProcessor,
│   │                   # SessionMerger, LiveCarDriveDetector, LivePisteMatcher, LiveCurrentRunTracker,
│   │                   # TurnAnalyzer, OsmPisteMatcher, GhostComparator, DayPisteAndLiftSummaryCalculator,
│   │                   # HeartRateZoneCalculator, SeasonStatsCalculator, SessionPhotoMatcher,
│   │                   # GroupRoomCrypto, QrMatrixGenerator, EmergencyResolver, GeoidModel
│   ├── export/         # Pure Kotlin GPX 1.1 & binary FIT generators/parsers, SeasonBackupArchiveCodec
│   ├── germany/        # Pure Kotlin GermanResortCatalog (18 DE presets), GermanStationsAndWebcams (20 LWD + 13 DWD + 40 cams), LwdBayernStationParser, DwdPoiCsvParser, GermanAvalancheCatalog (DE-BY-11..60)
│   ├── health/         # Pure Kotlin Health Connect record & MET mapper (6 disciplines)
│   ├── italy/          # Pure Kotlin ItalianResortCatalog (25 IT presets), ItalianStationsAndWebcams (1,000+ stations + 50 cams), ItalianWeatherParsers, ItalianAvalancheCatalog (119 micro-regions)
│   ├── model/          # Canonical SI domain models (6 SkiMode disciplines, 8 GearCategory values)
│   ├── poland/         # Pure Kotlin PolishResortCatalog (20 PL presets), PolishStationsAndWebcams (37 IMGW-PIB + 36 cams), ImgwWeatherParser, PolishAvalancheCatalog (TOPR/GOPR)
│   ├── regional/       # Pure Kotlin RegionalResortCatalog (156 presets across 9 countries: SK, CZ, AT, DE, CH, IT, PL, SI, HR) & shared EawsCaamlv6AvalancheParser
│   ├── repository/     # Repository interfaces
│   ├── resort/         # Pure Kotlin ResortExplorerCalculator & completion models
│   ├── season/         # Pure Kotlin SeasonPassportCalculator & RFC 4180 CSV exporter
│   ├── slovakia/       # Pure Kotlin SlovakResortCatalog (15 SK presets + 20 SHMÚ + 36 webcams), ShmuWeatherParser, HzsAvalancheParser
│   ├── slovenia/       # Pure Kotlin SlovenianResortCatalog (16 SI presets), SlovenianStationsAndWebcams (24 ARSO + 46 cams), ArsoWeatherXmlParser, SlovenianAvalancheCatalog (8 SI-* regions)
│   ├── status/         # Pure Kotlin BuiltInLiveFeedTarget (155 feeds), Intermaps, ODH, Swiss/Italian/Polish Native, SI/HR batch, TMR, Data Hub v2, SK/CZ/DE HTML parsers & OSM Way ID matcher
│   ├── switzerland/    # Pure Kotlin SwissResortCatalog (20 CH presets), SwissStationsAndWebcams (207 SLF IMIS + 160 MeteoSwiss + 40 cams), SlfImisStationParser, MeteoSwissStationParser, SwissAvalancheCatalog (133 CH-* regions)
│   ├── wear/           # Pure Kotlin WearSyncCodec & WearStandaloneSessionCodec (NDJSON+CSV+GZIP)
│   └── weather/        # Pure Kotlin 10-day SnowForecastCalculator & powder/wind-hold models
├── ui/
│   ├── compare/        # Ghost Overlay run comparison + sector-colored map
│   ├── detail/         # Session detail, elevation/speed/HR chart, Top Pistes & Lifts, HR Zones, EXIF Photos, Ski Cards
│   ├── forecast/       # 3rd bottom tab ("Snow"): 10-day Snow Forecast, Morning Brief, mountain stations, avalanches & webcams
│   ├── group/          # "Where are you?" E2EE ski group map (+24h extension), Meet-up pin, statuses, leaderboard (Track header shortcut)
│   ├── history/        # Season stats, By-discipline breakdown, Personal Bests, OpenTopoMap thumbnails, batch GPX/FIT
│   ├── i18n/           # UiText, UnitFormatter (incl. cm/in snowfall), PisteDifficultyMapper, SkiModeUiMapper
│   ├── map/            # MapLibre Native view, API-key-free vector styles, Live Status & Completion overlays, Tap-to-Inspect
│   ├── navigation/     # Type-safe Compose Navigation routes & pistelab:// deep links (incl. forecast & resort)
│   ├── onboarding/     # First-launch 3-step onboarding & OEM battery protection check
│   ├── replay/         # Animated 2D/3D Replay Flyover & 9:16 MP4 export
│   ├── resort/         # Resort Explorer piste/lift completion screen & map
│   ├── season/         # Season Passport map, completion badges, calendar & CSV export
│   ├── settings/       # Language, theme, units, BLE HR, Wear OS sync, Cloud Backup, Live Status feed, Strava, Gear
│   ├── slovakia/       # Regional 9-country live UI mappers & Bento cards (All/SK/CZ/AT/DE/CH/IT/PL/SI/HR filter, stations, avalanche rose, webcams)
│   ├── sos/            # High-contrast offline Mountain Rescue SOS card
│   ├── status/         # Filterable ResortLiveStatusSheet bottom sheet (with 9-country switcher chips)
│   ├── theme/          # Light & OLED Dark palettes + adaptive telemetry typography
│   ├── tracking/       # Live HUD / Map screen, 6-discipline bar, GPS Diagnostics sheet, Pocket Lock, 10x Simulator
│   └── trim/           # Non-destructive RangeSlider trim screen
└── widget/             # Home Screen 4x2 summary widget & Quick Settings Tile

wear/src/main/java/app/pistelab/wear/
├── data/               # Lockstep WearSyncCodec, WearStandaloneSessionCodec, WearStandaloneStore, WearStandaloneMetricsTracker
├── service/            # WearStandaloneTrackingService (1 Hz GPS FGS + barometer + HR) & WearWatchListenerService
├── tile/               # Glanceable ProtoLayout Wear OS Tile
└── ui/                 # Pure #000000 OLED WearMainScreen (Companion + Standalone Watch Recording)
```

See also:
- [`docs/PRD.md`](docs/PRD.md) – Product requirements & feature delivery status
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) – Architecture, packages & Room data model
- [`docs/SEGMENTATION_ENGINE.md`](docs/SEGMENTATION_ENGINE.md) – Sensor fusion, segmentation, IMU & export algorithms
- [`docs/I18N_SPEC.md`](docs/I18N_SPEC.md) – 12-language localization, SI units, regional piste colors, TTS & SOS tables
- [`docs/SCREENSHOTS.md`](docs/SCREENSHOTS.md) – Full-size UI showcase
- [`docs/IZZYONDROID_SUBMISSION.md`](docs/IZZYONDROID_SUBMISSION.md) – IzzyOnDroid / F-Droid Fastlane metadata checklist & Anti-Features audit

---

## Tech Stack

- **Language & UI:** Kotlin 2.2, Jetpack Compose, Material 3, Type-Safe Compose Navigation
- **DI & Persistence:** Hilt, Room (v1 with schema export), DataStore Preferences, Android Keystore (AES-256-GCM), `ExifInterface`
- **Maps & Networking:** MapLibre Native Android (`13.8.1`), OkHttp 5, Retrofit 3, Kotlinx Serialization, Chrome Custom Tabs, WorkManager, Health Connect (`1.1.0`), Play Billing (`9.2.1`)
- **Release Optimization:** R8 Full Mode code & resource shrinking + Startup Baseline Profile (`androidx.profileinstaller`)
- **Testing:** JUnit 5, Kotlinx Coroutines Test, Robolectric Compose UI Tests (100% offline Gradle-managed SDK 35), `LocalizationIntegrityTest`

---

## Getting Started

### Prerequisites
- Android Studio Ladybug / Meerkat or newer (JDK 17+)
- Android SDK API 36 (`minSdk = 26`, `targetSdk = 36`, `compileSdk = 36`)

### Optional Local Configuration (`local.properties`)
The project compiles and runs **100% out of the box without any API keys** (including maps, weather, OSM pistes, all 9 regional Live Packs, Strava Web Upload, and E2EE live ski groups). Optional overrides can be added to the git-ignored `local.properties` in the project root:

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
PisteLab defines two `distribution` product flavors (`github` default, `play` Google Play compliant). Run Gradle tasks sequentially:

```bash
./gradlew :app:testGithubDebugUnitTest :app:testPlayDebugUnitTest :wear:testDebugUnitTest
./gradlew :app:lintPlayDebug
./gradlew :app:assembleGithubDebug :app:assemblePlayDebug :wear:assembleDebug
./gradlew :app:assembleGithubRelease :app:bundlePlayRelease :wear:assembleRelease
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
- Slovakia Live Pack data: `TMR` (`jasna.sk` / `vt.sk` live lifts, slopes, queue wait times & webcams) · `SlovakHtmlResortStatusParser` (`parksnow.sk`, `rohacespalena.sk`, `bachledka.sk`, `kubinska.sk`, `snowparadise.sk`, `skipark.sk`, `martinky.com`, `oravasnow.sk`, `snowland.sk`, `telgartresort.sk`) · `holidayinfo.sk` (Vrátna Malá Fatra 3-sector live feed: Paseky, Chleb, Poludňový Grúň) · `SHMÚ Open Data` (20 mountain & valley weather stations + 1st–3rd degree official district weather warnings) · `RainViewer` (animated live precipitation radar overlay) · `HZS / Stredisko lavínovej prevencie` (`laviny.sk` EAWS CAAML avalanche bulletins) · Direct resort & Feratel webcams (36 SK cameras)
- Czechia Live Pack data: `Data Hub SkiResort ČERNÁ HORA – PEC` (`data.skiresort.cz/api/v2/`) · `Zdroj dat: www.holidayinfo.cz, (c) Sitour CZ` · `TMR` (`skiareal.cz` / `skijested.cz`) · `ČHMÚ Open Data` (`opendata.chmi.cz` & `produkty.chmi.cz`, CC BY 4.0) · `Horská služba ČR / EAWS` (`static.avalanche.report` CAAMLv6 avalanche bulletins) · Resort status pages (`klinovec.cz`, `dolnimorava.cz`, `lipno.info`, `skijizerky.cz`, `skibila.cz`, `kouty.cz`)
- Austria Live Pack data: `Intermaps Live` (`winter.intermaps.com` / `zillertal.intermaps.com` across 21 Austrian resorts) · `TMR Austria` (`moelltaler-gletscher.at` / `ankogel-ski.at` / `muttereralm.at`) · `GeoSphere Austria Open Data Hub` (`tawes-v1-10min`, CC BY 4.0, 31 alpine stations) · `LWD Tirol` (`static.avalanche.report/weather_stations/stations.geojson`, CC BY 4.0, 266 stations) · `EAWS / ALBINA Austrian Avalanche Warning Services` (`AT-02`..`AT-08`, 141 micro-regions) · `www.foto-webcam.eu`, `Feratel`, `Panomax`, and direct resort webcams
- Germany Live Pack data: `Intermaps Live` (`winter.intermaps.com` across 13 German resorts) · `GermanHtmlResortStatusParser` (`winklmoosalm.de`, `bergbahnen-hindelang-oberjoch.de`, `skigebiet-willingen.de`, `wurmberg-seilbahn.de`, `wendelsteinbahn.de`) · `Lawinenwarndienst Bayern` (`api-la-dok.bayern.de` 20 high-alpine stations & `static.de-by.lawinen-warnung.eu` EAWS CAAMLv6 avalanche bulletins `DE-BY-11`..`DE-BY-60`) · `Deutscher Wetterdienst (DWD)` (`opendata.dwd.de` POI CSV, 13 mountain stations) · `www.foto-webcam.eu`, `Feratel`, and direct resort webcams (40 DE cameras)
- Switzerland Live Pack data: `Intermaps Live` (`winter.intermaps.com` across 16 Swiss resorts) · `SwissNativeResortStatusParser` (Zermatt – Matterhorn, Flims Laax Falera, Adelboden–Lenk, Flumserberg) · `WSL Institute for Snow and Avalanche Research SLF` (`measurement-api.slf.ch` 207 IMIS high-alpine stations & `aws.slf.ch/api/bulletin/caaml/{en,de,fr,it}/json` EAWS CAAMLv6 avalanche bulletins across 133 `CH-*` micro-regions) · `MeteoSwiss / Federal Office of Meteorology and Climatology` (`data.geo.admin.ch` `VQHA80.csv` 160 SwissMetNet 10-min stations) · `Roundshot`, `Feratel`, `Panomax`, `sky-cam.ch`, and official resort webcams (40 CH cameras)
- Italy Live Pack data: `Intermaps Live` (`winter.intermaps.com` across 6 Italian resorts) · `Open Data Hub South Tyrol` (CC0 JSON across 11 Dolomites & South Tyrol resorts, 274 live stations & 81 ski snow points) · `ItalianNativeResortStatusParser` (8 Tier-1 native feeds: Madonna di Campiglio, Ponte di Legno – Tonale, Paganella, Livigno, Bormio, Breuil-Cervinia, La Thuile, Pila) · `MeteoTrentino` (55 Trentino snow fields & weather stations) · `Centro Funzionale Valle d'Aosta` (92 stations up to 3,100 m) · `ARPA Lombardia` (317 active stations / 50 snow sensors) · `ARPA Piemonte` (374 stations / 79 snow sensors) · `Euregio Avalanche Report` (`IT-32-BZ` 29 + `IT-32-TN` 21 = 50 micro-regions) · `AINEVA` (`IT-21`, `IT-23`, `IT-25`, `IT-34`, `IT-36`, `IT-57` = 68 micro-regions) · `Livigno` (`IT-25-SO-LI`) · `Panomax`, `Feratel`, `www.foto-webcam.eu`, and official resort webcams (50 IT cameras)
- Poland Live Pack data: `TMR` (`szczyrkowski.pl`) · `Tatry Super Ski` JSON API · `PKL` (Kasprowy Wierch, Jaworzyna Krynicka, Mosorny Groń, Palenica) · Sudety/Beskidy resort feeds (Zieleniec, Czarna Góra, Szrenica, Karpacz, Słotwiny, Wisła) · `IMGW-PIB Open Data` (37 mountain & valley weather/snow stations) · `TOPR` (`PL-12` Tatry) & `GOPR` (`PL-01`..`PL-03`) EAWS CAAMLv6 avalanche bulletins · Direct resort & mountain webcams (36 PL cameras)
- Slovenia Live Pack data: `SkiResort.info` batch live feed (16 Slovenian resorts) · `ARSO` (`meteo.arso.gov.si`, 24 10-min AMS + Synoptic mountain & snow stations; official EAWS CAAMLv6 avalanche bulletins across 8 `SI-*` micro-regions) · `WhatsUpCams` & `ARSO` live Alpine webcams (46 SI cameras)
- Croatia Live Pack data: `SkiResort.info` batch live feed (6 active Croatian resorts) · `DHMZ` (`vrijeme.hr/hrvatska_n.xml` + `snijeg_n.xml`, 15 hourly mountain weather & daily snow depth stations) · `platak.hr` (`one1.space`) & `WhatsUpCams` live mountain webcams (16 HR cameras)
