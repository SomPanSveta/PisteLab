# Antigravity Playbook a fázovaný plán promptov (PisteLab)

## Globálne pravidlá kódovania pre AI agenta (Gemini 4 Carbon)
*(Zhodné s `.agent/rules/pistelab-rules.md`)*

1. **Zdroj pravdy (SSOT):** Pred implementáciou akejkoľvek funkcie si vždy prečítaj `docs/PRD.md`, `docs/ARCHITECTURE.md`, `docs/SEGMENTATION_ENGINE.md` a `docs/I18N_SPEC.md`. Názvy entít, stĺpcov a doménových tried musia presne zodpovedať špecifikácii.
2. **Identita projektu:** Názov aplikácie je `PisteLab`. Namespace a `applicationId` sú `app.pistelab.android` (debug suffix `.debug`). Deep-link schéma je `pistelab://`, doména `pistelab.app`.
3. **Žiadne zástupné implementácie:** Píš čistý, produkčný Kotlin kód bez `TODO` a prázdnych tiel metód (jedinou výnimkou sú rozhrania označené ako Fáza 2).
4. **Prísne i18n pravidlá:**
   - Kód, názvy tried, premenných, databázových stĺpcov a komentáre píš výhradne **po anglicky**.
   - **Zákaz hardcoded používateľských textov v UI a ViewModeloch.** Všetky texty musia ísť cez `UiText` a XML zdroje.
   - Predvolený súbor `res/values/strings.xml` je **vždy v angličtine (`en`)**. Pri každej novej obrazovke súbežne dopĺňaj preklad do `res/values-sk/strings.xml` (plný 10-jazykový balík podľa `docs/I18N_SPEC.md`: `en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`).
   - Používaj `<plurals>` pre počítateľné podstatné mená a pozičné placeholdery (`%1$d`, `\%2$s`) pri 2+ argumentoch.
5. **SI jednotky v jadre, lokalizácia v UI:**
   - `domain/` a Room entity ukladajú a počítajú **výhradne v SI jednotkách** (`m`, `m/s`, `°C`, `degrees`, `hPa`) a surových OSM tagoch obtiažnosti.
   - Konverzie (`km`/`mi`, `m`/`ft`, `km/h`/`mph`, `°C`/`°F`, EU/US/JP farby tratí) vykonávaj iba v UI vrstve cez `UnitFormatter` a `PisteDifficultyMapper` s `NumberFormat` podľa aktívneho `Locale`.
6. **Čistá doménová vrstva:** Balík `domain/` nesmie importovať žiadne triedy z `android.*`, aby všetky algoritmy bežali ako rýchle lokálne JUnit testy.
7. **Compose, OLED a RTL hygiena:** Používaj `start`/`end` (nikdy `left`/`right`), `Icons.AutoMirrored`, `maxLines` + `TextOverflow.Ellipsis` proti dlhším prekladom, čisto čierne OLED pozadie `#000000` a min. `64.dp` primárne tlačidlá pre rukavice.
8. **Povinné overenie po každom míľniku:** Pred ukončením úlohy vždy spusti `./gradlew testDebugUnitTest lintDebug assembleDebug` a oprav všetky chyby.

---

## Pracovný rytmus v Antigravity
1. Každý míľnik otváraj v **novej konverzácii** (čistý kontext, model **Gemini 4 Carbon**, režim **Planning**).
2. Pred vykonaním zmien skontroluj Carbonov *Implementation Plan*.
3. Po zelenom builde a testoch otestuj APK na emulátore/telefóne (`./gradlew installDebug`) a urob čistý **Git commit**.

---

## Postupnosť promptov (Míľniky)

### Míľnik 1 [HOTOVO]: Základ projektu, i18n kostra, OLED téma a Room DB
- Gradle Kotlin DSL + Version Catalog, `app.pistelab.android`, `locales_config.xml` (10 jazykov), `UiText`, `UnitFormatter`, `PisteDifficultyMapper`, OLED Dark Theme, navigačný skelet, Room DB (všetky 4 entity + export schémy), Hilt DI a úvodné unit testy.

---

### Míľnik 2: Jadro algoritmu (`domain/engine/`) + Syntetický generátor a Unit Testy
> Prompt pre Carbon:
> „Prečítaj si `docs/SEGMENTATION_ENGINE.md`, `docs/ARCHITECTURE.md` a existujúce modely v `domain/model/SkiDomainModels.kt`.
> Implementuj čistú doménovú logiku v `domain/engine/` bez akýchkoľvek `android.*` importov (všetky výpočty v SI):
> 1. `ElevationFilter`: odmietnutie zlých GPS bodov (`accuracy > 25f`, rýchlosť `> 50 m/s`), komplementárny filter pre fúziu barometra + GPS (`alpha = 0.02`) a fallback bez barometra (kĺzavý medián + EMA `alpha = 0.25`).
> 2. `SegmentationEngine`: real-time stavový automat (10 s okno, hysterézia pre `SKIING`, `LIFT`, `IDLE`) a post-processing pipeline: detekcia `QUEUE` (čakanie v rade do 100 m pred nástupom `LIFT`), spojenie zastavenej lanovky (`IDLE < 120 s`), spojenie krátkej pauzy počas zjazdu (`IDLE < 45 s`, čas pauzy sa nezapočíta do čistého času/rýchlosti), ignorovanie krátkeho protisvahu (`< 15 m` / `< 15 s`), filter platného zjazdu (`elevationLoss >= 25 m` a `distance >= 150 m`) a detekcia zabudnutého vypnutia v aute (`hSpeed > 18 m/s`, `abs(slopeDeg) < 4°`, `> 60 s` -> `suggestedTrimEndTimeMs`).
> 3. `MetricsCalculator`: 3D čistá vzdialenosť lyžovania, 3 s vyhladená max. rýchlosť, priemerná rýchlosť zjazdu, sklony a agregácie pre celú session aj jednotlivé segmenty.
> 4. `TrimProcessor`: nedeštruktívne orezanie podľa `trimStartTimeMs` a `trimEndTimeMs` s kompletným prepočtom segmentov a metrík.
> 5. `SyntheticSkiDayGenerator` + komplexná sada JUnit 5 testov overujúca všetky vyššie uvedené scenáre (vrátane barometra vs. GPS-only a orezania jazdy autom).
> Spusti `./gradlew testDebugUnitTest lintDebug assembleDebug` a over, že všetky testy prechádzajú.“

---

### Míľnik 3: Senzory, Foreground Service, Live Tracking UI, TTS, SOS karta a Počasie
> Prompt pre Carbon:
> „Prečítaj si `docs/PRD.md`, `docs/ARCHITECTURE.md`, `docs/SEGMENTATION_ENGINE.md` a `docs/I18N_SPEC.md`.
> Implementuj živý tracking a svahové funkcie MVP:
> 1. `LocationDataSource` (`FusedLocationProviderClient` s adaptívnym vzorkovaním: 1 s `SKIING`, 2 s `LIFT`, 5 s dlhšie `IDLE`), `BarometerDataSource` (`TYPE_PRESSURE`) a `TrackingForegroundService` (`FOREGROUND_SERVICE_TYPE_LOCATION`) s perzistentnou lokalizovanou notifikáciou (aktuálny stav, štatistika posledného zjazdu, akcia na otvorenie SOS karty).
> 2. `LiveTrackingScreen` v Jetpack Compose (OLED Dark Mode): obrovská aktuálna rýchlosť (`tnum`), stavový odznak (Lyžujem/Lanovka/Rad/Pauza), čisté km, klesanie, max. rýchlosť, počet jázd, indikátor GPS presnosti, rýchly prepínač hlasového zhrnutia (TTS), výrazné SOS tlačidlo, rukavicové tlačidlá (`>= 64.dp`) a **Long-Press Stop**.
> 3. `VoiceAnnouncer`: Android `TextToSpeech` dynamicky synchronizovaný s `AppCompatDelegate.getApplicationLocales()`, samostatné hovorené šablóny v EN a SK pre Metric aj Imperial, `AudioFocus` ducking a ošetrenie chýbajúceho hlasového balíka (`ACTION_INSTALL_TTS_DATA`).
> 4. `EmergencyResolver` v `domain/engine/` (globálna offline tabuľka čísel Horskej služby podľa `docs/I18N_SPEC.md` s unit testami pre súradnice Jasnej, Špindlu, Zakopaného, Zillertalu, Dolomitov, Zermattu, Aspenu a Niseka) + vysoko-kontrastná `SosScreen` (súradnice DD + DMS, duálna výška vždy aj v metroch, `Intent.ACTION_DIAL` pre lokálnu HS aj `112`).
> 5. `OpenMeteoClient` (Retrofit/OkHttp bez API kľúča): pri ukončení záznamu uloží teplotu na vrchole a v doline, vietor a WMO kód do `SkiSessionEntity` + dialóg na jednoklikový výber štítku snehu.
> 6. **Debug Simulátor (iba v `debug` builde):** prepínač „Simulovať lyžiarsky deň“ v Nastaveniach, ktorý kŕmi `TrackingForegroundService` zrýchleným syntetickým zjazdom z `SyntheticSkiDayGenerator`, aby sa dal otestovať live tracking, notifikácie a TTS priamo v interiéri.
> Doplň všetky EN a SK texty do `strings.xml` a spusti `./gradlew testDebugUnitTest lintDebug assembleDebug`.“

---

### Míľnik 4: Lyžiarska mapa (MapLibre), Detail dňa, Trim UI a História
> Prompt pre Carbon:
> „Integruj MapLibre Native Android SDK s rastrovým/vektorovým podkladom OpenTopoMap + vrstvou OpenSkiMap (s vlastným HTTP `User-Agent: PisteLab-Android/1.0`).
> 1. `SessionDetailScreen`:
>    - interaktívna lyžiarska mapa so zjazdami vykreslenými farebným gradientom podľa rýchlosti, lanovkami prerušovanou sivou čiarou a prepínačom „Skryť lanovky“,
>    - celodenné metriky (čisté km, čas lyžovania/lanoviek/radov/chaty, pomer efektivity, počasie + štítok snehu, klesanie, max. a priemerná rýchlosť, sklony),
>    - interaktívny profilový graf nadmorskej výšky a rýchlosti (Vico alebo vlastný Compose `Canvas`),
>    - zoznam všetkých zjazdov s možnosťou rozkliku na detail zjazdu a zvýraznenia konkrétneho zjazdu na mape,
>    - ak existuje `suggestedTrimEndTimeMs` (detekcia auta), zobraz nenásilný banner s tlačidlom „Orezať záznam“.
> 2. `TrimSessionScreen`: dvojitý posuvník (`RangeSlider`) s náhľadom na mape a okamžitým prepočtom metrík cez `TrimProcessor` (nedeštruktívne uloženie).
> 3. `HistoryScreen`: plný zoznam záznamov s filtráciou podľa sezóny a kartou sezónnych štatistík (dni na lyžiach, čisté km, vertikálne metre, osobné rekordy).
> Doplň EN a SK reťazce (vrátane `<plurals>`) a over `./gradlew testDebugUnitTest lintDebug assembleDebug`.“

---

### Míľnik 5: GPX 1.1 Export a Strava OAuth 2.0 integrácia
*(Pred spustením vlož `STRAVA_CLIENT_ID` a `STRAVA_CLIENT_SECRET` do `local.properties` – callback domain `pistelab.app`.)*
> Prompt pre Carbon:
> „Implementuj exporty podľa `docs/PRD.md`, `docs/SEGMENTATION_ENGINE.md` a `docs/I18N_SPEC.md`:
> 1. `GpxGenerator` (čistý Kotlin v `domain/` alebo `data/export/` + unit testy validujúce XML štruktúru): GPX 1.1 (`creator="PisteLab Android"`), `<ele>` z `fusedAltitudeMeters`, ISO-8601 UTC `<time>`, voľba „Celý deň“ vs. „Len čisté zjazdy“ (každý zjazd ako samostatný `<trkseg>`), zdieľanie cez Android `FileProvider` / Share Sheet.
> 2. `StravaAuthManager`: OAuth 2.0 cez Chrome Custom Tabs s deep-link callbackom `pistelab://strava/callback`, načítanie `STRAVA_CLIENT_ID` a `STRAVA_CLIENT_SECRET` z `BuildConfig` (cez `local.properties`), bezpečné uloženie tokenov a automatický refresh expirovaného access tokenu.
> 3. `StravaUploadManager`: multipart upload GPX súboru ako aktivity typu `AlpineSki` s automaticky generovaným súhrnom v popise (rešpektuje prepínač v Nastaveniach „Popis pre Stravu vždy v angličtine“), polling stavu spracovania na Strave a uloženie výsledného `stravaActivityId` do `SkiSessionEntity`.
> 4. Prepojenie/odpojenie Strava účtu na `SettingsScreen` a exportné tlačidlá na `SessionDetailScreen`.
> Over `./gradlew testDebugUnitTest lintDebug assembleDebug`.“

---

### Míľnik 6 (Fáza 1.5): OSM Párovanie tratí, Ghost Overlay a IMU Analýza oblúkov
> Prompt pre Carbon:
> „Implementuj Pro Analytiku (Fáza 1.5) podľa `docs/SEGMENTATION_ENGINE.md`, `docs/ARCHITECTURE.md` a `docs/I18N_SPEC.md`:
> 1. `OverpassApiClient` + `OsmAreaCacheRepository` + `OsmPisteMatcher`: po skončení záznamu (alebo manuálne z detailu dňa) stiahni a zakešuj zjazdovky/lanovky strediska na 30 dní, priraď segmentom `featureName`, surový `pisteDifficulty` a `osmFeatureId`, vypočítaj rozpad vzdialenosti podľa obťažnosti a zobraz ho na `SessionDetailScreen` cez `PisteDifficultyMapper` (EU/US/JP farby a tvary).
> 2. `GhostComparator` (v `domain/engine/` + JUnit testy) a `RunCompareScreen`: umožni zvoliť 2 zjazdy (z toho istého dňa alebo histórie na rovnakom `osmFeatureId` / prekrývajúcej sa trase) a zobraz prekrytý graf rýchlosti podľa nadmorskej výšky (krok 5 m) s celkovým časovým rozdielom.
> 3. `ImuDataSource` a `TurnAnalyzer` (v `domain/engine/` + JUnit testy): aktivuj `TYPE_LINEAR_ACCELERATION` a `TYPE_ROTATION_VECTOR` výhradne v stave `SKIING`, v pamäti počítaj ľavé/pravé oblúky, symetriu v % a max. bočné G-force (do `TrackPointEntity` ukladaj iba 1 s špičku `lateralG`), zobraz výsledky v detaile zjazdu.
> Over `./gradlew testDebugUnitTest lintDebug assembleDebug`.“

---

### Míľnik 6.5 (Globálna lokalizácia): Plný 10-jazykový balík
> Prompt pre Carbon:
> „Podľa `docs/I18N_SPEC.md` doplň kompletné, prirodzené a terminologicky správne lyžiarske preklady pre všetkých zvyšných 8 jazykov na základe `res/values/strings.xml` (EN) a `res/values-sk/strings.xml` (SK):
> `values-cs/`, `values-pl/`, `values-de/`, `values-fr/`, `values-it/`, `values-es/`, `values-ja/`, `values-zh-rCN/`.
> Dodrž presné CLDR pravidlá `<plurals>` pre každý jazyk (najmä rozdiely `sk`/`cs` vs. `pl` vs. `fr` vs. `ja`/`zh-CN`), pozičné placeholdery (`%1$d`, `\%2$s`) a prirodzené hovorené TTS šablóny pre Metric aj Imperial.
> Spusti `./gradlew lintDebug testDebugUnitTest assembleDebug` a over, že Android Lint nehlási žiadne chýbajúce kľúče, zlé formátovacie placeholdery ani chýbajúce plural kategórie.“

---

### Míľnik 7 (Fáza 2): Zdieľanie polohy partie („Kde ste?“)
*(Pred spustením vlož `google-services.json` z Firebase projektu.)*
> Prompt pre Carbon:
> „Implementuj modul `GroupLocationSharing` za existujúcim rozhraním `GroupLocationRepository` pomocou Firebase Realtime Database (s 24-hodinovou automatickou expiráciou miestností).
> 1. Obrazovka `GroupScreen`: vytvorenie dočasnej dennej skupiny (6-miestny kód + generátor QR kódu + zdieľateľný deep-link `pistelab://group/{code}`), pripojenie cez kód alebo sken QR kódu, prezývka a prepínač aktívneho zdieľania.
> 2. Šetrná synchronizácia polohy a stavu (`SKIING`/`LIFT`/`QUEUE`/`IDLE`, nadmorská výška, timestamp) každých 20 sekúnd z `TrackingForegroundService` (iba ak je používateľ v aktívnej skupine).
> 3. Vykreslenie živých špendlíkov členov partie na MapLibre mape (na `LiveTrackingScreen` aj samostatnej mapovej záložke).
> 4. Priprav súbor `firebase/database.rules.json` so Security Rules chrániacimi súkromie miestností.
> Doplň lokalizáciu a over `./gradlew testDebugUnitTest lintDebug assembleDebug`.“