package app.pistelab.android.data.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import app.pistelab.android.BuildConfig
import app.pistelab.android.R
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.ui.history.TrackSilhouetteUi
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

enum class SkiCardAspectRatio(val widthPx: Int, val heightPx: Int) {
    STORY_9_16(widthPx = 1080, heightPx = 1920),
    POST_4_5(widthPx = 1080, heightPx = 1350)
}

data class SkiCardMetricSlot(
    val label: String,
    val valueText: String,
    val unitText: String,
    val accentColorArgb: Int
)

data class SkiCardRenderSpec(
    val title: String,
    val subtitleDate: String,
    val modeBadgeText: String,
    val conditionsLine: String?,
    val dayNote: String? = null,
    val aspectRatio: SkiCardAspectRatio,
    val backgroundPhotoUri: Uri? = null,
    val silhouette: TrackSilhouetteUi?,
    val metrics: List<SkiCardMetricSlot>,
    val fileDateSlug: String,
    val modeBadgeAccentArgb: Int = SkiCardGenerator.COLOR_CYAN
)

/**
 * Renders high-resolution (`1080x1920` Story or `1080x1350` Social Post) shareable OLED Bento
 * ski telemetry cards (either on pure Obsidian Topo background or overlaid on the user's own slope
 * photo) and prepares a [FileProvider] `image/png` share chooser intent.
 */
@Singleton
class SkiCardGenerator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {

    suspend fun renderPreviewBitmap(spec: SkiCardRenderSpec): Bitmap {
        val loadedPhoto = spec.backgroundPhotoUri?.let { uri ->
            withContext(ioDispatcher) {
                decodeDownsampledPhoto(
                    uri = uri,
                    reqWidth = spec.aspectRatio.widthPx,
                    reqHeight = spec.aspectRatio.heightPx
                )
            }
        }
        return withContext(defaultDispatcher) {
            drawCardBitmap(spec = spec, backgroundPhoto = loadedPhoto)
        }
    }

    suspend fun prepareShareIntent(
        bitmap: Bitmap,
        spec: SkiCardRenderSpec
    ): Intent = withContext(ioDispatcher) {
        val exportDir = File(context.cacheDir, EXPORTS_SUBDIR)
        if (!exportDir.exists() && !exportDir.mkdirs()) {
            throw IllegalStateException("Unable to create Ski Card export directory")
        }

        val ratioTag = if (spec.aspectRatio == SkiCardAspectRatio.STORY_9_16) "story" else "post"
        val safeDate = spec.fileDateSlug.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val fileName = "pistelab_card_${safeDate}_$ratioTag.png"
        val targetFile = File(exportDir, fileName)

        FileOutputStream(targetFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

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
            context.getString(R.string.skicard_share_chooser_title)
        )
    }

    private fun drawCardBitmap(
        spec: SkiCardRenderSpec,
        backgroundPhoto: Bitmap?
    ): Bitmap {
        val w = spec.aspectRatio.widthPx.toFloat()
        val h = spec.aspectRatio.heightPx.toFloat()
        val bitmap = createBitmap(spec.aspectRatio.widthPx, spec.aspectRatio.heightPx)
        val canvas = Canvas(bitmap)

        if (backgroundPhoto != null) {
            drawCenterCroppedPhoto(canvas, backgroundPhoto, w, h)
            // Dark gradient vignette top + bottom for crisp OLED telemetry legibility
            val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    h,
                    intArrayOf(
                        0xCC000000.toInt(),
                        0x33000000,
                        0x66000000,
                        0xEE000000.toInt()
                    ),
                    floatArrayOf(0f, 0.30f, 0.56f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w, h, scrimPaint)
        } else {
            drawObsidianTopoBackground(canvas, w, h)
        }

        val padX = 68f
        val isStory = spec.aspectRatio == SkiCardAspectRatio.STORY_9_16
        val topY = if (isStory) 112f else 76f

        // 1. Brand header ("Apex Carve" chevron + PisteLab + mode pill)
        drawBrandHeader(
            canvas = canvas,
            x = padX,
            y = topY,
            rightX = w - padX,
            modeBadge = spec.modeBadgeText,
            modeBadgeAccentArgb = spec.modeBadgeAccentArgb
        )

        // 2. Title & Date block
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_WHITE
            textSize = if (isStory) 66f else 58f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SECONDARY
            textSize = 32f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        val titleBaselineY = topY + if (isStory) 146f else 120f
        val clippedTitle = ellipsizeText(spec.title, titlePaint, w - padX * 2f)
        canvas.drawText(clippedTitle, padX, titleBaselineY, titlePaint)
        canvas.drawText(spec.subtitleDate, padX, titleBaselineY + 48f, subtitlePaint)

        var contentTopY = titleBaselineY + 76f
        if (!spec.conditionsLine.isNullOrBlank()) {
            val condPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_CYAN
                textSize = 28f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            val clippedCond = ellipsizeText(spec.conditionsLine, condPaint, w - padX * 2f)
            canvas.drawText(clippedCond, padX, contentTopY + 26f, condPaint)
            contentTopY += 52f
        }

        val cleanedNote = spec.dayNote?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanedNote != null) {
            val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_WHITE
                textSize = 28f
                typeface = Typeface.create("sans-serif-medium", Typeface.ITALIC)
            }
            val quoteText = "“$cleanedNote”"
            val maxPillTextW = (w - padX * 2f - 48f).coerceAtLeast(160f)
            val clippedNote = ellipsizeText(quoteText, notePaint, maxPillTextW)
            val textW = notePaint.measureText(clippedNote)
            val pillTop = contentTopY + 12f
            val pillHeight = 56f
            val pillRect = RectF(
                padX,
                pillTop,
                (padX + textW + 48f).coerceAtMost(w - padX),
                pillTop + pillHeight
            )
            val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (backgroundPhoto != null) 0xB80D121A.toInt() else 0xCC111824.toInt()
            }
            val pillStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = (spec.modeBadgeAccentArgb and 0x00FFFFFF) or 0x88000000.toInt()
            }
            canvas.drawRoundRect(pillRect, 28f, 28f, pillBg)
            canvas.drawRoundRect(pillRect, 28f, 28f, pillStroke)
            canvas.drawText(clippedNote, pillRect.left + 24f, pillTop + 37f, notePaint)
            contentTopY = pillRect.bottom + 14f
        }

        // 3. Bottom Bento Glass Telemetry Panel (2x2 Grid)
        val panelHeight = if (isStory) 430f else 372f
        val panelBottom = h - if (isStory) 104f else 70f
        val panelTop = panelBottom - panelHeight
        val panelRect = RectF(padX, panelTop, w - padX, panelBottom)

        val panelFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (backgroundPhoto != null) 0xD90D121A.toInt() else 0xF210151E.toInt()
        }
        val panelStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = COLOR_BORDER
        }
        canvas.drawRoundRect(panelRect, 48f, 48f, panelFill)
        canvas.drawRoundRect(panelRect, 48f, 48f, panelStroke)

        // Internal hairline cross dividers
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = COLOR_BORDER
        }
        val midX = (panelRect.left + panelRect.right) * 0.5f
        val midY = (panelRect.top + panelRect.bottom) * 0.5f
        canvas.drawLine(panelRect.left + 36f, midY, panelRect.right - 36f, midY, dividerPaint)
        canvas.drawLine(midX, panelRect.top + 36f, midX, panelRect.bottom - 36f, dividerPaint)

        val slots = spec.metrics.take(4)
        for ((idx, slot) in slots.withIndex()) {
            val col = idx % 2
            val row = idx / 2
            val cellLeft = if (col == 0) panelRect.left + 42f else midX + 36f
            val cellRight = if (col == 0) midX - 24f else panelRect.right - 36f
            val cellTop = if (row == 0) panelRect.top + 42f else midY + 34f
            drawMetricCell(
                canvas = canvas,
                slot = slot,
                left = cellLeft,
                top = cellTop,
                maxWidth = (cellRight - cellLeft).coerceAtLeast(120f),
                isStory = isStory
            )
        }

        // 4. Centerpiece Speed-Gradient GPS Track Silhouette
        val trackAreaTop = contentTopY + 28f
        val trackAreaBottom = panelTop - 36f
        if (trackAreaBottom - trackAreaTop >= 180f && spec.silhouette != null && spec.silhouette.segments.isNotEmpty()) {
            val trackRect = RectF(
                padX + 44f,
                trackAreaTop + 24f,
                w - padX - 44f,
                trackAreaBottom - 24f
            )
            drawSpeedGradientSilhouette(
                canvas = canvas,
                silhouette = spec.silhouette,
                bounds = trackRect,
                hasPhotoBg = backgroundPhoto != null
            )
        }

        return bitmap
    }

    internal fun drawObsidianTopoBackground(canvas: Canvas, w: Float, h: Float) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                w,
                h,
                intArrayOf(0xFF070C14.toInt(), 0xFF000000.toInt(), 0xFF050A12.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val contourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            color = 0xFF121D2E.toInt()
        }
        for (idx in 0..8) {
            val baseY = h * (0.14f + idx * 0.095f)
            val path = Path().apply {
                moveTo(-40f, baseY)
                cubicTo(
                    w * 0.28f,
                    baseY - 75f - (idx % 3) * 22f,
                    w * 0.68f,
                    baseY + 85f,
                    w + 40f,
                    baseY - 35f
                )
            }
            canvas.drawPath(path, contourPaint)
        }
    }

    internal fun drawBrandHeader(
        canvas: Canvas,
        x: Float,
        y: Float,
        rightX: Float,
        modeBadge: String,
        modeBadgeAccentArgb: Int = COLOR_CYAN
    ) {
        val chevronPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 7f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = COLOR_WHITE
        }
        val chevron = Path().apply {
            moveTo(x, y + 36f)
            lineTo(x + 20f, y)
            lineTo(x + 40f, y + 36f)
        }
        canvas.drawPath(chevron, chevronPaint)

        val carvePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
            color = COLOR_CYAN
        }
        val carve = Path().apply {
            moveTo(x + 20f, y + 15f)
            cubicTo(x + 26f, y + 20f, x + 14f, y + 28f, x + 24f, y + 38f)
        }
        canvas.drawPath(carve, carvePaint)

        val brandTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_WHITE
            textSize = 36f
            letterSpacing = 0.04f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        canvas.drawText("PisteLab", x + 56f, y + 32f, brandTextPaint)

        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = modeBadgeAccentArgb
            textSize = 24f
            letterSpacing = 0.06f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        val textW = badgeTextPaint.measureText(modeBadge)
        val pillRect = RectF(rightX - textW - 44f, y - 2f, rightX, y + 44f)
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = (modeBadgeAccentArgb and 0x00FFFFFF) or 0x33000000
        }
        val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = modeBadgeAccentArgb
        }
        canvas.drawRoundRect(pillRect, 22f, 22f, pillBg)
        canvas.drawRoundRect(pillRect, 22f, 22f, pillBorder)
        canvas.drawText(modeBadge, pillRect.left + 22f, y + 29f, badgeTextPaint)
    }

    internal fun drawMetricCell(
        canvas: Canvas,
        slot: SkiCardMetricSlot,
        left: Float,
        top: Float,
        maxWidth: Float,
        isStory: Boolean
    ) {
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = slot.accentColorArgb
        }
        canvas.drawCircle(left + 8f, top + 12f, 8f, dotPaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SECONDARY
            textSize = 25f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val clippedLabel = ellipsizeText(slot.label, labelPaint, maxWidth - 28f)
        canvas.drawText(clippedLabel, left + 26f, top + 21f, labelPaint)

        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_WHITE
            textSize = if (isStory) 68f else 58f
            fontFeatureSettings = "tnum"
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SECONDARY
            textSize = 28f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        val unitW = if (slot.unitText.isNotBlank()) unitPaint.measureText(slot.unitText) + 12f else 0f
        while (valuePaint.textSize > 36f &&
            valuePaint.measureText(slot.valueText) + unitW > maxWidth
        ) {
            valuePaint.textSize -= 4f
        }

        val valueBaseline = top + if (isStory) 104f else 92f
        canvas.drawText(slot.valueText, left, valueBaseline, valuePaint)
        if (slot.unitText.isNotBlank()) {
            val valW = valuePaint.measureText(slot.valueText)
            canvas.drawText(slot.unitText, left + valW + 10f, valueBaseline - 4f, unitPaint)
        }
    }

    private fun drawSpeedGradientSilhouette(
        canvas: Canvas,
        silhouette: TrackSilhouetteUi,
        bounds: RectF,
        hasPhotoBg: Boolean
    ) {
        val bw = bounds.width()
        val bh = bounds.height()

        val casingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (hasPhotoBg) 22f else 18f
            strokeCap = Paint.Cap.ROUND
            color = 0xCC000000.toInt()
        }
        for (seg in silhouette.segments) {
            canvas.drawLine(
                bounds.left + seg.start.x * bw,
                bounds.top + seg.start.y * bh,
                bounds.left + seg.end.x * bw,
                bounds.top + seg.end.y * bh,
                casingPaint
            )
        }

        val segPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 11f
            strokeCap = Paint.Cap.ROUND
        }
        for (seg in silhouette.segments) {
            segPaint.color = parseHexArgb(seg.colorHex)
            canvas.drawLine(
                bounds.left + seg.start.x * bw,
                bounds.top + seg.start.y * bh,
                bounds.left + seg.end.x * bw,
                bounds.top + seg.end.y * bh,
                segPaint
            )
        }

        val startPt = silhouette.vertices.firstOrNull()
        val endPt = silhouette.vertices.lastOrNull()
        val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        if (startPt != null) {
            val sx = bounds.left + startPt.x * bw
            val sy = bounds.top + startPt.y * bh
            markerPaint.color = 0xFF000000.toInt()
            canvas.drawCircle(sx, sy, 16f, markerPaint)
            markerPaint.color = COLOR_GREEN
            canvas.drawCircle(sx, sy, 11f, markerPaint)
        }
        if (endPt != null) {
            val ex = bounds.left + endPt.x * bw
            val ey = bounds.top + endPt.y * bh
            markerPaint.color = COLOR_WHITE
            canvas.drawCircle(ex, ey, 16f, markerPaint)
            markerPaint.color = COLOR_RED
            canvas.drawCircle(ex, ey, 10f, markerPaint)
        }
    }

    private fun drawCenterCroppedPhoto(
        canvas: Canvas,
        photo: Bitmap,
        destW: Float,
        destH: Float
    ) {
        val scale = max(destW / photo.width.toFloat(), destH / photo.height.toFloat())
        val scaledW = photo.width * scale
        val scaledH = photo.height * scale
        val dx = (destW - scaledW) * 0.5f
        val dy = (destH - scaledH) * 0.5f
        val destRect = RectF(dx, dy, dx + scaledW, dy + scaledH)
        canvas.drawBitmap(photo, null, destRect, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun decodeDownsampledPhoto(uri: Uri, reqWidth: Int, reqHeight: Int): Bitmap? {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

            var sampleSize = 1
            while ((boundsOpts.outWidth / (sampleSize * 2)) >= reqWidth &&
                (boundsOpts.outHeight / (sampleSize * 2)) >= reqHeight
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val rotationDeg = context.contentResolver.openInputStream(uri)?.use { exifStream ->
                when (
                    ExifInterface(exifStream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f

            if (rotationDeg == 0f) {
                rawBitmap
            } else {
                val matrix = Matrix().apply { postRotate(rotationDeg) }
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
            }
        }.getOrNull()
    }

    internal fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
            end -= 1
        }
        return text.substring(0, end).trimEnd() + ellipsis
    }

    private fun parseHexArgb(hex: String): Int {
        val clean = hex.trim().removePrefix("#")
        val rgb = clean.toLongOrNull(16) ?: return COLOR_CYAN
        return (0xFF000000L or rgb).toInt()
    }

    companion object {
        private const val EXPORTS_SUBDIR = "exports"
        private const val PNG_MIME_TYPE = "image/png"

        const val COLOR_WHITE = 0xFFFFFFFF.toInt()
        const val COLOR_TEXT_SECONDARY = 0xFFA3B0C2.toInt()
        const val COLOR_BORDER = 0xFF1C2430.toInt()
        const val COLOR_CYAN = 0xFF00E5FF.toInt()
        const val COLOR_GREEN = 0xFF22E58A.toInt()
        const val COLOR_AMBER = 0xFFFFB300.toInt()
        const val COLOR_RED = 0xFFFF2D2D.toInt()
    }
}
