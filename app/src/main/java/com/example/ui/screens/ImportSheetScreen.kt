package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CaptionPreset
import com.example.model.ExportPreset
import com.example.model.LanguageCode
import com.example.model.MediaInspectionResult
import com.example.model.SourceType
import com.example.model.formatTimecodeMs
import com.example.ui.AiTaskState
import com.example.ui.components.AudioEnergyWaveform
import com.example.ui.theme.CoralRose
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MintQa
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceVariant
import com.example.ui.theme.WarmAmber
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ImportProjectScreen(
    inspectionDraft: MediaInspectionResult?,
    inspectingMedia: Boolean,
    inspectionError: String?,
    aiTaskState: AiTaskState,
    onPickLocalVideo: (android.net.Uri) -> Unit,
    onInspectUrl: (String) -> Unit,
    onStartAnalysis: (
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
    ) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var sourceTab by remember { mutableStateOf(0) }
    var urlInput by remember { mutableStateOf("") }
    var projectTitle by remember { mutableStateOf("") }
    var rightsConfirmed by remember { mutableStateOf(false) }
    var durationRange by remember { mutableStateOf(20f..60f) }
    var selectedLanguage by remember { mutableStateOf(LanguageCode.AUTO) }
    var selectedNiche by remember { mutableStateOf("Gaming / Highlights") }
    var pastedTranscript by remember { mutableStateOf("") }
    var defaultWatermark by remember { mutableStateOf("") }
    var selectedCaptionPreset by remember { mutableStateOf(CaptionPreset.KARAOKE) }
    var selectedExportPreset by remember { mutableStateOf(ExportPreset.REELS) }
    var tagsInput by remember { mutableStateOf("highlights") }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickLocalVideo(uri)
        }
    }

    val niches = listOf(
        "Gaming / Highlights",
        "Podcast / Interview",
        "Tutorial / Education",
        "Creator Vlog",
        "Sports / Action"
    )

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
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to library"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "IMPORT & INSPECT",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan
                        )
                        Text(
                            text = "New Clipping Project",
                            style = MaterialTheme.typography.titleLarge
                        )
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Rights reminder banner
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = WarmAmber.copy(alpha = 0.12f),
                border = androidx.compose.foundation.BorderStroke(1.dp, WarmAmber.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = WarmAmber
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(id = R.string.rights_reminder_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = WarmAmber
                        )
                        Text(
                            text = stringResource(id = R.string.rights_reminder_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Source switcher
            TabRow(
                selectedTabIndex = sourceTab,
                containerColor = StudioSurface,
                contentColor = ElectricCyan,
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
            ) {
                Tab(
                    selected = sourceTab == 0,
                    onClick = { sourceTab = 0 },
                    text = { Text("Local Video") },
                    icon = { Icon(Icons.Default.VideoFile, contentDescription = null) }
                )
                Tab(
                    selected = sourceTab == 1,
                    onClick = { sourceTab = 1 },
                    text = { Text("Public Media URL") },
                    icon = { Icon(Icons.Default.Link, contentDescription = null) }
                )
            }

            if (sourceTab == 0) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = StudioSurface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, StudioOutline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            videoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        }
                        .testTag("pick_local_video_button")
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VideoFile,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (inspectionDraft != null) "Change Local Video (MP4/MOV/MKV/WebM)" else "Select Video via Android Photo Picker",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Zero-permission private picker • Inspects metadata locally",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("Public MP4 / WebM Media URL") },
                        placeholder = { Text("https://example.com/vod.mp4") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("public_url_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = StudioOutline,
                            focusedContainerColor = StudioSurface,
                            unfocusedContainerColor = StudioSurface,
                        )
                    )
                    OutlinedButton(
                        onClick = { onInspectUrl(urlInput) },
                        enabled = !inspectingMedia && urlInput.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("inspect_url_button")
                    ) {
                        Text("Inspect Remote Media Stream")
                    }
                }
            }

            if (inspectingMedia) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = ElectricCyan)
                    Text(
                        text = "Inspecting resolution, FPS, audio track & keyframes...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElectricCyan
                    )
                }
            }

            if (inspectionError != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CoralRose.copy(alpha = 0.14f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CoralRose.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = inspectionError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CoralRose,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (inspectionDraft != null) {
                InspectedMediaCard(inspection = inspectionDraft)
            }

            OutlinedTextField(
                value = projectTitle,
                onValueChange = { projectTitle = it },
                label = { Text("Project Title") },
                placeholder = { Text(inspectionDraft?.sourceLabel ?: "e.g. GTA Ranked Finals") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("project_title_input"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = StudioOutline,
                    focusedContainerColor = StudioSurface,
                    unfocusedContainerColor = StudioSurface,
                )
            )

            // Clip Duration Controls
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StudioSurface,
                border = androidx.compose.foundation.BorderStroke(1.dp, StudioOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Target Clip Duration", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${durationRange.start.roundToLong()}s – ${durationRange.endInclusive.roundToLong()}s",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "15–30s" to (15f..30f),
                            "20–60s" to (20f..60f),
                            "30–90s" to (30f..90f),
                        ).forEach { (label, range) ->
                            FilterChip(
                                selected = durationRange == range,
                                onClick = { durationRange = range },
                                label = { Text(label) }
                            )
                        }
                    }
                    RangeSlider(
                        value = durationRange,
                        onValueChange = { durationRange = it },
                        valueRange = 10f..120f
                    )
                }
            }

            // Niche & Language
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Content Niche / Detector Mode", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    niches.forEach { niche ->
                        FilterChip(
                            selected = selectedNiche == niche,
                            onClick = { selectedNiche = niche },
                            label = { Text(niche) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricCyan.copy(alpha = 0.2f),
                                selectedLabelColor = ElectricCyan
                            )
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Spoken Language (English / Hindi / Hinglish)", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LanguageCode.entries.forEach { lang ->
                        FilterChip(
                            selected = selectedLanguage == lang,
                            onClick = { selectedLanguage = lang },
                            label = { Text(lang.label) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = pastedTranscript,
                onValueChange = { pastedTranscript = it },
                label = { Text("Optional Transcript / SRT / Timestamp Notes") },
                placeholder = { Text("Paste transcript or leave blank for Gemini keyframe & energy detection...") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = StudioOutline,
                    focusedContainerColor = StudioSurface,
                    unfocusedContainerColor = StudioSurface,
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = defaultWatermark,
                    onValueChange = { defaultWatermark = it },
                    label = { Text("Watermark @handle") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = StudioOutline,
                        focusedContainerColor = StudioSurface,
                        unfocusedContainerColor = StudioSurface,
                    )
                )
                OutlinedTextField(
                    value = tagsInput,
                    onValueChange = { tagsInput = it },
                    label = { Text("Tags (comma)") },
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

            // Rights confirmation checkbox
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioSurface)
                    .border(1.dp, StudioOutline, RoundedCornerShape(12.dp))
                    .clickable { rightsConfirmed = !rightsConfirmed }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = rightsConfirmed,
                    onCheckedChange = { rightsConfirmed = it },
                    colors = CheckboxDefaults.colors(checkedColor = MintQa),
                    modifier = Modifier.testTag("rights_checkbox")
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "I confirm I own or have explicit creator permission to clip this source video.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (aiTaskState is AiTaskState.Error) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CoralRose.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = aiTaskState.message,
                        color = CoralRose,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            val isRunningAi = aiTaskState is AiTaskState.Running
            Button(
                onClick = {
                    val tags = tagsInput.split(",")
                        .map { it.trim().take(32) }
                        .filter { it.isNotEmpty() }
                        .take(10)
                    onStartAnalysis(
                        projectTitle,
                        if (sourceTab == 0) SourceType.LOCAL_FILE else SourceType.PUBLIC_URL,
                        rightsConfirmed,
                        durationRange.start.roundToLong(),
                        durationRange.endInclusive.roundToLong(),
                        selectedLanguage,
                        selectedNiche,
                        pastedTranscript,
                        defaultWatermark.trim(),
                        selectedCaptionPreset,
                        selectedExportPreset,
                        tags,
                    )
                },
                enabled = inspectionDraft != null && rightsConfirmed && !isRunningAi && !inspectingMedia,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = ObsidianBg,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("analyze_moments_button")
            ) {
                if (isRunningAi) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = ObsidianBg, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text((aiTaskState as AiTaskState.Running).stepLabel, fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Inspect & Find Top Moments", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun InspectedMediaCard(inspection: MediaInspectionResult) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudioSurfaceVariant,
        border = androidx.compose.foundation.BorderStroke(1.dp, MintQa.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MintQa)
                Text(
                    text = "Media Verified: ${inspection.sourceLabel}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MintQa
                )
            }
            Text(
                text = "${inspection.width}×${inspection.height} • ${inspection.fps} FPS • ${formatTimecodeMs(inspection.durationMs)} • ${if (inspection.hasAudio) "Audio Track OK" else "No Audio Track"}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (inspection.sampledFrames.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(inspection.sampledFrames) { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Sampled keyframe",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 86.dp, height = 54.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, StudioOutline, RoundedCornerShape(8.dp))
                        )
                    }
                }
            }
            AudioEnergyWaveform(peaks = inspection.audioPeaks)
        }
    }
}
