package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.BrandPreset
import com.example.model.CaptionPreset
import com.example.model.ExportPreset
import com.example.model.LayoutMode
import com.example.model.RenderJobState
import com.example.model.RenderJobStatus
import com.example.ui.UiState
import com.example.ui.theme.CoralRose
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MintQa
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceVariant
import com.example.ui.theme.WarmAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportQueueScreen(
    renderQueue: List<RenderJobState>,
    onCancelAll: () -> Unit,
    onShareMp4: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasActive = renderQueue.any {
        it.status == RenderJobStatus.RENDERING || it.status == RenderJobStatus.QUEUED
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianBg),
                title = {
                    Column {
                        Text(
                            text = "MEDIA3 TRANSFORMER",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan
                        )
                        Text(
                            text = "Render Queue & QA",
                            style = MaterialTheme.typography.headlineSmall
                        )
                    }
                },
                actions = {
                    if (hasActive) {
                        TextButton(
                            onClick = onCancelAll,
                            modifier = Modifier.testTag("cancel_render_queue_button")
                        ) {
                            Icon(Icons.Default.Cancel, contentDescription = null, tint = CoralRose)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Cancel", color = CoralRose)
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (renderQueue.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = StudioSurface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, StudioOutline)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileDownload,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(38.dp)
                        )
                        Text("No renders queued yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Open a clip project and tap Batch Render or Render 9:16 MP4 to export H.264/AAC videos with automated QA checks.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)
            ) {
                items(renderQueue, key = { it.clipId }) { job ->
                    RenderJobCard(job = job, onShareMp4 = onShareMp4)
                }
            }
        }
    }
}

@Composable
private fun RenderJobCard(
    job: RenderJobState,
    onShareMp4: (String) -> Unit,
) {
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
                    text = job.clipTitle,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                val statusColor = when (job.status) {
                    RenderJobStatus.COMPLETED -> MintQa
                    RenderJobStatus.FAILED, RenderJobStatus.CANCELLED -> CoralRose
                    RenderJobStatus.RENDERING, RenderJobStatus.QA_CHECKING -> ElectricCyan
                    RenderJobStatus.QUEUED -> WarmAmber
                }
                Text(
                    text = job.status.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor
                )
            }

            if (job.status == RenderJobStatus.RENDERING || job.status == RenderJobStatus.QUEUED) {
                LinearProgressIndicator(
                    progress = { (job.progressPercent / 100f).coerceIn(0f, 1f) },
                    color = ElectricCyan,
                    trackColor = StudioSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                )
                Text(
                    text = "${job.progressPercent}% • Encoding 1080×1920 H.264/AAC",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (job.errorMessage != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = CoralRose)
                    Text(job.errorMessage, style = MaterialTheme.typography.bodySmall, color = CoralRose)
                }
            }

            job.qaReport?.let { qa ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StudioSurfaceVariant
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Automated QA Gate",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (qa.allPassed) MintQa else WarmAmber
                        )
                        qa.checks.forEach { check ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(
                                        imageVector = if (check.passed) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (check.passed) MintQa else CoralRose,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(check.label, style = MaterialTheme.typography.bodySmall)
                                }
                                Text(
                                    text = check.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (job.status == RenderJobStatus.COMPLETED && job.outputPath.isNotBlank()) {
                Button(
                    onClick = { onShareMp4(job.outputPath) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = ObsidianBg,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Share, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Share / Export MP4", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrandPresetsScreen(
    presetsState: UiState<List<BrandPreset>>,
    onSavePreset: (BrandPreset) -> Unit,
    onDeletePreset: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianBg),
                title = {
                    Column {
                        Text(
                            text = "BRANDING & TEMPLATES",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan
                        )
                        Text(
                            text = "Creator Presets",
                            style = MaterialTheme.typography.headlineSmall
                        )
                    }
                },
                actions = {
                    OutlinedButton(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("New")
                    }
                }
            )
        }
    ) { innerPadding ->
        val presets = (presetsState as? UiState.Success)?.data.orEmpty()
        if (presets.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = StudioSurface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, StudioOutline)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Style, contentDescription = null, tint = WarmAmber, modifier = Modifier.size(38.dp))
                        Text("Save your creator style", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Store reusable framing, karaoke caption presets, handle watermarks, and platform export targets for 1-tap consistency.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { showCreateDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBg)
                        ) {
                            Text("Create First Preset", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)
            ) {
                items(presets, key = { it.id }) { preset ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = StudioSurface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(preset.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${LayoutMode.fromRaw(preset.layoutMode).label} • ${CaptionPreset.fromRaw(preset.captionPreset).label} • ${ExportPreset.fromRaw(preset.exportPreset).label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ElectricCyan
                                )
                                if (preset.watermarkText.isNotBlank()) {
                                    Text(
                                        text = "Watermark: ${preset.watermarkText}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onDeletePreset(preset.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete preset", tint = CoralRose)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var watermark by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = StudioCardElevated,
            title = { Text("Create Brand Preset") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Preset Name") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = watermark,
                        onValueChange = { watermark = it },
                        label = { Text("Watermark @handle (Optional)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSavePreset(
                            BrandPreset(
                                name = name.trim().ifEmpty { "Reels Karaoke Preset" },
                                watermarkText = watermark.trim(),
                            )
                        )
                        showCreateDialog = false
                    }
                ) {
                    Text("Save", color = ElectricCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}
