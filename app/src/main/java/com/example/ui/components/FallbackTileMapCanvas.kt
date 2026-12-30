package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BookmarkedPoint
import com.example.data.model.EvidenceGrade
import com.example.data.model.GeoPoint
import com.example.data.model.MapBasemap
import com.example.data.model.ProcessedAnalysis
import com.example.data.model.ScreeningCandidate
import com.example.data.remote.SatelliteTileDataSource
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CopperPrimary
import com.example.ui.theme.CopperPrimaryBright
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldValid
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateVoid
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Native Jetpack Compose tile-map fallback used if WebGL or the MapLibre CDN is unavailable
 * or when running on software-emulated GPUs (SwiftShader).
 * Supports smooth drag, pinch-zoom, tap-to-select, bookmarks, polygon preview, HYBRID labels, and raster overlay.
 */
@Composable
fun FallbackTileMapCanvas(
    centerLat: Double,
    centerLon: Double,
    zoom: Int,
    basemap: MapBasemap,
    scanWidthMeters: Double,
    analysis: ProcessedAnalysis?,
    overlayBitmap: Bitmap?,
    showOverlay: Boolean,
    overlayOpacity: Float,
    showContours: Boolean,
    showAnomalies: Boolean,
    candidates: List<ScreeningCandidate>,
    bookmarks: List<BookmarkedPoint>,
    polygonPoints: List<GeoPoint>,
    selectedPoint: GeoPoint?,
    pulseProgress: Float,
    onPanByPixels: (Float, Float) -> Unit,
    onAdjustZoom: (Int) -> Unit,
    onTapPoint: (Double, Double) -> Unit,
    onLongPressPoint: (Double, Double) -> Unit,
    onCandidateClick: (String) -> Unit,
    onBookmarkClick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    var canvasWidthPx by remember { mutableIntStateOf(0) }
    var canvasHeightPx by remember { mutableIntStateOf(0) }
    var tileTick by remember { mutableIntStateOf(0) }
    var retryToken by remember { mutableIntStateOf(0) }
    var pendingTiles by remember { mutableIntStateOf(0) }
    var loadedTilesInView by remember { mutableIntStateOf(0) }
    var failedTilesInView by remember { mutableIntStateOf(0) }

    val latestLat by rememberUpdatedState(centerLat)
    val latestLon by rememberUpdatedState(centerLon)
    val latestZoom by rememberUpdatedState(zoom)
    val latestCandidates by rememberUpdatedState(candidates)
    val latestBookmarks by rememberUpdatedState(bookmarks)
    val latestShowOverlay by rememberUpdatedState(showOverlay)
    val latestShowAnomalies by rememberUpdatedState(showAnomalies)
    val latestOnPan by rememberUpdatedState(onPanByPixels)
    val latestOnZoom by rememberUpdatedState(onAdjustZoom)
    val latestOnTap by rememberUpdatedState(onTapPoint)
    val latestOnLongPress by rememberUpdatedState(onLongPressPoint)
    val latestOnCandidate by rememberUpdatedState(onCandidateClick)
    val latestOnBookmark by rememberUpdatedState(onBookmarkClick)

    val tileSizePx = 256.0
    val tileBasemap = if (basemap == MapBasemap.TOPOGRAPHIC) MapBasemap.TOPOGRAPHIC else MapBasemap.SATELLITE
    val showLabels = basemap == MapBasemap.HYBRID
    val centerTileX = SatelliteTileDataSource.lonToTileX(centerLon, zoom)
    val centerTileY = SatelliteTileDataSource.latToTileY(centerLat, zoom)
    val maxTileIndex = (1 shl zoom) - 1

    LaunchedEffect(
        centerTileX.toInt(),
        centerTileY.toInt(),
        zoom,
        tileBasemap,
        showLabels,
        canvasWidthPx,
        canvasHeightPx,
        retryToken
    ) {
        if (canvasWidthPx <= 0 || canvasHeightPx <= 0) return@LaunchedEffect
        val halfTilesX = (canvasWidthPx / tileSizePx / 2.0) + 1.0
        val halfTilesY = (canvasHeightPx / tileSizePx / 2.0) + 1.0
        val txStart = floor(centerTileX - halfTilesX).toInt()
        val txEnd = ceil(centerTileX + halfTilesX).toInt()
        val tyStart = floor(centerTileY - halfTilesY).toInt().coerceAtLeast(0)
        val tyEnd = ceil(centerTileY + halfTilesY).toInt().coerceAtMost(maxTileIndex)
        var initialCached = 0
        var toFetch = 0
        for (ty in tyStart..tyEnd) {
            for (tx in txStart..txEnd) {
                if (SatelliteTileDataSource.getCachedTile(tileBasemap, zoom, tx, ty) != null) {
                    initialCached++
                } else {
                    toFetch++
                }
            }
        }
        loadedTilesInView = initialCached
        failedTilesInView = 0
        pendingTiles = toFetch
        for (ty in tyStart..tyEnd) {
            for (tx in txStart..txEnd) {
                if (SatelliteTileDataSource.getCachedTile(tileBasemap, zoom, tx, ty) == null) {
                    launch {
                        val bmp = SatelliteTileDataSource.fetchTile(tileBasemap, zoom, tx, ty)
                        pendingTiles = (pendingTiles - 1).coerceAtLeast(0)
                        if (bmp != null) {
                            loadedTilesInView++
                            tileTick++
                        } else {
                            failedTilesInView++
                        }
                    }
                }
                if (showLabels && SatelliteTileDataSource.getCachedLabelsTile(zoom, tx, ty) == null) {
                    launch {
                        if (SatelliteTileDataSource.fetchLabelsTile(zoom, tx, ty) != null) {
                            tileTick++
                        }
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
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset ->
                            val curZ = latestZoom
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val ctx = SatelliteTileDataSource.lonToTileX(latestLon, curZ)
                            val cty = SatelliteTileDataSource.latToTileY(latestLat, curZ)
                            val hitR = 26.dp.toPx()

                            if (latestShowOverlay && latestShowAnomalies) {
                                latestCandidates.firstOrNull { c ->
                                    val px = (cx + (SatelliteTileDataSource.lonToTileX(c.lon, curZ) - ctx) * tileSizePx).toFloat()
                                    val py = (cy + (SatelliteTileDataSource.latToTileY(c.lat, curZ) - cty) * tileSizePx).toFloat()
                                    hypot(offset.x - px, offset.y - py) <= hitR
                                }?.let { latestOnCandidate(it.key); return@detectTapGestures }
                            }

                            latestBookmarks.firstOrNull { b ->
                                val px = (cx + (SatelliteTileDataSource.lonToTileX(b.lon, curZ) - ctx) * tileSizePx).toFloat()
                                val py = (cy + (SatelliteTileDataSource.latToTileY(b.lat, curZ) - cty) * tileSizePx).toFloat()
                                hypot(offset.x - px, offset.y - py) <= hitR
                            }?.let { latestOnBookmark(it.id); return@detectTapGestures }

                            val lat = SatelliteTileDataSource.tileYToLat(cty + (offset.y - cy) / tileSizePx, curZ)
                            val lon = SatelliteTileDataSource.tileXToLon(ctx + (offset.x - cx) / tileSizePx, curZ)
                            latestOnTap(lat, lon)
                        },
                        onLongPress = { offset ->
                            val curZ = latestZoom
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val ctx = SatelliteTileDataSource.lonToTileX(latestLon, curZ)
                            val cty = SatelliteTileDataSource.latToTileY(latestLat, curZ)
                            val lat = SatelliteTileDataSource.tileYToLat(cty + (offset.y - cy) / tileSizePx, curZ)
                            val lon = SatelliteTileDataSource.tileXToLon(ctx + (offset.x - cx) / tileSizePx, curZ)
                            latestOnLongPress(lat, lon)
                        }
                    )
                }
                .pointerInput(Unit) {
                    var zoomAccum = 1f
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        if (pan.x != 0f || pan.y != 0f) latestOnPan(pan.x, pan.y)
                        if (zoomChange != 1f) {
                            zoomAccum *= zoomChange
                            when {
                                zoomAccum >= 1.45f -> { latestOnZoom(1); zoomAccum = 1f }
                                zoomAccum <= 0.68f -> { latestOnZoom(-1); zoomAccum = 1f }
                            }
                        }
                    }
                }
                .testTag("fallback_map_canvas")
        ) {
            @Suppress("UNUSED_EXPRESSION")
            tileTick
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f

            val halfTilesX = (w / tileSizePx / 2.0) + 1.0
            val halfTilesY = (h / tileSizePx / 2.0) + 1.0
            for (ty in floor(centerTileY - halfTilesY).toInt().coerceAtLeast(0)..ceil(centerTileY + halfTilesY).toInt().coerceAtMost(maxTileIndex)) {
                for (tx in floor(centerTileX - halfTilesX).toInt()..ceil(centerTileX + halfTilesX).toInt()) {
                    val bmp = SatelliteTileDataSource.getCachedTile(tileBasemap, zoom, tx, ty)
                    val left = (cx + (tx - centerTileX) * tileSizePx).roundToInt()
                    val top = (cy + (ty - centerTileY) * tileSizePx).roundToInt()
                    if (bmp != null) {
                        drawImage(bmp.asImageBitmap(), dstOffset = IntOffset(left, top), dstSize = IntSize(258, 258))
                    } else {
                        drawRect(Color(0xFF0D1622), Offset(left.toFloat(), top.toFloat()), Size(256f, 256f))
                        drawRect(CyanSecondary.copy(alpha = 0.08f), Offset(left.toFloat(), top.toFloat()), Size(256f, 256f), style = Stroke(1f))
                    }
                    if (showLabels) {
                        SatelliteTileDataSource.getCachedLabelsTile(zoom, tx, ty)?.let { lblBmp ->
                            drawImage(lblBmp.asImageBitmap(), dstOffset = IntOffset(left, top), dstSize = IntSize(258, 258))
                        }
                    }
                }
            }

            fun geoToScreen(lat: Double, lon: Double): Offset {
                val tx = SatelliteTileDataSource.lonToTileX(lon, zoom)
                val ty = SatelliteTileDataSource.latToTileY(lat, zoom)
            return Offset((cx + (tx - centerTileX) * tileSizePx).toFloat(), (cy + (ty - centerTileY) * tileSizePx).toFloat())
        }

        if (analysis != null && showOverlay) {
            val b = analysis.rawGrid.bounds
            val tl = geoToScreen(b.maxLat, b.minLon)
            val br = geoToScreen(b.minLat, b.maxLon)
            val rw = (br.x - tl.x).coerceAtLeast(1f)
            val rh = (br.y - tl.y).coerceAtLeast(1f)
            overlayBitmap?.let { bmp ->
                drawImage(bmp.asImageBitmap(), dstOffset = IntOffset(tl.x.roundToInt(), tl.y.roundToInt()), dstSize = IntSize(rw.roundToInt().coerceAtLeast(1), rh.roundToInt().coerceAtLeast(1)), alpha = overlayOpacity)
            }
            if (showContours) {
                for (seg in analysis.contours) {
                    drawLine(if (seg.isMajor) Color.White.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.22f), Offset(tl.x + seg.x1 * rw, tl.y + seg.y1 * rh), Offset(tl.x + seg.x2 * rw, tl.y + seg.y2 * rh), if (seg.isMajor) 1.5f else 0.85f)
                }
            }
            if (showAnomalies) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                for (chain in analysis.qanatChains) {
                    for (i in 0 until chain.points.size - 1) {
                        val p1 = geoToScreen(chain.points[i].first, chain.points[i].second)
                        val p2 = geoToScreen(chain.points[i + 1].first, chain.points[i + 1].second)
                        drawLine(CopperPrimaryBright, p1, p2, strokeWidth = 3f, pathEffect = dash)
                    }
                }
                for (cand in candidates) {
                    val pt = geoToScreen(cand.lat, cand.lon)
                    val col = when (cand.grade) {
                        EvidenceGrade.STRONG -> EmeraldValid
                        EvidenceGrade.MEDIUM -> AmberCaution
                        EvidenceGrade.WEAK -> CoralAlert
                    }
                    drawCircle(col.copy(alpha = (1f - pulseProgress) * 0.45f), 13f + pulseProgress * 18f, pt, style = Stroke(2f))
                    drawCircle(Color(0xFF060B12).copy(alpha = 0.9f), 12f, pt)
                    drawCircle(col, 11f, pt, style = Stroke(2f))
                    val lbl = textMeasurer.measure(cand.numericId.toString(), TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White))
                    drawText(lbl, topLeft = Offset(pt.x - lbl.size.width / 2f, pt.y - lbl.size.height / 2f))
                }
            }
            drawRect(CyanSecondary.copy(alpha = 0.85f), tl, Size(rw, rh), style = Stroke(2f))
        }

        if (polygonPoints.isNotEmpty()) {
            val path = Path()
            polygonPoints.forEachIndexed { idx, p ->
                val s = geoToScreen(p.lat, p.lon)
                if (idx == 0) path.moveTo(s.x, s.y) else path.lineTo(s.x, s.y)
            }
            if (polygonPoints.size >= 3) {
                path.close()
                drawPath(path, CopperPrimary.copy(alpha = 0.22f))
            }
            drawPath(path, CopperPrimaryBright, style = Stroke(2.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)))
            polygonPoints.forEachIndexed { idx, p ->
                val s = geoToScreen(p.lat, p.lon)
                drawCircle(SlateVoid, 9f, s)
                drawCircle(CopperPrimaryBright, 8f, s, style = Stroke(2f))
                val lbl = textMeasurer.measure((idx + 1).toString(), TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 8.sp, fontWeight = FontWeight.Bold, color = CopperPrimaryBright))
                drawText(lbl, topLeft = Offset(s.x - lbl.size.width / 2f, s.y - lbl.size.height / 2f))
            }
        }

        for (bm in bookmarks) {
            val pt = geoToScreen(bm.lat, bm.lon)
            drawCircle(Color(bm.category.colorHex), 8f, pt)
            drawCircle(Color.White, 8f, pt, style = Stroke(2f))
        }

        selectedPoint?.let { sp ->
            val pt = geoToScreen(sp.lat, sp.lon)
            drawCircle(CyanSecondary.copy(alpha = 0.25f), 14f, pt)
            drawCircle(CyanSecondary, 9f, pt, style = Stroke(2.4f))
            drawCircle(CopperPrimaryBright, 3.5f, pt)
        }

        val mPerPx = SatelliteTileDataSource.metersPerPixel(centerLat, zoom).coerceAtLeast(0.5)
        val boxPx = (scanWidthMeters / mPerPx).toFloat().coerceIn(36f, w * 0.85f)
        val halfBox = boxPx / 2f
        val bc = CopperPrimaryBright.copy(alpha = 0.5f)
        drawRect(bc, Offset(cx - halfBox, cy - halfBox), Size(boxPx, boxPx), style = Stroke(1.2f))
        drawCircle(CyanSecondary, 11f, Offset(cx, cy), style = Stroke(1.5f))
        drawCircle(CopperPrimaryBright, 2.5f, Offset(cx, cy))
        }

        if (loadedTilesInView == 0 && pendingTiles > 0) {
            Surface(
                color = SlateSurface.copy(alpha = 0.88f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.6.dp, CyanSecondary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 140.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    CircularProgressIndicator(
                        color = CyanSecondary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "در حال دریافت تصاویر ماهواره‌ای…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        } else if (loadedTilesInView == 0 && failedTilesInView > 0 && pendingTiles == 0) {
            Surface(
                color = SlateSurface.copy(alpha = 0.92f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.7.dp, CoralAlert.copy(alpha = 0.55f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 140.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "عدم دریافت تایل‌های نقشه (اینترنت یا پراکسی را بررسی کنید).",
                        style = MaterialTheme.typography.labelSmall,
                        color = CoralAlert
                    )
                    TextButton(onClick = { retryToken++ }) {
                        Text(
                            text = "تلاش مجدد",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanSecondary
                        )
                    }
                }
            }
        }
    }
}
