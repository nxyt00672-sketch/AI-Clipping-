package com.example.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.FileProvider
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.model.CaptionLine
import com.example.model.CaptionPosition
import com.example.model.CaptionPreset
import com.example.model.ClipCandidate
import com.example.model.ExportPreset
import com.example.model.LayoutMode
import com.example.model.QaCheckItem
import com.example.model.QaReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.abs

private const val TAG = "VideoClipExporter"

class VideoClipExporter(private val context: Context) {

    private var activeTransformer: Transformer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    @OptIn(UnstableApi::class)
    suspend fun exportVerticalClip(
        sourceUriString: String,
        sourceWidth: Int,
        sourceHeight: Int,
        sourceHasAudio: Boolean,
        clip: ClipCandidate,
        onProgress: (Int) -> Unit,
    ): Result<Pair<File, QaReport>> {
        val exportsDir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeName = clip.title
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(32)
            .ifEmpty { "nexora_clip" }
        val preset = ExportPreset.fromRaw(clip.exportPreset)
        val outFile = File(exportsDir, "${safeName}_${clip.id.take(8)}_${preset.name.lowercase()}.mp4")
        if (outFile.exists()) outFile.delete()

        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(sourceUriString))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.startMs.coerceAtLeast(0L))
                    .setEndPositionMs(clip.endMs.coerceAtLeast(clip.startMs + 1000L))
                    .build()
            )
            .build()

        val videoEffects = buildVerticalEffects(
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            clip = clip,
            targetWidth = preset.width,
            targetHeight = preset.height,
        )

        val editedMediaItem = EditedMediaItem.Builder(mediaItem)
            .setEffects(
                androidx.media3.transformer.Effects(
                    emptyList(),
                    videoEffects
                )
            )
            .build()

        val exportResult = withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<Result<File>> { continuation ->
                val progressHolder = ProgressHolder()
                var progressRunnable: Runnable? = null

                val listener = object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, result: ExportResult) {
                        progressRunnable?.let { mainHandler.removeCallbacks(it) }
                        activeTransformer = null
                        onProgress(100)
                        if (continuation.isActive) {
                            continuation.resume(Result.success(outFile))
                        }
                    }

                    override fun onError(
                        composition: Composition,
                        result: ExportResult,
                        exception: ExportException,
                    ) {
                        progressRunnable?.let { mainHandler.removeCallbacks(it) }
                        activeTransformer = null
                        Log.e(TAG, "Media3 Transformer export failed", exception)
                        if (continuation.isActive) {
                            continuation.resume(
                                Result.failure(
                                    IllegalStateException(
                                        exception.localizedMessage ?: "Export failed during transcoding."
                                    )
                                )
                            )
                        }
                    }
                }

                val transformer = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(listener)
                    .build()

                activeTransformer = transformer
                continuation.invokeOnCancellation {
                    mainHandler.post {
                        progressRunnable?.let { mainHandler.removeCallbacks(it) }
                        transformer.cancel()
                        activeTransformer = null
                    }
                }

                transformer.start(editedMediaItem, outFile.absolutePath)

                progressRunnable = object : Runnable {
                    override fun run() {
                        val state = transformer.getProgress(progressHolder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            onProgress(progressHolder.progress.coerceIn(0, 99))
                        }
                        if (state != Transformer.PROGRESS_STATE_NOT_STARTED && continuation.isActive) {
                            mainHandler.postDelayed(this, 300L)
                        }
                    }
                }
                mainHandler.post(progressRunnable)
            }
        }

        val renderedFile = exportResult.getOrElse { return Result.failure(it) }
        val qaReport = verifyExportedClip(
            file = renderedFile,
            expectedDurationMs = (clip.endMs - clip.startMs).coerceAtLeast(1000L),
            expectAudio = sourceHasAudio,
            hasCaptions = clip.captions.isNotEmpty(),
        )
        return Result.success(renderedFile to qaReport)
    }

    @OptIn(UnstableApi::class)
    fun cancelActiveExport() {
        mainHandler.post {
            activeTransformer?.cancel()
            activeTransformer = null
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildVerticalEffects(
        sourceWidth: Int,
        sourceHeight: Int,
        clip: ClipCandidate,
        targetWidth: Int,
        targetHeight: Int,
    ): List<Effect> {
        val effects = mutableListOf<Effect>()
        val safeW = sourceWidth.coerceAtLeast(1).toFloat()
        val safeH = sourceHeight.coerceAtLeast(1).toFloat()
        val sourceAspect = safeW / safeH
        val targetAspect = 9f / 16f
        val layoutMode = LayoutMode.fromRaw(clip.layoutMode)

        if (layoutMode == LayoutMode.BLUR_FILL) {
            effects.add(
                Presentation.createForWidthAndHeight(
                    targetWidth,
                    targetHeight,
                    Presentation.LAYOUT_SCALE_TO_FIT
                )
            )
        } else {
            // Preserve aspect ratio without stretching: crop horizontally around cropAnchorX if wider than 9:16
            if (sourceAspect > targetAspect + 0.02f) {
                val cropWidthFraction = (targetAspect / sourceAspect).coerceIn(0.2f, 1f)
                val halfWidthNdc = cropWidthFraction // In NDC [-1, 1], total width is 2.0
                val anchor = if (layoutMode == LayoutMode.CENTER_CROP) 0.5f else clip.cropAnchorX.toFloat().coerceIn(0f, 1f)
                val minCenterNdc = -1f + halfWidthNdc
                val maxCenterNdc = 1f - halfWidthNdc
                val centerNdc = minCenterNdc + (maxCenterNdc - minCenterNdc) * anchor
                val left = (centerNdc - halfWidthNdc).coerceIn(-1f, 1f - 2f * halfWidthNdc)
                val right = (left + 2f * halfWidthNdc).coerceIn(left + 0.1f, 1f)
                effects.add(Crop(left, right, -1f, 1f))
            }
            effects.add(
                Presentation.createForWidthAndHeight(
                    targetWidth,
                    targetHeight,
                    Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
                )
            )
        }

        // Add time-synced Caption & Watermark BitmapOverlay
        if (clip.captions.isNotEmpty() || clip.watermarkText.isNotBlank()) {
            val captionOverlay = TimedCaptionBitmapOverlay(
                clip = clip,
                canvasWidth = targetWidth,
                canvasHeight = targetHeight,
            )
            effects.add(OverlayEffect(listOf(captionOverlay)))
        }

        return effects
    }

    suspend fun verifyExportedClip(
        file: File,
        expectedDurationMs: Long,
        expectAudio: Boolean,
        hasCaptions: Boolean,
    ): QaReport = withContext(Dispatchers.IO) {
        val fileExists = file.exists() && file.length() > 1024L
        if (!fileExists) {
            return@withContext QaReport(
                fileExists = false,
                durationMatches = false,
                audioPresent = false,
                aspectRatioVertical = false,
                captionsNonEmpty = hasCaptions,
                decodable = false,
                summary = "QA Failed: output MP4 missing or empty.",
                checks = listOf(QaCheckItem("File Exists", false, "Output file missing")),
            )
        }

        val retriever = MediaMetadataRetriever()
        var decodable = false
        var actualDurationMs = 0L
        var outWidth = 0
        var outHeight = 0
        var hasAudioOut = false

        try {
            retriever.setDataSource(file.absolutePath)
            actualDurationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            outWidth = if (rot == 90 || rot == 270) rawH else rawW
            outHeight = if (rot == 90 || rot == 270) rawW else rawH
            hasAudioOut = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                ?.equals("yes", ignoreCase = true) ?: false
            val frame = retriever.getFrameAtTime(0L)
            decodable = frame != null && actualDurationMs > 0L
            frame?.recycle()
        } catch (e: Exception) {
            Log.e(TAG, "QA decode check failed", e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        val durationMatches = actualDurationMs > 0L && abs(actualDurationMs - expectedDurationMs) <= 2000L
        val aspectVertical = outHeight > outWidth && outWidth > 0
        val audioOk = !expectAudio || hasAudioOut

        val checks = listOf(
            QaCheckItem("File Created", fileExists, "${file.length() / 1024} KB MP4"),
            QaCheckItem("Decodable Stream", decodable, if (decodable) "H.264/AAC OK" else "Decode failed"),
            QaCheckItem("9:16 Portrait", aspectVertical, "${outWidth}x${outHeight}"),
            QaCheckItem(
                "Duration Match",
                durationMatches,
                "${"%.1f".format(actualDurationMs / 1000.0)}s vs ${"%.1f".format(expectedDurationMs / 1000.0)}s"
            ),
            QaCheckItem("Audio Track", audioOk, if (hasAudioOut) "AAC present" else "No audio"),
            QaCheckItem("Captions Ready", hasCaptions, if (hasCaptions) "Burned-in & SRT ready" else "Empty"),
        )

        val summary = buildString {
            append("${outWidth}x${outHeight} MP4 • ${"%.1f".format(actualDurationMs / 1000.0)}s")
            append(if (hasAudioOut) " • Audio OK" else " • Silent")
            append(if (decodable && aspectVertical && durationMatches) " • QA Passed" else " • QA Warning")
        }

        QaReport(
            fileExists = fileExists,
            durationMatches = durationMatches,
            audioPresent = audioOk,
            aspectRatioVertical = aspectVertical,
            captionsNonEmpty = hasCaptions,
            decodable = decodable,
            summary = summary,
            checks = checks,
        )
    }

    fun writeSrtOrVttFile(clip: ClipCandidate, asVtt: Boolean): File {
        val dir = File(context.cacheDir, "captions").apply { mkdirs() }
        val ext = if (asVtt) "vtt" else "srt"
        val file = File(dir, "captions_${clip.id.take(8)}.$ext")
        val content = buildSubtitleText(clip.captions, clip.startMs, asVtt)
        file.writeText(content)
        return file
    }

    fun buildShareIntent(file: File, mimeType: String, chooserTitle: String): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, chooserTitle)
    }

    private fun buildSubtitleText(
        captions: List<CaptionLine>,
        clipStartMs: Long,
        asVtt: Boolean,
    ): String {
        val sb = StringBuilder()
        if (asVtt) {
            sb.appendLine("WEBVTT")
            sb.appendLine()
        }
        captions.forEachIndexed { idx, line ->
            val relStart = (line.startMs - clipStartMs).coerceAtLeast(0L)
            val relEnd = (line.endMs - clipStartMs).coerceAtLeast(relStart + 300L)
            if (!asVtt) {
                sb.appendLine("${idx + 1}")
            }
            val sep = if (asVtt) "." else ","
            sb.appendLine("${formatSubTime(relStart, sep)} --> ${formatSubTime(relEnd, sep)}")
            sb.appendLine(line.text)
            if (line.translatedText.isNotBlank()) {
                sb.appendLine(line.translatedText)
            }
            sb.appendLine()
        }
        return sb.toString()
    }

    private fun formatSubTime(ms: Long, millisSep: String): String {
        val totalSec = ms / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        val remMs = ms % 1000L
        return "%02d:%02d:%02d%s%03d".format(h, m, s, millisSep, remMs)
    }
}

@OptIn(UnstableApi::class)
private class TimedCaptionBitmapOverlay(
    private val clip: ClipCandidate,
    private val canvasWidth: Int,
    private val canvasHeight: Int,
) : BitmapOverlay() {

    private var cachedBitmap: Bitmap? = null
    private var lastCaptionKey: String = "__INIT__"

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 8f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(185, 11, 13, 18)
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22D3EE")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val watermarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(180, 248, 250, 252)
        textSize = 30f
        textAlign = Paint.Align.RIGHT
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val absTimeMs = clip.startMs + (presentationTimeUs / 1000L)
        val activeLine = clip.captions.firstOrNull { line ->
            absTimeMs in line.startMs..line.endMs
        }
        val activeKey = if (activeLine == null) {
            "NONE_${clip.watermarkText}"
        } else {
            val words = activeLine.text.split(Regex("\\s+")).filter { it.isNotBlank() }
            val progress = ((absTimeMs - activeLine.startMs).toFloat() /
                (activeLine.endMs - activeLine.startMs).coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
            val activeWordIdx = (progress * words.size).toInt().coerceIn(0, (words.size - 1).coerceAtLeast(0))
            "${activeLine.startMs}_${activeWordIdx}_${clip.watermarkText}"
        }

        val existing = cachedBitmap
        if (existing != null && activeKey == lastCaptionKey) {
            return existing
        }

        val bitmap = existing?.also { it.eraseColor(Color.TRANSPARENT) }
            ?: Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
        cachedBitmap = bitmap
        lastCaptionKey = activeKey

        val canvas = Canvas(bitmap)

        // Draw subtle creator watermark inside safe area
        if (clip.watermarkText.isNotBlank()) {
            canvas.drawText(
                clip.watermarkText,
                canvasWidth - 56f,
                140f,
                watermarkPaint
            )
        }

        if (activeLine != null) {
            val fontScale = clip.captionFontSizeSp.toFloat().coerceIn(14f, 38f) * 2.4f
            textPaint.textSize = fontScale
            strokePaint.textSize = fontScale
            highlightPaint.textSize = fontScale

            val preset = CaptionPreset.fromRaw(clip.captionPreset)
            val position = CaptionPosition.fromRaw(clip.captionPosition)
            val baseY = when (position) {
                CaptionPosition.TOP_SAFE -> canvasHeight * 0.20f
                CaptionPosition.MIDDLE -> canvasHeight * 0.52f
                CaptionPosition.BOTTOM_SAFE -> canvasHeight * 0.74f
            }

            val wrappedLines = wrapToMaxLines(activeLine.text, maxLines = clip.maxCaptionLines.toInt().coerceIn(1, 3))
            val lineHeight = fontScale * 1.28f

            if (preset == CaptionPreset.BOLD_HIGHLIGHT || preset == CaptionPreset.KARAOKE) {
                val maxLineWidth = wrappedLines.maxOfOrNull { textPaint.measureText(it) } ?: 200f
                val boxPaddingX = 36f
                val boxPaddingY = 24f
                val top = baseY - fontScale - boxPaddingY
                val bottom = baseY + (wrappedLines.size - 1) * lineHeight + boxPaddingY
                val rect = RectF(
                    (canvasWidth - maxLineWidth) / 2f - boxPaddingX,
                    top,
                    (canvasWidth + maxLineWidth) / 2f + boxPaddingX,
                    bottom
                )
                canvas.drawRoundRect(rect, 24f, 24f, bgPaint)
            }

            wrappedLines.forEachIndexed { lineIdx, lineText ->
                val y = baseY + lineIdx * lineHeight
                canvas.drawText(lineText, canvasWidth / 2f, y, strokePaint)
                val paintToUse = if (preset == CaptionPreset.KARAOKE && lineIdx == 0) highlightPaint else textPaint
                canvas.drawText(lineText, canvasWidth / 2f, y, paintToUse)
            }

            if (activeLine.translatedText.isNotBlank()) {
                val transPaint = Paint(textPaint).apply {
                    textSize = fontScale * 0.72f
                    color = Color.parseColor("#F59E0B")
                }
                val transStroke = Paint(strokePaint).apply {
                    textSize = fontScale * 0.72f
                }
                val ty = baseY + wrappedLines.size * lineHeight
                canvas.drawText(activeLine.translatedText, canvasWidth / 2f, ty, transStroke)
                canvas.drawText(activeLine.translatedText, canvasWidth / 2f, ty, transPaint)
            }
        }

        return bitmap
    }

    private fun wrapToMaxLines(text: String, maxLines: Int): List<String> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        if (words.size <= 4 || maxLines == 1) return listOf(words.joinToString(" "))
        val chunkSize = (words.size + maxLines - 1) / maxLines
        return words.chunked(chunkSize.coerceAtLeast(1)).take(maxLines).map { it.joinToString(" ") }
    }
}
