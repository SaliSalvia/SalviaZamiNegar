package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AnomalyKind
import com.example.data.model.ProcessedAnalysis
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CopperPrimary
import com.example.ui.theme.CopperPrimaryBright
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldValid
import com.example.ui.theme.SlateSurface
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun AnalysisEvidenceCharts(
    analysis: ProcessedAnalysis,
    crossValidationRmse: Double?,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        RadarMetricsCard(analysis = analysis, crossValidationRmse = crossValidationRmse)
        ElevationHistogramCard(analysis = analysis)
        if (analysis.anomalies.isNotEmpty()) {
            AnomalyBarCard(analysis = analysis)
        }
    }
}

@Composable
private fun RadarMetricsCard(analysis: ProcessedAnalysis, crossValidationRmse: Double?) {
    val metrics = remember(analysis, crossValidationRmse) {
        val maxMound = analysis.anomalies.filter { it.kind == AnomalyKind.MOUND }.maxOfOrNull { abs(it.deviation) } ?: 0f
        val maxDep = analysis.anomalies.filter { it.kind == AnomalyKind.DEPRESSION }.maxOfOrNull { abs(it.deviation) } ?: 0f
        val maxSlope = analysis.slopeGrid.maxValue
        val tpiSpan = (analysis.tpiGrid.maxValue - analysis.tpiGrid.minValue).coerceAtLeast(0.1f)
        val isMeters = analysis.rawGrid.unit == "m"
        val devScale = if (isMeters) 8f else (analysis.stdDev * 4f).coerceAtLeast(1f)
        val reliefScale = if (isMeters) 30f else (analysis.stdDev * 6f).coerceAtLeast(1f)
        val tpiScale = if (isMeters) 12f else (analysis.stdDev * 4f).coerceAtLeast(1f)
        val reliefNorm = (analysis.reliefMeters / reliefScale).coerceIn(0f, 1f)
        val qualityNorm: Float? = when {
            crossValidationRmse == null -> null
            crossValidationRmse < 2.0 -> 0.96f
            crossValidationRmse < 5.0 -> 0.80f
            crossValidationRmse < 10.0 -> 0.60f
            else -> 0.35f
        }
        listOf(
            Triple("برآمدگی LRM", (maxMound / devScale).coerceIn(0f, 1f), CoralAlert),
            Triple("فرونشست LRM", (maxDep / devScale).coerceIn(0f, 1f), CyanSecondary),
            Triple("شدت شیب", (maxSlope / 35f).coerceIn(0f, 1f), CopperPrimaryBright),
            Triple("پراکندگی TPI", (tpiSpan / tpiScale).coerceIn(0f, 1f), AmberCaution),
            Triple("اختلاف دامنه", reliefNorm, CopperPrimary),
            Triple("کیفیت تطبیق", qualityNorm, EmeraldValid)
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .glassSheen(accentGlow = CyanSecondary.copy(alpha = 0.08f))
                .reticleCorners(color = CyanSecondary.copy(alpha = 0.35f), cornerLength = 8.dp)
                .padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("پروفایل عنکبوتی شاخص‌های واقعی", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                Text(
                    text = if (crossValidationRmse != null) "تطبیق‌شده" else "بدون RMSE",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (crossValidationRmse != null) EmeraldValid else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Canvas(
                    modifier = Modifier
                        .size(162.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFF0E1D2F), Color(0xFF060C14))
                            )
                        )
                ) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val rMax = min(size.width, size.height) * 0.40f
                    val n = metrics.size

                    listOf(0.25f, 0.5f, 0.75f, 1.0f).forEachIndexed { rIdx, ring ->
                        val p = Path()
                        for (i in 0 until n) {
                            val angle = -PI / 2.0 + i * (2 * PI / n)
                            val x = cx + cos(angle).toFloat() * rMax * ring
                            val y = cy + sin(angle).toFloat() * rMax * ring
                            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                        }
                        p.close()
                        drawPath(
                            p,
                            color = Color.White.copy(alpha = if (rIdx == 3) 0.22f else 0.11f),
                            style = Stroke(if (rIdx == 3) 1.3f else 0.9f)
                        )
                    }

                    for (i in 0 until n) {
                        val angle = -PI / 2.0 + i * (2 * PI / n)
                        drawLine(
                            color = Color.White.copy(alpha = 0.11f),
                            start = Offset(cx, cy),
                            end = Offset(cx + cos(angle).toFloat() * rMax, cy + sin(angle).toFloat() * rMax),
                            strokeWidth = 1f
                        )
                    }

                    val dataPath = Path()
                    metrics.forEachIndexed { i, (_, score, _) ->
                        val drawScore = score ?: 0f
                        val angle = -PI / 2.0 + i * (2 * PI / n)
                        val x = cx + cos(angle).toFloat() * rMax * drawScore
                        val y = cy + sin(angle).toFloat() * rMax * drawScore
                        if (i == 0) dataPath.moveTo(x, y) else dataPath.lineTo(x, y)
                    }
                    dataPath.close()
                    drawPath(
                        dataPath,
                        brush = Brush.radialGradient(
                            colors = listOf(CopperPrimary.copy(alpha = 0.36f), CyanSecondary.copy(alpha = 0.20f)),
                            center = Offset(cx, cy),
                            radius = rMax
                        )
                    )
                    drawPath(dataPath, color = CyanSecondary, style = Stroke(2.4f))

                    metrics.forEachIndexed { i, (_, score, dotColor) ->
                        if (score == null) return@forEachIndexed
                        val angle = -PI / 2.0 + i * (2 * PI / n)
                        val x = cx + cos(angle).toFloat() * rMax * score
                        val y = cy + sin(angle).toFloat() * rMax * score
                        drawCircle(color = dotColor.copy(alpha = 0.32f), radius = 8f, center = Offset(x, y))
                        drawCircle(color = dotColor, radius = 4f, center = Offset(x, y))
                        drawCircle(color = Color.White, radius = 1.4f, center = Offset(x, y))
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    metrics.forEach { (label, score, col) ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                LtrMonoText(
                                    text = if (score != null) "${(score * 100).toInt()}%" else "—",
                                    color = if (score != null) col else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                            ) {
                                if (score != null && score > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(score)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(col)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ElevationHistogramCard(analysis: ProcessedAnalysis) {
    val stats = remember(analysis.rawGrid) {
        val binCount = 16
        val counts = IntArray(binCount)
        val minV = analysis.rawGrid.minValue
        val span = (analysis.rawGrid.maxValue - minV).coerceAtLeast(1e-4f)
        for (v in analysis.rawGrid.values) {
            if (!v.isFinite()) continue
            val idx = (((v - minV) / span) * (binCount - 1)).toInt().coerceIn(0, binCount - 1)
            counts[idx]++
        }
        val sorted = analysis.rawGrid.values.filter { it.isFinite() }.sorted()
        val p10 = if (sorted.isNotEmpty()) sorted[(sorted.size * 0.10).toInt().coerceIn(0, sorted.lastIndex)] else minV
        val p50 = if (sorted.isNotEmpty()) sorted[(sorted.size * 0.50).toInt().coerceIn(0, sorted.lastIndex)] else minV
        val p90 = if (sorted.isNotEmpty()) sorted[(sorted.size * 0.90).toInt().coerceIn(0, sorted.lastIndex)] else minV
        Triple(counts, Triple(p10, p50, p90), span)
    }
    val bins = stats.first
    val (p10, p50, p90) = stats.second
    val span = stats.third
    val maxCount = (bins.maxOrNull() ?: 1).coerceAtLeast(1)
    val meanFrac = ((analysis.meanValue - analysis.rawGrid.minValue) / span).coerceIn(0f, 1f)

    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("توزیع آماری ارتفاع / مقدار", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                LtrMonoText(
                    String.format(
                        Locale.US,
                        "σ=%.2f · MAD=%.2f %s",
                        analysis.stdDev,
                        analysis.lrmMadSigma,
                        analysis.rawGrid.unit
                    ),
                    color = CyanSecondary
                )
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF060C14))
                    .microGridBackdrop(stepDp = 18.dp)
                    .reticleCorners(color = CyanSecondary.copy(alpha = 0.42f), cornerLength = 7.dp)
            ) {
                val padX = 12f
                val padY = 12f
                val w = size.width - padX * 2
                val h = size.height - padY * 2
                val barGap = 4f
                val barW = (w - barGap * (bins.size - 1)) / bins.size

                // Subtle horizontal guide lines
                listOf(0.25f, 0.5f, 0.75f).forEach { f ->
                    drawLine(
                        color = Color.White.copy(alpha = 0.06f),
                        start = Offset(padX, padY + h * f),
                        end = Offset(padX + w, padY + h * f),
                        strokeWidth = 1f
                    )
                }

                val curvePoints = ArrayList<Offset>(bins.size)
                bins.forEachIndexed { i, count ->
                    val frac = count.toFloat() / maxCount
                    val x = padX + i * (barW + barGap)
                    val cx = x + barW / 2f
                    val cy = padY + h - h * frac
                    curvePoints.add(Offset(cx, cy))
                    if (count <= 0) return@forEachIndexed
                    val barH = (h * frac).coerceAtLeast(2f)
                    val t = i.toFloat() / (bins.size - 1).coerceAtLeast(1)
                    val col = lerp(CyanSecondary, CopperPrimary, t)
                    drawRoundRect(
                        color = col.copy(alpha = 0.62f),
                        topLeft = Offset(x, padY + h - barH),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }

                // Smooth density envelope line
                if (curvePoints.size >= 2) {
                    val path = Path().apply { moveTo(curvePoints.first().x, curvePoints.first().y) }
                    for (i in 0 until curvePoints.size - 1) {
                        val p0 = curvePoints[i]
                        val p1 = curvePoints[i + 1]
                        val midX = (p0.x + p1.x) / 2f
                        path.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                    }
                    drawPath(path, color = Color.White.copy(alpha = 0.72f), style = Stroke(1.8f, cap = StrokeCap.Round))
                }

                // Dashed vertical mean marker line
                val meanX = padX + meanFrac * w
                drawLine(
                    color = CopperPrimaryBright,
                    start = Offset(meanX, padY - 2f),
                    end = Offset(meanX, padY + h + 2f),
                    strokeWidth = 2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
                )
            }
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                LtrMonoText(String.format(Locale.US, "P10 %.1f", p10), color = CyanSecondary)
                LtrMonoText(String.format(Locale.US, "μ %.1f · P50 %.1f", analysis.meanValue, p50), color = CopperPrimaryBright)
                LtrMonoText(String.format(Locale.US, "P90 %.1f", p90), color = CopperPrimary)
            }
        }
    }
}

@Composable
private fun AnomalyBarCard(analysis: ProcessedAnalysis) {
    val top = analysis.anomalies.take(7)
    val maxAbs = top.maxOf { abs(it.deviation) }.coerceAtLeast(0.1f)
    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .glassSheen(secondaryGlow = CopperPrimary.copy(alpha = 0.06f))
                .reticleCorners(color = CopperPrimaryBright.copy(alpha = 0.35f), cornerLength = 8.dp)
                .padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("نمودار واگرای ناهنجاری‌های LRM", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniColorKey("فرونشست (−)", CyanSecondary)
                    MiniColorKey("برآمدگی (+)", CoralAlert)
                }
            }
            top.forEach { a ->
                val isMound = a.kind == AnomalyKind.MOUND
                val tint = if (isMound) CoralAlert else CyanSecondary
                val frac = (abs(a.deviation) / maxAbs).coerceIn(0.06f, 1f)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.width(34.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (a.isStable) tint else Color.White.copy(alpha = 0.65f))
                        )
                        Text("#${a.id}", style = MaterialTheme.typography.labelSmall)
                    }
                    // Diverging zero-centered bar track
                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF060C14))
                    ) {
                        val mid = size.width / 2f
                        drawLine(
                            color = Color.White.copy(alpha = 0.25f),
                            start = Offset(mid, 0f),
                            end = Offset(mid, size.height),
                            strokeWidth = 1.5f
                        )
                        val barW = (size.width / 2f - 4f) * frac
                        if (isMound) {
                            drawRoundRect(
                                brush = Brush.horizontalGradient(listOf(tint.copy(alpha = 0.65f), tint)),
                                topLeft = Offset(mid + 2f, 2f),
                                size = Size(barW, size.height - 4f),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                        } else {
                            drawRoundRect(
                                brush = Brush.horizontalGradient(listOf(tint, tint.copy(alpha = 0.65f))),
                                topLeft = Offset(mid - 2f - barW, 2f),
                                size = Size(barW, size.height - 4f),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                        }
                    }
                    LtrMonoText(
                        String.format(Locale.US, "%+.2f%s", a.deviation, analysis.rawGrid.unit),
                        color = tint,
                        modifier = Modifier.width(64.dp)
                    )
                }
            }
            Text(
                text = "نقطه سفید کنار شماره = ناپایدار در تغییر شعاع فیلتر.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MiniColorKey(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
