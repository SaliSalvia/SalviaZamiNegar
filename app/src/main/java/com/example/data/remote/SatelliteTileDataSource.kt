package com.example.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.util.LruCache
import com.example.data.model.GeoBounds
import com.example.data.model.MapBasemap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sinh
import kotlin.math.tan

/**
 * Free, key-free global raster basemap tile source:
 * - Esri ArcGIS World Imagery (high-res satellite photography, URL uses {z}/{y}/{x})
 * - OpenTopoMap (contour/terrain reference basemap, URL uses {z}/{x}/{y})
 * Tiles are cached in memory for smooth pan/zoom and stitched for 3D terrain draping.
 */
object SatelliteTileDataSource {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    // Cache up to ~112 tiles (256x256 ARGB_8888 ~256KB each -> ~28MB max)
    private val cache = object : LruCache<String, Bitmap>(112) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    fun getCachedTile(basemap: MapBasemap, z: Int, x: Int, y: Int): Bitmap? {
        return cache.get("${basemap.name}/$z/$x/$y")
    }

    fun getCachedLabelsTile(z: Int, x: Int, y: Int): Bitmap? {
        return cache.get("LABELS/$z/$x/$y")
    }

    suspend fun fetchTile(basemap: MapBasemap, z: Int, x: Int, y: Int): Bitmap? = withContext(Dispatchers.IO) {
        val maxIdx = (1 shl z) - 1
        val wrappedX = ((x % (maxIdx + 1)) + (maxIdx + 1)) % (maxIdx + 1)
        val clampedY = y.coerceIn(0, maxIdx)
        val key = "${basemap.name}/$z/$wrappedX/$clampedY"
        cache.get(key)?.let { return@withContext it }

        val candidateUrls = when (basemap) {
            MapBasemap.SATELLITE, MapBasemap.HYBRID -> listOf(
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$clampedY/$wrappedX",
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Topo_Map/MapServer/tile/$z/$clampedY/$wrappedX",
                "https://basemaps.cartocdn.com/rastertiles/voyager/$z/$wrappedX/$clampedY.png"
            )
            MapBasemap.TOPOGRAPHIC -> listOf(
                "https://tile.opentopomap.org/$z/$wrappedX/$clampedY.png",
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Topo_Map/MapServer/tile/$z/$clampedY/$wrappedX",
                "https://tile.openstreetmap.org/$z/$wrappedX/$clampedY.png"
            )
        }

        for (url in candidateUrls) {
            val bmp = downloadBitmap(url)
            if (bmp != null) {
                cache.put(key, bmp)
                return@withContext bmp
            }
        }
        null
    }

    suspend fun fetchLabelsTile(z: Int, x: Int, y: Int): Bitmap? = withContext(Dispatchers.IO) {
        val maxIdx = (1 shl z) - 1
        val wrappedX = ((x % (maxIdx + 1)) + (maxIdx + 1)) % (maxIdx + 1)
        val clampedY = y.coerceIn(0, maxIdx)
        val key = "LABELS/$z/$wrappedX/$clampedY"
        cache.get(key)?.let { return@withContext it }
        val url = "https://services.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/$z/$clampedY/$wrappedX"
        downloadBitmap(url)?.also { cache.put(key, it) }
    }

    private fun downloadBitmap(url: String): Bitmap? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "ZeminNegarHeritageAndroid/1.0")
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bytes = resp.body?.bytes() ?: return@use null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }.getOrNull()
    }

    /**
     * Stitches real satellite imagery covering [bounds] into a square Bitmap for draping over
     * the 2D scan canvas and 3D geological block viewer.
     */
    suspend fun fetchStitchedImagery(
        bounds: GeoBounds,
        basemap: MapBasemap = MapBasemap.SATELLITE,
        outputSize: Int = 512
    ): Bitmap? = withContext(Dispatchers.IO) {
        val spanMeters = approxWidthMeters(bounds)
        var zoom = when {
            spanMeters <= 600.0 -> 17
            spanMeters <= 1200.0 -> 16
            spanMeters <= 2500.0 -> 15
            spanMeters <= 5000.0 -> 14
            else -> 13
        }

        var xMinF = lonToTileX(bounds.minLon, zoom)
        var xMaxF = lonToTileX(bounds.maxLon, zoom)
        var yMinF = latToTileY(bounds.maxLat, zoom)
        var yMaxF = latToTileY(bounds.minLat, zoom)
        var txStart = floor(xMinF).toInt()
        var txEnd = floor(xMaxF).toInt()
        var tyStart = floor(yMinF).toInt()
        var tyEnd = floor(yMaxF).toInt()

        while ((txEnd - txStart + 1 > 5 || tyEnd - tyStart + 1 > 5) && zoom > 10) {
            zoom--
            xMinF = lonToTileX(bounds.minLon, zoom)
            xMaxF = lonToTileX(bounds.maxLon, zoom)
            yMinF = latToTileY(bounds.maxLat, zoom)
            yMaxF = latToTileY(bounds.minLat, zoom)
            txStart = floor(xMinF).toInt()
            txEnd = floor(xMaxF).toInt()
            tyStart = floor(yMinF).toInt()
            tyEnd = floor(yMaxF).toInt()
        }

        val tilesWide = (txEnd - txStart + 1).coerceIn(1, 5)
        val tilesHigh = (tyEnd - tyStart + 1).coerceIn(1, 5)

        val stitched = Bitmap.createBitmap(tilesWide * 256, tilesHigh * 256, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(stitched)
        var anyLoaded = false

        for (ty in tyStart until tyStart + tilesHigh) {
            for (tx in txStart until txStart + tilesWide) {
                val tile = fetchTile(basemap, zoom, tx, ty)
                if (tile != null) {
                    anyLoaded = true
                    val dstX = (tx - txStart) * 256
                    val dstY = (ty - tyStart) * 256
                    canvas.drawBitmap(tile, dstX.toFloat(), dstY.toFloat(), null)
                }
            }
        }

        if (!anyLoaded) {
            stitched.recycle()
            return@withContext null
        }

        val cropLeft = ((xMinF - txStart) * 256).toInt().coerceIn(0, stitched.width - 2)
        val cropTop = ((yMinF - tyStart) * 256).toInt().coerceIn(0, stitched.height - 2)
        val cropRight = ((xMaxF - txStart) * 256).toInt().coerceIn(cropLeft + 1, stitched.width)
        val cropBottom = ((yMaxF - tyStart) * 256).toInt().coerceIn(cropTop + 1, stitched.height)

        val out = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)
        val outCanvas = Canvas(out)
        outCanvas.drawBitmap(
            stitched,
            Rect(cropLeft, cropTop, cropRight, cropBottom),
            Rect(0, 0, outputSize, outputSize),
            null
        )
        stitched.recycle()
        out
    }

    fun lonToTileX(lon: Double, zoom: Int): Double {
        return (lon + 180.0) / 360.0 * (1 shl zoom)
    }

    fun latToTileY(lat: Double, zoom: Int): Double {
        val rad = Math.toRadians(lat.coerceIn(-85.05112878, 85.05112878))
        return (1.0 - asinh(tan(rad)) / PI) / 2.0 * (1 shl zoom)
    }

    fun tileXToLon(tileX: Double, zoom: Int): Double {
        return tileX / (1 shl zoom) * 360.0 - 180.0
    }

    fun tileYToLat(tileY: Double, zoom: Int): Double {
        val n = PI - 2.0 * PI * tileY / (1 shl zoom)
        return Math.toDegrees(atan(sinh(n)))
    }

    fun approxWidthMeters(bounds: GeoBounds): Double {
        val mPerDegLon = (111320.0 * cos(Math.toRadians(bounds.centerLat))).coerceAtLeast(1000.0)
        return kotlin.math.abs(bounds.maxLon - bounds.minLon) * mPerDegLon
    }

    fun metersPerPixel(lat: Double, zoom: Int): Double {
        return (156543.03392 * cos(Math.toRadians(lat))) / 2.0.pow(zoom)
    }
}
