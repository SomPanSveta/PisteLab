package app.pistelab.android.ui.group

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import app.pistelab.android.BuildConfig
import app.pistelab.android.domain.engine.GroupRoomCrypto
import app.pistelab.android.domain.engine.QrMatrixGenerator
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Renders a high-contrast, camera-scannable PisteLab Group invite QR code PNG card and creates
 * a [FileProvider] share intent carrying BOTH the QR image (`EXTRA_STREAM`) and the clickable
 * HTTPS invite link (`EXTRA_TEXT`) so recipients can either tap the link or scan the QR code.
 */
object GroupQrShareHelper {

    private const val CARD_WIDTH_PX = 768
    private const val CARD_HEIGHT_PX = 960
    private const val QR_TARGET_SIZE_PX = 528
    private const val EXPORTS_SUBDIR = "exports"
    private const val PNG_MIME_TYPE = "image/png"

    private const val COLOR_BG = 0xFFFFFFFF.toInt()
    private const val COLOR_ACCENT = 0xFF00B8D4.toInt()
    private const val COLOR_BORDER = 0xFFDCE4EC.toInt()
    private const val COLOR_PILL_BG = 0xFFF1F5F9.toInt()
    private const val COLOR_TEXT_PRIMARY = 0xFF0A1420.toInt()
    private const val COLOR_TEXT_SECONDARY = 0xFF526071.toInt()
    private const val COLOR_TEXT_MUTED = 0xFF64748B.toInt()

    suspend fun buildQrAndLinkShareIntent(
        context: Context,
        roomCode: String,
        qrMatrix: QrMatrixGenerator.QrMatrix,
        subtitle: String,
        shareText: String
    ): Intent = withContext(Dispatchers.IO) {
        val safeCode = GroupRoomCrypto.normalizeRoomCode(roomCode).ifEmpty { "GROUP" }
        val exportDir = File(context.cacheDir, EXPORTS_SUBDIR)
        if (!exportDir.exists() && !exportDir.mkdirs()) {
            return@withContext buildFallbackTextShareIntent(shareText)
        }

        val fileName = "pistelab_group_$safeCode.png"
        val targetFile = File(exportDir, fileName)
        val bitmap = renderQrInviteCardBitmap(
            roomCode = safeCode,
            qrMatrix = qrMatrix,
            subtitle = subtitle
        )
        try {
            FileOutputStream(targetFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            bitmap.recycle()
        }

        val authority = "${BuildConfig.APPLICATION_ID}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, targetFile)

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = PNG_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_TEXT, shareText)
            putExtra(Intent.EXTRA_SUBJECT, "PisteLab • $safeCode")
            clipData = ClipData.newRawUri(fileName, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(sendIntent, null)
    }

    fun buildFallbackTextShareIntent(shareText: String): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        return Intent.createChooser(sendIntent, null)
    }

    internal fun renderQrInviteCardBitmap(
        roomCode: String,
        qrMatrix: QrMatrixGenerator.QrMatrix,
        subtitle: String
    ): Bitmap {
        val bitmap = createBitmap(CARD_WIDTH_PX, CARD_HEIGHT_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(COLOR_BG)

        // Subtle outer card border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = COLOR_BORDER
            strokeWidth = 4f
        }
        canvas.drawRoundRect(
            RectF(16f, 16f, CARD_WIDTH_PX - 16f, CARD_HEIGHT_PX - 16f),
            36f,
            36f,
            borderPaint
        )

        // Top cyan accent pill
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_ACCENT
        }
        canvas.drawRoundRect(
            RectF(CARD_WIDTH_PX / 2f - 72f, 44f, CARD_WIDTH_PX / 2f + 72f, 54f),
            5f,
            5f,
            accentPaint
        )

        // Brand title & localized subtitle
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textSize = 46f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("PisteLab", CARD_WIDTH_PX / 2f, 118f, titlePaint)

        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SECONDARY
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(subtitle.take(36), CARD_WIDTH_PX / 2f, 158f, subtitlePaint)

        // Pixel-aligned crisp QR matrix with generous quiet zone (>= 4 modules on every side)
        val modulePx = (QR_TARGET_SIZE_PX / qrMatrix.size).coerceAtLeast(8)
        val qrDrawSize = modulePx * qrMatrix.size
        val qrLeft = (CARD_WIDTH_PX - qrDrawSize) / 2
        val qrTop = 212

        val qrPaint = Paint().apply {
            style = Paint.Style.FILL
            color = Color.BLACK
            isAntiAlias = false
        }
        for (y in 0 until qrMatrix.size) {
            for (x in 0 until qrMatrix.size) {
                if (qrMatrix.isDark(x, y)) {
                    val left = (qrLeft + x * modulePx).toFloat()
                    val top = (qrTop + y * modulePx).toFloat()
                    canvas.drawRect(left, top, left + modulePx, top + modulePx, qrPaint)
                }
            }
        }

        // Room code pill below QR
        val pillTop = (qrTop + qrDrawSize + 44).toFloat()
        val pillRect = RectF(154f, pillTop, CARD_WIDTH_PX - 154f, pillTop + 92f)
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_PILL_BG
        }
        canvas.drawRoundRect(pillRect, 24f, 24f, pillPaint)
        canvas.drawRoundRect(pillRect, 24f, 24f, borderPaint)

        val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY
            textSize = 52f
            letterSpacing = 0.22f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val codeBaseline = pillRect.centerY() - (codePaint.descent() + codePaint.ascent()) / 2f
        canvas.drawText(roomCode, CARD_WIDTH_PX / 2f, codeBaseline, codePaint)

        // Subtle footer link host
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "sompansveta.github.io/PisteLab/group",
            CARD_WIDTH_PX / 2f,
            CARD_HEIGHT_PX - 44f,
            footerPaint
        )

        return bitmap
    }
}
