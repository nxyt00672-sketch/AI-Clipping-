package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.CaptionLine
import com.example.model.CaptionPreset
import com.example.model.ClipCandidate
import com.example.model.ClipStatus
import com.example.model.ExportPreset
import com.example.model.LanguageCode
import com.example.model.LayoutMode
import com.example.model.MediaInspectionResult
import com.example.model.TranscriptSegment
import com.example.model.computeWeightedQualityScore
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

private const val TAG = "AiClipRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class AiClipAnalysisResult(
    val detectedLanguage: String,
    val transcriptText: String,
    val transcriptSegments: List<TranscriptSegment>,
    val candidates: List<ClipCandidate>,
)

data class AiCaptionRefineResult(
    val hookTitleSuggestions: List<String>,
    val updatedCaptions: List<CaptionLine>,
)

class AiClipRepository {

    private val clipDetectionSchema = Schema.obj(
        properties = mapOf(
            "detectedLanguage" to Schema.enumeration(
                values = listOf("en", "hi", "hinglish"),
                description = "Detected primary spoken language code"
            ),
            "transcriptText" to Schema.string(
                description = "Full clean transcript with natural punctuation"
            ),
            "transcriptSegments" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "startMs" to Schema.integer(description = "Segment start in milliseconds"),
                        "endMs" to Schema.integer(description = "Segment end in milliseconds"),
                        "text" to Schema.string(description = "Spoken line text"),
                        "speaker" to Schema.string(description = "Speaker label such as Host or Player"),
                    ),
                    optionalProperties = listOf("speaker")
                ),
                description = "Timed transcript segments spanning the source video"
            ),
            "candidates" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Clear, non-clickbait clip title under 80 chars"),
                        "hookText" to Schema.string(description = "Opening 1-3 second hook overlay line"),
                        "whySelected" to Schema.string(description = "Concrete explanation of hook, setup, payoff, and audio/visual signals"),
                        "startMs" to Schema.integer(description = "Start timestamp in ms aligned to sentence boundary"),
                        "endMs" to Schema.integer(description = "End timestamp in ms aligned to natural payoff ending"),
                        "confidence" to Schema.double(description = "Confidence between 0.0 and 1.0"),
                        "hookScore" to Schema.integer(description = "0-100 hook & standalone context score"),
                        "payoffScore" to Schema.integer(description = "0-100 payoff & story completeness score"),
                        "audioClarityScore" to Schema.integer(description = "0-100 speech clarity & audio reaction score"),
                        "visualInterestScore" to Schema.integer(description = "0-100 visual action & framing score"),
                        "emotionScore" to Schema.integer(description = "0-100 emotion, surprise, or humor score"),
                        "captionCropScore" to Schema.integer(description = "0-100 caption & crop suitability score"),
                        "noveltyScore" to Schema.integer(description = "0-100 novelty score compared to other clips"),
                        "recommendedLayout" to Schema.enumeration(
                            values = listOf("SMART_CROP", "BLUR_FILL", "SPLIT_SCREEN", "STACKED_SPEAKER", "CENTER_CROP"),
                            description = "Best vertical 9:16 layout mode based on keyframes"
                        ),
                        "cropAnchorX" to Schema.double(description = "Horizontal focus anchor from 0.0 (left) to 1.0 (right)"),
                        "captions" to Schema.array(
                            items = Schema.obj(
                                properties = mapOf(
                                    "startMs" to Schema.integer(description = "Line start ms relative to source video"),
                                    "endMs" to Schema.integer(description = "Line end ms relative to source video"),
                                    "text" to Schema.string(description = "Short 2-line max readable caption"),
                                    "translatedText" to Schema.string(description = "Optional English/Hindi translation if useful"),
                                ),
                                optionalProperties = listOf("translatedText")
                            )
                        )
                    )
                ),
                description = "3 to 5 non-overlapping high-value clip candidates"
            )
        )
    )

    private val captionRefineSchema = Schema.obj(
        properties = mapOf(
            "hookTitleSuggestions" to Schema.array(
                items = Schema.string(description = "Non-clickbait editable clip title suggestion"),
                description = "3 concise hook/title options"
            ),
            "captions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "startMs" to Schema.integer(),
                        "endMs" to Schema.integer(),
                        "text" to Schema.string(description = "Refined caption line"),
                        "translatedText" to Schema.string(description = "Translated text when requested"),
                    ),
                    optionalProperties = listOf("translatedText")
                )
            )
        )
    )

    private fun detectionConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = clipDetectionSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun refineConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = captionRefineSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryDetectionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = detectionConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackDetectionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = detectionConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryRefineModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = refineConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackRefineModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = refineConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun analyzeVideoAndDetectMoments(
        userId: String,
        projectId: String,
        inspection: MediaInspectionResult,
        userTranscriptInput: String,
        nicheStyle: String,
        targetMinSec: Long,
        targetMaxSec: Long,
        languagePreference: LanguageCode,
        defaultWatermark: String,
        defaultCaptionPreset: CaptionPreset,
        defaultExportPreset: ExportPreset,
    ): AiClipAnalysisResult {
        val durationMs = inspection.durationMs.coerceAtLeast(10_000L)
        val peaksSummary = inspection.audioPeaks
            .mapIndexed { idx, peak ->
                val sec = ((idx.toDouble() / inspection.audioPeaks.size.coerceAtLeast(1)) * (durationMs / 1000.0)).toInt()
                "${sec}s:${"%.2f".format(peak)}"
            }
            .joinToString(", ")

        val promptText = buildString {
            appendLine("You are an expert creator video editor inside Nexora AI.")
            appendLine("Analyze this video source to find the 3 to 5 strongest standalone vertical 9:16 clip candidates.")
            appendLine("CRITICAL RULES:")
            appendLine("- Never invent claims of guaranteed virality or reach.")
            appendLine("- Clip duration range: ${targetMinSec}s to ${targetMaxSec}s (clamped to video duration ${durationMs}ms).")
            appendLine("- Avoid mid-sentence start/end cuts; ensure each candidate has a clear setup, hook in the first 1-3s, and natural payoff.")
            appendLine("- Deduplicate overlapping moments so candidates cover distinct parts of the video.")
            appendLine("- Respect language preference: ${languagePreference.label} (${languagePreference.code}). Support English, Hindi, and Hinglish accurately.")
            appendLine("- Content niche / style: $nicheStyle")
            appendLine("- Source metadata: label='${inspection.sourceLabel}', durationMs=$durationMs, resolution=${inspection.width}x${inspection.height}, fps=${inspection.fps}, hasAudio=${inspection.hasAudio}.")
            if (peaksSummary.isNotBlank()) {
                appendLine("- Audio energy timeline (sec:energy 0..1): $peaksSummary")
            }
            if (userTranscriptInput.isNotBlank()) {
                appendLine("- Creator-provided transcript / SRT / script notes:")
                appendLine(userTranscriptInput.take(12_000))
            } else {
                appendLine("- No text transcript was pasted; infer visual scenes, on-screen context, and timed spoken/action captions from the keyframes and audio peaks.")
            }
            appendLine("- Output raw JSON matching the schema.")
        }

        val inputContent = content {
            inspection.sampledFrames.take(6).forEach { frame ->
                image(frame)
            }
            text(promptText)
        }

        val jsonString = runWithFallback(
            primary = primaryDetectionModel,
            fallback = fallbackDetectionModel,
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("AI returned an empty analysis response.")
        }

        val root = JSONObject(jsonString)
        val detectedLang = root.optString("detectedLanguage", languagePreference.code)
        val transcriptText = root.optString("transcriptText", userTranscriptInput)

        val segments = mutableListOf<TranscriptSegment>()
        val segArray = root.optJSONArray("transcriptSegments")
        if (segArray != null) {
            for (i in 0 until segArray.length()) {
                val obj = segArray.optJSONObject(i) ?: continue
                val start = obj.optLong("startMs", 0L).coerceIn(0L, durationMs - 500L)
                val end = obj.optLong("endMs", start + 3000L).coerceIn(start + 300L, durationMs)
                val text = obj.optString("text", "").trim()
                if (text.isNotEmpty()) {
                    segments.add(
                        TranscriptSegment(
                            startMs = start,
                            endMs = end,
                            text = text,
                            speaker = obj.optString("speaker", "")
                        )
                    )
                }
            }
        }

        val rawCandidates = mutableListOf<ClipCandidate>()
        val candArray = root.optJSONArray("candidates")
        if (candArray != null) {
            val minMs = (targetMinSec * 1000L).coerceAtMost(durationMs)
            val maxMs = (targetMaxSec * 1000L).coerceAtMost(durationMs)
            for (i in 0 until candArray.length()) {
                val obj = candArray.optJSONObject(i) ?: continue
                val rawStart = obj.optLong("startMs", 0L).coerceIn(0L, max(0L, durationMs - 2000L))
                var rawEnd = obj.optLong("endMs", rawStart + minMs).coerceIn(rawStart + 2000L, durationMs)
                if (rawEnd - rawStart > maxMs && maxMs >= 2000L) {
                    rawEnd = (rawStart + maxMs).coerceAtMost(durationMs)
                }

                val hookScore = obj.optInt("hookScore", 78).coerceIn(0, 100)
                val payoffScore = obj.optInt("payoffScore", 76).coerceIn(0, 100)
                val audioScore = obj.optInt("audioClarityScore", if (inspection.hasAudio) 80 else 45).coerceIn(0, 100)
                val visualScore = obj.optInt("visualInterestScore", 78).coerceIn(0, 100)
                val emotionScore = obj.optInt("emotionScore", 75).coerceIn(0, 100)
                val cropScore = obj.optInt("captionCropScore", 82).coerceIn(0, 100)
                val noveltyScore = obj.optInt("noveltyScore", 80).coerceIn(0, 100)

                val totalScore = computeWeightedQualityScore(
                    hook = hookScore,
                    payoff = payoffScore,
                    audioClarity = audioScore,
                    visualInterest = visualScore,
                    emotion = emotionScore,
                    captionCrop = cropScore,
                    novelty = noveltyScore,
                )

                val captions = mutableListOf<CaptionLine>()
                val capArray = obj.optJSONArray("captions")
                if (capArray != null) {
                    for (c in 0 until capArray.length()) {
                        val capObj = capArray.optJSONObject(c) ?: continue
                        val cStart = capObj.optLong("startMs", rawStart).coerceIn(rawStart, rawEnd - 200L)
                        val cEnd = capObj.optLong("endMs", cStart + 2000L).coerceIn(cStart + 200L, rawEnd)
                        val cText = capObj.optString("text", "").trim()
                        if (cText.isNotEmpty()) {
                            captions.add(
                                CaptionLine(
                                    startMs = cStart,
                                    endMs = cEnd,
                                    text = cText,
                                    translatedText = capObj.optString("translatedText", "").trim(),
                                )
                            )
                        }
                    }
                }
                if (captions.isEmpty()) {
                    captions.add(
                        CaptionLine(
                            startMs = rawStart,
                            endMs = min(rawEnd, rawStart + 4000L),
                            text = obj.optString("hookText", obj.optString("title", "Highlight moment")),
                        )
                    )
                }

                rawCandidates.add(
                    ClipCandidate(
                        userId = userId,
                        projectId = projectId,
                        title = obj.optString("title", "Clip Candidate ${i + 1}").take(120),
                        hookText = obj.optString("hookText", "").take(200),
                        whySelected = obj.optString("whySelected", "Strong standalone moment.").take(600),
                        startMs = rawStart,
                        endMs = rawEnd,
                        confidence = obj.optDouble("confidence", 0.82).coerceIn(0.0, 1.0),
                        totalScore = totalScore,
                        hookScore = hookScore.toLong(),
                        payoffScore = payoffScore.toLong(),
                        audioClarityScore = audioScore.toLong(),
                        visualInterestScore = visualScore.toLong(),
                        emotionScore = emotionScore.toLong(),
                        captionCropScore = cropScore.toLong(),
                        noveltyScore = noveltyScore.toLong(),
                        layoutMode = LayoutMode.fromRaw(obj.optString("recommendedLayout")).name,
                        cropAnchorX = obj.optDouble("cropAnchorX", 0.5).coerceIn(0.0, 1.0),
                        captionPreset = defaultCaptionPreset.name,
                        watermarkText = defaultWatermark,
                        exportPreset = defaultExportPreset.name,
                        clipStatus = ClipStatus.CANDIDATE.name,
                        captions = captions,
                    )
                )
            }
        }

        val deduplicated = deduplicateCandidates(rawCandidates)
            .sortedByDescending { it.totalScore }

        return AiClipAnalysisResult(
            detectedLanguage = detectedLang,
            transcriptText = transcriptText,
            transcriptSegments = segments,
            candidates = deduplicated,
        )
    }

    suspend fun refineOrTranslateCaptions(
        clip: ClipCandidate,
        targetLanguage: LanguageCode,
        actionPrompt: String,
    ): AiCaptionRefineResult {
        val captionsJsonSummary = clip.captions.joinToString("\n") { line ->
            "[${line.startMs}-${line.endMs}] ${line.text}"
        }
        val prompt = buildString {
            appendLine("Refine the captions and hook title options for this short-form clip.")
            appendLine("Clip title: ${clip.title}")
            appendLine("Current hook: ${clip.hookText}")
            appendLine("Target language / script: ${targetLanguage.label} (${targetLanguage.code})")
            appendLine("Creator request: $actionPrompt")
            appendLine("Guidelines:")
            appendLine("- Keep lines concise (max 2 lines per caption, natural punctuation & sentence breaks).")
            appendLine("- Preserve timestamps faithfully.")
            appendLine("- Suggest 3 clear, non-clickbait hook titles.")
            appendLine("- If translating, preserve the original text in 'text' and put the translation in 'translatedText'.")
            appendLine("Existing captions:")
            appendLine(captionsJsonSummary)
        }

        val jsonString = runWithFallback(
            primary = primaryRefineModel,
            fallback = fallbackRefineModel,
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("AI returned an empty caption refinement response.")
        }

        val root = JSONObject(jsonString)
        val hooks = mutableListOf<String>()
        val hookArray = root.optJSONArray("hookTitleSuggestions")
        if (hookArray != null) {
            for (i in 0 until hookArray.length()) {
                val item = hookArray.optString(i, "").trim()
                if (item.isNotEmpty()) hooks.add(item.take(120))
            }
        }

        val updatedCaptions = mutableListOf<CaptionLine>()
        val capArray = root.optJSONArray("captions")
        if (capArray != null) {
            for (i in 0 until capArray.length()) {
                val obj = capArray.optJSONObject(i) ?: continue
                val start = obj.optLong("startMs", clip.startMs).coerceIn(clip.startMs, clip.endMs - 200L)
                val end = obj.optLong("endMs", start + 2000L).coerceIn(start + 200L, clip.endMs)
                val text = obj.optString("text", "").trim()
                if (text.isNotEmpty()) {
                    updatedCaptions.add(
                        CaptionLine(
                            startMs = start,
                            endMs = end,
                            text = text,
                            translatedText = obj.optString("translatedText", "").trim(),
                        )
                    )
                }
            }
        }

        return AiCaptionRefineResult(
            hookTitleSuggestions = hooks,
            updatedCaptions = if (updatedCaptions.isNotEmpty()) updatedCaptions else clip.captions,
        )
    }

    private fun deduplicateCandidates(candidates: List<ClipCandidate>): List<ClipCandidate> {
        val sorted = candidates.sortedByDescending { it.totalScore }
        val kept = mutableListOf<ClipCandidate>()
        for (candidate in sorted) {
            val overlapsHeavily = kept.any { existing ->
                val intersection = max(
                    0L,
                    min(candidate.endMs, existing.endMs) - max(candidate.startMs, existing.startMs)
                )
                val union = max(candidate.endMs, existing.endMs) - min(candidate.startMs, existing.startMs)
                union > 0L && (intersection.toDouble() / union.toDouble()) > 0.35
            }
            if (!overlapsHeavily) {
                kept.add(candidate)
            }
        }
        return kept
    }
}
