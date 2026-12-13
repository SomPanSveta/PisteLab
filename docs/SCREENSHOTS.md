# PisteLab — Screenshots & Feature Showcase

Visual walkthrough of the core screens in **PisteLab** (high-contrast OLED Dark UI with localized units and regional piste difficulty symbols).

---

## 1. Live Tracking & Pre-Start Ski Map

<img src="screenshots/01-live-tracking-map.jpg" alt="Live Tracking and Pre-Start Ski Map" width="320" />

- **Alpine / Ski Tour Mode Switcher:** Quickly switch between downhill resort skiing and ski touring (`Skialp`) before starting a session.
- **Interactive 2D/3D Vector Ski Map:** OpenFreeMap winter snow basemap with AWS Terrarium hillshade relief, summit elevations, and color-coded ski pistes & lifts (100% API-key-free).
- **One-Tap Offline Resort Pack (`Save offline`):** Cache vector tiles, DEM elevation data, and local OSM piste/lift geometry for the current valley before heading up the lift.
- **Quick Group Sharing & GNSS Pill:** Top-bar shortcut to end-to-end encrypted live group rooms (*"Where are you?"*) alongside live GPS signal strength (`GPS Strong`) and altitude/accuracy readout.
- **Glove-Friendly Control Dock:** Extra-large primary **Start Ski Session** button flanked by Voice Announcements (`TTS`) and 1-tap offline Mountain Rescue **SOS**.

---

## 2. Session Detail — Overview & Day Efficiency

<img src="screenshots/02-session-overview-efficiency.jpg" alt="Session Detail Overview and Day Efficiency" width="320" />

- **Speed-Gradient Map Header:** Full-day GPS track rendered with a 4-stop speed color gradient (`Slow -> Peak`) and dashed amber lift rides, with quick controls for lift visibility, `2D / 3D` pitch, basemap switcher, recenter, and fullscreen view.
- **Resort & Weather Context:** Automatic resort detection, session time range, historical peak/valley temperatures and wind speed from Open-Meteo, plus 1-tap snow condition tagging.
- **Clean Ski KPIs:** Strictly excludes lift rides from ski distance, vertical drop, net duration, and average ski speed.
- **Day Efficiency Breakdown:** Visualizes how the ski day was spent across **Skiing**, **Lift**, **Queue**, and **Break** states with exact durations and percentages.

---

## 3. Top Pistes & Lifts (with Queue Attribution)

<img src="screenshots/03-top-pistes-and-lifts.jpg" alt="Top Pistes and Lifts with Queue Wait Times" width="320" />

- **Top Pistes:** Aggregates all OSM-matched runs by piste name/number with regional difficulty badges (EU/US/JP), run counts, total distance, and peak speed achieved on each piste.
- **Lifts & Queue Waits:** Groups all lift rides by lift name and automatically attributes preceding `QUEUE -> LIFT` wait segments to each lift, showing both total and average wait times per lift.

---

## 4. Individual Run Detail & Turn Technique Analytics

<img src="screenshots/04-run-detail-turn-technique.png" alt="Run Detail and Turn Technique Analytics" width="320" />

- **Focused Run Highlighting:** Selecting a run isolates and highlights that descent directly on the ski map (`Run #1 focused • Show all`).
- **Run Telemetry:** Displays max/average speed, average/max terrain slope, start-to-finish elevation drop, and segment details.
- **IMU Turn Technique Analytics:** Computes carved turn count, Left vs. Right turn balance and symmetry percentage (`L/R symmetry: 97%`), average turn duration, and peak lateral G-force (`0.90 G`).
- **One-Tap Actions:** Jump straight to the run on the map (**On map**) or launch **Ghost Compare** against another run on the same piste.

---

## 5. Ghost Run Comparison

<img src="screenshots/05-ghost-run-comparison.png" alt="Ghost Run Comparison" width="320" />

- **Same-Piste Side-by-Side Comparison:** Compare any two runs (`Run A` vs. `Run B`) on the same piste or across different days.
- **Shared Elevation Verdict:** Automatically aligns overlapping elevation bands and calculates the exact time advantage (`Run A faster by 7.3 s`) plus peak speed edges for both runs.
- **Elevation-Normalized Speed Profile (5 m Grid):** Interactive drag-to-scrub speed comparison chart highlighting green sectors where Run A leads and red sectors where Run B leads.
