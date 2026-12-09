package com.example.model

import android.graphics.Bitmap
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class SourceType {
    LOCAL_FILE,
    PUBLIC_URL;

    companion object {
        fun fromRaw(raw: String?): SourceType =
            entries.firstOrNull { it.name == raw } ?: LOCAL_FILE
    }
}

enum class LanguageCode(val code: String, val label: String) {
    AUTO("auto", "Auto Detect"),
    EN("en", "English"),
    HI("hi", "Hindi"),
    HINGLISH("hinglish", "Hinglish");

    companion object {
        fun fromRaw(raw: String?): LanguageCode =
            entries.firstOrNull { it.code == raw || it.name == raw } ?: AUTO
    }
}

enum class ProjectStatus {
    IMPORTED,
    ANALYZING,
    READY,
    ERROR;

    companion object {
        fun fromRaw(raw: String?): ProjectStatus =
            entries.firstOrNull { it.name == raw } ?: READY
    }
}

enum class LayoutMode(val label: String, val shortHint: String) {
    SMART_CROP("Smart Crop", "9:16 subject-centered crop"),
    BLUR_FILL("Blur Fill", "Original frame + blurred 9:16 canvas"),
    SPLIT_SCREEN("Split Screen", "Gameplay + reaction split"),
    STACKED_SPEAKER("Stacked", "Top/bottom speaker & content"),
    CENTER_CROP("Center Crop", "Fixed 9:16 center frame");

    companion object {
        fun fromRaw(raw: String?): LayoutMode =
            entries.firstOrNull { it.name == raw } ?: SMART_CROP
    }
}

enum class CaptionPreset(val label: String) {
    KARAOKE("Karaoke"),
    BOLD_HIGHLIGHT("Bold Highlight"),
    CLEAN("Clean"),
    MINIMAL("Minimal");

    companion object {
        fun fromRaw(raw: String?): CaptionPreset =
            entries.firstOrNull { it.name == raw } ?: KARAOKE
    }
}

enum class CaptionPosition(val label: String) {
    BOTTOM_SAFE("Bottom Safe"),
    MIDDLE("Center"),
    TOP_SAFE("Top Safe");

    companion object {
        fun fromRaw(raw: String?): CaptionPosition =
            entries.firstOrNull { it.name == raw } ?: BOTTOM_SAFE
    }
}

enum class ExportPreset(
    val label: String,
    val width: Int,
    val height: Int,
    val maxBitrateBps: Int,
) {
    REELS("Instagram Reels", 1080, 1920, 8_000_000),
    SHORTS("YouTube Shorts", 1080, 1920, 10_000_000),
    TIKTOK("TikTok", 1080, 1920, 8_000_000);

    companion object {
        fun fromRaw(raw: String?): ExportPreset =
            entries.firstOrNull { it.name == raw } ?: REELS
    }
}

enum class ClipStatus(val label: String) {
    CANDIDATE("Candidate"),
    APPROVED("Approved"),
    RENDERED("Rendered"),
    REJECTED("Rejected");

    companion object {
        fun fromRaw(raw: String?): ClipStatus =
            entries.firstOrNull { it.name == raw } ?: CANDIDATE
    }
}

@Keep
@IgnoreExtraProperties
data class TranscriptSegment(
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val text: String = "",
    val speaker: String = "",
) {
    fun toMap(): Map<String, Any> = mapOf(
        "startMs" to startMs,
        "endMs" to endMs,
        "text" to text.take(400),
        "speaker" to speaker.take(40),
    )
}

@Keep
@IgnoreExtraProperties
data class CaptionLine(
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val text: String = "",
    val translatedText: String = "",
) {
    fun toMap(): Map<String, Any> = mapOf(
        "startMs" to startMs,
        "endMs" to endMs,
        "text" to text.take(240),
        "translatedText" to translatedText.take(240),
    )
}

@Keep
@IgnoreExtraProperties
data class ClipProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val sourceType: String = SourceType.LOCAL_FILE.name,
    val sourceUri: String = "",
    val sourceLabel: String = "",
    val rightsConfirmed: Boolean = false,
    val durationMs: Long = 0L,
    val width: Long = 0L,
    val height: Long = 0L,
    val fps: Long = 30L,
    val hasAudio: Boolean = true,
    val targetMinSec: Long = 20L,
    val targetMaxSec: Long = 60L,
    val languageCode: String = LanguageCode.AUTO.code,
    val transcriptText: String = "",
    val transcriptSegments: List<TranscriptSegment> = emptyList(),
    val audioPeaks: List<Double> = emptyList(),
    val status: String = ProjectStatus.IMPORTED.name,
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ClipCandidate(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val title: String = "",
    val hookText: String = "",
    val whySelected: String = "",
    val startMs: Long = 0L,
    val endMs: Long = 30_000L,
    val confidence: Double = 0.8,
    val totalScore: Long = 80L,
    val hookScore: Long = 80L,
    val payoffScore: Long = 80L,
    val audioClarityScore: Long = 80L,
    val visualInterestScore: Long = 80L,
    val emotionScore: Long = 80L,
    val captionCropScore: Long = 80L,
    val noveltyScore: Long = 80L,
    val layoutMode: String = LayoutMode.SMART_CROP.name,
    val cropAnchorX: Double = 0.5,
    val captionPreset: String = CaptionPreset.KARAOKE.name,
    val captionPosition: String = CaptionPosition.BOTTOM_SAFE.name,
    val captionFontSizeSp: Long = 22L,
    val maxCaptionLines: Long = 2L,
    val watermarkText: String = "",
    val exportPreset: String = ExportPreset.REELS.name,
    val clipStatus: String = ClipStatus.CANDIDATE.name,
    val captions: List<CaptionLine> = emptyList(),
    val lastRenderedPath: String = "",
    val qaSummary: String = "",
    val qaPassed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class BrandPreset(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val layoutMode: String = LayoutMode.SMART_CROP.name,
    val captionPreset: String = CaptionPreset.KARAOKE.name,
    val captionPosition: String = CaptionPosition.BOTTOM_SAFE.name,
    val captionFontSizeSp: Long = 22L,
    val maxCaptionLines: Long = 2L,
    val watermarkText: String = "",
    val exportPreset: String = ExportPreset.REELS.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class MediaInspectionResult(
    val sourceUri: String,
    val sourceLabel: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fps: Int,
    val hasAudio: Boolean,
    val audioPeaks: List<Double>,
    val sampledFrames: List<Bitmap>,
)

data class QaCheckItem(
    val label: String,
    val passed: Boolean,
    val detail: String,
)

data class QaReport(
    val fileExists: Boolean,
    val durationMatches: Boolean,
    val audioPresent: Boolean,
    val aspectRatioVertical: Boolean,
    val captionsNonEmpty: Boolean,
    val decodable: Boolean,
    val summary: String,
    val checks: List<QaCheckItem>,
) {
    val allPassed: Boolean
        get() = fileExists && durationMatches && aspectRatioVertical && decodable && captionsNonEmpty
}

enum class RenderJobStatus {
    QUEUED,
    RENDERING,
    QA_CHECKING,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class RenderJobState(
    val clipId: String,
    val clipTitle: String,
    val progressPercent: Int = 0,
    val status: RenderJobStatus = RenderJobStatus.QUEUED,
    val outputPath: String = "",
    val qaReport: QaReport? = null,
    val errorMessage: String? = null,
)

fun computeWeightedQualityScore(
    hook: Int,
    payoff: Int,
    audioClarity: Int,
    visualInterest: Int,
    emotion: Int,
    captionCrop: Int,
    novelty: Int,
): Long {
    val weighted = (hook * 0.20) +
        (payoff * 0.20) +
        (audioClarity * 0.15) +
        (visualInterest * 0.15) +
        (emotion * 0.15) +
        (captionCrop * 0.10) +
        (novelty * 0.05)
    return weighted.toInt().coerceIn(0, 100).toLong()
}

fun formatTimecodeMs(ms: Long): String {
    val safeMs = ms.coerceAtLeast(0L)
    val totalSeconds = safeMs / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    val tenths = (safeMs % 1000L) / 100L
    return "%02d:%02d.%d".format(minutes, seconds, tenths)
}
