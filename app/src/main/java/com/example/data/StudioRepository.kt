package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.BrandPreset
import com.example.model.CaptionLine
import com.example.model.CaptionPosition
import com.example.model.CaptionPreset
import com.example.model.ClipCandidate
import com.example.model.ClipProject
import com.example.model.ClipStatus
import com.example.model.ExportPreset
import com.example.model.LayoutMode
import com.example.model.ProjectStatus
import com.example.model.TranscriptSegment
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class StudioRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeProjects(userId: String): Flow<List<ClipProject>> = flow {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val path = "users/$userId/projects"
        emitAll(
            db.collection("users").document(userId).collection("projects")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ClipProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeProject(userId: String, projectId: String): Flow<ClipProject?> = flow {
        require(userId.isNotBlank() && projectId.isNotBlank()) { "IDs must not be blank" }
        val path = "users/$userId/projects/$projectId"
        emitAll(
            db.collection("users").document(userId).collection("projects").document(projectId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            ClipProject::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeClips(userId: String, projectId: String): Flow<List<ClipCandidate>> = flow {
        require(userId.isNotBlank() && projectId.isNotBlank()) { "IDs must not be blank" }
        val path = "users/$userId/projects/$projectId/clips"
        emitAll(
            db.collection("users").document(userId)
                .collection("projects").document(projectId)
                .collection("clips")
                .orderBy("totalScore", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ClipCandidate::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePresets(userId: String): Flow<List<BrandPreset>> = flow {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val path = "users/$userId/presets"
        emitAll(
            db.collection("users").document(userId).collection("presets")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        BrandPreset::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createProject(project: ClipProject): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects"
        return try {
            val uid = requireUserId()
            val safeTitle = project.title.trim().take(120).ifEmpty { "Untitled Clip Project" }
            val safeMinSec = project.targetMinSec.coerceIn(5L, 180L)
            val safeMaxSec = project.targetMaxSec.coerceIn(safeMinSec, 300L)
            val docRef = db.collection("users").document(uid).collection("projects").document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "sourceType" to project.sourceType,
                "sourceUri" to project.sourceUri.take(1000),
                "sourceLabel" to project.sourceLabel.take(160),
                "rightsConfirmed" to project.rightsConfirmed,
                "durationMs" to project.durationMs.coerceIn(0L, 86_400_000L),
                "width" to project.width.coerceIn(0L, 7680L),
                "height" to project.height.coerceIn(0L, 7680L),
                "fps" to project.fps.coerceIn(0L, 240L),
                "hasAudio" to project.hasAudio,
                "targetMinSec" to safeMinSec,
                "targetMaxSec" to safeMaxSec,
                "languageCode" to project.languageCode,
                "transcriptText" to project.transcriptText.take(30_000),
                "transcriptSegments" to project.transcriptSegments.take(250).map { it.toMap() },
                "audioPeaks" to project.audioPeaks.take(120),
                "status" to project.status,
                "tags" to project.tags.take(10).map { it.take(32) },
                "favorite" to project.favorite,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProjectMetadata(
        projectId: String,
        title: String,
        targetMinSec: Long,
        targetMaxSec: Long,
        languageCode: String,
        tags: List<String>,
        favorite: Boolean,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "projectId must not be blank" }
            val safeMin = targetMinSec.coerceIn(5L, 180L)
            val safeMax = targetMaxSec.coerceIn(safeMin, 300L)
            val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "title" to title.trim().take(120).ifEmpty { "Untitled Clip Project" },
                    "targetMinSec" to safeMin,
                    "targetMaxSec" to safeMax,
                    "languageCode" to languageCode,
                    "tags" to tags.take(10).map { it.take(32) },
                    "favorite" to favorite,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProjectAnalysis(
        projectId: String,
        transcriptText: String,
        transcriptSegments: List<TranscriptSegment>,
        audioPeaks: List<Double>,
        status: ProjectStatus,
        durationMs: Long,
        width: Long,
        height: Long,
        fps: Long,
        hasAudio: Boolean,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "projectId must not be blank" }
            val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "transcriptText" to transcriptText.take(30_000),
                    "transcriptSegments" to transcriptSegments.take(250).map { it.toMap() },
                    "audioPeaks" to audioPeaks.take(120),
                    "status" to status.name,
                    "durationMs" to durationMs.coerceIn(0L, 86_400_000L),
                    "width" to width.coerceIn(0L, 7680L),
                    "height" to height.coerceIn(0L, 7680L),
                    "fps" to fps.coerceIn(0L, 240L),
                    "hasAudio" to hasAudio,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "projectId must not be blank" }
            val projectRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = projectRef.path
            val existingClips = projectRef.collection("clips").get().await()
            val batch = db.batch()
            existingClips.documents.forEach { batch.delete(it.reference) }
            batch.delete(projectRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveCandidateClips(
        projectId: String,
        candidates: List<ClipCandidate>,
        replaceExistingCandidates: Boolean = false,
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId/clips"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "projectId must not be blank" }
            val projectRef = db.collection("users").document(uid).collection("projects").document(projectId)
            val clipsCol = projectRef.collection("clips")
            path = clipsCol.path

            val batch = db.batch()
            if (replaceExistingCandidates) {
                val oldDocs = clipsCol.get().await()
                oldDocs.documents.forEach { doc ->
                    val st = doc.getString("clipStatus")
                    if (st == ClipStatus.CANDIDATE.name || st == ClipStatus.REJECTED.name) {
                        batch.delete(doc.reference)
                    }
                }
            }

            candidates.forEach { clip ->
                val clipRef = clipsCol.document()
                val safeStart = clip.startMs.coerceAtLeast(0L)
                val safeEnd = clip.endMs.coerceAtLeast(safeStart + 1000L)
                val payload = mapOf(
                    "userId" to uid,
                    "projectId" to projectId,
                    "title" to clip.title.trim().take(120).ifEmpty { "Clip Moment" },
                    "hookText" to clip.hookText.take(200),
                    "whySelected" to clip.whySelected.take(600),
                    "startMs" to safeStart,
                    "endMs" to safeEnd,
                    "confidence" to clip.confidence.coerceIn(0.0, 1.0),
                    "totalScore" to clip.totalScore.coerceIn(0L, 100L),
                    "hookScore" to clip.hookScore.coerceIn(0L, 100L),
                    "payoffScore" to clip.payoffScore.coerceIn(0L, 100L),
                    "audioClarityScore" to clip.audioClarityScore.coerceIn(0L, 100L),
                    "visualInterestScore" to clip.visualInterestScore.coerceIn(0L, 100L),
                    "emotionScore" to clip.emotionScore.coerceIn(0L, 100L),
                    "captionCropScore" to clip.captionCropScore.coerceIn(0L, 100L),
                    "noveltyScore" to clip.noveltyScore.coerceIn(0L, 100L),
                    "layoutMode" to LayoutMode.fromRaw(clip.layoutMode).name,
                    "cropAnchorX" to clip.cropAnchorX.coerceIn(0.0, 1.0),
                    "captionPreset" to CaptionPreset.fromRaw(clip.captionPreset).name,
                    "captionPosition" to CaptionPosition.fromRaw(clip.captionPosition).name,
                    "captionFontSizeSp" to clip.captionFontSizeSp.coerceIn(12L, 40L),
                    "maxCaptionLines" to clip.maxCaptionLines.coerceIn(1L, 3L),
                    "watermarkText" to clip.watermarkText.take(40),
                    "exportPreset" to ExportPreset.fromRaw(clip.exportPreset).name,
                    "clipStatus" to ClipStatus.fromRaw(clip.clipStatus).name,
                    "captions" to clip.captions.take(150).map { it.toMap() },
                    "lastRenderedPath" to clip.lastRenderedPath.take(500),
                    "qaSummary" to clip.qaSummary.take(300),
                    "qaPassed" to clip.qaPassed,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                batch.set(clipRef, payload)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateClipEdit(clip: ClipCandidate): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/${clip.projectId}/clips/${clip.id}"
        return try {
            val uid = requireUserId()
            require(clip.projectId.isNotBlank() && clip.id.isNotBlank()) { "Project/Clip ID required" }
            val safeStart = clip.startMs.coerceAtLeast(0L)
            val safeEnd = clip.endMs.coerceAtLeast(safeStart + 1000L)
            val docRef = db.collection("users").document(uid)
                .collection("projects").document(clip.projectId)
                .collection("clips").document(clip.id)
            docPath = docRef.path

            docRef.update(
                mapOf(
                    "title" to clip.title.trim().take(120).ifEmpty { "Clip Moment" },
                    "hookText" to clip.hookText.take(200),
                    "startMs" to safeStart,
                    "endMs" to safeEnd,
                    "layoutMode" to LayoutMode.fromRaw(clip.layoutMode).name,
                    "cropAnchorX" to clip.cropAnchorX.coerceIn(0.0, 1.0),
                    "captionPreset" to CaptionPreset.fromRaw(clip.captionPreset).name,
                    "captionPosition" to CaptionPosition.fromRaw(clip.captionPosition).name,
                    "captionFontSizeSp" to clip.captionFontSizeSp.coerceIn(12L, 40L),
                    "maxCaptionLines" to clip.maxCaptionLines.coerceIn(1L, 3L),
                    "watermarkText" to clip.watermarkText.take(40),
                    "exportPreset" to ExportPreset.fromRaw(clip.exportPreset).name,
                    "captions" to clip.captions.take(150).map { it.toMap() },
                    "clipStatus" to ClipStatus.fromRaw(clip.clipStatus).name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateClipRenderQa(
        projectId: String,
        clipId: String,
        clipStatus: ClipStatus,
        lastRenderedPath: String,
        qaSummary: String,
        qaPassed: Boolean,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId/clips/$clipId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank() && clipId.isNotBlank()) { "Project/Clip ID required" }
            val docRef = db.collection("users").document(uid)
                .collection("projects").document(projectId)
                .collection("clips").document(clipId)
            docPath = docRef.path

            docRef.update(
                mapOf(
                    "clipStatus" to clipStatus.name,
                    "lastRenderedPath" to lastRenderedPath.take(500),
                    "qaSummary" to qaSummary.take(300),
                    "qaPassed" to qaPassed,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteClip(projectId: String, clipId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId/clips/$clipId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank() && clipId.isNotBlank()) { "Project/Clip ID required" }
            val docRef = db.collection("users").document(uid)
                .collection("projects").document(projectId)
                .collection("clips").document(clipId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveBrandPreset(preset: BrandPreset): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/presets"
        return try {
            val uid = requireUserId()
            val col = db.collection("users").document(uid).collection("presets")
            val docRef = if (preset.id.isNotBlank()) col.document(preset.id) else col.document()
            docPath = docRef.path

            val safeName = preset.name.trim().take(60).ifEmpty { "Creator Preset" }
            if (preset.id.isBlank()) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to safeName,
                        "layoutMode" to LayoutMode.fromRaw(preset.layoutMode).name,
                        "captionPreset" to CaptionPreset.fromRaw(preset.captionPreset).name,
                        "captionPosition" to CaptionPosition.fromRaw(preset.captionPosition).name,
                        "captionFontSizeSp" to preset.captionFontSizeSp.coerceIn(12L, 40L),
                        "maxCaptionLines" to preset.maxCaptionLines.coerceIn(1L, 3L),
                        "watermarkText" to preset.watermarkText.take(40),
                        "exportPreset" to ExportPreset.fromRaw(preset.exportPreset).name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "name" to safeName,
                        "layoutMode" to LayoutMode.fromRaw(preset.layoutMode).name,
                        "captionPreset" to CaptionPreset.fromRaw(preset.captionPreset).name,
                        "captionPosition" to CaptionPosition.fromRaw(preset.captionPosition).name,
                        "captionFontSizeSp" to preset.captionFontSizeSp.coerceIn(12L, 40L),
                        "maxCaptionLines" to preset.maxCaptionLines.coerceIn(1L, 3L),
                        "watermarkText" to preset.watermarkText.take(40),
                        "exportPreset" to ExportPreset.fromRaw(preset.exportPreset).name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBrandPreset(presetId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/presets/$presetId"
        return try {
            val uid = requireUserId()
            require(presetId.isNotBlank()) { "presetId required" }
            val docRef = db.collection("users").document(uid).collection("presets").document(presetId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
