package com.example.ui.screens

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.model.BrandPreset
import com.example.model.CaptionLine
import com.example.model.CaptionPosition
import com.example.model.CaptionPreset
import com.example.model.ClipCandidate
import com.example.model.ClipProject
import com.example.model.ClipStatus
import com.example.model.ExportPreset
import com.example.model.LanguageCode
import com.example.model.LayoutMode
import com.example.model.formatTimecodeMs
import com.example.ui.AiTaskState
import com.example.ui.components.QaSummaryRow
import com.example.ui.components.TransparentScoreBreakdownCard
import com.example.ui.theme.CoralRose
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MintQa
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceVariant
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.delay
import kotlin.math.roundToLong

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ClipEditorScreen(
    project: ClipProject,
    clip: ClipCandidate,
    presets: List<BrandPreset>,
    aiTaskState: AiTaskState,
    hookSuggestions: List<String>,
    onBack: () -> Unit,
    onSaveClip: (ClipCandidate) -> Unit,
    onExportSingleClip: (ClipProject, ClipCandidate) -> Unit,
    onExportSubtitles: (ClipCandidate, Boolean) -> Unit,
    onShareRenderedMp4: (String) -> Unit,
    onAiRefineCaptions: (ClipCandidate, LanguageCode, String) -> Unit,
    onSaveAsBrandPreset: (BrandPreset) -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var draft by remember(clip.id, clip.updatedAt) { mutableStateOf(clip) }
    var editorTab by remember { mutableStateOf(0) }
    var showSafeZones by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(draft.startMs) }
    var editingCaptionIndex by remember { mutableStateOf<Int?>(null) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }

    val exoPlayer = remember(project.sourceUri) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
        }
    }

    LaunchedEffect(project.sourceUri, draft.startMs, draft.endMs) {
        val item = MediaItem.Builder()
            .setUri(Uri.parse(project.sourceUri))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(draft.startMs.coerceAtLeast(0L))
                    .setEndPositionMs(draft.endMs.coerceAtLeast(draft.startMs + 1000L))
                    .build()
            )
            .build()
        exoPlayer.setMediaItem(item)
        exoPlayer.prepare()
    }

    LaunchedEffect(exoPlayer, isPlaying, draft.startMs) {
        while (true) {
            currentPosMs = draft.startMs + exoPlayer.currentPosition.coerceAtLeast(0L)
            isPlaying = exoPlayer.isPlaying
            delay(100L)
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    Scaffold(
        containerColor = ObsidianBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianBg),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "9:16 VERTICAL EDITOR",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan
                        )
                        Text(
                            text = draft.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onSaveClip(draft) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("save_clip_edits_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = "Save edits", tint = ElectricCyan)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Phone-scale 9:16 Live Preview Frame
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                val layoutMode = LayoutMode.fromRaw(draft.layoutMode)
                Box(
                    modifier = Modifier
                        .width(220.dp)
                        .aspectRatio(9f / 16f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.Black)
                        .border(2.dp, StudioOutline, RoundedCornerShape(24.dp))
                ) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                player = exoPlayer
                                useController = false
                                resizeMode = if (layoutMode == LayoutMode.BLUR_FILL) {
                                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                                } else {
                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                }
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        update = { pv ->
                            pv.resizeMode = if (layoutMode == LayoutMode.BLUR_FILL) {
                                AspectRatioFrameLayout.RESIZE_MODE_FIT
                            } else {
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Optional split-screen visual guide
                    if (layoutMode == LayoutMode.SPLIT_SCREEN || layoutMode == LayoutMode.STACKED_SPEAKER) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .align(Alignment.Center)
                                .background(ElectricCyan.copy(alpha = 0.65f))
                        )
                    }

                    // Safe-zone margins overlay (Reels / Shorts / TikTok UI safe area)
                    if (showSafeZones) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 34.dp, bottom = 58.dp, start = 12.dp, end = 36.dp)
                                .border(
                                    width = 1.dp,
                                    color = WarmAmber.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                        )
                    }

                    // Creator Watermark preview
                    if (draft.watermarkText.isNotBlank()) {
                        Text(
                            text = draft.watermarkText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 18.dp, end = 12.dp)
                        )
                    }

                    // Live Word-Synced Caption Overlay Preview
                    LivePhoneCaptionOverlay(
                        clip = draft,
                        currentPosMs = currentPosMs,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Play/Pause tap target
                    IconButton(
                        onClick = {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianBg.copy(alpha = 0.72f))
                            .testTag("preview_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                            tint = ElectricCyan
                        )
                    }
                }
            }

            // Playback Timecode + Safe Zones Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${formatTimecodeMs(currentPosMs)}  (${formatTimecodeMs(draft.startMs)} → ${formatTimecodeMs(draft.endMs)})",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricCyan
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Visibility,
                        contentDescription = null,
                        tint = WarmAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Safe Area", style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.width(6.dp))
                    Switch(checked = showSafeZones, onCheckedChange = { showSafeZones = it })
                }
            }

            // Editor Sub-Tabs
            TabRow(
                selectedTabIndex = editorTab,
                containerColor = StudioSurface,
                contentColor = ElectricCyan,
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
            ) {
                Tab(selected = editorTab == 0, onClick = { editorTab = 0 }, text = { Text("Frame & Trim") })
                Tab(selected = editorTab == 1, onClick = { editorTab = 1 }, text = { Text("Captions & AI") })
                Tab(selected = editorTab == 2, onClick = { editorTab = 2 }, text = { Text("Score & Export") })
            }

            when (editorTab) {
                0 -> FrameAndTrimTab(
                    projectDurationMs = project.durationMs.coerceAtLeast(draft.endMs),
                    draft = draft,
                    presets = presets,
                    onUpdateDraft = { draft = it },
                    onSaveAsPresetClick = { showSavePresetDialog = true },
                )

                1 -> CaptionsAndAiTab(
                    draft = draft,
                    aiTaskState = aiTaskState,
                    hookSuggestions = hookSuggestions,
                    onUpdateDraft = { draft = it },
                    onEditCaptionClick = { idx -> editingCaptionIndex = idx },
                    onAiRefine = { lang, prompt ->
                        onSaveClip(draft)
                        onAiRefineCaptions(draft, lang, prompt)
                    },
                    onExportSrt = { onExportSubtitles(draft, false) },
                    onExportVtt = { onExportSubtitles(draft, true) },
                )

                2 -> ScoreAndExportTab(
                    project = project,
                    draft = draft,
                    onUpdateDraft = { draft = it },
                    onApproveAndSave = {
                        val approved = draft.copy(clipStatus = ClipStatus.APPROVED.name)
                        draft = approved
                        onSaveClip(approved)
                    },
                    onExportSingle = {
                        onSaveClip(draft)
                        onExportSingleClip(project, draft)
                    },
                    onShareMp4 = onShareRenderedMp4,
                )
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }

    editingCaptionIndex?.let { idx ->
        val target = draft.captions.getOrNull(idx)
        if (target != null) {
            var editedText by remember(idx) { mutableStateOf(target.text) }
            var editedTranslation by remember(idx) { mutableStateOf(target.translatedText) }
            AlertDialog(
                onDismissRequest = { editingCaptionIndex = null },
                containerColor = StudioCardElevated,
                title = { Text("Edit Caption Line") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "${formatTimecodeMs(target.startMs)} → ${formatTimecodeMs(target.endMs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan
                        )
                        OutlinedTextField(
                            value = editedText,
                            onValueChange = { editedText = it },
                            label = { Text("Caption Text") },
                            maxLines = 3
                        )
                        OutlinedTextField(
                            value = editedTranslation,
                            onValueChange = { editedTranslation = it },
                            label = { Text("Optional Translation") },
                            maxLines = 2
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val updatedList = draft.captions.toMutableList()
                            updatedList[idx] = target.copy(
                                text = editedText.trim(),
                                translatedText = editedTranslation.trim()
                            )
                            val next = draft.copy(captions = updatedList)
                            draft = next
                            onSaveClip(next)
                            editingCaptionIndex = null
                        }
                    ) {
                        Text("Save", color = ElectricCyan)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { editingCaptionIndex = null }) { Text("Cancel") }
                }
            )
        }
    }

    if (showSavePresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            containerColor = StudioCardElevated,
            title = { Text("Save Brand Preset") },
            text = {
                OutlinedTextField(
                    value = presetNameInput,
                    onValueChange = { presetNameInput = it },
                    label = { Text("Preset Name (e.g. Reels Karaoke)") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveAsBrandPreset(
                            BrandPreset(
                                name = presetNameInput.trim().ifEmpty { "Creator Preset" },
                                layoutMode = draft.layoutMode,
                                captionPreset = draft.captionPreset,
                                captionPosition = draft.captionPosition,
                                captionFontSizeSp = draft.captionFontSizeSp,
                                maxCaptionLines = draft.maxCaptionLines,
                                watermarkText = draft.watermarkText,
                                exportPreset = draft.exportPreset,
                            )
                        )
                        showSavePresetDialog = false
                        presetNameInput = ""
                    }
                ) {
                    Text("Save Preset", color = ElectricCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun LivePhoneCaptionOverlay(
    clip: ClipCandidate,
    currentPosMs: Long,
    modifier: Modifier = Modifier,
) {
    val activeLine = clip.captions.firstOrNull { currentPosMs in it.startMs..it.endMs }
        ?: clip.captions.firstOrNull()
    if (activeLine == null) return

    val position = CaptionPosition.fromRaw(clip.captionPosition)
    val preset = CaptionPreset.fromRaw(clip.captionPreset)
    val align = when (position) {
        CaptionPosition.TOP_SAFE -> Alignment.TopCenter
        CaptionPosition.MIDDLE -> Alignment.Center
        CaptionPosition.BOTTOM_SAFE -> Alignment.BottomCenter
    }
    val paddingModifier = when (position) {
        CaptionPosition.TOP_SAFE -> Modifier.padding(top = 44.dp, start = 14.dp, end = 28.dp)
        CaptionPosition.MIDDLE -> Modifier.padding(horizontal = 14.dp)
        CaptionPosition.BOTTOM_SAFE -> Modifier.padding(bottom = 66.dp, start = 14.dp, end = 28.dp)
    }

    val words = activeLine.text.split(Regex("\\s+")).filter { it.isNotBlank() }
    val spanMs = (activeLine.endMs - activeLine.startMs).coerceAtLeast(1L)
    val progress = ((currentPosMs - activeLine.startMs).toFloat() / spanMs.toFloat()).coerceIn(0f, 1f)
    val activeWordIdx = (progress * words.size).toInt().coerceIn(0, (words.size - 1).coerceAtLeast(0))

    val styledText = buildAnnotatedString {
        words.forEachIndexed { idx, w ->
            if (idx > 0) append(" ")
            val wordColor = when {
                preset == CaptionPreset.KARAOKE && idx == activeWordIdx -> ElectricCyan
                preset == CaptionPreset.BOLD_HIGHLIGHT && idx == activeWordIdx -> WarmAmber
                else -> Color.White
            }
            withStyle(
                SpanStyle(
                    color = wordColor,
                    fontWeight = if (preset == CaptionPreset.MINIMAL) FontWeight.Medium else FontWeight.ExtraBold
                )
            ) {
                append(w)
            }
        }
    }

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .align(align)
                .then(paddingModifier)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (preset == CaptionPreset.MINIMAL || preset == CaptionPreset.CLEAN) {
                        ObsidianBg.copy(alpha = 0.48f)
                    } else {
                        ObsidianBg.copy(alpha = 0.82f)
                    }
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = styledText,
                fontSize = (clip.captionFontSizeSp.toFloat() * 0.56f).coerceIn(11f, 20f).sp,
                lineHeight = 18.sp,
                maxLines = clip.maxCaptionLines.toInt().coerceIn(1, 3),
                textAlign = TextAlign.Center
            )
            if (activeLine.translatedText.isNotBlank()) {
                Text(
                    text = activeLine.translatedText,
                    fontSize = 10.sp,
                    color = WarmAmber,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FrameAndTrimTab(
    projectDurationMs: Long,
    draft: ClipCandidate,
    presets: List<BrandPreset>,
    onUpdateDraft: (ClipCandidate) -> Unit,
    onSaveAsPresetClick: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = draft.title,
            onValueChange = { onUpdateDraft(draft.copy(title = it.take(120))) },
            label = { Text("Clip Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ElectricCyan,
                unfocusedBorderColor = StudioOutline,
                focusedContainerColor = StudioSurface,
                unfocusedContainerColor = StudioSurface,
            )
        )

        // Trim Handles
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = StudioSurface,
            border = androidx.compose.foundation.BorderStroke(1.dp, StudioOutline)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Trim Window", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${"%.1f".format((draft.endMs - draft.startMs) / 1000.0)}s",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan
                    )
                }
                RangeSlider(
                    value = draft.startMs.toFloat()..draft.endMs.toFloat(),
                    onValueChange = { range ->
                        val s = range.start.roundToLong().coerceAtLeast(0L)
                        val e = range.endInclusive.roundToLong().coerceAtLeast(s + 1000L)
                        onUpdateDraft(draft.copy(startMs = s, endMs = e))
                    },
                    valueRange = 0f..projectDurationMs.toFloat().coerceAtLeast(2000f)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = {
                            onUpdateDraft(draft.copy(startMs = (draft.startMs - 500L).coerceAtLeast(0L)))
                        }) { Text("-0.5s Start") }
                        OutlinedButton(onClick = {
                            onUpdateDraft(draft.copy(startMs = (draft.startMs + 500L).coerceAtMost(draft.endMs - 1000L)))
                        }) { Text("+0.5s") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = {
                            onUpdateDraft(draft.copy(endMs = (draft.endMs - 500L).coerceAtLeast(draft.startMs + 1000L)))
                        }) { Text("-0.5s") }
                        OutlinedButton(onClick = {
                            onUpdateDraft(draft.copy(endMs = (draft.endMs + 500L).coerceAtMost(projectDurationMs)))
                        }) { Text("+0.5s End") }
                    }
                }
            }
        }

        // Layout Mode & Crop Anchor
        Text("Vertical 9:16 Layout Mode (Never Stretched)", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LayoutMode.entries.forEach { mode ->
                FilterChip(
                    selected = draft.layoutMode == mode.name,
                    onClick = { onUpdateDraft(draft.copy(layoutMode = mode.name)) },
                    label = { Text(mode.label) }
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = StudioSurface,
            border = androidx.compose.foundation.BorderStroke(1.dp, StudioOutline)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Horizontal Crop Anchor", style = MaterialTheme.typography.titleSmall)
                    Text("${(draft.cropAnchorX * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                }
                Slider(
                    value = draft.cropAnchorX.toFloat(),
                    onValueChange = { onUpdateDraft(draft.copy(cropAnchorX = it.toDouble())) },
                    valueRange = 0f..1f
                )
            }
        }

        if (presets.isNotEmpty()) {
            Text("Apply Brand Preset", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { preset ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            onUpdateDraft(
                                draft.copy(
                                    layoutMode = preset.layoutMode,
                                    captionPreset = preset.captionPreset,
                                    captionPosition = preset.captionPosition,
                                    captionFontSizeSp = preset.captionFontSizeSp,
                                    maxCaptionLines = preset.maxCaptionLines,
                                    watermarkText = preset.watermarkText,
                                    exportPreset = preset.exportPreset,
                                )
                            )
                        },
                        label = { Text(preset.name) }
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onSaveAsPresetClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Save Current Style as Brand Preset")
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CaptionsAndAiTab(
    draft: ClipCandidate,
    aiTaskState: AiTaskState,
    hookSuggestions: List<String>,
    onUpdateDraft: (ClipCandidate) -> Unit,
    onEditCaptionClick: (Int) -> Unit,
    onAiRefine: (LanguageCode, String) -> Unit,
    onExportSrt: () -> Unit,
    onExportVtt: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Caption Style Preset", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CaptionPreset.entries.forEach { preset ->
                FilterChip(
                    selected = draft.captionPreset == preset.name,
                    onClick = { onUpdateDraft(draft.copy(captionPreset = preset.name)) },
                    label = { Text(preset.label) }
                )
            }
        }

        Text("Safe Margin Position", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CaptionPosition.entries.forEach { pos ->
                FilterChip(
                    selected = draft.captionPosition == pos.name,
                    onClick = { onUpdateDraft(draft.copy(captionPosition = pos.name)) },
                    label = { Text(pos.label) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = draft.watermarkText,
                onValueChange = { onUpdateDraft(draft.copy(watermarkText = it.take(40))) },
                label = { Text("Creator Handle / Watermark") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = StudioOutline,
                    focusedContainerColor = StudioSurface,
                    unfocusedContainerColor = StudioSurface,
                )
            )
        }

        // Gemini Caption & Hook AI Tools
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = StudioSurfaceVariant,
            border = androidx.compose.foundation.BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ElectricCyan)
                    Text("Gemini Caption & Hook Polish", style = MaterialTheme.typography.titleSmall)
                }
                if (aiTaskState is AiTaskState.Running) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = ElectricCyan, strokeWidth = 2.dp)
                        Text(aiTaskState.stepLabel, style = MaterialTheme.typography.bodySmall, color = ElectricCyan)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            onAiRefine(LanguageCode.AUTO, "Fix punctuation, casing, and natural 2-line sentence breaks without clickbait.")
                        },
                        enabled = aiTaskState !is AiTaskState.Running
                    ) { Text("Fix Breaks & Punctuation") }

                    OutlinedButton(
                        onClick = {
                            onAiRefine(LanguageCode.HINGLISH, "Convert or transliterate into crisp Hinglish while keeping original.")
                        },
                        enabled = aiTaskState !is AiTaskState.Running
                    ) { Text("Hinglish + Original") }

                    OutlinedButton(
                        onClick = {
                            onAiRefine(LanguageCode.EN, "Translate captions to clear English while preserving original text.")
                        },
                        enabled = aiTaskState !is AiTaskState.Running
                    ) { Text("Translate EN") }
                }

                if (hookSuggestions.isNotEmpty()) {
                    Text("Suggested Hook Titles (Tap to apply):", style = MaterialTheme.typography.labelMedium, color = WarmAmber)
                    hookSuggestions.forEach { titleOpt ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = StudioSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onUpdateDraft(draft.copy(title = titleOpt, hookText = titleOpt)) }
                        ) {
                            Text(
                                text = titleOpt,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Caption-only SRT/VTT Export
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onExportSrt,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Export .SRT")
            }
            OutlinedButton(
                onClick = onExportVtt,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Export .VTT")
            }
        }

        Text("Editable Transcript Captions (Tap line to edit)", style = MaterialTheme.typography.titleSmall)
        draft.captions.forEachIndexed { idx, line ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = StudioSurface,
                border = androidx.compose.foundation.BorderStroke(1.dp, StudioOutline),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onEditCaptionClick(idx) }
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${formatTimecodeMs(line.startMs)} → ${formatTimecodeMs(line.endMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan
                    )
                    Text(text = line.text, style = MaterialTheme.typography.bodyMedium)
                    if (line.translatedText.isNotBlank()) {
                        Text(text = line.translatedText, style = MaterialTheme.typography.bodySmall, color = WarmAmber)
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScoreAndExportTab(
    project: ClipProject,
    draft: ClipCandidate,
    onUpdateDraft: (ClipCandidate) -> Unit,
    onApproveAndSave: () -> Unit,
    onExportSingle: () -> Unit,
    onShareMp4: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TransparentScoreBreakdownCard(clip = draft)

        Text("Platform Export Preset (1080×1920 H.264/AAC)", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExportPreset.entries.forEach { preset ->
                FilterChip(
                    selected = draft.exportPreset == preset.name,
                    onClick = { onUpdateDraft(draft.copy(exportPreset = preset.name)) },
                    label = { Text(preset.label) }
                )
            }
        }

        QaSummaryRow(qaSummary = draft.qaSummary, qaPassed = draft.qaPassed)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onApproveAndSave,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Default.Check, contentDescription = null, tint = MintQa)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Approve Clip")
            }

            Button(
                onClick = onExportSingle,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = ObsidianBg,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("export_single_mp4_button")
            ) {
                Icon(Icons.Default.FileDownload, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Render 9:16 MP4", fontWeight = FontWeight.Bold)
            }
        }

        if (draft.lastRenderedPath.isNotBlank()) {
            OutlinedButton(
                onClick = { onShareMp4(draft.lastRenderedPath) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Share / Open Last Rendered MP4")
            }
        }
    }
}
