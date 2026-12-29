package com.example.domain

import com.example.data.model.AnomalyKind
import com.example.data.model.FieldPoint3D
import com.example.data.model.LayerCoverageItem
import com.example.data.model.LoadedSurvey
import com.example.data.model.ProcessedAnalysis
import com.example.data.model.ScalarGrid
import com.example.data.model.ScreeningCandidate
import com.example.data.model.SurveyMode
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class ExportFormat(val extension: String, val mimeType: String, val labelFa: String, val subtitleFa: String) {
    GEOJSON_CANDIDATES("geojson", "application/geo+json", "کاندیدها GeoJSON (QGIS / API)", "سازگار با QGIS و قرارداد بک‌اند FastAPI/PostGIS"),
    SURFER_GRD("grd", "text/plain", "Surfer ASCII Grid (.grd)", "سازگار مستقیم با Golden Software Surfer 16 و Voxler"),
    CSV_XYZ("csv", "text/csv", "جدول مختصات CSV / XYZ", "شامل طول، عرض، ارتفاع، LRM، MSRM، SVF و عمق گودی"),
    GOOGLE_EARTH_KML("kml", "application/vnd.google-earth.kml+xml", "فایل محدوده Google Earth (.kml)", "نمایش محدوده، زنجیره قنات و کاندیدها در گوگل ارث"),
    REPORT_TXT("txt", "text/plain", "گزارش علمی و بازبینی (.txt)", "شناسنامه داده، دروازه کیفیت، شواهد موافق/مخالف و نظرات کارشناس")
}

data class ImportedDataset(
    val suggestedName: String,
    val mode: SurveyMode,
    val grid: ScalarGrid,
    val points3D: List<FieldPoint3D>,
    val sourceLabel: String,
    val pointCount: Int,
    val areaWidthMeters: Double
)

object SurveyFormatConverter {

    fun toCandidatesGeoJson(
        survey: LoadedSurvey,
        candidates: List<ScreeningCandidate>
    ): String {
        val root = JSONObject()
        root.put("type", "FeatureCollection")
        root.put("name", survey.summary.name)
        val features = JSONArray()
        for (c in candidates) {
            val props = JSONObject().apply {
                put("candidate_key", c.key)
                put("id", c.numericId)
                put("hypothesis", c.hypothesis.name)
                put("hypothesis_fa", c.hypothesis.labelFa)
                put("grade", c.grade.name)
                put("grade_fa", c.grade.labelFa)
                put("stable", c.isStable)
                put("deviation", c.primaryDeviation.takeIf { it.isFinite() }?.toDouble() ?: 0.0)
                put("unit", c.unit)
                put("sink_depth_m", c.sinkDepthMeters.takeIf { it.isFinite() }?.toDouble() ?: 0.0)
                put("svf", c.svfValue.takeIf { it.isFinite() }?.toDouble() ?: 0.0)
                put("confidence_score", c.confidenceScore)
                put("robust_z_score", c.robustZScore.takeIf { it.isFinite() }?.toDouble() ?: 0.0)
                if (c.linearityR2 != null && c.linearityR2.isFinite()) {
                    put("linearity_r2", c.linearityR2.toDouble())
                }
                put("supporting", JSONArray(c.supportingEvidence))
                put("contradicting", JSONArray(c.contradictingEvidence))
                put("alternatives", JSONArray(c.alternativeExplanations))
                put("error_sources", JSONArray(c.errorSources))
                put("review_decision", c.reviewDecision.name)
                put("review_reason", c.reviewReason)
            }
            val geom = JSONObject().apply {
                put("type", "Point")
                put("coordinates", JSONArray().put(c.lon).put(c.lat))
            }
            features.put(
                JSONObject().apply {
                    put("type", "Feature")
                    put("properties", props)
                    put("geometry", geom)
                }
            )
        }
        root.put("features", features)
        return root.toString(2)
    }

    fun toSurferAsciiGrid(grid: ScalarGrid): String {
        val sb = StringBuilder(grid.rows * grid.cols * 10 + 128)
        var minFinite = Float.POSITIVE_INFINITY
        var maxFinite = Float.NEGATIVE_INFINITY
        for (v in grid.values) {
            if (v.isFinite()) {
                if (v < minFinite) minFinite = v
                if (v > maxFinite) maxFinite = v
            }
        }
        val hdrMin = if (minFinite.isFinite()) minFinite else 0f
        val hdrMax = if (maxFinite.isFinite()) maxFinite else 0f
        sb.appendLine("DSAA")
        sb.appendLine("${grid.cols} ${grid.rows}")
        sb.appendLine(String.format(Locale.US, "%.7f %.7f", grid.bounds.minLon, grid.bounds.maxLon))
        sb.appendLine(String.format(Locale.US, "%.7f %.7f", grid.bounds.minLat, grid.bounds.maxLat))
        sb.appendLine(String.format(Locale.US, "%.4f %.4f", hdrMin, hdrMax))
        for (r in grid.rows - 1 downTo 0) {
            for (c in 0 until grid.cols) {
                if (c > 0) sb.append(' ')
                val v = grid.get(r, c)
                if (v.isFinite()) {
                    sb.append(String.format(Locale.US, "%.3f", v))
                } else {
                    sb.append("1.70141e+038")
                }
            }
            sb.appendLine()
        }
        return sb.toString()
    }

    fun toCsvXyz(analysis: ProcessedAnalysis): String {
        val raw = analysis.rawGrid
        val sb = StringBuilder(raw.rows * raw.cols * 66 + 128)
        sb.appendLine("lon,lat,elevation_or_value,lrm,msrm,svf,openness_deg,negative_openness_deg,sink_depth,tpi,slope_deg")
        for (r in 0 until raw.rows) {
            for (c in 0 until raw.cols) {
                val (lat, lon) = TerrainAnalysisEngine.formatCellCoords(raw, r, c)
                val negOpen = analysis.negativeOpennessGrid?.get(r, c) ?: 90f
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "%.7f,%.7f,%.3f,%.3f,%.3f,%.3f,%.1f,%.1f,%.3f,%.3f,%.2f",
                        lon, lat,
                        raw.get(r, c),
                        analysis.lrmGrid.get(r, c),
                        analysis.msrmGrid.get(r, c),
                        analysis.svfGrid.get(r, c),
                        analysis.opennessGrid.get(r, c),
                        negOpen,
                        analysis.sinkDepthGrid.get(r, c),
                        analysis.tpiGrid.get(r, c),
                        analysis.slopeGrid.get(r, c)
                    )
                )
            }
        }
        return sb.toString()
    }

    fun toKml(survey: LoadedSurvey, analysis: ProcessedAnalysis): String {
        val b = survey.rawGrid.bounds
        val nameSafe = escapeXml(survey.summary.name)
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<kml xmlns="http://www.opengis.net/kml/2.2">""")
        sb.appendLine("<Document>")
        sb.appendLine("  <name>$nameSafe</name>")
        sb.appendLine("  <description>${escapeXml(survey.summary.sourceLabel)}</description>")
        sb.appendLine(
            """
            <Style id="boundsStyle">
              <LineStyle><color>ffffc800</color><width>2.5</width></LineStyle>
              <PolyStyle><color>18ffc800</color></PolyStyle>
            </Style>
            <Style id="qanatStyle">
              <LineStyle><color>ff4196f0</color><width>3.5</width></LineStyle>
            </Style>
            <Style id="moundStyle">
              <IconStyle><color>ff6453ff</color><scale>0.9</scale></IconStyle>
            </Style>
            <Style id="depStyle">
              <IconStyle><color>ffffc800</color><scale>0.9</scale></IconStyle>
            </Style>
            """.trimIndent()
        )
        sb.appendLine("  <Placemark><name>محدوده غربالگری</name><styleUrl>#boundsStyle</styleUrl>")
        sb.appendLine("    <Polygon><outerBoundaryIs><LinearRing><coordinates>")
        sb.appendLine(
            String.format(
                Locale.US,
                "      %.7f,%.7f,0 %.7f,%.7f,0 %.7f,%.7f,0 %.7f,%.7f,0 %.7f,%.7f,0",
                b.minLon, b.minLat, b.maxLon, b.minLat, b.maxLon, b.maxLat, b.minLon, b.maxLat, b.minLon, b.minLat
            )
        )
        sb.appendLine("    </coordinates></LinearRing></outerBoundaryIs></Polygon></Placemark>")

        for (chain in analysis.qanatChains) {
            sb.appendLine("  <Placemark><name>خط هم‌راستای احتمالی قنات #${chain.id}</name><styleUrl>#qanatStyle</styleUrl><LineString><coordinates>")
            val coords = chain.points.joinToString(" ") { (lat, lon) -> String.format(Locale.US, "%.7f,%.7f,0", lon, lat) }
            sb.appendLine("    $coords")
            sb.appendLine("  </coordinates></LineString></Placemark>")
        }

        for (a in analysis.anomalies) {
            val style = if (a.kind == AnomalyKind.MOUND) "#moundStyle" else "#depStyle"
            val label = "${a.kind.labelFa} #${a.id}${if (!a.isStable) " (ناپایدار)" else ""}"
            val desc = String.format(
                Locale.US,
                "LRM: %+.2f %s | عمق گودی بسته: %.2f m | صرفاً کاندید بررسی میدانی",
                a.deviation, survey.summary.unit, a.sinkDepth
            )
            sb.appendLine("  <Placemark><name>${escapeXml(label)}</name><description>${escapeXml(desc)}</description><styleUrl>$style</styleUrl>")
            sb.appendLine(String.format(Locale.US, "    <Point><coordinates>%.7f,%.7f,0</coordinates></Point></Placemark>", a.lon, a.lat))
        }
        sb.appendLine("</Document></kml>")
        return sb.toString()
    }

    fun toScientificReport(
        survey: LoadedSurvey,
        analysis: ProcessedAnalysis,
        candidates: List<ScreeningCandidate> = emptyList(),
        coverage: List<LayerCoverageItem> = emptyList()
    ): String {
        val s = survey.summary
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(s.createdAt))
        val sb = StringBuilder()
        sb.appendLine("گزارش فنی غربالگری — زمین‌نگار میراث")
        sb.appendLine("=========================================")
        sb.appendLine("پروژه: ${s.name} | تاریخ: $dateStr")
        sb.appendLine("منبع داده: ${s.sourceLabel} | تفکیک: ~${String.format(Locale.US, "%.1f", s.resolutionMeters)} متر")
        sb.appendLine(String.format(Locale.US, "مرکز: %.6f, %.6f | عرض: %.0f متر", s.centerLat, s.centerLon, s.areaWidthMeters))
        sb.appendLine(String.format(Locale.US, "بازه: %.2f تا %.2f %s (اختلاف %.2f)", s.minValue, s.maxValue, s.unit, analysis.reliefMeters))
        if (s.crossValidationNote.isNotBlank()) sb.appendLine("راستی‌آزمایی: ${s.crossValidationNote}")

        if (coverage.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("دروازه پوشش و کیفیت داده‌ها:")
            for (cov in coverage) {
                sb.appendLine("  - ${cov.layerNameFa}: ${cov.status.labelFa} (${cov.resolutionLabel})")
            }
        }

        sb.appendLine()
        sb.appendLine("کاندیدهای بررسی میدانی (${candidates.size} مورد):")
        for (c in candidates) {
            val st = if (c.isStable) "پایدار" else "ناپایدار"
            val r2Suffix = c.linearityR2?.takeIf { it.isFinite() }?.let { String.format(Locale.US, " | R²=%.3f", it) }.orEmpty()
            val zVal = if (c.robustZScore.isFinite()) c.robustZScore else 0f
            sb.appendLine(
                String.format(
                    Locale.US,
                    "  #%d [%s | درجه: %s | اعتماد: %d%% | Z=%.1fσ%s | %s] (%.5f, %.5f) — بازبینی: %s",
                    c.numericId, c.hypothesis.shortFa, c.grade.labelFa, c.confidenceScore, zVal, r2Suffix, st, c.lat, c.lon, c.reviewDecision.labelFa
                )
            )
            if (c.errorSources.isNotEmpty()) sb.appendLine("     منابع خطا: ${c.errorSources.joinToString("؛ ")}")
            if (c.reviewReason.isNotBlank()) sb.appendLine("     دلیل کارشناس: ${c.reviewReason}")
            if (c.alternativeExplanations.isNotEmpty()) sb.appendLine("     توضیح جایگزین: ${c.alternativeExplanations.joinToString("؛ ")}")
        }
        sb.appendLine()
        sb.appendLine("مرز ادعا:")
        sb.appendLine("خروجی این سامانه «نقاط کاندید برای بررسی میدانی» است و جایگزین بازدید کارشناس یا ژئوفیزیک زمینی (ERT/GPR/مگنتومتر) نمی‌شود.")
        return sb.toString()
    }

    fun importFromText(rawText: String, fileName: String): Result<ImportedDataset> {
        return runCatching {
            val trimmed = rawText.trim()
            if (trimmed.isEmpty()) throw IOException("فایل انتخاب‌شده خالی است.")
            val isKml = fileName.endsWith(".kml", ignoreCase = true) || trimmed.contains("<coordinates", ignoreCase = true)
            if (isKml) return@runCatching parseKml(trimmed, fileName)
            parseDelimitedXyz(trimmed, fileName)
        }
    }

    private fun parseKml(xml: String, fileName: String): ImportedDataset {
        val regex = Regex("<coordinates[^>]*>(.*?)</coordinates>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val xs = ArrayList<Double>(); val ys = ArrayList<Double>(); val vals = ArrayList<Double>()
        for (match in regex.findAll(xml)) {
            for (tok in match.groupValues[1].trim().split(Regex("\\s+"))) {
                val parts = tok.split(",")
                if (parts.size >= 2) {
                    val lon = parts[0].toDoubleOrNull()?.takeIf { it.isFinite() } ?: continue
                    val lat = parts[1].toDoubleOrNull()?.takeIf { it.isFinite() } ?: continue
                    val elev = if (parts.size >= 3) parts[2].toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0 else 0.0
                    xs.add(lon); ys.add(lat); vals.add(elev)
                }
            }
        }
        if (xs.size < 3) throw IOException("در فایل KML حداقل ۳ نقطه معتبر یافت نشد.")
        val grid = TerrainAnalysisEngine.gridScatteredIdw(
            xs.toDoubleArray(),
            ys.toDoubleArray(),
            vals.toDoubleArray(),
            48,
            unit = "m",
            isLonLat = true
        )
        return ImportedDataset(
            suggestedName = fileName.substringBeforeLast(".").ifBlank { "فایل KML" },
            mode = SurveyMode.SURFACE_DEM,
            grid = grid,
            points3D = emptyList(),
            sourceLabel = "ورود از KML (${xs.size} نقطه)",
            pointCount = xs.size,
            areaWidthMeters = TerrainAnalysisEngine.approxAreaWidthMeters(grid.bounds).coerceAtLeast(10.0)
        )
    }

    private fun parseDelimitedXyz(text: String, fileName: String): ImportedDataset {
        val normalized = normalizeDigits(text)
        val rawLines = normalized.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }
        val headerLine = rawLines.firstOrNull { line ->
            val firstTok = line.split(Regex("[,;\\t ]+")).firstOrNull().orEmpty()
            firstTok.toDoubleOrNull() == null
        }.orEmpty().lowercase(Locale.US)
        val hasGeoHeader = listOf("lon", "lat", "lng", "latitude", "longitude").any { headerLine.contains(it) }

        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        val zs = ArrayList<Double>()
        val vals = ArrayList<Double>()
        var lockedFourCols: Boolean? = null

        for (line in rawLines) {
            val parts = line.split(Regex("[,;\\t ]+")).filter { it.isNotBlank() }
            if (parts.size < 3) continue
            val n0 = parts[0].toDoubleOrNull() ?: continue
            val n1 = parts[1].toDoubleOrNull() ?: continue
            val n2 = parts[2].toDoubleOrNull() ?: continue
            if (!n0.isFinite() || !n1.isFinite() || !n2.isFinite()) continue
            val n3 = if (parts.size >= 4) parts[3].toDoubleOrNull()?.takeIf { it.isFinite() } else null

            if (lockedFourCols == null) {
                lockedFourCols = (n3 != null)
            }
            if (lockedFourCols == true && n3 == null) continue
            if (lockedFourCols == false) {
                xs.add(n0); ys.add(n1); zs.add(0.0); vals.add(n2)
            } else if (n3 != null) {
                xs.add(n0); ys.add(n1); zs.add(n2); vals.add(n3)
            }
        }
        val hasFourCols = lockedFourCols == true
        if (xs.size < 4) throw IOException("حداقل ۴ سطر عددی هم‌ساختار معتبر لازم است.")

        val minX = xs.minOrNull() ?: 0.0
        val maxX = xs.maxOrNull() ?: 1.0
        val minY = ys.minOrNull() ?: 0.0
        val maxY = ys.maxOrNull() ?: 1.0
        val spanX = abs(maxX - minX)
        val spanY = abs(maxY - minY)
        val hasFractionalDeg = xs.any { abs(it - kotlin.math.floor(it)) > 1e-4 } &&
            ys.any { abs(it - kotlin.math.floor(it)) > 1e-4 }
        // Avoid misclassifying small local metric grids (0..50m) as WGS84 degrees
        val looksGeographicRange = abs(minX) <= 180.0 && abs(maxX) <= 180.0 &&
            minY >= -90.0 && maxY <= 90.0 &&
            spanX <= 5.0 && spanY <= 5.0
        val isLonLat = looksGeographicRange && (hasGeoHeader || (hasFractionalDeg && spanX < 1.0 && spanY < 1.0 && minY > 0.5 && minX > 0.5))

        val points3D = if (hasFourCols) xs.indices.map { i -> FieldPoint3D(xs[i], ys[i], zs[i], vals[i]) } else emptyList()
        val unitGuess = when {
            fileName.contains("mag", true) -> "nT"
            fileName.contains("ert", true) || fileName.contains("res", true) -> "Ω·m"
            fileName.contains("grav", true) -> "mGal"
            hasFourCols -> "Ω·m"
            else -> "m"
        }
        val grid = TerrainAnalysisEngine.gridScatteredIdw(
            xs.toDoubleArray(),
            ys.toDoubleArray(),
            vals.toDoubleArray(),
            48,
            unit = unitGuess,
            isLonLat = isLonLat
        )
        return ImportedDataset(
            suggestedName = fileName.substringBeforeLast(".").ifBlank { "داده میدانی" },
            mode = SurveyMode.SUBSURFACE_GEOPHYSICS,
            grid = grid,
            points3D = points3D,
            sourceLabel = "داده میدانی (${xs.size} نقطه${if (hasFourCols) " · ۳بعدی" else ""}${if (isLonLat) " · WGS84" else " · شبکه محلی"})",
            pointCount = xs.size,
            areaWidthMeters = if (isLonLat) TerrainAnalysisEngine.approxAreaWidthMeters(grid.bounds).coerceAtLeast(10.0) else spanX.coerceAtLeast(1.0)
        )
    }

    private fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                '٫' -> sb.append('.')
                '٬' -> {} // omit thousands separator
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun escapeXml(input: String): String =
        input.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
