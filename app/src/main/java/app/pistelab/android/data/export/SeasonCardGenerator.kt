package app.pistelab.android.data.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import app.pistelab.android.BuildConfig
import app.pistelab.android.R
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.season.SeasonCardSupport
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

data class SeasonCardBar(
    val label: String,
    val value: Float
)

/**
 * Fully resolved (localized, unit-formatted) content of the shareable Season Card. The UI layer
 * resolves every string, so this renderer never formats units or picks a language itself.
 */
data class SeasonCardRenderSpec(
    val badgeText: String,
    val seasonTitle: String,
    val resortsLine: String?,
    val metrics: List<SkiCardMetricSlot>,
    val chartTitle: String?,
    val bars: List<SeasonCardBar>,
    val fileSlug: String
)

/**
 * Renders a `1080x1350` (4:5) OLED Bento season summary card (ski days, distance, vertical, runs,
 * top speed, resorts + monthly mini chart) and prepares a [FileProvider] `image/png` share intent.
 */
@Singleton
class SeasonCardGenerator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val skiCardGenerator: SkiCardGenerator,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {

    suspend fun prepareShareIntent(spec: SeasonCardRenderSpec): Intent {
        val bitmap = withContext(defaultDispatcher) { drawCardBitmap(spec) }
        return withContext(ioDispatcher) {
            val exportDir = File(context.cacheDir, EXPORTS_SUBDIR)
            if (!exportDir.exists() && !exportDir.mkdirs()) {
                throw IllegalStateException("Unable to create Season Card export directory")
            }
            val safeSlug = spec.fileSlug.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val fileName = "pistelab_season_$safeSlug.png"
            val targetFile = File(exportDir, fileName)
            FileOutputStream(targetFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()

            val authority = "${BuildConfig.APPLICATION_ID}.fileprovider"
            val contentUri = FileProvider.getUriForFile(context, authority, targetFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = PNG_MIME_TYPE
                putExtra(Intent.EXTRA_STREAM, contentUri)
                clipData = ClipData.newRawUri(fileName, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(
                sendIntent,
                context.getString(R.string.season_card_share_chooser_title)
            )
        }
    }

    internal fun drawCardBitmap(spec: SeasonCardRenderSpec): Bitmap {
        val widthPx = CARD_WIDTH_PX
        val heightPx = CARD_HEIGHT_PX
        val w = widthPx.toFloat()
        val h = heightPx.toFloat()
        val bitmap = createBitmap(widthPx, heightPx)
        val canvas = Canvas(bitmap)

        skiCardGenerator.drawObsidianTopoBackground(canvas, w, h)

        val padX = 68f
        val topY = 76f
        skiCardGenerator.drawBrandHeader(
            canvas = canvas,
            x = padX,
            y = topY,
            rightX = w - padX,
            modeBadge = spec.badgeText,
            modeBadgeAccentArgb = SkiCardGenerator.COLOR_CYAN
        )

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = SkiCardGenerator.COLOR_WHITE
            textSize = 68f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        val titleBaselineY = topY + 140f
        canvas.drawText(
            skiCardGenerator.ellipsizeText(spec.seasonTitle, titlePaint, w - padX * 2f),
            padX,
            titleBaselineY,
            titlePaint
        )

        var panelTop = titleBaselineY + 40f
        if (!spec.resortsLine.isNullOrBlank()) {
            val resortsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = SkiCardGenerator.COLOR_CYAN
                textSize = 30f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            canvas.drawText(
                skiCardGenerator.ellipsizeText(spec.resortsLine, resortsPaint, w - padX * 2f),
                padX,
                titleBaselineY + 52f,
                resortsPaint
            )
            panelTop = titleBaselineY + 92f
        }

        // Bento metrics panel: 2 columns x up to 3 rows
        val slots = spec.metrics.take(MAX_METRICS)
        val rows = ((slots.size + 1) / 2).coerceAtLeast(1)
        val rowPitch = 150f
        val panelHeight = rows * rowPitch + 48f
        val panelRect = RectF(padX, panelTop, w - padX, panelTop + panelHeight)
        val panelFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xF210151E.toInt()
        }
        val panelStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = SkiCardGenerator.COLOR_BORDER
        }
        canvas.drawRoundRect(panelRect, 48f, 48f, panelFill)
        canvas.drawRoundRect(panelRect, 48f, 48f, panelStroke)

        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = SkiCardGenerator.COLOR_BORDER
        }
        val midX = (panelRect.left + panelRect.right) * 0.5f
        canvas.drawLine(midX, panelRect.top + 36f, midX, panelRect.bottom - 36f, dividerPaint)
        for (rowIdx in 1 until rows) {
            val y = panelRect.top + 24f + rowIdx * rowPitch
            canvas.drawLine(panelRect.left + 36f, y, panelRect.right - 36f, y, dividerPaint)
        }

        for ((idx, slot) in slots.withIndex()) {
            val col = idx % 2
            val row = idx / 2
            val cellLeft = if (col == 0) panelRect.left + 42f else midX + 36f
            val cellRight = if (col == 0) midX - 24f else panelRect.right - 36f
            val cellTop = panelRect.top + 40f + row * rowPitch
            skiCardGenerator.drawMetricCell(
                canvas = canvas,
                slot = slot,
                left = cellLeft,
                top = cellTop,
                maxWidth = (cellRight - cellLeft).coerceAtLeast(120f),
                isStory = false
            )
        }

        // Monthly mini bar chart
        val chartBars = SeasonCardSupport.limitBars(spec.bars)
        val chartTop = panelRect.bottom + 44f
        val chartBottom = h - 96f
        if (chartBars.isNotEmpty() && chartBottom - chartTop >= 160f) {
            drawMonthlyChart(
                canvas = canvas,
                title = spec.chartTitle,
                bars = chartBars,
                left = padX,
                right = w - padX,
                top = chartTop,
                bottom = chartBottom
            )
        }

        return bitmap
    }

    private fun drawMonthlyChart(
        canvas: Canvas,
        title: String?,
        bars: List<SeasonCardBar>,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float
    ) {
        var plotTop = top
        if (!title.isNullOrBlank()) {
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = SkiCardGenerator.COLOR_TEXT_SECONDARY
                textSize = 26f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            canvas.drawText(
                skiCardGenerator.ellipsizeText(title, titlePaint, right - left),
                left,
                top + 24f,
                titlePaint
            )
            plotTop = top + 50f
        }

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = SkiCardGenerator.COLOR_TEXT_SECONDARY
            textSize = 24f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val labelAreaHeight = 40f
        val plotBottom = bottom - labelAreaHeight
        val plotHeight = (plotBottom - plotTop).coerceAtLeast(40f)

        val fractions = SeasonCardSupport.barFractions(bars.map { it.value })
        val slotWidth = (right - left) / bars.size
        val barWidth = (slotWidth * 0.56f).coerceAtMost(84f)
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = SkiCardGenerator.COLOR_CYAN
        }
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xFF10151E.toInt()
        }

        for ((idx, bar) in bars.withIndex()) {
            val centerX = left + slotWidth * (idx + 0.5f)
            val trackRect = RectF(centerX - barWidth / 2f, plotTop, centerX + barWidth / 2f, plotBottom)
            canvas.drawRoundRect(trackRect, 14f, 14f, trackPaint)
            val fraction = fractions.getOrElse(idx) { 0f }
            if (fraction > 0f) {
                val barTop = plotBottom - plotHeight * fraction
                val barRect = RectF(trackRect.left, barTop, trackRect.right, plotBottom)
                canvas.drawRoundRect(barRect, 14f, 14f, barPaint)
            }
            canvas.drawText(bar.label, centerX, bottom - 6f, labelPaint)
        }
    }

    companion object {
        const val CARD_WIDTH_PX = 1080
        const val CARD_HEIGHT_PX = 1350
        private const val MAX_METRICS = 6
        private const val EXPORTS_SUBDIR = "exports"
        private const val PNG_MIME_TYPE = "image/png"
    }
}
