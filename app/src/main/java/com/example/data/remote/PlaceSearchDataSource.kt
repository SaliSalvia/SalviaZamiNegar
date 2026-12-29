package com.example.data.remote

import com.example.data.model.PlaceSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Free, key-free place & coordinate search backed by OpenStreetMap Nominatim.
 * Supports Persian and English queries as well as direct lat/lon coordinate input.
 */
class PlaceSearchDataSource {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun search(rawQuery: String): Result<List<PlaceSearchResult>> = withContext(Dispatchers.IO) {
        val trimmed = rawQuery.trim()
        if (trimmed.length < 2) return@withContext Result.success(emptyList())

        // 1) Check direct numeric coordinate input first (supports Persian/Arabic digits)
        parseCoordinates(trimmed)?.let { (lat, lon) ->
            return@withContext Result.success(
                listOf(
                    PlaceSearchResult(
                        displayName = String.format(Locale.US, "مختصات مستقیم: %.5f, %.5f", lat, lon),
                        shortName = String.format(Locale.US, "%.5f, %.5f", lat, lon),
                        lat = lat,
                        lon = lon,
                        typeLabel = "مختصات"
                    )
                )
            )
        }

        // 2) Free Nominatim search (Persian + English)
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=7&accept-language=fa,en&q=$encoded"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "ZeminNegarHeritageAndroid/1.0 (free-3d-map)")
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.code == 429) {
                    throw IOException("محدودیت موقت سرویس جست‌وجو؛ لطفاً چند لحظه بعد دوباره تلاش کنید.")
                }
                if (!resp.isSuccessful) {
                    throw IOException("خطا در جست‌وجو (HTTP ${resp.code})")
                }
                val body = resp.body?.string().orEmpty().trim()
                if (!body.startsWith("[")) {
                    throw IOException("پاسخ نامعتبر از سرویس جست‌وجو؛ لطفاً دوباره تلاش کنید یا مختصات وارد نمایید.")
                }
                val arr = JSONArray(body)
                val out = ArrayList<PlaceSearchResult>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val lat = o.optDouble("lat", Double.NaN)
                    val lon = o.optDouble("lon", Double.NaN)
                    if (!lat.isFinite() || !lon.isFinite() || lat !in -85.0..85.0 || lon !in -180.0..180.0) continue
                    val full = o.optString("display_name")
                    val name = o.optString("name").ifBlank { full.substringBefore(",").trim() }
                    val typeRaw = o.optString("addresstype").ifBlank { o.optString("type") }
                    out.add(
                        PlaceSearchResult(
                            displayName = full,
                            shortName = name.ifBlank { full.take(32) },
                            lat = lat,
                            lon = lon,
                            typeLabel = mapTypeLabelFa(typeRaw)
                        )
                    )
                }
                out
            }
        }
    }

    private fun parseCoordinates(raw: String): Pair<Double, Double>? {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                '٫' -> sb.append('.')
                '،' -> sb.append(',')
                '−', '–', '—' -> sb.append('-')
                else -> sb.append(ch)
            }
        }
        val normalized = sb.toString().trim()
        val match = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*[,;\s]\s*(-?\d+(?:\.\d+)?)\s*$""").matchEntire(normalized)
            ?: return null
        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lon = match.groupValues[2].toDoubleOrNull() ?: return null
        if (!lat.isFinite() || !lon.isFinite() || lat !in -85.0..85.0 || lon !in -180.0..180.0) return null
        return lat to lon
    }

    private fun mapTypeLabelFa(raw: String): String {
        return when (raw.lowercase(Locale.US)) {
            "city", "town" -> "شهر"
            "village", "hamlet" -> "روستا"
            "county", "state", "province" -> "استان/شهرستان"
            "country" -> "کشور"
            "peak", "mountain", "hill", "volcano" -> "قله/ارتفاع"
            "archaeological_site", "ruins", "historic", "monument", "castle" -> "محوطه تاریخی"
            "suburb", "neighbourhood", "quarter" -> "محله"
            "road", "street" -> "مسیر"
            "river", "stream", "lake", "reservoir", "water" -> "آب/رود"
            else -> "مکان"
        }
    }
}
