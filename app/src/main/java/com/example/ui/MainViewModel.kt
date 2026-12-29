package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.SurveyRepository
import com.example.data.local.AppDatabase
import com.example.data.model.AnalysisLayer
import com.example.data.model.ColormapKind
import com.example.data.model.FieldReportItem
import com.example.data.model.LayerCoverageItem
import com.example.data.model.LoadedSurvey
import com.example.data.model.MapBasemap
import com.example.data.model.ProcessedAnalysis
import com.example.data.model.ProfileSample
import com.example.data.model.RemoteRasterLayer
import com.example.data.model.ReviewDecision
import com.example.data.model.ScreeningCandidate
import com.example.data.model.SurveyProjectSummary
import com.example.data.remote.BackendApiClient
import com.example.data.remote.ContextRemoteDataSource
import com.example.data.remote.DemRemoteDataSource
import com.example.data.remote.ExternalServerConfig
import com.example.data.remote.SatelliteTileDataSource
import com.example.domain.CandidateFusionEngine
import com.example.domain.CandidateReviewRecord
import com.example.domain.ExportFormat
import com.example.domain.SurveyFormatConverter
import com.example.domain.TerrainAnalysisEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

enum class AppTab(val labelFa: String) {
    MAP_EXPLORER("نقشه و اسکن"),
    ANALYSIS_2D("تحلیل و نمودار"),
    VIEWER_3D("مقطع ۳بعدی"),
    PROJECTS("پروژه‌ها"),
    GUIDE("اعتبارسنجی")
}

data class ScanFetchState(
    val isLoading: Boolean = false,
    val progress: Float = 0f,
    val statusText: String = "",
    val errorMessage: String? = null
)

data class InspectedPoint(
    val row: Int,
    val col: Int,
    val lat: Double,
    val lon: Double,
    val rawValue: Float,
    val lrmValue: Float,
    val tpiValue: Float,
    val slopeDeg: Float
)

data class MainUiState(
    val activeTab: AppTab = AppTab.MAP_EXPLORER,
    val selectedSurvey: LoadedSurvey? = null,
    val satelliteTexture: Bitmap? = null,
    val isFetchingSatelliteTexture: Boolean = false,
    val isRefreshingContext: Boolean = false,
    val processedAnalysis: ProcessedAnalysis? = null,
    val candidates: List<ScreeningCandidate> = emptyList(),
    val coverageItems: List<LayerCoverageItem> = emptyList(),
    val fieldReports: List<FieldReportItem> = emptyList(),
    val activeCandidateKey: String? = null,
    val isProcessingLayer: Boolean = false,
    val activeLayer: AnalysisLayer = AnalysisLayer.MSRM,
    val colormap: ColormapKind = ColormapKind.RADAR_THERMAL,
    val mapBasemap: MapBasemap = MapBasemap.SATELLITE,
    val mapCenterLat: Double = 29.9352,
    val mapCenterLon: Double = 52.8916,
    val mapZoom: Int = 15,
    val mapScanWidthMeters: Double = 1000.0,
    val mapOverlayOpacity: Float = 0.60f,
    val showMapOverlay: Boolean = true,
    val showContours: Boolean = true,
    val showAnomalies: Boolean = true,
    val showOsmContext: Boolean = true,
    val filterRadiusCells: Int = 5,
    val contourLevels: Int = 12,
    val anomalySigma: Float = 1.45f,
    val verticalExaggeration: Float = 2.4f,
    val drapeSatelliteOn3D: Boolean = true,
    val profileSamples: List<ProfileSample> = emptyList(),
    val profileStart: Pair<Float, Float>? = null,
    val profileEnd: Pair<Float, Float>? = null,
    val isProfileToolActive: Boolean = false,
    val inspectedPoint: InspectedPoint? = null,
    val scanFetchState: ScanFetchState = ScanFetchState(),
    val serverConfig: ExternalServerConfig = ExternalServerConfig(),
    val serverHealthText: String? = null,
    val serverHealthOk: Boolean = false,
    val isRunningCloudJob: Boolean = false,
    val cloudJobProgress: Float = 0f,
    val cloudJobStatusText: String = "",
    val showNewScanSheet: Boolean = false,
    val showExportSheet: Boolean = false,
    val showServerSheet: Boolean = false,
    val pendingExportContent: String? = null,
    val pendingExportFileName: String? = null,
    val userMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val backendApi = BackendApiClient(application)
    private val repository: SurveyRepository = SurveyRepository(
        dao = db.surveyDao(),
        reviewDao = db.reviewAndReportDao(),
        demRemote = DemRemoteDataSource(),
        contextRemote = ContextRemoteDataSource()
    )

    val projects: StateFlow<List<SurveyProjectSummary>> = repository.allProjects
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _uiState = MutableStateFlow(MainUiState(serverConfig = backendApi.loadConfig()))
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var reviewObserverJob: Job? = null
    private var reportObserverJob: Job? = null
    private var recomputeJob: Job? = null
    private var satelliteFetchJob: Job? = null
    private var latestReviews: Map<String, CandidateReviewRecord> = emptyMap()

    init {
        viewModelScope.launch {
            repository.ensureEducationalSampleSeeded()
            projects.collect { list ->
                if (_uiState.value.selectedSurvey == null && list.isNotEmpty()) {
                    openProject(list.first().id, targetTab = null)
                }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun setShowNewScanSheet(show: Boolean) {
        _uiState.update {
            it.copy(
                showNewScanSheet = show,
                scanFetchState = if (show) ScanFetchState() else it.scanFetchState
            )
        }
    }

    fun setShowExportSheet(show: Boolean) {
        _uiState.update { it.copy(showExportSheet = show) }
    }

    fun setShowServerSheet(show: Boolean) {
        _uiState.update { it.copy(showServerSheet = show, serverHealthText = null) }
    }

    fun openCandidateCard(key: String?) {
        _uiState.update { it.copy(activeCandidateKey = key) }
    }

    fun clearUserMessage() {
        _uiState.update { it.copy(userMessage = null) }
    }

    fun clearPendingExport() {
        _uiState.update { it.copy(pendingExportContent = null, pendingExportFileName = null) }
    }

    fun updateMapCamera(lat: Double, lon: Double, zoom: Int = _uiState.value.mapZoom) {
        _uiState.update {
            it.copy(
                mapCenterLat = lat.coerceIn(-80.0, 80.0),
                mapCenterLon = lon.coerceIn(-180.0, 180.0),
                mapZoom = zoom.coerceIn(5, 18)
            )
        }
    }

    fun setMapBasemap(basemap: MapBasemap) {
        _uiState.update { it.copy(mapBasemap = basemap) }
        val current = _uiState.value.selectedSurvey ?: return
        fetchSatelliteTextureFor(current)
    }

    fun setMapScanWidth(widthMeters: Double) {
        _uiState.update { it.copy(mapScanWidthMeters = widthMeters.coerceIn(300.0, 3500.0)) }
    }

    fun setMapOverlayOpacity(alpha: Float) {
        _uiState.update { it.copy(mapOverlayOpacity = alpha.coerceIn(0f, 1f)) }
    }

    fun toggleMapOverlay() {
        _uiState.update { it.copy(showMapOverlay = !it.showMapOverlay) }
    }

    fun toggleOsmContext() {
        _uiState.update { it.copy(showOsmContext = !it.showOsmContext) }
    }

    fun toggleDrapeSatelliteOn3D() {
        _uiState.update { it.copy(drapeSatelliteOn3D = !it.drapeSatelliteOn3D) }
    }

    fun openProject(id: Long, targetTab: AppTab? = AppTab.MAP_EXPLORER) {
        viewModelScope.launch {
            val loaded = repository.loadSurvey(id) ?: return@launch
            latestReviews = emptyMap()
            observeSurveyMetadata(id)
            _uiState.update {
                it.copy(
                    selectedSurvey = loaded,
                    satelliteTexture = null,
                    isProcessingLayer = true,
                    inspectedPoint = null,
                    activeCandidateKey = null,
                    profileSamples = emptyList(),
                    profileStart = null,
                    profileEnd = null,
                    mapCenterLat = loaded.summary.centerLat,
                    mapCenterLon = loaded.summary.centerLon,
                    mapScanWidthMeters = loaded.summary.areaWidthMeters.coerceIn(300.0, 3500.0),
                    activeTab = targetTab ?: it.activeTab,
                    showMapOverlay = true
                )
            }
            scheduleRecompute(loaded, debounceMs = 0L)
            fetchSatelliteTextureFor(loaded)
        }
    }

    private fun observeSurveyMetadata(surveyId: Long) {
        reviewObserverJob?.cancel()
        reviewObserverJob = viewModelScope.launch {
            repository.observeReviews(surveyId).collect { reviews ->
                latestReviews = reviews
                rebuildCandidatesAndCoverage()
            }
        }
        reportObserverJob?.cancel()
        reportObserverJob = viewModelScope.launch {
            repository.observeFieldReports(surveyId).collect { reports ->
                _uiState.update { it.copy(fieldReports = reports) }
            }
        }
    }

    fun saveCandidateReview(decision: ReviewDecision, reason: String) {
        val st = _uiState.value
        val surveyId = st.selectedSurvey?.summary?.id ?: return
        val key = st.activeCandidateKey ?: return
        viewModelScope.launch {
            repository.saveReview(surveyId, key, decision, reason)
            var synced = false
            if (st.serverConfig.isConfigured) {
                synced = backendApi.syncReview(key, decision.name, reason.trim()).isSuccess
            }
            _uiState.update {
                it.copy(
                    activeCandidateKey = null,
                    userMessage = if (synced) {
                        "نظر بازبینی (${decision.labelFa}) ذخیره و با سرور همگام شد."
                    } else {
                        "نظر بازبینی (${decision.labelFa}) به‌صورت آفلاین ذخیره شد."
                    }
                )
            }
        }
    }

    fun saveOfflineFieldReport(findingTypeFa: String, observationFa: String) {
        val st = _uiState.value
        val surveyId = st.selectedSurvey?.summary?.id ?: return
        val key = st.activeCandidateKey ?: return
        val cand = st.candidates.firstOrNull { it.key == key } ?: return
        viewModelScope.launch {
            val saved = repository.saveFieldReport(
                surveyId = surveyId,
                candidateKey = key,
                lat = cand.lat,
                lon = cand.lon,
                findingTypeFa = findingTypeFa,
                observationFa = observationFa
            )
            if (st.serverConfig.isConfigured) {
                val syncRes = backendApi.syncFieldReport(
                    clientUuid = saved.clientUuid,
                    candidateKey = key,
                    lat = cand.lat,
                    lon = cand.lon,
                    findingTypeFa = findingTypeFa,
                    observationFa = observationFa
                )
                if (syncRes.isSuccess) {
                    repository.markReportSynced(saved.id)
                    _uiState.update { it.copy(userMessage = "گزارش میدانی ذخیره و با سرور همگام شد.") }
                    return@launch
                }
            }
            _uiState.update { it.copy(userMessage = "گزارش میدانی به‌صورت آفلاین (با شناسه یکتا) ذخیره شد.") }
        }
    }

    fun refreshContextLayers() {
        val surveyId = _uiState.value.selectedSurvey?.summary?.id ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingContext = true) }
            val updated = repository.refreshContextLayers(surveyId)
            _uiState.update { it.copy(isRefreshingContext = false) }
            if (updated != null && _uiState.value.selectedSurvey?.summary?.id == surveyId) {
                _uiState.update {
                    it.copy(
                        selectedSurvey = updated,
                        userMessage = "لایه زمینه OpenStreetMap و رطوبت خاک به‌روزرسانی شد."
                    )
                }
                rebuildCandidatesAndCoverage()
            }
        }
    }

    fun runRemoteSatelliteJob() {
        val st = _uiState.value
        val survey = st.selectedSurvey ?: return
        if (!st.serverConfig.isConfigured) {
            _uiState.update { it.copy(showServerSheet = true) }
            return
        }
        if (st.isRunningCloudJob) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRunningCloudJob = true,
                    cloudJobProgress = 0.08f,
                    cloudJobStatusText = "ثبت محدوده در سرور (در صورت خواب بودن Render ممکن است ~۵۰ ثانیه طول بکشد)…"
                )
            }
            val areaRes = backendApi.registerArea(
                name = survey.summary.name,
                bounds = survey.rawGrid.bounds,
                areaWidthMeters = survey.summary.areaWidthMeters
            )
            if (areaRes.isFailure) {
                _uiState.update {
                    it.copy(
                        isRunningCloudJob = false,
                        cloudJobStatusText = "",
                        userMessage = "خطا در اتصال به سرور: ${areaRes.exceptionOrNull()?.message}"
                    )
                }
                return@launch
            }
            val areaId = areaRes.getOrThrow()

            _uiState.update {
                it.copy(cloudJobProgress = 0.18f, cloudJobStatusText = "ارسال درخواست پردازش Sentinel-2 و InSAR…")
            }
            val jobRes = backendApi.startProcessingJob(
                areaId = areaId,
                layers = listOf("s2_ndmi", "s2_smtv", "insar_velocity")
            )
            if (jobRes.isFailure) {
                _uiState.update {
                    it.copy(
                        isRunningCloudJob = false,
                        cloudJobStatusText = "",
                        userMessage = "شروع پردازش ناموفق بود: ${jobRes.exceptionOrNull()?.message}"
                    )
                }
                return@launch
            }
            val jobId = jobRes.getOrThrow()

            var produced: List<String> = emptyList()
            var finalMsg = ""
            var succeeded = false
            var consecutiveErrors = 0
            for (attempt in 0 until 40) {
                delay(2500L)
                val statusRes = backendApi.pollJobStatus(jobId)
                if (statusRes.isFailure) {
                    consecutiveErrors++
                    if (consecutiveErrors >= 5) {
                        finalMsg = statusRes.exceptionOrNull()?.message ?: "قطع ارتباط با سرور"
                        break
                    }
                    continue
                }
                consecutiveErrors = 0
                val jobStatus = statusRes.getOrThrow()
                _uiState.update {
                    it.copy(
                        cloudJobProgress = jobStatus.progress.coerceIn(0.2f, 0.92f),
                        cloudJobStatusText = jobStatus.message.ifBlank { "در حال پردازش ابری…" }
                    )
                }
                if (jobStatus.status == "done") {
                    produced = jobStatus.producedLayers
                    finalMsg = jobStatus.message
                    succeeded = true
                    break
                }
                if (jobStatus.status == "failed") {
                    finalMsg = jobStatus.error ?: jobStatus.message
                    break
                }
            }

            if (!succeeded) {
                _uiState.update {
                    it.copy(
                        isRunningCloudJob = false,
                        cloudJobStatusText = "",
                        userMessage = "پردازش ابری تکمیل نشد: ${finalMsg.ifBlank { "مهلت انتظار پایان یافت" }}"
                    )
                }
                return@launch
            }

            val fetched = LinkedHashMap<String, RemoteRasterLayer>()
            for (layerName in produced) {
                val layerRes = backendApi.fetchLayerGrid(jobId, layerName)
                layerRes.getOrNull()?.let { fetched[layerName] = it }
            }

            if (fetched.isNotEmpty()) {
                val updated = repository.saveRemoteLayers(survey.summary.id, fetched)
                if (updated != null && _uiState.value.selectedSurvey?.summary?.id == survey.summary.id) {
                    _uiState.update {
                        it.copy(
                            selectedSurvey = updated,
                            isRunningCloudJob = false,
                            cloudJobProgress = 1f,
                            cloudJobStatusText = "",
                            userMessage = "${fetched.size} لایه واقعی از سرور دریافت و در شواهد کاندیدها ادغام شد."
                        )
                    }
                    rebuildCandidatesAndCoverage()
                    return@launch
                }
            }

            _uiState.update {
                it.copy(
                    isRunningCloudJob = false,
                    cloudJobProgress = 0f,
                    cloudJobStatusText = "",
                    userMessage = finalMsg.ifBlank { "لایه جدیدی برای این محدوده در دسترس نبود." }
                )
            }
        }
    }

    fun testExternalServer(baseUrl: String, token: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(serverHealthText = "در حال بررسی اتصال /health…", serverHealthOk = false) }
            val res = backendApi.testHealth(baseUrl, token)
            _uiState.update {
                if (res.isSuccess) {
                    it.copy(serverHealthText = res.getOrThrow(), serverHealthOk = true)
                } else {
                    it.copy(serverHealthText = "خطا: ${res.exceptionOrNull()?.message}", serverHealthOk = false)
                }
            }
        }
    }

    fun saveExternalServerConfig(baseUrl: String, token: String) {
        backendApi.saveConfig(baseUrl, token)
        val cfg = backendApi.loadConfig()
        _uiState.update {
            it.copy(
                serverConfig = cfg,
                showServerSheet = false,
                userMessage = if (cfg.isConfigured) "تنظیمات سرور خارجی ذخیره شد." else "اتصال محلی فعال است."
            )
        }
        rebuildCandidatesAndCoverage()
    }

    fun disconnectExternalServer() {
        backendApi.saveConfig("", "")
        _uiState.update {
            it.copy(
                serverConfig = ExternalServerConfig(),
                serverHealthText = null,
                showServerSheet = false,
                userMessage = "اتصال سرور قطع شد؛ پردازش محلی فعال است."
            )
        }
        rebuildCandidatesAndCoverage()
    }

    fun deleteProject(id: Long) {
        viewModelScope.launch {
            repository.deleteSurvey(id)
            if (_uiState.value.selectedSurvey?.summary?.id == id) {
                reviewObserverJob?.cancel()
                reportObserverJob?.cancel()
                recomputeJob?.cancel()
                satelliteFetchJob?.cancel()
                _uiState.update {
                    it.copy(
                        selectedSurvey = null,
                        satelliteTexture = null,
                        processedAnalysis = null,
                        candidates = emptyList(),
                        coverageItems = emptyList(),
                        fieldReports = emptyList(),
                        activeCandidateKey = null,
                        inspectedPoint = null,
                        profileSamples = emptyList(),
                        userMessage = "پروژه حذف شد."
                    )
                }
            } else {
                _uiState.update { it.copy(userMessage = "پروژه حذف شد.") }
            }
        }
    }

    fun scanCurrentMapCenter(customName: String = "") {
        val st = _uiState.value
        val name = customName.ifBlank {
            String.format(Locale.US, "اسکن %.4f, %.4f", st.mapCenterLat, st.mapCenterLon)
        }
        startOnlineDemScan(
            name = name,
            latStr = st.mapCenterLat.toString(),
            lonStr = st.mapCenterLon.toString(),
            areaWidthMeters = st.mapScanWidthMeters,
            switchToTab = AppTab.MAP_EXPLORER
        )
    }

    private fun normalizeCoordText(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw.trim()) {
            when (ch) {
                in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                '٫', '،', ',' -> sb.append('.')
                '−', '–', '—' -> sb.append('-')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun startOnlineDemScan(
        name: String,
        latStr: String,
        lonStr: String,
        areaWidthMeters: Double,
        switchToTab: AppTab = AppTab.MAP_EXPLORER
    ) {
        val lat = normalizeCoordText(latStr).toDoubleOrNull()
        val lon = normalizeCoordText(lonStr).toDoubleOrNull()
        if (lat == null || lon == null || !lat.isFinite() || !lon.isFinite() || lat !in -80.0..80.0 || lon !in -180.0..180.0) {
            _uiState.update {
                it.copy(
                    scanFetchState = ScanFetchState(
                        errorMessage = "مختصات نامعتبر است. عرض بین ۸۰- تا ۸۰ و طول بین ۱۸۰- تا ۱۸۰ وارد کنید."
                    )
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(scanFetchState = ScanFetchState(isLoading = true, progress = 0.08f, statusText = "شروع اتصال ماهواره‌ای…"))
            }
            val res = repository.fetchAndSaveOnlineDem(
                name = name.trim(),
                centerLat = lat,
                centerLon = lon,
                areaWidthMeters = areaWidthMeters,
                onProgress = { progress, status ->
                    _uiState.update {
                        it.copy(
                            scanFetchState = ScanFetchState(
                                isLoading = true,
                                progress = progress,
                                statusText = status
                            )
                        )
                    }
                }
            )
            if (res.isSuccess) {
                val loaded = res.getOrThrow()
                latestReviews = emptyMap()
                observeSurveyMetadata(loaded.summary.id)
                _uiState.update {
                    it.copy(
                        showNewScanSheet = false,
                        scanFetchState = ScanFetchState(),
                        selectedSurvey = loaded,
                        satelliteTexture = null,
                        mapCenterLat = loaded.summary.centerLat,
                        mapCenterLon = loaded.summary.centerLon,
                        mapScanWidthMeters = loaded.summary.areaWidthMeters.coerceIn(300.0, 3500.0),
                        showMapOverlay = true,
                        activeTab = switchToTab,
                        isProcessingLayer = true,
                        activeCandidateKey = null,
                        inspectedPoint = null,
                        profileSamples = emptyList(),
                        profileStart = null,
                        profileEnd = null,
                        userMessage = "اسکن کامل شد؛ لایه زمینه OSM، رطوبت خاک و کاندیدها آماده بررسی است."
                    )
                }
                scheduleRecompute(loaded, debounceMs = 0L)
                fetchSatelliteTextureFor(loaded)
            } else {
                val err = res.exceptionOrNull()?.message ?: "خطا در دریافت داده"
                _uiState.update {
                    it.copy(
                        scanFetchState = ScanFetchState(
                            isLoading = false,
                            errorMessage = "دریافت آنلاین ناموفق بود: $err"
                        )
                    )
                }
            }
        }
    }

    fun importFileFromUri(uri: Uri, fileName: String) {
        viewModelScope.launch {
            try {
                val rawText = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        ?: throw IllegalStateException("خطا در خواندن فایل")
                }
                val parsed = withContext(Dispatchers.Default) {
                    SurveyFormatConverter.importFromText(rawText, fileName)
                }
                if (parsed.isFailure) {
                    _uiState.update {
                        it.copy(userMessage = parsed.exceptionOrNull()?.message ?: "خطا در پردازش فایل.")
                    }
                    return@launch
                }
                val saved = repository.saveImportedDataset(parsed.getOrThrow())
                latestReviews = emptyMap()
                observeSurveyMetadata(saved.summary.id)
                _uiState.update {
                    it.copy(
                        selectedSurvey = saved,
                        satelliteTexture = null,
                        activeTab = AppTab.ANALYSIS_2D,
                        isProcessingLayer = true,
                        activeLayer = AnalysisLayer.RAW_ELEVATION,
                        colormap = ColormapKind.RADAR_THERMAL,
                        activeCandidateKey = null,
                        inspectedPoint = null,
                        profileSamples = emptyList(),
                        userMessage = "فایل «${saved.summary.name}» با موفقیت وارد و شبکه‌بندی شد."
                    )
                }
                scheduleRecompute(saved, debounceMs = 0L)
                fetchSatelliteTextureFor(saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(userMessage = "خطا در باز کردن فایل: ${e.message}") }
            }
        }
    }

    fun setActiveLayer(layer: AnalysisLayer) {
        val suggestedMap = when (layer) {
            AnalysisLayer.RAW_ELEVATION -> ColormapKind.TERRAIN
            AnalysisLayer.LRM, AnalysisLayer.MSRM, AnalysisLayer.TPI -> ColormapKind.RADAR_THERMAL
            AnalysisLayer.SVF, AnalysisLayer.OPENNESS -> ColormapKind.PLASMA
            AnalysisLayer.SINK_DEPTH -> ColormapKind.VIRIDIS
            AnalysisLayer.SLOPE -> ColormapKind.COPPER_SLOPE
            AnalysisLayer.HILLSHADE -> ColormapKind.TERRAIN
            AnalysisLayer.S2_NDMI, AnalysisLayer.S2_SMTVI -> ColormapKind.DIVERGING_LRM
            AnalysisLayer.INSAR_VELOCITY -> ColormapKind.RADAR_THERMAL
        }
        _uiState.update { it.copy(activeLayer = layer, colormap = suggestedMap) }
    }

    fun setColormap(kind: ColormapKind) {
        _uiState.update { it.copy(colormap = kind) }
    }

    fun toggleContours() {
        _uiState.update { it.copy(showContours = !it.showContours) }
    }

    fun toggleAnomalies() {
        _uiState.update { it.copy(showAnomalies = !it.showAnomalies) }
    }

    fun toggleProfileTool() {
        _uiState.update {
            val next = !it.isProfileToolActive
            it.copy(
                isProfileToolActive = next,
                profileSamples = if (!next) emptyList() else it.profileSamples,
                profileStart = if (!next) null else it.profileStart,
                profileEnd = if (!next) null else it.profileEnd
            )
        }
    }

    fun updateFilterRadius(radius: Int) {
        val clamped = radius.coerceIn(2, 12)
        _uiState.update { it.copy(filterRadiusCells = clamped, isProcessingLayer = true) }
        val current = _uiState.value.selectedSurvey ?: return
        scheduleRecompute(current, debounceMs = 35L)
    }

    fun updateContourLevels(levels: Int) {
        val clamped = levels.coerceIn(4, 24)
        _uiState.update { it.copy(contourLevels = clamped, isProcessingLayer = true) }
        val current = _uiState.value.selectedSurvey ?: return
        scheduleRecompute(current, debounceMs = 35L)
    }

    fun updateAnomalySigma(sigma: Float) {
        val clamped = sigma.coerceIn(1.0f, 3.0f)
        _uiState.update { it.copy(anomalySigma = clamped, isProcessingLayer = true) }
        val current = _uiState.value.selectedSurvey ?: return
        scheduleRecompute(current, debounceMs = 35L)
    }

    fun updateVerticalExaggeration(value: Float) {
        _uiState.update { it.copy(verticalExaggeration = value.coerceIn(0.4f, 6.0f)) }
    }

    fun inspectAtFraction(fx: Float, fy: Float) {
        val analysis = _uiState.value.processedAnalysis ?: return
        val raw = analysis.rawGrid
        val r = (fy.coerceIn(0f, 1f) * (raw.rows - 1)).toInt()
        val c = (fx.coerceIn(0f, 1f) * (raw.cols - 1)).toInt()
        val (lat, lon) = TerrainAnalysisEngine.formatCellCoords(raw, r, c)
        _uiState.update {
            it.copy(
                inspectedPoint = InspectedPoint(
                    row = r, col = c, lat = lat, lon = lon,
                    rawValue = raw.get(r, c),
                    lrmValue = analysis.lrmGrid.get(r, c),
                    tpiValue = analysis.tpiGrid.get(r, c),
                    slopeDeg = analysis.slopeGrid.get(r, c)
                )
            )
        }
    }

    fun setProfileSegment(start: Pair<Float, Float>, end: Pair<Float, Float>) {
        val analysis = _uiState.value.processedAnalysis ?: return
        val samples = TerrainAnalysisEngine.sampleProfile(analysis, start.first, start.second, end.first, end.second)
        _uiState.update { it.copy(profileStart = start, profileEnd = end, profileSamples = samples) }
    }

    fun prepareExport(format: ExportFormat) {
        val st = _uiState.value
        val survey = st.selectedSurvey ?: return
        val analysis = st.processedAnalysis ?: return
        val candidates = st.candidates
        val coverage = st.coverageItems
        val safeBase = survey.summary.name.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(32).ifBlank { "zemin_survey" }
        val fileName = "${safeBase}.${format.extension}"

        _uiState.update { it.copy(showExportSheet = false) }
        viewModelScope.launch {
            val content = withContext(Dispatchers.Default) {
                when (format) {
                    ExportFormat.GEOJSON_CANDIDATES -> SurveyFormatConverter.toCandidatesGeoJson(survey, candidates)
                    ExportFormat.SURFER_GRD -> SurveyFormatConverter.toSurferAsciiGrid(analysis.rawGrid)
                    ExportFormat.CSV_XYZ -> SurveyFormatConverter.toCsvXyz(analysis)
                    ExportFormat.GOOGLE_EARTH_KML -> SurveyFormatConverter.toKml(survey, analysis)
                    ExportFormat.REPORT_TXT -> SurveyFormatConverter.toScientificReport(survey, analysis, candidates, coverage)
                }
            }
            _uiState.update { it.copy(pendingExportFileName = fileName, pendingExportContent = content) }
        }
    }

    fun writeExportToUri(uri: Uri) {
        val content = _uiState.value.pendingExportContent ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openOutputStream(uri)
                        ?.bufferedWriter()?.use { it.write(content) }
                        ?: throw IllegalStateException("خطا در باز کردن فایل خروجی")
                }
                _uiState.update {
                    it.copy(pendingExportContent = null, pendingExportFileName = null, userMessage = "فایل خروجی ذخیره شد.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(pendingExportContent = null, pendingExportFileName = null, userMessage = "ذخیره فایل ناموفق بود: ${e.message}")
                }
            }
        }
    }

    fun buildShareReportText(): String {
        val st = _uiState.value
        val survey = st.selectedSurvey ?: return ""
        val analysis = st.processedAnalysis ?: return ""
        return SurveyFormatConverter.toScientificReport(survey, analysis, st.candidates, st.coverageItems)
    }

    private fun fetchSatelliteTextureFor(survey: LoadedSurvey) {
        satelliteFetchJob?.cancel()
        satelliteFetchJob = viewModelScope.launch {
            _uiState.update { it.copy(isFetchingSatelliteTexture = true) }
            val bmp = SatelliteTileDataSource.fetchStitchedImagery(
                bounds = survey.rawGrid.bounds,
                basemap = _uiState.value.mapBasemap,
                outputSize = 512
            )
            if (_uiState.value.selectedSurvey?.summary?.id == survey.summary.id) {
                _uiState.update { it.copy(satelliteTexture = bmp, isFetchingSatelliteTexture = false) }
            }
        }
    }

    private fun scheduleRecompute(survey: LoadedSurvey, debounceMs: Long) {
        recomputeJob?.cancel()
        recomputeJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            recomputeAnalysis(survey)
        }
    }

    private suspend fun recomputeAnalysis(survey: LoadedSurvey) {
        val st = _uiState.value
        val result = withContext(Dispatchers.Default) {
            TerrainAnalysisEngine.analyze(
                rawGrid = survey.rawGrid,
                filterRadiusCells = st.filterRadiusCells,
                contourLevels = st.contourLevels,
                anomalySigmaThreshold = st.anomalySigma
            )
        }
        if (_uiState.value.selectedSurvey?.summary?.id == survey.summary.id) {
            _uiState.update { it.copy(processedAnalysis = result, isProcessingLayer = false) }
            rebuildCandidatesAndCoverage()
        }
    }

    private fun rebuildCandidatesAndCoverage() {
        val st = _uiState.value
        val survey = st.selectedSurvey ?: return
        val analysis = st.processedAnalysis ?: return
        val extConnected = st.serverConfig.isConfigured
        val candidates = CandidateFusionEngine.buildCandidates(survey, analysis, latestReviews, extConnected)
        val coverage = CandidateFusionEngine.buildCoverageReport(survey, extConnected)
        _uiState.update { it.copy(candidates = candidates, coverageItems = coverage) }
    }
}
