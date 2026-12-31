package com.example.data.local

import android.util.Base64
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.FieldPoint3D
import com.example.data.model.GeoBounds
import com.example.data.model.GeoPoint
import com.example.data.model.LoadedSurvey
import com.example.data.model.OsmContextFeature
import com.example.data.model.RemoteRasterLayer
import com.example.data.model.ScalarGrid
import com.example.data.model.SurveyMode
import com.example.data.model.SurveyProjectSummary
import com.example.data.model.WeatherSoilContext
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

@Entity(tableName = "survey_projects")
data class SurveyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val modeName: String,
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
    val areaWidthMeters: Double,
    val sourceLabel: String,
    val resolutionMeters: Double,
    val rows: Int,
    val cols: Int,
    val minValue: Float,
    val maxValue: Float,
    val unit: String,
    val valuesBase64: String,
    val points3dJson: String = "",
    val osmContextJson: String = "",
    val weatherContextJson: String = "",
    val remoteLayersJson: String = "",
    val crossValidationRmse: Double? = null,
    val crossValidationNote: String = "",
    val isSample: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val notes: String = "",
    val polygonMaskJson: String = ""
)

object GridEncoding {
    fun encodeFloatArray(values: FloatArray): String {
        val buffer = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in values) buffer.putFloat(v)
        return Base64.encodeToString(buffer.array(), Base64.NO_WRAP)
    }

    fun decodeFloatArray(encoded: String): FloatArray {
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val count = bytes.size / 4
        val result = FloatArray(count)
        for (i in 0 until count) {
            result[i] = buffer.getFloat()
        }
        return result
    }

    fun encodePoints3D(points: List<FieldPoint3D>): String {
        if (points.isEmpty()) return ""
        return points.joinToString(";") { "${it.x},${it.y},${it.zDepth},${it.value}" }
    }

    fun decodePoints3D(encoded: String): List<FieldPoint3D> {
        if (encoded.isBlank()) return emptyList()
        return encoded.split(";").mapNotNull { row ->
            val parts = row.split(",")
            if (parts.size == 4) {
                val x = parts[0].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
                val y = parts[1].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
                val z = parts[2].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
                val v = parts[3].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
                FieldPoint3D(x, y, z, v)
            } else {
                null
            }
        }
    }

    fun encodeOsmFeatures(features: List<OsmContextFeature>): String {
        if (features.isEmpty()) return ""
        val arr = JSONArray()
        for (f in features) {
            arr.put(
                JSONObject().apply {
                    put("k", f.kind)
                    put("lf", f.labelFa)
                    put("n", f.name)
                    put("lat", f.lat)
                    put("lon", f.lon)
                }
            )
        }
        return arr.toString()
    }

    fun decodeOsmFeatures(encoded: String): List<OsmContextFeature> {
        if (encoded.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(encoded)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                OsmContextFeature(
                    kind = o.optString("k"),
                    labelFa = o.optString("lf"),
                    name = o.optString("n"),
                    lat = o.optDouble("lat"),
                    lon = o.optDouble("lon")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun encodeWeatherContext(ctx: WeatherSoilContext?): String {
        if (ctx == null) return ""
        return JSONObject().apply {
            put("rain", ctx.rainfall7dMm)
            put("moist", ctx.soilMoisturePercent)
            put("date", ctx.sampledDateIso)
            put("sum", ctx.summaryFa)
        }.toString()
    }

    fun decodeWeatherContext(encoded: String): WeatherSoilContext? {
        if (encoded.isBlank()) return null
        return runCatching {
            val o = JSONObject(encoded)
            WeatherSoilContext(
                rainfall7dMm = o.optDouble("rain", 0.0),
                soilMoisturePercent = o.optDouble("moist", 0.0),
                sampledDateIso = o.optString("date", ""),
                summaryFa = o.optString("sum", "")
            )
        }.getOrNull()
    }

    fun encodeRemoteLayers(layers: Map<String, RemoteRasterLayer>): String {
        if (layers.isEmpty()) return ""
        val root = JSONObject()
        for ((k, layer) in layers) {
            val g = layer.grid
            root.put(
                k,
                JSONObject().apply {
                    put("name", layer.layerName)
                    put("src", layer.source)
                    put("res", layer.resolutionMeters)
                    put("date", layer.sceneDate)
                    if (layer.cloudCoverPct != null) put("cloud", layer.cloudCoverPct)
                    put("note", layer.noteFa)
                    put("rows", g.rows)
                    put("cols", g.cols)
                    put("minLat", g.bounds.minLat)
                    put("maxLat", g.bounds.maxLat)
                    put("minLon", g.bounds.minLon)
                    put("maxLon", g.bounds.maxLon)
                    put("minV", g.minValue.toDouble())
                    put("maxV", g.maxValue.toDouble())
                    put("unit", g.unit)
                    put("vals", encodeFloatArray(g.values))
                }
            )
        }
        return root.toString()
    }

    fun decodeRemoteLayers(encoded: String): Map<String, RemoteRasterLayer> {
        if (encoded.isBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(encoded)
            val result = LinkedHashMap<String, RemoteRasterLayer>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val o = root.getJSONObject(k)
                val rows = o.getInt("rows")
                val cols = o.getInt("cols")
                val vals = decodeFloatArray(o.getString("vals"))
                if (rows <= 0 || cols <= 0 || vals.size != rows * cols) continue
                val minLat = o.getDouble("minLat")
                val maxLat = o.getDouble("maxLat")
                val minLon = o.getDouble("minLon")
                val maxLon = o.getDouble("maxLon")
                if (!minLat.isFinite() || !maxLat.isFinite() || !minLon.isFinite() || !maxLon.isFinite()) continue
                val bounds = GeoBounds(
                    minLat = minLat,
                    maxLat = maxLat,
                    minLon = minLon,
                    maxLon = maxLon
                )
                val minV = o.optDouble("minV", 0.0).let { if (it.isFinite()) it.toFloat() else 0f }
                val maxV = o.optDouble("maxV", 1.0).let { if (it.isFinite()) it.toFloat() else 1f }
                result[k] = RemoteRasterLayer(
                    layerName = o.optString("name", k),
                    source = o.optString("src"),
                    resolutionMeters = o.optDouble("res", 20.0).let { if (it.isFinite()) it else 20.0 },
                    sceneDate = o.optString("date"),
                    cloudCoverPct = if (o.has("cloud") && !o.isNull("cloud")) o.optDouble("cloud").takeIf { it.isFinite() } else null,
                    noteFa = o.optString("note"),
                    grid = ScalarGrid(
                        rows = rows,
                        cols = cols,
                        bounds = bounds,
                        values = vals,
                        minValue = minV,
                        maxValue = maxV,
                        unit = o.optString("unit")
                    )
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun encodePolygonMask(points: List<GeoPoint>): String {
        if (points.size < 3) return ""
        val arr = JSONArray()
        for (p in points) {
            arr.put(JSONArray().put(p.lat).put(p.lon))
        }
        return arr.toString()
    }

    fun decodePolygonMask(encoded: String): List<GeoPoint> {
        if (encoded.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(encoded)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val pair = arr.getJSONArray(i)
                    val lat = pair.optDouble(0, Double.NaN)
                    val lon = pair.optDouble(1, Double.NaN)
                    if (lat.isFinite() && lon.isFinite()) add(GeoPoint(lat = lat, lon = lon))
                }
            }
        }.getOrDefault(emptyList())
    }
}

fun SurveyEntity.toSummary(): SurveyProjectSummary {
    val parsedMode = runCatching { SurveyMode.valueOf(modeName) }.getOrDefault(SurveyMode.SURFACE_DEM)
    val osmCount = if (osmContextJson.isBlank()) 0 else GridEncoding.decodeOsmFeatures(osmContextJson).size
    return SurveyProjectSummary(
        id = id,
        name = name,
        mode = parsedMode,
        centerLat = (minLat + maxLat) / 2.0,
        centerLon = (minLon + maxLon) / 2.0,
        areaWidthMeters = areaWidthMeters,
        sourceLabel = sourceLabel,
        resolutionMeters = resolutionMeters,
        rows = rows,
        cols = cols,
        minValue = minValue,
        maxValue = maxValue,
        unit = unit,
        crossValidationRmse = crossValidationRmse,
        crossValidationNote = crossValidationNote,
        isSample = isSample,
        createdAt = createdAt,
        notes = notes,
        osmContextCount = osmCount
    )
}

fun SurveyEntity.toLoadedSurvey(): LoadedSurvey {
    val values = GridEncoding.decodeFloatArray(valuesBase64)
    val bounds = GeoBounds(minLat = minLat, maxLat = maxLat, minLon = minLon, maxLon = maxLon)
    return LoadedSurvey(
        summary = toSummary(),
        rawGrid = ScalarGrid(
            rows = rows,
            cols = cols,
            bounds = bounds,
            values = values,
            minValue = minValue,
            maxValue = maxValue,
            unit = unit
        ),
        fieldPoints3D = GridEncoding.decodePoints3D(points3dJson),
        osmFeatures = GridEncoding.decodeOsmFeatures(osmContextJson),
        weatherContext = GridEncoding.decodeWeatherContext(weatherContextJson),
        remoteLayers = GridEncoding.decodeRemoteLayers(remoteLayersJson),
        polygonMask = GridEncoding.decodePolygonMask(polygonMaskJson)
    )
}
