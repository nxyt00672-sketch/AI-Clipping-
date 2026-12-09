package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiClipRepository
import com.example.data.StudioRepository
import com.example.media.MediaInspector
import com.example.media.VideoClipExporter
import com.example.model.BrandPreset
import com.example.model.CaptionLine
import com.example.model.CaptionPreset
import com.example.model.ClipCandidate
import com.example.model.ClipProject
import com.example.model.ClipStatus
import com.example.model.ExportPreset
import com.example.model.LanguageCode
import com.example.model.MediaInspectionResult
import com.example.model.ProjectStatus
import com.example.model.RenderJobState
import com.example.model.RenderJobStatus
import com.example.model.SourceType
import com.example.model.TranscriptSegment
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "StudioViewModel"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AiTaskState {
    data object Idle : AiTaskState
    data class Running(val stepLabel: String) : AiTaskState
    data class Success(val message: String) : AiTaskState
    data class Error(val message: String) : AiTaskState
}

class StudioViewModel(
    private val repository: StudioRepository,
    private val aiRepository: AiClipRepository,
    private val exporter: VideoClipExporter,
    private val currentUserId: String,
) : ViewModel() {

    val projectsState: StateFlow<UiState<List<ClipProject>>> = repository.observeProjects(currentUserId)
        .map<List<ClipProject>, UiState<List<ClipProject>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing projects", root)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load projects."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val presetsState: StateFlow<UiState<List<BrandPreset>>> = repository.observePresets(currentUserId)
        .map<List<BrandPreset>, UiState<List<BrandPreset>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing presets", root)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load presets."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    private val _selectedProjectId = MutableStateFlow<String?>(null)
    val selectedProjectId: StateFlow<String?> = _selectedProjectId.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val selectedProjectState: StateFlow<UiState<ClipProject?>> = _selectedProjectId
        .flatMapLatest { projId ->
            if (projId.isNullOrBlank()) {
                flowOf(UiState.Success(null))
            } else {
                repository.observeProject(currentUserId, projId)
                    .map<ClipProject?, UiState<ClipProject?>> { UiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        emit(UiState.Error((firestoreError ?: error).localizedMessage ?: "Project load error"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val selectedClipsState: StateFlow<UiState<List<ClipCandidate>>> = _selectedProjectId
        .flatMapLatest { projId ->
            if (projId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeClips(currentUserId, projId)
                    .map<List<ClipCandidate>, UiState<List<ClipCandidate>>> { UiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        emit(UiState.Error((firestoreError ?: error).localizedMessage ?: "Clips load error"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    private val _selectedClipId = MutableStateFlow<String?>(null)
    val selectedClipId: StateFlow<String?> = _selectedClipId.asStateFlow()

    private val _aiTaskState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val aiTaskState: StateFlow<AiTaskState> = _aiTaskState.asStateFlow()

    private val _hookSuggestions = MutableStateFlow<List<String>>(emptyList())
    val hookSuggestions: StateFlow<List<String>> = _hookSuggestions.asStateFlow()

    private val _inspectionDraft = MutableStateFlow<MediaInspectionResult?>(null)
    val inspectionDraft: StateFlow<MediaInspectionResult?> = _inspectionDraft.asStateFlow()

    private val _inspectingMedia = MutableStateFlow(false)
    val inspectingMedia: StateFlow<Boolean> = _inspectingMedia.asStateFlow()

    private val _inspectionError = MutableStateFlow<String?>(null)
    val inspectionError: StateFlow<String?> = _inspectionError.asStateFlow()

    private val _renderQueue = MutableStateFlow<List<RenderJobState>>(emptyList())
    val renderQueue: StateFlow<List<RenderJobState>> = _renderQueue.asStateFlow()

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    private var batchRenderJob: Job? = null

    fun selectProject(projectId: String?) {
        _selectedProjectId.value = projectId
        _selectedClipId.value = null
        _hookSuggestions.value = emptyList()
    }

    fun selectClip(clipId: String?) {
        _selectedClipId.value = clipId
        _hookSuggestions.value = emptyList()
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }

    fun clearAiTaskState() {
        _aiTaskState.value = AiTaskState.Idle
    }

    fun clearInspectionDraft() {
        _inspectionDraft.value = null
        _inspectionError.value = null
    }

    fun inspectLocalVideo(context: Context, uri: Uri) {
        viewModelScope.launch {
            _inspectingMedia.value = true
            _inspectionError.value = null
            try {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                    // Photo Picker URIs may grant temporary permission; continue gracefully.
                }
                val result = MediaInspector.inspectLocalVideo(context, uri)
                result.onSuccess { inspected ->
                    _inspectionDraft.value = inspected
                }.onFailure { err ->
                    _inspectionError.value = err.localizedMessage ?: "Could not inspect selected video."
                }
            } finally {
                _inspectingMedia.value = false
            }
        }
    }

    fun inspectPublicUrl(rawUrl: String) {
        viewModelScope.launch {
            _inspectingMedia.value = true
            _inspectionError.value = null
            try {
                val result = MediaInspector.inspectPublicUrl(rawUrl)
                result.onSuccess { inspected ->
                    _inspectionDraft.value = inspected
                }.onFailure { err ->
                    _inspectionError.value = err.localizedMessage ?: "Public URL check failed."
                }
            } finally {
                _inspectingMedia.value = false
            }
        }
    }

    fun createProjectAndAnalyze(
        title: String,
        sourceType: SourceType,
        rightsConfirmed: Boolean,
        targetMinSec: Long,
        targetMaxSec: Long,
        language: LanguageCode,
        nicheStyle: String,
        pastedTranscript: String,
        defaultWatermark: String,
        defaultCaptionPreset: CaptionPreset,
        defaultExportPreset: ExportPreset,
        tags: List<String>,
        onProjectCreated: (String) -> Unit,
    ) {
        val inspection = _inspectionDraft.value
        if (inspection == null) {
            _inspectionError.value = "Inspect a video file or public media URL first."
            return
        }
        if (!rightsConfirmed) {
            _inspectionError.value = "Confirm you own or have permission to clip this video."
            return
        }

        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Running("Saving project metadata...")
            val safeTitle = title.trim().ifEmpty {
                inspection.sourceLabel.substringBeforeLast('.').ifEmpty { "Creator Project" }
            }
            val project = ClipProject(
                userId = currentUserId,
                title = safeTitle,
                sourceType = sourceType.name,
                sourceUri = inspection.sourceUri,
                sourceLabel = inspection.sourceLabel,
                rightsConfirmed = true,
                durationMs = inspection.durationMs,
                width = inspection.width.toLong(),
                height = inspection.height.toLong(),
                fps = inspection.fps.toLong(),
                hasAudio = inspection.hasAudio,
                targetMinSec = targetMinSec,
                targetMaxSec = targetMaxSec,
                languageCode = language.code,
                transcriptText = pastedTranscript,
                audioPeaks = inspection.audioPeaks,
                status = ProjectStatus.ANALYZING.name,
                tags = tags,
            )

            val createRes = repository.createProject(project)
            val projectId = createRes.getOrElse { err ->
                _aiTaskState.value = AiTaskState.Error(err.localizedMessage ?: "Failed to create project.")
                return@launch
            }

            _selectedProjectId.value = projectId
            _inspectionDraft.value = null
            onProjectCreated(projectId)

            runAiMomentDetection(
                projectId = projectId,
                inspection = inspection,
                userTranscript = pastedTranscript,
                nicheStyle = nicheStyle,
                targetMinSec = targetMinSec,
                targetMaxSec = targetMaxSec,
                language = language,
                defaultWatermark = defaultWatermark,
                defaultCaptionPreset = defaultCaptionPreset,
                defaultExportPreset = defaultExportPreset,
                replaceExisting = false,
            )
        }
    }

    fun reAnalyzeProjectWithCachedTranscript(
        context: Context,
        project: ClipProject,
        nicheStyle: String,
        targetMinSec: Long,
        targetMaxSec: Long,
        language: LanguageCode,
    ) {
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Running("Checking cached transcript & sampling frames...")
            val uri = Uri.parse(project.sourceUri)
            val inspectionResult = if (project.sourceType == SourceType.PUBLIC_URL.name) {
                MediaInspector.inspectPublicUrl(project.sourceUri)
            } else {
                MediaInspector.inspectLocalVideo(context, uri)
            }
            val inspection = inspectionResult.getOrElse {
                MediaInspectionResult(
                    sourceUri = project.sourceUri,
                    sourceLabel = project.sourceLabel,
                    durationMs = project.durationMs.coerceAtLeast(30_000L),
                    width = project.width.toInt().coerceAtLeast(1280),
                    height = project.height.toInt().coerceAtLeast(720),
                    fps = project.fps.toInt().coerceAtLeast(30),
                    hasAudio = project.hasAudio,
                    audioPeaks = project.audioPeaks,
                    sampledFrames = emptyList(),
                )
            }

            val cachedTranscript = project.transcriptText.ifBlank {
                project.transcriptSegments.joinToString("\n") { "[${it.startMs}ms] ${it.text}" }
            }

            runAiMomentDetection(
                projectId = project.id,
                inspection = inspection,
                userTranscript = cachedTranscript,
                nicheStyle = nicheStyle,
                targetMinSec = targetMinSec,
                targetMaxSec = targetMaxSec,
                language = language,
                defaultWatermark = "",
                defaultCaptionPreset = CaptionPreset.KARAOKE,
                defaultExportPreset = ExportPreset.REELS,
                replaceExisting = true,
            )
        }
    }

    private suspend fun runAiMomentDetection(
        projectId: String,
        inspection: MediaInspectionResult,
        userTranscript: String,
        nicheStyle: String,
        targetMinSec: Long,
        targetMaxSec: Long,
        language: LanguageCode,
        defaultWatermark: String,
        defaultCaptionPreset: CaptionPreset,
        defaultExportPreset: ExportPreset,
        replaceExisting: Boolean,
    ) {
        try {
            _aiTaskState.value = AiTaskState.Running("Gemini is scoring hooks, payoffs & captions...")
            val analysis = aiRepository.analyzeVideoAndDetectMoments(
                userId = currentUserId,
                projectId = projectId,
                inspection = inspection,
                userTranscriptInput = userTranscript,
                nicheStyle = nicheStyle,
                targetMinSec = targetMinSec,
                targetMaxSec = targetMaxSec,
                languagePreference = language,
                defaultWatermark = defaultWatermark,
                defaultCaptionPreset = defaultCaptionPreset,
                defaultExportPreset = defaultExportPreset,
            )

            repository.updateProjectAnalysis(
                projectId = projectId,
                transcriptText = analysis.transcriptText,
                transcriptSegments = analysis.transcriptSegments,
                audioPeaks = inspection.audioPeaks,
                status = ProjectStatus.READY,
                durationMs = inspection.durationMs,
                width = inspection.width.toLong(),
                height = inspection.height.toLong(),
                fps = inspection.fps.toLong(),
                hasAudio = inspection.hasAudio,
            )

            repository.saveCandidateClips(
                projectId = projectId,
                candidates = analysis.candidates,
                replaceExistingCandidates = replaceExisting,
            ).onFailure { err ->
                _aiTaskState.value = AiTaskState.Error(err.localizedMessage ?: "Failed to save clip candidates.")
                return
            }

            _aiTaskState.value = AiTaskState.Success(
                "Found ${analysis.candidates.size} ranked clip moments (${analysis.detectedLanguage.uppercase()})."
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI analysis timed out", e)
            _aiTaskState.value = AiTaskState.Error("AI moment detection timed out. Tap retry to analyze again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI analysis failed", e)
            _aiTaskState.value = AiTaskState.Error(e.localizedMessage ?: "AI analysis failed.")
        }
    }

    fun toggleFavorite(project: ClipProject) {
        viewModelScope.launch {
            repository.updateProjectMetadata(
                projectId = project.id,
                title = project.title,
                targetMinSec = project.targetMinSec,
                targetMaxSec = project.targetMaxSec,
                languageCode = project.languageCode,
                tags = project.tags,
                favorite = !project.favorite,
            ).onFailure { err ->
                _userMessage.value = err.localizedMessage ?: "Could not update favorite."
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId).onSuccess {
                if (_selectedProjectId.value == projectId) {
                    _selectedProjectId.value = null
                }
                _userMessage.value = "Project deleted."
            }.onFailure { err ->
                _userMessage.value = err.localizedMessage ?: "Failed to delete project."
            }
        }
    }

    fun saveClipEdits(updated: ClipCandidate, feedbackMessage: String = "Clip edits saved.") {
        viewModelScope.launch {
            repository.updateClipEdit(updated).onSuccess {
                _userMessage.value = feedbackMessage
            }.onFailure { err ->
                _userMessage.value = err.localizedMessage ?: "Failed to save clip edits."
            }
        }
    }

    fun setClipStatus(clip: ClipCandidate, status: ClipStatus) {
        saveClipEdits(
            clip.copy(clipStatus = status.name),
            feedbackMessage = "Clip marked ${status.label}."
        )
    }

    fun applyBrandPresetToClip(clip: ClipCandidate, preset: BrandPreset) {
        saveClipEdits(
            clip.copy(
                layoutMode = preset.layoutMode,
                captionPreset = preset.captionPreset,
                captionPosition = preset.captionPosition,
                captionFontSizeSp = preset.captionFontSizeSp,
                maxCaptionLines = preset.maxCaptionLines,
                watermarkText = preset.watermarkText,
                exportPreset = preset.exportPreset,
            ),
            feedbackMessage = "Applied preset '${preset.name}'."
        )
    }

    fun refineClipCaptionsWithAi(
        clip: ClipCandidate,
        targetLanguage: LanguageCode,
        actionPrompt: String,
    ) {
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Running("Refining captions & hook titles...")
            try {
                val res = aiRepository.refineOrTranslateCaptions(clip, targetLanguage, actionPrompt)
                _hookSuggestions.value = res.hookTitleSuggestions
                val updatedClip = clip.copy(captions = res.updatedCaptions)
                repository.updateClipEdit(updatedClip).onSuccess {
                    _aiTaskState.value = AiTaskState.Success("Captions updated & ${res.hookTitleSuggestions.size} hook titles ready.")
                }.onFailure { err ->
                    _aiTaskState.value = AiTaskState.Error(err.localizedMessage ?: "Failed to save refined captions.")
                }
            } catch (e: TimeoutCancellationException) {
                _aiTaskState.value = AiTaskState.Error("Caption refinement timed out. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Caption refinement failed", e)
                _aiTaskState.value = AiTaskState.Error(e.localizedMessage ?: "Caption refinement failed.")
            }
        }
    }

    fun enqueueBatchExport(project: ClipProject, clipsToExport: List<ClipCandidate>) {
        if (clipsToExport.isEmpty()) {
            _userMessage.value = "Select or approve at least one clip to export."
            return
        }
        batchRenderJob?.cancel()
        val initialQueue = clipsToExport.map { clip ->
            RenderJobState(clipId = clip.id, clipTitle = clip.title, status = RenderJobStatus.QUEUED)
        }
        _renderQueue.value = initialQueue

        batchRenderJob = viewModelScope.launch {
            for (clip in clipsToExport) {
                updateJob(clip.id) { it.copy(status = RenderJobStatus.RENDERING, progressPercent = 0) }
                val res = exporter.exportVerticalClip(
                    sourceUriString = project.sourceUri,
                    sourceWidth = project.width.toInt().coerceAtLeast(1280),
                    sourceHeight = project.height.toInt().coerceAtLeast(720),
                    sourceHasAudio = project.hasAudio,
                    clip = clip,
                    onProgress = { pct ->
                        updateJob(clip.id) { it.copy(progressPercent = pct) }
                    }
                )
                res.onSuccess { (file, qaReport) ->
                    updateJob(clip.id) {
                        it.copy(
                            status = RenderJobStatus.COMPLETED,
                            progressPercent = 100,
                            outputPath = file.absolutePath,
                            qaReport = qaReport,
                        )
                    }
                    repository.updateClipRenderQa(
                        projectId = project.id,
                        clipId = clip.id,
                        clipStatus = ClipStatus.RENDERED,
                        lastRenderedPath = file.absolutePath,
                        qaSummary = qaReport.summary,
                        qaPassed = qaReport.allPassed,
                    )
                }.onFailure { err ->
                    updateJob(clip.id) {
                        it.copy(
                            status = RenderJobStatus.FAILED,
                            errorMessage = err.localizedMessage ?: "Export failed."
                        )
                    }
                }
            }
        }
    }

    fun cancelBatchExport() {
        batchRenderJob?.cancel()
        exporter.cancelActiveExport()
        _renderQueue.update { list ->
            list.map { job ->
                if (job.status == RenderJobStatus.RENDERING || job.status == RenderJobStatus.QUEUED) {
                    job.copy(status = RenderJobStatus.CANCELLED)
                } else job
            }
        }
    }

    fun buildShareMp4Intent(filePath: String): Intent? {
        val file = java.io.File(filePath)
        if (!file.exists()) {
            _userMessage.value = "Rendered file not found on device. Re-export to generate MP4."
            return null
        }
        return exporter.buildShareIntent(file, "video/mp4", "Export 9:16 Clip")
    }

    fun buildShareSubtitleIntent(clip: ClipCandidate, asVtt: Boolean): Intent {
        val file = exporter.writeSrtOrVttFile(clip, asVtt)
        val mime = if (asVtt) "text/vtt" else "application/x-subrip"
        return exporter.buildShareIntent(file, mime, if (asVtt) "Export VTT Captions" else "Export SRT Captions")
    }

    fun savePreset(preset: BrandPreset) {
        viewModelScope.launch {
            repository.saveBrandPreset(preset).onSuccess {
                _userMessage.value = "Brand preset '${preset.name}' saved."
            }.onFailure { err ->
                _userMessage.value = err.localizedMessage ?: "Failed to save preset."
            }
        }
    }

    fun deletePreset(presetId: String) {
        viewModelScope.launch {
            repository.deleteBrandPreset(presetId).onSuccess {
                _userMessage.value = "Preset deleted."
            }.onFailure { err ->
                _userMessage.value = err.localizedMessage ?: "Failed to delete preset."
            }
        }
    }

    private fun updateJob(clipId: String, transform: (RenderJobState) -> RenderJobState) {
        _renderQueue.update { list ->
            list.map { job -> if (job.clipId == clipId) transform(job) else job }
        }
    }
}
