package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.ai.AiClipRepository
import com.example.data.StudioRepository
import com.example.firebase.signOutUser
import com.example.media.VideoClipExporter
import com.example.model.LanguageCode
import com.example.model.RenderJobStatus
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BrandPresetsScreen
import com.example.ui.screens.ClipEditorScreen
import com.example.ui.screens.ExportQueueScreen
import com.example.ui.screens.ImportProjectScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ProjectDetailScreen
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.TextSecondary
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

const val ROUTE_LIBRARY = "library"
const val ROUTE_QUEUE = "queue"
const val ROUTE_PRESETS = "presets"
const val ROUTE_IMPORT = "import_project"
const val ROUTE_PROJECT_DETAIL = "project_detail"
const val ROUTE_CLIP_EDITOR = "clip_editor"

@Composable
fun NexoraAppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        androidx.compose.runtime.key(user.uid) {
            AuthenticatedStudioShell(
                currentUserId = user.uid,
                userEmail = user.email,
            )
        }
    }
}

@Composable
private fun AuthenticatedStudioShell(
    currentUserId: String,
    userEmail: String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val studioViewModel: StudioViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                StudioViewModel(
                    repository = StudioRepository(db),
                    aiRepository = AiClipRepository(),
                    exporter = VideoClipExporter(app.applicationContext),
                    currentUserId = currentUserId,
                )
            }
        }
    )

    val projectsState by studioViewModel.projectsState.collectAsStateWithLifecycle()
    val presetsState by studioViewModel.presetsState.collectAsStateWithLifecycle()
    val selectedProjectState by studioViewModel.selectedProjectState.collectAsStateWithLifecycle()
    val selectedClipsState by studioViewModel.selectedClipsState.collectAsStateWithLifecycle()
    val selectedClipId by studioViewModel.selectedClipId.collectAsStateWithLifecycle()
    val aiTaskState by studioViewModel.aiTaskState.collectAsStateWithLifecycle()
    val hookSuggestions by studioViewModel.hookSuggestions.collectAsStateWithLifecycle()
    val inspectionDraft by studioViewModel.inspectionDraft.collectAsStateWithLifecycle()
    val inspectingMedia by studioViewModel.inspectingMedia.collectAsStateWithLifecycle()
    val inspectionError by studioViewModel.inspectionError.collectAsStateWithLifecycle()
    val renderQueue by studioViewModel.renderQueue.collectAsStateWithLifecycle()
    val userMessage by studioViewModel.userMessage.collectAsStateWithLifecycle()

    var currentRoute by remember { mutableStateOf(ROUTE_LIBRARY) }
    var activeTopTab by remember { mutableStateOf(ROUTE_LIBRARY) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(userMessage) {
        val msg = userMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            studioViewModel.clearUserMessage()
        }
    }

    LaunchedEffect(aiTaskState) {
        if (aiTaskState is AiTaskState.Success) {
            snackbarHostState.showSnackbar((aiTaskState as AiTaskState.Success).message)
            studioViewModel.clearAiTaskState()
        }
    }

    val activeQueueCount = renderQueue.count {
        it.status == RenderJobStatus.RENDERING || it.status == RenderJobStatus.QUEUED
    }

    val showTopLevelNav = currentRoute == ROUTE_LIBRARY || currentRoute == ROUTE_QUEUE || currentRoute == ROUTE_PRESETS

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            containerColor = ObsidianBg,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    NavigationBar(
                        containerColor = StudioSurface,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        NavigationBarItem(
                            selected = activeTopTab == ROUTE_LIBRARY,
                            onClick = {
                                activeTopTab = ROUTE_LIBRARY
                                currentRoute = ROUTE_LIBRARY
                            },
                            icon = { Icon(Icons.Default.Movie, contentDescription = "Library") },
                            label = { Text("Library") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ElectricCyan,
                                selectedTextColor = ElectricCyan,
                                unselectedIconColor = TextSecondary,
                                unselectedTextColor = TextSecondary,
                                indicatorColor = ElectricCyan.copy(alpha = 0.16f),
                            ),
                            modifier = Modifier.testTag("nav_library")
                        )
                        NavigationBarItem(
                            selected = activeTopTab == ROUTE_QUEUE,
                            onClick = {
                                activeTopTab = ROUTE_QUEUE
                                currentRoute = ROUTE_QUEUE
                            },
                            icon = {
                                BadgedBox(badge = {
                                    if (activeQueueCount > 0) {
                                        Badge { Text("$activeQueueCount") }
                                    }
                                }) {
                                    Icon(Icons.Default.FileDownload, contentDescription = "Queue")
                                }
                            },
                            label = { Text("Queue") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ElectricCyan,
                                selectedTextColor = ElectricCyan,
                                unselectedIconColor = TextSecondary,
                                unselectedTextColor = TextSecondary,
                                indicatorColor = ElectricCyan.copy(alpha = 0.16f),
                            ),
                            modifier = Modifier.testTag("nav_queue")
                        )
                        NavigationBarItem(
                            selected = activeTopTab == ROUTE_PRESETS,
                            onClick = {
                                activeTopTab = ROUTE_PRESETS
                                currentRoute = ROUTE_PRESETS
                            },
                            icon = { Icon(Icons.Default.Style, contentDescription = "Presets") },
                            label = { Text("Presets") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ElectricCyan,
                                selectedTextColor = ElectricCyan,
                                unselectedIconColor = TextSecondary,
                                unselectedTextColor = TextSecondary,
                                indicatorColor = ElectricCyan.copy(alpha = 0.16f),
                            ),
                            modifier = Modifier.testTag("nav_presets")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useRail) {
                    NavigationRail(containerColor = StudioSurface) {
                        NavigationRailItem(
                            selected = activeTopTab == ROUTE_LIBRARY,
                            onClick = {
                                activeTopTab = ROUTE_LIBRARY
                                currentRoute = ROUTE_LIBRARY
                            },
                            icon = { Icon(Icons.Default.Movie, contentDescription = "Library") },
                            label = { Text("Library") }
                        )
                        NavigationRailItem(
                            selected = activeTopTab == ROUTE_QUEUE,
                            onClick = {
                                activeTopTab = ROUTE_QUEUE
                                currentRoute = ROUTE_QUEUE
                            },
                            icon = { Icon(Icons.Default.FileDownload, contentDescription = "Queue") },
                            label = { Text("Queue") }
                        )
                        NavigationRailItem(
                            selected = activeTopTab == ROUTE_PRESETS,
                            onClick = {
                                activeTopTab = ROUTE_PRESETS
                                currentRoute = ROUTE_PRESETS
                            },
                            icon = { Icon(Icons.Default.Style, contentDescription = "Presets") },
                            label = { Text("Presets") }
                        )
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(modifier = Modifier.widthIn(max = 840.dp).fillMaxSize()) {
                        when (currentRoute) {
                            ROUTE_LIBRARY -> {
                                LibraryScreen(
                                    projectsState = projectsState,
                                    userEmail = userEmail,
                                    onNewProjectClick = {
                                        studioViewModel.clearInspectionDraft()
                                        studioViewModel.clearAiTaskState()
                                        currentRoute = ROUTE_IMPORT
                                    },
                                    onOpenProject = { projId ->
                                        studioViewModel.selectProject(projId)
                                        currentRoute = ROUTE_PROJECT_DETAIL
                                    },
                                    onToggleFavorite = { studioViewModel.toggleFavorite(it) },
                                    onDeleteProject = { studioViewModel.deleteProject(it) },
                                    onSignOut = { signOutUser(credentialManager, scope) }
                                )
                            }

                            ROUTE_QUEUE -> {
                                ExportQueueScreen(
                                    renderQueue = renderQueue,
                                    onCancelAll = { studioViewModel.cancelBatchExport() },
                                    onShareMp4 = { path ->
                                        studioViewModel.buildShareMp4Intent(path)?.let {
                                            context.startActivity(it)
                                        }
                                    }
                                )
                            }

                            ROUTE_PRESETS -> {
                                BrandPresetsScreen(
                                    presetsState = presetsState,
                                    onSavePreset = { studioViewModel.savePreset(it) },
                                    onDeletePreset = { studioViewModel.deletePreset(it) },
                                )
                            }

                            ROUTE_IMPORT -> {
                                ImportProjectScreen(
                                    inspectionDraft = inspectionDraft,
                                    inspectingMedia = inspectingMedia,
                                    inspectionError = inspectionError,
                                    aiTaskState = aiTaskState,
                                    onPickLocalVideo = { uri ->
                                        studioViewModel.inspectLocalVideo(context, uri)
                                    },
                                    onInspectUrl = { url ->
                                        studioViewModel.inspectPublicUrl(url)
                                    },
                                    onStartAnalysis = { title, sourceType, rightsConfirmed, minSec, maxSec, lang, niche, transcript, watermark, capPreset, expPreset, tags ->
                                        studioViewModel.createProjectAndAnalyze(
                                            title = title,
                                            sourceType = sourceType,
                                            rightsConfirmed = rightsConfirmed,
                                            targetMinSec = minSec,
                                            targetMaxSec = maxSec,
                                            language = lang,
                                            nicheStyle = niche,
                                            pastedTranscript = transcript,
                                            defaultWatermark = watermark,
                                            defaultCaptionPreset = capPreset,
                                            defaultExportPreset = expPreset,
                                            tags = tags,
                                            onProjectCreated = { _ ->
                                                currentRoute = ROUTE_PROJECT_DETAIL
                                            }
                                        )
                                    },
                                    onBack = { currentRoute = ROUTE_LIBRARY }
                                )
                            }

                            ROUTE_PROJECT_DETAIL -> {
                                ProjectDetailScreen(
                                    projectState = selectedProjectState,
                                    clipsState = selectedClipsState,
                                    aiTaskState = aiTaskState,
                                    onBack = {
                                        studioViewModel.selectProject(null)
                                        currentRoute = ROUTE_LIBRARY
                                    },
                                    onOpenClipEditor = { clipId ->
                                        studioViewModel.selectClip(clipId)
                                        currentRoute = ROUTE_CLIP_EDITOR
                                    },
                                    onSetClipStatus = { clip, status ->
                                        studioViewModel.setClipStatus(clip, status)
                                    },
                                    onReAnalyzeWithCache = { proj ->
                                        studioViewModel.reAnalyzeProjectWithCachedTranscript(
                                            context = context,
                                            project = proj,
                                            nicheStyle = "Creator Highlights",
                                            targetMinSec = proj.targetMinSec,
                                            targetMaxSec = proj.targetMaxSec,
                                            language = LanguageCode.fromRaw(proj.languageCode)
                                        )
                                    },
                                    onBatchExport = { proj, clipsToExport ->
                                        studioViewModel.enqueueBatchExport(proj, clipsToExport)
                                        activeTopTab = ROUTE_QUEUE
                                        currentRoute = ROUTE_QUEUE
                                    }
                                )
                            }

                            ROUTE_CLIP_EDITOR -> {
                                val project = (selectedProjectState as? UiState.Success)?.data
                                val clips = (selectedClipsState as? UiState.Success)?.data.orEmpty()
                                val clip = clips.firstOrNull { it.id == selectedClipId }
                                val presets = (presetsState as? UiState.Success)?.data.orEmpty()

                                if (project != null && clip != null) {
                                    ClipEditorScreen(
                                        project = project,
                                        clip = clip,
                                        presets = presets,
                                        aiTaskState = aiTaskState,
                                        hookSuggestions = hookSuggestions,
                                        onBack = { currentRoute = ROUTE_PROJECT_DETAIL },
                                        onSaveClip = { studioViewModel.saveClipEdits(it) },
                                        onExportSingleClip = { proj, c ->
                                            studioViewModel.enqueueBatchExport(proj, listOf(c))
                                            activeTopTab = ROUTE_QUEUE
                                            currentRoute = ROUTE_QUEUE
                                        },
                                        onExportSubtitles = { c, asVtt ->
                                            val shareIntent = studioViewModel.buildShareSubtitleIntent(c, asVtt)
                                            context.startActivity(shareIntent)
                                        },
                                        onShareRenderedMp4 = { path ->
                                            studioViewModel.buildShareMp4Intent(path)?.let {
                                                context.startActivity(it)
                                            }
                                        },
                                        onAiRefineCaptions = { c, lang, prompt ->
                                            studioViewModel.refineClipCaptionsWithAi(c, lang, prompt)
                                        },
                                        onSaveAsBrandPreset = { studioViewModel.savePreset(it) }
                                    )
                                } else {
                                    currentRoute = ROUTE_PROJECT_DETAIL
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
