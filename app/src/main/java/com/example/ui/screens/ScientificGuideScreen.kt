package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.ScientificMethodInfo
import com.example.domain.ScientificCatalog
import com.example.ui.components.LtrMonoText
import com.example.ui.components.glassSheen
import com.example.ui.components.reticleCorners
import com.example.ui.components.topographicBackdrop
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.CopperPrimaryBright
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldValid
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh

private data class MetalSignatureRow(
    val method: String,
    val ferrous: String,
    val nonFerrous: String,
    val aluminum: String,
    val lead: String,
    val largeObj: String,
    val smallObj: String
)

private val metalSignatureMatrix = listOf(
    MetalSignatureRow("مغناطیس‌سنجی هوایی", "عالی", "ضعیف", "ضعیف", "متوسط", "عالی", "ناممکن"),
    MetalSignatureRow("الکترومغناطیسی هوایی (AEM)", "عالی", "عالی", "خوب", "خوب", "عالی", "ضعیف"),
    MetalSignatureRow("SAR (باند L/P)", "متوسط", "متوسط", "متوسط", "متوسط", "خوب", "ناممکن"),
    MetalSignatureRow("گرمایی شبانه (TIR)", "ضعیف", "ضعیف", "ضعیف", "متوسط", "متوسط", "ناممکن"),
    MetalSignatureRow("چندطیفی (Sentinel-2)", "ناممکن", "ناممکن", "ناممکن", "ناممکن", "ضعیف", "ناممکن"),
    MetalSignatureRow("فرطیفی (PRISMA)", "ناممکن", "ضعیف", "ناممکن", "ضعیف", "متوسط", "ناممکن"),
    MetalSignatureRow("InSAR (نشست)", "ضعیف", "ضعیف", "ضعیف", "متوسط", "خوب", "ناممکن"),
    MetalSignatureRow("LiDAR / DEM (ریزتوپوگرافی)", "ناممکن", "ناممکن", "ناممکن", "ناممکن", "متوسط", "ناممکن"),
    MetalSignatureRow("GPR زمینی (تایید میدانی)", "عالی", "عالی", "عالی", "عالی", "خوب", "خوب")
)

@Composable
fun ScientificGuideScreen(modifier: Modifier = Modifier) {
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateSurfaceHigh),
                border = BorderStroke(1.dp, CyanSecondary.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .topographicBackdrop(
                            lineColor = CyanSecondary.copy(alpha = 0.06f),
                            glowColor = CopperPrimaryBright.copy(alpha = 0.09f)
                        )
                        .glassSheen(accentGlow = CyanSecondary.copy(alpha = 0.08f))
                        .reticleCorners(color = CopperPrimaryBright.copy(alpha = 0.42f), cornerLength = 11.dp)
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Science,
                            contentDescription = null,
                            tint = CopperPrimaryBright,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "طیف نشانه: فلزات چه پاسخی به هر روش می‌دهند؟",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = "بر اساس جدول مرجع سنجش‌ازدور، هیچ روش ماهواره‌ای رایگان نمی‌تواند اشیای کوچک (سکه/جواهر) را کشف کند؛ تنها ترکیب روش‌های میدانی مانند GPR و ERT معتبر است.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Scrollable Persian Metal Signature Matrix (inspired directly by user's attached table)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            // Header
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .background(Color(0xFF152942), RoundedCornerShape(8.dp))
                                    .padding(vertical = 8.dp, horizontal = 6.dp)
                            ) {
                                MatrixHeaderCell("روش سنجش", 168)
                                MatrixHeaderCell("آهن/فولاد", 88)
                                MatrixHeaderCell("مس/برنز/طلا", 92)
                                MatrixHeaderCell("آلومینیوم", 82)
                                MatrixHeaderCell("سرب", 78)
                                MatrixHeaderCell("اشیای بزرگ", 88)
                                MatrixHeaderCell("اشیای کوچک", 86)
                            }
                            metalSignatureMatrix.forEach { row ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 3.dp, horizontal = 6.dp)
                                ) {
                                    Text(
                                        text = row.method,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.width(168.dp)
                                    )
                                    MatrixBadgeCell(row.ferrous, 88)
                                    MatrixBadgeCell(row.nonFerrous, 92)
                                    MatrixBadgeCell(row.aluminum, 82)
                                    MatrixBadgeCell(row.lead, 78)
                                    MatrixBadgeCell(row.largeObj, 88)
                                    MatrixBadgeCell(row.smallObj, 86)
                                }
                            }
                        }
                    }
                    Text(
                        text = "برای مشاهده همه ستون‌ها، جدول را به چپ و راست بکشید.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(ScientificCatalog.methods) { method ->
            MethodComparisonCard(method = method)
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                border = BorderStroke(0.8.dp, CyanSecondary.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = CyanSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "فرمت ورود فایل میدانی (CSV / XYZ / KML)",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Surface(
                        color = AmberContainer.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            LtrMonoText("2D Grid:  lon, lat, value", color = CopperPrimaryBright)
                            LtrMonoText("          51.404, 33.968, 420.5", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LtrMonoText("3D Depth: x, y, depth, value", color = CyanSecondary)
                            LtrMonoText("          12.0, 8.5, 4.0, 1850.0", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatrixHeaderCell(text: String, widthDp: Int) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = CopperPrimaryBright,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(widthDp.dp)
    )
}

@Composable
private fun MatrixBadgeCell(level: String, widthDp: Int) {
    val tint = when (level) {
        "عالی" -> EmeraldValid
        "خوب" -> CyanSecondary
        "متوسط" -> AmberCaution
        "ضعیف" -> CoralAlert
        else -> Color(0xFF7C8B9E)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .width(widthDp.dp)
            .padding(horizontal = 3.dp)
    ) {
        Surface(
            color = tint.copy(alpha = 0.16f),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(0.5.dp, tint.copy(alpha = 0.4f))
        ) {
            Text(
                text = level,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = tint,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun MethodComparisonCard(method: ScientificMethodInfo) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Text(
                text = method.titleFa,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${method.categoryFa} · ${method.validityLevel}",
                style = MaterialTheme.typography.labelSmall,
                color = CopperPrimaryBright
            )
            Text(
                text = method.summaryFa,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "محدودیت: ${method.limitationFa}",
                style = MaterialTheme.typography.bodySmall,
                color = AmberCaution
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                ValidityPill("حفره زیرسطحی", method.isValidForSubsurfaceVoid, Modifier.weight(1f))
                ValidityPill("فلز مدفون", method.isValidForMetal, Modifier.weight(1f))
                ValidityPill("پشتیبانی اپ", method.isSupportedInApp, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ValidityPill(label: String, ok: Boolean, modifier: Modifier = Modifier) {
    val tint = if (ok) EmeraldValid else CoralAlert
    Surface(
        color = tint.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(0.5.dp, tint.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)
        ) {
            Icon(
                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                contentDescription = if (ok) "بله" else "خیر",
                tint = tint,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint
            )
        }
    }
}
