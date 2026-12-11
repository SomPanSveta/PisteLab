# Špecifikácia jadra: Fúzia senzorov a klasifikácia segmentov (PisteLab)

Toto je najkritickejšia doménová logika aplikácie. Musí byť napísaná v čistom Kotline (`domain/engine/`) bez závislosti od Android Frameworku (žiadne `android.*` importy, 100 % pokrytá lokálnymi JUnit testami) a pracovať výhradne v **SI jednotkách** (`m`, `m/s`, `degrees`, `hPa`).

---

## 1. Filtrovanie šumu GPS a fúzia nadmorskej výšky (`ElevationFilter`)
Samotná GPS výška v horách skáče o ±10 až ±20 m, čo kazí výpočet prevýšenia aj detekciu lanovky.

1. **Odmietnutie zlých GPS bodov:** Ignorovať body s `horizontalAccuracyMeters > 25.0f` (okrem prvého fixu) alebo nereálne skoky rýchlosti (`> 50 m/s`, t. j. 180 km/h).
2. **Výpočet výšky s barometrom (ak zariadenie má `TYPE_PRESSURE`):**
   - Z relatívnej zmeny tlaku počítame zmenu výšky (`deltaAltBaro`) barometrickou rovnicou.
   - Použijeme komplementárny filter (Complementary Filter):
     - Krátkodobé zmeny berieme z barometra (extrémne hladké a presné na decimetre).
     - Dlhodobý drift tlaku počasia pomaly korigujeme voči GPS výške s nízkou váhou (`alpha = 0.02`, iba ak je dobrá GPS presnosť).
3. **Fallback bez barometra:** Kĺzavý medián + exponenciálne vyhladenie (EMA, `alpha = 0.25`) nad GPS výškou.

---

## 2. Kĺzavé okno pre klasifikáciu (Sliding Window)
Stav neurčujeme z jedného bodu, ale z kĺzavého okna posledných **10 sekúnd** (min. 5 bodov):
- `deltaAlt` = `fusedAltitude(now) - fusedAltitude(t - 10s)`
- `vSpeed` = `deltaAlt / dt` (vertikálna rýchlosť v m/s)
- `hSpeed` = priemerná horizontálna rýchlosť v okne (m/s)
- `slopeDeg` = `atan2(abs(deltaAlt), horizontalDistance)` v stupňoch

---

## 3. Stavový automat (Real-Time State Machine s hysteréziou)
Aby nedochádzalo k rýchlemu prepínaniu stavov na nerovnostiach, prechod do nového stavu vyžaduje splnenie podmienky po dobu **aspoň 5–10 sekúnd** (hysterézia):

| Cieľový stav | Podmienky prechodu | Poznámka |
| :--- | :--- | :--- |
| **IDLE (Prestávka)** | `hSpeed < 0.8 m/s` (cca 2,9 km/h) AND `abs(vSpeed) < 0.15 m/s` počas min. 10 s | Státie v rade na lanovku, chata, oddych na svahu. |
| **LIFT (Lanovka/Vlek)** | `vSpeed > +0.35 m/s` AND `hSpeed` v rozsahu `1.2 – 8.5 m/s` (4–30 km/h) AND `deltaAlt > +5 m` počas min. 8 s | Pokrýva pomalé pomy, 4/6-sedačky aj rýchle kabínky (do ~7 m/s). |
| **SKIING (Zjazd)** | (`vSpeed < -0.40 m/s` AND `hSpeed > 1.8 m/s`) OR (`hSpeed > 4.5 m/s` AND `vSpeed <= +0.15 m/s`) počas min. 5 s | Druhá vetva pokrýva ploché prejazdové cesty (traverzy) a dojazdy k lanovke. |

### Ošetrenie špeciálnych hraničných prípadov (Edge Cases – Post-processing)
- **Zastavenie lanovky uprostred jazdy:** Ak bol stav `LIFT`, prejde do `IDLE` na menej ako **120 sekúnd** a hneď pokračuje v `LIFT`, pri post-processingu sa tieto úseky spoja do jednej súvislej jazdy lanovkou.
- **Krátke zastavenie počas zjazdu (čakanie na parťáka / úprava okuliarov):** Ak je medzi dvoma `SKIING` segmentmi `IDLE` kratší ako **45 sekúnd** (konfigurovateľné), segmenty zostávajú logicky súčasťou jedného zjazdu (`runNumber`), ale čas státia sa **nezapočítava** do čistého času lyžovania ani do priemernej rýchlosti zjazdu.
- **Krátky protisvah na zjazdovke:** Ak zjazd obsahuje krátke vybehnutie do kopca (< 15 výškových metrov alebo < 15 sekúnd), nesmie rozbiť zjazd na lanovku.
- **Minimálne kritérium platného zjazdu:** Segment `SKIING` sa považuje za samostatný započítaný zjazd (`runNumber != null`), len ak má celkové klesanie **>= 25 výškových metrov** A dĺžku **>= 150 metrov**. Kratšie presuny (napr. z parkoviska k pokladni) sa klasifikujú ako presun/`IDLE` a nezvyšujú počet jázd.
- **Detekcia zabudnutého vypnutia v aute (Auto-warning):** Ak aplikácia deteguje dlhšiu jazdu vysokou rýchlosťou (`hSpeed > 18 m/s` / 65 km/h) pri takmer nulovom alebo premenlivom sklone (`abs(slopeDeg) < 4°`) po dobu > 60 sekúnd, vráti odporúčaný časový bod `suggestedTrimEndTimeMs` na orezanie (Trim).

---

## 4. Výpočet metrík (`MetricsCalculator`) a Trim logika (`TrimProcessor`)
- **Čistá vzdialenosť lyžovania:** Súčet 3D vzdialeností (`sqrt(dHoriz^2 + dAlt^2)`) iba pre po sebe idúce páry bodov patriace do segmentov typu `SKIING` (mimo mikro-pauzy).
- **Max. rýchlosť:** Počítaná ako maximum z vyhladenej **3-sekundovej rýchlosti** (zabraňuje falošným GPS špičkám typu 142 km/h pri krátkom výpadku signálu).
- **Priemerná rýchlosť zjazdu:** Čistá vzdialenosť lyžovania delená čistým časom lyžovania (bez `LIFT`, `QUEUE` a `IDLE`, vrátane vylúčenia krátkych mikro-pauz v zjazde).
- **Trim funkcia (`TrimProcessor`):** Nedeštruktívna – nezmazáva pôvodné body z databázy, ale uloží `trimStartTimeMs` a `trimEndTimeMs`, na základe čoho `SegmentationEngine` a `MetricsCalculator` znova prepočítajú všetky segmenty a denné štatistiky iba z bodov v tomto rozsahu.

---

## 5. Formát GPX 1.1 exportu
- Štandardný `<gpx version="1.1" creator="PisteLab Android">`.
- Každý `<trkpt lat="..." lon="...">` obsahuje `<ele>` (použiť `fusedAltitudeMeters`), `<time>` (ISO-8601 UTC).
- Rozšírenie `<extensions>` pre vlastné metadáta (typ segmentu) a v Fáze 2 `<gpxtpx:TrackPointExtension><gpxtpx:hr>`.
- Režim exportu **Len čisté zjazdy**: každý platný zjazd typu `SKIING` zapísať ako samostatný `<trkseg>`, aby sa na mape v externých nástrojoch nespájali priamky cez lanovky.

---

## 6. Detekcia čakania v rade na lanovku (`QUEUE`)
Rozlíšenie medzi radom a chatou prebieha v post-processingu (a orientačne aj v real-time po 2. jazde na tej istej lanovke):
1. Vyhľadaj každý segment typu `IDLE`, po ktorom bezprostredne nasleduje segment typu `LIFT`.
2. Ak má tento `IDLE` segment celkovú plochu pohybu (bounding box) do polomeru **100 metrov** od štartovacieho bodu nasledujúcej lanovky (`LIFT.startPoint`) A celkové trvanie v rozsahu **20 sekúnd až 40 minút**:
   - Ak sa používateľ počas tohto intervalu pomaly posúval vpred smerom k štartu lanovky (`avgSpeed` v rozsahu `0.05 – 0.8 m/s`) alebo stál priamo v zóne nástupu (`distanceToLiftStart <= 60 m`), preklasifikuj tento úsek (alebo jeho záverečnú časť v okruhu 60–100 m) z `IDLE` na **`QUEUE`**.
3. Dlhšie státie v chate (> 15 minút bez posúvania sa k turniketu, alebo vzdialenosť > 100 m od nástupu) zostáva vždy `IDLE`.

---

## 7. Analýza techniky oblúkov (`TurnAnalyzer` – IMU)
Aby nedošlo k zahlteniu databázy ani batérie:
- **Vzorkovanie:** `ImuDataSource` zapína `TYPE_LINEAR_ACCELERATION` a `TYPE_ROTATION_VECTOR` (cca 25–50 Hz) **výhradne** počas stavu `SKIING`. V stavoch `LIFT`, `QUEUE` a `IDLE` sú senzory odregistrované.
- **Neukladáme raw 50 Hz dáta do SQLite.** V pamäti beží iba priebežný filter:
  1. Pomocou `TYPE_ROTATION_VECTOR` transformuj akceleráciu zo súradnicového systému telefónu (vo vrecku bundy môže byť otočený akokoľvek) do horizontálnej roviny (svetový rámec) a z GPS azimutu (`bearingDeg`) vypočítaj priečnu zložku zrýchlenia (`lateralAccel`, vpravo = kladná, vľavo = záporná).
  2. Aplikuj dolnopriepustný filter (Low-Pass, cutoff ~1.5 Hz), čím odstrániš vibrácie z ľadu a bubnov.
  3. **Detekcia oblúka:** Prechod cez nulu (`zero-crossing`) so zmenou znamienka `lateralAccel`, kde špička oblúka prekročí prah `>= 0.25 G` a trvanie je v rozsahu `0.6 s – 8.0 s`.
  4. Započítaj `leftTurnCount` vs. `rightTurnCount`, vypočítaj `turnSymmetryPct = (1.0f - abs(L - R) / (L + R)) * 100f` a maximum `maxLateralG`. Do `TrackPointEntity` zapisuj iba 1-sekundovú špičku `lateralG`.

---

## 8. Párovanie zjazdoviek a lanoviek (`OsmPisteMatcher`)
1. Po ukončení dňa skontroluj `OsmAreaCacheEntity` pre bounding box dňa (+ 300 m rezerva). Ak chýba alebo je starší než 30 dní, stiahni cez Overpass API prvky:
   - `way["piste:type"="downhill"]` (tagy: `name`, `piste:name`, `ref`, `piste:difficulty`)
   - `way["aerialway"~"cable_car|gondola|chair_lift|drag_lift|t-bar|platter|magic_carpet"]` (tagy: `name`, `ref`, `aerialway`)
2. Pre každý `SKIING` segment odober vzorku bodov (každý 5. bod) a spočítaj vzdialenosť k lomovým čiaram (polylines) zjazdoviek.
   - Zjazdovka s najvyšším podielom bodov vo vzdialenosti `<= 35 m` (minimálne 40 % bodov segmentu) vyhráva a zapíše sa do `featureName`, `pisteDifficulty` (surový OSM tag) a `osmFeatureId`.
   - Ak menej ako 40 % bodov leží na vyznačenej trati, označ segment ako `pisteDifficulty = "freeride"`.
3. Rovnaká logika pre `LIFT` segmenty proti `aerialway` geometriám (tolerancia `<= 25 m`).

---

## 9. Porovnanie dvoch jázd (`GhostComparator`)
Pre porovnanie zjazdu A a zjazdu B:
1. Nájdi spoločný výškový interval: `topAlt = min(A.maxAlt, B.maxAlt)` až `bottomAlt = max(A.minAlt, B.minAlt)`.
2. Rozdeľ interval na pevné výškové kroky (napr. každých **5 výškových metrov**).
3. Pre každý výškový krok interpoluj rýchlosť a uplynutý čas od `topAlt` pre jazdu A aj jazdu B.
4. Výstupom je zoznam párov `(altitude, speedA, speedB, deltaTimeSec)`, z ktorého Compose vykreslí dve prekryté krivky a vypočíta celkový časový rozdiel v sekundách.

---

## 10. Spúšťač TTS a Globálny SOS (`EmergencyResolver`)
- **Spúšťač TTS:** Aktivuje sa raz pri potvrdenom ukončení platného zjazdu (`elevationLoss >= 25 m`, `distance >= 150 m`) pri prechode `SKIING -> LIFT` alebo `SKIING -> QUEUE` (prípadne po 20 s v `IDLE`). Lokalizácia jazyka, jednotiek a `AudioFocus` ducking sa riadia podľa `docs/I18N_SPEC.md` (Sekcia 5).
- **Globálny offline `EmergencyResolver`:** Prioritne vyhodnocuje krajinu offline z GPS súradníc (s presnými prioritnými oblasťami pre Alpy a strednú Európu, sekundárne spresnenie cez Android `Geocoder` ak je online). Kompletná globálna tabuľka čísel Horskej služby (SK `18300`, CZ `1210`, AT `140`, IT `118`, CH `1414`, PL `985`, US/CA `911`, JP `110`, AU `000`, NZ `111`, fallback `112`) je záväzne definovaná v `docs/I18N_SPEC.md` (Sekcia 6).