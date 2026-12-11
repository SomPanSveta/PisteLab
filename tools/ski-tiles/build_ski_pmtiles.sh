#!/usr/bin/env bash
# ==============================================================================
# PisteLab — Reproducible OpenSkiData -> PMTiles v3 Vector Tile Pipeline
# ==============================================================================
# Downloads the latest cleaned OpenSkiData GeoJSON dumps (runs, lifts, ski_areas)
# and builds a single HTTP-Range-optimized PMTiles v3 archive (z6..z15) for
# Cloudflare R2 / S3 static hosting.
#
# Requirements:
#   - curl, gzip
#   - Felt tippecanoe >= 2.17 (native .pmtiles output)
#     OR tippecanoe + go-pmtiles CLI (`pmtiles convert`)
# ==============================================================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
WORK_DIR="${WORK_DIR:-$SCRIPT_DIR/.work}"
OUTPUT_FILE="${1:-$SCRIPT_DIR/pistelab-ski.pmtiles}"
BASE_URL="${OPENSKIDATA_GEOJSON_BASE_URL:-https://tiles.openskimap.org/geojson}"
USER_AGENT="PisteLab-TileBuilder/1.0 (+https://pistelab.app)"

mkdir -p "$WORK_DIR"
mkdir -p "$(dirname "$OUTPUT_FILE")"

if ! command -v tippecanoe >/dev/null 2>&1; then
  echo "ERROR: 'tippecanoe' is not installed." >&2
  echo "Install Felt tippecanoe >= 2.17 (brew install tippecanoe / build from https://github.com/felt/tippecanoe)." >&2
  exit 1
fi

download_and_extract() {
  local dataset="$1"
  local gz_path="$WORK_DIR/${dataset}.geojson.gz"
  local json_path="$WORK_DIR/${dataset}.geojson"

  echo "==> Downloading ${BASE_URL}/${dataset}.geojson.gz ..."
  curl -fL --retry 3 --retry-delay 2 \
    -A "$USER_AGENT" \
    -o "$gz_path" \
    "${BASE_URL}/${dataset}.geojson.gz"

  echo "==> Extracting ${dataset}.geojson ..."
  gzip -dc "$gz_path" > "$json_path"
}

download_and_extract "runs"
download_and_extract "lifts"
download_and_extract "ski_areas"

TIPPECANOE_ARGS=(
  -Z6
  -z15
  --force
  --read-parallel
  --drop-densest-as-needed
  --extend-zooms-if-still-dropping
  --attribution="© OpenSkiData • © OpenStreetMap contributors (ODbL)"
  --name="PisteLab Global Ski Vector Tiles"
  -L "runs:${WORK_DIR}/runs.geojson"
  -L "lifts:${WORK_DIR}/lifts.geojson"
  -L "ski_areas:${WORK_DIR}/ski_areas.geojson"
  -y id
  -y name
  -y ref
  -y difficulty
  -y "piste:difficulty"
  -y "piste:type"
  -y uses
  -y liftType
  -y aerialway
  -y occupancy
  -y capacity
  -y length
  -y skiAreas
)

echo "==> Running tippecanoe (z6..z15) -> ${OUTPUT_FILE} ..."
if tippecanoe --version 2>&1 | grep -qiE "2\.(1[7-9]|[2-9][0-9])|[3-9]\."; then
  tippecanoe -o "$OUTPUT_FILE" "${TIPPECANOE_ARGS[@]}"
else
  if ! command -v pmtiles >/dev/null 2>&1; then
    echo "ERROR: Installed tippecanoe is older than v2.17 and 'pmtiles' CLI was not found for .mbtiles conversion." >&2
    exit 1
  fi
  MBTILES_TMP="$WORK_DIR/pistelab-ski.mbtiles"
  tippecanoe -o "$MBTILES_TMP" "${TIPPECANOE_ARGS[@]}"
  pmtiles convert "$MBTILES_TMP" "$OUTPUT_FILE"
fi

echo "==> Done! Built PMTiles v3 archive:"
ls -lh "$OUTPUT_FILE"
