# Špecifikácia internacionalizácie a lokalizácie (i18n / l10n)

Tento dokument definuje záväzné pravidlá pre viacjazyčnosť, jednotky, regionálne značenie zjazdoviek, dynamické TTS a globálnu SOS kartu. Všetky pravidlá platia od Míľnika 1.

---

## 1. Podporované jazyky (10 cieľových trhov)

Predvoleným (fallback) jazykom v `res/values/strings.xml` je **angličtina (`en`)**. Ak v niektorom preklade chýba kľúč, Android bezpečne zobrazí anglický text.

| # | Jazyk | BCP-47 | Android priečinok | Cieľový trh / Poznámka |
| :---: | :--- | :--- | :--- | :--- |
| 1 | **English (Default)** | `en` | `res/values/` | Globálny fallback, US, CA, UK, AU, NZ |
| 2 | **Slovenčina** | `sk` | `res/values-sk/` | Primárny lokálny štart (SK) |
| 3 | **Čeština** | `cs` | `res/values-cs/` | Primárny lokálny štart (CZ) |
| 4 | **Polski** | `pl` | `res/values-pl/` | Primárny lokálny štart (PL – Tatry, Krkonoše) |
| 5 | **Deutsch** | `de` | `res/values-de/` | AT, CH, DE (kľúčový alpský trh) |
| 6 | **Français** | `fr` | `res/values-fr/` | FR, CH, CA (Alpy, Quebec) |
| 7 | **Italiano** | `it` | `res/values-it/` | IT, CH (Dolomity, Alpy) |
| 8 | **Español** | `es` | `res/values-es/` | ES (Pyreneje), AR, CL (Andy) |
| 9 | **日本語 (Japanese)** | `ja` | `res/values-ja/` | Japonsko (Hokkaido, Honshu) |
| 10 | **简体中文 (Chinese)** | `zh-CN` | `res/values-zh-rCN/` | Čína (rýchlo rastúci lyžiarsky trh) |

*(Architektonická príprava: po pridaní ďalšieho jazyka ako `values-ko/` alebo RTL jazyka ako `values-ar/` nesmie byť nutný zásah do kódu.)*

### Konfigurácia Per-App Language (Android 8–15+)
Používateľ si môže prepnúť jazyk aplikácie v Nastaveniach nezávisle od jazyka systému:
1. Vytvor `res/xml/locales_config.xml` so zoznamom všetkých 10 BCP-47 kódov a prepoj ho v `AndroidManifest.xml` cez `android:localeConfig="@xml/locales_config"`.
2. Pre spätnú kompatibilitu na Android 8–12 (API 26–32) zaregistruj v `AndroidManifest.xml` `AppLocalesMetadataHolderService` s `autoStoreLocales=true`.
3. Prepínanie jazyka v `SettingsViewModel` vykonávaj výhradne cez `AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))`.

---

## 2. Architektúra textov, `UiText`, `plurals` a RTL

### Pravidlo `UiText` v MVI / ViewModeloch
ViewModely a doménová vrstva **nesmú** nikdy držať preložené reťazce ani závisieť od `Context`. Všetky texty v UI stave prenášaj cez `UiText`:

```kotlin
sealed interface UiText {
    data class DynamicString(val value: String) : UiText
    data class StringResource(@StringRes val resId: Int, val args: List<Any> = emptyList()) : UiText
    data class PluralResource(
        @PluralsRes val resId: Int,
        val quantity: Int,
        val args: List<Any> = emptyList()
    ) : UiText
}
```

### Skloňovanie (`plurals`) a poradie argumentov
- **Žiadne spájanie reťazcov v kóde** (zakázané: `"$count " + getString(...)`).
- Pre každý počítateľný údaj (počet zjazdov, oblúkov, dní, minút) použi `<plurals>`.
  - `sk`, `cs` a `pl` musia definovať kategórie `one`, `few`, `many`, `other` podľa príslušných CLDR pravidiel jazyka.
  - `en`, `de`, `it`, `es` definujú `one`, `other`.
  - `fr` používa `one` pre 0 aj 1, `other` pre 2+.
  - `ja`, `zh-CN` používajú len `other`.
- **Pozičné placeholdery povinné:** Ak má string 2 a viac premenných, vždy používaj indexy (`%1$d`, `%2$s`), pretože slovosled v japončine či nemčine je odlišný od angličtiny/slovenčiny.
  - Príklad (`en`): `<string name="run_header">Run %1$d – %2$s</string>`
  - Príklad (`ja`): `<string name="run_header">第%1$d滑走 – %2$s</string>`
- **Rozťažnosť textov a RTL:**
  - Nemčina a slovenčina bývajú o 30–40 % dlhšie než angličtina. Na veľkých kartách (`LiveTrackingScreen`) a tlačidlách použi `maxLines = 1` + `TextOverflow.Ellipsis` alebo adaptívnu veľkosť písma, aby sa nerozpadol layout.
  - V Jetpack Compose používaj výhradne smerovo neutrálne modifikátory (`start`/`end` namiesto `left`/`right`, `Icons.AutoMirrored` pre šípky).

---

## 3. Pravidlá pre `UnitFormatter` (SI vs. Metrické / Imperiálne)

### Zlaté pravidlo: SI v databáze a doméne
- Celá vrstva `domain/` a všetky Room entity (`SkiSessionEntity`, `TrackPointEntity`, `SessionSegmentEntity`) ukladajú a počítajú **výhradne v SI jednotkách**:
  - Vzdialenosť / výška: `meters` (`Double`)
  - Rýchlosť: `m/s` (`Float`)
  - Sklon: `degrees` (`Float`)
  - Teplota: `°C` (`Float`)
  - Tlak: `hPa` (`Float`)
- Konverzia na používateľské jednotky prebieha **výhradne v prezentačnej vrstve** cez `UnitFormatter` a `UnitPreferences` uložené v DataStore.

### Nastavenie jednotiek (`MeasurementSystem`)
- `SYSTEM_DEFAULT` (predvolené): na API 28+ použije `LocaleData.getMeasurementSystem(ULocale.getDefault())` (fallback: `IMPERIAL` pre krajiny `US`, `LR`, `MM`, inak `METRIC`).
- `METRIC`: `km`, `m`, `km/h`, `°C`
- `IMPERIAL`: `mi`, `ft`, `mph`, `°F`
- Samostatný prepínač pre sklon (`SlopeUnit`): `DEGREES` (`°`) alebo `PERCENT` (`%`, výpočet `tan(Math.toRadians(deg)) * 100`).

### Konverzné konštanty a formátovanie čísel
Všetky čísla sa formátujú cez `NumberFormat.getNumberInstance(activeLocale)` (automaticky rieši desatinnú čiarku `12,4` v SK/DE/FR vs. bodku `12.4` v EN/JA):

| Metrika | SI vstup | `METRIC` výstup | `IMPERIAL` výstup | Presnosť |
| :--- | :--- | :--- | :--- | :--- |
| **Vzdialenosť (celková / zjazd)** | `m` | `m / 1000.0` (`km`); ak `< 1000 m` môže byť `m` | `m / 1609.344` (`mi`) | 2 desatinné miesta (`km`/`mi`), 0 pre `m` |
| **Nadmorská výška / Prevýšenie** | `m` | `m` | `m * 3.28084` (`ft`) | 0 desatinných miest (celé čísla) |
| **Rýchlosť (Live / Detail)** | `m/s` | `mps * 3.6` (`km/h`) | `mps * 2.23694` (`mph`) | Live veľké číslo: 0 des. miest; Detail/Max: 1 des. miesto |
| **Teplota** | `°C` | `°C` | `c * 9f / 5f + 32f` (`°F`) | 0 desatinných miest |
| **Sneženie / Výška snehu** | `cm` / `m` | `cm` (`unit_cm`) | `cm / 2.54` (`in`, `unit_in`) | 0 desatinných miest (1 des. miesto pri `< 10` pre sneženie) |
| **Dátum a čas** | `epochMs` | `DateTimeFormatter.ofLocalizedDate(...)` + 24h/12h podľa `DateFormat.is24HourFormat(context)` | rovnako lokalizované | podľa `Locale` |

---

## 4. Regionálne mapovanie obtiažnosti zjazdoviek (EU vs. US vs. JP)

V databáze (`SessionSegmentEntity.pisteDifficulty`) sa vždy ukladá **surový OSM tag**: `novice`, `easy`, `intermediate`, `advanced`, `expert`, `freeride`, `unknown`.

V UI a na MapLibre mape sa farba aj tvar značky mapujú cez `PisteDifficultyMapper` podľa nastavenia `PisteColorScheme`:
- `AUTO_BY_GPS` (predvolené): vyberie schému podľa GPS polohy strediska (Severná Amerika + AU/NZ -> `NORTH_AMERICA`, Japonsko -> `JAPAN`, zvyšok sveta -> `EUROPE`).
- Manuálny výber v Nastaveniach: `EUROPE` | `NORTH_AMERICA` | `JAPAN`.

### Tabuľka mapovania (farby optimalizované pre OLED čierne pozadie `#000000` + tvar pre farboslepých)

| OSM Tag | `EUROPE` (Alpy, SK, CZ, FR...) | `NORTH_AMERICA` (US, CA, AU, NZ) | `JAPAN` (JP) |
| :--- | :--- | :--- | :--- |
| **`novice`** | Zelený kruh `#22C55E` (FR/ES) / Modrý kruh `#3B82F6` (AT/SK/CZ) | Zelený kruh `#22C55E` | Zelený kruh `#22C55E` |
| **`easy`** | Modrý kruh `#3B82F6` | Zelený kruh `#22C55E` | Zelený kruh `#22C55E` |
| **`intermediate`** | Červený kruh/štvorec `#EF4444` | Modrý štvorec `#3B82F6` | Červený štvorec `#EF4444` |
| **`advanced`** | Čierny diamant `#E5E7EB` (s bielym obrysom na OLED!) | Čierny diamant `#E5E7EB` (biely obrys) | Čierny diamant `#E5E7EB` (biely obrys) |
| **`expert`** | Čierny diamant + `!` `#E5E7EB` | Dvojitý čierny diamant `#E5E7EB` | Dvojitý čierny diamant `#E5E7EB` |
| **`freeride`** | Oranžový prerušovaný kosoštvorec `#F97316` | Oranžovo-čierny trojuholník `#F97316` | Oranžový kosoštvorec `#F97316` |

*Poznámka k OLED kontrastu:* Čierna zjazdovka sa na `#000000` pozadí nesmie vykresliť ako neviditeľná `#000000` – v Dark Mode použi tmavosivú výplň `#1F2937` s ostrým bielym obrysom `#F9FAFB` (prípadne na svetlej mape klasickú `#111827`).

---

## 5. Dynamické hlasové zhrnutie (`VoiceAnnouncer` – TTS)

`VoiceAnnouncer` nesmie mať hardcoded `Locale("sk", "SK")`:

1. **Synchronizácia jazyka:** Pri inicializácii a pri každej zmene jazyka v Nastaveniach získa aktívny jazyk cez `AppCompatDelegate.getApplicationLocales()[0] ?: Locale.getDefault()` a zavolá `tts.setLanguage(activeLocale)`.
2. **Hovorené šablóny v `strings.xml`:** Pre TTS používaj samostatné stringy (oddelené od vizuálnych skratiek), aby syntetizátor vyslovoval celé slová jednotiek a nepovedal „ká em lomka há“:
   - `tts_run_summary_metric` (`en`): `"Run %1$d complete. %2$s kilometers, top speed %3$d kilometers per hour, vertical drop %4$d meters."`
   - `tts_run_summary_metric` (`sk`): `"Zjazd číslo %1$d: %2$s kilometra, maximum %3$d kilometrov za hodinu, klesanie %4$d metrov."`
   - `tts_run_summary_imperial` (`en`): `"Run %1$d complete. %2$s miles, top speed %3$d miles per hour, vertical drop %4$d feet."`
3. **Ošetrenie chýbajúceho hlasového balíka:**
   - Ak `setLanguage()` vráti `LANG_MISSING_DATA` alebo `LANG_NOT_SUPPORTED`:
     - Nevyhadzuj výnimku a neblokuj tracking.
     - Vystav stav `TtsAvailability.MISSING_VOICE_DATA(locale)` pre Nastavenia s tlačidlom, ktoré spustí systémový intent `TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA`.
     - V Nastaveniach ponúkni voliteľný fallback na angličtinu, inak zostane TTS ticho.
4. **AudioFocus:** Vždy žiadaj `AudioFocusRequest` s `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`, `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE` a `CONTENT_TYPE_SPEECH`, a v `UtteranceProgressListener.onDone/onError` focus okamžite uvoľni.

---

## 6. Globálny `EmergencyResolver` (Offline-First SOS)

`EmergencyResolver` beží v čistom Kotline (`domain/engine/`) bez závislosti od siete, aby fungoval aj bez signálu v horách.

### Určenie krajiny
1. **Primárne offline:** Zjednodušené geografické polygóny / presné bounding boxy pre hlavné lyžiarske krajiny (s prioritou presnejších menších regiónov ako Švajčiarsko, Rakúsko, Slovensko, Česko pred väčšími susedmi).
2. **Sekundárne (ak je zariadenie online):** Asynchrónne spresnenie cez Android `Geocoder` (iba na potvrdenie pohraničných oblastí typu Tatry SK/PL alebo Alpy AT/IT/CH).

### Globálna tabuľka čísel Horskej služby

| ISO kód | Krajina | Primárne číslo (Horská služba / Rescue) | Názov služby (lokálny) | Sekundárne tlačidlo |
| :--- | :--- | :---: | :--- | :---: |
| `SK` | Slovensko | **`18300`** | Horská záchranná služba | `112` |
| `CZ` | Česko | **`1210`** | Horská služba ČR | `112` |
| `AT` | Rakúsko | **`140`** | Bergrettung | `112` |
| `IT` | Taliansko | **`118`** | Soccorso Alpino | `112` |
| `CH` | Švajčiarsko | **`1414`** | Rega | `112` |
| `PL` | Poľsko | **`985`** | TOPR / GOPR | `112` |
| `FR` | Francúzsko | **`112`** | PGHM / Secours en montagne | `15` |
| `DE` | Nemecko | **`112`** | Bergwacht | `112` |
| `SI` | Slovinsko | **`112`** | GRZS | `112` |
| `NO`/`SE`/`FI` | Škandinávia | **`112`** | Fjellredning / Emergency | `112` |
| `US` / `CA` | USA / Kanada | **`911`** | Emergency / Ski Patrol Dispatch | `911` |
| `JP` | Japonsko | **`110`** | Police / Mountain Rescue (警察) | `119` |
| `KR` | Južná Kórea | **`119`** | 119 Rescue (119 구조대) | `112` |
| `CN` | Čína | **`110`** | Police / Rescue | `120` |
| `AU` | Austrália | **`000`** | Triple Zero Emergency | `112` |
| `NZ` | Nový Zéland | **`111`** | Emergency / LandSAR | `112` |
| `AR` / `CL` | Argentína / Čile | **`911`** (AR) / **`131`** (CL) | Emergencias / Rescate | `112` |
| `DEFAULT` | Zvyšok sveta | **`112`** | International Emergency | `112` |

### Pravidlá pre `SosScreen`
- Zobrazuje GPS súradnice súčasne v desatinnom formáte (`48.94321° N, 19.59123° E`) aj DMS (`48°56'35.5" N`), nadmorskú výšku **vždy aj v metroch** (ak má používateľ zapnuté `ft`, ukáže napr. `6 430 ft (1 960 m)` pre potreby záchranárov/vrtuľníka) a názov najbližšej zjazdovky z `OsmAreaCacheEntity`.
- Tlačidlo volania spúšťa `Intent.ACTION_DIAL` (otvorí číselník predvyplnený číslom – nevyžaduje citlivé oprávnenie `CALL_PHONE` a bráni nechcenému vytočeniu vo vrecku).

---

## 7. Lokalizácia exportu do Stravy
- Súhrn generovaný do popisu aktivity na Strave používa aktívny jazyk a jednotky aplikácie.
- V Nastaveniach (sekcia Strava) poskytni prepínač **„Popis pre Stravu vždy v angličtine“** (predvolene vypnutý), ak chce lokálny používateľ zdieľať štatistiky s medzinárodnou komunitou na Strave.

---

## 8. Automatické overovanie lokalizácie, Wear OS (`:wear`) a UI regresné testy
- **`LocalizationIntegrityTest`:** Beží pri každom `./gradlew testDebugUnitTest` a prísne kontroluje 100 % paritu kľúčov `<string>` a `<plurals>`, zhodu pozičných placeholderov (`%1$d`, `%2$s`), správne escapovanie apostrofov (`\'`), presné CLDR plural kategórie (`sk`/`cs`/`pl`: `one/few/many/other`, `fr`/`it`/`es`: `one/many/other`, `en`/`de`: `one/other`, `ja`/`zh-CN`: `other`) a zachovanie názvov značiek (`PisteLab`, `Strava`, `SOS`, `GPX`, `OSM`) vo všetkých 10 jazykových balíkoch v `:app`.
- **Wear OS modul (`:wear`):** Udržiava plnú 100 % EN/SK paritu v `wear/src/main/res/values/strings.xml` a `wear/src/main/res/values-sk/strings.xml` vrátane `<plurals>` pre počet čakajúcich samostatných záznamov na synchronizáciu (`wear_pending_sync_count`) a preberá aktívny systém jednotiek (`METRIC`/`IMPERIAL`) a zimnú disciplínu z telefónu alebo systémovej lokalizácie hodiniek (`WearUnitFormatter`).
- **`PisteLabComposeUiTest` (Robolectric Compose UI):** Overuje kľúčové komponenty v **Svetlom aj OLED Tmavom režime** a v dlhých lokalizáciách (`sk`, `de`) — vrátane celodenného *Výškového profilu* bez checkboxov, *Profilu jazdy* s prepínačom `Tep`, dlhých nemeckých/slovenských názvov zjazdoviek bez orezania KPI metrík, *Top zjazdoviek a lanoviek*, *5 HR zón* a *Osobných rekordov*.