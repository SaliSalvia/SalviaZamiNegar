package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.EditLocationAlt
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.VpnKey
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.HeritagePresets
import com.example.data.model.AnalysisLayer
import com.example.data.model.BookmarkedPoint
import com.example.data.model.DrawToolMode
import com.example.data.model.EvidenceGrade
import com.example.data.model.GeoPoint
import com.example.data.model.MapBasemap
import com.example.data.model.PlaceSearchResult
import com.example.data.model.ScalarGrid
import com.example.data.remote.SatelliteTileDataSource
import com.example.domain.ScientificColormaps
import com.example.ui.MainUiState
import com.example.ui.components.CartographicScalePill
import com.example.ui.components.FallbackTileMapCanvas
import com.example.ui.components.LtrMonoText
import com.example.ui.components.MapLibre3DView
import com.example.ui.components.ModeBadge
import com.example.ui.components.glassSheen
import com.example.ui.components.reticleCorners
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CopperPrimary
import com.example.ui.theme.CopperPrimaryBright
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldValid
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateVoid
import java.util.Locale
import kotlin.math.abs

@Composable
fun MapExplorerScreen(
    state: MainUiState,
    bookmarks: List<BookmarkedPoint>,
    onMoveCamera: (Double, Double, Int) -> Unit,
    onFlyCameraTo: (Double, Double, Double?, Double?, Double?) -> Unit,
    onPanByPixels: (Float, Float) -> Unit,
    onAdjustZoom: (Int) -> Unit,
    onMapLibreReady: () -> Unit,
    onMapLibreError: (String) -> Unit,
    onRetryMapLibre3D: () -> Unit,
    onMapLibreCameraChanged: (Double, Double, Double, Double, Double) -> Unit,
    onToggle3DPitch: () -> Unit,
    onTerrainExaggerationChange: (Float) -> Unit,
    onResetNorth: () -> Unit,
    onSelectBasemap: (MapBasemap) -> Unit,
    onSelectScanWidth: (Double) -> Unit,
    onOverlayOpacityChange: (Float) -> Unit,
    onToggleOverlay: () -> Unit,
    onToggleOsmContext: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onSelectSearchResult: (PlaceSearchResult) -> Unit,
    onClearSearch: () -> Unit,
    onMapTap: (Double, Double) -> Unit,
    onMapLongPress: (Double, Double) -> Unit,
    onRetryPointTelemetry: () -> Unit,
    onDismissPointCard: () -> Unit,
    onBookmarkSelectedPoint: () -> Unit,
    onScanSelectedPoint: () -> Unit,
    onSelectDrawMode: (DrawToolMode) -> Unit,
    onUndoPolygonVertex: () -> Unit,
    onClearPolygonDraft: () -> Unit,
    onAnalyzePolygon: () -> Unit,
    onOpenBookmarksSheet: () -> Unit,
    onBookmarkMarkerClick: (BookmarkedPoint) -> Unit,
    onOpenCandidateCard: (String) -> Unit,
    onOpenMapApiSettings: () -> Unit,
    onSwitchToFreeMap: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onScanCurrentCenter: () -> Unit,
    onOpenManualScanSheet: () -> Unit,
    onOpen3DBlock: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var showTerrainSlider by remember { mutableStateOf(false) }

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
            readCurrentGpsLocation(context)?.let { (lat, lon) ->
                onFlyCameraTo(lat, lon, 16.0, 52.0, null)
                onMapTap(lat, lon)
            }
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
                AnalysisLayer.LRM, AnalysisLayer.MSRM, AnalysisLayer.TPI,
                AnalysisLayer.S2_NDMI, AnalysisLayer.S2_SMTVI, AnalysisLayer.INSAR_VELOCITY
            )
        ) {
            val m = maxOf(abs(grid.minValue), abs(grid.maxValue)).coerceAtLeast(0.05f)
            -m to m
        } else {
            grid.minValue to grid.maxValue.coerceAtLeast(grid.minValue + 0.01f)
        }
        if (grid.rows <= 0 || grid.cols <= 0 || grid.values.size < grid.rows * grid.cols) return@remember null
        val span = (maxV - minV).coerceAtLeast(1e-5f)
        val bmp = Bitmap.createBitmap(grid.cols, grid.rows, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(grid.rows * grid.cols)
        for (i in pixels.indices) {
            val v = grid.values[i]
            val t = if (v.isFinite()) ((v - minV) / span).coerceIn(0f, 1f) else 0f
            pixels[i] = (if (state.activeLayer == AnalysisLayer.HILLSHADE) {
                ScientificColormaps.grayscaleShade(t)
            } else {
                ScientificColormaps.colorFor(t, state.colormap)
            }).toArgb()
        }
        bmp.setPixels(pixels, 0, grid.cols, 0, 0, grid.cols, grid.rows)
        bmp
    }

    val surveyOutlinePoints = remember(state.selectedSurvey, analysis) {
        val survey = state.selectedSurvey ?: return@remember emptyList()
        if (survey.polygonMask.size >= 3) {
            survey.polygonMask + survey.polygonMask.first()
        } else {
            val b = analysis?.rawGrid?.bounds ?: return@remember emptyList()
            listOf(
                GeoPoint(b.maxLat, b.minLon),
                GeoPoint(b.maxLat, b.maxLon),
                GeoPoint(b.minLat, b.maxLon),
                GeoPoint(b.minLat, b.minLon),
                GeoPoint(b.maxLat, b.minLon)
            )
        }
    }

    val zoom = state.mapZoom
    Box(modifier = modifier.fillMaxSize().background(SlateVoid)) {
        // Primary: Free real 3D WebGL terrain map (MapLibre GL JS + Esri Satellite + AWS Terrarium DEM)
        if (!state.mapLibreFailed) {
            MapLibre3DView(
                provider = state.mapApiConfig.provider,
                googleMapsApiKey = state.mapApiConfig.googleMapsApiKey,
                initialLat = state.mapCenterLat,
                initialLon = state.mapCenterLon,
                initialZoom = zoom.toDouble(),
                initialPitch = state.mapPitch.toDouble(),
                basemap = state.mapBasemap,
                is3DTerrainEnabled = state.is3DTerrainEnabled,
                terrainExaggeration = state.terrainExaggeration,
                allowSoftwareWebGL = state.allowSoftwareWebGL,
                cameraCommand = state.cameraCommand,
                overlayBitmap = overlayBitmap,
                overlayBounds = analysis?.rawGrid?.bounds,
                showOverlay = state.showMapOverlay,
                overlayOpacity = state.mapOverlayOpacity,
                surveyOutlinePoints = surveyOutlinePoints,
                polygonDraftPoints = state.polygonDraftPoints,
                polygonClosed = state.polygonDraftPoints.size >= 3,
                selectedPoint = state.selectedMapPoint,
                candidates = state.candidates,
                showCandidates = state.showAnomalies,
                qanatChains = analysis?.qanatChains.orEmpty(),
                osmFeatures = state.selectedSurvey?.osmFeatures.orEmpty(),
                showOsmContext = state.showOsmContext,
                bookmarks = bookmarks,
                onMapReady = onMapLibreReady,
                onMapError = onMapLibreError,
                onMapTap = { lat, lon ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onMapTap(lat, lon)
                },
                onMapLongPress = { lat, lon ->
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onMapLongPress(lat, lon)
                },
                onCameraChanged = onMapLibreCameraChanged,
                onCandidateClick = { key ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenCandidateCard(key)
                },
                onBookmarkClick = { id ->
                    bookmarks.firstOrNull { it.id == id }?.let { onBookmarkMarkerClick(it) }
                },
                modifier = Modifier.fillMaxSize().testTag("maplibre_3d_view")
            )
        } else {
            FallbackTileMapCanvas(
                centerLat = state.mapCenterLat,
                centerLon = state.mapCenterLon,
                zoom = zoom,
                basemap = state.mapBasemap,
                scanWidthMeters = state.mapScanWidthMeters,
                analysis = analysis,
                overlayBitmap = overlayBitmap,
                showOverlay = state.showMapOverlay,
                overlayOpacity = state.mapOverlayOpacity,
                showContours = state.showContours,
                showAnomalies = state.showAnomalies,
                candidates = state.candidates,
                bookmarks = bookmarks,
                polygonPoints = state.polygonDraftPoints,
                selectedPoint = state.selectedMapPoint,
                pulseProgress = pulseProgress,
                onPanByPixels = onPanByPixels,
                onAdjustZoom = onAdjustZoom,
                onTapPoint = { lat, lon ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onMapTap(lat, lon)
                },
                onLongPressPoint = { lat, lon ->
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onMapLongPress(lat, lon)
                },
                onCandidateClick = onOpenCandidateCard,
                onBookmarkClick = { id ->
                    bookmarks.firstOrNull { it.id == id }?.let { onBookmarkMarkerClick(it) }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top HUD: Free Search Bar + Basemap/Presets/Scale
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(SlateVoid.copy(alpha = 0.86f), Color.Transparent)))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MapSearchBar(
                    query = state.searchQuery,
                    results = state.searchResults,
                    isSearching = state.isSearching,
                    errorMessage = state.searchError,
                    onQueryChange = onSearchQueryChange,
                    onSubmitSearch = onSubmitSearch,
                    onSelectResult = onSelectSearchResult,
                    onClear = onClearSearch,
                    modifier = Modifier.weight(1f)
                )
            }

            if (state.mapLibreFailed) {
                val gmapErr = state.mapApiConfig.useGoogleMaps
                Surface(
                    color = (if (gmapErr) CoralAlert else AmberCaution).copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.6.dp, (if (gmapErr) CoralAlert else AmberCaution).copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (gmapErr) {
                                state.mapEngineError?.ifBlank { "خطای کلید Google Maps — کلید را بررسی کنید." }
                                    ?: "خطای کلید Google Maps — کلید را بررسی کنید."
                            } else {
                                "حالت نقشه پرسرعت دوبعدی فعال است (Esri · سازگار با این دستگاه)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (gmapErr) CoralAlert else AmberCaution,
                            modifier = Modifier.weight(1f)
                        )
                        if (gmapErr) {
                            TextButton(onClick = onOpenMapApiSettings) {
                                Text("ویرایش کلید", color = CoralAlert, style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(onClick = onSwitchToFreeMap) {
                                Text("رایگان", color = CyanSecondary, style = MaterialTheme.typography.labelSmall)
                            }
                        } else {
                            TextButton(onClick = onRetryMapLibre3D) {
                                Icon(Icons.Rounded.Refresh, null, tint = AmberCaution, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("تلاش ۳بعدی", color = AmberCaution, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            // Basemap selector + Scan Width + Presets
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                MapBasemap.entries.forEach { bm ->
                    FilterChip(
                        selected = state.mapBasemap == bm,
                        onClick = { onSelectBasemap(bm) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SlateSurface.copy(alpha = 0.85f),
                            selectedContainerColor = CopperPrimary.copy(alpha = 0.28f)
                        ),
                        label = {
                            Text(
                                bm.labelFa,
                                color = if (state.mapBasemap == bm) CopperPrimaryBright else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        modifier = Modifier.testTag("basemap_${bm.name.lowercase()}")
                    )
                }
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
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = CyanSecondary.copy(alpha = 0.18f)),
                    label = { Text("کادر: ${state.mapScanWidthMeters.toInt()}m", color = CyanSecondary) },
                    modifier = Modifier.testTag("cycle_scan_width_chip")
                )
                HeritagePresets.sites.forEach { site ->
                    FilterChip(
                        selected = abs(state.mapCenterLat - site.lat) < 0.01 && abs(state.mapCenterLon - site.lon) < 0.01,
                        onClick = {
                            onFlyCameraTo(site.lat, site.lon, 15.0, 54.0, null)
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

            // Coords + Scale + 3D pitch badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = SlateSurface.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(0.6.dp, CyanSecondary.copy(alpha = 0.35f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        LtrMonoText(
                            text = String.format(Locale.US, "%.4f, %.4f · Z%d", state.mapCenterLat, state.mapCenterLon, zoom),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (!state.mapLibreFailed) {
                            LtrMonoText(text = "${state.mapPitch.toInt()}°", color = CopperPrimaryBright)
                        }
                    }
                }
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
                    barWidthDp = 44.dp
                )
            }
        }

        // Right floating control rail: 2D/3D tilt, Compass, Terrain exaggeration, Draw, Bookmarks, Zoom, GPS, Settings
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 10.dp)
        ) {
            if (!state.mapLibreFailed) {
                Surface(
                    color = if (state.mapPitch >= 20f) CopperPrimary.copy(alpha = 0.9f) else SlateSurface.copy(alpha = 0.92f),
                    shape = CircleShape,
                    border = BorderStroke(0.9.dp, if (state.mapPitch >= 20f) CopperPrimaryBright else SlateOutline)
                ) {
                    IconButton(
                        onClick = onToggle3DPitch,
                        modifier = Modifier.testTag("toggle_3d_pitch_button")
                    ) {
                        Text(
                            text = if (state.mapPitch >= 20f) "3D" else "2D",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = if (state.mapPitch >= 20f) SlateVoid else CyanSecondary
                        )
                    }
                }

                MapFloatingButton(
                    icon = Icons.Rounded.Explore,
                    contentDesc = "بازگشت به شمال",
                    tint = if (abs(state.mapBearing) > 2f) CopperPrimaryBright else MaterialTheme.colorScheme.onSurface,
                    onClick = onResetNorth,
                    tag = "map_compass_button",
                    iconModifier = Modifier.rotate(-state.mapBearing)
                )

                if (!state.mapApiConfig.useGoogleMaps) {
                    MapFloatingButton(
                        icon = Icons.Rounded.Terrain,
                        contentDesc = "اغراق ارتفاع ۳بعدی",
                        tint = if (showTerrainSlider) CopperPrimaryBright else CyanSecondary,
                        onClick = { showTerrainSlider = !showTerrainSlider },
                        tag = "terrain_exaggeration_button"
                    )
                }
            }

            MapFloatingButton(
                icon = Icons.Rounded.Draw,
                contentDesc = "رسم محدوده چندضلعی",
                tint = if (state.drawToolMode == DrawToolMode.POLYGON) CopperPrimaryBright else MaterialTheme.colorScheme.onSurface,
                containerColor = if (state.drawToolMode == DrawToolMode.POLYGON) CopperPrimary.copy(alpha = 0.28f) else SlateSurface.copy(alpha = 0.92f),
                onClick = {
                    val next = if (state.drawToolMode == DrawToolMode.POLYGON) DrawToolMode.NONE else DrawToolMode.POLYGON
                    onSelectDrawMode(next)
                },
                tag = "toggle_draw_polygon_button"
            )

            MapFloatingButton(
                icon = Icons.Rounded.Bookmark,
                contentDesc = "نقاط نشانه‌گذاری‌شده",
                tint = if (bookmarks.isNotEmpty()) CopperPrimaryBright else MaterialTheme.colorScheme.onSurface,
                onClick = onOpenBookmarksSheet,
                tag = "open_bookmarks_button"
            )

            MapFloatingButton(Icons.Rounded.Add, "بزرگ‌نمایی", onClick = { onAdjustZoom(1) }, tag = "map_zoom_in")
            MapFloatingButton(Icons.Rounded.Remove, "کوچک‌نمایی", onClick = { onAdjustZoom(-1) }, tag = "map_zoom_out")
            MapFloatingButton(
                icon = Icons.Rounded.MyLocation,
                contentDesc = "موقعیت GPS",
                tint = CyanSecondary,
                onClick = {
                    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (fine || coarse) {
                        readCurrentGpsLocation(context)?.let { (lat, lon) ->
                            onFlyCameraTo(lat, lon, 16.0, 52.0, null)
                            onMapTap(lat, lon)
                        }
                    } else {
                        locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                },
                tag = "map_gps_button"
            )
            MapFloatingButton(Icons.Rounded.EditLocationAlt, "ورود مختصات دستی", tint = CyanSecondary, onClick = onOpenManualScanSheet, tag = "open_manual_coords_button")
            MapFloatingButton(
                icon = Icons.Rounded.VpnKey,
                contentDesc = "کلید نقشه (Maps API)",
                tint = if (state.mapApiConfig.useGoogleMaps) EmeraldValid else CopperPrimaryBright,
                containerColor = if (state.mapApiConfig.useGoogleMaps) EmeraldValid.copy(alpha = 0.18f) else SlateSurface.copy(alpha = 0.92f),
                onClick = onOpenMapApiSettings,
                tag = "open_map_api_settings_button"
            )
            MapFloatingButton(
                icon = if (state.serverConfig.isConfigured) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                contentDesc = "تنظیمات سرور پردازش",
                tint = if (state.serverConfig.isConfigured) EmeraldValid else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onOpenServerSettings,
                tag = "open_server_settings_button"
            )
        }

        // Optional inline terrain exaggeration popover
        AnimatedVisibility(
            visible = showTerrainSlider && !state.mapLibreFailed && !state.mapApiConfig.useGoogleMaps,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 12.dp)
        ) {
            Surface(
                color = SlateSurface.copy(alpha = 0.94f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.8.dp, CopperPrimary.copy(alpha = 0.5f)),
                modifier = Modifier.width(200.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("برجستگی ۳بعدی", style = MaterialTheme.typography.labelSmall)
                        LtrMonoText(String.format(Locale.US, "%.1f×", state.terrainExaggeration), color = CopperPrimaryBright)
                    }
                    Slider(
                        value = state.terrainExaggeration,
                        onValueChange = onTerrainExaggerationChange,
                        valueRange = 0.8f..3.0f
                    )
                }
            }
        }

        // Bottom Dock: switches smoothly between Point Telemetry, Polygon Draw Bar, or Main Scan Dock
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            if (state.scanFetchState.isLoading) {
                Surface(
                    color = SlateSurface.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.8.dp, CyanSecondary.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(progress = { state.scanFetchState.progress.coerceIn(0.05f, 1f) }, color = CyanSecondary, modifier = Modifier.fillMaxWidth())
                        Text(state.scanFetchState.statusText, style = MaterialTheme.typography.bodySmall, color = CyanSecondary)
                    }
                }
            }
            state.scanFetchState.errorMessage?.let { err ->
                Surface(
                    color = SlateSurface.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.8.dp, CoralAlert.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(err, style = MaterialTheme.typography.bodySmall, color = CoralAlert, modifier = Modifier.padding(10.dp))
                }
            }

            when {
                state.drawToolMode == DrawToolMode.POLYGON -> {
                    PolygonDrawBar(
                        mode = state.drawToolMode,
                        pointCount = state.polygonDraftPoints.size,
                        areaSqM = state.polygonAreaSqM,
                        perimeterM = state.polygonPerimeterM,
                        isScanning = state.scanFetchState.isLoading,
                        onSelectMode = onSelectDrawMode,
                        onUndo = onUndoPolygonVertex,
                        onClear = onClearPolygonDraft,
                        onAnalyzePolygon = onAnalyzePolygon,
                        onExit = { onSelectDrawMode(DrawToolMode.NONE) }
                    )
                }

                state.selectedMapPoint != null -> {
                    PointTelemetryCard(
                        point = state.selectedMapPoint,
                        telemetry = state.selectedPointTelemetry,
                        isLoading = state.isFetchingPointTelemetry,
                        errorMessage = state.pointTelemetryError,
                        onRetry = onRetryPointTelemetry,
                        onBookmark = onBookmarkSelectedPoint,
                        onScanAround = onScanSelectedPoint,
                        onDismiss = onDismissPointCard
                    )
                }

                else -> {
                    Surface(
                        color = SlateSurface.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(0.8.dp, CyanSecondary.copy(alpha = 0.34f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier
                                .glassSheen(accentGlow = CyanSecondary.copy(alpha = 0.08f), secondaryGlow = CopperPrimary.copy(alpha = 0.06f))
                                .reticleCorners(color = CyanSecondary.copy(alpha = 0.38f), cornerLength = 10.dp)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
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
                                        FilterChip(selected = state.showOsmContext, onClick = onToggleOsmContext, label = { Text("OSM") })
                                        FilterChip(
                                            selected = state.showMapOverlay,
                                            onClick = onToggleOverlay,
                                            leadingIcon = { Icon(Icons.Rounded.Layers, null, modifier = Modifier.size(16.dp)) },
                                            label = { Text(if (state.showMapOverlay) "لایه روشن" else "خاموش") }
                                        )
                                    }
                                }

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
                                                label = { Text("#${cand.numericId} ${cand.hypothesis.shortFa} · ${cand.confidenceScore}%", color = col) },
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

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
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
                                    Text("مقطع ۳بعدی", color = CyanSecondary, maxLines = 1)
                                }
                            }

                            Text(
                                text = if (state.mapApiConfig.useGoogleMaps) {
                                    "Google Maps (کلید شخصی فعال) · AWS Terrarium DEM · Nominatim"
                                } else {
                                    "MapLibre 3D · Esri · OpenTopoMap · AWS Terrarium · Nominatim (رایگان)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapFloatingButton(
    icon: ImageVector,
    contentDesc: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    containerColor: Color = SlateSurface.copy(alpha = 0.84f),
    onClick: () -> Unit,
    tag: String,
    iconModifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        shape = CircleShape,
        border = BorderStroke(0.9.dp, CyanSecondary.copy(alpha = 0.28f))
    ) {
        IconButton(onClick = onClick, modifier = Modifier.testTag(tag)) {
            Icon(imageVector = icon, contentDescription = contentDesc, tint = tint, modifier = iconModifier.size(20.dp))
        }
    }
}

@SuppressLint("MissingPermission")
private fun readCurrentGpsLocation(context: Context): Pair<Double, Double>? {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
        val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull()
        if (loc != null && loc.latitude.isFinite() && loc.longitude.isFinite()) {
            return loc.latitude to loc.longitude
        }
    }
    return null
}
