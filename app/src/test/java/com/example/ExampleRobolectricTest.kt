package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.GeoBounds
import com.example.data.model.LoadedSurvey
import com.example.data.model.ScalarGrid
import com.example.data.model.SurveyMode
import com.example.data.model.SurveyProjectSummary
import com.example.domain.CandidateFusionEngine
import com.example.domain.SurveyFormatConverter
import com.example.domain.TerrainAnalysisEngine
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.exp

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `geojson export includes confidence robust z and error sources`() {
    val n = 20
    val vals = FloatArray(n * n) { idx ->
      val r = idx / n
      val c = idx % n
      1000f + 5f * exp(-((r - 10) * (r - 10) + (c - 10) * (c - 10)) / 6f)
    }
    val bounds = GeoBounds(35.0, 35.004, 51.0, 51.005)
    val grid = ScalarGrid(n, n, bounds, vals, 1000f, 1005f, "m")
    val analysis = TerrainAnalysisEngine.analyze(grid, filterRadiusCells = 4, anomalySigmaThreshold = 1.4f)
    val summary = SurveyProjectSummary(
      id = 4L, name = "آزمون GeoJSON", mode = SurveyMode.SURFACE_DEM,
      centerLat = bounds.centerLat, centerLon = bounds.centerLon, areaWidthMeters = 450.0,
      sourceLabel = "Benchmark", resolutionMeters = 22.0, rows = n, cols = n,
      minValue = analysis.rawGrid.minValue, maxValue = analysis.rawGrid.maxValue, unit = "m",
      crossValidationRmse = 7.5, crossValidationNote = "", isSample = false, createdAt = 0L, notes = ""
    )
    val survey = LoadedSurvey(summary, analysis.rawGrid)
    val candidates = CandidateFusionEngine.buildCandidates(survey, analysis, emptyMap(), false)
    val geoJson = SurveyFormatConverter.toCandidatesGeoJson(survey, candidates)
    assertTrue(geoJson.contains("\"confidence_score\""))
    assertTrue(geoJson.contains("\"robust_z_score\""))
    assertTrue(geoJson.contains("\"error_sources\""))
  }
}
