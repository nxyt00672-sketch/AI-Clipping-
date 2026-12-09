package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ClipCandidate
import com.example.model.ClipProject
import com.example.model.ClipStatus
import com.example.model.LanguageCode
import com.example.model.LayoutMode
import com.example.model.formatTimecodeMs
import com.example.ui.AiTaskState
import com.example.ui.UiState
import com.example.ui.components.AudioEnergyWaveform
import com.example.ui.components.ClipStatusChip
import com.example.ui.components.QaSummaryRow
import com.example.ui.components.QualityScoreBadge
import com.example.ui.theme.CoralRose
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MintQa
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceVariant
import com.example.ui.theme.WarmAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectDetailScreen(
    projectState: UiState<ClipProject?>,
    clipsState: UiState<List<ClipCandidate>>,
    aiTaskState: AiTaskState,
    onBack: () -> Unit,
    onOpenClipEditor: (String) -> Unit,
    onSetClipStatus: (ClipCandidate, ClipStatus) -> Unit,
    onReAnalyzeWithCache: (ClipProject) -> Unit,
    onBatchExport: (ClipProject, List<ClipCandidate>) -> Unit,
) {
    BackHandler(onBack = onBack)

    val project = (projectState as? UiState.Success)?.data
    val clips = (clipsState as? UiState.Success)?.data.orEmpty()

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
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "CANDIDATE MOMENTS",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan
                        )
                        Text(
                            text = project?.title ?: "Project",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (project != null) {
                        IconButton(
                            onClick = { onReAnalyzeWithCache(project) },
                            enabled = aiTaskState !is AiTaskState.Running,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("reanalyze_cached_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Re-rank with cached transcript",
                                tint = ElectricCyan
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (projectState is UiState.Loading || clipsState is UiState.Loading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = ElectricCyan)
            }
            return@Scaffold
        }

        if (project == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Project not found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }

        val approvedOrReady = clips.filter {
            val st = ClipStatus.fromRaw(it.clipStatus)
            st == ClipStatus.APPROVED || st == ClipStatus.RENDERED
        }
        val exportTargets = if (approvedOrReady.isNotEmpty()) approvedOrReady else clips.filter {
            ClipStatus.fromRaw(it.clipStatus) != ClipStatus.REJECTED
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)
        ) {
            // Project Header & Cached Transcript Card
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = StudioSurface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, StudioOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${project.width}×${project.height} • ${project.fps}fps • ${formatTimecodeMs(project.durationMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricCyan
                            )
                            Text(
                                text = LanguageCode.fromRaw(project.languageCode).label,
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmAmber
                            )
                        }
                        AudioEnergyWaveform(peaks = project.audioPeaks)
                        Text(
                            text = if (project.transcriptText.isNotBlank()) {
                                "Transcript cached (${project.transcriptSegments.size} timed segments) — style & caption re-renders reuse this cache."
                            } else {
                                "Visual & audio-peak analysis ready."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Button(
                            onClick = { onBatchExport(project, exportTargets) },
                            enabled = exportTargets.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = ObsidianBg,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("batch_export_button")
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Batch Render ${exportTargets.size} Clips (9:16 MP4)",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (aiTaskState is AiTaskState.Running) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ElectricCyan.copy(alpha = 0.12f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = ElectricCyan, strokeWidth = 2.dp)
                            Text(aiTaskState.stepLabel, color = ElectricCyan, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            } else if (aiTaskState is AiTaskState.Error) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = CoralRose.copy(alpha = 0.14f)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(aiTaskState.message, color = CoralRose, style = MaterialTheme.typography.bodyMedium)
                            OutlinedButton(onClick = { onReAnalyzeWithCache(project) }) {
                                Text("Retry AI Moment Detection")
                            }
                        }
                    }
                }
            }

            if (clips.isEmpty() && aiTaskState !is AiTaskState.Running) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = StudioSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("No candidate clips yet", style = MaterialTheme.typography.titleMedium)
                            Button(onClick = { onReAnalyzeWithCache(project) }) {
                                Text("Run AI Moment Detection")
                            }
                        }
                    }
                }
            }

            items(clips, key = { it.id }) { clip ->
                CandidateClipCard(
                    clip = clip,
                    onEdit = { onOpenClipEditor(clip.id) },
                    onApprove = { onSetClipStatus(clip, ClipStatus.APPROVED) },
                    onReject = { onSetClipStatus(clip, ClipStatus.REJECTED) },
                )
            }
        }
    }
}

@Composable
private fun CandidateClipCard(
    clip: ClipCandidate,
    onEdit: () -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val status = ClipStatus.fromRaw(clip.clipStatus)
    val durationSec = ((clip.endMs - clip.startMs) / 1000.0)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = StudioSurface,
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = if (status == ClipStatus.APPROVED) WarmAmber.copy(alpha = 0.6f) else StudioOutline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onEdit)
            .testTag("clip_card_${clip.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                QualityScoreBadge(score = clip.totalScore)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${formatTimecodeMs(clip.startMs)} → ${formatTimecodeMs(clip.endMs)} (${"%.1f".format(durationSec)}s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ClipStatusChip(status = status)
                }
            }

            Text(
                text = clip.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (clip.hookText.isNotBlank()) {
                Text(
                    text = "Hook: \"${clip.hookText}\"",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ElectricCyan
                )
            }

            if (clip.whySelected.isNotBlank()) {
                Text(
                    text = "Why selected: ${clip.whySelected}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            QaSummaryRow(qaSummary = clip.qaSummary, qaPassed = clip.qaPassed)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${LayoutMode.fromRaw(clip.layoutMode).label} • ${clip.captions.size} captions",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(
                        onClick = onReject,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Reject clip",
                            tint = CoralRose
                        )
                    }
                    IconButton(
                        onClick = onApprove,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Approve clip",
                            tint = MintQa
                        )
                    }
                    Button(
                        onClick = onEdit,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioSurfaceVariant,
                            contentColor = ElectricCyan
                        ),
                        modifier = Modifier
                            .height(40.dp)
                            .testTag("edit_clip_button_${clip.id}")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Edit 9:16")
                    }
                }
            }
        }
    }
}
