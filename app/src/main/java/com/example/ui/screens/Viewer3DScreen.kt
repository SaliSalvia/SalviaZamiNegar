package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AnalysisLayer
import com.example.data.model.AnomalyKind
import com.example.data.model.EvidenceGrade
import com.example.data.model.FieldPoint3D
import com.example.domain.ScientificColormaps
import com.example.ui.MainUiState
import com.example.ui.components.LtrMonoText
import com.example.ui.components.ModeBadge
import com.example.ui.components.microGridBackdrop
import com.example.ui.components.reticleCorners
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CopperPrimaryBright
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldValid
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateVoid
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private data class ProjectedQuad(
    val p0: Offset,
    val p1: Offset,
    val p2: Offset,
    val p3: Offset,
    val depth: Float,
    val color: Color,
    val isSkirt: Boolean = false,
    val isSlice: Boolean = false
)

@Composable
fun Viewer3DScreen(
    state: MainUiState,
    onVerticalExaggerationChange: (Float) -> Unit,
    onToggleSatelliteDrape: () -> Unit,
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
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ViewInAr,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(44.dp)
                )
                Text("مدل ۳بعدی آماده نیست", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "ابتدا از تب نقشه یا پروژه‌ها یک محدوده را اسکن کنید.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilterChip(selected = true, onClick = onGoToProjects, label = { Text("رفتن به پروژه‌ها") })
            }
        }
        return
    }

    val hasVoxelPoints = survey.fieldPoints3D.isNotEmpty()
    val hasSatellite = state.satelliteTexture != null
    var showPointCloudMode by remember(survey.summary.id) { mutableStateOf(hasVoxelPoints) }
    var yawDeg by remember { mutableFloatStateOf(36f) }
    var pitchDeg by remember { mutableFloatStateOf(38f) }
    var sliceFraction by remember { mutableFloatStateOf(1.0f) }
    var heatmapBlend by remember { mutableFloatStateOf(0.55f) }
    var showWireframe by remember { mutableStateOf(false) }
    var showBeacons by remember { mutableStateOf(true) }
    val textMeasurer = rememberTextMeasurer()
    val beaconLabelStyle = remember {
        TextStyle(
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }

    val remoteMissing = when (state.activeLayer) {
        AnalysisLayer.S2_NDMI -> survey.remoteLayers["s2_ndmi"] == null
        AnalysisLayer.S2_SMTVI -> survey.remoteLayers["s2_smtv"] == null
        AnalysisLayer.INSAR_VELOCITY -> survey.remoteLayers["insar_velocity"] == null
        else -> false
    }

    val activeGrid = when (state.activeLayer) {
        AnalysisLayer.RAW_ELEVATION -> analysis.rawGrid
        AnalysisLayer.LRM -> analysis.lrmGrid
        AnalysisLayer.MSRM -> analysis.msrmGrid
        AnalysisLayer.SVF -> analysis.svfGrid
        AnalysisLayer.OPENNESS -> analysis.opennessGrid
        AnalysisLayer.SINK_DEPTH -> analysis.sinkDepthGrid
        AnalysisLayer.TPI -> analysis.tpiGrid
        AnalysisLayer.SLOPE -> analysis.slopeGrid
        AnalysisLayer.HILLSHADE -> analysis.rawGrid
        AnalysisLayer.S2_NDMI -> survey.remoteLayers["s2_ndmi"]?.grid ?: analysis.msrmGrid
        AnalysisLayer.S2_SMTVI -> survey.remoteLayers["s2_smtv"]?.grid ?: analysis.msrmGrid
        AnalysisLayer.INSAR_VELOCITY -> survey.remoteLayers["insar_velocity"]?.grid ?: analysis.msrmGrid
    }

    val elevGrid = analysis.rawGrid
    val elevSpan = (elevGrid.maxValue - elevGrid.minValue).coerceAtLeast(1e-5f)

    val (colorMin, colorMax) = remember(activeGrid, state.activeLayer) {
        if (state.activeLayer in listOf(
                AnalysisLayer.LRM,
                AnalysisLayer.MSRM,
                AnalysisLayer.TPI,
                AnalysisLayer.S2_NDMI,
                AnalysisLayer.S2_SMTVI,
                AnalysisLayer.INSAR_VELOCITY
            )
        ) {
            val m = maxOf(abs(activeGrid.minValue), abs(activeGrid.maxValue)).coerceAtLeast(0.05f)
            -m to m
        } else {
            activeGrid.minValue to activeGrid.maxValue.coerceAtLeast(activeGrid.minValue + 0.01f)
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (showPointCloudMode) "مقطع حجمی نقاط ۳بعدی (ژئوفیزیک)" else "بلوک ۳بعدی زمین‌نگاری (${state.activeLayer.shortLabelFa})",
                        style = MaterialTheme.typography.titleLarge
                    )
                    ModeBadge(mode = survey.summary.mode, isSample = survey.summary.isSample)
                }
                IconButton(
                    onClick = {
                        yawDeg = 36f
                        pitchDeg = 38f
                        sliceFraction = 1.0f
                    },
                    modifier = Modifier.testTag("reset_3d_camera_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "بازنشانی زاویه دید",
                        tint = CopperPrimaryBright
                    )
                }
            }
        }

        // Mode toggles row
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                if (hasVoxelPoints) {
                    FilterChip(
                        selected = showPointCloudMode,
                        onClick = { showPointCloudMode = true },
                        label = { Text("ابر نقاط عمقی (${survey.fieldPoints3D.size})") }
                    )
                    FilterChip(
                        selected = !showPointCloudMode,
                        onClick = { showPointCloudMode = false },
                        label = { Text("بلوک زمین‌نگاری") }
                    )
                }
                if (!showPointCloudMode && hasSatellite) {
                    FilterChip(
                        selected = state.drapeSatelliteOn3D,
                        onClick = onToggleSatelliteDrape,
                        label = { Text("روکش ماهواره‌ای") }
                    )
                }
                if (!showPointCloudMode) {
                    FilterChip(
                        selected = showBeacons,
                        onClick = { showBeacons = !showBeacons },
                        label = { Text("نشانگرها") }
                    )
                    FilterChip(
                        selected = showWireframe,
                        onClick = { showWireframe = !showWireframe },
                        label = { Text("شبکه") }
                    )
                }
            }
            if (!showPointCloudMode && remoteMissing) {
                Surface(
                    color = AmberCaution.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.6.dp, AmberCaution.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                ) {
                    Text(
                        text = "لایه «${state.activeLayer.shortLabelFa}» هنوز از سرور دریافت نشده؛ روی بلوک ۳بعدی فعلاً MSRM نمایش داده می‌شود.",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberCaution,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
        }

        item {
            Surface(
                color = SlateSurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, CyanSecondary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.98f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(Color(0xFF102238), SlateVoid)
                                )
                            )
                            .microGridBackdrop(lineColor = CyanSecondary.copy(alpha = 0.04f), stepDp = 26.dp)
                            .reticleCorners(color = CyanSecondary.copy(alpha = 0.58f), cornerLength = 14.dp, strokeWidth = 1.6.dp)
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val nextYaw = (yawDeg - dragAmount.x * 0.45f) % 360f
                                    yawDeg = if (nextYaw < 0f) nextYaw + 360f else nextYaw
                                    pitchDeg = (pitchDeg + dragAmount.y * 0.42f).coerceIn(5f, 90f)
                                }
                            }
                            .testTag("viewer_3d_canvas")
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val yawRad = yawDeg * PI.toFloat() / 180f
                            val pitchRad = pitchDeg * PI.toFloat() / 180f
                            val cosY = cos(yawRad)
                            val sinY = sin(yawRad)
                            val cosP = cos(pitchRad)
                            val sinP = sin(pitchRad)
                            val cx = size.width / 2f
                            val cy = size.height * (0.58f - 0.08f * sinP)
                            val scale = min(size.width, size.height) * (0.37f - 0.03f * sinP)

                            // Right-handed orbit projection looking from +Y/+Z down toward origin:
                            // depth increases away from camera (-ry*cosP - rz*sinP) so closer
                            // peaks and front faces draw ON TOP and scale larger via perspective.
                            fun project(nx: Float, ny: Float, nz: Float): Triple<Offset, Float, Float> {
                                val rx = nx * cosY - ny * sinY
                                val ry = nx * sinY + ny * cosY
                                val rz = nz
                                val py = ry * sinP - rz * cosP
                                val depth = -ry * cosP - rz * sinP
                                val persp = 3.6f / (3.6f + depth * 0.42f).coerceAtLeast(1.4f)
                                return Triple(
                                    Offset(cx + rx * scale * persp, cy + py * scale * persp),
                                    depth,
                                    persp
                                )
                            }

                            if (showPointCloudMode && hasVoxelPoints) {
                                drawPointCloud3D(
                                    points = survey.fieldPoints3D,
                                    sliceFraction = sliceFraction,
                                    exag = state.verticalExaggeration,
                                    colormap = state.colormap,
                                    project = ::project
                                )
                            } else if (elevGrid.rows >= 2 && elevGrid.cols >= 2) {
                                val stride = (elevGrid.rows / 24).coerceAtLeast(1)
                                val meshR = (((elevGrid.rows - 1) / stride) + 1).coerceAtLeast(2)
                                val meshC = (((elevGrid.cols - 1) / stride) + 1).coerceAtLeast(2)
                                val maxR = (meshR * sliceFraction).toInt().coerceIn(2, meshR)
                                val elevMaxR = (elevGrid.rows - 1).coerceAtLeast(1)
                                val elevMaxC = (elevGrid.cols - 1).coerceAtLeast(1)

                                val colorSpan = (colorMax - colorMin).coerceAtLeast(1e-5f)
                                val zScale = 0.24f * state.verticalExaggeration
                                val baseZ = minOf(-0.34f, -0.18f * zScale - 0.18f)
                                val satBmp: Bitmap? = if (state.drapeSatelliteOn3D) state.satelliteTexture else null

                                val quads = ArrayList<ProjectedQuad>((maxR - 1) * (meshC - 1) + 200)

                                fun topNode(mr: Int, mc: Int): Triple<Offset, Float, Float> {
                                    val gr = (mr * stride).coerceAtMost(elevMaxR)
                                    val gc = (mc * stride).coerceAtMost(elevMaxC)
                                    val nx = (gc.toFloat() / elevMaxC * 2f - 1f)
                                    val ny = (gr.toFloat() / elevMaxR * 2f - 1f)
                                    val normH = ((elevGrid.get(gr, gc) - elevGrid.minValue) / elevSpan).coerceIn(0f, 1f)
                                    val z = (normH - 0.15f) * zScale
                                    val (off, depth, _) = project(nx, ny, z)
                                    return Triple(off, depth, z)
                                }

                                fun baseNode(mr: Int, mc: Int): Pair<Offset, Float> {
                                    val gr = (mr * stride).coerceAtMost(elevMaxR)
                                    val gc = (mc * stride).coerceAtMost(elevMaxC)
                                    val nx = (gc.toFloat() / elevMaxC * 2f - 1f)
                                    val ny = (gr.toFloat() / elevMaxR * 2f - 1f)
                                    val (off, depth, _) = project(nx, ny, baseZ)
                                    return off to depth
                                }

                                // Soft elliptical drop shadow under the 3D block base
                                val shadowCenter = project(0f, 0f, baseZ - 0.08f).first
                                val shadowRy = scale * (0.48f + 0.50f * sinP)
                                drawOval(
                                    brush = Brush.radialGradient(
                                        colors = listOf(Color.Black.copy(alpha = 0.50f), Color.Transparent),
                                        center = shadowCenter,
                                        radius = scale * 1.15f
                                    ),
                                    topLeft = Offset(shadowCenter.x - scale * 1.15f, shadowCenter.y - shadowRy),
                                    size = androidx.compose.ui.geometry.Size(scale * 2.30f, shadowRy * 2f)
                                )

                                // Sun direction vector for crisp Lambertian directional relief shading
                                val sunLen = sqrt((-0.55f) * (-0.55f) + (-0.45f) * (-0.45f) + 0.70f * 0.70f)
                                val lx = -0.55f / sunLen
                                val ly = -0.45f / sunLen
                                val lz = 0.70f / sunLen
                                val cellNx = (2f / (meshC - 1).coerceAtLeast(1)).coerceAtLeast(0.01f)
                                val cellNy = (2f / (meshR - 1).coerceAtLeast(1)).coerceAtLeast(0.01f)

                                // 1) Top Terrain Surface Quads (with satellite draping + heatmap blend + Lambertian shading!)
                                for (r in 0 until maxR - 1) {
                                    for (c in 0 until meshC - 1) {
                                        val gr = (r * stride).coerceAtMost(elevGrid.rows - 1)
                                        val gc = (c * stride).coerceAtMost(elevGrid.cols - 1)
                                        val n00 = topNode(r, c)
                                        val n10 = topNode(r, c + 1)
                                        val n11 = topNode(r + 1, c + 1)
                                        val n01 = topNode(r + 1, c)
                                        val avgD = (n00.second + n10.second + n11.second + n01.second) / 4f

                                        val dzdx = ((n10.third - n00.third) + (n11.third - n01.third)) * 0.5f / cellNx
                                        val dzdy = ((n01.third - n00.third) + (n11.third - n10.third)) * 0.5f / cellNy
                                        val nLen = sqrt(dzdx * dzdx + dzdy * dzdy + 1f)
                                        val dot = ((-dzdx * lx) + (-dzdy * ly) + (1f * lz)) / nLen
                                        val shade = (0.50f + 0.70f * dot.coerceAtLeast(0f)).coerceIn(0.60f, 1.18f)

                                        val ar = ((gr.toFloat() / elevMaxR) * (activeGrid.rows - 1)).toInt()
                                            .coerceIn(0, activeGrid.rows - 1)
                                        val ac = ((gc.toFloat() / elevMaxC) * (activeGrid.cols - 1)).toInt()
                                            .coerceIn(0, activeGrid.cols - 1)
                                        val tVal = ((activeGrid.get(ar, ac) - colorMin) / colorSpan).coerceIn(0f, 1f)
                                        val heatCol = ScientificColormaps.colorFor(tVal, state.colormap)
                                        val baseCol = if (satBmp != null && satBmp.width > 0 && satBmp.height > 0) {
                                            val sx = (gc.toFloat() / elevMaxC * (satBmp.width - 1)).toInt()
                                                .coerceIn(0, satBmp.width - 1)
                                            val sy = (gr.toFloat() / elevMaxR * (satBmp.height - 1)).toInt()
                                                .coerceIn(0, satBmp.height - 1)
                                            val satCol = Color(satBmp.getPixel(sx, sy))
                                            lerp(satCol, heatCol, heatmapBlend)
                                        } else {
                                            heatCol
                                        }
                                        val finalCol = Color(
                                            red = (baseCol.red * shade).coerceIn(0f, 1f),
                                            green = (baseCol.green * shade).coerceIn(0f, 1f),
                                            blue = (baseCol.blue * shade).coerceIn(0f, 1f),
                                            alpha = baseCol.alpha
                                        )
                                        quads.add(ProjectedQuad(n00.first, n10.first, n11.first, n01.first, avgD, finalCol))
                                    }
                                }

                                // 2) Geological Earth Cutaway Side Skirts (3 strata bands: topsoil, alluvium, bedrock)
                                val frontColor = Color(0xFF3E291C)
                                val sideColor = Color(0xFF281C15)
                                val sliceColor = Color(0xFF102E44)
                                val isSliced = sliceFraction < 0.99f

                                fun addSkirt(mr1: Int, mc1: Int, mr2: Int, mc2: Int, tint: Color, sliceFlag: Boolean = false) {
                                    val t1 = topNode(mr1, mc1)
                                    val t2 = topNode(mr2, mc2)
                                    val b1 = baseNode(mr1, mc1)
                                    val b2 = baseNode(mr2, mc2)
                                    val avgD = (t1.second + t2.second + b1.second + b2.second) / 4f
                                    quads.add(ProjectedQuad(t1.first, t2.first, b2.first, b1.first, avgD, tint, isSkirt = true, isSlice = sliceFlag))
                                }

                                // Camera horizontal look-from direction in local (nx, ny) space for backface culling
                                val camLocalX = cosP * sinY
                                val camLocalY = cosP * cosY
                                val showNorthSkirt = -camLocalY > -0.05f
                                val showSouthSkirt = camLocalY > -0.05f
                                val showWestSkirt = -camLocalX > -0.05f
                                val showEastSkirt = camLocalX > -0.05f

                                if (cosP > 0.02f) {
                                    for (c in 0 until meshC - 1) {
                                        if (showNorthSkirt) addSkirt(0, c, 0, c + 1, sideColor) // North face
                                        if (showSouthSkirt) addSkirt(maxR - 1, c, maxR - 1, c + 1, if (isSliced) sliceColor else frontColor, sliceFlag = isSliced) // South / Slice face
                                    }
                                    for (r in 0 until maxR - 1) {
                                        if (showWestSkirt) addSkirt(r, 0, r + 1, 0, sideColor) // West face
                                        if (showEastSkirt) addSkirt(r, meshC - 1, r + 1, meshC - 1, Color(0xFF332319)) // East face
                                    }
                                }

                                // Painter's sort back-to-front
                                quads.sortByDescending { it.depth }
                                val path = Path()
                                val bandPath = Path()
                                for (q in quads) {
                                    path.reset()
                                    path.moveTo(q.p0.x, q.p0.y)
                                    path.lineTo(q.p1.x, q.p1.y)
                                    path.lineTo(q.p2.x, q.p2.y)
                                    path.lineTo(q.p3.x, q.p3.y)
                                    path.close()

                                    if (q.isSkirt && !q.isSlice) {
                                        // 3 distinct geological strata layers
                                        val s1a = lerpOffset(q.p0, q.p3, 0.24f)
                                        val s1b = lerpOffset(q.p1, q.p2, 0.24f)
                                        val s2a = lerpOffset(q.p0, q.p3, 0.62f)
                                        val s2b = lerpOffset(q.p1, q.p2, 0.62f)
                                        val topSoil = lerp(q.color, Color(0xFF6B4A31), 0.55f)
                                        val alluvium = q.color
                                        val bedrock = lerp(q.color, Color(0xFF161314), 0.55f)

                                        bandPath.reset()
                                        bandPath.moveTo(q.p0.x, q.p0.y); bandPath.lineTo(q.p1.x, q.p1.y); bandPath.lineTo(s1b.x, s1b.y); bandPath.lineTo(s1a.x, s1a.y); bandPath.close()
                                        drawPath(bandPath, color = topSoil)
                                        bandPath.reset()
                                        bandPath.moveTo(s1a.x, s1a.y); bandPath.lineTo(s1b.x, s1b.y); bandPath.lineTo(s2b.x, s2b.y); bandPath.lineTo(s2a.x, s2a.y); bandPath.close()
                                        drawPath(bandPath, color = alluvium)
                                        bandPath.reset()
                                        bandPath.moveTo(s2a.x, s2a.y); bandPath.lineTo(s2b.x, s2b.y); bandPath.lineTo(q.p2.x, q.p2.y); bandPath.lineTo(q.p3.x, q.p3.y); bandPath.close()
                                        drawPath(bandPath, color = bedrock)

                                        drawLine(Color.White.copy(alpha = 0.08f), s1a, s1b, strokeWidth = 0.8f)
                                        drawLine(Color.White.copy(alpha = 0.06f), s2a, s2b, strokeWidth = 0.8f)
                                    } else {
                                        drawPath(path, color = q.color)
                                    }

                                    if (showWireframe && !q.isSkirt) {
                                        drawPath(path, color = Color.Black.copy(alpha = 0.25f), style = Stroke(0.75f))
                                    } else if (q.isSlice) {
                                        // Crisp cyan cross-section depth grid on the cut plane
                                        drawLine(CyanSecondary.copy(alpha = 0.22f), lerpOffset(q.p0, q.p3, 0.33f), lerpOffset(q.p1, q.p2, 0.33f), strokeWidth = 0.9f)
                                        drawLine(CyanSecondary.copy(alpha = 0.16f), lerpOffset(q.p0, q.p3, 0.66f), lerpOffset(q.p1, q.p2, 0.66f), strokeWidth = 0.9f)
                                        drawLine(CyanSecondary.copy(alpha = 0.16f), q.p0, q.p3, strokeWidth = 0.7f)
                                        drawLine(CopperPrimaryBright.copy(alpha = 0.78f), q.p0, q.p1, strokeWidth = 2.0f)
                                    }
                                }

                                // Highlight the active cross-section cut edge on the terrain surface
                                // so the slice position remains crisp even from a 90° top-down view.
                                if (isSliced) {
                                    val cutPath = Path()
                                    for (c in 0 until meshC) {
                                        val (pt, _, _) = topNode(maxR - 1, c)
                                        if (c == 0) cutPath.moveTo(pt.x, pt.y) else cutPath.lineTo(pt.x, pt.y)
                                    }
                                    drawPath(
                                        path = cutPath,
                                        color = CopperPrimaryBright.copy(alpha = 0.95f),
                                        style = Stroke(width = 3.2f)
                                    )
                                }

                                // 3) Qanat alignment chains projected onto the 3D surface
                                if (showBeacons && analysis.qanatChains.isNotEmpty()) {
                                    val b = elevGrid.bounds
                                    val latSpan = (b.maxLat - b.minLat).coerceAtLeast(1e-9)
                                    val lonSpan = (b.maxLon - b.minLon).coerceAtLeast(1e-9)
                                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)
                                    for (chain in analysis.qanatChains) {
                                        if (chain.points.size < 2) continue
                                        val chainPath = Path()
                                        var started = false
                                        for ((lat, lon) in chain.points) {
                                            val fx = ((lon - b.minLon) / lonSpan).toFloat().coerceIn(0f, 1f)
                                            val fy = ((b.maxLat - lat) / latSpan).toFloat().coerceIn(0f, 1f)
                                            if (fy > sliceFraction) continue
                                            val gr = (fy * (elevGrid.rows - 1)).toInt().coerceIn(0, elevGrid.rows - 1)
                                            val gc = (fx * (elevGrid.cols - 1)).toInt().coerceIn(0, elevGrid.cols - 1)
                                            val normH = ((elevGrid.get(gr, gc) - elevGrid.minValue) / elevSpan).coerceIn(0f, 1f)
                                            val z = (normH - 0.15f) * zScale + 0.04f
                                            val (pt, _, _) = project(fx * 2f - 1f, fy * 2f - 1f, z)
                                            if (!started) {
                                                chainPath.moveTo(pt.x, pt.y)
                                                started = true
                                            } else {
                                                chainPath.lineTo(pt.x, pt.y)
                                            }
                                        }
                                        if (started) {
                                            drawPath(
                                                path = chainPath,
                                                color = CopperPrimaryBright,
                                                style = Stroke(width = 3.2f, pathEffect = dash)
                                            )
                                        }
                                    }
                                }

                                // 4) Vertical Glowing Telemetry Beacons (unified with candidate numericId & grade colors when available)
                                if (showBeacons) {
                                    val maxRowLimit = (elevGrid.rows * sliceFraction).toInt()
                                    if (state.candidates.isNotEmpty()) {
                                        state.candidates.take(10).forEach { cand ->
                                            if (cand.row !in 0 until maxRowLimit || cand.col !in 0 until elevGrid.cols) return@forEach
                                            val nx = cand.col.toFloat() / elevMaxC * 2f - 1f
                                            val ny = cand.row.toFloat() / elevMaxR * 2f - 1f
                                            val normH = ((elevGrid.get(cand.row, cand.col) - elevGrid.minValue) / elevSpan).coerceIn(0f, 1f)
                                            val zSurf = (normH - 0.15f) * zScale
                                            val zTop = zSurf + 0.28f
                                            val (pSurf, _, persp) = project(nx, ny, zSurf)
                                            val (pTop, _, _) = project(nx, ny, zTop)
                                            val beaconCol = when (cand.grade) {
                                                EvidenceGrade.STRONG -> EmeraldValid
                                                EvidenceGrade.MEDIUM -> AmberCaution
                                                EvidenceGrade.WEAK -> CoralAlert
                                            }
                                            drawLine(
                                                color = beaconCol.copy(alpha = 0.85f),
                                                start = pSurf,
                                                end = pTop,
                                                strokeWidth = 2.4f
                                            )
                                            drawCircle(color = beaconCol.copy(alpha = 0.28f), radius = 14f * persp, center = pTop)
                                            drawCircle(color = Color(0xFF07111C), radius = 9.5f * persp, center = pTop)
                                            drawCircle(color = beaconCol, radius = 9.5f * persp, center = pTop, style = Stroke(width = 2.0f))

                                            val measured = textMeasurer.measure(cand.numericId.toString(), style = beaconLabelStyle)
                                            drawText(
                                                textLayoutResult = measured,
                                                topLeft = Offset(
                                                    pTop.x - measured.size.width / 2f,
                                                    pTop.y - measured.size.height / 2f
                                                )
                                            )
                                        }
                                    } else {
                                        analysis.anomalies.take(8).forEachIndexed { idx, a ->
                                            if (a.row !in 0 until maxRowLimit || a.col !in 0 until elevGrid.cols) return@forEachIndexed
                                            val nx = a.col.toFloat() / elevMaxC * 2f - 1f
                                            val ny = a.row.toFloat() / elevMaxR * 2f - 1f
                                            val normH = ((elevGrid.get(a.row, a.col) - elevGrid.minValue) / elevSpan).coerceIn(0f, 1f)
                                            val zSurf = (normH - 0.15f) * zScale
                                            val zTop = zSurf + 0.28f
                                            val (pSurf, _, persp) = project(nx, ny, zSurf)
                                            val (pTop, _, _) = project(nx, ny, zTop)
                                            val beaconCol = if (a.kind == AnomalyKind.MOUND) CoralAlert else CyanSecondary

                                            drawLine(
                                                color = beaconCol.copy(alpha = 0.85f),
                                                start = pSurf,
                                                end = pTop,
                                                strokeWidth = 2.4f
                                            )
                                            drawCircle(color = beaconCol.copy(alpha = 0.28f), radius = 14f * persp, center = pTop)
                                            drawCircle(color = Color(0xFF07111C), radius = 9.5f * persp, center = pTop)
                                            drawCircle(color = beaconCol, radius = 9.5f * persp, center = pTop, style = Stroke(width = 2.0f))

                                            val label = (idx + 1).toString()
                                            val measured = textMeasurer.measure(label, style = beaconLabelStyle)
                                            drawText(
                                                textLayoutResult = measured,
                                                topLeft = Offset(
                                                    pTop.x - measured.size.width / 2f,
                                                    pTop.y - measured.size.height / 2f
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Angle + mode HUD
                        Surface(
                            color = Color.Black.copy(alpha = 0.62f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(0.5.dp, CyanSecondary.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                        ) {
                            val viewTag = when {
                                pitchDeg >= 82f -> "TOP"
                                pitchDeg <= 16f -> "SIDE"
                                else -> if (state.drapeSatelliteOn3D && hasSatellite) "SAT+DEM" else "MESH"
                            }
                            LtrMonoText(
                                text = String.format(Locale.US, "AZ %.0f° · EL %.0f° · %s", yawDeg, pitchDeg, viewTag),
                                color = CyanSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Always-visible quick camera angle presets (Top-Down preserves current slice!)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        FilterChip(
                            selected = pitchDeg >= 82f,
                            onClick = { yawDeg = 0f; pitchDeg = 90f },
                            label = { Text("از بالا") },
                            modifier = Modifier.testTag("preset_3d_top")
                        )
                        FilterChip(
                            selected = abs(yawDeg - 36f) < 5f && abs(pitchDeg - 38f) < 5f,
                            onClick = { yawDeg = 36f; pitchDeg = 38f },
                            label = { Text("ایزومتریک") },
                            modifier = Modifier.testTag("preset_3d_iso")
                        )
                        FilterChip(
                            selected = pitchDeg <= 16f,
                            onClick = { yawDeg = 0f; pitchDeg = 10f },
                            label = { Text("مقطع جانبی") },
                            modifier = Modifier.testTag("preset_3d_side")
                        )
                        FilterChip(
                            selected = sliceFraction < 0.90f,
                            onClick = {
                                if (sliceFraction > 0.90f) {
                                    sliceFraction = 0.58f
                                    yawDeg = 22f
                                    pitchDeg = 28f
                                } else {
                                    sliceFraction = 1.0f
                                }
                            },
                            label = { Text(if (sliceFraction < 0.90f) "لغو برش" else "برش") },
                            modifier = Modifier.testTag("preset_3d_slice")
                        )
                    }

                    // Inline colormap legend strip + beacon key
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LtrMonoText(
                            text = String.format(Locale.US, "%.1f", colorMin),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Canvas(
                            modifier = Modifier
                                .weight(1f)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        ) {
                            val stops = (0..10).map { i ->
                                ScientificColormaps.colorFor(i / 10f, state.colormap)
                            }
                            drawRect(brush = Brush.horizontalGradient(colors = stops))
                        }
                        LtrMonoText(
                            text = String.format(Locale.US, "%.1f", colorMax),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    ) {
                        if (state.candidates.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(EmeraldValid))
                                Text("قوی", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(AmberCaution))
                                Text("متوسط", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(CoralAlert))
                                Text("ضعیف", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(CoralAlert))
                                Text("برجستگی", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(CyanSecondary))
                                Text("گودی/فرونشست", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(modifier = Modifier.width(12.dp).height(2.5.dp).background(CopperPrimaryBright))
                            Text("راستای قنات", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    Text(
                        text = "برای چرخاندن بلوک ۳بعدی، انگشت خود را روی تصویر بکشید. سایه‌زنی جهت‌دار و مقطع ۳‌لایه زمین‌شناسی صرفاً برای درک بهتر ریخت‌شناسی سطحی هستند.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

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
                    Text("تنظیمات برش و نمای ۳بعدی", style = MaterialTheme.typography.titleSmall)

                    Column {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("زاویه دید عمودی (از جانبی تا بالا)", style = MaterialTheme.typography.bodySmall)
                            LtrMonoText(String.format(Locale.US, "%.0f°", pitchDeg), color = CyanSecondary)
                        }
                        Slider(
                            value = pitchDeg,
                            onValueChange = { pitchDeg = it.coerceIn(5f, 90f) },
                            valueRange = 5f..90f,
                            modifier = Modifier.testTag("elevation_angle_slider")
                        )
                    }

                    Column {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("بزرگ‌نمایی عمودی", style = MaterialTheme.typography.bodySmall)
                            LtrMonoText(String.format(Locale.US, "%.1f×", state.verticalExaggeration), color = CopperPrimaryBright)
                        }
                        Slider(
                            value = state.verticalExaggeration,
                            onValueChange = onVerticalExaggerationChange,
                            valueRange = 0.4f..6.0f
                        )
                    }

                    if (!showPointCloudMode && state.drapeSatelliteOn3D && hasSatellite) {
                        Column {
                            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("ترکیب نقشه حرارتی روی عکس ماهواره", style = MaterialTheme.typography.bodySmall)
                                LtrMonoText("${(heatmapBlend * 100).toInt()}%", color = CyanSecondary)
                            }
                            Slider(
                                value = heatmapBlend,
                                onValueChange = { heatmapBlend = it },
                                valueRange = 0.0f..1.0f
                            )
                        }
                    }

                    Column {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("برش عرضی بلوک (Cross-Section Slice)", style = MaterialTheme.typography.bodySmall)
                            LtrMonoText("${(sliceFraction * 100).toInt()}%", color = CopperPrimaryBright)
                        }
                        Slider(
                            value = sliceFraction,
                            onValueChange = { sliceFraction = it },
                            valueRange = 0.25f..1.0f
                        )
                    }
                }
            }
        }
    }
}

private fun lerpOffset(a: Offset, b: Offset, t: Float): Offset {
    return Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPointCloud3D(
    points: List<FieldPoint3D>,
    sliceFraction: Float,
    exag: Float,
    colormap: com.example.data.model.ColormapKind,
    project: (Float, Float, Float) -> Triple<Offset, Float, Float>
) {
    val finitePoints = points.filter { it.x.isFinite() && it.y.isFinite() && it.zDepth.isFinite() && it.value.isFinite() }
    if (finitePoints.isEmpty()) return
    val minX = finitePoints.minOf { it.x }
    val maxX = finitePoints.maxOf { it.x }.coerceAtLeast(minX + 1e-6)
    val minY = finitePoints.minOf { it.y }
    val maxY = finitePoints.maxOf { it.y }.coerceAtLeast(minY + 1e-6)
    val minZ = finitePoints.minOf { it.zDepth }
    val maxZ = finitePoints.maxOf { it.zDepth }.coerceAtLeast(minZ + 1e-6)
    val minV = finitePoints.minOf { it.value }
    val maxV = finitePoints.maxOf { it.value }.coerceAtLeast(minV + 1e-6)

    val yCut = minY + (maxY - minY) * sliceFraction
    val drawItems = finitePoints.filter { it.y <= yCut }.map { p ->
        val nx = ((p.x - minX) / (maxX - minX) * 2.0 - 1.0).toFloat()
        val ny = ((p.y - minY) / (maxY - minY) * 2.0 - 1.0).toFloat()
        val nz = (0.5 - (p.zDepth - minZ) / (maxZ - minZ)).toFloat() * 0.4f * exag
        val t = ((p.value - minV) / (maxV - minV)).toFloat()
        val (off, depth, persp) = project(nx, ny, nz)
        Triple(off, depth, ScientificColormaps.colorFor(t, colormap) to (5.5f * persp).coerceIn(3f, 11f))
    }.sortedByDescending { it.second }

    for ((off, _, style) in drawItems) {
        drawCircle(color = style.first.copy(alpha = 0.92f), radius = style.second, center = off)
    }
}
