<#
.SYNOPSIS
    PisteLab — Reproducible OpenSkiData -> PMTiles v3 Vector Tile Pipeline (Windows PowerShell)

.DESCRIPTION
    Downloads the latest cleaned OpenSkiData GeoJSON dumps (runs, lifts, ski_areas),
    decompresses them using .NET GZipStream, and invokes tippecanoe (directly, via WSL2,
    or via Docker) to produce a single HTTP-Range-optimized `pistelab-ski.pmtiles` archive
    (zoom z6..z15, layers: runs, lifts, ski_areas).

.PARAMETER OutputFile
    Destination path for the generated PMTiles v3 archive.
#>
[CmdletBinding()]
param(
    [string]$OutputFile = (Join-Path $PSScriptRoot "pistelab-ski.pmtiles"),
    [string]$BaseUrl = "https://tiles.openskimap.org/geojson"
)

$ErrorActionPreference = "Stop"
$WorkDir = Join-Path $PSScriptRoot ".work"
New-Item -ItemType Directory -Force -Path $WorkDir | Out-Null
$OutDir = Split-Path -Parent $OutputFile
if ($OutDir) {
    New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
}

function Expand-GzipFile {
    param(
        [Parameter(Mandatory = $true)][string]$GzipPath,
        [Parameter(Mandatory = $true)][string]$DestinationPath
    )
    $inStream = [System.IO.File]::OpenRead($GzipPath)
    try {
        $gzipStream = New-Object System.IO.Compression.GZipStream(
            $inStream,
            [System.IO.Compression.CompressionMode]::Decompress
        )
        try {
            $outStream = [System.IO.File]::Create($DestinationPath)
            try {
                $gzipStream.CopyTo($outStream)
            } finally {
                $outStream.Dispose()
            }
        } finally {
            $gzipStream.Dispose()
        }
    } finally {
        $inStream.Dispose()
    }
}

$Datasets = @("runs", "lifts", "ski_areas")
foreach ($ds in $Datasets) {
    $gzFile = Join-Path $WorkDir "$ds.geojson.gz"
    $jsonFile = Join-Path $WorkDir "$ds.geojson"
    $url = "$BaseUrl/$ds.geojson.gz"

    Write-Host "==> Downloading $url ..." -ForegroundColor Cyan
    Invoke-WebRequest -Uri $url -OutFile $gzFile -Headers @{
        "User-Agent" = "PisteLab-TileBuilder/1.0 (+https://pistelab.app)"
    }

    Write-Host "==> Extracting $ds.geojson ..." -ForegroundColor Cyan
    Expand-GzipFile -GzipPath $gzFile -DestinationPath $jsonFile
}

$TippecanoeKeepAttrs = @(
    "-y", "id",
    "-y", "name",
    "-y", "ref",
    "-y", "difficulty",
    "-y", "piste:difficulty",
    "-y", "piste:type",
    "-y", "uses",
    "-y", "liftType",
    "-y", "aerialway",
    "-y", "occupancy",
    "-y", "capacity",
    "-y", "length",
    "-y", "skiAreas"
)

if (Get-Command tippecanoe -ErrorAction SilentlyContinue) {
    Write-Host "==> Running native tippecanoe -> $OutputFile ..." -ForegroundColor Green
    & tippecanoe `
        -o $OutputFile `
        -Z6 -z15 --force --read-parallel `
        --drop-densest-as-needed --extend-zooms-if-still-dropping `
        --name="PisteLab Global Ski Vector Tiles" `
        -L "runs:$WorkDir\runs.geojson" `
        -L "lifts:$WorkDir\lifts.geojson" `
        -L "ski_areas:$WorkDir\ski_areas.geojson" `
        @TippecanoeKeepAttrs
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} elseif (Get-Command wsl -ErrorAction SilentlyContinue) {
    Write-Host "==> Running tippecanoe via WSL2 -> $OutputFile ..." -ForegroundColor Green
    $wslWork = (& wsl wslpath -a ($WorkDir -replace '\\', '/')).Trim()
    $wslOut = (& wsl wslpath -a ($OutputFile -replace '\\', '/')).Trim()
    & wsl tippecanoe `
        -o "$wslOut" `
        -Z6 -z15 --force --read-parallel `
        --drop-densest-as-needed --extend-zooms-if-still-dropping `
        --name="PisteLab Global Ski Vector Tiles" `
        -L "runs:$wslWork/runs.geojson" `
        -L "lifts:$wslWork/lifts.geojson" `
        -L "ski_areas:$wslWork/ski_areas.geojson" `
        @TippecanoeKeepAttrs
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} elseif (Get-Command docker -ErrorAction SilentlyContinue) {
    Write-Host "==> Running tippecanoe via Docker -> $OutputFile ..." -ForegroundColor Green
    $outFileName = Split-Path -Leaf $OutputFile
    & docker run --rm `
        -v "${WorkDir}:/work" `
        -v "${OutDir}:/out" `
        ghcr.io/felt/tippecanoe:latest `
        tippecanoe `
        -o "/out/$outFileName" `
        -Z6 -z15 --force --read-parallel `
        --drop-densest-as-needed --extend-zooms-if-still-dropping `
        --name="PisteLab Global Ski Vector Tiles" `
        -L "runs:/work/runs.geojson" `
        -L "lifts:/work/lifts.geojson" `
        -L "ski_areas:/work/ski_areas.geojson" `
        @TippecanoeKeepAttrs
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} else {
    throw "tippecanoe was not found natively, in WSL2, or via Docker. Install Felt tippecanoe >= 2.17 in WSL2 or Docker."
}

$info = Get-Item $OutputFile
Write-Host ("==> Built {0} ({1:N2} MB)" -f $info.FullName, ($info.Length / 1MB)) -ForegroundColor Green
