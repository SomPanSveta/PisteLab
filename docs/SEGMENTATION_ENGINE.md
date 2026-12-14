# Špecifikácia jadra: Fúzia senzorov, segmentácia a analytika (PisteLab `v0.14.0`)

Toto je kľúčová doménová logika aplikácie. Je napísaná v čistom Kotline (`domain/engine/` a `domain/export/`) bez závislosti od Android Frameworku (žiadne `android.*` importy, 100 % pokrytá lokálnymi JUnit 5 testami) a pracuje výhradne v **SI jednotkách** (`m`, `m/s`, `degrees`, `hPa`).

---

## 1. Filtrovanie šumu GPS, geoid, DEM a fúzia nadmorskej výšky (`ElevationFilter`)
Samotná GPS výška v horách kolíše o ±10 až ±20 m a občas môže krátkodobo spadnúť o stovky metrov pri odraze signálu v údolí (multipath).

1. **Odmietnutie zlých GPS bodov:** Ignorujú sa body s `horizontalAccuracyMeters > 25.0f` (okrem prvého fixu) alebo fyzikálne nereálne skoky rýchlosti (`> 50 m/s`, t. j. 180 km/h).
2. **EGM96 Geoid korekcia (`GeoidModel`):** Ak Android neposkytne natívnu MSL výšku (`getMslAltitudeMeters()`), elipsoidálna WGS84 výška sa koriguje lokálnou EGM96 unduláciou.
3. **Ochrana pred výškovými útesmi (Vertical Cliff Rejection) & 3D Speed Guard:**
   - Pre-Kalman detekcia kauzálnych výškových skokov (`max(60 m, dt * 9 m/s)` v live režime; `max(40 m, dt * 12 m/s)` v post-processingu) a brána nezhody voči DEM (`> 80 m`) bránia tomu, aby dočasný prepad GPS výšky prekalibroval výškomer alebo vytvoril falošné klesanie.
   - Výpočet 3D rýchlosti stráži fyzikálny limit vertikálnej zložky (`|vz| <= horiz * tan(55°) + 2 m/s`).
4. **Fúzia s barometrom (`TYPE_PRESSURE`):** Krátkodobé zmeny výšky vychádzajú z hladkého barometra; dlhodobý tlakový drift sa koriguje voči GPS a v post-processingu ukotvuje voči **AWS Terrarium DEM** výlučne na pozemných stavoch (`SKIING`, `QUEUE`, `IDLE` — nikdy počas jazdy vo vzduchu na `LIFT`).
5. **Fallback bez barometra:** Kĺzavý medián + exponenciálne vyhladenie (EMA, `alpha = 0.25`) + DEM ukotvenie v post-processingu.

---

## 2. Kĺzavé okno, 6 zimných disciplín a 5-stavový automat (`SegmentationEngine`)
Stav sa vyhodnocuje z kĺzavého okna posledných **10 sekúnd** (min. 5 bodov) s hysteréziou **5–10 sekúnd**, podporou IMU ZUPT (Zero-Velocity Update pre potlačenie „pavučiny“ GPS driftu pri státí) a vetvením podľa zvolenej zimnej disciplíny (`SkiMode`):

- **Režim A (strediskové disciplíny s lanovkami):** `ALPINE`, `SNOWBOARD`, `TELEMARK` – plná detekcia `SKIING`, `LIFT`, `QUEUE`, `IDLE`.
- **Režim B (ľudskou silou poháňané disciplíny):**
  - `SKITOUR`: rozlišuje výšľap `SKINNING` (`vSpeed > +0.08 m/s`, VAM `m/h`) a zjazd `SKIING`, potláča falošné lanovky.
  - `CROSS_COUNTRY` (Bežky, aktívny pohyb `>= 0.90 m/s`) & `SNOWSHOE` (Snežnice, aktívny pohyb `>= 0.45 m/s`): kontinuálny vytrvalostný režim so sledovaním trvalého stúpania `SKINNING` (`>= 0.07 m/s`), potlačením falošných `LIFT`/`QUEUE` segmentov, miernejším Stage 5 prahom (`>= 100 m` bez nutnosti 25 m klesania) a agregáciou aktívnej vzdialenosti (stúpanie + rovina + klesanie).

| Cieľový stav | Podmienky prechodu | Poznámka |
| :--- | :--- | :--- |
| **IDLE (Prestávka)** | `hSpeed < 0.8 m/s` AND `abs(vSpeed) < 0.15 m/s` počas min. 10 s (alebo IMU ZUPT) | Chata, oddych na svahu, státie mimo nástupu lanovky. |
| **LIFT (Lanovka/Vlek)** | `vSpeed > +0.35 m/s` AND `hSpeed` v rozsahu `1.2 – 8.5 m/s` AND `deltaAlt > +5 m` počas min. 8 s | Pomy, sedačky aj rýchle kabínky (len `ALPINE` / `SNOWBOARD` / `TELEMARK`). |
| **SKINNING (Výšľap)** | Pomalé stúpanie v režimoch `SKITOUR` (`+0.08 m/s`) / `CROSS_COUNTRY` & `SNOWSHOE` (`+0.07 m/s`) | Výpočet výstupovej rýchlosti **VAM (`m/h`)** a nastúpaných metrov. |
| **SKIING (Zjazd / Aktívna jazda)** | (`vSpeed < -0.40 m/s` AND `hSpeed > 1.8 m/s`) OR (`hSpeed > 4.5 m/s` AND `vSpeed <= +0.15 m/s`), resp. vytrvalostný pohyb pri `CROSS_COUNTRY`/`SNOWSHOE` | Pokrýva zjazdy, ploché traverzy aj kontinuálny pohyb na bežkách/snežniciach. |
| **QUEUE (Rad na lanovku)** | `IDLE` bezprostredne pred `LIFT` v okruhu `<= 100 m` od nástupu lanovky (20 s – 40 min) | Rozlišuje čakanie pri turnikete od prestávky v chate (len disciplíny s lanovkami). |

### Hraničné prípady v post-processingu a živá ochrana
- **Zastavenie lanovky uprostred jazdy:** `LIFT -> IDLE (< 120 s) -> LIFT` sa zlúči do jednej súvislej jazdy lanovkou.
- **Mikro-pauza počas zjazdu:** `SKIING -> IDLE (< 45 s) -> SKIING` zostáva jedným zjazdom (`runNumber`), ale čas státia sa nezapočítava do čistého času ani priemernej rýchlosti.
- **Minimálne kritérium platného zjazdu:** Pre zjazdové disciplíny celkové klesanie **>= 25 m** A dĺžka **>= 150 m**; pre vytrvalostné disciplíny (`CROSS_COUNTRY`, `SNOWSHOE`) dĺžka **>= 100 m**.
- **Živá aj post-processing detekcia jazdy autom (`LiveCarDriveDetector`):** Dlhé úseky `> 55 km/h` (live `>= 90 s` pri `< 4 %` sklone) / `> 65 km/h` (post-processing `> 60 s`) spätne označia začiatok jazdy autom (`suggestedTrimEndTimeMs`) a spustia živé upozornenie „Zastaviť a orezať“.
- **Live Piste & Lift HUD (`LivePisteMatcher` + `LiveCurrentRunTracker`):** Real-time priradenie najbližšej OSM zjazdovky (`<= 45 m`) alebo lanovky (`<= 55 m`) s anti-flicker hysterézou a priebežným meraním aktuálneho zjazdu (prevýšenie, dĺžka, max. rýchlosť, `DAY BEST`).
- **Samostatný záznam z hodiniek Wear OS (`WearStandaloneSessionIngester`):** Hodinky ukladajú surový 1 Hz GPS + barometer + tep v odolnom NDJSON/CSV formáte a po GZIP prenose cez Wearable Data Layer telefón aplikuje kompletnú Physics v2 pipeline (`GeoidModel` + AWS Terrarium DEM + `TrimProcessor` + OSM/počasie).

---

## 3. Metriky (`MetricsCalculator`), Trim (`TrimProcessor`) a Analytika dňa
- **Čistá vzdialenosť lyžovania:** Súčet 3D vzdialeností výlučne v segmentoch `SKIING` (mimo mikro-pauzy).
- **Prevýšenie (Peak-to-Trough Directional Hysteresis):** Sledovanie klesania a stúpania cez smerovú hysteréziu (`DirectionalHysteresisTracker`) eliminuje akumuláciu 1 Hz výškového šumu.
- **Max. rýchlosť:** Maximum z vyhladenej **3-sekundovej rýchlosti** výlučne v segmentoch `SKIING` s fyzikálnou ochranou proti jednobodovým GPS špičkám.
- **Nedeštruktívny Trim (`TrimProcessor`):** Uloží `trimStartTimeMs` / `trimEndTimeMs` a prepočíta všetky segmenty a štatistiky bez mazania pôvodných bodov.
- **Top zjazdovky & lanovky (`DayPisteAndLiftSummaryCalculator`):** Agreguje opakované jazdy na rovnakej zjazdovke (počet, km, max. rýchlosť) a priraďuje bezprostredné `QUEUE -> LIFT` segmenty k príslušnej lanovke (celkové aj priemerné čakanie).
- **Tepové zóny (`HeartRateZoneCalculator`):** Klasifikuje vzorky tepu do 5 zón (Z1–Z5 podľa max. HR) a oddeľuje priemerný tep počas `SKIING` vs. regeneráciu na `LIFT`.
- **Osobné rekordy (`SeasonStatsCalculator`):** Počíta sezónne súhrny aj all-time *Personal Bests* (max. rýchlosť, najdlhšia jazda, najväčší deň, najstrmší sklon, top stredisko).

---

## 4. Export a Import: GPX 1.1 & Binárny `.fit`
- **GPX 1.1 export (`GpxGenerator`):**
  - Zapisuje `<ele>` (`fusedAltitudeMeters`), `<time>` (ISO-8601 UTC), natívne PisteLab rozšírenia (`<pistelab:mode>`, `<pistelab:segmentType>`, `<pistelab:speed>`, `<pistelab:accuracy>`, `<pistelab:pressure>`) a Garmin `TrackPointExtension v2` (`<gpxtpx:hr>`, `<gpxtpx:speed>`) vrátane Strava `<type>` pre všetkých 6 disciplín.
  - Režimy *Celý deň* alebo *Len čisté zjazdy* (samostatný `<trkseg>` pre každý zjazd).
- **GPX import (`GpxParser`):**
  - Uprednostňuje natívne `<pistelab:speed>` / `<gpxtpx:speed>`, obnovuje `<pistelab:mode>` a aplikuje bránu presnosti `<pistelab:accuracy> <= 25 m`.
  - Pri chýbajúcej rýchlosti používa 2D Haversine okno s minimálnym rozostupom **`>= 1.0 s`** na potlačenie subsekundového GPS šumu a následný priechod cez celý `TrimProcessor` + Terrarium DEM + odložené `WorkManager` obohatenie.
- **Natívny binárny `.fit` import a export (`FitParser` / `FitGenerator`):**
  - Čistý Kotlin kodér a dekodér Garmin/Wahoo FIT 1.0/2.0 (little/big-endian, developer polia, komprimované timestampy, enhanced altitude/speed, HR, mapovanie `sport` 13/14/12/35 + `sub_sport` 0/37 pre všetkých 6 disciplín), podporovaný aj v dávkovom (multi-file) importe s 60 s detekciou duplicít.

---

## 5. Analýza techniky oblúkov (`TurnAnalyzer` – IMU)
- `ImuDataSource` zapína `TYPE_LINEAR_ACCELERATION` a `TYPE_ROTATION_VECTOR` (~25–50 Hz) **výhradne** počas stavu `SKIING` (a vypína ich v Endurance Mode).
- V pamäti transformuje akceleráciu do svetovej horizontálnej roviny, aplikuje dolnopriepustný filter (~1.5 Hz) a deteguje oblúky cez zmenu znamienka priečneho zrýchlenia (`>= 0.25 G`, trvanie `0.6 – 8.0 s`).
- Do databázy sa ukladajú iba 1-sekundové špičky `lateralG` a agregované štatistiky zjazdu (`turnCount`, `leftTurnCount`, `rightTurnCount`, `turnSymmetryPct`, `avgTurnDurationSec`, `maxLateralG`).

---

## 6. Párovanie zjazdoviek (`OsmPisteMatcher`), Ghost Compare & EXIF Fotky
- **OSM Matching (`OverpassApiClient` + `OsmPisteMatcher`):** 30-dňová cache strediska s dotiahnutím `way["piste:type"="downhill"]`, `way["aerialway"]` aj rodičovských relácií `route=piste|ski` pre plné názvy zjazdoviek (`14 Familienabfahrt`) + tolerancia `<= 35 m` (zjazdovky, min. 40 % bodov) a `<= 25 m` (lanovky).
- **Ghost Compare (`GhostComparator`):** Normalizácia dvoch jázd na spoločný výškový interval po **5 m** krokoch s interpoláciou rýchlosti, časovej delty a GPS súradníc pre sektorovú mapu.
- **EXIF Fotky (`SessionPhotoMatcher`):** Prioritne umiestňuje fotku podľa EXIF GPS súradníc (`<= 2.5 km` od trasy), prípadne podľa najbližšieho časového bodu trasy (`<= 15 min`).

---

## 7. Šifrované skupiny (`GroupRoomCrypto`), TTS a Globálny SOS (`EmergencyResolver`)
- **E2EE skupiny (`GroupRoomCrypto`):** 6-znakový jednoznačný kód miestnosti (`ABCDEFGHJKMNPQRSTUVWXYZ23456789`), odvodená SHA-256 relay téma (`pistelab-grp-<24 hex>`) a **AES-256-GCM** šifrovanie každého GPS paketu (náhodný 96-bit IV + 128-bit auth tag).
- **Spúšťač TTS:** Aktivuje sa raz pri ukončení platného zjazdu (`SKIING -> LIFT / QUEUE` alebo po 20 s v `IDLE`) podľa `docs/I18N_SPEC.md`.
- **Globálny offline `EmergencyResolver`:** Offline mapovanie GPS súradníc na lokálne čísla Horskej služby podľa `docs/I18N_SPEC.md` (sekundárne spresnenie cez Android `Geocoder`).
