package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.EvidenceGrade
import com.example.data.model.LayerCoverageItem
import com.example.data.model.LayerCoverageStatus
import com.example.data.model.QanatChain
import com.example.data.model.ScreeningCandidate
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CopperPrimary
import com.example.ui.theme.CopperPrimaryBright
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldValid
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Procedural topographic contour line decoration for hero banners and card backdrops.
 * Razor-sharp vector lines with zero APK image bloat.
 */
fun Modifier.topographicBackdrop(
    lineColor: Color = CyanSecondary.copy(alpha = 0.08f),
    glowColor: Color = CopperPrimary.copy(alpha = 0.14f)
): Modifier = this.drawBehind {
    val w = size.width
    val h = size.height
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(glowColor, Color.Transparent),
            center = Offset(w * 0.12f, h * 0.25f),
            radius = maxOf(w, h) * 0.72f
        ),
        radius = maxOf(w, h) * 0.72f,
        center = Offset(w * 0.12f, h * 0.25f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(CyanSecondary.copy(alpha = 0.09f), Color.Transparent),
            center = Offset(w * 0.88f, h * 0.85f),
            radius = maxOf(w, h) * 0.58f
        ),
        radius = maxOf(w, h) * 0.58f,
        center = Offset(w * 0.88f, h * 0.85f)
    )

    // Concentric organic elevation rings
    val center1 = Offset(w * 0.06f, h * 0.18f)
    val rings = 6
    for (ring in 1..rings) {
        val baseR = (minOf(w, h) * 0.20f) * ring
        val p = Path()
        val steps = 48
        for (i in 0..steps) {
            val ang = (i.toFloat() / steps) * (2f * PI.toFloat())
            val wobble = 1f + 0.12f * sin(ang * 3f + ring * 0.7f) + 0.06f * cos(ang * 5f - ring * 0.4f)
            val rx = center1.x + cos(ang) * baseR * wobble * 1.45f
            val ry = center1.y + sin(ang) * baseR * wobble * 0.9f
            if (i == 0) p.moveTo(rx, ry) else p.lineTo(rx, ry)
        }
        p.close()
        drawPath(p, color = lineColor, style = Stroke(width = if (ring % 2 == 0) 1.3f else 0.8f))
    }
}

/**
 * Precision research/tactical corner bracket ticks drawn sharply over the four corners.
 */
fun Modifier.reticleCorners(
    color: Color = CyanSecondary.copy(alpha = 0.55f),
    cornerLength: Dp = 10.dp,
    strokeWidth: Dp = 1.4.dp,
    inset: Dp = 2.dp
): Modifier = this.drawWithContent {
    drawContent()
    val len = cornerLength.toPx()
    val sw = strokeWidth.toPx()
    val pad = inset.toPx()
    val r = size.width - pad
    val b = size.height - pad
    // Top-left
    drawLine(color, Offset(pad, pad + len), Offset(pad, pad), strokeWidth = sw)
    drawLine(color, Offset(pad, pad), Offset(pad + len, pad), strokeWidth = sw)
    // Top-right
    drawLine(color, Offset(r - len, pad), Offset(r, pad), strokeWidth = sw)
    drawLine(color, Offset(r, pad), Offset(r, pad + len), strokeWidth = sw)
    // Bottom-left
    drawLine(color, Offset(pad, b - len), Offset(pad, b), strokeWidth = sw)
    drawLine(color, Offset(pad, b), Offset(pad + len, b), strokeWidth = sw)
    // Bottom-right
    drawLine(color, Offset(r - len, b), Offset(r, b), strokeWidth = sw)
    drawLine(color, Offset(r, b), Offset(r, b - len), strokeWidth = sw)
}

/**
 * Ultra-subtle precision micro-grid backdrop for telemetry surfaces and data viewports.
 */
fun Modifier.microGridBackdrop(
    lineColor: Color = Color.White.copy(alpha = 0.032f),
    stepDp: Dp = 22.dp
): Modifier = this.drawBehind {
    val step = stepDp.toPx().coerceAtLeast(8f)
    var x = step
    while (x < size.width) {
        drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.8f)
        x += step
    }
    var y = step
    while (y < size.height) {
        drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.8f)
        y += step
    }
}

/**
 * Layered dark glassmorphic sheen with subtle top-edge light catch and ambient corner glow.
 */
fun Modifier.glassSheen(
    accentGlow: Color = CyanSecondary.copy(alpha = 0.09f),
    secondaryGlow: Color = CopperPrimary.copy(alpha = 0.06f)
): Modifier = this.drawBehind {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = 0.055f), Color.Transparent),
            startY = 0f,
            endY = h * 0.42f
        )
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accentGlow, Color.Transparent),
            center = Offset(w * 0.92f, h * 0.08f),
            radius = maxOf(w, h) * 0.52f
        ),
        radius = maxOf(w, h) * 0.52f,
        center = Offset(w * 0.92f, h * 0.08f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(secondaryGlow, Color.Transparent),
            center = Offset(w * 0.08f, h * 0.92f),
            radius = maxOf(w, h) * 0.48f
        ),
        radius = maxOf(w, h) * 0.48f,
        center = Offset(w * 0.08f, h * 0.92f)
    )
}

/**
 * Animated statistical confidence / convergence index bar with robust Z-score & optional R² telemetry.
 * Explicitly communicates multi-layer convergence rather than a false discovery probability.
 */
@Composable
fun ConfidenceScoreGauge(
    score: Int,
    robustZScore: Float,
    linearityR2: Float? = null,
    isStable: Boolean = true,
    modifier: Modifier = Modifier
) {
    val clamped = score.coerceIn(0, 100)
    val animatedFrac by animateFloatAsState(
        targetValue = clamped / 100f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "confidence_bar"
    )
    val accent = when {
        !isStable -> AmberCaution
        clamped >= 70 -> EmeraldValid
        clamped >= 45 -> AmberCaution
        else -> CoralAlert
    }

    Surface(
        color = Color(0xFF07111D).copy(alpha = 0.85f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.7.dp, accent.copy(alpha = 0.42f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .reticleCorners(color = accent.copy(alpha = 0.45f), cornerLength = 7.dp, strokeWidth = 1.2.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "شاخص اعتماد و هم‌گرایی آماری",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                LtrMonoText(
                    text = "$clamped / 100",
                    color = accent
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.08f))
            ) {
                if (animatedFrac > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedFrac.coerceIn(0.03f, 1f))
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Brush.horizontalGradient(listOf(CyanSecondary.copy(alpha = 0.78f), accent)))
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                LtrMonoText(
                    text = String.format(Locale.US, "Z = %+.1fσ (MAD)", robustZScore),
                    color = CyanSecondary
                )
                if (linearityR2 != null) {
                    LtrMonoText(
                        text = String.format(Locale.US, "PCA R² = %.3f", linearityR2),
                        color = CopperPrimaryBright
                    )
                } else {
                    Text(
                        text = if (isStable) "پایدار در ۲ مقیاس" else "سقف محدود (ناپایدار)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isStable) EmeraldValid else AmberCaution
                    )
                }
            }
        }
    }
}

/**
 * Conceptual executive screening summary showing:
 * - Candidate grade donut gauge (قوی / متوسط / ضعیف)
 * - Layer completeness segmented bar
 * - Dominant qanat chain compass rose (when present)
 */
@Composable
fun ConceptualScreeningSummaryCard(
    candidates: List<ScreeningCandidate>,
    coverage: List<LayerCoverageItem>,
    qanatChains: List<QanatChain>,
    reliefMeters: Float,
    unit: String,
    maxSlopeDeg: Float,
    modifier: Modifier = Modifier
) {
    val strong = candidates.count { it.grade == EvidenceGrade.STRONG }
    val medium = candidates.count { it.grade == EvidenceGrade.MEDIUM }
    val weak = candidates.count { it.grade == EvidenceGrade.WEAK }
    val stableCount = candidates.count { it.isStable }
    val total = candidates.size

    val avail = coverage.count { it.status == LayerCoverageStatus.AVAILABLE }
    val lowQ = coverage.count { it.status == LayerCoverageStatus.LOW_QUALITY }
    val missing = (coverage.size - avail - lowQ).coerceAtLeast(0)

    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(0.8.dp, CyanSecondary.copy(alpha = 0.30f)),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .topographicBackdrop(
                    lineColor = CyanSecondary.copy(alpha = 0.055f),
                    glowColor = CopperPrimary.copy(alpha = 0.08f)
                )
                .glassSheen(accentGlow = CyanSecondary.copy(alpha = 0.09f), secondaryGlow = CopperPrimary.copy(alpha = 0.07f))
                .reticleCorners(color = CyanSecondary.copy(alpha = 0.45f), cornerLength = 10.dp)
                .padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "تصویر کلی و مفهومی غربالگری",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
                Surface(
                    color = SlateSurfaceHigh,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline)
                ) {
                    LtrMonoText(
                        text = String.format(Locale.US, "Δ%.1f%s · %.0f°", reliefMeters, unit, maxSlopeDeg),
                        color = CopperPrimaryBright,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // Candidate Grade Donut Gauge
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(92.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokeW = 13.dp.toPx()
                        val inset = strokeW / 2f
                        val arcSize = Size(size.width - strokeW, size.height - strokeW)
                        val tl = Offset(inset, inset)
                        if (total == 0) {
                            drawArc(
                                color = Color.White.copy(alpha = 0.10f),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = tl,
                                size = arcSize,
                                style = Stroke(strokeW, cap = StrokeCap.Round)
                            )
                        } else {
                            var start = -90f
                            val segments = listOf(
                                strong to EmeraldValid,
                                medium to AmberCaution,
                                weak to CoralAlert
                            )
                            val activeCount = segments.count { it.first > 0 }
                            val gap = if (activeCount > 1) 4f else 0f
                            for ((cnt, col) in segments) {
                                if (cnt <= 0) continue
                                val sweep = (cnt.toFloat() / total) * 360f - gap
                                drawArc(
                                    color = col,
                                    startAngle = start,
                                    sweepAngle = sweep.coerceAtLeast(3f),
                                    useCenter = false,
                                    topLeft = tl,
                                    size = arcSize,
                                    style = Stroke(strokeW, cap = StrokeCap.Butt)
                                )
                                start += sweep + gap
                            }
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = total.toString(),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "کاندید",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Breakdown bars
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    GradeLegendRow("شواهد قوی", strong, total, EmeraldValid)
                    GradeLegendRow("شواهد متوسط", medium, total, AmberCaution)
                    GradeLegendRow("شواهد ضعیف", weak, total, CoralAlert)
                    if (total > 0) {
                        Text(
                            text = "پایداری در تغییر شعاع فیلتر: $stableCount از $total کاندید",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanSecondary
                        )
                    }
                }

                // Dominant Qanat Azimuth Compass Rose (only when linear alignment exists)
                if (qanatChains.isNotEmpty()) {
                    val primary = qanatChains.first()
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        QanatAzimuthCompass(
                            azimuthDeg = primary.azimuthDeg,
                            size = 62.dp
                        )
                        LtrMonoText(
                            text = String.format(Locale.US, "%.0f° · %.0fm", primary.azimuthDeg, primary.meanSpacingMeters),
                            color = CopperPrimaryBright
                        )
                        Text(
                            text = "راستای قنات",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Segmented Coverage Completeness Bar
            if (coverage.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "تکمیل لایه‌های شواهد",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "$avail موجود · $lowQ کیفیت پایین · $missing بدون داده",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    CoverageSegmentedBar(avail = avail, lowQ = lowQ, missing = missing)
                }
            }
        }
    }
}

@Composable
fun CoverageSegmentedBar(
    avail: Int,
    lowQ: Int,
    missing: Int,
    height: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    val total = (avail + lowQ + missing).coerceAtLeast(1)
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(4.dp))
    ) {
        if (avail > 0) {
            Box(
                modifier = Modifier
                    .weight(avail.toFloat() / total)
                    .height(height)
                    .clip(RoundedCornerShape(4.dp))
                    .background(EmeraldValid)
            )
        }
        if (lowQ > 0) {
            Box(
                modifier = Modifier
                    .weight(lowQ.toFloat() / total)
                    .height(height)
                    .clip(RoundedCornerShape(4.dp))
                    .background(AmberCaution)
            )
        }
        if (missing > 0) {
            Box(
                modifier = Modifier
                    .weight(missing.toFloat() / total)
                    .height(height)
                    .clip(RoundedCornerShape(4.dp))
                    .background(CyanSecondary.copy(alpha = 0.28f))
            )
        }
    }
}

@Composable
private fun GradeLegendRow(label: String, count: Int, total: Int, color: Color) {
    val frac = if (total > 0) (count.toFloat() / total).coerceIn(0f, 1f) else 0f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(68.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.08f))
        ) {
            if (frac > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(frac)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(color)
                )
            }
        }
        LtrMonoText(text = count.toString(), color = color)
    }
}

@Composable
fun QanatAzimuthCompass(azimuthDeg: Float, size: Dp, modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFF07101A))
    ) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val r = this.size.minDimension * 0.44f
        drawCircle(CyanSecondary.copy(alpha = 0.28f), radius = r, center = Offset(cx, cy), style = Stroke(1.2f))
        drawCircle(Color.White.copy(alpha = 0.12f), radius = r * 0.65f, center = Offset(cx, cy), style = Stroke(0.8f))

        // Cardinal tick marks
        for (i in 0 until 8) {
            val a = i * (PI / 4.0)
            val inner = if (i % 2 == 0) r * 0.78f else r * 0.88f
            drawLine(
                color = if (i == 0) CopperPrimaryBright else Color.White.copy(alpha = 0.28f),
                start = Offset(cx + sin(a).toFloat() * inner, cy - cos(a).toFloat() * inner),
                end = Offset(cx + sin(a).toFloat() * r, cy - cos(a).toFloat() * r),
                strokeWidth = if (i == 0) 2.2f else 1f
            )
        }
        // Double-ended alignment needle (azimuth mod 180)
        val rad = Math.toRadians(azimuthDeg.toDouble())
        val dx = sin(rad).toFloat() * r * 0.82f
        val dy = -cos(rad).toFloat() * r * 0.82f
        drawLine(
            color = CopperPrimaryBright,
            start = Offset(cx - dx, cy - dy),
            end = Offset(cx + dx, cy + dy),
            strokeWidth = 3.2f,
            cap = StrokeCap.Round
        )
        drawCircle(CyanSecondary, radius = 3.2f, center = Offset(cx + dx, cy + dy))
        drawCircle(Color.White, radius = 2.4f, center = Offset(cx, cy))
    }
}

/**
 * Visual tug-of-war evidence balance bar for the Candidate Evidence Card.
 */
@Composable
fun EvidenceBalanceBar(
    supportingCount: Int,
    contradictingCount: Int,
    alternativeCount: Int,
    modifier: Modifier = Modifier
) {
    val oppCount = contradictingCount + alternativeCount
    val total = (supportingCount + oppCount).coerceAtLeast(1)
    val supFrac = (supportingCount.toFloat() / total).coerceIn(0f, 1f)
    val oppFrac = (oppCount.toFloat() / total).coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "شواهد موافق ($supportingCount)",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = EmeraldValid
            )
            Text(
                text = "مخالف/جایگزین ($oppCount)",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = AmberCaution
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color.White.copy(alpha = 0.06f))
        ) {
            if (supFrac > 0f) {
                Box(
                    modifier = Modifier
                        .weight(supFrac)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Brush.horizontalGradient(listOf(EmeraldValid.copy(alpha = 0.7f), EmeraldValid)))
                )
            }
            if (oppFrac > 0f) {
                Box(
                    modifier = Modifier
                        .weight(oppFrac)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Brush.horizontalGradient(listOf(AmberCaution, CoralAlert.copy(alpha = 0.85f))))
                )
            }
        }
    }
}

/**
 * Compact cartographic HUD showing North arrow and dynamic physical metric scale bar.
 */
@Composable
fun CartographicScalePill(
    barLabel: String,
    barWidthDp: Dp = 56.dp,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF060C14).copy(alpha = 0.78f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.22f)),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            // Crisp vector North arrow
            Canvas(modifier = Modifier.size(16.dp)) {
                val w = size.width
                val h = size.height
                val north = Path().apply {
                    moveTo(w / 2f, 1f)
                    lineTo(w * 0.82f, h - 2f)
                    lineTo(w / 2f, h * 0.70f)
                    lineTo(w * 0.18f, h - 2f)
                    close()
                }
                drawPath(north, color = CopperPrimaryBright)
            }
            Text(
                text = "N",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = CopperPrimaryBright
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(12.dp)
                    .background(Color.White.copy(alpha = 0.22f))
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(
                    modifier = Modifier
                        .width(barWidthDp)
                        .height(5.dp)
                ) {
                    drawLine(Color.White, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 2f)
                    drawLine(Color.White, Offset(0f, 0f), Offset(0f, size.height), strokeWidth = 2f)
                    drawLine(Color.White, Offset(size.width, 0f), Offset(size.width, size.height), strokeWidth = 2f)
                    drawLine(CyanSecondary, Offset(size.width / 2f, size.height * 0.3f), Offset(size.width / 2f, size.height), strokeWidth = 1.6f)
                }
                LtrMonoText(text = barLabel, color = Color.White.copy(alpha = 0.9f))
            }
        }
    }
}
