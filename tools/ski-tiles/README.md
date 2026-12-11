# PisteLab Ski Vector Tiles Pipeline (`OpenSkiData` → `PMTiles v3` → Cloudflare R2)

This folder contains a reproducible, zero-server data pipeline that converts global OpenSkiData / OpenStreetMap ski pistes, aerialways, and resort areas into a single static **PMTiles v3** vector archive (`pistelab-ski.pmtiles`) streamed directly by PisteLab's native Kotlin HTTP `Range` reader (`PmTilesClient` + `PmTilesInterceptor`).

> **Automatic Zero-Backend Fallback:** If `SKI_PMTILES_URL` is left empty in `local.properties`, PisteLab automatically falls back to **OpenSnowMap Pistes** (`tiles.opensnowmap.org` with fair-use headers and Waymarked Trails fallback) combined with interactive local GeoJSON pistes and lifts from the 30-day `OsmAreaCache`.

---

## 1. Build `pistelab-ski.pmtiles`

### Prerequisites
- **Linux / macOS / WSL2:** [Felt `tippecanoe` >= 2.17](https://github.com/felt/tippecanoe) (`brew install tippecanoe` on macOS, or built from source on Ubuntu/WSL2) + `curl` + `gzip`.
- **Windows PowerShell:** Either WSL2 with `tippecanoe` installed, or Docker Desktop (`ghcr.io/felt/tippecanoe:latest`).

### Run the Build Script

**Linux / macOS / WSL2:**
```bash
chmod +x tools/ski-tiles/build_ski_pmtiles.sh
./tools/ski-tiles/build_ski_pmtiles.sh
```

**Windows PowerShell:**
```powershell
powershell -ExecutionPolicy Bypass -File .\tools\ski-tiles\build_ski_pmtiles.ps1
```

The script downloads `runs.geojson.gz`, `lifts.geojson.gz`, and `ski_areas.geojson.gz` from `https://tiles.openskimap.org/geojson/` and produces `tools/ski-tiles/pistelab-ski.pmtiles` with:
- **Zoom range:** `z6` – `z15`
- **Vector layers:** `runs`, `lifts`, `ski_areas`
- **Preserved Tap-to-Inspect attributes:** `id`, `name`, `ref`, `difficulty`, `piste:difficulty`, `piste:type`, `uses`, `liftType`, `aerialway`, `occupancy`, `capacity`, `length`, `skiAreas`

---

## 2. Host on Cloudflare R2 (Zero Egress Fees)

1. Create an R2 bucket in the Cloudflare Dashboard (e.g. `pistelab-tiles`) and connect a custom public domain (e.g. `tiles.pistelab.app`).
2. Upload the generated archive using [Wrangler CLI](https://developers.cloudflare.com/workers/wrangler/):
   ```bash
   npx wrangler r2 object put pistelab-tiles/pistelab-ski.pmtiles \
     --file tools/ski-tiles/pistelab-ski.pmtiles \
     --content-type application/vnd.pmtiles \
     --cache-control "public, max-age=604800"
   ```
3. Configure **CORS & HTTP Range headers** on the R2 bucket (**Bucket → Settings → CORS Policy**):
   ```json
   [
     {
       "AllowedOrigins": ["*"],
       "AllowedMethods": ["GET", "HEAD"],
       "AllowedHeaders": ["Range", "If-None-Match", "If-Modified-Since"],
       "ExposeHeaders": [
         "Accept-Ranges",
         "Content-Encoding",
         "Content-Length",
         "Content-Range",
         "ETag"
       ],
       "MaxAgeSeconds": 86400
     }
   ]
   ```
4. Verify HTTP `206 Partial Content` range support:
   ```bash
   curl -I -H "Range: bytes=0-126" https://tiles.pistelab.app/pistelab-ski.pmtiles
   ```

---

## 3. Connect PisteLab Android App

Add `SKI_PMTILES_URL` to your local (git-ignored) `local.properties` in the repository root:

```properties
SKI_PMTILES_URL=https://tiles.pistelab.app/pistelab-ski.pmtiles
```

Rebuild the app (`./gradlew assembleDebug`). MapLibre Native will automatically switch from the OpenSnowMap raster overlay to full vector rendering of `runs`, `lifts`, and `ski_areas` with regional difficulty colors (**EU / North America / Japan**), line-placed piste names, lift direction arrows, and offline-cached 64 MB LRU tile storage.

---

## Data Attribution
- Ski pistes & aerialways: `© OpenSkiData` (`CC-BY-SA`) & `© OpenStreetMap contributors` (`ODbL`).
