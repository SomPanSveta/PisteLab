package app.pistelab.wear.tile

import android.graphics.Color
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import app.pistelab.wear.R
import app.pistelab.wear.WearMainActivity
import app.pistelab.wear.data.WearLiveTelemetrySnapshot
import app.pistelab.wear.data.WearTelemetryRepository
import app.pistelab.wear.data.WearTileDisplayState
import app.pistelab.wear.data.WearUnitFormatter
import com.google.common.util.concurrent.ListenableFuture

/**
 * Glanceable Wear OS ProtoLayout Tile showing the last synced Vertical Drop, Runs count,
 * Max Speed, and a 1-tap launcher action to open [WearMainActivity].
 */
class PisteLabWearTileService : TileService() {

    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest
    ): ListenableFuture<TileBuilders.Tile> = CallbackToFutureAdapter.getFuture { completer ->
        val tileState = WearTelemetryRepository.loadTileDisplayState(applicationContext)
        val layout = buildTileLayout(tileState)
        val timeline = TimelineBuilders.Timeline.Builder()
            .addTimelineEntry(
                TimelineBuilders.TimelineEntry.Builder()
                    .setLayout(
                        LayoutElementBuilders.Layout.Builder()
                            .setRoot(layout)
                            .build()
                    )
                    .build()
            )
            .build()

        val tile = TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setTileTimeline(timeline)
            .setFreshnessIntervalMillis(FRESHNESS_INTERVAL_MS)
            .build()

        completer.set(tile)
        "PisteLabWearTileRequest"
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> = CallbackToFutureAdapter.getFuture { completer ->
        val resources = ResourceBuilders.Resources.Builder()
            .setVersion(RESOURCES_VERSION)
            .build()
        completer.set(resources)
        "PisteLabWearTileResources"
    }

    private fun buildTileLayout(
        tileState: WearTileDisplayState
    ): LayoutElementBuilders.LayoutElement {
        val snapshot = tileState.snapshot
        val launchClickable = ModifiersBuilders.Clickable.Builder()
            .setId(CLICK_ID_OPEN_APP)
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(packageName)
                            .setClassName(WearMainActivity::class.java.name)
                            .build()
                    )
                    .build()
            )
            .build()

        val headerBadge = when {
            snapshot == null -> getString(R.string.wear_tile_header_ready)
            tileState.isStandaloneWatch && snapshot.isPaused ->
                getString(R.string.wear_tile_header_watch_paused)
            tileState.isStandaloneWatch && snapshot.isRecording ->
                getString(R.string.wear_tile_header_watch_recording)
            snapshot.isPaused -> getString(R.string.wear_tile_header_paused)
            snapshot.isRecording -> getString(R.string.wear_tile_header_recording)
            else -> getString(R.string.wear_tile_header_ready)
        }
        val headerAccentColor = when {
            snapshot != null && snapshot.isRecording && !snapshot.isPaused -> COLOR_ALPINE_GREEN
            snapshot != null && snapshot.isPaused -> COLOR_SIGNAL_AMBER
            else -> COLOR_GLACIER_CYAN
        }

        val unitSystem = snapshot?.unitSystem ?: WearLiveTelemetrySnapshot.UNIT_METRIC
        val isImperial = WearUnitFormatter.isImperial(unitSystem)
        val verticalUnit = getString(if (isImperial) R.string.wear_unit_ft else R.string.wear_unit_m)
        val speedUnit = getString(if (isImperial) R.string.wear_unit_mph else R.string.wear_unit_kmh)

        val verticalText = if (snapshot != null) {
            "${WearUnitFormatter.formatVerticalValue(snapshot.verticalDropM, unitSystem)} $verticalUnit"
        } else {
            getString(R.string.wear_metric_placeholder)
        }
        val runsText = snapshot?.runsCount?.toString()
            ?: getString(R.string.wear_metric_placeholder)
        val maxSpeedText = if (snapshot != null) {
            "${WearUnitFormatter.formatMaxSpeedValue(snapshot.maxSpeedMs, unitSystem)} $speedUnit"
        } else {
            getString(R.string.wear_metric_placeholder)
        }

        val columnBuilder = LayoutElementBuilders.Column.Builder()
            .setWidth(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(
                buildText(
                    text = "${getString(R.string.wear_app_name)} • $headerBadge",
                    sizeSp = 12f,
                    colorArgb = headerAccentColor,
                    bold = true
                )
            )
            .addContent(spacerHeight(8f))
            .addContent(
                buildText(
                    text = verticalText,
                    sizeSp = 24f,
                    colorArgb = COLOR_TEXT_PRIMARY,
                    bold = true
                )
            )
            .addContent(
                buildText(
                    text = getString(R.string.wear_metric_vertical),
                    sizeSp = 11f,
                    colorArgb = COLOR_TEXT_SECONDARY,
                    bold = false
                )
            )
            .addContent(spacerHeight(8f))
            .addContent(
                LayoutElementBuilders.Row.Builder()
                    .setWidth(wrap())
                    .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                    .addContent(
                        buildMetricChip(
                            label = getString(R.string.wear_metric_runs),
                            value = runsText,
                            valueColor = COLOR_GLACIER_CYAN
                        )
                    )
                    .addContent(spacerWidth(8f))
                    .addContent(
                        buildMetricChip(
                            label = getString(R.string.wear_metric_max_speed),
                            value = maxSpeedText,
                            valueColor = COLOR_TEXT_PRIMARY
                        )
                    )
                    .build()
            )
            .addContent(spacerHeight(10f))
            .addContent(
                LayoutElementBuilders.Box.Builder()
                    .setModifiers(
                        ModifiersBuilders.Modifiers.Builder()
                            .setBackground(
                                ModifiersBuilders.Background.Builder()
                                    .setColor(argb(COLOR_GLACIER_CYAN))
                                    .setCorner(
                                        ModifiersBuilders.Corner.Builder()
                                            .setRadius(dp(16f))
                                            .build()
                                    )
                                    .build()
                            )
                            .setPadding(
                                ModifiersBuilders.Padding.Builder()
                                    .setStart(dp(16f))
                                    .setEnd(dp(16f))
                                    .setTop(dp(6f))
                                    .setBottom(dp(6f))
                                    .build()
                            )
                            .setClickable(launchClickable)
                            .build()
                    )
                    .addContent(
                        buildText(
                            text = if (snapshot == null) {
                                getString(R.string.wear_tile_empty_hint)
                            } else {
                                getString(R.string.wear_tile_open_action)
                            },
                            sizeSp = 13f,
                            colorArgb = COLOR_OLED_BLACK,
                            bold = true
                        )
                    )
                    .build()
            )

        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(COLOR_OLED_BLACK))
                            .build()
                    )
                    .setPadding(
                        ModifiersBuilders.Padding.Builder()
                            .setAll(dp(14f))
                            .build()
                    )
                    .setClickable(launchClickable)
                    .build()
            )
            .addContent(columnBuilder.build())
            .build()
    }

    private fun buildMetricChip(
        label: String,
        value: String,
        valueColor: Int
    ): LayoutElementBuilders.LayoutElement {
        return LayoutElementBuilders.Box.Builder()
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(COLOR_CARD_DARK))
                            .setCorner(
                                ModifiersBuilders.Corner.Builder()
                                    .setRadius(dp(12f))
                                    .build()
                            )
                            .build()
                    )
                    .setPadding(
                        ModifiersBuilders.Padding.Builder()
                            .setStart(dp(10f))
                            .setEnd(dp(10f))
                            .setTop(dp(6f))
                            .setBottom(dp(6f))
                            .build()
                    )
                    .build()
            )
            .addContent(
                LayoutElementBuilders.Column.Builder()
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .addContent(
                        buildText(
                            text = value,
                            sizeSp = 14f,
                            colorArgb = valueColor,
                            bold = true
                        )
                    )
                    .addContent(
                        buildText(
                            text = label,
                            sizeSp = 10f,
                            colorArgb = COLOR_TEXT_SECONDARY,
                            bold = false
                        )
                    )
                    .build()
            )
            .build()
    }

    private fun buildText(
        text: String,
        sizeSp: Float,
        colorArgb: Int,
        bold: Boolean
    ): LayoutElementBuilders.Text {
        val styleBuilder = LayoutElementBuilders.FontStyle.Builder()
            .setSize(sp(sizeSp))
            .setColor(argb(colorArgb))
        if (bold) {
            styleBuilder.setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
        }
        return LayoutElementBuilders.Text.Builder()
            .setText(text)
            .setMaxLines(1)
            .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE)
            .setFontStyle(styleBuilder.build())
            .build()
    }

    private fun spacerHeight(heightDp: Float): LayoutElementBuilders.Spacer =
        LayoutElementBuilders.Spacer.Builder().setHeight(dp(heightDp)).build()

    private fun spacerWidth(widthDp: Float): LayoutElementBuilders.Spacer =
        LayoutElementBuilders.Spacer.Builder().setWidth(dp(widthDp)).build()

    companion object {
        private const val RESOURCES_VERSION = "1"
        private const val CLICK_ID_OPEN_APP = "open_pistelab_wear"
        private const val FRESHNESS_INTERVAL_MS = 60_000L

        private val COLOR_OLED_BLACK = Color.parseColor("#000000")
        private val COLOR_CARD_DARK = Color.parseColor("#111827")
        private val COLOR_GLACIER_CYAN = Color.parseColor("#38BDF8")
        private val COLOR_ALPINE_GREEN = Color.parseColor("#22C55E")
        private val COLOR_SIGNAL_AMBER = Color.parseColor("#F59E0B")
        private val COLOR_TEXT_PRIMARY = Color.parseColor("#F8FAFC")
        private val COLOR_TEXT_SECONDARY = Color.parseColor("#94A3B8")
    }
}
