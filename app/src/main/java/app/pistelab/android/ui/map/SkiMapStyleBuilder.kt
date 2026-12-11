package app.pistelab.android.ui.map

import app.pistelab.android.BuildConfig
import app.pistelab.android.data.map.PmTilesInterceptor
import app.pistelab.android.domain.model.ResolvedPisteColorScheme
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class SkiMapBaseStyle(
    val isVectorStyle: Boolean,
    val isDarkTheme: Boolean
) {
    WINTER_LIGHT(isVectorStyle = true, isDarkTheme = false),
    WINTER_DARK(isVectorStyle = true, isDarkTheme = true),
    LIGHT_VOYAGER(isVectorStyle = false, isDarkTheme = false),
    DARK_OLED(isVectorStyle = false, isDarkTheme = true),
    SATELLITE(isVectorStyle = false, isDarkTheme = true),
    STANDARD_OSM(isVectorStyle = false, isDarkTheme = false);

    fun rasterFallback(hasCartoKey: Boolean = BuildConfig.CARTO_API_KEY.isNotBlank()): SkiMapBaseStyle {
        return when (this) {
            WINTER_DARK -> if (hasCartoKey) DARK_OLED else STANDARD_OSM
            WINTER_LIGHT -> if (hasCartoKey) LIGHT_VOYAGER else STANDARD_OSM
            else -> STANDARD_OSM
        }
    }

    companion object {
        fun fromStoredName(raw: String?): SkiMapBaseStyle {
            if (raw.isNullOrBlank()) return WINTER_LIGHT
            if (raw == "TOPO") return WINTER_LIGHT
            return entries.firstOrNull { it.name == raw } ?: WINTER_LIGHT
        }
    }
}

/**
 * Builds the MapLibre Style v8 JSON specification combining:
 * 1. Custom **OpenFreeMap** winter vector basemaps (`WINTER_LIGHT` `#EEF3F8`, `WINTER_DARK` `#0B1018`)
 *    plus authenticated CARTO, Satellite, and classic OSM raster fallbacks,
 * 2. **AWS Terrain Tiles (Mapzen Terrarium)** `raster-dem` source + native `hillshade` relief layer,
 * 3. **Ski Pistes & Lifts** layer:
 *    - When `skiPmTilesUrl` is configured: self-hosted `OpenSkiData` PMTiles v3 vector layers (`runs`,
 *      `lifts`, `ski_areas`) dynamically colored per [ResolvedPisteColorScheme] (`EUROPE`,
 *      `NORTH_AMERICA`, `JAPAN`) with line-placed piste names and lift direction arrows.
 *    - When `skiPmTilesUrl` is blank: automatic zero-backend **OpenSnowMap Pistes** raster overlay
 *      (complemented in `SkiMapView` by interactive GeoJSON pistes & lifts from `OsmAreaCacheRepository`).
 *
 * Strict bottom-to-top Z-order:
 * `Base Vector / Raster` -> `Terrarium Hillshade` -> `Ski Pistes & Lifts` -> `User GPS Track (added topmost in SkiMapView)`.
 */
object SkiMapStyleBuilder {

    const val OPENFREEMAP_PLANET_TILEJSON_URL = "https://tiles.openfreemap.org/planet"
    const val OPENFREEMAP_GLYPHS_URL = "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf"
    const val TERRARIUM_DEM_TILE_URL =
        "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png"
    const val OPENSNOWMAP_PISTES_TILE_URL = "https://tiles.opensnowmap.org/pistes/{z}/{x}/{y}.png"
    const val WAYMARKED_SLOPES_FALLBACK_URL =
        "https://tile.waymarkedtrails.org/slopes/{z}/{x}/{y}.png"

    const val SOURCE_OPENFREEMAP = "pistelab-openfreemap-source"
    const val SOURCE_BASE = "pistelab-base-raster-source"
    const val LAYER_BASE = "pistelab-base-raster-layer"

    const val SOURCE_TERRARIUM_DEM = "pistelab-terrarium-dem"
    const val LAYER_HILLSHADE = "pistelab-hillshade-layer"

    const val SOURCE_SKI_PMTILES = "pistelab-ski-pmtiles"
    const val LAYER_PMTILES_AREAS_LABEL = "pistelab-pmtiles-areas-label"
    const val LAYER_PMTILES_RUNS_CASING = "pistelab-pmtiles-runs-casing"
    const val LAYER_PMTILES_RUNS = "pistelab-pmtiles-runs"
    const val LAYER_PMTILES_RUNS_LABEL = "pistelab-pmtiles-runs-label"
    const val LAYER_PMTILES_LIFTS_CASING = "pistelab-pmtiles-lifts-casing"
    const val LAYER_PMTILES_LIFTS = "pistelab-pmtiles-lifts"
    const val LAYER_PMTILES_LIFTS_LABEL = "pistelab-pmtiles-lifts-label"

    const val SOURCE_OPENSKIMAP = "openskimap-source"
    const val LAYER_OPENSKIMAP = "openskimap-pistes-layer"

    fun buildStyleJson(
        baseStyle: SkiMapBaseStyle = SkiMapBaseStyle.WINTER_LIGHT,
        cartoApiKey: String = BuildConfig.CARTO_API_KEY,
        skiPmTilesUrl: String = BuildConfig.SKI_PMTILES_URL,
        resolvedPisteScheme: ResolvedPisteColorScheme = ResolvedPisteColorScheme.EUROPE,
        includeFairUseRestrictedRasterOverlays: Boolean = true
    ): String {
        val usePmTiles = skiPmTilesUrl.trim().isNotEmpty()
        val includeTerrariumDem = baseStyle != SkiMapBaseStyle.SATELLITE

        val sourcesList = ArrayList<String>(4)
        val layersList = ArrayList<String>(24)

        if (baseStyle.isVectorStyle) {
            val isDark = baseStyle == SkiMapBaseStyle.WINTER_DARK
            sourcesList.add(
                """
                "$SOURCE_OPENFREEMAP": {
                  "type": "vector",
                  "url": "$OPENFREEMAP_PLANET_TILEJSON_URL"
                }
                """.trimIndent()
            )
            layersList.addAll(buildOpenFreeMapWinterVectorLayers(isDark = isDark))
        } else {
            val rasterCfg = resolveRasterBaseConfig(baseStyle, cartoApiKey)
            sourcesList.add(
                """
                "$SOURCE_BASE": {
                  "type": "raster",
                  "tiles": [
                    ${rasterCfg.tilesJson}
                  ],
                  "tileSize": 256,
                  "minzoom": 0,
                  "maxzoom": ${rasterCfg.maxZoom},
                  "attribution": "${rasterCfg.attribution}"
                }
                """.trimIndent()
            )
            layersList.add(
                """
                {
                  "id": "oled-background",
                  "type": "background",
                  "paint": {
                    "background-color": "${rasterCfg.backgroundHex}"
                  }
                }
                """.trimIndent()
            )
            layersList.add(
                """
                {
                  "id": "$LAYER_BASE",
                  "type": "raster",
                  "source": "$SOURCE_BASE",
                  "paint": {
                    "raster-fade-duration": 150
                  }
                }
                """.trimIndent()
            )
        }

        if (includeTerrariumDem) {
            sourcesList.add(
                """
                "$SOURCE_TERRARIUM_DEM": {
                  "type": "raster-dem",
                  "tiles": [
                    "$TERRARIUM_DEM_TILE_URL"
                  ],
                  "tileSize": 256,
                  "minzoom": 0,
                  "maxzoom": 15,
                  "encoding": "terrarium",
                  "attribution": "AWS Terrain Tiles (Mapzen Terrarium)"
                }
                """.trimIndent()
            )
            layersList.add(buildTerrariumHillshadeLayer(baseStyle))
        }

        if (usePmTiles) {
            sourcesList.add(
                """
                "$SOURCE_SKI_PMTILES": {
                  "type": "vector",
                  "tiles": [
                    "${PmTilesInterceptor.VIRTUAL_SKI_TILE_TEMPLATE}"
                  ],
                  "minzoom": 6,
                  "maxzoom": 15,
                  "attribution": "© OpenSkiData / OpenStreetMap"
                }
                """.trimIndent()
            )
            layersList.addAll(
                buildPmTilesSkiVectorLayers(
                    resolvedScheme = resolvedPisteScheme,
                    isDarkTheme = baseStyle.isDarkTheme
                )
            )
        } else if (includeFairUseRestrictedRasterOverlays) {
            val skiOverlayOpacity = when (baseStyle) {
                SkiMapBaseStyle.WINTER_LIGHT -> 0.92f
                SkiMapBaseStyle.WINTER_DARK -> 0.96f
                SkiMapBaseStyle.LIGHT_VOYAGER -> 0.88f
                SkiMapBaseStyle.DARK_OLED -> 0.94f
                SkiMapBaseStyle.SATELLITE -> 0.96f
                SkiMapBaseStyle.STANDARD_OSM -> 0.88f
            }
            sourcesList.add(
                """
                "$SOURCE_OPENSKIMAP": {
                  "type": "raster",
                  "tiles": [
                    "$OPENSNOWMAP_PISTES_TILE_URL"
                  ],
                  "tileSize": 256,
                  "minzoom": 0,
                  "maxzoom": 18,
                  "attribution": "© OpenSkiData / OpenSnowMap"
                }
                """.trimIndent()
            )
            layersList.add(
                """
                {
                  "id": "$LAYER_OPENSKIMAP",
                  "type": "raster",
                  "source": "$SOURCE_OPENSKIMAP",
                  "paint": {
                    "raster-opacity": $skiOverlayOpacity,
                    "raster-fade-duration": 150
                  }
                }
                """.trimIndent()
            )
        }

        val sourcesJoined = sourcesList.joinToString(separator = ",\n") { it.prependIndent("    ") }
        val layersJoined = layersList.joinToString(separator = ",\n") { it.prependIndent("    ") }

        return """
            {
              "version": 8,
              "name": "PisteLab Ski Style (${baseStyle.name})",
              "glyphs": "$OPENFREEMAP_GLYPHS_URL",
              "sources": {
            $sourcesJoined
              },
              "layers": [
            $layersJoined
              ]
            }
        """.trimIndent()
    }

    internal fun resolvePistePaletteHex(
        scheme: ResolvedPisteColorScheme,
        isDarkTheme: Boolean
    ): RegionalPistePaletteHex {
        val noviceHex = "#22C55E"
        val easyHex = when (scheme) {
            ResolvedPisteColorScheme.EUROPE -> "#3B82F6"
            ResolvedPisteColorScheme.NORTH_AMERICA,
            ResolvedPisteColorScheme.JAPAN -> "#22C55E"
        }
        val intermediateHex = when (scheme) {
            ResolvedPisteColorScheme.EUROPE,
            ResolvedPisteColorScheme.JAPAN -> "#EF4444"
            ResolvedPisteColorScheme.NORTH_AMERICA -> "#3B82F6"
        }
        val advancedHex = if (isDarkTheme) "#1F2937" else "#111827"
        val advancedCasingHex = if (isDarkTheme) "#F9FAFB" else "#FFFFFF"
        val defaultCasingHex = if (isDarkTheme) "#05080D" else "#FFFFFF"
        val freerideHex = "#F97316"
        val unknownHex = "#6B7280"

        return RegionalPistePaletteHex(
            noviceHex = noviceHex,
            easyHex = easyHex,
            intermediateHex = intermediateHex,
            advancedHex = advancedHex,
            advancedCasingHex = advancedCasingHex,
            defaultCasingHex = defaultCasingHex,
            freerideHex = freerideHex,
            unknownHex = unknownHex
        )
    }

    internal fun buildCartoKeyQuerySuffix(rawApiKey: String): String {
        val trimmed = rawApiKey.trim()
        if (trimmed.isEmpty()) return ""
        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        return "?key=$encoded"
    }

    private fun buildOpenFreeMapWinterVectorLayers(isDark: Boolean): List<String> {
        val bgHex = if (isDark) "#0B1018" else "#EEF3F8"
        val woodHex = if (isDark) "#0E1C1A" else "#DCE8E1"
        val woodOpacity = if (isDark) 0.72f else 0.62f
        val glacierHex = if (isDark) "#12263A" else "#D9F2FF"
        val parkHex = if (isDark) "#0E1918" else "#E2ECE7"
        val waterHex = if (isDark) "#10263E" else "#B8D8F0"
        val waterwayHex = if (isDark) "#16324F" else "#9CC4E4"
        val minorRoadHex = if (isDark) "#17212E" else "#D5DFE9"
        val majorRoadHex = if (isDark) "#1F2B3A" else "#C6D2DF"
        val buildingHex = if (isDark) "#16202C" else "#D8E2EC"
        val boundaryHex = if (isDark) "#334155" else "#94A3B8"
        val placeTextHex = if (isDark) "#94A3B8" else "#475569"
        val peakTextHex = if (isDark) "#E2E8F0" else "#1E293B"
        val haloHex = if (isDark) "#070B12" else "#FFFFFF"

        return listOf(
            """
            {
              "id": "oled-background",
              "type": "background",
              "paint": {
                "background-color": "$bgHex"
              }
            }
            """.trimIndent(),
            """
            {
              "id": "ofm-landcover-wood",
              "type": "fill",
              "source": "$SOURCE_OPENFREEMAP",
              "source-layer": "landcover",
              "filter": ["==", ["get", "class"], "wood"],
              "paint": {
                "fill-color": "$woodHex",
                "fill-opacity": $woodOpacity
              }
            }
            """.trimIndent(),
            """
            {
              "id": "ofm-landcover-ice",
              "type": "fill",
              "source": "$SOURCE_OPENFREEMAP",
              "source-layer": "landcover",
              "filter": ["==", ["get", "class"], "ice"],
              "paint": {
                "fill-color": "$glacierHex",
                "fill-opacity": 0.82
              }
            }
            """.trimIndent(),
            """
            {
              "id": "ofm-park",
              "type": "fill",
              "source": "$SOURCE_OPENFREEMAP",
              "source-layer": "park",
              "paint": {
                "fill-color": "$parkHex",
                "fill-opacity": 0.36
              }
            }
            """.trimIndent(),
            """
            {
              "id": "ofm-waterway",
              "type": "line",
              "source": "$SOURCE_OPENFREEMAP",
              "source-layer": "waterway",
              "minzoom": 10,
              "paint": {
                "line-color": "$waterwayHex",
                "line-width": ["interpolate", ["linear"], ["zoom"], 10, 0.8, 15, 1.8]
              }
            }
            """.trimIndent(),
            """
            {
              "id": "ofm-water",
              "type": "fill",
              "source": "$SOURCE_OPENFREEMAP",
              "source-layer": "water",
              "paint": {
                "fill-color": "$waterHex"
              }
            }
            """.trimIndent(),
            """
            {
              "id": "ofm-roads-minor",
              "type": "line",
              "source": "$SOURCE_OPENFREEMAP",
              "source-layer": "transportation",
              "minzoom": 12,
              "filter": ["in", ["get", "class"], ["literal", ["minor", "service", "track", "path"]]],
              "layout": {
                "line-cap": "round",
                "line-join": "round"
              },
              "paint": {
                "line-color": "$minorRoadHex",
                "line-opacity": 0.62,
                "line-width": ["interpolate", ["linear"], ["zoom"], 12, 0.7, 16, 1.8]
              }
            }
            """.trimIndent(),
            """
            {
              "id": "ofm-roads-major",
              "type": "line",
              "source": "$SOURCE_OPENFREEMAP",
              "source-layer": "transportation",
              "minzoom": 7,
              "filter": ["in", ["get", "class"], ["literal", ["motorway", "trunk", "primary", "secondary", "tertiary"]]],
              "layout": {
                "line-cap": "round",
                "line-join": "round"
              },
              "paint": {
                "line-color": "$majorRoadHex",
                "line-opacity": 0.76,
                "line-width": ["interpolate", ["linear"], ["zoom"], 7, 0.7, 12, 1.5, 16, 2.8]
              }
            }
            """.trimIndent(),
            """
            {
              "id": "ofm-buildings-3d",
              "type": "fill-extrusion",
              "source": "$SOURCE_OPENFREEMAP",
              "source-layer": "building",
              "minzoom": 14,
              "paint": {
                "fill-extrusion-color": "$buildingHex",
                "fill-extrusion-height": ["coalesce", ["get", "render_height"], 6],
                "fill-extrusion-base": ["coalesce", ["get", "render_min_height"], 0],
                "fill-extrusion-opacity": 0.74
              }
            }
            """.trimIndent(),
            """
            {
              "id": "ofm-boundary",
              "type": "line",
              "source": "$SOURCE_OPENFREEMAP",
              "source-layer": "boundary",
              "filter": ["==", ["get", "admin_level"], 2],
              "paint": {
                "line-color": "$boundaryHex",
                "line-opacity": 0.50,
                "line-dasharray": [3, 2],
                "line-width": 1.2
              }
            }
            """.trimIndent(),
            """
            {
              "id": "ofm-place-label",
              "type": "symbol",
              "source": "$SOURCE_OPENFREEMAP",
              "source-layer": "place",
              "minzoom": 6,
              "filter": ["in", ["get", "class"], ["literal", ["city", "town", "village", "hamlet"]]],
              "layout": {
                "text-field": ["coalesce", ["get", "name:latin"], ["get", "name"], ""],
                "text-font": ["Noto Sans Regular"],
                "text-size": ["interpolate", ["linear"], ["zoom"], 6, 10, 12, 12, 15, 13.5],
                "text-max-width": 8
              },
              "paint": {
                "text-color": "$placeTextHex",
                "text-halo-color": "$haloHex",
                "text-halo-width": 1.4
              }
            }
            """.trimIndent(),
            """
            {
              "id": "ofm-peak-label",
              "type": "symbol",
              "source": "$SOURCE_OPENFREEMAP",
              "source-layer": "mountain_peak",
              "minzoom": 10,
              "layout": {
                "text-field": [
                  "case",
                  ["has", "ele"],
                  ["concat", "▲ ", ["coalesce", ["get", "name:latin"], ["get", "name"], ""], "\n", ["to-string", ["get", "ele"]], " m"],
                  ["concat", "▲ ", ["coalesce", ["get", "name:latin"], ["get", "name"], ""]]
                ],
                "text-font": ["Noto Sans Bold"],
                "text-size": ["interpolate", ["linear"], ["zoom"], 10, 10.5, 14, 12.2],
                "text-max-width": 9
              },
              "paint": {
                "text-color": "$peakTextHex",
                "text-halo-color": "$haloHex",
                "text-halo-width": 1.6
              }
            }
            """.trimIndent()
        )
    }

    private fun buildTerrariumHillshadeLayer(baseStyle: SkiMapBaseStyle): String {
        val (exaggeration, shadowHex, highlightHex, accentHex) = when (baseStyle) {
            SkiMapBaseStyle.WINTER_LIGHT -> HillshadeTuning(
                exaggeration = 0.34f,
                shadowHex = "#5B708B",
                highlightHex = "#FFFFFF",
                accentHex = "#475569"
            )
            SkiMapBaseStyle.WINTER_DARK -> HillshadeTuning(
                exaggeration = 0.42f,
                shadowHex = "#000000",
                highlightHex = "#29384C",
                accentHex = "#162231"
            )
            SkiMapBaseStyle.DARK_OLED -> HillshadeTuning(
                exaggeration = 0.28f,
                shadowHex = "#000000",
                highlightHex = "#243244",
                accentHex = "#141E2B"
            )
            SkiMapBaseStyle.LIGHT_VOYAGER,
            SkiMapBaseStyle.STANDARD_OSM,
            SkiMapBaseStyle.SATELLITE -> HillshadeTuning(
                exaggeration = 0.22f,
                shadowHex = "#64748B",
                highlightHex = "#FFFFFF",
                accentHex = "#475569"
            )
        }

        return """
            {
              "id": "$LAYER_HILLSHADE",
              "type": "hillshade",
              "source": "$SOURCE_TERRARIUM_DEM",
              "paint": {
                "hillshade-illumination-direction": 315,
                "hillshade-illumination-anchor": "viewport",
                "hillshade-exaggeration": $exaggeration,
                "hillshade-shadow-color": "$shadowHex",
                "hillshade-highlight-color": "$highlightHex",
                "hillshade-accent-color": "$accentHex"
              }
            }
        """.trimIndent()
    }

    private fun buildPmTilesSkiVectorLayers(
        resolvedScheme: ResolvedPisteColorScheme,
        isDarkTheme: Boolean
    ): List<String> {
        val p = resolvePistePaletteHex(scheme = resolvedScheme, isDarkTheme = isDarkTheme)
        val liftCableHex = if (isDarkTheme) "#CBD5E1" else "#334155"
        val liftCasingHex = if (isDarkTheme) "#05080D" else "#FFFFFF"
        val labelTextHex = if (isDarkTheme) "#F8FAFC" else "#0F172A"
        val labelHaloHex = if (isDarkTheme) "#070B12" else "#FFFFFF"

        return listOf(
            """
            {
              "id": "$LAYER_PMTILES_RUNS_CASING",
              "type": "line",
              "source": "$SOURCE_SKI_PMTILES",
              "source-layer": "runs",
              "minzoom": 10,
              "layout": {
                "line-cap": "round",
                "line-join": "round"
              },
              "paint": {
                "line-color": [
                  "match",
                  ["downcase", ["coalesce", ["to-string", ["get", "difficulty"]], ["to-string", ["get", "piste:difficulty"]], ""]],
                  ["advanced", "difficult", "expert", "extreme"], "${p.advancedCasingHex}",
                  "${p.defaultCasingHex}"
                ],
                "line-opacity": 0.85,
                "line-width": ["interpolate", ["linear"], ["zoom"], 10, 2.2, 13, 4.2, 16, 6.6]
              }
            }
            """.trimIndent(),
            """
            {
              "id": "$LAYER_PMTILES_RUNS",
              "type": "line",
              "source": "$SOURCE_SKI_PMTILES",
              "source-layer": "runs",
              "minzoom": 10,
              "layout": {
                "line-cap": "round",
                "line-join": "round"
              },
              "paint": {
                "line-color": [
                  "match",
                  ["downcase", ["coalesce", ["to-string", ["get", "difficulty"]], ["to-string", ["get", "piste:difficulty"]], ""]],
                  "novice", "${p.noviceHex}",
                  "easy", "${p.easyHex}",
                  "intermediate", "${p.intermediateHex}",
                  ["advanced", "difficult", "expert", "extreme"], "${p.advancedHex}",
                  "freeride", "${p.freerideHex}",
                  "${p.unknownHex}"
                ],
                "line-opacity": 0.94,
                "line-width": ["interpolate", ["linear"], ["zoom"], 10, 1.3, 13, 2.6, 16, 4.2]
              }
            }
            """.trimIndent(),
            """
            {
              "id": "$LAYER_PMTILES_RUNS_LABEL",
              "type": "symbol",
              "source": "$SOURCE_SKI_PMTILES",
              "source-layer": "runs",
              "minzoom": 13,
              "layout": {
                "symbol-placement": "line",
                "symbol-spacing": 260,
                "text-font": ["Noto Sans Bold"],
                "text-size": ["interpolate", ["linear"], ["zoom"], 13, 10.5, 16, 12.0],
                "text-field": [
                  "case",
                  ["all", ["has", "ref"], ["has", "name"]],
                  ["concat", ["to-string", ["get", "ref"]], " ", ["to-string", ["get", "name"]]],
                  ["has", "name"],
                  ["to-string", ["get", "name"]],
                  ["has", "ref"],
                  ["to-string", ["get", "ref"]],
                  ""
                ]
              },
              "paint": {
                "text-color": "$labelTextHex",
                "text-halo-color": "$labelHaloHex",
                "text-halo-width": 1.5
              }
            }
            """.trimIndent(),
            """
            {
              "id": "$LAYER_PMTILES_LIFTS_CASING",
              "type": "line",
              "source": "$SOURCE_SKI_PMTILES",
              "source-layer": "lifts",
              "minzoom": 11,
              "layout": {
                "line-cap": "round",
                "line-join": "round"
              },
              "paint": {
                "line-color": "$liftCasingHex",
                "line-opacity": 0.72,
                "line-width": ["interpolate", ["linear"], ["zoom"], 11, 2.2, 15, 4.0]
              }
            }
            """.trimIndent(),
            """
            {
              "id": "$LAYER_PMTILES_LIFTS",
              "type": "line",
              "source": "$SOURCE_SKI_PMTILES",
              "source-layer": "lifts",
              "minzoom": 11,
              "layout": {
                "line-cap": "round",
                "line-join": "round"
              },
              "paint": {
                "line-color": "$liftCableHex",
                "line-opacity": 0.90,
                "line-dasharray": [2.4, 1.8],
                "line-width": ["interpolate", ["linear"], ["zoom"], 11, 1.2, 15, 2.3]
              }
            }
            """.trimIndent(),
            """
            {
              "id": "$LAYER_PMTILES_LIFTS_LABEL",
              "type": "symbol",
              "source": "$SOURCE_SKI_PMTILES",
              "source-layer": "lifts",
              "minzoom": 13,
              "layout": {
                "symbol-placement": "line",
                "symbol-spacing": 280,
                "text-font": ["Noto Sans Regular"],
                "text-size": 10.8,
                "text-field": [
                  "case",
                  ["has", "name"],
                  ["concat", "▶ ", ["to-string", ["get", "name"]]],
                  "▶"
                ]
              },
              "paint": {
                "text-color": "$liftCableHex",
                "text-halo-color": "$labelHaloHex",
                "text-halo-width": 1.5
              }
            }
            """.trimIndent(),
            """
            {
              "id": "$LAYER_PMTILES_AREAS_LABEL",
              "type": "symbol",
              "source": "$SOURCE_SKI_PMTILES",
              "source-layer": "ski_areas",
              "minzoom": 7,
              "maxzoom": 13.5,
              "layout": {
                "text-field": ["coalesce", ["to-string", ["get", "name"]], ""],
                "text-font": ["Noto Sans Bold"],
                "text-size": ["interpolate", ["linear"], ["zoom"], 7, 11, 12, 14],
                "text-max-width": 9
              },
              "paint": {
                "text-color": "$labelTextHex",
                "text-halo-color": "$labelHaloHex",
                "text-halo-width": 1.8
              }
            }
            """.trimIndent()
        )
    }

    private fun resolveRasterBaseConfig(
        baseStyle: SkiMapBaseStyle,
        cartoApiKey: String
    ): BaseLayerConfig {
        val cartoQuerySuffix = buildCartoKeyQuerySuffix(cartoApiKey)
        return when (baseStyle) {
            SkiMapBaseStyle.LIGHT_VOYAGER,
            SkiMapBaseStyle.WINTER_LIGHT -> BaseLayerConfig(
                tilesJson = """
                    "https://a.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}@2x.png$cartoQuerySuffix",
                    "https://b.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}@2x.png$cartoQuerySuffix",
                    "https://c.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}@2x.png$cartoQuerySuffix",
                    "https://d.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}@2x.png$cartoQuerySuffix"
                """.trimIndent(),
                maxZoom = 19,
                attribution = "© CARTO • © OpenStreetMap",
                backgroundHex = "#10151E"
            )

            SkiMapBaseStyle.SATELLITE -> BaseLayerConfig(
                tilesJson = """
                    "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"
                """.trimIndent(),
                maxZoom = 18,
                attribution = "© Esri • Maxar • Earthstar Geographics",
                backgroundHex = "#070B12"
            )

            SkiMapBaseStyle.STANDARD_OSM -> BaseLayerConfig(
                tilesJson = """
                    "https://tile.openstreetmap.org/{z}/{x}/{y}.png"
                """.trimIndent(),
                maxZoom = 19,
                attribution = "© OpenStreetMap contributors",
                backgroundHex = "#10151E"
            )

            SkiMapBaseStyle.DARK_OLED,
            SkiMapBaseStyle.WINTER_DARK -> BaseLayerConfig(
                tilesJson = """
                    "https://a.basemaps.cartocdn.com/rastertiles/dark_all/{z}/{x}/{y}@2x.png$cartoQuerySuffix",
                    "https://b.basemaps.cartocdn.com/rastertiles/dark_all/{z}/{x}/{y}@2x.png$cartoQuerySuffix",
                    "https://c.basemaps.cartocdn.com/rastertiles/dark_all/{z}/{x}/{y}@2x.png$cartoQuerySuffix",
                    "https://d.basemaps.cartocdn.com/rastertiles/dark_all/{z}/{x}/{y}@2x.png$cartoQuerySuffix"
                """.trimIndent(),
                maxZoom = 19,
                attribution = "© CARTO • © OpenStreetMap",
                backgroundHex = "#070B12"
            )
        }
    }

    internal data class RegionalPistePaletteHex(
        val noviceHex: String,
        val easyHex: String,
        val intermediateHex: String,
        val advancedHex: String,
        val advancedCasingHex: String,
        val defaultCasingHex: String,
        val freerideHex: String,
        val unknownHex: String
    )

    private data class HillshadeTuning(
        val exaggeration: Float,
        val shadowHex: String,
        val highlightHex: String,
        val accentHex: String
    )

    private data class BaseLayerConfig(
        val tilesJson: String,
        val maxZoom: Int,
        val attribution: String,
        val backgroundHex: String
    )
}
