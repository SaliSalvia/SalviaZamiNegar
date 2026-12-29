package com.example.data.remote

import com.example.data.model.GeoBounds
import com.example.data.model.OsmContextFeature
import com.example.data.model.WeatherSoilContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Fetches real, free, key-free contextual GIS & environmental layers:
 * 1) OpenStreetMap Overpass API: roads, waterways, farmland, buildings, historic sites
 *    (used to generate real "alternative explanation" evidence for every candidate).
 * 2) Open-Meteo Forecast/Past-Days API: 7-day rainfall & 0–7cm soil moisture.
 */
class ContextRemoteDataSource {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build()

    suspend fun fetchOsmContext(bounds: GeoBounds): List<OsmContextFeature> = withContext(Dispatchers.IO) {
        val bbox = String.format(
            Locale.US,
            "%.6f,%.6f,%.6f,%.6f",
            bounds.minLat,
            bounds.minLon,
            bounds.maxLat,
            bounds.maxLon
        )
        val query = """
            [out:json][timeout:14];
            (
              node["historic"]($bbox);
              way["historic"]($bbox);
              relation["historic"]($bbox);
              way["waterway"]($bbox);
              way["highway"~"primary|secondary|tertiary|residential|track|unclassified"]($bbox);
              way["landuse"~"farmland|orchard|residential|industrial|quarry"]($bbox);
              way["building"]($bbox);
            );
            out center 120;
        """.trimIndent()

        val body = FormBody.Builder().add("data", query).build()
        val req = Request.Builder()
            .url("https://overpass-api.de/api/interpreter")
            .header("User-Agent", "ZeminNegarHeritageAndroid/1.0")
            .post(body)
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val text = resp.body?.string() ?: return@use emptyList()
                val json = JSONObject(text)
                val elements = json.optJSONArray("elements") ?: return@use emptyList()
                val out = ArrayList<OsmContextFeature>()

                for (i in 0 until elements.length()) {
                    val el = elements.optJSONObject(i) ?: continue
                    val lat = if (el.has("lat")) el.optDouble("lat") else el.optJSONObject("center")?.optDouble("lat") ?: continue
                    val lon = if (el.has("lon")) el.optDouble("lon") else el.optJSONObject("center")?.optDouble("lon") ?: continue
                    if (!lat.isFinite() || !lon.isFinite()) continue
                    val tags = el.optJSONObject("tags") ?: continue
                    val name = tags.optString("name:fa").ifBlank { tags.optString("name") }

                    val (kind, labelFa) = when {
                        tags.has("historic") -> "historic" to "اثر تاریخی ثبت‌شده"
                        tags.has("waterway") -> "waterway" to "آبراهه/رودخانه"
                        tags.has("highway") -> "road" to "جاده/راه دسترسی"
                        tags.optString("landuse") in listOf("farmland", "orchard") -> "farmland" to "زمین کشاورزی/باغ"
                        tags.optString("landuse") in listOf("quarry", "industrial") -> "quarry" to "معدن/ساخت‌وساز"
                        tags.has("building") -> "building" to "سازه/بنا"
                        else -> "other" to "عارضه زمینی"
                    }
                    if (kind == "other") continue
                    out.add(OsmContextFeature(kind = kind, labelFa = labelFa, name = name, lat = lat, lon = lon))
                }
                out
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchWeatherSoilContext(lat: Double, lon: Double): WeatherSoilContext? = withContext(Dispatchers.IO) {
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.5f&longitude=%.5f&daily=precipitation_sum&past_days=7&forecast_days=0&hourly=soil_moisture_0_to_7cm&timezone=auto",
            lat,
            lon
        )
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "ZeminNegarHeritageAndroid/1.0")
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string() ?: return@use null)

                val daily = json.optJSONObject("daily")
                val precipArr = daily?.optJSONArray("precipitation_sum")
                var totalRain = 0.0
                if (precipArr != null) {
                    for (i in 0 until precipArr.length()) {
                        val v = precipArr.optDouble(i, 0.0)
                        if (v.isFinite()) totalRain += v
                    }
                }
                val dateArr = daily?.optJSONArray("time")
                val dateIso = if (dateArr != null && dateArr.length() > 0) {
                    dateArr.optString(dateArr.length() - 1, "")
                } else ""

                val hourly = json.optJSONObject("hourly")
                val moistArr = hourly?.optJSONArray("soil_moisture_0_to_7cm")
                var latestMoist = 0.0
                if (moistArr != null) {
                    for (i in moistArr.length() - 1 downTo 0) {
                        val v = moistArr.optDouble(i, Double.NaN)
                        if (v.isFinite()) {
                            latestMoist = (v * 100.0).coerceIn(0.0, 100.0)
                            break
                        }
                    }
                }

                val summaryFa = when {
                    totalRain >= 15.0 || latestMoist >= 30.0 ->
                        "رطوبت خاک بالا است؛ زمان مناسبی برای بررسی اثر رطوبتی روی سازه‌های مدفون نیست یا خطر خطای کشاورزی دارد."
                    totalRain >= 3.0 ->
                        "بارش خفیف اخیر ثبت شده؛ شرایط نسبی رطوبت سطحی قابل توجه است."
                    else ->
                        "خاک سطحی خشک است؛ شرایط مطلوب برای برداشت میدانی و تفکیک ریخت‌شناسی."
                }
                WeatherSoilContext(
                    rainfall7dMm = totalRain,
                    soilMoisturePercent = latestMoist,
                    sampledDateIso = dateIso,
                    summaryFa = summaryFa
                )
            }
        }.getOrNull()
    }
}
