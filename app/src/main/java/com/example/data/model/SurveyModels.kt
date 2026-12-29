package com.example.data.model

enum class SurveyMode(val labelFa: String, val unitLabel: String) {
    SURFACE_DEM("سطحی · غربالگری DEM", "m"),
    SUBSURFACE_GEOPHYSICS("زیرسطحی · داده میدانی", "Ω·m / nT")
}

enum class AnalysisLayer(val labelFa: String, val shortLabelFa: String, val descriptionFa: String) {
    RAW_ELEVATION("ارتفاع خام", "ارتفاع", "مقدار مستقیم سطح زمین یا کمیت فیزیکی اندازه‌گیری‌شده"),
    LRM("مدل ناهمواری محلی (LRM)", "LRM", "حذف شیب منطقه‌ای (روش هسه ۲۰۱۰) برای آشکارسازی برآمدگی‌ها و فرونشست‌های ریز"),
    MSRM("مدل ناهمواری چندمقیاسه (MSRM)", "MSRM", "ترکیب ۳ مقیاس ریز، میانی و درشت برای تقویت هم‌زمان تپه‌ها، آبراهه‌ها و چاله‌ها"),
    SVF("ضریب دید آسمان (SVF)", "SVF", "تحلیل افق در ۸ جهت برای تشخیص فرورفتگی‌ها و برآمدگی‌های ظریف مستقل از نورپردازی"),
    OPENNESS("گشودگی مثبت (Openness)", "گشودگی", "میانگین زاویه سرسویی افق در ۸ جهت برای تفکیک تیغه‌ها و لبه‌های محوطه‌ها"),
    SINK_DEPTH("عمق گودی‌های بسته", "گودی بسته", "اختلاف سطح پُرشده با DEM خام برای جداسازی چاله‌های بسته و فرونشست‌ها"),
    TPI("شاخص موقعیت توپوگرافی (TPI)", "TPI", "اختلاف ارتفاع هر سلول نسبت به میانگین حلقه همسایگی"),
    SLOPE("شیب زمین (Slope)", "شیب", "شدت شیب سطح بر حسب درجه برای تشخیص لبه‌ها و خاکریزها"),
    HILLSHADE("سایه‌اندازی چندجهته", "سایه‌روشن", "ترکیب ۴ زاویه تابش نور برای نمایش خطواره‌ها و آثار خطی"),
    S2_NDMI("رطوبت خاک/گیاه (Sentinel-2 NDMI)", "NDMI", "تفاوت مادون‌قرمز نزدیک و کوتاه برای شناسایی رطوبت پنهان بالای قنات‌ها و آبراهه‌ها (سرور · ۲۰ متر)"),
    S2_SMTVI("رطوبت خاک لخت (Sentinel-2 SMTVI)", "SMTVI", "تعدیل رطوبت با پوشش گیاهی کم برای برجسته‌سازی رد خاک مرطوب مدفون (سرور · ۲۰ متر)"),
    INSAR_VELOCITY("سرعت نشست زمین (InSAR/LiCSAR)", "نشست InSAR", "نرخ جابه‌جایی عمودی سطح بر حسب mm/year برای بررسی فرضیه فرونشست (سرور · ~۱۰۰ متر)")
}

enum class ColormapKind(val labelFa: String) {
    RADAR_THERMAL("رادار حرارتی"),
    PLASMA("پلاسما"),
    DIVERGING_LRM("واگرا (آبی-قرمز)"),
    TERRAIN("توپوگرافی"),
    VIRIDIS("ویرایدیس"),
    COPPER_SLOPE("مسی")
}

enum class MapBasemap(val labelFa: String) {
    SATELLITE("ماهواره‌ای"),
    HYBRID("ترکیبی"),
    TOPOGRAPHIC("توپوگرافی")
}

enum class AnomalyKind(val labelFa: String) {
    MOUND("برآمدگی موضعی"),
    DEPRESSION("فرونشست موضعی")
}

enum class ScreeningHypothesis(val labelFa: String, val shortFa: String) {
    QANAT_LINE("قنات و خط میله‌ها", "قنات"),
    MOUND_STRUCTURE("تپه، سازه بزرگ یا آبراهه قدیمی", "تپه/سازه"),
    SUBSIDENCE_SINK("نشست و گودی مستعد فروریزش", "فرونشست")
}

enum class EvidenceGrade(val labelFa: String) {
    STRONG("قوی"),
    MEDIUM("متوسط"),
    WEAK("ضعیف")
}

enum class ReviewDecision(val labelFa: String) {
    PENDING("بازبینی‌نشده"),
    FOR_VISIT("برای بازدید"),
    REJECTED("رد"),
    NEEDS_DATA("نیاز به داده بیشتر")
}

enum class LayerCoverageStatus(val labelFa: String) {
    AVAILABLE("موجود"),
    LOW_QUALITY("کیفیت پایین"),
    MISSING_NEEDS_SERVER("بدون داده (نیازمند سرور)"),
    UNAVAILABLE("ناموجود")
}

data class GeoBounds(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double
) {
    val centerLat: Double get() = (minLat + maxLat) / 2.0
    val centerLon: Double get() = (minLon + maxLon) / 2.0
}

data class ScalarGrid(
    val rows: Int,
    val cols: Int,
    val bounds: GeoBounds,
    val values: FloatArray,
    val minValue: Float,
    val maxValue: Float,
    val unit: String = "m"
) {
    fun get(row: Int, col: Int): Float {
        val r = row.coerceIn(0, rows - 1)
        val c = col.coerceIn(0, cols - 1)
        return values[r * cols + c]
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ScalarGrid) return false
        return rows == other.rows &&
            cols == other.cols &&
            bounds == other.bounds &&
            values.contentEquals(other.values) &&
            unit == other.unit
    }

    override fun hashCode(): Int {
        var result = rows
        result = 31 * result + cols
        result = 31 * result + bounds.hashCode()
        result = 31 * result + values.contentHashCode()
        result = 31 * result + unit.hashCode()
        return result
    }
}

data class AnomalyMarker(
    val id: Int,
    val kind: AnomalyKind,
    val row: Int,
    val col: Int,
    val lat: Double,
    val lon: Double,
    val deviation: Float,
    val rawValue: Float,
    val sinkDepth: Float = 0f,
    val isStable: Boolean = true,
    val robustZScore: Float = 0f,
    val msrmAgreement: Float = 0f,
    val nearEdge: Boolean = false
)

data class QanatChain(
    val id: Int,
    val nodeIds: List<Int>,
    val points: List<Pair<Double, Double>>,
    val azimuthDeg: Float,
    val meanSpacingMeters: Float,
    val linearityR2: Float = 1f,
    val perpRmsMeters: Float = 0f,
    val spacingCv: Float = 0f,
    val hasInferredGap: Boolean = false
)

data class OsmContextFeature(
    val kind: String, // "road", "waterway", "building", "farmland", "historic"
    val labelFa: String,
    val name: String,
    val lat: Double,
    val lon: Double
)

data class WeatherSoilContext(
    val rainfall7dMm: Double,
    val soilMoisturePercent: Double,
    val sampledDateIso: String,
    val summaryFa: String
)

data class LayerCoverageItem(
    val layerNameFa: String,
    val sourceLabel: String,
    val status: LayerCoverageStatus,
    val resolutionLabel: String,
    val dateLabel: String,
    val noteFa: String
)

data class ScreeningCandidate(
    val key: String, // stable per survey + cell/chain for review persistence
    val numericId: Int,
    val hypothesis: ScreeningHypothesis,
    val grade: EvidenceGrade,
    val isStable: Boolean,
    val lat: Double,
    val lon: Double,
    val row: Int,
    val col: Int,
    val primaryDeviation: Float,
    val unit: String,
    val sinkDepthMeters: Float,
    val svfValue: Float,
    val slopeDeg: Float,
    val chainLength: Int = 0,
    val supportingEvidence: List<String>,
    val contradictingEvidence: List<String>,
    val alternativeExplanations: List<String>,
    val uncertaintyNote: String,
    val reviewDecision: ReviewDecision = ReviewDecision.PENDING,
    val reviewReason: String = "",
    val reviewedAt: Long? = null,
    val confidenceScore: Int = 50,
    val robustZScore: Float = 0f,
    val linearityR2: Float? = null,
    val errorSources: List<String> = emptyList()
)

data class FieldReportItem(
    val id: Long,
    val clientUuid: String,
    val surveyId: Long,
    val candidateKey: String,
    val lat: Double,
    val lon: Double,
    val observationFa: String,
    val findingTypeFa: String,
    val createdAt: Long,
    val syncedToServer: Boolean = false
)

data class ContourSegment(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val level: Float,
    val isMajor: Boolean
)

data class ProfileSample(
    val distanceMeters: Float,
    val lat: Double,
    val lon: Double,
    val rawValue: Float,
    val lrmValue: Float,
    val slopeDeg: Float
)

data class ProcessedAnalysis(
    val rawGrid: ScalarGrid,
    val lrmGrid: ScalarGrid,
    val msrmGrid: ScalarGrid,
    val svfGrid: ScalarGrid,
    val opennessGrid: ScalarGrid,
    val sinkDepthGrid: ScalarGrid,
    val tpiGrid: ScalarGrid,
    val slopeGrid: ScalarGrid,
    val hillshadeGrid: ScalarGrid,
    val contours: List<ContourSegment>,
    val anomalies: List<AnomalyMarker>,
    val qanatChains: List<QanatChain>,
    val meanValue: Float,
    val stdDev: Float,
    val reliefMeters: Float,
    val cellWidthMeters: Float,
    val cellHeightMeters: Float,
    val filterRadiusCells: Int,
    val negativeOpennessGrid: ScalarGrid? = null,
    val lrmMadSigma: Float = 0f,
    val filterRadiusMeters: Float = 0f
)

data class FieldPoint3D(
    val x: Double,
    val y: Double,
    val zDepth: Double,
    val value: Double
)

data class DemFetchResult(
    val grid: ScalarGrid,
    val sourceLabel: String,
    val resolutionMeters: Double,
    val crossValidationRmse: Double?,
    val crossValidationNote: String
)

data class SurveyProjectSummary(
    val id: Long,
    val name: String,
    val mode: SurveyMode,
    val centerLat: Double,
    val centerLon: Double,
    val areaWidthMeters: Double,
    val sourceLabel: String,
    val resolutionMeters: Double,
    val rows: Int,
    val cols: Int,
    val minValue: Float,
    val maxValue: Float,
    val unit: String,
    val crossValidationRmse: Double?,
    val crossValidationNote: String,
    val isSample: Boolean,
    val createdAt: Long,
    val notes: String,
    val osmContextCount: Int = 0
)

data class RemoteRasterLayer(
    val layerName: String, // "s2_ndmi", "s2_smtv", "insar_velocity"
    val source: String,
    val resolutionMeters: Double,
    val sceneDate: String,
    val cloudCoverPct: Double?,
    val noteFa: String,
    val grid: ScalarGrid
)

data class LoadedSurvey(
    val summary: SurveyProjectSummary,
    val rawGrid: ScalarGrid,
    val fieldPoints3D: List<FieldPoint3D> = emptyList(),
    val osmFeatures: List<OsmContextFeature> = emptyList(),
    val weatherContext: WeatherSoilContext? = null,
    val remoteLayers: Map<String, RemoteRasterLayer> = emptyMap(),
    val polygonMask: List<GeoPoint> = emptyList()
)

data class ScientificMethodInfo(
    val titleFa: String,
    val categoryFa: String,
    val validityLevel: String,
    val isValidForSubsurfaceVoid: Boolean,
    val isValidForMetal: Boolean,
    val isSupportedInApp: Boolean,
    val summaryFa: String,
    val limitationFa: String
)

data class GeoPoint(
    val lat: Double,
    val lon: Double
)

enum class BookmarkCategory(val labelFa: String, val colorHex: Long) {
    HISTORIC("محوطه تاریخی", 0xFFF09641L),
    CANDIDATE("کاندید بررسی", 0xFF2AE8A8L),
    ACCESS("نقطه دسترسی", 0xFF00CEFFL),
    OTHER("سایر", 0xFFFFC94AL)
}

data class BookmarkedPoint(
    val id: Long,
    val name: String,
    val note: String,
    val category: BookmarkCategory,
    val lat: Double,
    val lon: Double,
    val zoom: Double,
    val pitch: Double,
    val elevationMeters: Float?,
    val slopeDeg: Float?,
    val createdAt: Long
)

data class PlaceSearchResult(
    val displayName: String,
    val shortName: String,
    val lat: Double,
    val lon: Double,
    val typeLabel: String
)

data class PointTelemetry(
    val lat: Double,
    val lon: Double,
    val elevationMeters: Float,
    val slopeDeg: Float,
    val aspectDeg: Float,
    val aspectLabelFa: String,
    val sourceLabel: String
)

enum class DrawToolMode(val labelFa: String) {
    NONE("عادی"),
    BOX("کادر مربعی"),
    POLYGON("چندضلعی آزاد")
}
