package app.pistelab.android.data.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.view.Surface
import androidx.core.content.FileProvider
import app.pistelab.android.BuildConfig
import app.pistelab.android.R
import app.pistelab.android.data.map.HistoryMapThumbnailRepository
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.replay.ReplayFrame
import app.pistelab.android.domain.replay.ReplayTimeline
import app.pistelab.android.domain.replay.ReplayTimelineEngine
import app.pistelab.android.domain.repository.SessionSilhouetteSample
import app.pistelab.android.ui.history.HistoryMapThumbnailMath
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.map.SpeedColorInterpolator
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Parameters for rendering a 9:16 vertical MP4 replay recap video.
 */
data class ReplayVideoExportSpec(
    val title: String,
    val subtitleDate: String,
    val badgeLabel: String,
    val timeline: ReplayTimeline,
    val measurementSystem: MeasurementSystem,
    val fileSlug: String,
    val speedLabel: String,
    val altitudeLabel: String,
    val verticalDropLabel: String,
    val maxSpeedLabel: String,
    val distanceLabel: String,
    val heartRateLabel: String,
    val lateralGLabel: String,
    val bpmUnitLabel: String
)

/**
 * Pure Android SDK (`MediaCodec` H.264/AVC + `Surface` Canvas + `MediaMuxer`) 9:16 vertical MP4
 * exporter for PisteLab ski runs and full ski days — zero external FFmpeg binaries.
 *
 * Features:
 * - Renders `720x1280` (9:16) @ 30fps vertical video (10–14 seconds + end hold frame).
 * - Uses cached light OpenTopoMap + local OSM / OpenSnowMap topographic basemap (with a crisp
 *   high-contrast dark alpine contour fallback when offline).
 * - Animates progressive speed-colored GPS trails, glowing skier marker, and live localized
 *   telemetry HUD.
 * - Automatic codec profile/resolution fallback and clean cancellation + FileProvider sharing.
 */
@Singleton
class ReplayVideoExporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val mapThumbnailRepository: HistoryMapThumbnailRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    private data class EncoderAttemptConfig(
        val width: Int,
        val height: Int,
        val fps: Int,
        val bitrateBps: Int,
        val forceBaselineProfile: Boolean
    )

    private data class ProjectedVertex(
        val x: Float,
        val y: Float,
        val colorArgb: Int,
        val activityState: ActivityState
    )

    suspend fun exportReplayVideo(
        spec: ReplayVideoExportSpec,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(ioDispatcher) {
        if (!spec.timeline.isPlayable) {
            return@withContext Result.failure(
                IllegalStateException("Replay timeline requires at least 2 points")
            )
        }

        val exportDir = File(context.cacheDir, EXPORTS_SUBDIR)
        if (!exportDir.exists() && !exportDir.mkdirs()) {
            return@withContext Result.failure(
                IllegalStateException("Unable to create video export directory")
            )
        }
        pruneOldReplayVideos(exportDir)

        val safeSlug = spec.fileSlug.replace(Regex("[^A-Za-z0-9_-]"), "_").take(48)
        val outputFile = File(exportDir, "pistelab_replay_${safeSlug}_${System.currentTimeMillis()}.mp4")

        onProgress(2)
        currentCoroutineContext().ensureActive()

        val attempts = listOf(
            EncoderAttemptConfig(
                width = PRIMARY_WIDTH,
                height = PRIMARY_HEIGHT,
                fps = PRIMARY_FPS,
                bitrateBps = PRIMARY_BITRATE_BPS,
                forceBaselineProfile = false
            ),
            EncoderAttemptConfig(
                width = PRIMARY_WIDTH,
                height = PRIMARY_HEIGHT,
                fps = PRIMARY_FPS,
                bitrateBps = FALLBACK_BITRATE_BPS,
                forceBaselineProfile = true
            ),
            EncoderAttemptConfig(
                width = FALLBACK_WIDTH,
                height = FALLBACK_HEIGHT,
                fps = FALLBACK_FPS,
                bitrateBps = LOW_FALLBACK_BITRATE_BPS,
                forceBaselineProfile = false
            )
        )

        var lastError: Throwable? = null
        for (cfg in attempts) {
            currentCoroutineContext().ensureActive()
            if (outputFile.exists()) {
                outputFile.delete()
            }
            try {
                encodeWithConfig(
                    spec = spec,
                    config = cfg,
                    outputFile = outputFile,
                    onProgress = onProgress
                )
                if (outputFile.isFile && outputFile.length() > 0L) {
                    onProgress(100)
                    return@withContext Result.success(outputFile)
                }
                lastError = IllegalStateException("Encoded MP4 file was empty")
            } catch (ce: CancellationException) {
                runCatching { outputFile.delete() }
                throw ce
            } catch (t: Throwable) {
                lastError = t
                runCatching { outputFile.delete() }
            }
        }

        Result.failure(lastError ?: IllegalStateException("Video encoding failed"))
    }

    fun buildShareIntent(mp4File: File): Intent {
        val authority = "${BuildConfig.APPLICATION_ID}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, mp4File)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = MP4_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, contentUri)
            clipData = ClipData.newRawUri(mp4File.name, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(
            sendIntent,
            context.getString(R.string.replay_share_chooser_title)
        )
    }

    private suspend fun encodeWithConfig(
        spec: ReplayVideoExportSpec,
        config: EncoderAttemptConfig,
        outputFile: File,
        onProgress: (Int) -> Unit
    ) {
        val timeline = spec.timeline
        val silhouetteSamples = timeline.samples.map { sample ->
            SessionSilhouetteSample(
                latitude = sample.latitude,
                longitude = sample.longitude,
                speedMps = sample.speedMps
            )
        }

        // Compute Mercator viewport with generous vertical padding so the track sits cleanly
        // between the top brand header and bottom telemetry Bento panel.
        val viewport = HistoryMapThumbnailMath.computeViewport(
            samples = silhouetteSamples,
            targetWidthPx = config.width,
            targetHeightPx = config.height,
            paddingFraction = 0.27f
        )

        // Fetch light topographic OpenTopoMap background (falls back to offline alpine dark canvas)
        val topoBasemap: Bitmap? = if (viewport != null) {
            runCatching {
                mapThumbnailRepository.loadCustomMapBitmap(
                    viewport = viewport,
                    widthPx = config.width,
                    heightPx = config.height,
                    isDarkTheme = false
                )
            }.getOrNull()
        } else {
            null
        }
        onProgress(10)
        currentCoroutineContext().ensureActive()

        // Pre-project all timeline sample vertices to exact canvas pixel coordinates
        val peakSpeedRef = max(timeline.maxSpeedMps, 12f)
        val projectedVertices = buildProjectedVertices(
            timeline = timeline,
            viewport = viewport,
            width = config.width.toFloat(),
            height = config.height.toFloat(),
            peakSpeedRef = peakSpeedRef
        )

        // Duration: 10s for short single runs, 12s for typical runs, 14s for full days (+1.2s hold)
        val motionDurationSec = when {
            !timeline.isSingleRun -> 13.5f
            timeline.totalDurationMs <= 45_000L -> 10.0f
            else -> 12.0f
        }
        val motionFrames = (motionDurationSec * config.fps).toInt().coerceAtLeast(config.fps * 8)
        val holdFrames = (1.2f * config.fps).toInt().coerceAtLeast(15)
        val totalFrames = motionFrames + holdFrames
        val frameDurationUs = 1_000_000L / config.fps.toLong()

        val format = MediaFormat.createVideoFormat(
            MediaFormat.MIMETYPE_VIDEO_AVC,
            config.width,
            config.height
        ).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
            )
            setInteger(MediaFormat.KEY_BIT_RATE, config.bitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, config.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            }
            if (config.forceBaselineProfile) {
                setInteger(
                    MediaFormat.KEY_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline
                )
                setInteger(
                    MediaFormat.KEY_LEVEL,
                    MediaCodecInfo.CodecProfileLevel.AVCLevel31
                )
            }
        }

        var codec: MediaCodec? = null
        var inputSurface: Surface? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var videoTrackIndex = -1
        var encodedFrameCount = 0L

        val renderer = FrameRenderer(
            width = config.width.toFloat(),
            height = config.height.toFloat(),
            spec = spec,
            basemap = topoBasemap,
            projectedVertices = projectedVertices,
            viewport = viewport,
            peakSpeedRef = peakSpeedRef
        )

        try {
            val createdCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec = createdCodec
            createdCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = createdCodec.createInputSurface()
            inputSurface = surface
            createdCodec.start()

            val createdMuxer = MediaMuxer(
                outputFile.absolutePath,
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            )
            muxer = createdMuxer

            val bufferInfo = MediaCodec.BufferInfo()
            var lastReportedPct = 10

            for (frameIdx in 0 until totalFrames) {
                currentCoroutineContext().ensureActive()

                val progress = if (frameIdx < motionFrames) {
                    frameIdx.toFloat() / max(1, motionFrames - 1).toFloat()
                } else {
                    1f
                }
                val frame = ReplayTimelineEngine.sampleAt(
                    timeline = timeline,
                    progress = progress,
                    is3dFlyover = false
                ) ?: break

                val pulsePhase = (frameIdx % config.fps).toFloat() / config.fps.toFloat()

                val canvas = lockBestCanvas(surface)
                try {
                    renderer.drawFrame(
                        canvas = canvas,
                        frame = frame,
                        pulsePhase = pulsePhase
                    )
                } finally {
                    surface.unlockCanvasAndPost(canvas)
                }

                val drainResult = drainEncoder(
                    codec = createdCodec,
                    muxer = createdMuxer,
                    bufferInfo = bufferInfo,
                    endOfStream = false,
                    currentTrackIndex = videoTrackIndex,
                    isMuxerStarted = muxerStarted,
                    encodedFrameCount = encodedFrameCount,
                    frameDurationUs = frameDurationUs
                )
                videoTrackIndex = drainResult.trackIndex
                muxerStarted = drainResult.muxerStarted
                encodedFrameCount = drainResult.encodedFrameCount

                val pct = 10 + ((frameIdx + 1) * 86 / totalFrames)
                if (pct > lastReportedPct) {
                    lastReportedPct = pct
                    onProgress(pct.coerceIn(10, 96))
                }
            }

            createdCodec.signalEndOfInputStream()
            val finalDrain = drainEncoder(
                codec = createdCodec,
                muxer = createdMuxer,
                bufferInfo = bufferInfo,
                endOfStream = true,
                currentTrackIndex = videoTrackIndex,
                isMuxerStarted = muxerStarted,
                encodedFrameCount = encodedFrameCount,
                frameDurationUs = frameDurationUs
            )
            muxerStarted = finalDrain.muxerStarted
            if (!muxerStarted || finalDrain.encodedFrameCount <= 0L) {
                throw IllegalStateException("MediaCodec produced zero video frames")
            }
            onProgress(98)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { inputSurface?.release() }
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            if (topoBasemap != null && !topoBasemap.isRecycled) {
                topoBasemap.recycle()
            }
        }
    }

    private data class DrainState(
        val trackIndex: Int,
        val muxerStarted: Boolean,
        val encodedFrameCount: Long
    )

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        currentTrackIndex: Int,
        isMuxerStarted: Boolean,
        encodedFrameCount: Long,
        frameDurationUs: Long
    ): DrainState {
        var trackIdx = currentTrackIndex
        var started = isMuxerStarted
        var frameCount = encodedFrameCount
        val timeoutUs = if (endOfStream) 10_000L else 0L
        var emptyTries = 0

        while (true) {
            val outputIndex = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                    emptyTries++
                    if (emptyTries > MAX_EOS_DRAIN_RETRIES) break
                }

                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (started) {
                        throw IllegalStateException("MediaCodec output format changed twice")
                    }
                    trackIdx = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    started = true
                }

                outputIndex >= 0 -> {
                    emptyTries = 0
                    val encodedData = codec.getOutputBuffer(outputIndex)
                        ?: throw IllegalStateException("MediaCodec output buffer $outputIndex was null")

                    val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (isConfig) {
                        bufferInfo.size = 0
                    }

                    if (bufferInfo.size > 0 && started) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        // Enforce deterministic monotonic 30fps presentation timestamps
                        bufferInfo.presentationTimeUs = frameCount * frameDurationUs
                        muxer.writeSampleData(trackIdx, encodedData, bufferInfo)
                        frameCount += 1L
                    }

                    codec.releaseOutputBuffer(outputIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }

        return DrainState(
            trackIndex = trackIdx,
            muxerStarted = started,
            encodedFrameCount = frameCount
        )
    }

    private fun lockBestCanvas(surface: Surface): Canvas {
        return try {
            surface.lockHardwareCanvas()
        } catch (_: Throwable) {
            surface.lockCanvas(null)
        }
    }

    private fun buildProjectedVertices(
        timeline: ReplayTimeline,
        viewport: app.pistelab.android.ui.history.HistoryMapViewportSpec?,
        width: Float,
        height: Float,
        peakSpeedRef: Float
    ): List<ProjectedVertex> {
        val samples = timeline.samples
        if (samples.isEmpty()) return emptyList()

        val out = ArrayList<ProjectedVertex>(samples.size)
        if (viewport != null) {
            val spanWx = max(viewport.maxWx - viewport.minWx, 1e-9)
            val spanWy = max(viewport.maxWy - viewport.minWy, 1e-9)
            for (s in samples) {
                val wx = HistoryMapThumbnailMath.lonToMercatorX(s.longitude)
                val wy = HistoryMapThumbnailMath.latToMercatorY(s.latitude)
                val px = (((wx - viewport.minWx) / spanWx).toFloat() * width)
                val py = (((wy - viewport.minWy) / spanWy).toFloat() * height)
                val color = resolveSampleColorArgb(s.activityState, s.speedMps, peakSpeedRef)
                out.add(ProjectedVertex(px, py, color, s.activityState))
            }
        } else {
            val cx = width * 0.5f
            val cy = height * 0.5f
            for (s in samples) {
                val color = resolveSampleColorArgb(s.activityState, s.speedMps, peakSpeedRef)
                out.add(ProjectedVertex(cx, cy, color, s.activityState))
            }
        }
        return out
    }

    private fun resolveSampleColorArgb(
        state: ActivityState,
        speedMps: Float,
        peakSpeedRef: Float
    ): Int {
        return when (state) {
            ActivityState.LIFT -> COLOR_LIFT_SLATE
            ActivityState.SKINNING -> COLOR_GREEN
            else -> parseHexArgb(SpeedColorInterpolator.colorHexForSpeed(speedMps, peakSpeedRef))
        }
    }

    private fun pruneOldReplayVideos(dir: File) {
        runCatching {
            val replayFiles = dir.listFiles { f ->
                f.isFile && f.name.startsWith("pistelab_replay_") && f.name.endsWith(".mp4")
            } ?: return
            if (replayFiles.size <= MAX_CACHED_REPLAY_VIDEOS) return
            replayFiles.sortBy { it.lastModified() }
            val toDelete = replayFiles.size - MAX_CACHED_REPLAY_VIDEOS
            for (i in 0 until toDelete) {
                replayFiles[i].delete()
            }
        }
    }

    /**
     * Reusable per-frame 9:16 vertical Canvas renderer (avoids per-frame Paint/Shader allocations).
     */
    private inner class FrameRenderer(
        private val width: Float,
        private val height: Float,
        private val spec: ReplayVideoExportSpec,
        private val basemap: Bitmap?,
        private val projectedVertices: List<ProjectedVertex>,
        private val viewport: app.pistelab.android.ui.history.HistoryMapViewportSpec?,
        private val peakSpeedRef: Float
    ) {
        private val scale = width / 720f
        private val padX = 36f * scale
        private val hasMapBg = basemap != null && !basemap.isRecycled

        private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val bgFallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width, height,
                intArrayOf(0xFF070D17.toInt(), 0xFF000000.toInt(), 0xFF060C16.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        private val contourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * scale
            color = 0xFF152236.toInt()
        }
        private val topScrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, height * 0.26f,
                intArrayOf(0xE8000000.toInt(), 0xB8000000.toInt(), 0x00000000),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        private val bottomScrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, height * 0.66f, 0f, height,
                intArrayOf(0x00000000, 0xCC000000.toInt(), 0xF5000000.toInt()),
                floatArrayOf(0f, 0.36f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        private val ghostTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f * scale
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = if (hasMapBg) 0x550F172A else 0x38FFFFFF
        }
        private val trailCasingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 12f * scale
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = 0xCC05080D.toInt()
        }
        private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 7f * scale
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val liftTrailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.5f * scale
            strokeCap = Paint.Cap.ROUND
            color = COLOR_LIFT_SLATE
            pathEffect = DashPathEffect(floatArrayOf(10f * scale, 8f * scale), 0f)
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val chevronPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.5f * scale
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = COLOR_WHITE
        }
        private val carvePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.8f * scale
            strokeCap = Paint.Cap.ROUND
            color = COLOR_CYAN
        }
        private val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_WHITE
            textSize = 24f * scale
            letterSpacing = 0.04f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_CYAN
            textSize = 16f * scale
            letterSpacing = 0.06f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_WHITE
            textSize = 36f * scale
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        private val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SECONDARY
            textSize = 20f * scale
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        private val heroValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_CYAN
            textSize = 64f * scale
            fontFeatureSettings = "tnum"
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        private val heroUnitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SECONDARY
            textSize = 22f * scale
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        private val cellLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SECONDARY
            textSize = 16f * scale
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        private val cellValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_WHITE
            textSize = 28f * scale
            fontFeatureSettings = "tnum"
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        private val watermarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xAA94A3B8.toInt()
            textSize = 15f * scale
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        private val ghostPath: Path = Path().apply {
            if (projectedVertices.size >= 2) {
                moveTo(projectedVertices[0].x, projectedVertices[0].y)
                for (i in 1 until projectedVertices.size) {
                    lineTo(projectedVertices[i].x, projectedVertices[i].y)
                }
            }
        }
        private val contourPaths: List<Path> = List(9) { idx ->
            val baseY = height * (0.14f + idx * 0.095f)
            Path().apply {
                moveTo(-30f * scale, baseY)
                cubicTo(
                    width * 0.28f,
                    baseY - (54f + (idx % 3) * 16f) * scale,
                    width * 0.68f,
                    baseY + 58f * scale,
                    width + 30f * scale,
                    baseY - 24f * scale
                )
            }
        }
        private val clippedTitle = ellipsizeText(spec.title, titlePaint, width - padX * 2f)
        private val panelRect = RectF(
            padX,
            height - 322f * scale,
            width - padX,
            height - 54f * scale
        )
        private val maxSpeedFormatted = UnitFormatter.formatDetailSpeed(
            speedMps = spec.timeline.maxSpeedMps,
            preference = spec.measurementSystem
        )
        private val maxSpeedText = "${maxSpeedFormatted.numericText} ${context.getString(maxSpeedFormatted.unitResId)}"

        fun drawFrame(canvas: Canvas, frame: ReplayFrame, pulsePhase: Float) {
            // 1. Background: cached light OpenTopoMap or high-contrast dark alpine fallback
            if (hasMapBg && basemap != null) {
                canvas.drawBitmap(basemap, null, RectF(0f, 0f, width, height), bitmapPaint)
            } else {
                canvas.drawRect(0f, 0f, width, height, bgFallbackPaint)
                for (cPath in contourPaths) {
                    canvas.drawPath(cPath, contourPaint)
                }
            }

            // 2. Top & bottom vignette scrims for crisp OLED telemetry legibility
            canvas.drawRect(0f, 0f, width, height * 0.26f, topScrimPaint)
            canvas.drawRect(0f, height * 0.66f, width, height, bottomScrimPaint)

            // 3. Full track faint preview + progressive speed-colored active trail + glowing skier
            drawTrackAndSkier(canvas, frame, pulsePhase)

            // 4. Top Brand + Title HUD
            drawTopHeader(canvas)

            // 5. Bottom OLED Bento Telemetry HUD + Progress Bar + Watermark
            drawBottomTelemetryPanel(canvas, frame)
        }

        private fun drawTrackAndSkier(canvas: Canvas, frame: ReplayFrame, pulsePhase: Float) {
            if (projectedVertices.size < 2) return

            // Faint full-track ghost preview
            canvas.drawPath(ghostPath, ghostTrackPaint)

            val currPt = projectCoordinate(frame.latitude, frame.longitude)
            val activeEndIdx = frame.activeTrailIndex.coerceIn(0, projectedVertices.lastIndex)

            // Progressive trail casing
            for (i in 0 until activeEndIdx) {
                val a = projectedVertices[i]
                val b = projectedVertices[i + 1]
                if (a.activityState != ActivityState.LIFT) {
                    canvas.drawLine(a.x, a.y, b.x, b.y, trailCasingPaint)
                }
            }
            if (activeEndIdx in projectedVertices.indices) {
                val tail = projectedVertices[activeEndIdx]
                if (frame.activityState != ActivityState.LIFT) {
                    canvas.drawLine(tail.x, tail.y, currPt.first, currPt.second, trailCasingPaint)
                }
            }

            // Progressive speed-colored inner trail
            for (i in 0 until activeEndIdx) {
                val a = projectedVertices[i]
                val b = projectedVertices[i + 1]
                if (a.activityState == ActivityState.LIFT) {
                    canvas.drawLine(a.x, a.y, b.x, b.y, liftTrailPaint)
                } else {
                    trailPaint.color = b.colorArgb
                    canvas.drawLine(a.x, a.y, b.x, b.y, trailPaint)
                }
            }
            if (activeEndIdx in projectedVertices.indices) {
                val tail = projectedVertices[activeEndIdx]
                if (frame.activityState == ActivityState.LIFT) {
                    canvas.drawLine(tail.x, tail.y, currPt.first, currPt.second, liftTrailPaint)
                } else {
                    trailPaint.color = resolveSampleColorArgb(
                        state = frame.activityState,
                        speedMps = frame.speedMps,
                        peakSpeedRef = peakSpeedRef
                    )
                    canvas.drawLine(tail.x, tail.y, currPt.first, currPt.second, trailPaint)
                }
            }

            // Start dot
            val startV = projectedVertices.first()
            fillPaint.color = 0xFF000000.toInt()
            canvas.drawCircle(startV.x, startV.y, 10f * scale, fillPaint)
            fillPaint.color = COLOR_GREEN
            canvas.drawCircle(startV.x, startV.y, 6.5f * scale, fillPaint)

            // Pulsing glowing skier marker
            val sx = currPt.first
            val sy = currPt.second
            val pulseRadius = (18f + 16f * sin(pulsePhase * Math.PI).toFloat()) * scale
            val pulseAlpha = ((1f - pulsePhase) * 140f).toInt().coerceIn(28, 150)
            val accentColor = resolveSampleColorArgb(
                state = frame.activityState,
                speedMps = frame.speedMps,
                peakSpeedRef = peakSpeedRef
            )
            fillPaint.color = (accentColor and 0x00FFFFFF) or (pulseAlpha shl 24)
            canvas.drawCircle(sx, sy, pulseRadius, fillPaint)

            // Outer white ring + dark halo + vibrant core
            fillPaint.color = 0xDD000000.toInt()
            canvas.drawCircle(sx, sy, 15f * scale, fillPaint)
            fillPaint.color = COLOR_WHITE
            canvas.drawCircle(sx, sy, 12.5f * scale, fillPaint)
            fillPaint.color = accentColor
            canvas.drawCircle(sx, sy, 8.5f * scale, fillPaint)

            // Subtle directional heading nose pointer
            val headingRad = Math.toRadians(frame.headingDeg.toDouble())
            val noseDist = 19f * scale
            val nx = sx + (sin(headingRad) * noseDist).toFloat()
            val ny = sy - (cos(headingRad) * noseDist).toFloat()
            fillPaint.color = COLOR_WHITE
            canvas.drawCircle(nx, ny, 3.2f * scale, fillPaint)
        }

        private fun drawTopHeader(canvas: Canvas) {
            val topY = 52f * scale

            // Apex Carve chevron + PisteLab
            val chevron = Path().apply {
                moveTo(padX, topY + 24f * scale)
                lineTo(padX + 13f * scale, topY)
                lineTo(padX + 26f * scale, topY + 24f * scale)
            }
            canvas.drawPath(chevron, chevronPaint)

            val carve = Path().apply {
                moveTo(padX + 13f * scale, topY + 10f * scale)
                cubicTo(
                    padX + 17f * scale, topY + 13f * scale,
                    padX + 9f * scale, topY + 19f * scale,
                    padX + 16f * scale, topY + 25f * scale
                )
            }
            canvas.drawPath(carve, carvePaint)
            canvas.drawText("PisteLab", padX + 38f * scale, topY + 21f * scale, brandPaint)

            // Right mode/run badge pill
            val badgeText = spec.badgeLabel.uppercase(Locale.getDefault())
            val badgeW = badgePaint.measureText(badgeText)
            val pillRect = RectF(
                width - padX - badgeW - 28f * scale,
                topY - 2f * scale,
                width - padX,
                topY + 28f * scale
            )
            fillPaint.color = 0x3300E5FF
            canvas.drawRoundRect(pillRect, 15f * scale, 15f * scale, fillPaint)
            strokePaint.color = COLOR_CYAN
            strokePaint.strokeWidth = 1.6f * scale
            canvas.drawRoundRect(pillRect, 15f * scale, 15f * scale, strokePaint)
            canvas.drawText(badgeText, pillRect.left + 14f * scale, topY + 19f * scale, badgePaint)

            // Resort / Run title + Date
            canvas.drawText(clippedTitle, padX, topY + 76f * scale, titlePaint)
            canvas.drawText(spec.subtitleDate, padX, topY + 106f * scale, subtitlePaint)
        }

        private fun drawBottomTelemetryPanel(canvas: Canvas, frame: ReplayFrame) {
            // Bento glass dark panel
            fillPaint.color = 0xE60B1018.toInt()
            canvas.drawRoundRect(panelRect, 28f * scale, 28f * scale, fillPaint)
            strokePaint.color = COLOR_BORDER
            strokePaint.strokeWidth = 1.8f * scale
            canvas.drawRoundRect(panelRect, 28f * scale, 28f * scale, strokePaint)

            val innerLeft = panelRect.left + 24f * scale
            val innerRight = panelRect.right - 24f * scale
            val topRowY = panelRect.top + 30f * scale

            // Top section of Bento HUD: Live Speed (left hero) + Max Speed / HR / G pill (right)
            val liveSpeedFmt = UnitFormatter.formatLiveSpeed(
                speedMps = frame.speedMps,
                preference = spec.measurementSystem
            )
            val speedUnitStr = context.getString(liveSpeedFmt.unitResId)
            canvas.drawText(spec.speedLabel.uppercase(Locale.getDefault()), innerLeft, topRowY, cellLabelPaint)
            val speedBaseline = topRowY + 58f * scale
            canvas.drawText(liveSpeedFmt.numericText, innerLeft, speedBaseline, heroValuePaint)
            val numW = heroValuePaint.measureText(liveSpeedFmt.numericText)
            canvas.drawText(speedUnitStr, innerLeft + numW + 8f * scale, speedBaseline - 4f * scale, heroUnitPaint)

            // Right side of top row: Peak Speed + optional HR or Lateral G
            val rightColX = panelRect.centerX() + 18f * scale
            canvas.drawText(spec.maxSpeedLabel.uppercase(Locale.getDefault()), rightColX, topRowY, cellLabelPaint)
            canvas.drawText(maxSpeedText, rightColX, topRowY + 34f * scale, cellValuePaint)

            val extraStatText = when {
                frame.heartRateBpm != null -> "${spec.heartRateLabel}: ${frame.heartRateBpm} ${spec.bpmUnitLabel}"
                frame.lateralG != null -> String.format(
                    Locale.getDefault(),
                    "%s: %.2f G",
                    spec.lateralGLabel,
                    frame.lateralG
                )
                else -> null
            }
            if (extraStatText != null) {
                canvas.drawText(extraStatText, rightColX, topRowY + 62f * scale, subtitlePaint)
            }

            // Hairline horizontal divider
            val divY = panelRect.top + 114f * scale
            strokePaint.color = COLOR_BORDER
            strokePaint.strokeWidth = 1.5f * scale
            canvas.drawLine(innerLeft, divY, innerRight, divY, strokePaint)

            // Bottom 3-column metrics strip: Altitude | Vertical Drop | Distance
            val colWidth = (innerRight - innerLeft) / 3f
            val metricsTopY = divY + 30f * scale
            val metricsValY = metricsTopY + 36f * scale

            val altFmt = UnitFormatter.formatAltitude(frame.altitudeMeters, spec.measurementSystem)
            val altText = "${altFmt.numericText} ${context.getString(altFmt.unitResId)}"

            val dropFmt = UnitFormatter.formatAltitude(
                frame.cumulativeVerticalDropMeters,
                spec.measurementSystem
            )
            val dropText = "-${dropFmt.numericText} ${context.getString(dropFmt.unitResId)}"

            val distFmt = UnitFormatter.formatDistance(
                meters = frame.cumulativeDistanceMeters,
                preference = spec.measurementSystem,
                allowSubKilometerMeters = true
            )
            val distText = "${distFmt.numericText} ${context.getString(distFmt.unitResId)}"

            drawMetricColumn(canvas, innerLeft, metricsTopY, metricsValY, colWidth, spec.altitudeLabel, altText, COLOR_WHITE)
            drawMetricColumn(canvas, innerLeft + colWidth, metricsTopY, metricsValY, colWidth, spec.verticalDropLabel, dropText, COLOR_GREEN)
            drawMetricColumn(canvas, innerLeft + colWidth * 2f, metricsTopY, metricsValY, colWidth, spec.distanceLabel, distText, COLOR_AMBER)

            // Progress bar inside bottom of Bento card
            val barTop = panelRect.bottom - 30f * scale
            val barBottom = barTop + 6f * scale
            val trackRect = RectF(innerLeft, barTop, innerRight, barBottom)
            fillPaint.color = 0xFF1E293B.toInt()
            canvas.drawRoundRect(trackRect, 4f * scale, 4f * scale, fillPaint)

            val fillRight = innerLeft + (innerRight - innerLeft) * frame.progress.coerceIn(0f, 1f)
            if (fillRight > innerLeft) {
                fillPaint.color = COLOR_CYAN
                canvas.drawRoundRect(RectF(innerLeft, barTop, fillRight, barBottom), 4f * scale, 4f * scale, fillPaint)
            }

            // Subtle PisteLab watermark below card
            val wm = "PisteLab • pistelab.app"
            val wmW = watermarkPaint.measureText(wm)
            canvas.drawText(wm, (width - wmW) * 0.5f, height - 22f * scale, watermarkPaint)
        }

        private fun drawMetricColumn(
            canvas: Canvas,
            x: Float,
            labelY: Float,
            valueY: Float,
            maxColW: Float,
            label: String,
            value: String,
            accentArgb: Int
        ) {
            val safeLabel = ellipsizeText(label.uppercase(Locale.getDefault()), cellLabelPaint, maxColW - 8f * scale)
            canvas.drawText(safeLabel, x, labelY, cellLabelPaint)
            cellValuePaint.color = accentArgb
            val safeValue = ellipsizeText(value, cellValuePaint, maxColW - 8f * scale)
            canvas.drawText(safeValue, x, valueY, cellValuePaint)
            cellValuePaint.color = COLOR_WHITE
        }

        private fun projectCoordinate(lat: Double, lon: Double): Pair<Float, Float> {
            val vp = viewport ?: return (width * 0.5f) to (height * 0.5f)
            val spanWx = max(vp.maxWx - vp.minWx, 1e-9)
            val spanWy = max(vp.maxWy - vp.minWy, 1e-9)
            val wx = HistoryMapThumbnailMath.lonToMercatorX(lon)
            val wy = HistoryMapThumbnailMath.latToMercatorY(lat)
            val px = (((wx - vp.minWx) / spanWx).toFloat() * width)
            val py = (((wy - vp.minWy) / spanWy).toFloat() * height)
            return px to py
        }
    }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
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
        private const val MP4_MIME_TYPE = "video/mp4"
        private const val MAX_CACHED_REPLAY_VIDEOS = 5
        private const val MAX_EOS_DRAIN_RETRIES = 200

        private const val PRIMARY_WIDTH = 720
        private const val PRIMARY_HEIGHT = 1280
        private const val PRIMARY_FPS = 30
        private const val PRIMARY_BITRATE_BPS = 4_500_000

        private const val FALLBACK_BITRATE_BPS = 3_000_000

        private const val FALLBACK_WIDTH = 544
        private const val FALLBACK_HEIGHT = 960
        private const val FALLBACK_FPS = 24
        private const val LOW_FALLBACK_BITRATE_BPS = 2_000_000

        private const val COLOR_WHITE = 0xFFFFFFFF.toInt()
        private const val COLOR_TEXT_SECONDARY = 0xFFA3B0C2.toInt()
        private const val COLOR_BORDER = 0xFF1F2B3B.toInt()
        private const val COLOR_CYAN = 0xFF00E5FF.toInt()
        private const val COLOR_GREEN = 0xFF22E58A.toInt()
        private const val COLOR_AMBER = 0xFFFFB300.toInt()
        private const val COLOR_LIFT_SLATE = 0xFF94A3B8.toInt()
    }
}
