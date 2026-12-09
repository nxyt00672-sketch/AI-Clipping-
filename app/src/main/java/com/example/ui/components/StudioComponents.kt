package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ClipCandidate
import com.example.model.ClipStatus
import com.example.ui.theme.CoralRose
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MintQa
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurfaceVariant
import com.example.ui.theme.WarmAmber

@Composable
fun QualityScoreBadge(
    score: Long,
    modifier: Modifier = Modifier,
) {
    val accent = when {
        score >= 82 -> MintQa
        score >= 65 -> ElectricCyan
        else -> WarmAmber
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.14f),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = "QUALITY $score",
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun ClipStatusChip(
    status: ClipStatus,
    modifier: Modifier = Modifier,
) {
    val color = when (status) {
        ClipStatus.CANDIDATE -> ElectricCyan
        ClipStatus.APPROVED -> WarmAmber
        ClipStatus.RENDERED -> MintQa
        ClipStatus.REJECTED -> CoralRose
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.15f),
    ) {
        Text(
            text = status.label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun AudioEnergyWaveform(
    peaks: List<Double>,
    highlightStartFraction: Float = 0f,
    highlightEndFraction: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val safePeaks = if (peaks.isEmpty()) List(32) { 0.3 } else peaks
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(StudioSurfaceVariant)
            .border(1.dp, StudioOutline, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        val barCount = safePeaks.size
        val step = size.width / barCount.coerceAtLeast(1)
        val barWidth = (step * 0.58f).coerceAtLeast(2f)
        safePeaks.forEachIndexed { idx, value ->
            val frac = idx.toFloat() / barCount.toFloat()
            val inRange = frac in highlightStartFraction..highlightEndFraction
            val barColor = if (inRange) ElectricCyan else Color(0xFF475569)
            val barHeight = (size.height * value.toFloat().coerceIn(0.12f, 1f))
            val top = (size.height - barHeight) / 2f
            drawRoundRect(
                color = barColor,
                topLeft = Offset(idx * step, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(4f, 4f)
            )
        }
    }
}

@Composable
fun TransparentScoreBreakdownCard(
    clip: ClipCandidate,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = StudioCardElevated,
        border = androidx.compose.foundation.BorderStroke(1.dp, StudioOutline)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Why Selected & Signal Breakdown",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                QualityScoreBadge(score = clip.totalScore)
            }
            if (clip.whySelected.isNotBlank()) {
                Text(
                    text = clip.whySelected,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            ScoreMetricRow("Hook & Context (20%)", clip.hookScore, ElectricCyan)
            ScoreMetricRow("Payoff Completeness (20%)", clip.payoffScore, MintQa)
            ScoreMetricRow("Audio Clarity (15%)", clip.audioClarityScore, ElectricCyan)
            ScoreMetricRow("Visual Action (15%)", clip.visualInterestScore, WarmAmber)
            ScoreMetricRow("Emotion & Surprise (15%)", clip.emotionScore, CoralRose)
            ScoreMetricRow("Caption & Crop Fit (10%)", clip.captionCropScore, MintQa)
            ScoreMetricRow("Novelty vs Siblings (5%)", clip.noveltyScore, WarmAmber)
            Text(
                text = "Quality heuristic optimizes hook, story clarity, and framing — never a guarantee of views.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
            )
        }
    }
}

@Composable
private fun ScoreMetricRow(
    label: String,
    value: Long,
    barColor: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "$value/100",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(StudioSurfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((value.toFloat() / 100f).coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Brush.horizontalGradient(listOf(barColor.copy(alpha = 0.75f), barColor)))
            )
        }
    }
}

@Composable
fun QaSummaryRow(
    qaSummary: String,
    qaPassed: Boolean,
    modifier: Modifier = Modifier,
) {
    if (qaSummary.isBlank()) return
    val color = if (qaPassed) MintQa else WarmAmber
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (qaPassed) Icons.Default.CheckCircle else Icons.Default.Warning,
            contentDescription = if (qaPassed) "QA Passed" else "QA Warning",
            tint = color,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = qaSummary,
            style = MaterialTheme.typography.labelMedium,
            color = color
        )
    }
}
