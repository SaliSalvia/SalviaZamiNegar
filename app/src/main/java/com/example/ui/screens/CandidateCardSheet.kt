package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddTask
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.EvidenceGrade
import com.example.data.model.FieldReportItem
import com.example.data.model.ReviewDecision
import com.example.data.model.ScreeningCandidate
import com.example.ui.components.ConfidenceScoreGauge
import com.example.ui.components.EvidenceBalanceBar
import com.example.ui.components.LtrMonoText
import com.example.ui.components.glassSheen
import com.example.ui.components.reticleCorners
import com.example.ui.components.topographicBackdrop
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CopperPrimary
import com.example.ui.theme.CopperPrimaryBright
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldValid
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CandidateCardSheet(
    candidate: ScreeningCandidate,
    existingReports: List<FieldReportItem>,
    onDismiss: () -> Unit,
    onSaveReview: (decision: ReviewDecision, reason: String) -> Unit,
    onSaveFieldReport: (findingType: String, observation: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedDecision by remember(candidate.key) { mutableStateOf(candidate.reviewDecision) }
    var reasonText by remember(candidate.key) { mutableStateOf(candidate.reviewReason) }
    var showReportForm by remember(candidate.key) { mutableStateOf(false) }
    var findingType by remember(candidate.key) { mutableStateOf("آثار سطحی مشهود") }
    var observationText by remember(candidate.key) { mutableStateOf("") }

    val gradeColor = when (candidate.grade) {
        EvidenceGrade.STRONG -> EmeraldValid
        EvidenceGrade.MEDIUM -> AmberCaution
        EvidenceGrade.WEAK -> CoralAlert
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                    Text(
                        text = "کارت شواهد کاندید #${candidate.numericId}",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = candidate.hypothesis.labelFa,
                        style = MaterialTheme.typography.titleSmall,
                        color = CopperPrimaryBright
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BadgePill("درجه: ${candidate.grade.labelFa}", gradeColor)
                        BadgePill(
                            if (candidate.isStable) "پایدار" else "ناپایدار",
                            if (candidate.isStable) CyanSecondary else AmberCaution
                        )
                        if (candidate.chainLength >= 3) {
                            BadgePill("زنجیره ${candidate.chainLength} گره", CopperPrimaryBright)
                        }
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "بستن")
                }
            }

            // Metrics strip
            Surface(
                color = SlateSurfaceHigh,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .topographicBackdrop(
                            lineColor = CyanSecondary.copy(alpha = 0.05f),
                            glowColor = gradeColor.copy(alpha = 0.08f)
                        )
                        .glassSheen(accentGlow = gradeColor.copy(alpha = 0.10f))
                        .reticleCorners(color = CyanSecondary.copy(alpha = 0.42f), cornerLength = 9.dp)
                        .padding(12.dp)
                ) {
                    LtrMonoText(
                        text = String.format(Locale.US, "LAT %.6f  ·  LON %.6f", candidate.lat, candidate.lon),
                        color = CyanSecondary
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        MiniMetric("LRM", String.format(Locale.US, "%+.2f%s", candidate.primaryDeviation, candidate.unit), Modifier.weight(1f))
                        MiniMetric("گودی بسته", String.format(Locale.US, "%.2fm", candidate.sinkDepthMeters), Modifier.weight(1f))
                        MiniMetric("SVF", String.format(Locale.US, "%.2f", candidate.svfValue), Modifier.weight(0.85f))
                        MiniMetric("شیب", String.format(Locale.US, "%.1f°", candidate.slopeDeg), Modifier.weight(0.8f))
                    }
                }
            }

            // Statistical Confidence & Convergence Index (MAD Z-score + optional PCA R²)
            ConfidenceScoreGauge(
                score = candidate.confidenceScore,
                robustZScore = candidate.robustZScore,
                linearityR2 = candidate.linearityR2,
                isStable = candidate.isStable
            )

            // Conceptual tug-of-war balance bar between supporting vs contradicting/alternative evidence
            EvidenceBalanceBar(
                supportingCount = candidate.supportingEvidence.size,
                contradictingCount = candidate.contradictingEvidence.size,
                alternativeCount = candidate.alternativeExplanations.size
            )

            // Supporting evidence
            EvidenceSection(
                title = "شواهد موافق",
                icon = Icons.Rounded.CheckCircle,
                color = EmeraldValid,
                items = candidate.supportingEvidence
            )

            // Contradicting evidence
            if (candidate.contradictingEvidence.isNotEmpty()) {
                EvidenceSection(
                    title = "شواهد مخالف و محدودیت‌ها",
                    icon = Icons.Rounded.WarningAmber,
                    color = AmberCaution,
                    items = candidate.contradictingEvidence
                )
            }

            // Alternative explanations from OpenStreetMap
            EvidenceSection(
                title = "توضیح‌های جایگزین (OpenStreetMap)",
                icon = Icons.Rounded.ReportProblem,
                color = CyanSecondary,
                items = if (candidate.alternativeExplanations.isNotEmpty()) {
                    candidate.alternativeExplanations
                } else {
                    listOf("در شعاع متناسب با نوع عارضه، اثر مدرن ثبت‌شده در OSM یافت نشد (تایید میدانی همچنان لازم است).")
                }
            )

            // Explicit Error Sources Breakdown
            if (candidate.errorSources.isNotEmpty()) {
                EvidenceSection(
                    title = "منابع خطا و عدم قطعیت این نقطه",
                    icon = Icons.Rounded.Info,
                    color = CoralAlert,
                    items = candidate.errorSources
                )
            }

            // Uncertainty boundary
            Surface(
                color = AmberCaution.copy(alpha = 0.08f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.5.dp, AmberCaution.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(10.dp)
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = AmberCaution, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(candidate.uncertaintyNote, style = MaterialTheme.typography.bodySmall)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Expert Review Section
            Text("بازبینی کارشناس", style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                listOf(
                    ReviewDecision.FOR_VISIT,
                    ReviewDecision.NEEDS_DATA,
                    ReviewDecision.REJECTED
                ).forEach { dec ->
                    FilterChip(
                        selected = selectedDecision == dec,
                        onClick = { selectedDecision = dec },
                        label = { Text(dec.labelFa) },
                        modifier = Modifier.testTag("review_decision_${dec.name.lowercase()}")
                    )
                }
            }
            OutlinedTextField(
                value = reasonText,
                onValueChange = { reasonText = it },
                label = { Text("دلیل تصمیم بازبینی") },
                placeholder = { Text("مثلاً: الگوی خطی مشخص، نیازمند بررسی ERT") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("review_reason_input")
            )
            Button(
                onClick = {
                    onSaveReview(selectedDecision, reasonText)
                },
                colors = ButtonDefaults.buttonColors(containerColor = CopperPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("save_review_button")
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("ثبت نظر کارشناس (ذخیره آفلاین)")
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Offline Field Report Section
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "گزارش‌های میدانی این نقطه (${existingReports.size})",
                    style = MaterialTheme.typography.titleSmall
                )
                OutlinedButton(
                    onClick = { showReportForm = !showReportForm },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("toggle_field_report_form")
                ) {
                    Icon(Icons.Rounded.AddTask, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("ثبت گزارش")
                }
            }

            if (showReportForm) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf("آثار سطحی مشهود", "سفال/بقایای سازه", "ریزش یا چاله", "بدون اثر / خطای کاذب").forEach { opt ->
                        FilterChip(
                            selected = findingType == opt,
                            onClick = { findingType = opt },
                            label = { Text(opt) }
                        )
                    }
                }
                OutlinedTextField(
                    value = observationText,
                    onValueChange = { observationText = it },
                    label = { Text("مشاهدات میدانی (آفلاین)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (observationText.isNotBlank()) {
                            onSaveFieldReport(findingType, observationText)
                            observationText = ""
                            showReportForm = false
                        }
                    },
                    enabled = observationText.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanSecondary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("ذخیره گزارش میدانی با شناسه یکتا", color = Color(0xFF021622))
                }
            }

            existingReports.forEach { rep ->
                Surface(
                    color = SlateSurfaceHigh,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(10.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(rep.findingTypeFa, style = MaterialTheme.typography.labelLarge, color = EmeraldValid)
                            Text(
                                text = if (rep.syncedToServer) "همگام‌شده" else "ذخیره آفلاین",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (rep.syncedToServer) CyanSecondary else AmberCaution
                            )
                        }
                        Text(rep.observationFa, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun BadgePill(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.5.dp, color.copy(alpha = 0.4f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun MiniMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = SlateSurface.copy(alpha = 0.85f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            LtrMonoText(value, color = CopperPrimaryBright)
        }
    }
}

@Composable
private fun EvidenceSection(
    title: String,
    icon: ImageVector,
    color: Color,
    items: List<String>
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = color)
        }
        items.forEach { line ->
            Text(
                text = "• $line",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
