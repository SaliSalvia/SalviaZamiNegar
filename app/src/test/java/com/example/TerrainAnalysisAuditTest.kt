package com.example

import com.example.data.model.GeoBounds
import com.example.data.model.ScalarGrid
import com.example.domain.SurveyFormatConverter
import com.example.domain.TerrainAnalysisEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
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
}
