package com.example.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.LruCache
import com.example.data.model.DemFetchResult
import com.example.data.model.GeoBounds
import com.example.data.model.PointTelemetry
import com.example.data.model.ScalarGrid
import com.example.domain.GeoPolygonUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Fetches real global DEM elevation grids from open, key-free sources:
 * 1) AWS Open Data Terrain Tiles (Terrarium 24-bit PNG, zoom 14/15)
 * 2) Open-Meteo Elevation API (Copernicus DEM GLO-90) for cross-validation RMSE and fallback.
 */
class DemRemoteDataSource {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    // Cache recent Terrarium DEM tiles so repeated point taps feel instantaneous
    private val tileCache = object : LruCache<String, Bitmap>(32) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    suspend fun fetchDemGrid(
        centerLat: Double,
        centerLon: Double,
        areaWidthMeters: Double,
        targetGridSize: Int = 64,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<DemFetchResult> {
        val clampedLat = centerLat.coerceIn(-80.0, 80.0)
        val clampedLon = centerLon.coerceIn(-180.0, 180.0)
        val halfWidth = (areaWidthMeters / 2.0).coerceIn(100.0, 5000.0)

        val metersPerDegLat = 111320.0
        val metersPerDegLon = (111320.0 * cos(Math.toRadians(clampedLat))).coerceAtLeast(1000.0)
        val dLat = halfWidth / metersPerDegLat
        val dLon = halfWidth / metersPerDegLon

        val bounds = GeoBounds(
            minLat = (clampedLat - dLat).coerceIn(-84.0, 84.0),
            maxLat = (clampedLat + dLat).coerceIn(-84.0, 84.0),
            minLon = (clampedLon - dLon).coerceIn(-180.0, 180.0),
            maxLon = (clampedLon + dLon).coerceIn(-180.0, 180.0)
        )
        return fetchDemGridForBounds(bounds, targetGridSize, onProgress)
    }

    suspend fun fetchDemGridForBounds(
        bounds: GeoBounds,
        targetGridSize: Int = 64,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<DemFetchResult> = withContext(Dispatchers.IO) {
        val areaWidthMeters = GeoPolygonUtils.approxWidthMeters(bounds)
        onProgress(0.15f, "در حال محاسبه محدوده و تایل‌های ماهواره‌ای…")

        // Pick optimal zoom so a 256px tile captures clean detail without fetching dozens of tiles
        val zoom = when {
            areaWidthMeters <= 1200.0 -> 15
            areaWidthMeters <= 3000.0 -> 14
            else -> 13
        }

        val terrariumAttempt = runCatching {
            fetchFromTerrarium(bounds, zoom, targetGridSize, onProgress)
        }

        if (terrariumAttempt.isSuccess) {
            val (grid, tileResMeters) = terrariumAttempt.getOrThrow()
            // Global AWS Terrarium tiles at Z14/Z15 are upsampled from ~30 m base DEMs (SRTM/ALOS/GMTED)
            val effectiveResMeters = tileResMeters.coerceAtLeast(30.0)
            onProgress(0.82f, "راستی‌آزمایی ارتفاعی با Copernicus DEM…")
            val rmseResult = runCatching { crossValidateWithOpenMeteo(grid) }.getOrNull()
            val note = if (rmseResult != null) {
                String.format(
                    Locale.US,
                    "تطبیق ۹ نقطه کنترل با Copernicus GLO-90 · خطای RMSE = %.2f متر (تفکیک پایه واقعی ~%.0f متر، فاصله پیکسل تایل Z%d ≈ %.1f متر)",
                    rmseResult,
                    effectiveResMeters,
                    zoom,
                    tileResMeters
                )
            } else {
                String.format(
                    Locale.US,
                    "راستی‌آزمایی آنلاین Copernicus موقتاً در دسترس نبود (تفکیک پایه واقعی ~%.0f متر، فاصله پیکسل تایل Z%d ≈ %.1f متر).",
                    effectiveResMeters,
                    zoom,
                    tileResMeters
                )
            }
            onProgress(1.0f, "آماده تحلیل")
            return@withContext Result.success(
                DemFetchResult(
                    grid = grid,
                    sourceLabel = "AWS Terrarium DEM (Z$zoom · پایه ~${effectiveResMeters.toInt()}m)",
                    resolutionMeters = effectiveResMeters,
                    crossValidationRmse = rmseResult,
                    crossValidationNote = note
                )
            )
        }

        // Fallback: Open-Meteo Elevation API (10x10 = 100 points in one request)
        onProgress(0.45f, "استفاده از منبع پشتیبان Open-Meteo (Copernicus GLO-90)…")
        val fallbackAttempt = runCatching {
            fetchFromOpenMeteoGrid(bounds, coarseSize = 10, targetSize = targetGridSize)
        }

        if (fallbackAttempt.isSuccess) {
            val grid = fallbackAttempt.getOrThrow()
            onProgress(1.0f, "آماده تحلیل")
            return@withContext Result.success(
                DemFetchResult(
                    grid = grid,
                    sourceLabel = "Open-Meteo Copernicus GLO-90",
                    resolutionMeters = 90.0,
                    crossValidationRmse = null,
                    crossValidationNote = "دریافت از API پشتیبان (تفکیک پایه ۹۰ متر، مناسب بررسی فرم کلان توپوگرافی)."
                )
            )
        }

        val errMsg = terrariumAttempt.exceptionOrNull()?.message
            ?: fallbackAttempt.exceptionOrNull()?.message
            ?: "خطای اتصال به سرور ارتفاعی"
        Result.failure(IOException(errMsg))
    }

    /**
     * Fetches instant elevation (m), local slope (deg), and aspect at a single tapped point
     * by sampling a ~30m cross neighborhood from cached AWS Terrarium tiles (or Open-Meteo fallback).
     */
    suspend fun fetchPointTelemetry(lat: Double, lon: Double): Result<PointTelemetry> = withContext(Dispatchers.IO) {
        val clampedLat = lat.coerceIn(-80.0, 80.0)
        val clampedLon = lon.coerceIn(-180.0, 180.0)
        val stepMeters = 30.0
        val dLat = stepMeters / 111320.0
        val mPerDegLon = (111320.0 * cos(Math.toRadians(clampedLat))).coerceAtLeast(1000.0)
        val dLon = stepMeters / mPerDegLon

        val terrariumRes = runCatching {
            val z = 15
            val center = sampleTerrariumSingle(clampedLat, clampedLon, z)
            val north = sampleTerrariumSingle(clampedLat + dLat, clampedLon, z)
            val south = sampleTerrariumSingle(clampedLat - dLat, clampedLon, z)
            val east = sampleTerrariumSingle(clampedLat, clampedLon + dLon, z)
            val west = sampleTerrariumSingle(clampedLat, clampedLon - dLon, z)
            if (!center.isFinite() || !north.isFinite() || !south.isFinite() || !east.isFinite() || !west.isFinite()) {
                throw IOException("داده ارتفاعی نامعتبر")
            }
            buildTelemetry(clampedLat, clampedLon, center, north, south, east, west, stepMeters, "AWS Terrarium (Z15)")
        }
        if (terrariumRes.isSuccess) return@withContext terrariumRes

        runCatching {
            val lats = listOf(clampedLat, clampedLat + dLat, clampedLat - dLat, clampedLat, clampedLat)
            val lons = listOf(clampedLon, clampedLon, clampedLon, clampedLon + dLon, clampedLon - dLon)
            val elevs = fetchOpenMeteoElevations(lats, lons)
            if (elevs.size < 5 || elevs.take(5).any { !it.isFinite() }) throw IOException("پاسخ ناقص Open-Meteo")
            buildTelemetry(
                lat = clampedLat,
                lon = clampedLon,
                center = elevs[0].toFloat(),
                north = elevs[1].toFloat(),
                south = elevs[2].toFloat(),
                east = elevs[3].toFloat(),
                west = elevs[4].toFloat(),
                stepMeters = stepMeters,
                sourceLabel = "Open-Meteo GLO-90"
            )
        }
    }

    private fun buildTelemetry(
        lat: Double,
        lon: Double,
        center: Float,
        north: Float,
        south: Float,
        east: Float,
        west: Float,
        stepMeters: Double,
        sourceLabel: String
    ): PointTelemetry {
        val dzDx = (east - west) / (2.0 * stepMeters)
        val dzDy = (north - south) / (2.0 * stepMeters)
        val slopeRad = atan(sqrt(dzDx * dzDx + dzDy * dzDy))
        val slopeDeg = Math.toDegrees(slopeRad).toFloat().coerceIn(0f, 89.9f)
        // Downslope direction (clockwise from North)
        val aspectRad = atan2(-dzDx, -dzDy)
        val aspectDeg = (((Math.toDegrees(aspectRad)) % 360.0) + 360.0) % 360.0
        val aspectF = aspectDeg.toFloat()
        return PointTelemetry(
            lat = lat,
            lon = lon,
            elevationMeters = center,
            slopeDeg = slopeDeg,
            aspectDeg = aspectF,
            aspectLabelFa = if (slopeDeg < 0.8f) "تخت" else GeoPolygonUtils.aspectDegToPersianLabel(aspectF),
            sourceLabel = sourceLabel
        )
    }

    private fun sampleTerrariumSingle(lat: Double, lon: Double, zoom: Int): Float {
        val maxIdx = (1 shl zoom) - 1
        val fx = lonToTileX(lon, zoom)
        val fy = latToTileY(lat, zoom)
        val tx = floor(fx).toInt()
        val ty = floor(fy).toInt().coerceIn(0, maxIdx)
        val wrappedX = ((tx % (maxIdx + 1)) + (maxIdx + 1)) % (maxIdx + 1)
        val key = "$zoom/$wrappedX/$ty"
        val bmp = tileCache.get(key) ?: run {
            val url = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/$zoom/$wrappedX/$ty.png"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "ZeminNegarHeritageAndroid/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val bytes = resp.body?.bytes() ?: throw IOException("empty")
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IOException("decode")
                tileCache.put(key, decoded)
                decoded
            }
        }
        val px = ((fx - tx) * (bmp.width - 1)).coerceIn(0.0, (bmp.width - 1).toDouble())
        val py = ((fy - ty) * (bmp.height - 1)).coerceIn(0.0, (bmp.height - 1).toDouble())
        val x0 = floor(px).toInt()
        val y0 = floor(py).toInt()
        val x1 = (x0 + 1).coerceAtMost(bmp.width - 1)
        val y1 = (y0 + 1).coerceAtMost(bmp.height - 1)
        val dx = (px - x0).toFloat()
        val dy = (py - y0).toFloat()
        val e00 = decodeTerrariumPixel(bmp.getPixel(x0, y0))
        val e10 = decodeTerrariumPixel(bmp.getPixel(x1, y0))
        val e01 = decodeTerrariumPixel(bmp.getPixel(x0, y1))
        val e11 = decodeTerrariumPixel(bmp.getPixel(x1, y1))
        val top = e00 + (e10 - e00) * dx
        val bot = e01 + (e11 - e01) * dx
        return top + (bot - top) * dy
    }

    private fun fetchFromTerrarium(
        bounds: GeoBounds,
        zoom: Int,
        targetSize: Int,
        onProgress: (Float, String) -> Unit
    ): Pair<ScalarGrid, Double> {
        var activeZoom = zoom
        var xMinF = lonToTileX(bounds.minLon, activeZoom)
        var xMaxF = lonToTileX(bounds.maxLon, activeZoom)
        var yMinF = latToTileY(bounds.maxLat, activeZoom) // note: Web Mercator y increases southward
        var yMaxF = latToTileY(bounds.minLat, activeZoom)

        var tileXStart = floor(xMinF).toInt()
        var tileXEnd = floor(xMaxF).toInt()
        var tileYStart = floor(yMinF).toInt()
        var tileYEnd = floor(yMaxF).toInt()

        while (((tileXEnd - tileXStart + 1) * (tileYEnd - tileYStart + 1) > 25) && activeZoom > 8) {
            activeZoom--
            xMinF = lonToTileX(bounds.minLon, activeZoom)
            xMaxF = lonToTileX(bounds.maxLon, activeZoom)
            yMinF = latToTileY(bounds.maxLat, activeZoom)
            yMaxF = latToTileY(bounds.minLat, activeZoom)
            tileXStart = floor(xMinF).toInt()
            tileXEnd = floor(xMaxF).toInt()
            tileYStart = floor(yMinF).toInt()
            tileYEnd = floor(yMaxF).toInt()
        }

        val maxTileIndex = (1 shl activeZoom) - 1
        val tileCount = ((tileXEnd - tileXStart + 1) * (tileYEnd - tileYStart + 1)).coerceAtLeast(1)
        val tiles = HashMap<Pair<Int, Int>, Bitmap>(tileCount)

        val values = FloatArray(targetSize * targetSize)
        var minV = Float.POSITIVE_INFINITY
        var maxV = Float.NEGATIVE_INFINITY
        var missingCount = 0

        try {
            var fetched = 0
            for (ty in tileYStart..tileYEnd) {
                for (tx in tileXStart..tileXEnd) {
                    val wrappedX = ((tx % (maxTileIndex + 1)) + (maxTileIndex + 1)) % (maxTileIndex + 1)
                    val clampedY = ty.coerceIn(0, maxTileIndex)
                    val url = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/$activeZoom/$wrappedX/$clampedY.png"
                    val request = Request.Builder()
                        .url(url)
                        .header("User-Agent", "ZeminNegarHeritageAndroid/1.0")
                        .build()
                    client.newCall(request).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IOException("HTTP ${resp.code} هنگام دریافت تایل Terrarium")
                        }
                        val bytes = resp.body?.bytes() ?: throw IOException("پاسخ خالی از سرور تایل")
                        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            ?: throw IOException("خطا در رمزگشایی PNG تایل")
                        tiles[tx to ty] = bitmap
                    }
                    fetched++
                    onProgress(
                        0.2f + (fetched.toFloat() / tileCount) * 0.5f,
                        "دریافت تایل ارتفاعی $fetched از $tileCount…"
                    )
                }
            }

            fun sampleElevation(lat: Double, lon: Double): Float {
                val fx = lonToTileX(lon, activeZoom)
                val fy = latToTileY(lat, activeZoom)
                val tx = floor(fx).toInt()
                val ty = floor(fy).toInt()
                val bmp = tiles[tx to ty] ?: return Float.NaN
                val px = ((fx - tx) * (bmp.width - 1)).coerceIn(0.0, (bmp.width - 1).toDouble())
                val py = ((fy - ty) * (bmp.height - 1)).coerceIn(0.0, (bmp.height - 1).toDouble())
                val x0 = floor(px).toInt()
                val y0 = floor(py).toInt()
                val x1 = (x0 + 1).coerceAtMost(bmp.width - 1)
                val y1 = (y0 + 1).coerceAtMost(bmp.height - 1)
                val dx = (px - x0).toFloat()
                val dy = (py - y0).toFloat()

                val e00 = decodeTerrariumPixel(bmp.getPixel(x0, y0))
                val e10 = decodeTerrariumPixel(bmp.getPixel(x1, y0))
                val e01 = decodeTerrariumPixel(bmp.getPixel(x0, y1))
                val e11 = decodeTerrariumPixel(bmp.getPixel(x1, y1))

                val top = e00 + (e10 - e00) * dx
                val bot = e01 + (e11 - e01) * dx
                return top + (bot - top) * dy
            }

            for (r in 0 until targetSize) {
                val fracY = r.toDouble() / (targetSize - 1).coerceAtLeast(1)
                val lat = bounds.maxLat - fracY * (bounds.maxLat - bounds.minLat)
                for (c in 0 until targetSize) {
                    val fracX = c.toDouble() / (targetSize - 1).coerceAtLeast(1)
                    val lon = bounds.minLon + fracX * (bounds.maxLon - bounds.minLon)
                    val elev = sampleElevation(lat, lon)
                    if (elev.isFinite()) {
                        values[r * targetSize + c] = elev
                        if (elev < minV) minV = elev
                        if (elev > maxV) maxV = elev
                    } else {
                        values[r * targetSize + c] = Float.NaN
                        missingCount++
                    }
                }
            }
        } finally {
            tiles.values.forEach { if (!it.isRecycled) it.recycle() }
        }

        val totalCells = targetSize * targetSize
        if (missingCount > totalCells * 0.05 || !minV.isFinite() || !maxV.isFinite()) {
            throw IOException("بیش از ۵٪ داده‌های ارتفاعی نامعتبر یا ناقص است ($missingCount از $totalCells)")
        }

        // Fill rare non-finite holes via iterative neighbor averaging instead of 0m sea-level spikes
        if (missingCount > 0) {
            val fallbackMedian = (minV + maxV) * 0.5f
            repeat(4) {
                for (r in 0 until targetSize) {
                    for (c in 0 until targetSize) {
                        val idx = r * targetSize + c
                        if (values[idx].isFinite()) continue
                        var sum = 0.0
                        var cnt = 0
                        for (dr in -1..1) {
                            val nr = r + dr
                            if (nr < 0 || nr >= targetSize) continue
                            for (dc in -1..1) {
                                val nc = c + dc
                                if (nc < 0 || nc >= targetSize) continue
                                val nv = values[nr * targetSize + nc]
                                if (nv.isFinite()) { sum += nv; cnt++ }
                            }
                        }
                        if (cnt > 0) values[idx] = (sum / cnt).toFloat()
                    }
                }
            }
            for (i in values.indices) {
                if (!values[i].isFinite()) values[i] = fallbackMedian
            }
        }

        // Approximate Web Mercator ground resolution per pixel at center latitude
        val resMeters = (156543.03392 * cos(Math.toRadians(bounds.centerLat))) / 2.0.pow(activeZoom)
        return ScalarGrid(
            rows = targetSize,
            cols = targetSize,
            bounds = bounds,
            values = values,
            minValue = minV,
            maxValue = maxV,
            unit = "m"
        ) to resMeters.coerceAtLeast(2.0)
    }

    private fun crossValidateWithOpenMeteo(grid: ScalarGrid): Double {
        val sampleRows = listOf(0, grid.rows / 2, grid.rows - 1)
        val sampleCols = listOf(0, grid.cols / 2, grid.cols - 1)
        val lats = ArrayList<Double>(9)
        val lons = ArrayList<Double>(9)
        val terrariumVals = ArrayList<Double>(9)

        for (r in sampleRows) {
            val fracY = r.toDouble() / (grid.rows - 1).coerceAtLeast(1)
            val lat = grid.bounds.maxLat - fracY * (grid.bounds.maxLat - grid.bounds.minLat)
            for (c in sampleCols) {
                val fracX = c.toDouble() / (grid.cols - 1).coerceAtLeast(1)
                val lon = grid.bounds.minLon + fracX * (grid.bounds.maxLon - grid.bounds.minLon)
                lats.add(lat)
                lons.add(lon)
                terrariumVals.add(grid.get(r, c).toDouble())
            }
        }

        val apiElevations = fetchOpenMeteoElevations(lats, lons)
        var sumSq = 0.0
        var validCount = 0
        val n = minOf(apiElevations.size, terrariumVals.size)
        for (i in 0 until n) {
            val apiVal = apiElevations[i]
            val localVal = terrariumVals[i]
            if (apiVal.isFinite() && localVal.isFinite()) {
                val diff = apiVal - localVal
                sumSq += diff * diff
                validCount++
            }
        }
        if (validCount == 0) throw IOException("No finite verification samples")
        return sqrt(sumSq / validCount)
    }

    private fun fetchFromOpenMeteoGrid(
        bounds: GeoBounds,
        coarseSize: Int,
        targetSize: Int
    ): ScalarGrid {
        val lats = ArrayList<Double>(coarseSize * coarseSize)
        val lons = ArrayList<Double>(coarseSize * coarseSize)
        for (r in 0 until coarseSize) {
            val fracY = r.toDouble() / (coarseSize - 1)
            val lat = bounds.maxLat - fracY * (bounds.maxLat - bounds.minLat)
            for (c in 0 until coarseSize) {
                val fracX = c.toDouble() / (coarseSize - 1)
                val lon = bounds.minLon + fracX * (bounds.maxLon - bounds.minLon)
                lats.add(lat)
                lons.add(lon)
            }
        }

        val coarseElevs = fetchOpenMeteoElevations(lats, lons)
        if (coarseElevs.size != coarseSize * coarseSize || coarseElevs.any { !it.isFinite() }) {
            throw IOException("تعداد نقاط معتبر دریافت‌شده از Open-Meteo ناقص است")
        }

        val values = FloatArray(targetSize * targetSize)
        var minV = Float.POSITIVE_INFINITY
        var maxV = Float.NEGATIVE_INFINITY
        val safeTargetDenom = (targetSize - 1).coerceAtLeast(1)

        for (r in 0 until targetSize) {
            val fy = r.toFloat() / safeTargetDenom * (coarseSize - 1)
            val y0 = floor(fy).toInt().coerceIn(0, coarseSize - 1)
            val y1 = (y0 + 1).coerceAtMost(coarseSize - 1)
            val dy = fy - y0
            for (c in 0 until targetSize) {
                val fx = c.toFloat() / safeTargetDenom * (coarseSize - 1)
                val x0 = floor(fx).toInt().coerceIn(0, coarseSize - 1)
                val x1 = (x0 + 1).coerceAtMost(coarseSize - 1)
                val dx = fx - x0

                val e00 = coarseElevs[y0 * coarseSize + x0].toFloat()
                val e10 = coarseElevs[y0 * coarseSize + x1].toFloat()
                val e01 = coarseElevs[y1 * coarseSize + x0].toFloat()
                val e11 = coarseElevs[y1 * coarseSize + x1].toFloat()
                val top = e00 + (e10 - e00) * dx
                val bot = e01 + (e11 - e01) * dx
                val v = top + (bot - top) * dy
                values[r * targetSize + c] = v
                if (v.isFinite() && v < minV) minV = v
                if (v.isFinite() && v > maxV) maxV = v
            }
        }
        if (!minV.isFinite() || !maxV.isFinite()) {
            throw IOException("داده‌های ارتفاعی Open-Meteo نامعتبر است")
        }

        return ScalarGrid(
            rows = targetSize,
            cols = targetSize,
            bounds = bounds,
            values = values,
            minValue = minV,
            maxValue = maxV,
            unit = "m"
        )
    }

    private fun fetchOpenMeteoElevations(lats: List<Double>, lons: List<Double>): List<Double> {
        val latStr = lats.joinToString(",") { String.format(Locale.US, "%.6f", it) }
        val lonStr = lons.joinToString(",") { String.format(Locale.US, "%.6f", it) }
        val url = "https://api.open-meteo.com/v1/elevation?latitude=$latStr&longitude=$lonStr"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "ZeminNegarHeritageAndroid/1.0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code} from Open-Meteo")
            }
            val bodyStr = resp.body?.string() ?: throw IOException("Empty Open-Meteo response")
            val json = JSONObject(bodyStr)
            val arr = json.getJSONArray("elevation")
            return List(arr.length()) { i -> if (arr.isNull(i)) Double.NaN else arr.optDouble(i, Double.NaN) }
        }
    }

    private fun decodeTerrariumPixel(pixel: Int): Float {
        val r = Color.red(pixel)
        val g = Color.green(pixel)
        val b = Color.blue(pixel)
        return ((r * 256.0) + g + (b / 256.0) - 32768.0).toFloat()
    }

    private fun lonToTileX(lon: Double, zoom: Int): Double {
        return (lon + 180.0) / 360.0 * (1 shl zoom)
    }

    private fun latToTileY(lat: Double, zoom: Int): Double {
        val rad = Math.toRadians(lat.coerceIn(-85.05112878, 85.05112878))
        return (1.0 - asinh(tan(rad)) / PI) / 2.0 * (1 shl zoom)
    }
}
