package com.example.domain

import com.example.data.model.AnomalyKind
import com.example.data.model.EvidenceGrade
import com.example.data.model.LayerCoverageItem
import com.example.data.model.LayerCoverageStatus
import com.example.data.model.LoadedSurvey
import com.example.data.model.OsmContextFeature
import com.example.data.model.ProcessedAnalysis
import com.example.data.model.RemoteRasterLayer
import com.example.data.model.ReviewDecision
import com.example.data.model.ScalarGrid
import com.example.data.model.ScreeningCandidate
import com.example.data.model.ScreeningHypothesis
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class CandidateReviewRecord(
    val candidateKey: String,
    val decision: ReviewDecision,
    val reason: String,
    val updatedAt: Long
)

/**
 * Implements Candidate-Centric Evidence Fusion from the user's architecture PDF (pages 4–6):
 * - Separates Supporting Evidence, Contradicting Evidence, and Alternative Explanations
 * - Grades candidates qualitatively (قوی / متوسط / ضعیف) instead of fake percentages
 * - Flags sensitivity instability ("ناپایدار") when features vanish across filter scales
 * - Never treats "no data" as "no candidate"
 */
object CandidateFusionEngine {

    fun buildCandidates(
        survey: LoadedSurvey,
        analysis: ProcessedAnalysis,
        reviews: Map<String, CandidateReviewRecord>,
        externalServerConnected: Boolean = false
    ): List<ScreeningCandidate> {
        val candidates = ArrayList<ScreeningCandidate>()
        val osm = survey.osmFeatures
        val unit = analysis.rawGrid.unit
        var idCounter = 1

        // 1) Qanat Shaft Line candidates (highest priority linear pattern from PDF page 1 & 6)
        val nodesInChains = HashSet<Int>()
        for (chain in analysis.qanatChains) {
            nodesInChains.addAll(chain.nodeIds)
            val midIdx = chain.points.size / 2
            val (lat, lon) = chain.points[midIdx]
            val chainAnoms = chain.nodeIds.mapNotNull { nid -> analysis.anomalies.firstOrNull { it.id == nid } }
            val matchingAnom = chainAnoms.firstOrNull { it.id == chain.nodeIds[midIdx] } ?: chainAnoms.firstOrNull()
            val chainStable = if (chainAnoms.isNotEmpty()) chainAnoms.count { it.isStable } * 2 >= chainAnoms.size else true
            val chainNodeKindFa = if (matchingAnom?.kind == AnomalyKind.DEPRESSION) "گودی/میله" else "برآمدگی/خاک‌ریز"
            val avgSvf = if (chainAnoms.isNotEmpty()) {
                chainAnoms.map { analysis.svfGrid.get(it.row, it.col) }.average().toFloat()
            } else 0.9f
            val avgSlope = if (chainAnoms.isNotEmpty()) {
                chainAnoms.map { analysis.slopeGrid.get(it.row, it.col) }.average().toFloat()
            } else 0f

            val key = "qanat_${chain.id}_${chain.nodeIds.joinToString("_")}"
            val supporting = mutableListOf(
                "هم‌راستایی خطی ${chain.nodeIds.size} عارضه هم‌نوع ($chainNodeKindFa) در راستای ${chain.azimuthDeg.toInt()}°",
                String.format(Locale.US, "فاصله متوسط منظم %.0f متر بین گره‌های زنجیره", chain.meanSpacingMeters)
            )
            val contradicting = mutableListOf<String>()
            if (survey.summary.resolutionMeters > 18.0) {
                contradicting.add(
                    String.format(
                        Locale.US,
                        "تفکیک پایه DEM حدود %.0f متر است و ممکن است میله‌های کوچک را ادغام یا جابه‌جا نشان دهد.",
                        survey.summary.resolutionMeters
                    )
                )
            }
            if (!chainStable) {
                contradicting.add("بخشی از گره‌های خط با تغییر شعاع فیلتر ناپایدار می‌شوند.")
            }
            val alts = findAlternativeExplanations(lat, lon, osm)
            val s2Smtv = survey.remoteLayers["s2_smtv"]?.let { sampleGridAtLatLon(it.grid, lat, lon) }
            val s2Ndmi = survey.remoteLayers["s2_ndmi"]?.let { sampleGridAtLatLon(it.grid, lat, lon) }
            val insarVel = survey.remoteLayers["insar_velocity"]?.let { sampleGridAtLatLon(it.grid, lat, lon) }
            if (s2Smtv != null && s2Smtv > 0.04f) {
                supporting.add(String.format(Locale.US, "رد رطوبت خاک لخت در Sentinel-2 SMTVI (%+.2f)", s2Smtv))
            } else if (s2Ndmi != null && s2Ndmi > 0.08f) {
                supporting.add(String.format(Locale.US, "افزایش رطوبت سطحی در Sentinel-2 NDMI (%+.2f)", s2Ndmi))
            }
            if (insarVel != null && insarVel < -5.0f) {
                supporting.add(String.format(Locale.US, "نشست منطقه‌ای ثبت‌شده در InSAR (%.1f mm/yr)", insarVel))
            }
            if (survey.remoteLayers.isEmpty() && !externalServerConnected) {
                contradicting.add("لایه‌های Sentinel-2، InSAR و تصاویر تاریخی هنوز دریافت نشده‌اند (بدون داده).")
            }

            val grade = when {
                chain.nodeIds.size >= 4 && alts.isEmpty() && survey.summary.resolutionMeters <= 16.0 && chainStable -> EvidenceGrade.STRONG
                (chain.nodeIds.size >= 3 && s2Smtv != null && s2Smtv > 0.04f && alts.isEmpty() && chainStable) -> EvidenceGrade.STRONG
                chain.nodeIds.size >= 3 && alts.size <= 1 -> EvidenceGrade.MEDIUM
                else -> EvidenceGrade.WEAK
            }
            val review = reviews[key]
            candidates.add(
                ScreeningCandidate(
                    key = key,
                    numericId = idCounter++,
                    hypothesis = ScreeningHypothesis.QANAT_LINE,
                    grade = grade,
                    isStable = chainStable,
                    lat = lat,
                    lon = lon,
                    row = matchingAnom?.row ?: (analysis.rawGrid.rows / 2),
                    col = matchingAnom?.col ?: (analysis.rawGrid.cols / 2),
                    primaryDeviation = matchingAnom?.deviation ?: 0f,
                    unit = unit,
                    sinkDepthMeters = matchingAnom?.sinkDepth ?: 0f,
                    svfValue = avgSvf,
                    slopeDeg = avgSlope,
                    chainLength = chain.nodeIds.size,
                    supportingEvidence = supporting,
                    contradictingEvidence = contradicting,
                    alternativeExplanations = alts,
                    uncertaintyNote = "الگوی خطی صرفاً بر اساس DEM سطحی است؛ برای تایید قنات نیازمند بررسی تاریخی یا پیمایش میدانی است.",
                    reviewDecision = review?.decision ?: ReviewDecision.PENDING,
                    reviewReason = review?.reason ?: "",
                    reviewedAt = review?.updatedAt
                )
            )
        }

        // 2) Individual Mound / Structure & Closed Depression / Subsidence candidates
        val isMetricElevation = unit == "m"
        val stdRef = analysis.stdDev.coerceAtLeast(0.01f)
        for (a in analysis.anomalies) {
            if (a.id in nodesInChains) continue
            val svfVal = analysis.svfGrid.get(a.row, a.col)
            val slopeVal = analysis.slopeGrid.get(a.row, a.col)
            val msrmVal = analysis.msrmGrid.get(a.row, a.col)
            val isSink = a.kind == AnomalyKind.DEPRESSION

            val hypothesis = if (isSink) {
                ScreeningHypothesis.SUBSIDENCE_SINK
            } else {
                ScreeningHypothesis.MOUND_STRUCTURE
            }
            val key = "${hypothesis.name.lowercase()}_${a.row}_${a.col}"
            val supporting = ArrayList<String>()
            val contradicting = ArrayList<String>()

            if (isSink) {
                supporting.add(String.format(Locale.US, "انحراف منفی LRM برابر %.2f %s نسبت به سطح اطراف", a.deviation, unit))
                if (a.sinkDepth >= 0.4f) {
                    supporting.add(String.format(Locale.US, "تشخیص گودی بسته با عمق %.2f %s", a.sinkDepth, unit))
                } else {
                    contradicting.add("گودی بسته مشخصی ندارد (ممکن است فرورفتگی باز یا آبراهه باشد).")
                }
                if (svfVal < 0.90f) {
                    supporting.add(String.format(Locale.US, "کاهش ضریب دید آسمان (SVF = %.2f)", svfVal))
                }
            } else {
                supporting.add(String.format(Locale.US, "برآمدگی موضعی LRM برابر %+.2f %s", a.deviation, unit))
                if (abs(msrmVal) > abs(a.deviation) * 0.55f) {
                    supporting.add(String.format(Locale.US, "تایید در فیلتر چندمقیاسه MSRM (%+.2f %s)", msrmVal, unit))
                }
                if (slopeVal >= 4.0f) {
                    supporting.add(String.format(Locale.US, "شیب لبه واضح برابر %.1f°", slopeVal))
                }
            }

            if (!a.isStable) {
                contradicting.add("با تغییر کوچک شعاع فیلتر، این کاندید ناپایدار است (برچسب: ناپایدار).")
            }
            if (survey.summary.crossValidationRmse != null && survey.summary.crossValidationRmse > 6.0) {
                contradicting.add(String.format(Locale.US, "خطای راستی‌آزمایی ارتفاعی بالاست (RMSE %.1fm).", survey.summary.crossValidationRmse))
            }
            val alts = findAlternativeExplanations(a.lat, a.lon, osm)
            if (alts.isNotEmpty()) {
                contradicting.add("عارضه مدرن یا طبیعی ثبت‌شده در OpenStreetMap در مجاورت این نقطه قرار دارد.")
            }
            val s2SmtvPt = survey.remoteLayers["s2_smtv"]?.let { sampleGridAtLatLon(it.grid, a.lat, a.lon) }
            val insarPt = survey.remoteLayers["insar_velocity"]?.let { sampleGridAtLatLon(it.grid, a.lat, a.lon) }
            if (isSink && insarPt != null) {
                if (insarPt <= -5.0f) {
                    supporting.add(String.format(Locale.US, "هم‌گرایی با سرعت نشست زمین InSAR (%.1f mm/yr)", insarPt))
                } else {
                    contradicting.add(String.format(Locale.US, "در مقیاس ۱۰۰ متری InSAR نشست محسوسی ثبت نشده (%.1f mm/yr).", insarPt))
                }
            }
            if (s2SmtvPt != null && s2SmtvPt >= 0.05f) {
                supporting.add(String.format(Locale.US, "ناهنجاری رطوبت خاک لخت Sentinel-2 (%+.2f)", s2SmtvPt))
            }

            val strongDeviation = if (isMetricElevation) {
                abs(a.deviation) >= 2.2f
            } else {
                abs(a.deviation) >= stdRef * 1.5f
            }
            val strongShape = when {
                isMetricElevation && isSink -> a.sinkDepth >= 0.6f
                isMetricElevation && !isSink -> slopeVal >= 5.0f
                else -> abs(msrmVal) > abs(a.deviation) * 0.55f
            }

            val strongScore = (if (strongDeviation) 1 else 0) +
                (if (a.isStable) 1 else 0) +
                (if (strongShape) 1 else 0) +
                (if (isSink && insarPt != null && insarPt <= -5.0f) 1 else 0) +
                (if (s2SmtvPt != null && s2SmtvPt >= 0.05f) 1 else 0) +
                (if (alts.isEmpty()) 1 else -1)

            val grade = when {
                strongScore >= 3 -> EvidenceGrade.STRONG
                strongScore >= 1 -> EvidenceGrade.MEDIUM
                else -> EvidenceGrade.WEAK
            }

            val review = reviews[key]
            candidates.add(
                ScreeningCandidate(
                    key = key,
                    numericId = idCounter++,
                    hypothesis = hypothesis,
                    grade = grade,
                    isStable = a.isStable,
                    lat = a.lat,
                    lon = a.lon,
                    row = a.row,
                    col = a.col,
                    primaryDeviation = a.deviation,
                    unit = unit,
                    sinkDepthMeters = a.sinkDepth,
                    svfValue = svfVal,
                    slopeDeg = slopeVal,
                    supportingEvidence = supporting,
                    contradictingEvidence = contradicting,
                    alternativeExplanations = alts,
                    uncertaintyNote = "این کاندید یک پیشنهاد اولویت‌بندی‌شده برای بازدید میدانی است و جایگزین برداشت ژئوفیزیک (ERT/GPR) نیست.",
                    reviewDecision = review?.decision ?: ReviewDecision.PENDING,
                    reviewReason = review?.reason ?: "",
                    reviewedAt = review?.updatedAt
                )
            )
        }

        val filtered = if (survey.polygonMask.size >= 3) {
            candidates.filter { GeoPolygonUtils.isPointInPolygon(it.lat, it.lon, survey.polygonMask) }
        } else {
            candidates
        }

        return filtered.sortedWith(
            compareBy<ScreeningCandidate> {
                when (it.grade) {
                    EvidenceGrade.STRONG -> 0
                    EvidenceGrade.MEDIUM -> 1
                    EvidenceGrade.WEAK -> 2
                }
            }.thenByDescending { it.chainLength }
                .thenByDescending { abs(it.primaryDeviation) }
        ).mapIndexed { index, candidate ->
            candidate.copy(numericId = index + 1)
        }
    }

    fun buildCoverageReport(
        survey: LoadedSurvey,
        externalServerConnected: Boolean
    ): List<LayerCoverageItem> {
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(survey.summary.createdAt))
        val resLabel = String.format(Locale.US, "~%.1f m", survey.summary.resolutionMeters)
        val demStatus = when {
            survey.summary.isSample -> LayerCoverageStatus.LOW_QUALITY
            survey.summary.resolutionMeters <= 18.0 -> LayerCoverageStatus.AVAILABLE
            else -> LayerCoverageStatus.LOW_QUALITY
        }
        val items = mutableListOf(
            LayerCoverageItem(
                layerNameFa = "مدل ارتفاعی DEM و ریخت‌شناسی (MSRM/SVF)",
                sourceLabel = survey.summary.sourceLabel,
                status = demStatus,
                resolutionLabel = resLabel,
                dateLabel = dateStr,
                noteFa = if (survey.summary.isSample) {
                    "نمونه آموزشی مصنوعی — برای ارزیابی واقعی اسکن آنلاین بگیرید."
                } else {
                    survey.summary.crossValidationNote.ifBlank { "دریافت و کنترل کیفیت اولیه انجام شده است." }
                }
            ),
            LayerCoverageItem(
                layerNameFa = "لایه زمینه OpenStreetMap (توضیح جایگزین)",
                sourceLabel = "Overpass API",
                status = if (survey.osmFeatures.isNotEmpty()) LayerCoverageStatus.AVAILABLE else LayerCoverageStatus.LOW_QUALITY,
                resolutionLabel = "برداری",
                dateLabel = dateStr,
                noteFa = if (survey.osmFeatures.isNotEmpty()) {
                    "${survey.osmFeatures.size} عارضه (راه/آبراهه/سازه/کشاورزی/تاریخی) برای غربال خطای کاذب دریافت شد."
                } else {
                    "عارضه‌ای در این محدوده بازگردانده نشد یا آفلاین بوده است (نباید با نبود ساخت‌وساز اشتباه گرفته شود)."
                }
            ),
            LayerCoverageItem(
                layerNameFa = "رطوبت خاک و بارش ۷ روزه",
                sourceLabel = "Open-Meteo",
                status = if (survey.weatherContext != null) LayerCoverageStatus.AVAILABLE else LayerCoverageStatus.UNAVAILABLE,
                resolutionLabel = "~9 km",
                dateLabel = survey.weatherContext?.sampledDateIso?.ifBlank { dateStr } ?: "—",
                noteFa = survey.weatherContext?.summaryFa ?: "داده محیطی موقتاً در دسترس نبود."
            ),
            run {
                val insar: RemoteRasterLayer? = survey.remoteLayers["insar_velocity"]
                LayerCoverageItem(
                    layerNameFa = "نشست زمین (Sentinel-1 InSAR / LiCSAR)",
                    sourceLabel = insar?.source ?: "سرور پردازش خارجی",
                    status = when {
                        insar != null -> LayerCoverageStatus.AVAILABLE
                        externalServerConnected -> LayerCoverageStatus.LOW_QUALITY
                        else -> LayerCoverageStatus.MISSING_NEEDS_SERVER
                    },
                    resolutionLabel = insar?.let { String.format(Locale.US, "~%.0f m", it.resolutionMeters) } ?: "~20–100 m",
                    dateLabel = insar?.sceneDate?.ifBlank { "دریافت‌شده" }
                        ?: if (externalServerConnected) "نیازمند اجرای Job" else "بدون داده",
                    noteFa = insar?.noteFa ?: if (externalServerConnected) {
                        "سرور خارجی متصل است؛ برای دریافت این لایه دکمه «پردازش ابری» را بزنید (در صورت تنظیم INSAR_VELOCITY_TIFF_URL)."
                    } else {
                        "نیازمند سرور پردازش FastAPI روی Render/Altare. نبود این داده به معنی نبود نشست نیست."
                    }
                )
            },
            run {
                val s2: RemoteRasterLayer? = survey.remoteLayers["s2_smtv"] ?: survey.remoteLayers["s2_ndmi"]
                LayerCoverageItem(
                    layerNameFa = "چندطیفی زمانی (Sentinel-2 NDMI / SMTVI)",
                    sourceLabel = s2?.source ?: "Element 84 STAC (سرور)",
                    status = when {
                        s2 != null && (s2.cloudCoverPct ?: 0.0) <= 15.0 -> LayerCoverageStatus.AVAILABLE
                        s2 != null -> LayerCoverageStatus.LOW_QUALITY
                        externalServerConnected -> LayerCoverageStatus.LOW_QUALITY
                        else -> LayerCoverageStatus.MISSING_NEEDS_SERVER
                    },
                    resolutionLabel = s2?.let { String.format(Locale.US, "~%.0f m", it.resolutionMeters) } ?: "10–20 m",
                    dateLabel = s2?.sceneDate?.ifBlank { "دریافت‌شده" }
                        ?: if (externalServerConnected) "نیازمند اجرای Job" else "بدون داده",
                    noteFa = s2?.noteFa ?: if (externalServerConnected) {
                        "سرور خارجی متصل است؛ دکمه «پردازش ابری» را بزنید تا آخرین تصویر کم‌ابر دریافت و برش شود."
                    } else {
                        "برای استخراج رد رطوبت خاک و نشانه‌های پوششی نیازمند اتصال به سرور Render/Altare است."
                    }
                )
            },
            LayerCoverageItem(
                layerNameFa = "تصاویر تاریخی (CORONA / HEXAGON)",
                sourceLabel = "USGS / سرور خارجی",
                status = LayerCoverageStatus.MISSING_NEEDS_SERVER,
                resolutionLabel = "1–7 m",
                dateLabel = "بدون داده",
                noteFa = "نیازمند حافظه بالاتر (Altare 4GB یا VPS) و هم‌مرجع‌سازی دستی تصاویر آرشیوی USGS."
            )
        )
        return items
    }

    private fun sampleGridAtLatLon(grid: ScalarGrid, lat: Double, lon: Double): Float? {
        val b = grid.bounds
        val latSpan = b.maxLat - b.minLat
        val lonSpan = b.maxLon - b.minLon
        if (latSpan <= 1e-9 || lonSpan <= 1e-9 || grid.rows < 1 || grid.cols < 1) return null
        if (lat < b.minLat || lat > b.maxLat || lon < b.minLon || lon > b.maxLon) return null
        val fy = ((b.maxLat - lat) / latSpan).toFloat().coerceIn(0f, 1f) * (grid.rows - 1)
        val fx = ((lon - b.minLon) / lonSpan).toFloat().coerceIn(0f, 1f) * (grid.cols - 1)
        val r0 = fy.toInt().coerceIn(0, grid.rows - 1)
        val c0 = fx.toInt().coerceIn(0, grid.cols - 1)
        val r1 = (r0 + 1).coerceAtMost(grid.rows - 1)
        val c1 = (c0 + 1).coerceAtMost(grid.cols - 1)
        val dx = fx - c0
        val dy = fy - r0

        val v00 = grid.get(r0, c0)
        val v10 = grid.get(r0, c1)
        val v01 = grid.get(r1, c0)
        val v11 = grid.get(r1, c1)

        if (v00.isFinite() && v10.isFinite() && v01.isFinite() && v11.isFinite()) {
            val top = v00 + (v10 - v00) * dx
            val bot = v01 + (v11 - v01) * dx
            return top + (bot - top) * dy
        }
        // Fallback to weighted average of finite corners
        var sum = 0f
        var wSum = 0f
        val corners = listOf(
            v00 to ((1f - dx) * (1f - dy)),
            v10 to (dx * (1f - dy)),
            v01 to ((1f - dx) * dy),
            v11 to (dx * dy)
        )
        for ((v, w) in corners) {
            if (v.isFinite() && w > 0f) { sum += v * w; wSum += w }
        }
        return if (wSum > 0f) sum / wSum else null
    }

    private fun findAlternativeExplanations(
        lat: Double,
        lon: Double,
        osm: List<OsmContextFeature>
    ): List<String> {
        if (osm.isEmpty()) return emptyList()
        val found = ArrayList<String>()
        val seenKinds = HashSet<String>()
        for (f in osm) {
            val d = haversineMeters(lat, lon, f.lat, f.lon)
            if (d <= 95.0 && seenKinds.add(f.kind)) {
                val nm = if (f.name.isNotBlank()) " (${f.name})" else ""
                val centroidNote = if (f.kind == "farmland" || f.kind == "quarry") " از مرکز پلیگون" else ""
                found.add(String.format(Locale.US, "نزدیکی به %s%s در فاصله ~%.0f متر%s", f.labelFa, nm, d, centroidNote))
            }
        }
        return found
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rawA = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        val a = rawA.coerceIn(0.0, 1.0)
        val c = 2 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return r * c
    }
}
