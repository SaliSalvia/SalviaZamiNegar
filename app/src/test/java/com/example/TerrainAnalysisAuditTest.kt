package com.example

import com.example.data.model.EvidenceGrade
import com.example.data.model.GeoBounds
import com.example.data.model.LoadedSurvey
import com.example.data.model.ScalarGrid
import com.example.data.model.SurveyMode
import com.example.data.model.SurveyProjectSummary
import com.example.domain.CandidateFusionEngine
import com.example.domain.SurveyFormatConverter
import com.example.domain.TerrainAnalysisEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

class TerrainAnalysisAuditTest {

    @Test
    fun flatHighPlateauHasExactHillshadeAndZeroLrmDrift() {
        val n = 32
        val elev = 3500f
        val vals = FloatArray(n * n) { elev }
        val bounds = GeoBounds(35.0, 35.01, 51.0, 51.012)
        val grid = ScalarGrid(n, n, bounds, vals, elev, elev, "m")

        val analysis = TerrainAnalysisEngine.analyze(grid, filterRadiusCells = 5)
        val expectedShade = sin(Math.toRadians(35.0)).toFloat()

        for (r in 1 until n - 1) {
            for (c in 1 until n - 1) {
                assertEquals(0f, analysis.slopeGrid.get(r, c), 1e-3f)
                assertEquals(expectedShade, analysis.hillshadeGrid.get(r, c), 1e-3f)
                assertEquals(0f, analysis.lrmGrid.get(r, c), 1e-2f)
                assertEquals(0f, analysis.sinkDepthGrid.get(r, c), 1e-3f)
                assertEquals(1f, analysis.svfGrid.get(r, c), 1e-3f)
                assertEquals(90f, analysis.opennessGrid.get(r, c), 1e-2f)
            }
        }
    }

    @Test
    fun westFacingSlopeIsBrighterThanEastFacingUnderWesternDominantLight() {
        // Multi-directional light uses azimuths [315, 270, 225, 45] (3 from West, 1 from NE)
        val n = 24
        val bounds = GeoBounds(35.0, 35.01, 51.0, 51.012)

        // West-facing slope: rises monotonically toward the East (higher col)
        val westVals = FloatArray(n * n) { idx ->
            val c = idx % n
            1000f + c * 4f
        }
        val westGrid = ScalarGrid(n, n, bounds, westVals, 1000f, 1000f + (n - 1) * 4f, "m")
        val westShade = TerrainAnalysisEngine.analyze(westGrid).hillshadeGrid.get(n / 2, n / 2)

        // East-facing slope: rises monotonically toward the West (lower col)
        val eastVals = FloatArray(n * n) { idx ->
            val c = idx % n
            1000f + (n - 1 - c) * 4f
        }
        val eastGrid = ScalarGrid(n, n, bounds, eastVals, 1000f, 1000f + (n - 1) * 4f, "m")
        val eastShade = TerrainAnalysisEngine.analyze(eastGrid).hillshadeGrid.get(n / 2, n / 2)

        assertTrue(
            "West-facing slope ($westShade) must be brighter than East-facing ($eastShade)",
            westShade > eastShade + 0.05f
        )
    }

    @Test
    fun priorityFloodComputesExactClosedSinkDepthOnLargeGrid() {
        val n = 64
        val base = 1500f
        val vals = FloatArray(n * n) { base }
        // Carve a closed rectangular basin 5m deep inside a wide rim (would fail or hit ceiling on shallow sweeps)
        for (r in 10..53) {
            for (c in 10..53) {
                vals[r * n + c] = base - 2f
            }
        }
        // Inner deep pit 7m below base (5m below inner basin spill)
        vals[32 * n + 32] = base - 7f

        val bounds = GeoBounds(35.0, 35.01, 51.0, 51.012)
        val grid = ScalarGrid(n, n, bounds, vals, base - 7f, base, "m")
        val analysis = TerrainAnalysisEngine.analyze(grid)

        val sinkDepthAtPit = analysis.sinkDepthGrid.get(32, 32)
        val sinkDepthAtBasin = analysis.sinkDepthGrid.get(20, 20)
        assertEquals("Exact pit sink depth must be 7.0 m (no ceiling artifact)", 7.0f, sinkDepthAtPit, 0.01f)
        assertEquals("Exact basin sink depth must be 2.0 m", 2.0f, sinkDepthAtBasin, 0.01f)
        assertEquals("Border cell sink depth must be 0.0 m", 0.0f, analysis.sinkDepthGrid.get(0, 0), 0.001f)
    }

    @Test
    fun qanatChainDetectorFindsSingleRegularLineWithoutDuplicates() {
        val n = 64
        val vals = FloatArray(n * n) { 1200f }
        // Four evenly spaced qanat shaft depressions along a diagonal line (spacing ~10 cells)
        val shaftCoords = listOf(12 to 12, 22 to 22, 32 to 32, 42 to 42)
        for ((sr, sc) in shaftCoords) {
            for (dr in -1..1) {
                for (dc in -1..1) {
                    val depth = if (dr == 0 && dc == 0) 6f else 2.5f
                    vals[(sr + dr) * n + (sc + dc)] -= depth
                }
            }
        }
        val bounds = GeoBounds(35.0, 35.008, 51.0, 51.010)
        val grid = ScalarGrid(n, n, bounds, vals, 1194f, 1200f, "m")
        val analysis = TerrainAnalysisEngine.analyze(grid, filterRadiusCells = 5, anomalySigmaThreshold = 1.5f)

        assertTrue("Expected exactly 1 deduplicated qanat chain, got ${analysis.qanatChains.size}", analysis.qanatChains.size == 1)
        assertEquals(4, analysis.qanatChains.first().nodeIds.size)
    }

    @Test
    fun idwCosLatScalingMakesEastAndNorthEqualMetricDistancesEqualWeight() {
        val lat0 = 36.0
        val lon0 = 52.0
        val dLat = 0.001
        // Equal physical distance east in degrees at 36°N
        val dLon = dLat / cos(Math.toRadians(lat0))

        val xs = doubleArrayOf(lon0, lon0 + dLon, lon0)
        val ys = doubleArrayOf(lat0, lat0, lat0 + dLat)
        val vals = doubleArrayOf(10.0, 100.0, 0.0)

        val grid = TerrainAnalysisEngine.gridScatteredIdw(xs, ys, vals, gridSize = 3, isLonLat = true)
        // Center is (lon0 + dLon/2, lat0 + dLat/2) — equidistant to (lon0+dLon, lat0) and (lon0, lat0+dLat)
        val centerVal = grid.get(1, 1)
        // Verify pure metric symmetry directly with a 2-point symmetric setup around (lon0, lat0)
        val symGrid = TerrainAnalysisEngine.gridScatteredIdw(
            xs = doubleArrayOf(lon0 + dLon, lon0),
            ys = doubleArrayOf(lat0, lat0 + dLat),
            vals = doubleArrayOf(100.0, 0.0),
            gridSize = 3,
            isLonLat = true
        )
        assertTrue("Grid center must be finite", centerVal.isFinite())
        // Bottom-left corner (lon0, lat0) is equidistant in meters to both samples -> exact midpoint 50.0
        assertEquals(50.0f, symGrid.get(2, 0), 0.1f)
    }

    @Test
    fun csvParserNormalizesPersianDigitsAndDetectsLocalVsGeo() {
        val persianCsv = """
            x,y,value
            ۰,۰,۱۰.۵
            ۱۰,۰,۲۰.۰
            ۰,۱۰,۱۵.۰
            ۱۰,۱۰,۳۰.۰
        """.trimIndent()

        val result = SurveyFormatConverter.importFromText(persianCsv, "local_grid.csv")
        assertTrue("Persian CSV import should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        val ds = result.getOrThrow()
        assertEquals(4, ds.pointCount)
        assertTrue("Local 0..10m grid should NOT be multiplied by 111320", abs(ds.areaWidthMeters - 10.0) < 0.1)
        assertTrue(ds.sourceLabel.contains("شبکه محلی"))
    }

    @Test
    fun tiltedPlaneHasZeroEdgeLrmAndMsrmDrift() {
        val n = 40
        val vals = FloatArray(n * n) { idx ->
            val r = idx / n
            val c = idx % n
            1100f + r * 2.5f + c * 1.8f
        }
        val bounds = GeoBounds(35.0, 35.008, 51.0, 51.010)
        val grid = ScalarGrid(n, n, bounds, vals, vals.minOrNull()!!, vals.maxOrNull()!!, "m")
        val analysis = TerrainAnalysisEngine.analyze(grid, filterRadiusCells = 5, anomalySigmaThreshold = 1.5f)

        for (r in 0 until n) {
            for (c in 0 until n) {
                assertEquals("LRM must be zero even on tilted border ($r,$c)", 0f, analysis.lrmGrid.get(r, c), 0.05f)
                assertEquals("MSRM must be zero even on tilted border ($r,$c)", 0f, analysis.msrmGrid.get(r, c), 0.05f)
            }
        }
        assertTrue("Tilted plane must produce zero false anomalies", analysis.anomalies.isEmpty())
    }

    @Test
    fun robustMadDetectsSubtleMoundDespiteSteepCliffOutlier() {
        val n = 64
        val vals = FloatArray(n * n) { idx ->
            val r = idx / n
            val c = idx % n
            // Sharp cliff edge along far left margin + flat plain with a subtle 2.4m archaeological mound
            val cliff = if (c < 6) 45f else 0f
            val dr = (r - 36).toFloat()
            val dc = (c - 38).toFloat()
            val mound = 2.4f * exp(-(dr * dr + dc * dc) / 14f)
            950f + cliff + mound
        }
        val bounds = GeoBounds(32.0, 32.008, 48.5, 48.510)
        val grid = ScalarGrid(n, n, bounds, vals, vals.minOrNull()!!, vals.maxOrNull()!!, "m")
        val analysis = TerrainAnalysisEngine.analyze(grid, filterRadiusCells = 5, anomalySigmaThreshold = 1.5f)

        val moundFound = analysis.anomalies.any {
            abs(it.row - 36) <= 2 && abs(it.col - 38) <= 2 && it.deviation > 1.2f
        }
        assertTrue("MAD-based detector should recover subtle 2.4m mound despite steep cliff outlier", moundFound)
    }

    @Test
    fun pcaQanatDetectorHandlesOneMissingCollapsedShaft() {
        val n = 64
        val vals = FloatArray(n * n) { 1250f }
        // Evenly spaced 10-cell line with the 3rd shaft (row=30, col=30) missing/collapsed
        val presentShafts = listOf(10 to 10, 20 to 20, 40 to 40, 50 to 50)
        for ((sr, sc) in presentShafts) {
            for (dr in -1..1) {
                for (dc in -1..1) {
                    vals[(sr + dr) * n + (sc + dc)] -= if (dr == 0 && dc == 0) 6.5f else 2.6f
                }
            }
        }
        val bounds = GeoBounds(33.9, 33.908, 51.4, 51.410)
        val grid = ScalarGrid(n, n, bounds, vals, vals.minOrNull()!!, vals.maxOrNull()!!, "m")
        val analysis = TerrainAnalysisEngine.analyze(grid, filterRadiusCells = 5, anomalySigmaThreshold = 1.5f)

        assertTrue("Expected PCA detector to recover qanat line across 1 missing shaft", analysis.qanatChains.isNotEmpty())
        val chain = analysis.qanatChains.first()
        assertEquals(4, chain.nodeIds.size)
        assertTrue("Chain must flag inferred missing shaft gap", chain.hasInferredGap)
        assertTrue("Collinear chain PCA R^2 must be >= 0.96, got ${chain.linearityR2}", chain.linearityR2 >= 0.96f)
    }

    @Test
    fun closedSinkDepthDistinguishesClosedBasinFromOpenChannel() {
        val n = 48
        val vals = FloatArray(n * n) { idx ->
            val r = idx / n
            val c = idx % n
            // Slight southward drainage slope
            1000f + (n - r) * 0.4f + (if (c in 10..12) -4f else 0f)
        }
        // Closed pit at (24, 34) completely rimmed
        vals[24 * n + 34] -= 5f
        val bounds = GeoBounds(34.0, 34.006, 51.0, 51.007)
        val grid = ScalarGrid(n, n, bounds, vals, vals.minOrNull()!!, vals.maxOrNull()!!, "m")
        val analysis = TerrainAnalysisEngine.analyze(grid)

        assertTrue("Closed pit must show >= 3.5m closed sink depth", analysis.sinkDepthGrid.get(24, 34) >= 3.5f)
        assertEquals("Open draining channel must show ~0m closed sink depth", 0f, analysis.sinkDepthGrid.get(24, 11), 0.1f)
    }

    @Test
    fun candidateFusionPopulatesConfidenceAndErrorSourcesAndCapsUnstableGrade() {
        val n = 48
        val vals = FloatArray(n * n) { idx ->
            val r = idx / n
            val c = idx % n
            val dr = (r - 24).toFloat()
            val dc = (c - 24).toFloat()
            // Narrow single-pixel-like spike that changes rapidly across filter scales
            1000f + 4f * exp(-(dr * dr + dc * dc) / 6f)
        }
        val bounds = GeoBounds(35.0, 35.008, 51.0, 51.010)
        val grid = ScalarGrid(n, n, bounds, vals, vals.minOrNull()!!, vals.maxOrNull()!!, "m")
        val analysis = TerrainAnalysisEngine.analyze(grid, filterRadiusCells = 4, anomalySigmaThreshold = 1.4f)
        val summary = SurveyProjectSummary(
            id = 1L,
            name = "آزمون کاندید",
            mode = SurveyMode.SURFACE_DEM,
            centerLat = bounds.centerLat,
            centerLon = bounds.centerLon,
            areaWidthMeters = 900.0,
            sourceLabel = "Benchmark",
            resolutionMeters = 25.0, // Coarse resolution should appear in errorSources
            rows = n,
            cols = n,
            minValue = grid.minValue,
            maxValue = grid.maxValue,
            unit = "m",
            crossValidationRmse = 8.5, // High RMSE should appear in errorSources
            crossValidationNote = "",
            isSample = false,
            createdAt = 0L,
            notes = ""
        )
        val survey = LoadedSurvey(summary = summary, rawGrid = grid)
        val candidates = CandidateFusionEngine.buildCandidates(survey, analysis, emptyMap(), externalServerConnected = false)

        assertTrue("Expected at least 1 candidate", candidates.isNotEmpty())
        val first = candidates.first()
        assertTrue("Confidence score must be bounded 0..100", first.confidenceScore in 0..100)
        assertTrue("Explicit error sources must cite coarse DEM and high RMSE", first.errorSources.any { it.contains("DEM") } && first.errorSources.any { it.contains("RMSE") })
        candidates.filter { !it.isStable }.forEach { unstable ->
            assertFalse("Unstable candidate must never be STRONG", unstable.grade == EvidenceGrade.STRONG)
        }
    }

    @Test
    fun nanGridValuesDoNotCorruptAnalysisOutputs() {
        val n = 32
        val vals = FloatArray(n * n) { 1000f }
        vals[16 * n + 16] = Float.NaN
        vals[10 * n + 12] = Float.POSITIVE_INFINITY
        val bounds = GeoBounds(35.0, 35.005, 51.0, 51.006)
        val grid = ScalarGrid(n, n, bounds, vals, 1000f, 1000f, "m")
        val analysis = TerrainAnalysisEngine.analyze(grid)

        assertTrue("LRM must remain completely finite", analysis.lrmGrid.values.all { it.isFinite() })
        assertTrue("MSRM must remain completely finite", analysis.msrmGrid.values.all { it.isFinite() })
        assertTrue("SVF must remain completely finite", analysis.svfGrid.values.all { it.isFinite() })
        assertTrue("Negative openness must remain completely finite", analysis.negativeOpennessGrid!!.values.all { it.isFinite() })
        assertTrue("Raw sanitized grid must remain completely finite", analysis.rawGrid.values.all { it.isFinite() })
        assertTrue("Sink depth must remain completely finite", analysis.sinkDepthGrid.values.all { it.isFinite() })
        assertTrue("TPI must remain completely finite", analysis.tpiGrid.values.all { it.isFinite() })
        assertTrue("Slope must remain completely finite", analysis.slopeGrid.values.all { it.isFinite() })
        assertTrue("Hillshade must remain completely finite", analysis.hillshadeGrid.values.all { it.isFinite() })
        assertTrue("Relief must remain finite", analysis.reliefMeters.isFinite())
        assertTrue("Contours must have finite coordinates", analysis.contours.all {
            it.x1.isFinite() && it.y1.isFinite() && it.x2.isFinite() && it.y2.isFinite() && it.level.isFinite()
        })
    }

    @Test
    fun subtleQanatChainPreservedDespiteManyStrongerIsolatedAnomalies() {
        val n = 80
        val vals = FloatArray(n * n) { 1200f }
        // 16 strong isolated mounds far from the qanat line
        val isolatedCoords = listOf(
            8 to 8, 8 to 24, 8 to 40, 8 to 56, 8 to 70,
            24 to 70, 40 to 70, 56 to 70, 70 to 70, 70 to 56,
            70 to 40, 70 to 24, 70 to 8, 56 to 8, 40 to 8, 24 to 8
        )
        for ((mr, mc) in isolatedCoords) {
            vals[mr * n + mc] += 14f
        }
        // 4 subtle collinear qanat shaft depressions inside the plain
        val shafts = listOf(30 to 24, 30 to 34, 30 to 44, 30 to 54)
        for ((sr, sc) in shafts) {
            for (dr in -1..1) {
                for (dc in -1..1) {
                    vals[(sr + dr) * n + (sc + dc)] -= if (dr == 0 && dc == 0) 3.4f else 1.4f
                }
            }
        }
        val bounds = GeoBounds(33.9, 33.910, 51.4, 51.412)
        val grid = ScalarGrid(n, n, bounds, vals, vals.minOrNull()!!, vals.maxOrNull()!!, "m")
        val analysis = TerrainAnalysisEngine.analyze(grid, filterRadiusCells = 5, anomalySigmaThreshold = 1.4f)

        assertTrue("Expected subtle qanat chain to be preserved", analysis.qanatChains.isNotEmpty())
        val validIds = analysis.anomalies.map { it.id }.toSet()
        for (chain in analysis.qanatChains) {
            assertTrue("All chain nodeIds must exist in final anomalies list", chain.nodeIds.all { it in validIds })
        }
    }

    @Test
    fun threeNodeQanatChainWithOneCollapsedShaftDetected() {
        val n = 64
        val vals = FloatArray(n * n) { 1250f }
        // 3 collinear shafts with spacing 10 cells and 20 cells (1 missing shaft in between)
        val shafts = listOf(15 to 15, 25 to 25, 45 to 45)
        for ((sr, sc) in shafts) {
            for (dr in -1..1) {
                for (dc in -1..1) {
                    vals[(sr + dr) * n + (sc + dc)] -= if (dr == 0 && dc == 0) 6.5f else 2.6f
                }
            }
        }
        val bounds = GeoBounds(33.9, 33.908, 51.4, 51.410)
        val grid = ScalarGrid(n, n, bounds, vals, vals.minOrNull()!!, vals.maxOrNull()!!, "m")
        val analysis = TerrainAnalysisEngine.analyze(grid, filterRadiusCells = 5, anomalySigmaThreshold = 1.5f)

        assertTrue("Expected 3-node qanat chain with 1 missing shaft to be detected", analysis.qanatChains.isNotEmpty())
        val chain = analysis.qanatChains.first()
        assertEquals(3, chain.nodeIds.size)
        assertTrue("Chain must flag inferred missing shaft gap", chain.hasInferredGap)
    }

    @Test
    fun negativeOpennessHighInDepressionAndLowOnMound() {
        val n = 48
        val vals = FloatArray(n * n) { idx ->
            val r = idx / n
            val c = idx % n
            val drPit = (r - 24).toFloat()
            val dcPit = (c - 14).toFloat()
            val drMound = (r - 24).toFloat()
            val dcMound = (c - 34).toFloat()
            val pit = -8f * exp(-(drPit * drPit + dcPit * dcPit) / 10f)
            val mound = 8f * exp(-(drMound * drMound + dcMound * dcMound) / 10f)
            1000f + pit + mound
        }
        val bounds = GeoBounds(35.0, 35.005, 51.0, 51.006)
        val grid = ScalarGrid(n, n, bounds, vals, vals.minOrNull()!!, vals.maxOrNull()!!, "m")
        val analysis = TerrainAnalysisEngine.analyze(grid, filterRadiusCells = 5, anomalySigmaThreshold = 1.4f)

        val negOpenPit = analysis.negativeOpennessGrid!!.get(24, 14)
        val posOpenPit = analysis.opennessGrid.get(24, 14)
        val negOpenMound = analysis.negativeOpennessGrid.get(24, 34)
        assertTrue("Negative openness inside pit ($negOpenPit) must exceed 93.5°", negOpenPit > 93.5f)
        assertTrue("Positive openness inside pit ($posOpenPit) must be below 86.5°", posOpenPit < 86.5f)
        assertTrue("Negative openness on mound ($negOpenMound) must be below 86.5°", negOpenMound < 86.5f)

        val summary = SurveyProjectSummary(
            id = 2L, name = "آزمون گشودگی", mode = SurveyMode.SURFACE_DEM,
            centerLat = bounds.centerLat, centerLon = bounds.centerLon, areaWidthMeters = 550.0,
            sourceLabel = "Benchmark", resolutionMeters = 10.0, rows = n, cols = n,
            minValue = grid.minValue, maxValue = grid.maxValue, unit = "m",
            crossValidationRmse = null, crossValidationNote = "", isSample = false, createdAt = 0L, notes = ""
        )
        val candidates = CandidateFusionEngine.buildCandidates(LoadedSurvey(summary, grid), analysis, emptyMap(), false)
        val sinkCand = candidates.firstOrNull { it.row in 22..26 && it.col in 12..16 }
        assertTrue("Expected depression candidate with openness evidence", sinkCand != null)
        assertTrue(
            "Sink supporting evidence should cite accurate openness pattern",
            sinkCand!!.supportingEvidence.any { it.contains("گشودگی") }
        )
    }

    @Test
    fun csvSurferAndReportExportsIncludeConfidenceAndHandleNonFinite() {
        val n = 20
        val vals = FloatArray(n * n) { idx ->
            val r = idx / n
            val c = idx % n
            if (r == 10 && c == 10) Float.NaN else 1000f + 5f * exp(-((r - 5) * (r - 5) + (c - 5) * (c - 5)) / 6f)
        }
        val bounds = GeoBounds(35.0, 35.004, 51.0, 51.005)
        val grid = ScalarGrid(n, n, bounds, vals, Float.NaN, 1005f, "m")
        val analysis = TerrainAnalysisEngine.analyze(grid, filterRadiusCells = 4, anomalySigmaThreshold = 1.4f)
        val summary = SurveyProjectSummary(
            id = 3L, name = "آزمون خروجی", mode = SurveyMode.SURFACE_DEM,
            centerLat = bounds.centerLat, centerLon = bounds.centerLon, areaWidthMeters = 450.0,
            sourceLabel = "Benchmark", resolutionMeters = 22.0, rows = n, cols = n,
            minValue = analysis.rawGrid.minValue, maxValue = analysis.rawGrid.maxValue, unit = "m",
            crossValidationRmse = 7.5, crossValidationNote = "", isSample = false, createdAt = 0L, notes = ""
        )
        val survey = LoadedSurvey(summary, analysis.rawGrid)
        val candidates = CandidateFusionEngine.buildCandidates(survey, analysis, emptyMap(), false)

        val csv = SurveyFormatConverter.toCsvXyz(analysis)
        assertTrue(csv.lineSequence().first().contains("negative_openness_deg"))

        val report = SurveyFormatConverter.toScientificReport(survey, analysis, candidates)
        assertTrue(report.contains("اعتماد:"))
        assertTrue(report.contains("منابع خطا:"))

        val surfer = SurveyFormatConverter.toSurferAsciiGrid(grid)
        assertTrue("Surfer export must use blanking sentinel instead of NaN", !surfer.contains("NaN") && surfer.contains("1.70141e+038"))
    }

    @Test
    fun parseServerPairingInputHandlesUriKeyValueAndMalformedClipboard() {
        val uriCfg = com.example.data.remote.parseServerPairingInput(
            "zeminegar://connect?url=https%3A%2F%2Fdemo.trycloudflare.com%2F&token=abc123token"
        )
        assertEquals("https://demo.trycloudflare.com", uriCfg?.baseUrl)
        assertEquals("abc123token", uriCfg?.accessToken)

        val kvCfg = com.example.data.remote.parseServerPairingInput(
            "url=https://my.domain.ir/\ntoken=secret99"
        )
        assertEquals("https://my.domain.ir", kvCfg?.baseUrl)
        assertEquals("secret99", kvCfg?.accessToken)

        assertEquals(
            null,
            com.example.data.remote.parseServerPairingInput("zeminegar://connect?url=%ZZ&token=123")
        )
        assertEquals(
            null,
            com.example.data.remote.parseServerPairingInput("zeminegar://connect?url=ftp://bad.host&token=123")
        )
        assertEquals(null, com.example.data.remote.parseServerPairingInput("random clipboard text"))
    }

    @Test
    fun historicOsmCorroboratesInsteadOfPenalizingAndHighRmseCapsStrongGrade() {
        val n = 48
        val vals = FloatArray(n * n) { idx ->
            val r = idx / n
            val c = idx % n
            val dr = (r - 24).toFloat()
            val dc = (c - 24).toFloat()
            1000f + 5.0f * exp(-(dr * dr + dc * dc) / 14f)
        }
        val bounds = GeoBounds(35.0, 35.006, 51.0, 51.007)
        val grid = ScalarGrid(n, n, bounds, vals, vals.minOrNull()!!, vals.maxOrNull()!!, "m")
        val analysis = TerrainAnalysisEngine.analyze(grid, filterRadiusCells = 5, anomalySigmaThreshold = 1.4f)
        val centerLat = bounds.maxLat - (24.0 / (n - 1)) * (bounds.maxLat - bounds.minLat)
        val centerLon = bounds.minLon + (24.0 / (n - 1)) * (bounds.maxLon - bounds.minLon)

        val historicOsm = listOf(
            com.example.data.model.OsmContextFeature(
                kind = "historic", labelFa = "محوطه تاریخی", name = "تپه نمونه",
                lat = centerLat, lon = centerLon
            )
        )
        val modernOsm = listOf(
            com.example.data.model.OsmContextFeature(
                kind = "building", labelFa = "ساختمان مدرن", name = "سوله",
                lat = centerLat, lon = centerLon
            )
        )
        val baseSummary = SurveyProjectSummary(
            id = 10L, name = "آزمون تاریخچه", mode = SurveyMode.SURFACE_DEM,
            centerLat = bounds.centerLat, centerLon = bounds.centerLon, areaWidthMeters = 700.0,
            sourceLabel = "Benchmark", resolutionMeters = 10.0, rows = n, cols = n,
            minValue = grid.minValue, maxValue = grid.maxValue, unit = "m",
            crossValidationRmse = 2.0, crossValidationNote = "", isSample = false, createdAt = 0L, notes = ""
        )

        val histCand = CandidateFusionEngine.buildCandidates(
            LoadedSurvey(baseSummary, grid, osmFeatures = historicOsm),
            analysis, emptyMap(), externalServerConnected = true
        ).first()
        val modernCand = CandidateFusionEngine.buildCandidates(
            LoadedSurvey(baseSummary, grid, osmFeatures = modernOsm),
            analysis, emptyMap(), externalServerConnected = true
        ).first()
        val highRmseCand = CandidateFusionEngine.buildCandidates(
            LoadedSurvey(baseSummary.copy(crossValidationRmse = 12.5), grid, osmFeatures = historicOsm),
            analysis, emptyMap(), externalServerConnected = true
        ).first()

        assertTrue("Historic OSM feature must NOT appear as modern alternative explanation", histCand.alternativeExplanations.isEmpty())
        assertTrue("Historic OSM feature must appear in supportingEvidence", histCand.supportingEvidence.any { it.contains("تاریخی") })
        assertTrue("Historic match must score higher confidence than modern confounder", histCand.confidenceScore > modernCand.confidenceScore)
        assertTrue("Missing Sentinel-2 must still be flagged in errorSources even when server is connected", histCand.errorSources.any { it.contains("Sentinel-2") })
        assertFalse("High RMSE (>8m) must strictly cap grade below STRONG", highRmseCand.grade == EvidenceGrade.STRONG)
    }
}
