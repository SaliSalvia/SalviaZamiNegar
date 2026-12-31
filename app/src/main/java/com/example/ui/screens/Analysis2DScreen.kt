package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Adjust
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AnalysisLayer
import com.example.data.model.AnomalyKind
import com.example.data.model.ColormapKind
import com.example.data.model.EvidenceGrade
import com.example.data.model.ProcessedAnalysis
import com.example.data.model.ProfileSample
import com.example.data.model.ReviewDecision
import com.example.data.model.ScalarGrid
import com.example.domain.ScientificColormaps
import com.example.ui.MainUiState
import com.example.ui.components.AnalysisEvidenceCharts
import com.example.ui.components.CartographicScalePill
import com.example.ui.components.ConceptualScreeningSummaryCard
import com.example.ui.components.CoverageGateCard
import com.example.ui.components.LtrMonoText
import com.example.ui.components.ModeBadge
import com.example.ui.components.glassSheen
import com.example.ui.components.microGridBackdrop
import com.example.ui.components.reticleCorners
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.CopperPrimary
import com.example.ui.theme.CopperPrimaryBright
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldValid
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh
import java.util.Locale
import kotlin.math.abs

@Composable
fun Analysis2DScreen(
    state: MainUiState,
    onSelectLayer: (AnalysisLayer) -> Unit,
    onSelectColormap: (ColormapKind) -> Unit,
    onToggleContours: () -> Unit,
    onToggleAnomalies: () -> Unit,
    onToggleProfileTool: () -> Unit,
    onFilterRadiusChange: (Int) -> Unit,
    onContourLevelsChange: (Int) -> Unit,
    onAnomalySigmaChange: (Float) -> Unit,
    onInspectPoint: (Float, Float) -> Unit,
    onSetProfileSegment: (Pair<Float, Float>, Pair<Float, Float>) -> Unit,
    onOpenExport: () -> Unit,
    onOpenCandidateCard: (String) -> Unit,
    onRefreshContext: () -> Unit,
    onRunCloudJob: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onGoToProjects: () -> Unit,
    modifier: Modifier = Modifier
) {
    val survey = state.selectedSurvey
    val analysis = state.processedAnalysis

    if (survey == null || analysis == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp)
        ) {
            if (state.isProcessingLayer) {
                CircularProgressIndicator(color = CopperPrimary)
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Grain,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "پروژه‌ای انتخاب نشده است",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "از تب پروژه‌ها یک محدوده را باز کنید یا اسکن آنلاین جدید بگیرید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilterChip(
                        selected = true,
                        onClick = onGoToProjects,
                        label = { Text("بازگشت به پروژه‌ها") }
                    )
                }
            }
        }
        return
    }

    val remoteMissing = when (state.activeLayer) {
        AnalysisLayer.S2_NDMI -> survey.remoteLayers["s2_ndmi"] == null
        AnalysisLayer.S2_SMTVI -> survey.remoteLayers["s2_smtv"] == null
        AnalysisLayer.INSAR_VELOCITY -> survey.remoteLayers["insar_velocity"] == null
        else -> false
    }

    val activeGrid: ScalarGrid = when (state.activeLayer) {
        AnalysisLayer.RAW_ELEVATION -> analysis.rawGrid
        AnalysisLayer.LRM -> analysis.lrmGrid
        AnalysisLayer.MSRM -> analysis.msrmGrid
        AnalysisLayer.SVF -> analysis.svfGrid
        AnalysisLayer.OPENNESS -> analysis.opennessGrid
        AnalysisLayer.SINK_DEPTH -> analysis.sinkDepthGrid
        AnalysisLayer.TPI -> analysis.tpiGrid
        AnalysisLayer.SLOPE -> analysis.slopeGrid
        AnalysisLayer.HILLSHADE -> analysis.hillshadeGrid
        AnalysisLayer.S2_NDMI -> survey.remoteLayers["s2_ndmi"]?.grid ?: analysis.msrmGrid
        AnalysisLayer.S2_SMTVI -> survey.remoteLayers["s2_smtv"]?.grid ?: analysis.msrmGrid
        AnalysisLayer.INSAR_VELOCITY -> survey.remoteLayers["insar_velocity"]?.grid ?: analysis.msrmGrid
    }

    val (displayMin, displayMax) = remember(activeGrid, state.activeLayer) {
        if (state.activeLayer in listOf(
                AnalysisLayer.LRM,
                AnalysisLayer.MSRM,
                AnalysisLayer.TPI,
                AnalysisLayer.S2_NDMI,
                AnalysisLayer.S2_SMTVI,
                AnalysisLayer.INSAR_VELOCITY
            )
        ) {
            val maxAbs = maxOf(abs(activeGrid.minValue), abs(activeGrid.maxValue)).coerceAtLeast(0.05f)
            -maxAbs to maxAbs
        } else {
            activeGrid.minValue to activeGrid.maxValue.coerceAtLeast(activeGrid.minValue + 0.01f)
        }
    }

    val bitmap = remember(activeGrid, state.colormap, state.activeLayer, displayMin, displayMax) {
        renderScalarGridBitmap(activeGrid, state.activeLayer, state.colormap, displayMin, displayMax)
    }
    val textMeasurer = rememberTextMeasurer()
    val areaWidthMeters = remember(analysis) {
        (analysis.cellWidthMeters * (analysis.rawGrid.cols - 1)).coerceAtLeast(10f)
    }
    val scaleBarMeters = remember(areaWidthMeters) {
        val raw = areaWidthMeters * 0.22f
        when {
            raw >= 1000f -> 1000
            raw >= 500f -> 500
            raw >= 250f -> 250
            raw >= 100f -> 100
            raw >= 50f -> 50
            raw >= 20f -> 20
            else -> 10
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // Header row
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = survey.summary.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ModeBadge(mode = survey.summary.mode, isSample = survey.summary.isSample)
                        LtrMonoText(
                            text = "${activeGrid.cols}×${activeGrid.rows}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onOpenExport,
                    modifier = Modifier.testTag("open_export_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = "خروجی و گزارش",
                        tint = CopperPrimaryBright
                    )
                }
            }
        }

        // Conceptual Executive Overview (Donut Gauge + Coverage Bar + Qanat Compass)
        item {
            ConceptualScreeningSummaryCard(
                candidates = state.candidates,
                coverage = state.coverageItems,
                qanatChains = analysis.qanatChains,
                reliefMeters = analysis.reliefMeters,
                unit = analysis.rawGrid.unit,
                maxSlopeDeg = analysis.slopeGrid.maxValue
            )
        }

        // Layer switcher chips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    AnalysisLayer.entries.forEach { layer ->
                        FilterChip(
                            selected = state.activeLayer == layer,
                            onClick = { onSelectLayer(layer) },
                            label = { Text(layer.shortLabelFa) },
                            modifier = Modifier.testTag("layer_${layer.name.lowercase()}")
                        )
                    }
                }
                Text(
                    text = state.activeLayer.descriptionFa,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (remoteMissing) {
                    Surface(
                        color = AmberCaution.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(0.6.dp, AmberCaution.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onRunCloudJob() }
                    ) {
                        Text(
                            text = "این لایه هنوز از سرور دریافت نشده است (در نقشه فعلاً MSRM نمایش داده می‌شود). برای دریافت داده واقعی اینجا بزنید.",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberCaution,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // Interactive 2D Raster + Contours + Anomalies Map Canvas
        item {
            Surface(
                color = SlateSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .reticleCorners(color = CyanSecondary.copy(alpha = 0.6f), cornerLength = 14.dp, strokeWidth = 1.6.dp)
                            .pointerInput(state.isProfileToolActive, analysis) {
                                detectTapGestures { offset ->
                                    val fx = (offset.x / size.width).coerceIn(0f, 1f)
                                    val fy = (offset.y / size.height).coerceIn(0f, 1f)
                                    onInspectPoint(fx, fy)
                                }
                            }
                            .pointerInput(state.isProfileToolActive, analysis) {
                                var startFrac: Pair<Float, Float>? = null
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        val fx = (offset.x / size.width).coerceIn(0f, 1f)
                                        val fy = (offset.y / size.height).coerceIn(0f, 1f)
                                        if (state.isProfileToolActive) {
                                            startFrac = fx to fy
                                            onSetProfileSegment(fx to fy, fx to fy)
                                        } else {
                                            onInspectPoint(fx, fy)
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val fx = (change.position.x / size.width).coerceIn(0f, 1f)
                                        val fy = (change.position.y / size.height).coerceIn(0f, 1f)
                                        if (state.isProfileToolActive) {
                                            val st = startFrac ?: (fx to fy)
                                            onSetProfileSegment(st, fx to fy)
                                        } else {
                                            onInspectPoint(fx, fy)
                                        }
                                    }
                                )
                            }
                            .testTag("analysis_2d_map")
                    ) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "نقشه تحلیل دو‌بعدی",
                            contentScale = ContentScale.FillBounds,
                            filterQuality = FilterQuality.Medium,
                            modifier = Modifier.fillMaxSize()
                        )

                        CartographicScalePill(
                            barLabel = if (scaleBarMeters >= 1000) "${scaleBarMeters / 1000} km" else "$scaleBarMeters m",
                            barWidthDp = 50.dp,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        )

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height

                            // Contour lines overlay (Marching Squares)
                            if (state.showContours) {
                                for (seg in analysis.contours) {
                                    drawLine(
                                        color = if (seg.isMajor) {
                                            Color.White.copy(alpha = 0.58f)
                                        } else {
                                            Color.White.copy(alpha = 0.24f)
                                        },
                                        start = Offset(seg.x1 * w, seg.y1 * h),
                                        end = Offset(seg.x2 * w, seg.y2 * h),
                                        strokeWidth = if (seg.isMajor) 1.7f else 0.9f
                                    )
                                }
                            }

                            // Qanat / linear alignment chains (dashed copper-gold lines)
                            if (state.showAnomalies && analysis.qanatChains.isNotEmpty()) {
                                val b = activeGrid.bounds
                                val latSpan = (b.maxLat - b.minLat).coerceAtLeast(1e-9)
                                val lonSpan = (b.maxLon - b.minLon).coerceAtLeast(1e-9)
                                val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                                for (chain in analysis.qanatChains) {
                                    if (chain.points.size < 2) continue
                                    val chainPath = Path()
                                    chain.points.forEachIndexed { idx, (lat, lon) ->
                                        val px = (((lon - b.minLon) / lonSpan).toFloat()).coerceIn(0f, 1f) * w
                                        val py = (((b.maxLat - lat) / latSpan).toFloat()).coerceIn(0f, 1f) * h
                                        if (idx == 0) chainPath.moveTo(px, py) else chainPath.lineTo(px, py)
                                    }
                                    drawPath(
                                        path = chainPath,
                                        color = CopperPrimaryBright.copy(alpha = 0.92f),
                                        style = Stroke(width = 3.2f, cap = StrokeCap.Round, pathEffect = dash)
                                    )
                                }
                            }

                            // Candidate markers (grade-colored) & fallback local anomaly markers
                            if (state.showAnomalies) {
                                val invCols = 1f / (analysis.rawGrid.cols - 1).coerceAtLeast(1)
                                val invRows = 1f / (analysis.rawGrid.rows - 1).coerceAtLeast(1)
                                if (state.candidates.isNotEmpty()) {
                                    for (c in state.candidates) {
                                        val px = c.col * invCols * w
                                        val py = c.row * invRows * h
                                        val colColor = when (c.grade) {
                                            EvidenceGrade.STRONG -> EmeraldValid
                                            EvidenceGrade.MEDIUM -> AmberCaution
                                            EvidenceGrade.WEAK -> CoralAlert
                                        }
                                        drawCircle(
                                            color = colColor.copy(alpha = 0.25f),
                                            radius = 20f,
                                            center = Offset(px, py)
                                        )
                                        drawCircle(
                                            color = Color(0xFF060C14).copy(alpha = 0.90f),
                                            radius = 14f,
                                            center = Offset(px, py)
                                        )
                                        drawCircle(
                                            color = colColor,
                                            radius = 13f,
                                            center = Offset(px, py),
                                            style = Stroke(width = if (c.isStable) 2.6f else 1.8f)
                                        )
                                        val labelLayout = textMeasurer.measure(
                                            text = c.numericId.toString(),
                                            style = TextStyle(
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (c.isStable) Color.White else AmberCaution
                                            )
                                        )
                                        drawText(
                                            textLayoutResult = labelLayout,
                                            topLeft = Offset(
                                                px - labelLayout.size.width / 2f,
                                                py - labelLayout.size.height / 2f
                                            )
                                        )
                                    }
                                } else {
                                    for (a in analysis.anomalies) {
                                        val px = a.col * invCols * w
                                        val py = a.row * invRows * h
                                        val colColor = if (a.kind == AnomalyKind.MOUND) CoralAlert else CyanSecondary
                                        drawCircle(
                                            color = Color(0xFF0A1017).copy(alpha = 0.8f),
                                            radius = 10f,
                                            center = Offset(px, py)
                                        )
                                        drawCircle(
                                            color = colColor,
                                            radius = 8f,
                                            center = Offset(px, py),
                                            style = Stroke(width = 2.6f)
                                        )
                                        drawCircle(
                                            color = colColor,
                                            radius = 2.8f,
                                            center = Offset(px, py)
                                        )
                                    }
                                }
                            }

                            // Inspected point crosshair
                            state.inspectedPoint?.let { pt ->
                                val px = (pt.col.toFloat() / (analysis.rawGrid.cols - 1).coerceAtLeast(1)) * w
                                val py = (pt.row.toFloat() / (analysis.rawGrid.rows - 1).coerceAtLeast(1)) * h
                                drawLine(Color.White, Offset(px - 14f, py), Offset(px + 14f, py), strokeWidth = 2f)
                                drawLine(Color.White, Offset(px, py - 14f), Offset(px, py + 14f), strokeWidth = 2f)
                                drawCircle(CopperPrimaryBright, radius = 6f, center = Offset(px, py), style = Stroke(2f))
                            }

                            // Transect profile line
                            val ps = state.profileStart
                            val pe = state.profileEnd
                            if (ps != null && pe != null) {
                                val sOff = Offset(ps.first * w, ps.second * h)
                                val eOff = Offset(pe.first * w, pe.second * h)
                                drawLine(
                                    color = Color(0xFF0A1017),
                                    start = sOff,
                                    end = eOff,
                                    strokeWidth = 6f,
                                    cap = StrokeCap.Round
                                )
                                drawLine(
                                    color = CopperPrimaryBright,
                                    start = sOff,
                                    end = eOff,
                                    strokeWidth = 3f,
                                    cap = StrokeCap.Round
                                )
                                drawCircle(EmeraldValid, radius = 7f, center = sOff)
                                drawCircle(CoralAlert, radius = 7f, center = eOff)
                            }
                        }

                        if (state.isProcessingLayer) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.35f))
                            ) {
                                CircularProgressIndicator(color = CopperPrimary)
                            }
                        }
                    }

                    // Colorbar Legend
                    if (state.activeLayer != AnalysisLayer.HILLSHADE) {
                        val gradientColors = remember(state.colormap) {
                            (0..8).map { i -> ScientificColormaps.colorFor(i / 8f, state.colormap) }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Brush.horizontalGradient(gradientColors))
                            )
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                LtrMonoText(
                                    text = String.format(Locale.US, "%.2f %s", displayMin, activeGrid.unit),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LtrMonoText(
                                    text = String.format(Locale.US, "%.2f", (displayMin + displayMax) / 2f),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LtrMonoText(
                                    text = String.format(Locale.US, "%.2f %s", displayMax, activeGrid.unit),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Quick marker legend strip
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        LegendDot(EmeraldValid, "قوی")
                        LegendDot(AmberCaution, "متوسط")
                        LegendDot(CoralAlert, "ضعیف")
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.width(14.dp).height(2.5.dp).background(CopperPrimaryBright, RoundedCornerShape(2.dp)))
                            Text("راستای قنات", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    // Quick overlay toggles
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        FilterChip(
                            selected = state.showContours,
                            onClick = onToggleContours,
                            leadingIcon = { Icon(Icons.Rounded.LinearScale, null, modifier = Modifier.size(16.dp)) },
                            label = { Text("خطوط تراز") },
                            modifier = Modifier.testTag("toggle_contours_chip")
                        )
                        FilterChip(
                            selected = state.showAnomalies,
                            onClick = onToggleAnomalies,
                            leadingIcon = { Icon(Icons.Rounded.Adjust, null, modifier = Modifier.size(16.dp)) },
                            label = { Text("کاندیدها (${if (state.candidates.isNotEmpty()) state.candidates.size else analysis.anomalies.size})") },
                            modifier = Modifier.testTag("toggle_anomalies_chip")
                        )
                        FilterChip(
                            selected = state.isProfileToolActive,
                            onClick = onToggleProfileTool,
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ShowChart, null, modifier = Modifier.size(16.dp)) },
                            label = { Text(if (state.isProfileToolActive) "رسم پروفیل فعال" else "پروفیل مقطعی") },
                            modifier = Modifier.testTag("toggle_profile_chip")
                        )
                    }
                }
            }
        }

        // Cross-section profile chart when active
        if (state.isProfileToolActive) {
            item {
                ProfileChartCard(
                    samples = state.profileSamples,
                    unit = analysis.rawGrid.unit
                )
            }
        }

        // Inspected cell telemetry card
        state.inspectedPoint?.takeIf { pt ->
            pt.row in 0 until analysis.rawGrid.rows && pt.col in 0 until analysis.rawGrid.cols
        }?.let { pt ->
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SlateSurfaceHigh),
                    border = BorderStroke(0.8.dp, CopperPrimary.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("خوانش نقطه انتخاب‌شده", style = MaterialTheme.typography.titleSmall)
                            LtrMonoText(
                                text = String.format(Locale.US, "%.5f, %.5f", pt.lat, pt.lon),
                                color = CyanSecondary
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TelemetryMini("مقدار خام", String.format(Locale.US, "%.2f %s", pt.rawValue, analysis.rawGrid.unit))
                            TelemetryMini("LRM", String.format(Locale.US, "%+.2f %s", pt.lrmValue, analysis.rawGrid.unit))
                            TelemetryMini("MSRM", String.format(Locale.US, "%+.2f", analysis.msrmGrid.get(pt.row, pt.col)))
                            TelemetryMini("شیب", String.format(Locale.US, "%.1f°", pt.slopeDeg))
                        }
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TelemetryMini("SVF", String.format(Locale.US, "%.2f", analysis.svfGrid.get(pt.row, pt.col)))
                            TelemetryMini("گشودگی+", String.format(Locale.US, "%.0f°", analysis.opennessGrid.get(pt.row, pt.col)))
                            TelemetryMini("گشودگی−", String.format(Locale.US, "%.0f°", analysis.negativeOpennessGrid?.get(pt.row, pt.col) ?: 90f))
                            TelemetryMini("گودی", String.format(Locale.US, "%.2fm", analysis.sinkDepthGrid.get(pt.row, pt.col)))
                            TelemetryMini("TPI", String.format(Locale.US, "%+.2f", pt.tpiValue))
                        }
                    }
                }
            }
        }

        // Colormap & Processing Parameters Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateSurface),
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Text("تنظیمات علمی فیلتر و پالت رنگ", style = MaterialTheme.typography.titleSmall)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        ColormapKind.entries.forEach { cmap ->
                            FilterChip(
                                selected = state.colormap == cmap,
                                onClick = { onSelectColormap(cmap) },
                                label = { Text(cmap.labelFa) }
                            )
                        }
                    }

                    ParameterSlider(
                        label = "شعاع فیلتر LRM / MSRM / TPI",
                        valueText = "${state.filterRadiusCells} سلول (~${analysis.filterRadiusMeters.toInt()}m)",
                        value = state.filterRadiusCells.toFloat(),
                        range = 2f..12f,
                        onValueChangeFinished = { onFilterRadiusChange(it.toInt()) }
                    )
                    ParameterSlider(
                        label = "تعداد خطوط تراز (Contours)",
                        valueText = "${state.contourLevels} سطح",
                        value = state.contourLevels.toFloat(),
                        range = 4f..24f,
                        onValueChangeFinished = { onContourLevelsChange(it.toInt()) }
                    )
                    ParameterSlider(
                        label = "آستانه تشخیص ناهنجاری (MAD σ)",
                        valueText = String.format(Locale.US, "%.1fσ", state.anomalySigma),
                        value = state.anomalySigma,
                        range = 1.0f..3.0f,
                        onValueChangeFinished = onAnomalySigmaChange
                    )
                }
            }
        }

        // Real scientific evidence charts (Radar, Histogram, Anomaly Bars)
        item {
            AnalysisEvidenceCharts(
                analysis = analysis,
                crossValidationRmse = survey.summary.crossValidationRmse
            )
        }

        // Data Coverage & Quality Gate Card (distinguishes "No Data" from "No Candidates")
        item {
            CoverageGateCard(
                items = state.coverageItems,
                isRefreshing = state.isRefreshingContext,
                serverConfigured = state.serverConfig.isConfigured,
                isRunningCloudJob = state.isRunningCloudJob,
                cloudJobProgress = state.cloudJobProgress,
                cloudJobStatusText = state.cloudJobStatusText,
                onRefreshContext = onRefreshContext,
                onRunCloudJob = onRunCloudJob,
                onOpenServerSettings = onOpenServerSettings
            )
        }

        // Candidate-centric Screening Results (Phase 2 & 3)
        item {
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
                        text = "کاندیدهای بررسی میدانی (ادغام کاندیدمحور)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "درجه‌بندی کیفی (قوی/متوسط/ضعیف) بر اساس هم‌گرایی چند لایه؛ روی هر کاندید بزنید تا کارت شواهد، توضیح‌های جایگزین OSM و فرم بازبینی کارشناس باز شود.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (analysis.qanatChains.isNotEmpty()) {
                        Surface(
                            color = CopperPrimary.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.6.dp, CopperPrimary.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "${analysis.qanatChains.size} زنجیره هم‌راستای احتمالی قنات/خط میله با خط‌چین مسی روی نقشه مشخص شده است.",
                                style = MaterialTheme.typography.labelMedium,
                                color = CopperPrimaryBright,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }

                    if (state.candidates.isEmpty()) {
                        Text(
                            text = "در این محدوده با آستانه فعلی، کاندید قابل گزارش یافت نشد (این نتیجه مستقل از لایه‌های «بدون داده» است).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.candidates.forEach { c ->
                            val gradeColor = when (c.grade) {
                                EvidenceGrade.STRONG -> EmeraldValid
                                EvidenceGrade.MEDIUM -> AmberCaution
                                EvidenceGrade.WEAK -> CoralAlert
                            }
                            val reviewColor = when (c.reviewDecision) {
                                ReviewDecision.FOR_VISIT -> EmeraldValid
                                ReviewDecision.REJECTED -> CoralAlert
                                ReviewDecision.NEEDS_DATA -> AmberCaution
                                ReviewDecision.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Surface(
                                color = SlateSurfaceHigh,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.6.dp, gradeColor.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onInspectPoint(
                                            c.col.toFloat() / (activeGrid.cols - 1).coerceAtLeast(1),
                                            c.row.toFloat() / (activeGrid.rows - 1).coerceAtLeast(1)
                                        )
                                        onOpenCandidateCard(c.key)
                                    }
                                    .testTag("candidate_card_${c.numericId}")
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "#${c.numericId} · ${c.hypothesis.labelFa}",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            color = gradeColor.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(6.dp),
                                            border = BorderStroke(0.5.dp, gradeColor.copy(alpha = 0.4f))
                                        ) {
                                            Text(
                                                text = c.grade.labelFa,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = gradeColor,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        LtrMonoText(
                                            text = "اعتماد ${c.confidenceScore}%",
                                            color = gradeColor
                                        )
                                        LtrMonoText(
                                            text = String.format(Locale.US, "Z=%+.1fσ", c.robustZScore),
                                            color = CyanSecondary
                                        )
                                        if (c.linearityR2 != null) {
                                            LtrMonoText(
                                                text = String.format(Locale.US, "R²=%.2f", c.linearityR2),
                                                color = CopperPrimaryBright
                                            )
                                        }
                                        Text(
                                            text = if (c.isStable) "پایدار" else "ناپایدار",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (c.isStable) EmeraldValid else AmberCaution
                                        )
                                        if (c.errorSources.isNotEmpty()) {
                                            Text(
                                                text = "${c.errorSources.size} محدودیت",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AmberCaution
                                            )
                                        }
                                        if (c.reviewDecision != ReviewDecision.PENDING) {
                                            Text(
                                                text = "بازبینی: ${c.reviewDecision.labelFa}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = reviewColor
                                            )
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        LtrMonoText(
                                            text = String.format(Locale.US, "%.5f, %.5f", c.lat, c.lon),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        LtrMonoText(
                                            text = String.format(Locale.US, "LRM %+.2f%s", c.primaryDeviation, c.unit),
                                            color = gradeColor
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
}

@Composable
private fun ProfileChartCard(samples: List<ProfileSample>, unit: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        border = BorderStroke(0.8.dp, CopperPrimary.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Text("نمودار پروفیل مقطعی (ارتفاع خام + باقیمانده LRM)", style = MaterialTheme.typography.titleSmall)
            if (samples.size < 2) {
                Text(
                    text = "انگشت خود را روی نقشه بالا بکشید تا خط برش و نمودار مقطعی آن ترسیم شود.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val minRaw = samples.minOf { it.rawValue }
                val maxRaw = samples.maxOf { it.rawValue }.coerceAtLeast(minRaw + 0.1f)
                val maxAbsLrm = samples.maxOf { abs(it.lrmValue) }.coerceAtLeast(0.2f)
                val totalDist = samples.last().distanceMeters

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LtrMonoText("Dist: ${totalDist.toInt()} m", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LtrMonoText(
                        String.format(Locale.US, "Δ=%.2f %s", maxRaw - minRaw, unit),
                        color = CopperPrimaryBright
                    )
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(152.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF060C14))
                        .microGridBackdrop(stepDp = 20.dp)
                        .reticleCorners(color = CopperPrimaryBright.copy(alpha = 0.45f), cornerLength = 8.dp)
                ) {
                    val pad = 12f
                    val slopeStripH = 14f
                    val w = size.width - pad * 2
                    val h = size.height - pad * 2 - slopeStripH - 6f
                    val zeroY = pad + h / 2f

                    // Subtle gridlines
                    listOf(0.25f, 0.5f, 0.75f).forEach { f ->
                        drawLine(
                            color = Color.White.copy(alpha = if (f == 0.5f) 0.22f else 0.07f),
                            start = Offset(pad, pad + h * f),
                            end = Offset(pad + w, pad + h * f),
                            strokeWidth = if (f == 0.5f) 1.4f else 0.9f,
                            pathEffect = if (f == 0.5f) PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f) else null
                        )
                    }

                    val rawPath = Path()
                    val rawFill = Path()
                    val lrmPath = Path()
                    val lrmPosFill = Path()
                    val lrmNegFill = Path()

                    samples.forEachIndexed { i, s ->
                        val x = pad + (i.toFloat() / (samples.size - 1)) * w
                        val yRaw = pad + (1f - (s.rawValue - minRaw) / (maxRaw - minRaw)) * h
                        val yLrm = zeroY - (s.lrmValue / maxAbsLrm) * (h * 0.42f)
                        if (i == 0) {
                            rawPath.moveTo(x, yRaw)
                            rawFill.moveTo(x, pad + h)
                            rawFill.lineTo(x, yRaw)
                            lrmPath.moveTo(x, yLrm)
                            lrmPosFill.moveTo(x, zeroY)
                            lrmPosFill.lineTo(x, minOf(zeroY, yLrm))
                            lrmNegFill.moveTo(x, zeroY)
                            lrmNegFill.lineTo(x, maxOf(zeroY, yLrm))
                        } else {
                            rawPath.lineTo(x, yRaw)
                            rawFill.lineTo(x, yRaw)
                            lrmPath.lineTo(x, yLrm)
                            lrmPosFill.lineTo(x, minOf(zeroY, yLrm))
                            lrmNegFill.lineTo(x, maxOf(zeroY, yLrm))
                        }
                    }
                    rawFill.lineTo(pad + w, pad + h)
                    rawFill.close()
                    lrmPosFill.lineTo(pad + w, zeroY)
                    lrmPosFill.close()
                    lrmNegFill.lineTo(pad + w, zeroY)
                    lrmNegFill.close()

                    // Terrain silhouette fill
                    drawPath(
                        rawFill,
                        brush = Brush.verticalGradient(
                            colors = listOf(CopperPrimary.copy(alpha = 0.28f), Color.Transparent),
                            startY = pad,
                            endY = pad + h
                        )
                    )
                    // Shaded positive/negative LRM bands
                    drawPath(lrmPosFill, color = CoralAlert.copy(alpha = 0.22f))
                    drawPath(lrmNegFill, color = CyanSecondary.copy(alpha = 0.22f))

                    drawPath(rawPath, color = CopperPrimaryBright, style = Stroke(width = 3f, cap = StrokeCap.Round))
                    drawPath(lrmPath, color = CyanSecondary, style = Stroke(width = 2.2f, cap = StrokeCap.Round))

                    // Bottom Slope Intensity Heat Strip
                    val stripY = pad + h + 6f
                    val maxSlope = samples.maxOf { it.slopeDeg }.coerceAtLeast(15f)
                    val segW = w / (samples.size - 1).coerceAtLeast(1)
                    samples.forEachIndexed { i, s ->
                        val t = (s.slopeDeg / maxSlope).coerceIn(0f, 1f)
                        val col = ScientificColormaps.colorFor(t, ColormapKind.COPPER_SLOPE)
                        drawRect(
                            color = col,
                            topLeft = Offset(pad + i * segW, stripY),
                            size = androidx.compose.ui.geometry.Size(segW + 1f, slopeStripH)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    LegendDot(CopperPrimaryBright, "ارتفاع خام")
                    LegendDot(CoralAlert, "برآمدگی LRM (+)")
                    LegendDot(CyanSecondary, "فرونشست LRM (−)")
                    Text("نوار پایین: شدت شیب", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(8.dp).background(color, RoundedCornerShape(4.dp)))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TelemetryMini(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LtrMonoText(value, color = CopperPrimaryBright)
    }
}

@Composable
private fun ParameterSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChangeFinished: (Float) -> Unit
) {
    val localVal = remember(value) { androidx.compose.runtime.mutableFloatStateOf(value) }
    Column {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            LtrMonoText(valueText, color = CopperPrimaryBright)
        }
        Slider(
            value = localVal.floatValue,
            onValueChange = { localVal.floatValue = it },
            valueRange = range,
            onValueChangeFinished = { onValueChangeFinished(localVal.floatValue) }
        )
    }
}

private fun renderScalarGridBitmap(
    grid: ScalarGrid,
    layer: AnalysisLayer,
    colormap: ColormapKind,
    minV: Float,
    maxV: Float
): Bitmap {
    if (grid.rows <= 0 || grid.cols <= 0 || grid.values.size < grid.rows * grid.cols) {
        return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }
    val bmp = Bitmap.createBitmap(grid.cols, grid.rows, Bitmap.Config.ARGB_8888)
    val span = (maxV - minV).coerceAtLeast(1e-5f)
    val pixels = IntArray(grid.rows * grid.cols)
    for (i in pixels.indices) {
        val v = grid.values[i]
        val t = if (v.isFinite()) ((v - minV) / span).coerceIn(0f, 1f) else 0f
        val c = if (layer == AnalysisLayer.HILLSHADE) {
            ScientificColormaps.grayscaleShade(t)
        } else {
            ScientificColormaps.colorFor(t, colormap)
        }
        pixels[i] = c.toArgb()
    }
    bmp.setPixels(pixels, 0, grid.cols, 0, 0, grid.cols, grid.rows)
    return bmp
}
