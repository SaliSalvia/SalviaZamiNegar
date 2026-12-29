package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.BookmarkedPoint
import com.example.data.model.EvidenceGrade
import com.example.data.model.GeoBounds
import com.example.data.model.GeoPoint
import com.example.data.model.MapBasemap
import com.example.data.model.OsmContextFeature
import com.example.data.model.QanatChain
import com.example.data.model.ScreeningCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

data class CameraCommand(
    val seq: Long,
    val lat: Double,
    val lon: Double,
    val zoom: Double? = null,
    val pitch: Double? = null,
    val bearing: Double? = null,
    val kind: CameraCommandKind = CameraCommandKind.FLY_TO
)

enum class CameraCommandKind {
    FLY_TO,
    SET_PITCH,
    RESET_NORTH,
    ZOOM_IN,
    ZOOM_OUT
}

private class ZeminJsBridge(
    private val mainHandler: Handler,
    private val onReady: () -> Unit,
    private val onError: (String) -> Unit,
    private val onTap: (Double, Double) -> Unit,
    private val onLongPress: (Double, Double) -> Unit,
    private val onCamera: (Double, Double, Double, Double, Double) -> Unit,
    private val onCandidateClick: (String) -> Unit,
    private val onBookmarkClick: (Long) -> Unit
) {
    @JavascriptInterface
    fun onMapReady() {
        mainHandler.post { onReady() }
    }

    @JavascriptInterface
    fun onMapError(message: String) {
        mainHandler.post { onError(message) }
    }

    @JavascriptInterface
    fun onMapTap(lat: Double, lon: Double) {
        mainHandler.post { onTap(lat, lon) }
    }

    @JavascriptInterface
    fun onMapLongPress(lat: Double, lon: Double) {
        mainHandler.post { onLongPress(lat, lon) }
    }

    @JavascriptInterface
    fun onCameraChanged(lat: Double, lon: Double, zoom: Double, pitch: Double, bearing: Double) {
        mainHandler.post { onCamera(lat, lon, zoom, pitch, bearing) }
    }

    @JavascriptInterface
    fun onCandidateClick(key: String) {
        mainHandler.post { onCandidateClick(key) }
    }

    @JavascriptInterface
    fun onBookmarkClick(id: Long) {
        mainHandler.post { onBookmarkClick(id) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MapLibre3DView(
    basemap: MapBasemap,
    is3DTerrainEnabled: Boolean,
    terrainExaggeration: Float,
    cameraCommand: CameraCommand?,
    overlayBitmap: Bitmap?,
    overlayBounds: GeoBounds?,
    showOverlay: Boolean,
    overlayOpacity: Float,
    surveyOutlinePoints: List<GeoPoint>,
    polygonDraftPoints: List<GeoPoint>,
    polygonClosed: Boolean,
    selectedPoint: GeoPoint?,
    candidates: List<ScreeningCandidate>,
    showCandidates: Boolean,
    qanatChains: List<QanatChain>,
    osmFeatures: List<OsmContextFeature>,
    showOsmContext: Boolean,
    bookmarks: List<BookmarkedPoint>,
    onMapReady: () -> Unit,
    onMapError: (String) -> Unit,
    onMapTap: (Double, Double) -> Unit,
    onMapLongPress: (Double, Double) -> Unit,
    onCameraChanged: (Double, Double, Double, Double, Double) -> Unit,
    onCandidateClick: (String) -> Unit,
    onBookmarkClick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnReady by rememberUpdatedState(onMapReady)
    val latestOnError by rememberUpdatedState(onMapError)
    val latestOnTap by rememberUpdatedState(onMapTap)
    val latestOnLongPress by rememberUpdatedState(onMapLongPress)
    val latestOnCamera by rememberUpdatedState(onCameraChanged)
    val latestOnCandidate by rememberUpdatedState(onCandidateClick)
    val latestOnBookmark by rememberUpdatedState(onBookmarkClick)

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isJsReady by remember { mutableStateOf(false) }

    // Pre-encode scientific raster overlay off the main thread only when the bitmap changes
    var overlayDataUrl by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(overlayBitmap) {
        if (overlayBitmap == null) {
            overlayDataUrl = null
        } else {
            overlayDataUrl = withContext(Dispatchers.Default) {
                runCatching {
                    val out = ByteArrayOutputStream()
                    overlayBitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
                    "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                }.getOrNull()
            }
        }
    }

    fun execJs(script: String) {
        webViewRef?.evaluateJavascript(script, null)
    }

    LaunchedEffect(isJsReady, basemap) {
        if (isJsReady) execJs("window.ZeminMap && window.ZeminMap.setBasemap(${JSONObject.quote(basemap.name)});")
    }

    LaunchedEffect(isJsReady, is3DTerrainEnabled, terrainExaggeration) {
        if (isJsReady) execJs("window.ZeminMap && window.ZeminMap.setTerrain($is3DTerrainEnabled, $terrainExaggeration);")
    }

    LaunchedEffect(isJsReady, cameraCommand?.seq) {
        val cmd = cameraCommand ?: return@LaunchedEffect
        if (!isJsReady) return@LaunchedEffect
        when (cmd.kind) {
            CameraCommandKind.FLY_TO -> {
                val z = cmd.zoom?.toString() ?: "null"
                val p = cmd.pitch?.toString() ?: "null"
                val b = cmd.bearing?.toString() ?: "null"
                execJs("window.ZeminMap && window.ZeminMap.flyTo(${cmd.lat}, ${cmd.lon}, $z, $p, $b);")
            }
            CameraCommandKind.SET_PITCH -> execJs("window.ZeminMap && window.ZeminMap.setPitch(${cmd.pitch ?: 0.0});")
            CameraCommandKind.RESET_NORTH -> execJs("window.ZeminMap && window.ZeminMap.resetNorth();")
            CameraCommandKind.ZOOM_IN -> execJs("window.ZeminMap && window.ZeminMap.zoomBy(1.0);")
            CameraCommandKind.ZOOM_OUT -> execJs("window.ZeminMap && window.ZeminMap.zoomBy(-1.0);")
        }
    }

    LaunchedEffect(isJsReady, overlayDataUrl, overlayBounds, showOverlay, overlayOpacity) {
        if (!isJsReady) return@LaunchedEffect
        val b = overlayBounds
        val url = overlayDataUrl
        if (b != null && url != null && showOverlay) {
            execJs(
                "window.ZeminMap && window.ZeminMap.setRasterOverlay(${JSONObject.quote(url)}, ${b.minLat}, ${b.maxLat}, ${b.minLon}, ${b.maxLon}, $overlayOpacity, true);"
            )
        } else {
            execJs("window.ZeminMap && window.ZeminMap.setRasterOverlay('', 0, 0, 0, 0, 0, false);")
        }
    }

    LaunchedEffect(isJsReady, surveyOutlinePoints, showOverlay) {
        if (!isJsReady) return@LaunchedEffect
        val arr = JSONArray()
        for (p in surveyOutlinePoints) {
            arr.put(JSONArray().put(p.lon).put(p.lat))
        }
        val visible = showOverlay && surveyOutlinePoints.size >= 2
        execJs("window.ZeminMap && window.ZeminMap.setSurveyOutline(${JSONObject.quote(arr.toString())}, $visible);")
    }

    LaunchedEffect(isJsReady, polygonDraftPoints, polygonClosed) {
        if (!isJsReady) return@LaunchedEffect
        val arr = JSONArray()
        for (p in polygonDraftPoints) {
            arr.put(JSONArray().put(p.lon).put(p.lat))
        }
        execJs("window.ZeminMap && window.ZeminMap.setPolygonPoints(${JSONObject.quote(arr.toString())}, $polygonClosed);")
    }

    LaunchedEffect(isJsReady, selectedPoint) {
        if (!isJsReady) return@LaunchedEffect
        if (selectedPoint != null) {
            execJs("window.ZeminMap && window.ZeminMap.setSelectedPoint(${selectedPoint.lat}, ${selectedPoint.lon}, true);")
        } else {
            execJs("window.ZeminMap && window.ZeminMap.setSelectedPoint(0, 0, false);")
        }
    }

    LaunchedEffect(isJsReady, candidates, showOverlay, showCandidates) {
        if (!isJsReady) return@LaunchedEffect
        val arr = JSONArray()
        for (c in candidates) {
            val col = when (c.grade) {
                EvidenceGrade.STRONG -> "#2ae8a8"
                EvidenceGrade.MEDIUM -> "#ffc94a"
                EvidenceGrade.WEAK -> "#ff5566"
            }
            arr.put(
                JSONObject().apply {
                    put("key", c.key)
                    put("id", c.numericId)
                    put("lat", c.lat)
                    put("lon", c.lon)
                    put("color", col)
                }
            )
        }
        val vis = showOverlay && showCandidates && candidates.isNotEmpty()
        execJs("window.ZeminMap && window.ZeminMap.setCandidates(${JSONObject.quote(arr.toString())}, $vis);")
    }

    LaunchedEffect(isJsReady, qanatChains, showOverlay, showCandidates) {
        if (!isJsReady) return@LaunchedEffect
        val arr = JSONArray()
        for (chain in qanatChains) {
            val line = JSONArray()
            for ((lat, lon) in chain.points) {
                line.put(JSONArray().put(lon).put(lat))
            }
            if (line.length() >= 2) arr.put(line)
        }
        val vis = showOverlay && showCandidates && qanatChains.isNotEmpty()
        execJs("window.ZeminMap && window.ZeminMap.setQanatChains(${JSONObject.quote(arr.toString())}, $vis);")
    }

    LaunchedEffect(isJsReady, osmFeatures, showOverlay, showOsmContext) {
        if (!isJsReady) return@LaunchedEffect
        val arr = JSONArray()
        for (f in osmFeatures) {
            val color = when (f.kind) {
                "historic" -> "#ffc478"
                "waterway" -> "#00ceff"
                "farmland" -> "#2ae8a8"
                else -> "#d0dce8"
            }
            arr.put(
                JSONObject().apply {
                    put("lat", f.lat)
                    put("lon", f.lon)
                    put("color", color)
                }
            )
        }
        val vis = showOverlay && showOsmContext && osmFeatures.isNotEmpty()
        execJs("window.ZeminMap && window.ZeminMap.setOsmFeatures(${JSONObject.quote(arr.toString())}, $vis);")
    }

    LaunchedEffect(isJsReady, bookmarks) {
        if (!isJsReady) return@LaunchedEffect
        val arr = JSONArray()
        for (b in bookmarks) {
            val hex = String.format("#%06X", (0xFFFFFFL and b.category.colorHex))
            arr.put(
                JSONObject().apply {
                    put("id", b.id)
                    put("lat", b.lat)
                    put("lon", b.lon)
                    put("color", hex)
                }
            )
        }
        execJs("window.ZeminMap && window.ZeminMap.setBookmarks(${JSONObject.quote(arr.toString())});")
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("ZeminBridge")
                destroy()
            }
            webViewRef = null
        }
    }

    AndroidView(
        factory = { ctx ->
            val handler = Handler(Looper.getMainLooper())
            WebView(ctx).apply {
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                setBackgroundColor(0xFF050A11.toInt())
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    cacheMode = WebSettings.LOAD_DEFAULT
                    mediaPlaybackRequiresUserGesture = true
                }
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()
                addJavascriptInterface(
                    ZeminJsBridge(
                        mainHandler = handler,
                        onReady = {
                            isJsReady = true
                            latestOnReady()
                        },
                        onError = { latestOnError(it) },
                        onTap = { lat, lon -> latestOnTap(lat, lon) },
                        onLongPress = { lat, lon -> latestOnLongPress(lat, lon) },
                        onCamera = { lat, lon, z, p, b -> latestOnCamera(lat, lon, z, p, b) },
                        onCandidateClick = { latestOnCandidate(it) },
                        onBookmarkClick = { latestOnBookmark(it) }
                    ),
                    "ZeminBridge"
                )
                loadUrl("file:///android_asset/maplibre_3d.html")
                webViewRef = this
            }
        },
        modifier = modifier
    )
}
