# PRD: PisteLab – Zimná telemetrická Android aplikácia (`v0.22.0`)

## 1. Cieľ, identita a vízia
- **Názov aplikácie:** `PisteLab`
- **Package ID / Namespace:** `app.pistelab.android` (debug verzia: `app.pistelab.android.debug`)
- **Deep-link schéma a doména:** `pistelab://` (`pistelab://tracking`, `pistelab://history`, `pistelab://settings`, `pistelab://sos`, `pistelab://group/{code}`, `pistelab://forecast`, `pistelab://resort`) / `pistelab.app`
- **Vízia:** Natívna Android & Wear OS aplikácia pre 6 zimných disciplín (Alpské lyžovanie, Snowboard, Telemark, Skialp, Bežky, Snežnice), ktorá poskytuje výrazne detailnejšiu telemetriu než Strava a modernejšie UX než Ski Tracks. Kľúčovou hodnotou je presné automatické rozlíšenie čistého lyžovania/jazdy, výšľapu, lanoviek, čakania v radoch a prestávok, 100 % bezplatné lyžiarske mapy bez API kľúčov, 10-dňová horská predpoveď snehu, Prieskumník strediska a živý stav lanoviek/zjazdoviek, samostatný GPS záznam na hodinkách Wear OS, automatická cloudová záloha bez účtu (SAF/WebDAV), end-to-end šifrované zdieľanie polohy skupiny a bezproblémový import/export GPX, FIT a Strava.
- **Stratégia trhu:** Lokálny štart v strednej Európe a Alpách (SK, CZ, AT, PL) s plnou globálnou podporou 10 svetových lyžiarskych jazykov.

---

## 2. Lokalizácia (i18n) a UX princípy pre zimné prostredie
- **Jazyková architektúra (viď `docs/I18N_SPEC.md`):**
  - Predvolený (fallback) jazyk zdrojov v `res/values/strings.xml` je **angličtina (`en`)**.
  - Plne podporovaných 10 jazykov: **`en`, `sk`, `cs`, `pl`, `de`, `fr`, `it`, `es`, `ja`, `zh-CN`**.
  - Prepínanie jazyka priamo v aplikácii (Per-App Language) nezávisle od jazyka systému.
  - Jednotky v databáze a doméne výhradne v SI (`m`, `m/s`, `°C`, `degrees`, `hPa`); v UI prepínateľné **Metrické (`km`, `km/h`, `m`, `°C`)** vs. **Imperiálne (`mi`, `mph`, `ft`, `°F`)** a sklon (`°` vs. `%`).
  - Regionálne mapovanie farieb a tvarov obtiažnosti zjazdoviek (**EU** vs. **Severná Amerika** vs. **Japonsko**) vrátane vysokého kontrastu a tvarov pre farboslepých.
- **Vizuálny štýl (Svetlý aj OLED High-Contrast Tmavý režim):**
  - Moderný Material 3 s podporou **Svetlého**, **Tmavého OLED (`#000000`)** aj **Systémového** režimu a vysoko-kontrastnou typografiou s tabuľkovými číslicami (`tnum`) a voliteľnou mierkou písma (`S` / `M` / `L`).
- **Ovládanie v rukaviciach a vo vrecku:**
  - Hlavné akčné tlačidlá (Štart / Pauza / Stop / SOS) s výškou min. `64.dp`.
  - Ukončenie záznamu chránené dlhým podržaním (**Long Press**) + **Pocket Touch Lock** proti nechcenému dotyku vo vrecku.
  - Ovládanie zo zamknutej obrazovky (perzistentná notifikácia), voliteľná pauza/obnovenie dvojstlačením tlačidiel hlasitosti, **Home Screen 4×2 Widget** a **Quick Settings dlaždica**.

---

## 3. Metriky a dátové výstupy
Aplikácia počíta a zobrazuje metriky na troch úrovniach: **Sezóna / Osobné rekordy**, **Celý deň (`SkiSession`)** a **Jednotlivý zjazd (`SessionSegment` typu `SKIING`)**.

### Sezóna a Osobné rekordy (`HistoryScreen`)
- Sezónny filter (Všetky sezóny / konkrétna zima), filter režimu (`Alpské` / `Skialp`) a filter podľa strediska.
- Rozbaľovacia karta **Osobné rekordy (Personal Bests):** top rýchlosť, najdlhší jednotlivý zjazd, deň s najväčším klesaním, najstrmší sklon a najčastejšie stredisko s preklikom priamo na deň.

### Celodenný súhrn (`SessionDetailScreen`)
- **Vzdialenosť a zjazdovky:** Čistá vzdialenosť lyžovania, vzdialenosť na lanovkách, rozpad kilometrov podľa OSM obtiažnosti a karta **Top zjazdovky a lanovky** (počet zjazdov, km, max. rýchlosť na zjazdovke + počet jázd a celkové/priemerné čakanie v rade pre každú lanovku).
- **Čas a efektivita:** Čistý čas lyžovania, čas výšľapu (`SKINNING`), čas na lanovkách (`LIFT`), čas v radoch (`QUEUE`), prestávky (`IDLE`) a percento aktívneho lyžovania.
- **Výška a profil:** Celkové klesanie a stúpanie (Peak-to-Trough hysterézia), max./min. nadmorská výška a celodenný **Výškový profil** na záložke *Analýza*.
- **Rýchlosť, sklon a tep:** Maximálna rýchlosť (3-sekundové vyhladenie), priemerná rýchlosť čistého lyžovania, priemerný/max. sklon, a pri pripojenom BLE hrudnom páse **5 tepových zón (Z1–Z5)** vrátane porovnania priemerného tepu pri lyžovaní vs. na lanovke.
- **Kontext podmienok a spomienky:** Historické hodinové počasie (Open-Meteo: vrchol/dolina, vietor), štítok povrchu snehu, priradená výbava (lyže/snowboard) a **EXIF fotky dňa** pripnuté na mape aj použiteľné v **Ski Karte**.

### Detail jedného zjazdu (`Runs`)
- Názov a číslo zjazdovky z OSM (`14 Familienabfahrt`) + obtiažnosť (regionálne mapovaná) a prípadný odznak osobného rekordu (PR).
- Čisté trvanie (bez krátkych pauz), dĺžka, prevýšenie, max./priemerná rýchlosť, priemerný/max. sklon.
- Interaktívny **Profil jazdy** (výška + rýchlosť + voliteľná krivka tepu `Tep` pri zázname HR) so synchronizovaným prehrávaním na mape.
- **Technika oblúkov (IMU):** počet oblúkov, pomer ľavých a pravých oblúkov (symetria v %), priemerné trvanie oblúka, max. bočné preťaženie (G-force).

---

## 4. Kľúčové funkčné moduly

### 4.1 Dátové, mapové a analytické funkcie
- **Automatická 5-stavová segmentácia (`SKIING`, `SKINNING`, `LIFT`, `QUEUE`, `IDLE`):** Fúzia GPS (EGM96) + barometer + AWS Terrarium DEM + IMU ZUPT s ochranou proti výškovým útesom a detekciou zabudnutého vypnutia v aute.
- **Nedeštruktívny Trim (`TrimSessionScreen`):** Dvojitý `RangeSlider` so živým náhľadom na mape a okamžitým prepočtom metrík.
- **100 % bezplatné lyžiarske mapy (MapLibre Native):** OpenFreeMap zimné vektorové štýly (`WINTER_LIGHT`, `WINTER_DARK`), Satelitná (Esri), Klasická OSM, 3D tieňovanie reliéfu (AWS Terrarium), prepínač `2D / 3D`, OpenSkiData PMTiles / OpenSnowMap zjazdovky, Tap-to-Inspect a 1-klik offline balíky strediska. Miniatúry v Histórii a Ghost Compare využívajú svetlý horský **OpenTopoMap** + zjazdovky (OpenSnowMap / lokálne OSM).
- **Porovnanie jázd (`GhostComparator` & `RunCompareScreen`):** Prekrytie dvoch jázd v 5 m výškovej mriežke + sektorová mapa zvýrazňujúca rýchlejšie úseky (zelená vs. červená).
- **Import / Export / Záloha:** Hromadný import `.gpx` a natívnych binárnych `.fit` súborov (Garmin/Wahoo) s detekciou duplicít; bezstratový GPX 1.1 export; asistovaný 1-klik **Strava Web Upload** (z Detailu aj z Histórie `⋮`) + voliteľný Strava OAuth 2.0 API upload; kompletná záloha a merge obnova celej sezóny do `.zip`.

### 4.2 Komfort, skupina a bezpečnosť na svahu
- **Živé zdieľanie polohy skupiny („Kde ste?“):** Dočasná 24-hodinová miestnosť bez registrácie či vlastného servera — **end-to-end šifrovaná (AES-256-GCM)** synchronizácia cez HTTPS relay (`ntfy.sh`, s voliteľným `GROUP_SYNC_URL`), 6-znakový kód, QR kód, `pistelab://group/{code}` deep link, živá mapa celej skupiny a piny priamo na hlavnej mape.
- **Hlasové zhrnutie (TTS):** Dynamické hlásenie po zjazde v aktívnom jazyku a jednotkách s `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`.
- **Globálna offline SOS karta Horskej služby:** Automatické lokálne číslo záchranky podľa GPS (SK `18300`, CZ `1210`, AT `140`, IT `118`, CH `1414`, PL `985`, US/CA `911`, JP `110`, fallback `112`), DD + DMS súradnice, výška vždy aj v metroch a `ACTION_DIAL`.
- **Cold-Weather Endurance Mode & Živá GNSS diagnostika:** Režim šetrenia batérie v mraze + zobrazenie počtu satelitov a duálnej frekvencie L1+L5.

---

## 5. Stav dodávky (`v0.22.0`)

| Fáza / Modul | Stav | Poznámka |
| :--- | :---: | :--- |
| **UX & Glove-Ergonomics zjednodušenie (`v0.22.0`, `A1`–`A4`)** | **Hotové** | 4 rozbaľovacie skupiny Nastavení (*Mapa a zobrazenie*, *Záznam, hodinky a bezpečnosť*, *Záloha, offline a integrácie*, *Aplikácia, aktualizácie a podpora*), jednotný spodný hárok **Vrstvy mapy** (iba 3 tlačidlá v rukaviciach na mape: *Vycentrovať, Vrstvy, Celá obrazovka*), okamžité vyhľadávanie v 114 strediskách s pripnutými obľúbenými a naposledy zobrazenými na začiatku (Live Status aj Predpoveď snehu), a 1-klik Pre-Start obrazovka s kompaktným pilom *Disciplína a výbava* |
| **Fáza 1 (MVP jadro, senzory, mapa, TTS, SOS, GPX, Strava)** | **Hotové** | Vrátane bezplatného asistovaného Strava Web Uploadu |
| **Fáza 1.5 (OSM Matching, Ghost Compare, IMU oblúky, 10 jazykov)** | **Hotové** | Vrátane sektorovej mapy a `LocalizationIntegrityTest` |
| **6 zimných disciplín (`SkiMode`)** | **Hotové** | Alpské, Snowboard, Telemark, Skialp, Bežky, Snežnice (engine, GPX, FIT, Strava, Health Connect, UI) |
| **BLE hrudný pás (`0x180D`), HR krivka a 5 HR zón** | **Hotové** | Natívny skener, auto-reconnect, live `♥ BPM`, Z1–Z5 |
| **Offline mapy strediska + offline DEM + WorkManager sync** | **Hotové** | 1-klik balík strediska + odložené obohatenie |
| **Správa výbavy (Gear Locker) & servisné pripomienky** | **Hotové** | Evidencia km a voskovania/brúsenia hrán pre 8 kategórií výbavy |
| **EXIF fotky na mape a v Ski Karte** | **Hotové** | Pripnutie podľa EXIF GPS alebo času |
| **Natívny `.fit` import/export, batch import & `.zip` záloha sezóny** | **Hotové** | Garmin/Wahoo `.fit` + bezstratový merge restore |
| **Automatická cloudová záloha (SAF / WebDAV + WorkManager)** | **Hotové** | Google Drive súbor, synchronizovaný priečinok (3 kópie), šifrovaný HTTPS WebDAV, Wi-Fi-only |
| **10-dňová horská predpoveď snehu (Open-Meteo)** | **Hotové** | Nočné vs. denné sneženie (`cm`/`in`), prašanový alert, hranica 0 °C, vietor na vrchole, 2h offline cache |
| **Prieskumník strediska (`Resort Explorer` – dokončenie zjazdoviek %)** | **Hotové** | Sezónne aj celkové % zjazdených tratí/lanoviek, mapa dokončenia, odznaky v Sezónnom pase |
| **Živý stav lanoviek a zjazdoviek (`Live Status` overlay + sheet + radar + čakacie doby)** | **Hotové** | 113 zabudovaných SK+CZ+AT+DE+CH+IT zdrojov (Intermaps Live, ODH South Tyrol CC0, Swiss & Italian Native, TMR, SkiResort Data Hub v2 s OSM Way ID párovaním, SK/CZ/DE HTML/JSON, Vrátna `holidayinfo.sk`), farebné čakacie doby pri dolných staniciach lanoviek + tip na najrýchlejšiu lanovku, animovaný zrážkový radar (`RainViewer`), filter `All / SK / CZ / AT / DE / CH / IT`, OSM tagy, Open-Meteo vietor |
| **Slovakia Live & Pro Pack (15/15 živých SK stredísk, SHMÚ výstrahy, zrážkový radar, čakacie doby & Chopok Juh/Sever Guard)** | **Hotové** | 15/15 (100 %) živých SK stredísk (4 TMR: Jasná, TL, ŠP, SS + 10 SK HTML/JSON + Vrátna Malá Fatra 3 sektory Paseky/Chleb/Poludňový Grúň cez `holidayinfo.sk`), 20 staníc SHMÚ Open Data + oficiálne okresné výstrahy SHMÚ 1.–3. stupňa pre všetkých 15 SK stredísk, animovaný zrážkový radar (`RainViewer`) na mape, farebné odznaky čakania na lanovky (`0–5m`/`6–15m`/`15m+`) + tip najrýchlejšej lanovky, Chopok Sever ↔ Juh Link Guard & upozornenie na poslednú lanovku (`15:30`) s haptikou na telefóne aj hodinkách Wear OS, HZS `laviny.sk` CAAML XML (`SK-01`..`SK-08`) a 36 živých webkamier |
| **Czechia Live Pack (`SK + CZ` regionálne živé zdroje: Data Hub + TMR + ČHMÚ + HS ČR)** | **Hotové** | 11 zabudovaných CZ live zdrojov (SkiResort Černá hora – Pec Data Hub v2 s OSM Way ID, Špindlerův Mlýn, Ještěd, Klínovec, Dolní Morava, Lipno, Tanvaldský Špičák, Bílá), 24 horských staníc ČHMÚ Open Data, lavínové bulletiny HS ČR / EAWS (`CZ-04`/`CZ-06`/`CZ-07`), 12 CZ predvolieb a živé webkamery |
| **Austria Live Pack (`SK + CZ + AT` regionálne živé zdroje: Intermaps + TMR AT + GeoSphere + LWD Tirol + 7-spolkový EAWS/ALBINA)** | **Hotové** | 24 rakúskych stredísk — všetkých 24 so živým stavom lanoviek/tratí (21 Intermaps Live JSON + 3 TMR AT: Mölltaler Gletscher, Ankogel, Muttereralm), 31 alpských staníc GeoSphere Austria (`tawes-v1-10min`) + 266 staníc LWD Tirol (`HS`/`HSD24`), lavínové bulletiny EAWS/ALBINA pre 7 spolkových krajín (`AT-02`..`AT-08`, 141 mikroregiónov), 35+ overených webkamier (`foto-webcam.eu` 16:9, Feratel, Panomax, TMR) |
| **Germany Live Pack (`SK + CZ + AT + DE` regionálne živé zdroje: Intermaps + DE HTML + LWD Bayern + DWD Open Data + EAWS `DE-BY`)** | **Hotové** | 18 nemeckých stredísk — všetkých 18 so živým stavom lanoviek/tratí (13 Intermaps Live JSON + 5 SSR HTML cez `GermanHtmlResortStatusParser`: Winklmoosalm-Steinplatte, Oberjoch, Willingen, Wurmberg, Wendelstein), 33 oficiálnych staníc (20 LWD Bayern 10-min + 13 DWD Open Data POI CSV), lavínové bulletiny Lawinenwarndienst Bayern EAWS CAAMLv6 (`DE-BY-11`..`DE-BY-60`, 10 mikroregiónov DE/EN) a 40 overených webkamier (`foto-webcam.eu`, Feratel, strediskové) |
| **Switzerland Live Pack (`SK + CZ + AT + DE + CH` regionálne živé zdroje: Intermaps + Swiss Native + SLF IMIS + MeteoSwiss + WSL SLF EAWS)** | **Hotové** | 20 švajčiarskych stredísk — všetkých 20 so živým stavom lanoviek/tratí (16 Intermaps Live JSON + 4 natívne zdroje cez `SwissNativeResortStatusParser`: Zermatt – Matterhorn, Flims Laax Falera, Adelboden–Lenk, Flumserberg), 367 oficiálnych staníc (207 vysokohorských SLF IMIS + 160 MeteoSwiss 10-min SwissMetNet + denná výška/nový sneh), lavínové bulletiny WSL SLF Davos EAWS CAAMLv6 (`aws.slf.ch`, 133 `CH-*` mikroregiónov v EN/DE/FR/IT) a 40 binárne overených webkamier (Roundshot, Feratel, Panomax, `sky-cam.ch`, strediskové) |
| **Italy Live Pack (`SK + CZ + AT + DE + CH + IT` regionálne živé zdroje: Intermaps + ODH CC0 + Italian Native + 1 000+ staníc + Euregio/AINEVA/Livigno EAWS)** | **Hotové** | 25 talianskych stredísk — všetkých 25 so živým stavom lanoviek/tratí (6 Intermaps Live JSON + 11 Open Data Hub South Tyrol CC0 JSON + 8 natívnych zdrojov cez `ItalianNativeResortStatusParser`), 1 000+ oficiálnych alpských staníc (ODH South Tyrol + MeteoTrentino: 274 staníc + 81 snehových bodov + 55 snehových polí; Centro Funzionale Valle d'Aosta: 92 staníc; ARPA Lombardia: 317 staníc / 50 snehových senzorov; ARPA Piemonte: 374 staníc / 79 snehových senzorov), lavínové bulletiny EAWS CAAMLv6 pre 119 mikroregiónov (Euregio `IT-32-BZ`/`IT-32-TN` 50 + AINEVA `IT-21`/`IT-23`/`IT-25`/`IT-34`/`IT-36`/`IT-57` 68 + Livigno `IT-25-SO-LI`), 50 binárne overených webkamier (2 na stredisko; celkovo 200+ webkamier) a filter `All / SK / CZ / AT / DE / CH / IT` (114 predvolieb, 113 live zdrojov) |
| **Home Screen Widget (4×2) & Quick Settings dlaždica** | **Hotové** | Ovládanie v rukaviciach priamo z plochy/lišty |
| **Živé E2EE skupiny v2 („Kde ste?“) – 4. karta navigácie** | **Hotové** | AES-256-GCM sync, Meet-up Pin s kompasom, 1-klik statusy, denný rebríček, odznak aktívnej miestnosti |
| **Interaktívna diagnostika GPS a signálu (`GpsSignalDetailSheet`)** | **Hotové** | GNSS satelity, L1+L5, `dB-Hz`, konštelácie, zdroj výšky, barometer, BLE/Wear/Group stav |
| **In-App 1-Tap APK Self-Updater & IzzyOnDroid pripravenosť** | **Hotové** | SHA-256 overenie, inštalátor v aplikácii, duálny phone+wear CI pipeline, Fastlane bez `dependenciesInfo` |
| **Zlučovanie rozdelených dní & post-recording úprava strediska/výbavy/disciplíny** | **Hotové** | Atomická Room transakcia, prepočet metrík, úprava v Histórii aj Detaile |
| **Živá detekcia jazdy autom (Auto-Stop / Auto-Trim)** | **Hotové** | Reálny detektor, notifikácia a banner „Zastaviť a orezať“ / „Pokračovať“ |
| **Animovaný 2D/3D Replay Flyover & 9:16 MP4 export videa** | **Hotové** | Interaktívny 2D/3D prelet dňa aj zjazdu + `MediaCodec`/`MediaMuxer` MP4 export |
| **Sezónny pas (Season Passport), mapa stredísk, kalendár & CSV export** | **Hotové** | Mesačné grafy čistých km, mapa stredísk s % dokončenia, zimný kalendár a RFC 4180 CSV |
| **Android Health Connect Sync** | **Hotové** | Idempotentný zápis tréningov pre 6 disciplín, vzdialenosti, kalórií, výšky a HR + Auto-sync |
| **Živý Piste & Lift HUD + metriky aktuálnej jazdy** | **Hotové** | Real-time OSM priradenie s hysterézou, denný rekord (`DAY BEST`), notifikácia aj Wear OS |
| **Úvodný Onboarding & OEM ochrana batérie/GPS** | **Hotové** | 3-krokový sprievodca, stav optimalizácie batérie a návody pre Xiaomi/Samsung/Huawei/OnePlus/vivo |
| **Android 12+ Splash Screen & Material You monochromatická ikona** | **Hotové** | `core-splashscreen` (Svetlý `#F8FAFC` / OLED `#000000`) + `ic_launcher_monochrome` |
| **Wear OS samostatný GPS záznam (`:wear`), Companion, dlaždica & tep** | **Hotové** | `standalone="true"`, 1 Hz GPS + barometer + tep bez telefónu, GZIP auto-ingest cez Data Layer, OLED UI + Tile |
| **Pasívna detekcia tvrdého pádu (Fall Detection)** | **Mimo rozsahu** | Zámerne vylúčené na želanie používateľa |
