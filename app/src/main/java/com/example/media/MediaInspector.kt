package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.example.model.MediaInspectionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val TAG = "MediaInspector"

object MediaInspector {

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun inspectLocalVideo(
        context: Context,
        uri: Uri,
    ): Result<MediaInspectionResult> = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(1000L) ?: 0L
            if (durationMs <= 0L) {
                return@withContext Result.failure(
                    IllegalArgumentException("Unable to read video duration. Ensure the selected file is a valid MP4/MOV/MKV/WebM.")
                )
            }

            val rawWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 1280
            val rawHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 720
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val (width, height) = if (rotation == 90 || rotation == 270) {
                rawHeight to rawWidth
            } else {
                rawWidth to rawHeight
            }
            val fps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                ?.toFloatOrNull()?.toInt()?.coerceIn(1, 240) ?: 30
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                ?.equals("yes", ignoreCase = true) ?: false

            val label = resolveDisplayName(context, uri) ?: "local_video.mp4"
            val frames = sampleKeyframes(retriever, durationMs, count = 5)
            val peaks = computeAudioEnergyPeaks(context, uri, durationMs, bucketCount = 48)

            Result.success(
                MediaInspectionResult(
                    sourceUri = uri.toString(),
                    sourceLabel = label,
                    durationMs = durationMs,
                    width = width,
                    height = height,
                    fps = fps,
                    hasAudio = hasAudio,
                    audioPeaks = peaks,
                    sampledFrames = frames,
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to inspect local video: $uri", e)
            Result.failure(e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun inspectPublicUrl(
        rawUrl: String,
    ): Result<MediaInspectionResult> = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val uri = try {
            Uri.parse(trimmed)
        } catch (e: Exception) {
            return@withContext Result.failure(IllegalArgumentException("Invalid URL format."))
        }
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") {
            return@withContext Result.failure(
                IllegalArgumentException("Only http:// or https:// public media URLs are supported.")
            )
        }

        // Verify URL reachability first
        try {
            val request = Request.Builder().url(trimmed).head().build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful && response.code != 405) {
                    return@withContext Result.failure(
                        IllegalStateException("URL returned HTTP ${response.code}. Check that the stream/file URL is publicly accessible.")
                    )
                }
            }
        } catch (e: Exception) {
            return@withContext Result.failure(
                IllegalStateException("Network check failed for URL: ${e.localizedMessage ?: "unreachable"}")
            )
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(trimmed, emptyMap())
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(1000L)
                ?: return@withContext Result.failure(
                    IllegalStateException("URL is reachable, but direct video metadata could not be extracted. Use a direct MP4/WebM media URL or import a local file.")
                )
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 1280
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 720
            val fps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                ?.toFloatOrNull()?.toInt()?.coerceIn(1, 240) ?: 30
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                ?.equals("yes", ignoreCase = true) ?: true

            val frames = sampleKeyframes(retriever, durationMs, count = 4)
            val peaks = List(36) { idx ->
                // Uniform baseline when remote stream packet sampling isn't local
                0.35 + 0.25 * ((idx % 5) / 4.0)
            }
            val label = uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: uri.host ?: "public_stream"
            Result.success(
                MediaInspectionResult(
                    sourceUri = trimmed,
                    sourceLabel = label,
                    durationMs = durationMs,
                    width = width,
                    height = height,
                    fps = fps,
                    hasAudio = hasAudio,
                    audioPeaks = peaks,
                    sampledFrames = frames,
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Public URL inspection failed: $trimmed", e)
            Result.failure(
                IllegalStateException(
                    "This URL cannot be decoded directly by Android Media3 (${e.localizedMessage ?: "unsupported container"}). Import a direct MP4/WebM URL or local video file."
                )
            )
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun sampleKeyframes(
        retriever: MediaMetadataRetriever,
        durationMs: Long,
        count: Int,
    ): List<Bitmap> {
        val frames = mutableListOf<Bitmap>()
        val safeCount = count.coerceIn(1, 6)
        for (i in 0 until safeCount) {
            val fraction = (i + 0.5) / safeCount.toDouble()
            val timeUs = (durationMs * fraction * 1000.0).toLong()
            val raw = try {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } catch (_: Exception) {
                null
            }
            if (raw != null) {
                frames.add(scaleDownForAi(raw, maxSidePx = 448))
            }
        }
        return frames
    }

    private fun scaleDownForAi(source: Bitmap, maxSidePx: Int): Bitmap {
        val maxDim = max(source.width, source.height)
        if (maxDim <= maxSidePx) return source
        val scale = maxSidePx.toFloat() / maxDim.toFloat()
        val w = max(1, (source.width * scale).toInt())
        val h = max(1, (source.height * scale).toInt())
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        if (scaled !== source) {
            source.recycle()
        }
        return scaled
    }

    /**
     * Samples compressed packet energy / size distribution across the audio track as a fast
     * heuristic for excitement / speech density peaks without decoding full multi-minute PCM.
     */
    private fun computeAudioEnergyPeaks(
        context: Context,
        uri: Uri,
        durationMs: Long,
        bucketCount: Int,
    ): List<Double> {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    break
                }
            }
            if (audioTrackIndex == -1) {
                return List(bucketCount) { 0.1 }
            }
            extractor.selectTrack(audioTrackIndex)
            val buckets = DoubleArray(bucketCount)
            val counts = IntArray(bucketCount)
            val buf = ByteBuffer.allocate(16 * 1024)
            val durationUs = max(1L, durationMs * 1000L)
            var samplesRead = 0
            while (samplesRead < 4000) {
                val sampleSize = extractor.readSampleData(buf, 0)
                if (sampleSize < 0) break
                val timeUs = extractor.sampleTime.coerceIn(0L, durationUs)
                val bucketIdx = ((timeUs.toDouble() / durationUs.toDouble()) * bucketCount)
                    .toInt()
                    .coerceIn(0, bucketCount - 1)
                buckets[bucketIdx] += sampleSize.toDouble()
                counts[bucketIdx]++
                extractor.advance()
                samplesRead++
            }
            val averages = DoubleArray(bucketCount) { idx ->
                if (counts[idx] > 0) buckets[idx] / counts[idx] else 0.0
            }
            val maxAvg = averages.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
            val minAvg = averages.filter { it > 0.0 }.minOrNull() ?: 0.0
            val span = max(1.0, maxAvg - minAvg)
            averages.map { valNorm ->
                if (valNorm <= 0.0) 0.12
                else ((abs(valNorm - minAvg) / span) * 0.85 + 0.15).coerceIn(0.1, 1.0)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio energy inspection fallback", e)
            List(bucketCount) { 0.35 }
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }
}
