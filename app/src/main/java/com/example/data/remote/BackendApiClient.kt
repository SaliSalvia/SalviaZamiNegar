package com.example.data.remote

import android.content.Context
import android.net.Uri
import com.example.data.model.GeoBounds
import com.example.data.model.RemoteRasterLayer
import com.example.data.model.ScalarGrid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ExternalServerConfig(
    val baseUrl: String = "",
    val accessToken: String = ""
) {
    val isConfigured: Boolean get() = baseUrl.startsWith("https://") || baseUrl.startsWith("http://")
}

/**
 * Parses a one-paste server pairing string produced by `deploy-altare.sh`:
 * - `zeminegar://connect?url=https%3A%2F%2F...&token=...`
 * - JSON: `{"url":"https://...","token":"..."}` (or `base_url` / `access_token`)
 * - Multi-line `url=...` / `token=...` text
 */
fun parseServerPairingInput(raw: String): ExternalServerConfig? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null

    fun normalizeUrl(u: String): String? {
        val clean = u.trim().trimEnd('/')
        return if (clean.startsWith("https://") || clean.startsWith("http://")) clean else null
    }

    if (trimmed.lowercase().startsWith("zeminegar://")) {
        val query = trimmed.substringAfter("?", missingDelimiterValue = "")
        if (query.isEmpty()) return null
        val params = runCatching {
            val map = mutableMapOf<String, String>()
            query.split("&").forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val k = java.net.URLDecoder.decode(pair.substring(0, idx), "UTF-8").lowercase()
                    val v = java.net.URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                    map[k] = v
                }
            }
            map
        }.getOrNull() ?: return null
        val url = normalizeUrl(params["url"].orEmpty().ifBlank { params["base_url"].orEmpty() }) ?: return null
        val token = params["token"].orEmpty().ifBlank { params["access_token"].orEmpty() }.trim()
        return ExternalServerConfig(baseUrl = url, accessToken = token)
    }

    if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
        val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
        val url = normalizeUrl(obj.optString("url").ifBlank { obj.optString("base_url") }) ?: return null
        val token = obj.optString("token").ifBlank { obj.optString("access_token") }.trim()
        return ExternalServerConfig(baseUrl = url, accessToken = token)
    }

    var foundUrl: String? = null
    var foundToken = ""
    trimmed.lines().forEach { line ->
        val l = line.trim()
        val lower = l.lowercase()
        when {
            lower.startsWith("url=") -> foundUrl = normalizeUrl(l.substringAfter("="))
            lower.startsWith("base_url=") -> foundUrl = normalizeUrl(l.substringAfter("="))
            lower.startsWith("token=") -> foundToken = l.substringAfter("=").trim()
            lower.startsWith("access_token=") -> foundToken = l.substringAfter("=").trim()
        }
    }
    val validUrl = foundUrl ?: return null
    return ExternalServerConfig(baseUrl = validUrl, accessToken = foundToken)
}

data class RemoteCoverageEntry(
    val layerName: String,
    val status: String,
    val resolutionMeters: Double,
    val date: String,
    val cloudCoverPct: Double?,
    val noteFa: String
)

data class RemoteJobStatus(
    val jobId: String,
    val status: String, // queued, running, done, failed
    val progress: Float,
    val message: String,
    val producedLayers: List<String>,
    val error: String?
)

/**
 * Real configurable HTTPS client connected to our Render/Altare FastAPI backend.
 * Zero hardcoded secrets; handles Render's ~60s cold-start gracefully with longer timeouts.
 */
class BackendApiClient(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("zemin_backend_cfg", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(75, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun loadConfig(): ExternalServerConfig {
        return ExternalServerConfig(
            baseUrl = prefs.getString("base_url", "")?.trim().orEmpty(),
            accessToken = prefs.getString("access_token", "")?.trim().orEmpty()
        )
    }

    fun saveConfig(baseUrl: String, accessToken: String) {
        prefs.edit()
            .putString("base_url", baseUrl.trim().trimEnd('/'))
            .putString("access_token", accessToken.trim())
            .apply()
    }

    private fun Request.Builder.withAuth(token: String): Request.Builder {
        if (token.isNotBlank()) header("Authorization", "Bearer ${token.trim()}")
        return this
    }

    suspend fun testHealth(baseUrl: String, accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        val clean = baseUrl.trim().trimEnd('/')
        if (!(clean.startsWith("https://") || clean.startsWith("http://"))) {
            return@withContext Result.failure(IllegalArgumentException("آدرس سرور باید با https:// یا http:// شروع شود."))
        }
        val req = Request.Builder().url("$clean/health").withAuth(accessToken).get().build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("پاسخ سرور: HTTP ${resp.code}")
                val body = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(body) }.getOrNull()
                val insarMode = when (json?.optString("insar_source_mode")?.lowercase()) {
                    "local" -> "InSAR محلی فعال"
                    "remote" -> "InSAR راه دور فعال"
                    "disabled" -> "InSAR غیرفعال"
                    else -> if (json?.optBoolean("insar_configured") == true) "InSAR فعال" else "InSAR نیازمند URL"
                }
                val fb = if (json?.optBoolean("firebase_storage_cache") == true) "کش Firebase فعال" else "ذخیره روی DB سرور"
                val dbLabel = when (json?.optString("db_backend")?.lowercase()) {
                    "sqlite" -> "SQLite"
                    "postgresql" -> "PostgreSQL"
                    else -> ""
                }
                val s2Grid = json?.optInt("s2_grid_size", 0) ?: 0
                val insarGrid = json?.optInt("insar_grid_size", 0) ?: 0
                val maxAoiM = json?.optInt("max_aoi_width_meters", 0) ?: 0
                val compScenes = json?.optInt("s2_composite_scenes", 0) ?: 0
                val maxCloud = if (json != null && json.has("s2_max_cloud_cover") && !json.isNull("s2_max_cloud_cover")) {
                    json.optDouble("s2_max_cloud_cover", Double.NaN)
                } else Double.NaN
                val profileParts = buildList {
                    if (dbLabel.isNotBlank()) add(dbLabel)
                    if (s2Grid > 0) add("S2 ${s2Grid}×${s2Grid}")
                    if (compScenes > 1) add("میانه $compScenes صحنه")
                    if (maxCloud.isFinite()) add("ابر ≤${maxCloud.toInt()}%")
                    if (insarGrid > 0) add("InSAR ${insarGrid}×${insarGrid}")
                    if (maxAoiM > 0) add("تا ${maxAoiM / 1000}km")
                }
                val profileSuffix = if (profileParts.isNotEmpty()) " · ${profileParts.joinToString(" · ")}" else ""
                "اتصال موفق (HTTP ${resp.code}) · Sentinel-2 STAC آماده · $insarMode · $fb$profileSuffix"
            }
        }
    }

    suspend fun registerArea(
        name: String,
        bounds: GeoBounds,
        areaWidthMeters: Double
    ): Result<String> = withContext(Dispatchers.IO) {
        val cfg = loadConfig()
        if (!cfg.isConfigured) return@withContext Result.failure(IllegalStateException("سرور خارجی تنظیم نشده است."))
        val payload = JSONObject().apply {
            put("name", name.ifBlank { "محدوده بررسی" })
            put("min_lat", bounds.minLat)
            put("max_lat", bounds.maxLat)
            put("min_lon", bounds.minLon)
            put("max_lon", bounds.maxLon)
            put("area_width_meters", areaWidthMeters)
        }
        val req = Request.Builder()
            .url("${cfg.baseUrl}/projects/areas")
            .withAuth(cfg.accessToken)
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("ثبت محدوده ناموفق بود (HTTP ${resp.code}): $body")
                JSONObject(body).getString("area_id")
            }
        }
    }

    suspend fun fetchAreaCoverage(areaId: String): Result<List<RemoteCoverageEntry>> = withContext(Dispatchers.IO) {
        val cfg = loadConfig()
        if (!cfg.isConfigured) return@withContext Result.failure(IllegalStateException("سرور خارجی تنظیم نشده است."))
        val req = Request.Builder()
            .url("${cfg.baseUrl}/areas/$areaId/coverage")
            .withAuth(cfg.accessToken)
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                val arr = JSONObject(body).optJSONArray("layers") ?: JSONArray()
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    RemoteCoverageEntry(
                        layerName = o.optString("layer_name"),
                        status = o.optString("status"),
                        resolutionMeters = o.optDouble("resolution_meters", 10.0),
                        date = o.optString("date"),
                        cloudCoverPct = if (o.has("cloud_cover_pct") && !o.isNull("cloud_cover_pct")) o.optDouble("cloud_cover_pct") else null,
                        noteFa = o.optString("note_fa")
                    )
                }
            }
        }
    }

    suspend fun startProcessingJob(
        areaId: String,
        layers: List<String> = listOf("s2_ndmi", "s2_smtv", "insar_velocity")
    ): Result<String> = withContext(Dispatchers.IO) {
        val cfg = loadConfig()
        if (!cfg.isConfigured) return@withContext Result.failure(IllegalStateException("سرور خارجی تنظیم نشده است."))
        val payload = JSONObject().apply {
            put("layers", JSONArray(layers))
        }
        val req = Request.Builder()
            .url("${cfg.baseUrl}/areas/$areaId/jobs")
            .withAuth(cfg.accessToken)
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}: $body")
                JSONObject(body).getString("job_id")
            }
        }
    }

    suspend fun pollJobStatus(jobId: String): Result<RemoteJobStatus> = withContext(Dispatchers.IO) {
        val cfg = loadConfig()
        if (!cfg.isConfigured) return@withContext Result.failure(IllegalStateException("سرور خارجی تنظیم نشده است."))
        val req = Request.Builder()
            .url("${cfg.baseUrl}/jobs/$jobId")
            .withAuth(cfg.accessToken)
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                val o = JSONObject(body)
                val prodArr = o.optJSONArray("produced_layers") ?: JSONArray()
                RemoteJobStatus(
                    jobId = o.optString("job_id", jobId),
                    status = o.optString("status", "queued"),
                    progress = o.optDouble("progress", 0.0).toFloat(),
                    message = o.optString("message"),
                    producedLayers = List(prodArr.length()) { prodArr.optString(it) },
                    error = if (o.isNull("error")) null else o.optString("error")
                )
            }
        }
    }

    suspend fun fetchLayerGrid(jobId: String, layerName: String): Result<RemoteRasterLayer> = withContext(Dispatchers.IO) {
        val cfg = loadConfig()
        if (!cfg.isConfigured) return@withContext Result.failure(IllegalStateException("سرور خارجی تنظیم نشده است."))
        val req = Request.Builder()
            .url("${cfg.baseUrl}/jobs/$jobId/layers/$layerName")
            .withAuth(cfg.accessToken)
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                val o = JSONObject(body)
                val rows = o.getInt("rows")
                val cols = o.getInt("cols")
                val valArr = o.getJSONArray("values")
                if (rows <= 0 || cols <= 0 || valArr.length() != rows * cols) {
                    throw IllegalStateException("ابعاد شبکه دریافت‌شده از سرور نامعتبر است.")
                }
                val values = FloatArray(valArr.length()) { idx ->
                    val d = valArr.optDouble(idx, 0.0)
                    if (d.isFinite()) d.toFloat() else 0f
                }
                val minLat = o.getDouble("min_lat")
                val maxLat = o.getDouble("max_lat")
                val minLon = o.getDouble("min_lon")
                val maxLon = o.getDouble("max_lon")
                if (!minLat.isFinite() || !maxLat.isFinite() || !minLon.isFinite() || !maxLon.isFinite() || maxLat <= minLat || maxLon <= minLon) {
                    throw IllegalStateException("مختصات محدوده لایه نامعتبر است.")
                }
                val bounds = GeoBounds(minLat = minLat, maxLat = maxLat, minLon = minLon, maxLon = maxLon)
                val rawMin = o.optDouble("min_value", 0.0)
                val rawMax = o.optDouble("max_value", 1.0)
                val minV = if (rawMin.isFinite()) rawMin.toFloat() else 0f
                val maxV = if (rawMax.isFinite()) rawMax.toFloat() else 1f
                RemoteRasterLayer(
                    layerName = o.optString("layer_name", layerName),
                    source = o.optString("source"),
                    resolutionMeters = o.optDouble("resolution_meters", 20.0),
                    sceneDate = o.optString("scene_date"),
                    cloudCoverPct = if (o.has("cloud_cover_pct") && !o.isNull("cloud_cover_pct")) o.optDouble("cloud_cover_pct") else null,
                    noteFa = o.optString("note_fa"),
                    grid = ScalarGrid(
                        rows = rows,
                        cols = cols,
                        bounds = bounds,
                        values = values,
                        minValue = minV,
                        maxValue = maxV,
                        unit = o.optString("unit", "")
                    )
                )
            }
        }
    }

    suspend fun syncReview(
        candidateKey: String,
        decision: String,
        reason: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cfg = loadConfig()
        if (!cfg.isConfigured) return@withContext Result.failure(IllegalStateException("سرور خارجی تنظیم نشده است."))
        val payload = JSONObject().apply {
            put("decision", decision)
            put("reason", reason)
        }
        val encodedKey = Uri.encode(candidateKey)
        val req = Request.Builder()
            .url("${cfg.baseUrl}/candidates/$encodedKey/reviews")
            .withAuth(cfg.accessToken)
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            }
        }
    }

    suspend fun syncFieldReport(
        clientUuid: String,
        candidateKey: String,
        lat: Double,
        lon: Double,
        findingTypeFa: String,
        observationFa: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cfg = loadConfig()
        if (!cfg.isConfigured) {
            return@withContext Result.failure(IllegalStateException("سرور خارجی تنظیم نشده است."))
        }
        val payload = JSONObject().apply {
            put("client_uuid", clientUuid)
            put("candidate_key", candidateKey)
            put("lat", lat)
            put("lon", lon)
            put("finding_type", findingTypeFa)
            put("observation", observationFa)
        }
        val req = Request.Builder()
            .url("${cfg.baseUrl}/field-reports")
            .withAuth(cfg.accessToken)
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            }
        }
    }
}
