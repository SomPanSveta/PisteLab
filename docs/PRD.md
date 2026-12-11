# PRD: PisteLab – Lyžiarska telemetrická Android aplikácia

## 1. Cieľ, identita a vízia
- **Názov aplikácie:** `PisteLab`
- **Package ID / Namespace:** `app.pistelab.android` (debug verzia: `app.pistelab.android.debug`)
- **Deep-link schéma a doména:** `pistelab://` / `pistelab.app`
- **Vízia:** Natívna Android aplikácia pre alpských lyžiarov (s architektonickou pripravenosťou na skialp), ktorá poskytuje výrazne detailnejšiu telemetriu než Strava a modernejšie UX než Ski Tracks. Kľúčovou hodnotou je presné automatické rozlíšenie čistého lyžovania, lanoviek, čakania v radoch a prestávok, kontextové lyžiarske mapy, hands-free komfort v mraze a bezproblémový export do Stravy aj GPX.
- **Stratégia trhu:** Lokálny štart v strednej Európe (SK, CZ, PL) s plnou globálnou pripravenosťou na 10 svetových lyžiarskych jazykov od Míľnika 1.

---

## 2. Lokalizácia (i18n) a UX princípy pre zimné prostredie
- **Jazyková architektúra (viď `docs/I18N_SPEC.md`):**
  - Predvolený (fallback) jazyk zdrojov v `res/values/strings.xml` je **angličtina (`en`)**.
  - Cieľových 10 jazykov: **`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`**.
  - Prepínanie jazyka priamo v aplikácii (Per-App Language) nezávisle od jazyka systému.
  - Jednotky v databáze a doméne výhradne v SI (`m`, `m/s`, `°C`, `degrees`, `hPa`); v UI prepínateľné **Metrické (`km`, `km/h`, `m`, `°C`)** vs. **Imperiálne (`mi`, `mph`, `ft`, `°F`)** a sklon (`°` vs. `%`).
  - Regionálne mapovanie farieb a tvarov obtiažnosti zjazdoviek (**EU** vs. **Severná Amerika** vs. **Japonsko**) vrátane OLED kontrastu a tvarov pre farboslepých.
- **Vizuálny štýl (OLED High-Contrast Dark Mode):**
  - Moderný Material 3 s predvoleným čisto čiernym OLED pozadím (`#000000`) a vysoko-kontrastnou typografiou s tabuľkovými číslicami (`tnum`) pre čitateľnosť na priamom slnku na snehu a úsporu batérie.
- **Ovládanie v rukaviciach a vo vrecku:**
  - Hlavné akčné tlačidlá (Štart / Pauza / Stop / SOS) s výškou min. `64.dp` a dostatočnými rozostupmi.
  - Ukončenie záznamu chránené dlhým podržaním (**Long Press**) proti nechcenému stlačeniu vo vrecku.
  - Rýchly prehľad a akcie v perzistentnej notifikácii na zamknutej obrazovke; voliteľné pozastavenie/obnovenie hardvérovými tlačidlami hlasitosti.

---

## 3. Metriky a dátové výstupy
Aplikácia počíta a zobrazuje metriky na dvoch úrovniach: **Celý deň (`SkiSession`)** a **Jednotlivý zjazd (`SessionSegment` typu `SKIING`)**.

### Celodenný súhrn
- **Vzdialenosť:** Čistá vzdialenosť lyžovania, vzdialenosť na lanovkách, celková vzdialenosť, rozpad odlyžovaných kilometrov podľa OSM obtiažnosti (modrá / červená / čierna / freeride – regionálne mapované).
- **Čas a efektivita:** Čistý čas lyžovania, čas na lanovkách (`LIFT`), čas prestáty v radoch na lanovku (`QUEUE`), čas prestávok na chate (`IDLE`), celkový čas a percentuálny pomer efektivity dňa.
- **Výška:** Celkové klesanie (vertikálne metre nadol), celkové stúpanie (lanovkou), maximálna a minimálna nadmorská výška.
- **Rýchlosť a sklon:** Maximálna rýchlosť dňa (3-sekundové vyhladenie proti GPS špičkám), priemerná rýchlosť čistého lyžovania (bez lanoviek, radov a mikro-pauz), priemerný a maximálny sklon zjazdoviek (`°` / `%`).
- **Prehľad jázd a dynamika:** Počet platných zjazdov, najdlhší zjazd, najrýchlejší zjazd, najväčšie prevýšenie jedného zjazdu, celkový počet oblúkov a max. bočné preťaženie (G-force).
- **Kontext podmienok:** Teplota na vrchole, teplota v doline, rýchlosť vetra, WMO stav počasia a používateľský štítok povrchu snehu.

### Detail jedného zjazdu (Run)
- Názov zjazdovky a obtiažnosť (po OSM párovaní) alebo poradové číslo zjazdu.
- Čas začiatku a konca, čisté trvanie zjazdu (bez krátkych pauz).
- Dĺžka zjazdu, prevýšenie (štart výška -> cieľ výška), max. a priemerná rýchlosť, priemerný a max. sklon.
- Interaktívny graf: výškový profil prekrytý krivkou rýchlosti.
- Zvýraznenie konkrétneho zjazdu na mape (farebný gradient podľa rýchlosti).
- Technika oblúkov (Fáza 1.5): počet oblúkov, pomer ľavých a pravých oblúkov (symetria v %), priemerné trvanie oblúka, max. bočné preťaženie (G-force).

---

## 4. Kľúčové funkčné moduly

### 4.1 Dátové a analytické funkcie
- **Automatická 4-stavová segmentácia (`SKIING`, `LIFT`, `QUEUE`, `IDLE`):** Fúzia GPS + barometrického výškomera + akcelerometra s hysteréziou a post-processingom (spojenie zastavenej lanovky, krátkej pauzy na trati a odlíšenie čakania v rade od chaty).
- **Orezanie záznamu (Trim):** Nedeštruktívny dvojitý posuvník (RangeSlider) na odrezanie začiatku/konca záznamu s automatickou detekciou zabudnutého vypnutia v aute a okamžitým prepočtom všetkých metrík.
- **Lyžiarska mapa (MapLibre):** Podklady OpenTopoMap + OpenSkiMap (zjazdovky podľa obtiažnosti, lanovky). Zjazdy farebným gradientom podľa rýchlosti, lanovky tenkou prerušovanou sivou čiarou s jednoklikovým prepínačom „Skryť lanovky“.
- **Kontext počasia a snehu:** Automatické dotiahnutie počasia po ukončení záznamu z bezplatného Open-Meteo API (vrchol vs. dolina, vietor, oblačnosť) + jednoklikový výber štítku snehu (*Menčester*, *Ľad / Tvrdý*, *Prašan*, *Rozbitý / Bubre*, *Mokrý / Firn*).
- **Export GPX 1.1 a priamy export do Stravy:**
  - GPX 1.1 so súradnicami, barometrickou výškou (`<ele>`), časom a voľbou *Celý deň* vs. *Len čisté zjazdy* (samostatné `<trkseg>` bez čiar cez lanovky).
  - Strava OAuth 2.0 integrácia, upload aktivity typu `AlpineSki` s predvyplneným súhrnom v popise (v aktívnom jazyku alebo voliteľne vždy po anglicky) a pollingom stavu spracovania.
- **Automatické párovanie tratí a lanoviek (OSM Matching – Fáza 1.5):** Lokálne kešované dáta strediska cez Overpass API (30 dní), priradenie názvov zjazdoviek/lanoviek a rozpad km podľa obtiažnosti.
- **Porovnanie jázd (Ghost Overlay – Fáza 1.5):** Prekrytie dvoch zjazdov na tej istej trati v grafe rýchlosti normalizovanom podľa nadmorskej výšky (os X = nadmorská výška, os Y = rýchlosť) s celkovým časovým rozdielom.
- **Analýza techniky oblúkov (IMU – Fáza 1.5):** Spracovanie akcelerometra a rotačného vektora v pamäti (aktívne len v stave `SKIING`, bez ukladania raw 50 Hz dát do DB) pre počet oblúkov, G-force a ľavo-pravú symetriu.

### 4.2 Komfort a bezpečnosť priamo na svahu
- **Hlasové zhrnutie do slúchadiel / prilby (TTS):**
  - Zapínateľné priamo z `LiveTrackingScreen` aj Nastavení.
  - Pri potvrdenom ukončení platného zjazdu prečíta súhrn v aktívnom jazyku a jednotkách aplikácie (cez Android `TextToSpeech` s `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`, aby iba jemne stlmilo hrajúcu hudbu).
- **Globálna offline SOS karta Horskej služby:**
  - Prístupná jedným kliknutím z `LiveTrackingScreen` aj z notifikácie (vysoko-kontrastná červeno-čierna obrazovka).
  - Zobrazuje GPS súradnice (desatinné aj DMS), nadmorskú výšku vždy aj v metroch, najbližšiu známu zjazdovku z cache a automaticky predvyplní správne lokálne číslo Horskej služby (SK `18300`, CZ `1210`, AT `140`, IT `118`, CH `1414`, PL `985`, US/CA `911`, JP `110`, AU `000`, NZ `111`, iné `112`) + vždy sekundárne tlačidlo `112` (cez `Intent.ACTION_DIAL`).
- **Zdieľanie polohy partie („Kde ste?“) – Fáza 2:**
  - Dočasná skupina na 24 hodín (6-miestny kód / QR kód / deep-link).
  - Živé špendlíky členov partie na lyžiarskej mape s ich stavom (Lyžuje / Lanovka / Rad / Chata), nadmorskou výškou a časom aktualizácie (šetrný sync každých 15–30 s).

---

## 5. Fázovaný rozsah dodávky

### Fáza 1 (MVP – jadro aplikácie, 100 % lokálne + Open-Meteo & Strava)
1. Projektová kostra, Room DB (pripravená na všetky fázy), i18n základ (`en` + `sk`), Per-App Language, `UnitFormatter`, `PisteDifficultyMapper` a OLED Dark Theme.
2. Doménové jadro: `ElevationFilter`, `SegmentationEngine` (`SKIING`, `LIFT`, `QUEUE`, `IDLE`), `MetricsCalculator`, `TrimProcessor` + unit testy.
3. Senzory, adaptívny `TrackingForegroundService` s notifikáciou posledného zjazdu a `LiveTrackingScreen` (vrátane debug simulátora zjazdu).
4. `VoiceAnnouncer` (dynamické TTS), `EmergencyResolver` + `SosScreen`, `OpenMeteoClient` + výber štítku snehu.
5. MapLibre mapa (OpenTopoMap + OpenSkiMap), `SessionDetailScreen`, `TrimSessionScreen` a `HistoryScreen` so sezónnymi štatistikami.
6. `GpxGenerator` (GPX 1.1) a Strava OAuth 2.0 + Upload integrácia.

### Fáza 1.5 (Pro Analytika & Globálna lokalizácia)
1. `OverpassApiClient` + 30-dňová lokálna cache + `OsmPisteMatcher` (názvy zjazdoviek/lanoviek a farebný rozpad obťažností EU/US/JP).
2. `GhostComparator` a `RunCompareScreen` (porovnanie 2 jázd na rovnakej trati).
3. `ImuDataSource` + `TurnAnalyzer` (počet oblúkov, G-force, symetria L/P).
4. Kompletné preklady a `<plurals>` pre zvyšných 8 jazykov (`cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`).

### Fáza 2 (Cloud, Live & Pokročilé rozšírenia – architektonicky pripravené)
- Zdieľanie polohy partie („Kde ste?“) cez `GroupLocationRepository` (Firebase Realtime Database / Supabase).
- Pasívna detekcia tvrdého pádu (náraz > 4.5 G + nehybnosť > 45 s + 30 s odpočet).
- Skialp / Freeride režim (`SKINNING` výšľap na pásoch, VAM m/h, indikátor sklonu > 30°).
- Podpora Bluetooth hrudného pásu (BLE Heart Rate -> `TrackPoint.heartRateBpm` + GPX `gpxtpx:hr`).
- Offline sťahovanie máp strediska v MapLibre.
- Správa výbavy (evidencia km na lyžiach od posledného servisu) a pripínanie fotiek na mapu podľa EXIF.