package com.example.data

import com.example.data.local.BookmarkDao
import com.example.data.local.BookmarkEntity
import com.example.data.local.CandidateReviewEntity
import com.example.data.local.FieldReportEntity
import com.example.data.local.GridEncoding
import com.example.data.local.ReviewAndReportDao
import com.example.data.local.SurveyDao
import com.example.data.local.SurveyEntity
import com.example.data.local.toItem
import com.example.data.local.toLoadedSurvey
import com.example.data.local.toModel
import com.example.data.local.toRecord
import com.example.data.local.toSummary
import com.example.data.model.BookmarkCategory
import com.example.data.model.BookmarkedPoint
import com.example.data.model.FieldReportItem
import com.example.data.model.GeoBounds
import com.example.data.model.GeoPoint
import com.example.data.model.LoadedSurvey
import com.example.data.model.PointTelemetry
import com.example.data.model.RemoteRasterLayer
import com.example.data.model.ReviewDecision
import com.example.data.model.SurveyMode
import com.example.data.model.SurveyProjectSummary
import com.example.data.remote.ContextRemoteDataSource
import com.example.data.remote.DemRemoteDataSource
import com.example.domain.CandidateReviewRecord
import com.example.domain.GeoPolygonUtils
import com.example.domain.ImportedDataset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale
import java.util.UUID
import kotlin.math.exp
import kotlin.math.sin

data class HeritagePresetSite(
    val nameFa: String,
    val regionFa: String,
    val lat: Double,
    val lon: Double,
    val recommendedWidthMeters: Double
)

object HeritagePresets {
    val sites = listOf(
        HeritagePresetSite("تخت جمشید (پارسه)", "فارس", 29.9352, 52.8916, 1200.0),
        HeritagePresetSite("زیگورات چغازنبیل", "خوزستان", 32.0091, 48.5214, 1000.0),
        HeritagePresetSite("تپه سیلک", "کاشان", 33.9688, 51.4048, 800.0),
        HeritagePresetSite("قلعه الموت", "قزوین", 36.4446, 50.5861, 1000.0)
    )
}

class SurveyRepository(
    private val dao: SurveyDao,
    private val reviewDao: ReviewAndReportDao,
    private val bookmarkDao: BookmarkDao,
    private val demRemote: DemRemoteDataSource,
    private val contextRemote: ContextRemoteDataSource
) {

    val allProjects: Flow<List<SurveyProjectSummary>> = dao.observeAll().map { list ->
        list.map { it.toSummary() }
    }

    val allBookmarks: Flow<List<BookmarkedPoint>> = bookmarkDao.observeAll().map { list ->
        list.map { it.toModel() }
    }

    suspend fun saveBookmark(
        name: String,
        note: String,
        category: BookmarkCategory,
        lat: Double,
        lon: Double,
        zoom: Double,
        pitch: Double,
        elevationMeters: Float?,
        slopeDeg: Float?
    ): Long {
        return bookmarkDao.insert(
            BookmarkEntity(
                name = name.trim().ifBlank { "نقطه نشانه‌گذاری‌شده" },
                note = note.trim(),
                categoryName = category.name,
                lat = lat,
                lon = lon,
                zoom = zoom,
                pitch = pitch,
                elevationMeters = elevationMeters,
                slopeDeg = slopeDeg
            )
        )
    }

    suspend fun deleteBookmark(id: Long) {
        bookmarkDao.deleteById(id)
    }

    suspend fun fetchPointTelemetry(lat: Double, lon: Double): Result<PointTelemetry> {
        return demRemote.fetchPointTelemetry(lat, lon)
    }

    fun observeReviews(surveyId: Long): Flow<Map<String, CandidateReviewRecord>> {
        return reviewDao.observeReviews(surveyId).map { list ->
            list.associate { it.candidateKey to it.toRecord() }
        }
    }

    fun observeFieldReports(surveyId: Long): Flow<List<FieldReportItem>> {
        return reviewDao.observeFieldReports(surveyId).map { list ->
            list.map { it.toItem() }
        }
    }

    suspend fun saveReview(surveyId: Long, candidateKey: String, decision: ReviewDecision, reason: String) {
        reviewDao.upsertReview(
            CandidateReviewEntity(
                surveyId = surveyId,
                candidateKey = candidateKey,
                decisionName = decision.name,
                reason = reason.trim(),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun saveFieldReport(
        surveyId: Long,
        candidateKey: String,
        lat: Double,
        lon: Double,
        findingTypeFa: String,
        observationFa: String
    ): FieldReportItem {
        val uuid = UUID.randomUUID().toString()
        val entity = FieldReportEntity(
            clientUuid = uuid,
            surveyId = surveyId,
            candidateKey = candidateKey,
            lat = lat,
            lon = lon,
            findingTypeFa = findingTypeFa,
            observationFa = observationFa.trim(),
            createdAt = System.currentTimeMillis(),
            syncedToServer = false
        )
        val id = reviewDao.insertFieldReport(entity)
        return entity.copy(id = id).toItem()
    }

    suspend fun markReportSynced(id: Long) {
        reviewDao.markReportSynced(id)
    }

    suspend fun ensureEducationalSampleSeeded() {
        if (dao.count() > 0) return
        val size = 56
        val bounds = GeoBounds(
            minLat = 33.9652,
            maxLat = 33.9724,
            minLon = 51.4004,
            maxLon = 51.4092
        )
        val vals = FloatArray(size * size)
        var minV = Float.POSITIVE_INFINITY
        var maxV = Float.NEGATIVE_INFINITY
        for (r in 0 until size) {
            val ny = (r.toFloat() / (size - 1)) * 2f - 1f
            for (c in 0 until size) {
                val nx = (c.toFloat() / (size - 1)) * 2f - 1f
                // Regional slope + realistic archaeological tell + aligned qanat-like shafts for educational preview
                val regionalSlope = 962f + nx * 9.5f - ny * 7.2f + 1.4f * sin(nx * 2.5f)
                val mainMound = 8.4f * exp(-((nx + 0.18f) * (nx + 0.18f) + (ny - 0.12f) * (ny - 0.12f)) / 0.085f)
                val sink1 = -4.6f * exp(-((nx - 0.48f) * (nx - 0.48f) + (ny + 0.36f) * (ny + 0.36f)) / 0.018f)
                val sink2 = -4.1f * exp(-((nx - 0.18f) * (nx - 0.18f) + (ny + 0.36f) * (ny + 0.36f)) / 0.018f)
                val sink3 = -4.4f * exp(-((nx + 0.12f) * (nx + 0.12f) + (ny + 0.36f) * (ny + 0.36f)) / 0.018f)
                val sink4 = -3.9f * exp(-((nx + 0.42f) * (nx + 0.42f) + (ny + 0.36f) * (ny + 0.36f)) / 0.018f)
                val v = regionalSlope + mainMound + sink1 + sink2 + sink3 + sink4
                vals[r * size + c] = v
                if (v < minV) minV = v
                if (v > maxV) maxV = v
            }
        }
        val entity = SurveyEntity(
            name = "نمونه آموزشی — تپه و زنجیره قنات",
            modeName = SurveyMode.SURFACE_DEM.name,
            minLat = bounds.minLat,
            maxLat = bounds.maxLat,
            minLon = bounds.minLon,
            maxLon = bounds.maxLon,
            areaWidthMeters = 800.0,
            sourceLabel = "مدل آموزشی مصنوعی (آشنایی با MSRM، گودی بسته و هم‌راستایی قنات)",
            resolutionMeters = 14.5,
            rows = size,
            cols = size,
            minValue = minV,
            maxValue = maxV,
            unit = "m",
            valuesBase64 = GridEncoding.encodeFloatArray(vals),
            crossValidationRmse = null,
            crossValidationNote = "نمونه آموزشی برای یادگیری کارت شواهد و بازبینی کارشناس؛ برای داده واقعی اسکن آنلاین بگیرید.",
            isSample = true
        )
        dao.insert(entity)
    }

    suspend fun fetchAndSaveOnlineDem(
        name: String,
        centerLat: Double,
        centerLon: Double,
        areaWidthMeters: Double,
        boundsOverride: GeoBounds? = null,
        polygonMask: List<GeoPoint> = emptyList(),
        onProgress: (Float, String) -> Unit
    ): Result<LoadedSurvey> {
        val fetchResult = if (boundsOverride != null) {
            demRemote.fetchDemGridForBounds(
                bounds = boundsOverride,
                targetGridSize = 64,
                onProgress = onProgress
            )
        } else {
            demRemote.fetchDemGrid(
                centerLat = centerLat,
                centerLon = centerLon,
                areaWidthMeters = areaWidthMeters,
                targetGridSize = 64,
                onProgress = onProgress
            )
        }
        if (fetchResult.isFailure) {
            return Result.failure(fetchResult.exceptionOrNull() ?: IllegalStateException("خطا در دریافت داده ارتفاعی آنلاین."))
        }
        val dem = fetchResult.getOrThrow()
        val g = dem.grid
        val effectiveWidth = if (boundsOverride != null) GeoPolygonUtils.approxWidthMeters(g.bounds) else areaWidthMeters

        onProgress(0.88f, "دریافت لایه زمینه OpenStreetMap برای توضیح جایگزین…")
        val osmFeatures = contextRemote.fetchOsmContext(g.bounds)

        onProgress(0.94f, "دریافت رطوبت خاک و بارش اخیر Open-Meteo…")
        val weatherCtx = contextRemote.fetchWeatherSoilContext(g.bounds.centerLat, g.bounds.centerLon)

        val entity = SurveyEntity(
            name = name.ifBlank { String.format(Locale.US, "اسکن DEM (%.4f, %.4f)", g.bounds.centerLat, g.bounds.centerLon) },
            modeName = SurveyMode.SURFACE_DEM.name,
            minLat = g.bounds.minLat,
            maxLat = g.bounds.maxLat,
            minLon = g.bounds.minLon,
            maxLon = g.bounds.maxLon,
            areaWidthMeters = effectiveWidth,
            sourceLabel = dem.sourceLabel,
            resolutionMeters = dem.resolutionMeters,
            rows = g.rows,
            cols = g.cols,
            minValue = g.minValue,
            maxValue = g.maxValue,
            unit = g.unit,
            valuesBase64 = GridEncoding.encodeFloatArray(g.values),
            osmContextJson = GridEncoding.encodeOsmFeatures(osmFeatures),
            weatherContextJson = GridEncoding.encodeWeatherContext(weatherCtx),
            crossValidationRmse = dem.crossValidationRmse,
            crossValidationNote = dem.crossValidationNote,
            isSample = false,
            polygonMaskJson = GridEncoding.encodePolygonMask(polygonMask)
        )
        val id = dao.insert(entity)
        val saved = dao.getById(id) ?: entity.copy(id = id)
        return Result.success(saved.toLoadedSurvey())
    }

    suspend fun refreshContextLayers(surveyId: Long): LoadedSurvey? {
        val existing = dao.getById(surveyId) ?: return null
        val bounds = GeoBounds(existing.minLat, existing.maxLat, existing.minLon, existing.maxLon)
        val osm = contextRemote.fetchOsmContext(bounds)
        val weather = contextRemote.fetchWeatherSoilContext(bounds.centerLat, bounds.centerLon)
        val updated = existing.copy(
            osmContextJson = GridEncoding.encodeOsmFeatures(osm),
            weatherContextJson = GridEncoding.encodeWeatherContext(weather)
        )
        dao.insert(updated)
        return updated.toLoadedSurvey()
    }

    suspend fun saveRemoteLayers(
        surveyId: Long,
        newLayers: Map<String, RemoteRasterLayer>
    ): LoadedSurvey? {
        val existing = dao.getById(surveyId) ?: return null
        val merged = LinkedHashMap(GridEncoding.decodeRemoteLayers(existing.remoteLayersJson))
        merged.putAll(newLayers)
        val updated = existing.copy(remoteLayersJson = GridEncoding.encodeRemoteLayers(merged))
        dao.insert(updated)
        return updated.toLoadedSurvey()
    }

    suspend fun saveImportedDataset(dataset: ImportedDataset): LoadedSurvey {
        val g = dataset.grid
        val entity = SurveyEntity(
            name = dataset.suggestedName,
            modeName = dataset.mode.name,
            minLat = g.bounds.minLat,
            maxLat = g.bounds.maxLat,
            minLon = g.bounds.minLon,
            maxLon = g.bounds.maxLon,
            areaWidthMeters = dataset.areaWidthMeters,
            sourceLabel = dataset.sourceLabel,
            resolutionMeters = (dataset.areaWidthMeters / (g.cols - 1).coerceAtLeast(1)).coerceAtLeast(0.1),
            rows = g.rows,
            cols = g.cols,
            minValue = g.minValue,
            maxValue = g.maxValue,
            unit = g.unit,
            valuesBase64 = GridEncoding.encodeFloatArray(g.values),
            points3dJson = GridEncoding.encodePoints3D(dataset.points3D),
            crossValidationRmse = null,
            crossValidationNote = "داده واردشده توسط کاربر از فایل محلی (${dataset.pointCount} نقطه خام).",
            isSample = false
        )
        val id = dao.insert(entity)
        return (dao.getById(id) ?: entity.copy(id = id)).toLoadedSurvey()
    }

    suspend fun loadSurvey(id: Long): LoadedSurvey? {
        return dao.getById(id)?.toLoadedSurvey()
    }

    suspend fun deleteSurvey(id: Long) {
        reviewDao.deleteReviewsForSurvey(id)
        reviewDao.deleteReportsForSurvey(id)
        dao.deleteById(id)
    }
}
