package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.EditLocationAlt
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.HeritagePresets
import com.example.data.model.AnalysisLayer
import com.example.data.model.EvidenceGrade
import com.example.data.model.MapBasemap
import com.example.data.model.ScalarGrid
import com.example.data.remote.SatelliteTileDataSource
import com.example.domain.ScientificColormaps
import com.example.ui.MainUiState
import com.example.ui.components.CartographicScalePill
import com.example.ui.components.LtrMonoText
import com.example.ui.components.ModeBadge
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.CopperPrimary
import com.example.ui.theme.CopperPrimaryBright
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldValid
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateVoid
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

@Composable
fun MapExplorerScreen(
    state: MainUiState,
    onMoveCamera: (Double, Double, Int) -> Unit,
    onSelectBasemap: (MapBasemap) -> Unit,
    onSelectScanWidth: (Double) -> Unit,
    onOverlayOpacityChange: (Float) -> Unit,
    onToggleOverlay: () -> Unit,
    onToggleOsmContext: () -> Unit,
    onOpenCandidateCard: (String) -> Unit,
    onOpenServerSettings: () -> Unit,
    onScanCurrentCenter: () -> Unit,
    onOpenManualScanSheet: () -> Unit,
    onOpen3DBlock: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var canvasWidthPx by remember { mutableIntStateOf(0) }
    var canvasHeightPx by remember { mutableIntStateOf(0) }
    var tileTick by remember { mutableIntStateOf(0) }
    val textMeasurer = rememberTextMeasurer()

    val pulseTransition = rememberInfiniteTransition(label = "radarPulse")
    val pulseProgress by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse"
    )

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            val loc = readCurrentGpsLocation(context)
            if (loc != null) onMoveCamera(loc.first, loc.second, 16)
        }
    }

    val analysis = state.processedAnalysis
    val overlayBitmap = remember(analysis, state.selectedSurvey?.remoteLayers, state.activeLayer, state.colormap) {
        if (analysis == null) return@remember null
        val remoteLayers = state.selectedSurvey?.remoteLayers.orEmpty()
        val grid: ScalarGrid = when (state.activeLayer) {
            AnalysisLayer.RAW_ELEVATION -> analysis.rawGrid
            AnalysisLayer.LRM -> analysis.lrmGrid
            AnalysisLayer.MSRM -> analysis.msrmGrid
            AnalysisLayer.SVF -> analysis.svfGrid
            AnalysisLayer.OPENNESS -> analysis.opennessGrid
            AnalysisLayer.SINK_DEPTH -> analysis.sinkDepthGrid
            AnalysisLayer.TPI -> analysis.tpiGrid
            AnalysisLayer.SLOPE -> analysis.slopeGrid
            AnalysisLayer.HILLSHADE -> analysis.hillshadeGrid
            AnalysisLayer.S2_NDMI -> remoteLayers["s2_ndmi"]?.grid ?: return@remember null
            AnalysisLayer.S2_SMTVI -> remoteLayers["s2_smtv"]?.grid ?: return@remember null
            AnalysisLayer.INSAR_VELOCITY -> remoteLayers["insar_velocity"]?.grid ?: return@remember null
        }
        val (minV, maxV) = if (state.activeLayer in listOf(
                AnalysisLayer.LRM,
                AnalysisLayer.MSRM,
                AnalysisLayer.TPI,
                AnalysisLayer.S2_NDMI,
                AnalysisLayer.S2_SMTVI,
                AnalysisLayer.INSAR_VELOCITY
            )
        ) {
            val m = maxOf(abs(grid.minValue), abs(grid.maxValue)).coerceAtLeast(0.05f)
            -m to m
        } else {
            grid.minValue to grid.maxValue.coerceAtLeast(grid.minValue + 0.01f)
        }
        val span = (maxV - minV).coerceAtLeast(1e-5f)
        val bmp = Bitmap.createBitmap(grid.cols, grid.rows, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(grid.rows * grid.cols)
        for (i in pixels.indices) {
            val t = ((grid.values[i] - minV) / span).coerceIn(0f, 1f)
            val c = if (state.activeLayer == AnalysisLayer.HILLSHADE) {
                ScientificColormaps.grayscaleShade(t)
            } else {
                ScientificColormaps.colorFor(t, state.colormap)
            }
            pixels[i] = c.toArgb()
        }
        bmp.setPixels(pixels, 0, grid.cols, 0, 0, grid.cols, grid.rows)
        bmp
    }

    val tileSizePx = 256.0
    val zoom = state.mapZoom
    val centerTileX = SatelliteTileDataSource.lonToTileX(state.mapCenterLon, zoom)
    val centerTileY = SatelliteTileDataSource.latToTileY(state.mapCenterLat, zoom)
    val maxTileIndex = (1 shl zoom) - 1

    LaunchedEffect(centerTileX.toInt(), centerTileY.toInt(), zoom, state.mapBasemap, canvasWidthPx, canvasHeightPx) {
        if (canvasWidthPx <= 0 || canvasHeightPx <= 0) return@LaunchedEffect
        val halfTilesX = (canvasWidthPx / tileSizePx / 2.0) + 1.0
        val halfTilesY = (canvasHeightPx / tileSizePx / 2.0) + 1.0
        val txStart = floor(centerTileX - halfTilesX).toInt()
        val txEnd = ceil(centerTileX + halfTilesX).toInt()
        val tyStart = floor(centerTileY - halfTilesY).toInt().coerceAtLeast(0)
        val tyEnd = ceil(centerTileY + halfTilesY).toInt().coerceAtMost(maxTileIndex)

        for (ty in tyStart..tyEnd) {
            for (tx in txStart..txEnd) {
                if (SatelliteTileDataSource.getCachedTile(state.mapBasemap, zoom, tx, ty) == null) {
                    scope.launch {
                        val bmp = SatelliteTileDataSource.fetchTile(state.mapBasemap, zoom, tx, ty)
                        if (bmp != null) tileTick++
                    }
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(SlateVoid)) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged {
                    canvasWidthPx = it.width
                    canvasHeightPx = it.height
                }
                .pointerInput(zoom, state.mapCenterLat, state.mapCenterLon) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val newTileX = SatelliteTileDataSource.lonToTileX(state.mapCenterLon, zoom) - dragAmount.x / tileSizePx
                        val newTileY = SatelliteTileDataSource.latToTileY(state.mapCenterLat, zoom) - dragAmount.y / tileSizePx
                        onMoveCamera(
                            SatelliteTileDataSource.tileYToLat(newTileY, zoom),
                            SatelliteTileDataSource.tileXToLon(newTileX, zoom),
                            zoom
                        )
                    }
                }
                .testTag("satellite_map_canvas")
        ) {
            @Suppress("UNUSED_EXPRESSION")
            tileTick

            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f

            val halfTilesX = (w / tileSizePx / 2.0) + 1.0
            val halfTilesY = (h / tileSizePx / 2.0) + 1.0
            val txStart = floor(centerTileX - halfTilesX).toInt()
            val txEnd = ceil(centerTileX + halfTilesX).toInt()
            val tyStart = floor(centerTileY - halfTilesY).toInt().coerceAtLeast(0)
            val tyEnd = ceil(centerTileY + halfTilesY).toInt().coerceAtMost(maxTileIndex)

            for (ty in tyStart..tyEnd) {
                for (tx in txStart..txEnd) {
                    val bmp = SatelliteTileDataSource.getCachedTile(state.mapBasemap, zoom, tx, ty)
                    val left = (cx + (tx - centerTileX) * tileSizePx).roundToInt()
                    val top = (cy + (ty - centerTileY) * tileSizePx).roundToInt()
                    if (bmp != null) {
                        drawImage(bmp.asImageBitmap(), dstOffset = IntOffset(left, top), dstSize = IntSize(258, 258))
                    } else {
                        drawRect(Color(0xFF0D1622), Offset(left.toFloat(), top.toFloat()), Size(256f, 256f))
                        drawRect(CyanSecondary.copy(alpha = 0.08f), Offset(left.toFloat(), top.toFloat()), Size(256f, 256f), style = Stroke(1f))
                    }
                }
            }

            fun geoToScreen(lat: Double, lon: Double): Offset {
                val tx = SatelliteTileDataSource.lonToTileX(lon, zoom)
                val ty = SatelliteTileDataSource.latToTileY(lat, zoom)
                return Offset((cx + (tx - centerTileX) * tileSizePx).toFloat(), (cy + (ty - centerTileY) * tileSizePx).toFloat())
            }

            val survey = state.selectedSurvey
            if (survey != null && analysis != null && state.showMapOverlay) {
                val b = analysis.rawGrid.bounds
                val topLeft = geoToScreen(b.maxLat, b.minLon)
                val bottomRight = geoToScreen(b.minLat, b.maxLon)
                val rectW = (bottomRight.x - topLeft.x).coerceAtLeast(1f)
                val rectH = (bottomRight.y - topLeft.y).coerceAtLeast(1f)

                overlayBitmap?.let { bmp ->
                    drawImage(
                        bmp.asImageBitmap(),
                        dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
                        dstSize = IntSize(rectW.roundToInt().coerceAtLeast(1), rectH.roundToInt().coerceAtLeast(1)),
                        alpha = state.mapOverlayOpacity
                    )
                }

                if (state.showContours) {
                    for (seg in analysis.contours) {
                        drawLine(
                            color = if (seg.isMajor) Color.White.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.22f),
                            start = Offset(topLeft.x + seg.x1 * rectW, topLeft.y + seg.y1 * rectH),
                            end = Offset(topLeft.x + seg.x2 * rectW, topLeft.y + seg.y2 * rectH),
                            strokeWidth = if (seg.isMajor) 1.5f else 0.85f
                        )
                    }
                }

                // OSM context dots (for visual "alternative explanation" verification)
                if (state.showOsmContext) {
                    for (f in survey.osmFeatures) {
                        val pt = geoToScreen(f.lat, f.lon)
                        val dotColor = when (f.kind) {
                            "historic" -> CopperPrimaryBright
                            "waterway" -> CyanSecondary
                            "farmland" -> EmeraldValid
                            else -> Color(0xFFD0DCE8)
                        }
                        drawCircle(dotColor.copy(alpha = 0.85f), radius = 4.5f, center = pt)
                    }
                }

                // Collinear Qanat Shaft Chains (dashed golden alignment lines)
                if (state.showAnomalies && analysis.qanatChains.isNotEmpty()) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                    for (chain in analysis.qanatChains) {
                        for (i in 0 until chain.points.size - 1) {
                            val p1 = geoToScreen(chain.points[i].first, chain.points[i].second)
                            val p2 = geoToScreen(chain.points[i + 1].first, chain.points[i + 1].second)
                            drawLine(Color.Black.copy(alpha = 0.7f), p1, p2, strokeWidth = 6f, pathEffect = dash)
                            drawLine(CopperPrimaryBright, p1, p2, strokeWidth = 3f, pathEffect = dash)
                        }
                    }
                }

                drawRect(CyanSecondary.copy(alpha = 0.85f), topLeft, Size(rectW, rectH), style = Stroke(2.2f))

                // Numbered Pulsing Screening Candidate Markers (graded color: قوی=Emerald, متوسط=Amber, ضعیف=Coral)
                if (state.showAnomalies) {
                    for (cand in state.candidates) {
                        val pt = geoToScreen(cand.lat, cand.lon)
                        val pinColor = when (cand.grade) {
                            EvidenceGrade.STRONG -> EmeraldValid
                            EvidenceGrade.MEDIUM -> AmberCaution
                            EvidenceGrade.WEAK -> CoralAlert
                        }
                        drawCircle(pinColor.copy(alpha = (1f - pulseProgress) * 0.50f), 13f + pulseProgress * 22f, pt, style = Stroke(2.2f))
                        drawCircle(Color(0xFF060B12).copy(alpha = 0.90f), 12f, pt)
                        drawCircle(pinColor, 11f, pt, style = Stroke(2.2f))
                        val lbl = textMeasurer.measure(
                            text = cand.numericId.toString(),
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        )
                        drawText(lbl, topLeft = Offset(pt.x - lbl.size.width / 2f, pt.y - lbl.size.height / 2f))
                    }
                }
            }

            // Target Scan Box Preview
            val mPerPx = SatelliteTileDataSource.metersPerPixel(state.mapCenterLat, zoom).coerceAtLeast(0.5)
            val boxPx = (state.mapScanWidthMeters / mPerPx).toFloat().coerceIn(40f, w * 0.88f)
            val halfBox = boxPx / 2f
            val boxTL = Offset(cx - halfBox, cy - halfBox)
            val brLen = (boxPx * 0.16f).coerceIn(14f, 34f)
            val bc = CopperPrimaryBright
            drawRect(bc.copy(alpha = 0.30f), boxTL, Size(boxPx, boxPx), style = Stroke(1.3f))
            drawLine(bc, boxTL, boxTL + Offset(brLen, 0f), strokeWidth = 4f)
            drawLine(bc, boxTL, boxTL + Offset(0f, brLen), strokeWidth = 4f)
            val tr = Offset(cx + halfBox, cy - halfBox)
            drawLine(bc, tr, tr + Offset(-brLen, 0f), strokeWidth = 4f)
            drawLine(bc, tr, tr + Offset(0f, brLen), strokeWidth = 4f)
            val bl = Offset(cx - halfBox, cy + halfBox)
            drawLine(bc, bl, bl + Offset(brLen, 0f), strokeWidth = 4f)
            drawLine(bc, bl, bl + Offset(0f, -brLen), strokeWidth = 4f)
            val br = Offset(cx + halfBox, cy + halfBox)
            drawLine(bc, br, br + Offset(-brLen, 0f), strokeWidth = 4f)
            drawLine(bc, br, br + Offset(0f, -brLen), strokeWidth = 4f)

            drawCircle(CyanSecondary.copy(alpha = 0.85f), 15f, Offset(cx, cy), style = Stroke(1.8f))
            drawLine(CyanSecondary, Offset(cx - 25f, cy), Offset(cx - 7f, cy), strokeWidth = 2f)
            drawLine(CyanSecondary, Offset(cx + 7f, cy), Offset(cx + 25f, cy), strokeWidth = 2f)
            drawLine(CyanSecondary, Offset(cx, cy - 25f), Offset(cx, cy - 7f), strokeWidth = 2f)
            drawLine(CyanSecondary, Offset(cx, cy + 7f), Offset(cx, cy + 25f), strokeWidth = 2f)
            drawCircle(CopperPrimaryBright, 3f, Offset(cx, cy))
        }

        // Top HUD
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(SlateVoid.copy(alpha = 0.88f), Color.Transparent)))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = SlateSurface.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.8.dp, CyanSecondary.copy(alpha = 0.45f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Icon(Icons.Rounded.Radar, null, tint = CyanSecondary, modifier = Modifier.size(16.dp))
                        LtrMonoText(
                            text = String.format(Locale.US, "%.4f, %.4f · Z%d", state.mapCenterLat, state.mapCenterLon, zoom),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Surface(
                    color = SlateSurface.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(modifier = Modifier.padding(horizontal = 2.dp)) {
                        IconButton(
                            onClick = {
                                onSelectBasemap(
                                    if (state.mapBasemap == MapBasemap.SATELLITE) MapBasemap.TOPOGRAPHIC else MapBasemap.SATELLITE
                                )
                            },
                            modifier = Modifier.testTag("toggle_basemap_button")
                        ) {
                            Icon(
                                imageVector = if (state.mapBasemap == MapBasemap.SATELLITE) Icons.Rounded.Terrain else Icons.Rounded.Layers,
                                contentDescription = "تغییر نقشه پایه",
                                tint = CopperPrimaryBright,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onOpenServerSettings,
                            modifier = Modifier.testTag("open_server_settings_button")
                        ) {
                            Icon(
                                imageVector = if (state.serverConfig.isConfigured) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                                contentDescription = "تنظیمات سرور پردازش",
                                tint = if (state.serverConfig.isConfigured) EmeraldValid else CyanSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onOpenManualScanSheet,
                            modifier = Modifier.testTag("open_manual_coords_button")
                        ) {
                            Icon(Icons.Rounded.EditLocationAlt, contentDescription = "ورود مختصات دستی", tint = CyanSecondary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                FilterChip(
                    selected = true,
                    onClick = {
                        val nextW = when {
                            state.mapScanWidthMeters < 750.0 -> 1000.0
                            state.mapScanWidthMeters < 1250.0 -> 1500.0
                            state.mapScanWidthMeters < 2000.0 -> 2500.0
                            else -> 600.0
                        }
                        onSelectScanWidth(nextW)
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanSecondary.copy(alpha = 0.18f)
                    ),
                    label = { Text("کادر: ${state.mapScanWidthMeters.toInt()}m", color = CyanSecondary) },
                    modifier = Modifier.testTag("cycle_scan_width_chip")
                )
                HeritagePresets.sites.forEach { site ->
                    FilterChip(
                        selected = abs(state.mapCenterLat - site.lat) < 0.01 && abs(state.mapCenterLon - site.lon) < 0.01,
                        onClick = {
                            onMoveCamera(site.lat, site.lon, 15)
                            onSelectScanWidth(site.recommendedWidthMeters)
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SlateSurface.copy(alpha = 0.85f),
                            selectedContainerColor = CopperPrimary.copy(alpha = 0.25f)
                        ),
                        label = { Text(site.nameFa) }
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val mapScaleMeters = remember(state.mapCenterLat, zoom) {
                    val raw = SatelliteTileDataSource.metersPerPixel(state.mapCenterLat, zoom) * 140.0
                    when {
                        raw >= 2000 -> 2000
                        raw >= 1000 -> 1000
                        raw >= 500 -> 500
                        raw >= 250 -> 250
                        raw >= 100 -> 100
                        else -> 50
                    }
                }
                CartographicScalePill(
                    barLabel = if (mapScaleMeters >= 1000) "${mapScaleMeters / 1000} km" else "$mapScaleMeters m",
                    barWidthDp = 46.dp
                )
            }
        }

        // Right floating zoom/GPS buttons
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)
        ) {
            MapFloatingIconButton(Icons.Rounded.Add, "بزرگ‌نمایی", onClick = { onMoveCamera(state.mapCenterLat, state.mapCenterLon, zoom + 1) }, tag = "map_zoom_in")
            MapFloatingIconButton(Icons.Rounded.Remove, "کوچک‌نمایی", onClick = { onMoveCamera(state.mapCenterLat, state.mapCenterLon, zoom - 1) }, tag = "map_zoom_out")
            MapFloatingIconButton(
                Icons.Rounded.MyLocation, "موقعیت GPS", tint = CyanSecondary,
                onClick = {
                    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (fine || coarse) {
                        readCurrentGpsLocation(context)?.let { onMoveCamera(it.first, it.second, 16) }
                    } else {
                        locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                },
                tag = "map_gps_button"
            )
        }

        // Bottom Scan + Candidate Quick Access Dock
        Surface(
            color = SlateSurface.copy(alpha = 0.94f),
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                val survey = state.selectedSurvey
                if (survey != null && analysis != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ModeBadge(mode = survey.summary.mode, isSample = survey.summary.isSample)
                            Text("${state.candidates.size} کاندید", style = MaterialTheme.typography.labelMedium, color = CopperPrimaryBright)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = state.showOsmContext,
                                onClick = onToggleOsmContext,
                                label = { Text("OSM") }
                            )
                            FilterChip(
                                selected = state.showMapOverlay,
                                onClick = onToggleOverlay,
                                label = { Text(if (state.showMapOverlay) "لایه روشن" else "خاموش") }
                            )
                        }
                    }

                    // Candidate quick-open strip (tap to open full Candidate Evidence Card!)
                    if (state.candidates.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        ) {
                            state.candidates.take(8).forEach { cand ->
                                val col = when (cand.grade) {
                                    EvidenceGrade.STRONG -> EmeraldValid
                                    EvidenceGrade.MEDIUM -> AmberCaution
                                    EvidenceGrade.WEAK -> CoralAlert
                                }
                                FilterChip(
                                    selected = state.activeCandidateKey == cand.key,
                                    onClick = { onOpenCandidateCard(cand.key) },
                                    label = { Text("#${cand.numericId} ${cand.hypothesis.shortFa} · ${cand.grade.labelFa}", color = col) },
                                    modifier = Modifier.testTag("map_candidate_chip_${cand.numericId}")
                                )
                            }
                        }
                    }

                    if (state.showMapOverlay) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("شفافیت", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Slider(value = state.mapOverlayOpacity, onValueChange = onOverlayOpacityChange, valueRange = 0.15f..0.95f, modifier = Modifier.weight(1f))
                            LtrMonoText("${(state.mapOverlayOpacity * 100).toInt()}%", color = CyanSecondary)
                        }
                    }
                }

                if (state.scanFetchState.isLoading) {
                    LinearProgressIndicator(progress = { state.scanFetchState.progress.coerceIn(0.05f, 1f) }, color = CyanSecondary, modifier = Modifier.fillMaxWidth())
                    Text(state.scanFetchState.statusText, style = MaterialTheme.typography.bodySmall, color = CyanSecondary)
                }
                if (state.scanFetchState.errorMessage != null) {
                    Text(state.scanFetchState.errorMessage, style = MaterialTheme.typography.bodySmall, color = CoralAlert)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onScanCurrentCenter,
                        enabled = !state.scanFetchState.isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = CopperPrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.35f).height(48.dp).testTag("scan_map_center_button")
                    ) {
                        Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (state.scanFetchState.isLoading) "در حال پردازش…" else "غربالگری این محدوده", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpen3DBlock,
                        enabled = state.processedAnalysis != null,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CyanSecondary.copy(alpha = 0.7f)),
                        modifier = Modifier.weight(0.85f).height(48.dp).testTag("open_3d_block_button")
                    ) {
                        Icon(Icons.Rounded.ViewInAr, contentDescription = null, tint = CyanSecondary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("۳بعدی", color = CyanSecondary, maxLines = 1)
                    }
                }

                Text(
                    text = "Esri / OpenTopoMap · AWS Terrarium · OSM · Open-Meteo — کاندید بررسی میدانی (نه کشف تاییدشده)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                )
            }
        }
    }
}

@Composable
private fun MapFloatingIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDesc: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
    tag: String
) {
    Surface(color = SlateSurface.copy(alpha = 0.9f), shape = CircleShape, border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline)) {
        IconButton(onClick = onClick, modifier = Modifier.testTag(tag)) {
            Icon(imageVector = icon, contentDescription = contentDesc, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}

@SuppressLint("MissingPermission")
private fun readCurrentGpsLocation(context: Context): Pair<Double, Double>? {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
        val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull()
        if (loc != null) return loc.latitude to loc.longitude
    }
    return null
}
