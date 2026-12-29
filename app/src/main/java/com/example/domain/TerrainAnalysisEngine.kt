package com.example.domain

import com.example.data.model.AnomalyKind
import com.example.data.model.AnomalyMarker
import com.example.data.model.ContourSegment
import com.example.data.model.GeoBounds
import com.example.data.model.ProcessedAnalysis
import com.example.data.model.ProfileSample
import com.example.data.model.QanatChain
import com.example.data.model.ScalarGrid
import java.util.PriorityQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object TerrainAnalysisEngine {

    fun analyze(
        rawGrid: ScalarGrid,
        filterRadiusCells: Int = 5,
        contourLevels: Int = 12,
        anomalySigmaThreshold: Float = 1.5f
    ): ProcessedAnalysis {
        val rows = rawGrid.rows
        val cols = rawGrid.cols
        val bounds = rawGrid.bounds
        val radius = filterRadiusCells.coerceIn(2, min(rows, cols) / 3)

        val metersPerDegLat = 111320.0
        val metersPerDegLon = (111320.0 * cos(Math.toRadians(bounds.centerLat))).coerceAtLeast(1000.0)
        val totalHeightMeters = abs(bounds.maxLat - bounds.minLat) * metersPerDegLat
        val totalWidthMeters = abs(bounds.maxLon - bounds.minLon) * metersPerDegLon
        val cellHeightMeters = (totalHeightMeters / (rows - 1).coerceAtLeast(1)).toFloat().coerceAtLeast(0.5f)
        val cellWidthMeters = (totalWidthMeters / (cols - 1).coerceAtLeast(1)).toFloat().coerceAtLeast(0.5f)

        val meanCellMeters = ((cellWidthMeters + cellHeightMeters) * 0.5f).coerceAtLeast(0.5f)
        val filterRadiusMeters = radius * meanCellMeters

        // Guard basic stats against non-finite values
        var sum = 0.0
        var validCount = 0
        for (v in rawGrid.values) {
            if (v.isFinite()) {
                sum += v
                validCount++
            }
        }
        val mean = (if (validCount > 0) sum / validCount else 0.0).toFloat()
        var varSum = 0.0
        for (v in rawGrid.values) {
            if (v.isFinite()) {
                val d = v - mean
                varSum += d * d
            }
        }
        val stdDev = sqrt(if (validCount > 0) varSum / validCount else 0.0).toFloat()

        // 1) Local Relief Model (LRM — Hesse 2010) with odd-reflection boundary padding
        // so tilted planes incur zero false edge anomalies.
        val cleanRaw = sanitizeNonFinite(rawGrid.values, mean)
        var cleanMin = Float.POSITIVE_INFINITY
        var cleanMax = Float.NEGATIVE_INFINITY
        for (v in cleanRaw) {
            if (v < cleanMin) cleanMin = v
            if (v > cleanMax) cleanMax = v
        }
        if (!cleanMin.isFinite() || !cleanMax.isFinite()) {
            cleanMin = 0f
            cleanMax = 0f
        }
        val cleanRawGrid = if (
            cleanRaw === rawGrid.values &&
            rawGrid.minValue.isFinite() &&
            rawGrid.maxValue.isFinite()
        ) {
            rawGrid
        } else {
            rawGrid.copy(values = cleanRaw, minValue = cleanMin, maxValue = cleanMax)
        }
        val smoothedMain = separableBoxBlur(cleanRaw, rows, cols, radius)
        val lrmVals = FloatArray(rows * cols)
        var lrmMin = Float.POSITIVE_INFINITY
        var lrmMax = Float.NEGATIVE_INFINITY
        var lrmSqSum = 0.0
        for (i in lrmVals.indices) {
            val diff = cleanRaw[i] - smoothedMain[i]
            lrmVals[i] = diff
            if (diff < lrmMin) lrmMin = diff
            if (diff > lrmMax) lrmMax = diff
            lrmSqSum += diff * diff
        }
        val lrmStd = sqrt(lrmSqSum / lrmVals.size.coerceAtLeast(1)).toFloat()
        val lrmMadSigma = computeRobustMadSigma(lrmVals)
        // Use robust MAD so steep cliffs never mask subtle mounds/sinks on adjacent plains.
        // On ultra-flat synthetic planes (MAD ≈ 0), cap the fallback below cliff-inflated stdDev.
        val lrmNoiseScale = when {
            lrmMadSigma >= 0.05f -> lrmMadSigma
            rawGrid.unit == "m" -> min(lrmStd, 0.40f)
            lrmMadSigma >= max(1e-3f, lrmStd * 0.22f) -> lrmMadSigma
            else -> lrmStd
        }
        val lrmGrid = ScalarGrid(rows, cols, bounds, lrmVals, lrmMin, lrmMax, rawGrid.unit)

        // Dual-scale perturbation LRMs for stability verification (smaller AND larger scales)
        val smallRadius = max(2, (radius * 2) / 3).coerceAtMost(radius)
        val altRadius = (radius + max(2, radius / 3)).coerceAtMost(max(radius + 1, min(rows, cols) / 2))
        val smoothedSmall = separableBoxBlur(cleanRaw, rows, cols, smallRadius)
        val smoothedAlt = separableBoxBlur(cleanRaw, rows, cols, altRadius)
        val lrmSmallVals = FloatArray(rows * cols) { i -> cleanRaw[i] - smoothedSmall[i] }
        val lrmAltVals = FloatArray(rows * cols) { i -> cleanRaw[i] - smoothedAlt[i] }

        // 2) Multi-Scale Relief Model (MSRM — Orengo & Petrie calibrated bandpass across physical meters)
        val rFine = max(1, (radius * 0.45f).roundToInt()).coerceAtLeast(1)
        val rMid = radius
        val rMacro = min(min(rows, cols) / 3, max(rMid + 2, (radius * 2.1f).roundToInt())).coerceAtLeast(rMid + 1)
        val smoothFine = separableBoxBlur(cleanRaw, rows, cols, rFine)
        val smoothMacro = separableBoxBlur(cleanRaw, rows, cols, rMacro)
        // Metric scale weighting emphasizes mid/archaeological wavelengths (~15–120 m) on DEM scans
        val (wFine, wMid, wMacro) = if (rawGrid.unit == "m" && filterRadiusMeters > 80f) {
            Triple(0.45f, 0.35f, 0.20f)
        } else {
            Triple(0.35f, 0.40f, 0.25f)
        }
        val msrmVals = FloatArray(rows * cols)
        var msrmMin = Float.POSITIVE_INFINITY
        var msrmMax = Float.NEGATIVE_INFINITY
        for (i in msrmVals.indices) {
            val dFine = cleanRaw[i] - smoothFine[i]
            val dMid = lrmVals[i]
            val dMacro = cleanRaw[i] - smoothMacro[i]
            val combined = dFine * wFine + dMid * wMid + dMacro * wMacro
            msrmVals[i] = combined
            if (combined < msrmMin) msrmMin = combined
            if (combined > msrmMax) msrmMax = combined
        }
        val msrmGrid = ScalarGrid(rows, cols, bounds, msrmVals, msrmMin, msrmMax, rawGrid.unit)

        // 3) Sky-View Factor (SVF), Positive Openness & Negative Openness (metric-isotropic bilinear rays)
        val svfResult = computeSvfAndOpenness(
            rawGrid = cleanRawGrid,
            cellWidth = cellWidthMeters,
            cellHeight = cellHeightMeters,
            maxSearchRadiusCells = radius.coerceIn(4, 9)
        )
        val svfGrid = svfResult.first
        val opennessGrid = svfResult.second
        val negativeOpennessGrid = svfResult.third

        // 4) Closed Depressions / Sink Depth (exact Priority-Flood, Barnes et al. 2014)
        val sinkDepthGrid = computeClosedSinkDepth(cleanRawGrid)

        // 5) Topographic Position Index (TPI — annular ring)
        val tpiVals = FloatArray(rows * cols)
        var tpiMin = Float.POSITIVE_INFINITY
        var tpiMax = Float.NEGATIVE_INFINITY
        val outerR = radius.coerceIn(2, 10)
        val innerR = (outerR / 2).coerceAtLeast(1)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                var ringSum = 0.0
                var count = 0
                for (dr in -outerR..outerR) {
                    val rr = r + dr
                    if (rr < 0 || rr >= rows) continue
                    for (dc in -outerR..outerR) {
                        val cc = c + dc
                        if (cc < 0 || cc >= cols) continue
                        val distSq = dr * dr + dc * dc
                        if (distSq in (innerR * innerR)..(outerR * outerR)) {
                            ringSum += cleanRaw[rr * cols + cc]
                            count++
                        }
                    }
                }
                val tpi = if (count > 0) cleanRaw[r * cols + c] - (ringSum / count).toFloat() else 0f
                tpiVals[r * cols + c] = tpi
                if (tpi < tpiMin) tpiMin = tpi
                if (tpi > tpiMax) tpiMax = tpi
            }
        }
        val tpiGrid = ScalarGrid(rows, cols, bounds, tpiVals, tpiMin, tpiMax, rawGrid.unit)

        // 6) Slope & Multi-Directional Hillshade (exact East/North/Up surface normal dot product)
        val slopeVals = FloatArray(rows * cols)
        val hillVals = FloatArray(rows * cols)
        var slopeMax = 0f
        var hillMin = Float.POSITIVE_INFINITY
        var hillMax = Float.NEGATIVE_INFINITY

        val altRad = Math.toRadians(35.0)
        val zenithRad = PI / 2.0 - altRad
        val cosZenith = cos(zenithRad)
        val sinZenith = sin(zenithRad)
        // Compass azimuths CW from North (0=N, 90=E, 180=S, 270=W)
        val lightVectors = listOf(315.0, 270.0, 225.0, 45.0).map { azDeg ->
            val az = Math.toRadians(azDeg)
            Triple(sinZenith * sin(az), sinZenith * cos(az), cosZenith) // (Lx_east, Ly_north, Lz_up)
        }

        for (r in 0 until rows) {
            val rUp = (r - 1).coerceAtLeast(0)
            val rDn = (r + 1).coerceAtMost(rows - 1)
            val spanRows = (rDn - rUp).coerceAtLeast(1)
            for (c in 0 until cols) {
                val cLt = (c - 1).coerceAtLeast(0)
                val cRt = (c + 1).coerceAtMost(cols - 1)
                val spanCols = (cRt - cLt).coerceAtLeast(1)

                // r increases southward, so North is rUp and South is rDn
                val dzDEast = (cleanRawGrid.get(r, cRt) - cleanRawGrid.get(r, cLt)).toDouble() / (spanCols * cellWidthMeters)
                val dzDNorth = (cleanRawGrid.get(rUp, c) - cleanRawGrid.get(rDn, c)).toDouble() / (spanRows * cellHeightMeters)
                val gradSq = dzDEast * dzDEast + dzDNorth * dzDNorth
                val slopeRad = atan(sqrt(gradSq))
                val slopeDeg = Math.toDegrees(slopeRad).toFloat()
                slopeVals[r * cols + c] = slopeDeg
                if (slopeDeg > slopeMax) slopeMax = slopeDeg

                val invNorm = 1.0 / sqrt(1.0 + gradSq)
                val nx = -dzDEast * invNorm
                val ny = -dzDNorth * invNorm
                val nz = invNorm
                var shadeSum = 0.0
                for ((lx, ly, lz) in lightVectors) {
                    val hs = nx * lx + ny * ly + nz * lz
                    shadeSum += hs.coerceIn(0.0, 1.0)
                }
                val hill = (shadeSum / lightVectors.size).toFloat()
                hillVals[r * cols + c] = hill
                if (hill < hillMin) hillMin = hill
                if (hill > hillMax) hillMax = hill
            }
        }
        val slopeGrid = ScalarGrid(rows, cols, bounds, slopeVals, 0f, slopeMax.coerceAtLeast(1f), "°")
        val hillGrid = ScalarGrid(rows, cols, bounds, hillVals, hillMin, hillMax.coerceAtLeast(hillMin + 0.01f), "")

        // 7) Contours
        val contours = extractContours(cleanRawGrid, contourLevels)

        // 8) Local Anomalies: gather full pool first so qanat alignment sees subtle shafts
        val anomalyPool = detectLocalAnomalies(
            lrmGrid = lrmGrid,
            msrmGrid = msrmGrid,
            rawGrid = cleanRawGrid,
            sinkDepthGrid = sinkDepthGrid,
            lrmSmallVals = lrmSmallVals,
            lrmAltVals = lrmAltVals,
            lrmNoiseScale = lrmNoiseScale,
            sigmaThreshold = anomalySigmaThreshold,
            filterRadius = radius,
            maxResults = 40
        )

        // 9) Collinear Qanat Shaft Chain Alignment Detector (Total Least Squares PCA + gap tolerance)
        val qanatChainsRaw = detectQanatChains(anomalyPool, cellWidthMeters, cellHeightMeters)
        val chainedIds = qanatChainsRaw.flatMap { it.nodeIds }.toSet()
        // Unconditionally keep every node belonging to an accepted qanat chain, then fill with top isolated anomalies
        val chainNodes = anomalyPool.filter { it.id in chainedIds }
        val isolatedNodes = anomalyPool
            .filter { it.id !in chainedIds }
            .sortedByDescending { abs(it.deviation) }
            .take(max(0, 14 - chainNodes.size))
        val selectedOrig = (chainNodes + isolatedNodes).sortedByDescending { abs(it.deviation) }
        val oldToNewId = HashMap<Int, Int>(selectedOrig.size)
        val anomalies = selectedOrig.mapIndexed { idx, marker ->
            val newId = idx + 1
            oldToNewId[marker.id] = newId
            marker.copy(id = newId)
        }
        val qanatChains = qanatChainsRaw.map { chain ->
            chain.copy(nodeIds = chain.nodeIds.mapNotNull { oldToNewId[it] })
        }.filter { it.nodeIds.size >= 3 }

        return ProcessedAnalysis(
            rawGrid = cleanRawGrid,
            lrmGrid = lrmGrid,
            msrmGrid = msrmGrid,
            svfGrid = svfGrid,
            opennessGrid = opennessGrid,
            sinkDepthGrid = sinkDepthGrid,
            tpiGrid = tpiGrid,
            slopeGrid = slopeGrid,
            hillshadeGrid = hillGrid,
            contours = contours,
            anomalies = anomalies,
            qanatChains = qanatChains,
            meanValue = mean,
            stdDev = stdDev,
            reliefMeters = (cleanRawGrid.maxValue - cleanRawGrid.minValue).coerceAtLeast(0f),
            cellWidthMeters = cellWidthMeters,
            cellHeightMeters = cellHeightMeters,
            filterRadiusCells = radius,
            negativeOpennessGrid = negativeOpennessGrid,
            lrmMadSigma = lrmMadSigma,
            filterRadiusMeters = filterRadiusMeters
        )
    }

    /**
     * Computes Sky-View Factor (0..1), Positive Openness (deg), and Negative Openness (deg)
     * across 8 compass azimuths using bilinear-interpolated metric-uniform rays (Zakšek et al. 2011; Yokoyama et al. 2002).
     */
    private fun computeSvfAndOpenness(
        rawGrid: ScalarGrid,
        cellWidth: Float,
        cellHeight: Float,
        maxSearchRadiusCells: Int
    ): Triple<ScalarGrid, ScalarGrid, ScalarGrid> {
        val rows = rawGrid.rows
        val cols = rawGrid.cols
        val svfVals = FloatArray(rows * cols)
        val openVals = FloatArray(rows * cols)
        val negOpenVals = FloatArray(rows * cols)
        val azimuthDegs = doubleArrayOf(0.0, 45.0, 90.0, 135.0, 180.0, 225.0, 270.0, 315.0)
        val stepMeters = ((cellWidth + cellHeight) * 0.5).coerceAtLeast(0.5)
        val maxSteps = maxSearchRadiusCells.coerceIn(3, 10)

        var svfMin = Float.POSITIVE_INFINITY
        var svfMax = Float.NEGATIVE_INFINITY
        var opMin = Float.POSITIVE_INFINITY
        var opMax = Float.NEGATIVE_INFINITY
        var negMin = Float.POSITIVE_INFINITY
        var negMax = Float.NEGATIVE_INFINITY

        val invWidth = 1.0 / cellWidth.coerceAtLeast(0.5f)
        val invHeight = 1.0 / cellHeight.coerceAtLeast(0.5f)

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val z0 = rawGrid.get(r, c).toDouble()
                var sinHorizonSum = 0.0
                var posZenithSumDeg = 0.0
                var negNadirSumDeg = 0.0
                var validDirs = 0

                for (azDeg in azimuthDegs) {
                    val azRad = Math.toRadians(azDeg)
                    val dirEast = sin(azRad)
                    val dirSouth = -cos(azRad) // row index grows southward
                    var maxElevAngle = -PI / 2.0
                    var minElevAngle = PI / 2.0
                    var bestPosElevAngle = 0.0
                    var sawNeighbor = false

                    for (step in 1..maxSteps) {
                        val distM = step * stepMeters
                        val fc = c + dirEast * distM * invWidth
                        val fr = r + dirSouth * distM * invHeight
                        if (fr < 0.0 || fr > (rows - 1).toDouble() || fc < 0.0 || fc > (cols - 1).toDouble()) break
                        val zSample = sampleBilinearIndex(rawGrid, fc.toFloat(), fr.toFloat()).toDouble()
                        val angle = atan2(zSample - z0, distM)
                        sawNeighbor = true
                        if (angle > maxElevAngle) maxElevAngle = angle
                        if (angle < minElevAngle) minElevAngle = angle
                        if (angle > bestPosElevAngle) bestPosElevAngle = angle
                    }
                    if (sawNeighbor) {
                        validDirs++
                        sinHorizonSum += sin(bestPosElevAngle)
                        posZenithSumDeg += Math.toDegrees((PI / 2.0) - maxElevAngle).coerceIn(0.0, 180.0)
                        negNadirSumDeg += Math.toDegrees((PI / 2.0) + minElevAngle).coerceIn(0.0, 180.0)
                    }
                }

                val svf = if (validDirs > 0) (1.0 - (sinHorizonSum / validDirs)).toFloat().coerceIn(0f, 1f) else 1f
                val open = if (validDirs > 0) (posZenithSumDeg / validDirs).toFloat().coerceIn(0f, 180f) else 90f
                val negOpen = if (validDirs > 0) (negNadirSumDeg / validDirs).toFloat().coerceIn(0f, 180f) else 90f
                val idx = r * cols + c
                svfVals[idx] = svf
                openVals[idx] = open
                negOpenVals[idx] = negOpen
                if (svf < svfMin) svfMin = svf
                if (svf > svfMax) svfMax = svf
                if (open < opMin) opMin = open
                if (open > opMax) opMax = open
                if (negOpen < negMin) negMin = negOpen
                if (negOpen > negMax) negMax = negOpen
            }
        }
        return Triple(
            ScalarGrid(rows, cols, rawGrid.bounds, svfVals, svfMin, svfMax.coerceAtLeast(svfMin + 0.01f), ""),
            ScalarGrid(rows, cols, rawGrid.bounds, openVals, opMin, opMax.coerceAtLeast(opMin + 0.1f), "°"),
            ScalarGrid(rows, cols, rawGrid.bounds, negOpenVals, negMin, negMax.coerceAtLeast(negMin + 0.1f), "°")
        )
    }

    /**
     * Exact Priority-Flood depression filling (Barnes et al., 2014).
     * Guaranteed O(N log N) single-pass convergence with zero ceiling artifacts.
     */
    private fun computeClosedSinkDepth(rawGrid: ScalarGrid): ScalarGrid {
        val rows = rawGrid.rows
        val cols = rawGrid.cols
        val total = rows * cols
        val filled = FloatArray(total) { i -> rawGrid.values[i] }
        val visited = BooleanArray(total)

        data class CellNode(val idx: Int, val elev: Float)

        val pq = PriorityQueue<CellNode>(total.coerceAtLeast(16)) { a, b ->
            a.elev.compareTo(b.elev)
        }

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val isBorder = r == 0 || r == rows - 1 || c == 0 || c == cols - 1
                if (isBorder) {
                    val idx = r * cols + c
                    visited[idx] = true
                    pq.add(CellNode(idx, rawGrid.values[idx]))
                }
            }
        }

        val drs = intArrayOf(-1, -1, -1, 0, 0, 1, 1, 1)
        val dcs = intArrayOf(-1, 0, 1, -1, 1, -1, 0, 1)

        while (pq.isNotEmpty()) {
            val cur = pq.poll() ?: break
            val cr = cur.idx / cols
            val cc = cur.idx % cols
            for (k in 0 until 8) {
                val nr = cr + drs[k]
                val nc = cc + dcs[k]
                if (nr < 0 || nr >= rows || nc < 0 || nc >= cols) continue
                val nIdx = nr * cols + nc
                if (visited[nIdx]) continue
                visited[nIdx] = true
                val rawZ = rawGrid.values[nIdx]
                val spillZ = max(rawZ, cur.elev)
                filled[nIdx] = spillZ
                pq.add(CellNode(nIdx, spillZ))
            }
        }

        val depth = FloatArray(total)
        var maxDepth = 0f
        for (i in 0 until total) {
            val d = (filled[i] - rawGrid.values[i]).coerceAtLeast(0f)
            depth[i] = d
            if (d > maxDepth) maxDepth = d
        }
        return ScalarGrid(rows, cols, rawGrid.bounds, depth, 0f, maxDepth.coerceAtLeast(0.1f), rawGrid.unit)
    }

    /**
     * Detects collinear alignments of 3+ same-type anomalies (characteristic of Iranian Qanat shaft lines)
     * using Total Least Squares (PCA) principal-axis refitting, spacing CV checks,
     * 1-missing-shaft gap tolerance, and overlap deduplication.
     */
    private fun detectQanatChains(
        anomalies: List<AnomalyMarker>,
        cellWidthMeters: Float,
        cellHeightMeters: Float
    ): List<QanatChain> {
        if (anomalies.size < 3) return emptyList()

        data class RawChain(
            val nodes: List<AnomalyMarker>,
            val azimuthDeg: Float,
            val meanSpacing: Float,
            val perpRmsMeters: Float,
            val linearityR2: Float,
            val spacingCv: Float,
            val hasInferredGap: Boolean
        )

        val cellMin = min(cellWidthMeters, cellHeightMeters).coerceAtLeast(0.5f)
        val minAbDist = max(18f, cellMin * 1.8f)
        val maxAbDist = max(750f, cellMin * 38f).coerceAtMost(2200f)
        val maxPerp = max(22f, cellMin * 2.1f).coerceAtMost(80f)

        val rawChains = ArrayList<RawChain>()
        val usedNodeKeys = HashSet<String>()

        for (i in anomalies.indices) {
            for (j in i + 1 until anomalies.size) {
                val a = anomalies[i]
                val b = anomalies[j]
                if (a.kind != b.kind) continue
                val ax = a.col * cellWidthMeters
                val ay = a.row * cellHeightMeters
                val bx = b.col * cellWidthMeters
                val by = b.row * cellHeightMeters
                val abDist = hypot(bx - ax, by - ay)
                if (abDist < minAbDist || abDist > maxAbDist) continue

                val candidate = mutableListOf(a, b)
                for (k in anomalies.indices) {
                    if (k == i || k == j) continue
                    val p = anomalies[k]
                    if (p.kind != a.kind) continue
                    val px = p.col * cellWidthMeters
                    val py = p.row * cellHeightMeters
                    val perpDist = abs((by - ay) * px - (bx - ax) * py + bx * ay - by * ax) / abDist
                    if (perpDist <= maxPerp) {
                        candidate.add(p)
                    }
                }
                if (candidate.size < 3) continue

                // Refit principal axis using Total Least Squares (2D covariance eigenvector)
                val meanX = candidate.map { it.col * cellWidthMeters }.average()
                val meanY = candidate.map { it.row * cellHeightMeters }.average()
                var sxx = 0.0
                var syy = 0.0
                var sxy = 0.0
                for (p in candidate) {
                    val dx = p.col * cellWidthMeters - meanX
                    val dy = p.row * cellHeightMeters - meanY
                    sxx += dx * dx
                    syy += dy * dy
                    sxy += dx * dy
                }
                val totalVar = sxx + syy
                if (totalVar < 1e-3) continue
                val disc = sqrt(((sxx - syy) * (sxx - syy) + 4.0 * sxy * sxy).coerceAtLeast(0.0))
                val lambdaMajor = 0.5 * (totalVar + disc)
                val lambdaMinor = (0.5 * (totalVar - disc)).coerceAtLeast(0.0)
                val linearityR2 = (lambdaMajor / totalVar).toFloat().coerceIn(0f, 1f)
                val perpRms = sqrt(lambdaMinor / candidate.size).toFloat()
                if (perpRms > maxPerp * 0.85f || linearityR2 < 0.94f) continue

                val axisAngle = 0.5 * atan2(2.0 * sxy, sxx - syy)
                val cosA = cos(axisAngle)
                val sinA = sin(axisAngle)

                val sorted = candidate.sortedBy {
                    (it.col * cellWidthMeters) * cosA + (it.row * cellHeightMeters) * sinA
                }
                val key = sorted.joinToString("-") { it.id.toString() }
                if (!usedNodeKeys.add(key)) continue

                val spacings = ArrayList<Float>(sorted.size - 1)
                for (m in 0 until sorted.size - 1) {
                    val dx = (sorted[m + 1].col - sorted[m].col) * cellWidthMeters
                    val dy = (sorted[m + 1].row - sorted[m].row) * cellHeightMeters
                    spacings.add(hypot(dx, dy))
                }
                val sortedSpacings = spacings.sorted()
                val baseStep = sortedSpacings.first().coerceAtLeast(1f)
                val medianSpacing = (
                    if (sortedSpacings.size % 2 == 1) {
                        sortedSpacings[sortedSpacings.size / 2]
                    } else {
                        0.5f * (sortedSpacings[sortedSpacings.size / 2 - 1] + sortedSpacings[sortedSpacings.size / 2])
                    }
                    ).coerceAtLeast(1f)
                // On 3-node chains (2 spacings), median blends the normal step and a missing-shaft gap; use baseStep.
                val refSpacing = if (spacings.size == 2) baseStep else medianSpacing
                val regularRange = if (spacings.size == 2) 0.70f..1.35f else 0.55f..1.48f

                // Support at most one collapsed/missing shaft (~2x base spacing) on 3+ node chains
                var gapCount = 0
                var validRegularity = true
                val normalizedSpacings = ArrayList<Float>(spacings.size)
                for (d in spacings) {
                    val ratioToRef = d / refSpacing
                    val ratioToBase = d / baseStep
                    when {
                        ratioToRef in regularRange -> normalizedSpacings.add(d)
                        ratioToBase in 1.65f..2.35f && gapCount == 0 -> {
                            gapCount++
                            normalizedSpacings.add(d * 0.5f)
                        }
                        ratioToRef in 1.65f..2.35f && gapCount == 0 -> {
                            gapCount++
                            normalizedSpacings.add(d * 0.5f)
                        }
                        else -> validRegularity = false
                    }
                }
                if (!validRegularity || normalizedSpacings.isEmpty()) continue

                val meanSpacing = normalizedSpacings.average().toFloat().coerceAtLeast(1f)
                val spacingVar = normalizedSpacings.map { (it - meanSpacing) * (it - meanSpacing) }.average()
                val spacingCv = (sqrt(spacingVar) / meanSpacing).toFloat()
                if (spacingCv > 0.34f) continue

                // Azimuth CW from North in [0, 180)
                val azDeg = ((Math.toDegrees(axisAngle) + 450.0) % 180.0).toFloat()
                rawChains.add(
                    RawChain(
                        nodes = sorted,
                        azimuthDeg = azDeg,
                        meanSpacing = meanSpacing,
                        perpRmsMeters = perpRms,
                        linearityR2 = linearityR2,
                        spacingCv = spacingCv,
                        hasInferredGap = gapCount > 0
                    )
                )
            }
        }

        // Suppress duplicate/subset chains with >= 60% node overlap
        val ordered = rawChains.sortedWith(
            compareByDescending<RawChain> { it.nodes.size }
                .thenBy { it.hasInferredGap }
                .thenByDescending { it.linearityR2 }
                .thenBy { it.perpRmsMeters }
        )
        val accepted = ArrayList<QanatChain>()
        val acceptedNodeSets = ArrayList<Set<Int>>()
        for (rc in ordered) {
            val idSet = rc.nodes.map { it.id }.toSet()
            val overlapsExisting = acceptedNodeSets.any { existing ->
                val shared = idSet.count { it in existing }
                shared.toFloat() / idSet.size >= 0.6f
            }
            if (overlapsExisting) continue
            acceptedNodeSets.add(idSet)
            accepted.add(
                QanatChain(
                    id = accepted.size + 1,
                    nodeIds = rc.nodes.map { it.id },
                    points = rc.nodes.map { it.lat to it.lon },
                    azimuthDeg = rc.azimuthDeg,
                    meanSpacingMeters = rc.meanSpacing,
                    linearityR2 = rc.linearityR2,
                    perpRmsMeters = rc.perpRmsMeters,
                    spacingCv = rc.spacingCv,
                    hasInferredGap = rc.hasInferredGap
                )
            )
            if (accepted.size >= 3) break
        }
        return accepted
    }

    fun extractContours(grid: ScalarGrid, numLevels: Int): List<ContourSegment> {
        val range = grid.maxValue - grid.minValue
        if (range <= 1e-5f || numLevels < 2) return emptyList()

        val segments = ArrayList<ContourSegment>(numLevels * grid.cols * 2)
        val rows = grid.rows
        val cols = grid.cols
        val invCols = 1f / (cols - 1).coerceAtLeast(1)
        val invRows = 1f / (rows - 1).coerceAtLeast(1)

        fun interp(v1: Float, v2: Float, level: Float): Float {
            val denom = v2 - v1
            if (abs(denom) < 1e-6f) return 0.5f
            return ((level - v1) / denom).coerceIn(0f, 1f)
        }

        for (li in 1 until numLevels) {
            val level = grid.minValue + (range * li) / numLevels
            val isMajor = li % 3 == 0
            for (r in 0 until rows - 1) {
                for (c in 0 until cols - 1) {
                    val v0 = grid.get(r, c)
                    val v1 = grid.get(r, c + 1)
                    val v2 = grid.get(r + 1, c + 1)
                    val v3 = grid.get(r + 1, c)

                    var mask = 0
                    if (v0 >= level) mask = mask or 8
                    if (v1 >= level) mask = mask or 4
                    if (v2 >= level) mask = mask or 2
                    if (v3 >= level) mask = mask or 1
                    if (mask == 0 || mask == 15) continue

                    val topX = (c + interp(v0, v1, level)) * invCols
                    val topY = r * invRows
                    val rightX = (c + 1) * invCols
                    val rightY = (r + interp(v1, v2, level)) * invRows
                    val bottomX = (c + interp(v3, v2, level)) * invCols
                    val bottomY = (r + 1) * invRows
                    val leftX = c * invCols
                    val leftY = (r + interp(v0, v3, level)) * invRows

                    when (mask) {
                        1, 14 -> segments.add(ContourSegment(leftX, leftY, bottomX, bottomY, level, isMajor))
                        2, 13 -> segments.add(ContourSegment(bottomX, bottomY, rightX, rightY, level, isMajor))
                        3, 12 -> segments.add(ContourSegment(leftX, leftY, rightX, rightY, level, isMajor))
                        4, 11 -> segments.add(ContourSegment(topX, topY, rightX, rightY, level, isMajor))
                        5 -> {
                            segments.add(ContourSegment(leftX, leftY, topX, topY, level, isMajor))
                            segments.add(ContourSegment(bottomX, bottomY, rightX, rightY, level, isMajor))
                        }
                        6, 9 -> segments.add(ContourSegment(topX, topY, bottomX, bottomY, level, isMajor))
                        7, 8 -> segments.add(ContourSegment(leftX, leftY, topX, topY, level, isMajor))
                        10 -> {
                            segments.add(ContourSegment(leftX, leftY, bottomX, bottomY, level, isMajor))
                            segments.add(ContourSegment(topX, topY, rightX, rightY, level, isMajor))
                        }
                    }
                }
            }
        }
        return segments
    }

    private fun detectLocalAnomalies(
        lrmGrid: ScalarGrid,
        msrmGrid: ScalarGrid,
        rawGrid: ScalarGrid,
        sinkDepthGrid: ScalarGrid,
        lrmSmallVals: FloatArray,
        lrmAltVals: FloatArray,
        lrmNoiseScale: Float,
        sigmaThreshold: Float,
        filterRadius: Int = 5,
        maxResults: Int = 40
    ): List<AnomalyMarker> {
        if (!lrmNoiseScale.isFinite() || lrmNoiseScale < 1e-4f) return emptyList()
        val threshold = lrmNoiseScale * sigmaThreshold
        val rows = lrmGrid.rows
        val cols = lrmGrid.cols
        val margin = max(3, filterRadius / 2).coerceAtMost((min(rows, cols) / 2) - 1).coerceAtLeast(1)
        val edgeWarnMargin = margin + max(2, filterRadius / 2)
        // Scale non-max suppression window proportionally with filter radius
        val win = (filterRadius / 2 + 1).coerceIn(2, 5)

        val candidates = ArrayList<AnomalyMarker>()
        for (r in margin until rows - margin) {
            for (c in margin until cols - margin) {
                val curIdx = r * cols + c
                val valHere = lrmGrid.get(r, c)
                if (!valHere.isFinite() || abs(valHere) < threshold) continue

                var isPeak = valHere > 0f
                var isTrough = valHere < 0f
                for (dr in -win..win) {
                    for (dc in -win..win) {
                        if (dr == 0 && dc == 0) continue
                        val nr = (r + dr).coerceIn(0, rows - 1)
                        val nc = (c + dc).coerceIn(0, cols - 1)
                        val nIdx = nr * cols + nc
                        val neighbor = lrmGrid.get(nr, nc)
                        // Deterministic tie-break prevents duplicate markers on flat plateaus
                        if (isPeak && (neighbor > valHere || (neighbor == valHere && nIdx < curIdx))) isPeak = false
                        if (isTrough && (neighbor < valHere || (neighbor == valHere && nIdx < curIdx))) isTrough = false
                    }
                }
                if (isPeak || isTrough) {
                    val lat = lrmGrid.bounds.maxLat -
                        (r.toDouble() / (rows - 1).coerceAtLeast(1)) * (lrmGrid.bounds.maxLat - lrmGrid.bounds.minLat)
                    val lon = lrmGrid.bounds.minLon +
                        (c.toDouble() / (cols - 1).coerceAtLeast(1)) * (lrmGrid.bounds.maxLon - lrmGrid.bounds.minLon)

                    // Dual-scale stability check (both smaller and larger filter scales)
                    val smallVal = lrmSmallVals[curIdx]
                    val altVal = lrmAltVals[curIdx]
                    val sameSignSmall = (valHere > 0f && smallVal > 0f) || (valHere < 0f && smallVal < 0f)
                    val sameSignLarge = (valHere > 0f && altVal > 0f) || (valHere < 0f && altVal < 0f)
                    val isStable = sameSignSmall && sameSignLarge &&
                        abs(smallVal) >= threshold * 0.50f &&
                        abs(altVal) >= threshold * 0.60f

                    val msrmVal = msrmGrid.get(r, c)
                    val msrmAgree = if ((valHere > 0f && msrmVal > 0f) || (valHere < 0f && msrmVal < 0f)) {
                        (abs(msrmVal) / abs(valHere).coerceAtLeast(1e-4f)).coerceIn(0f, 1.5f)
                    } else 0f
                    val robustZ = (valHere / lrmNoiseScale).coerceIn(-25f, 25f)
                    val nearEdge = r < edgeWarnMargin || r >= rows - edgeWarnMargin ||
                        c < edgeWarnMargin || c >= cols - edgeWarnMargin

                    candidates.add(
                        AnomalyMarker(
                            id = 0,
                            kind = if (isPeak) AnomalyKind.MOUND else AnomalyKind.DEPRESSION,
                            row = r,
                            col = c,
                            lat = lat,
                            lon = lon,
                            deviation = valHere,
                            rawValue = rawGrid.get(r, c),
                            sinkDepth = sinkDepthGrid.get(r, c),
                            isStable = isStable,
                            robustZScore = robustZ,
                            msrmAgreement = msrmAgree,
                            nearEdge = nearEdge
                        )
                    )
                }
            }
        }

        return candidates
            .sortedByDescending { abs(it.deviation) }
            .take(maxResults)
            .mapIndexed { idx, marker -> marker.copy(id = idx + 1) }
    }

    fun sampleProfile(
        analysis: ProcessedAnalysis,
        startFracX: Float,
        startFracY: Float,
        endFracX: Float,
        endFracY: Float,
        samples: Int = 48
    ): List<ProfileSample> {
        val raw = analysis.rawGrid
        val lrm = analysis.lrmGrid
        val slope = analysis.slopeGrid
        val rows = raw.rows
        val cols = raw.cols

        val totalDxMeters = (endFracX - startFracX) * (cols - 1) * analysis.cellWidthMeters
        val totalDyMeters = (endFracY - startFracY) * (rows - 1) * analysis.cellHeightMeters
        val totalDist = hypot(totalDxMeters, totalDyMeters)

        return (0 until samples).map { i ->
            val t = i.toFloat() / (samples - 1).coerceAtLeast(1)
            val fx = (startFracX + (endFracX - startFracX) * t).coerceIn(0f, 1f)
            val fy = (startFracY + (endFracY - startFracY) * t).coerceIn(0f, 1f)
            val r = (fy * (rows - 1)).roundToInt().coerceIn(0, rows - 1)
            val c = (fx * (cols - 1)).roundToInt().coerceIn(0, cols - 1)
            val lat = raw.bounds.maxLat - fy * (raw.bounds.maxLat - raw.bounds.minLat)
            val lon = raw.bounds.minLon + fx * (raw.bounds.maxLon - raw.bounds.minLon)
            ProfileSample(
                distanceMeters = totalDist * t,
                lat = lat,
                lon = lon,
                rawValue = sampleBilinear(raw, fx, fy),
                lrmValue = sampleBilinear(lrm, fx, fy),
                slopeDeg = slope.get(r, c)
            )
        }
    }

    private fun sampleBilinear(grid: ScalarGrid, fx: Float, fy: Float): Float {
        val gx = fx.coerceIn(0f, 1f) * (grid.cols - 1)
        val gy = fy.coerceIn(0f, 1f) * (grid.rows - 1)
        val x0 = gx.toInt().coerceIn(0, grid.cols - 1)
        val y0 = gy.toInt().coerceIn(0, grid.rows - 1)
        val x1 = (x0 + 1).coerceAtMost(grid.cols - 1)
        val y1 = (y0 + 1).coerceAtMost(grid.rows - 1)
        val dx = gx - x0
        val dy = gy - y0
        val top = grid.get(y0, x0) + (grid.get(y0, x1) - grid.get(y0, x0)) * dx
        val bot = grid.get(y1, x0) + (grid.get(y1, x1) - grid.get(y1, x0)) * dx
        return top + (bot - top) * dy
    }

    fun gridScatteredIdw(
        xs: DoubleArray,
        ys: DoubleArray,
        vals: DoubleArray,
        gridSize: Int = 48,
        power: Double = 2.0,
        unit: String = "Ω·m",
        isLonLat: Boolean = false
    ): ScalarGrid {
        require(xs.isNotEmpty() && xs.size == ys.size && xs.size == vals.size)
        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        for (i in xs.indices) {
            if (!xs[i].isFinite() || !ys[i].isFinite() || !vals[i].isFinite()) continue
            if (xs[i] < minX) minX = xs[i]
            if (xs[i] > maxX) maxX = xs[i]
            if (ys[i] < minY) minY = ys[i]
            if (ys[i] > maxY) maxY = ys[i]
        }
        if (!minX.isFinite() || !minY.isFinite()) {
            minX = 0.0; maxX = 1.0; minY = 0.0; maxY = 1.0
        }
        if (abs(maxX - minX) < 1e-6) { minX -= 0.001; maxX += 0.001 }
        if (abs(maxY - minY) < 1e-6) { minY -= 0.001; maxY += 0.001 }

        // Correct longitudinal convergence (~15-20% E-W stretch at 30-36°N in Iran)
        val xScale = if (isLonLat) cos(Math.toRadians((minY + maxY) * 0.5)).coerceAtLeast(0.1) else 1.0

        val out = FloatArray(gridSize * gridSize)
        var minV = Float.POSITIVE_INFINITY
        var maxV = Float.NEGATIVE_INFINITY

        for (r in 0 until gridSize) {
            val fy = r.toDouble() / (gridSize - 1).coerceAtLeast(1)
            val y = maxY - fy * (maxY - minY)
            for (c in 0 until gridSize) {
                val fx = c.toDouble() / (gridSize - 1).coerceAtLeast(1)
                val x = minX + fx * (maxX - minX)

                var num = 0.0
                var den = 0.0
                var exactMatch: Double? = null
                for (i in xs.indices) {
                    if (!xs[i].isFinite() || !ys[i].isFinite() || !vals[i].isFinite()) continue
                    val dx = (x - xs[i]) * xScale
                    val dy = y - ys[i]
                    val dSq = dx * dx + dy * dy
                    if (dSq < 1e-12) {
                        exactMatch = vals[i]
                        break
                    }
                    val dist = sqrt(dSq)
                    val w = 1.0 / Math.pow(dist, power)
                    num += w * vals[i]
                    den += w
                }
                val interp = (exactMatch ?: if (den > 0.0) num / den else 0.0).toFloat()
                out[r * gridSize + c] = interp
                if (interp < minV) minV = interp
                if (interp > maxV) maxV = interp
            }
        }

        val bounds = GeoBounds(minLat = minY, maxLat = maxY, minLon = minX, maxLon = maxX)
        return ScalarGrid(gridSize, gridSize, bounds, out, minV, maxV, unit)
    }

    private fun sampleBilinearIndex(grid: ScalarGrid, fc: Float, fr: Float): Float {
        val x0 = fc.toInt().coerceIn(0, grid.cols - 1)
        val y0 = fr.toInt().coerceIn(0, grid.rows - 1)
        val x1 = (x0 + 1).coerceAtMost(grid.cols - 1)
        val y1 = (y0 + 1).coerceAtMost(grid.rows - 1)
        val dx = (fc - x0).coerceIn(0f, 1f)
        val dy = (fr - y0).coerceIn(0f, 1f)
        val top = grid.get(y0, x0) + (grid.get(y0, x1) - grid.get(y0, x0)) * dx
        val bot = grid.get(y1, x0) + (grid.get(y1, x1) - grid.get(y1, x0)) * dx
        return top + (bot - top) * dy
    }

    private fun sanitizeNonFinite(values: FloatArray, fallback: Float): FloatArray {
        var needsCopy = false
        for (v in values) {
            if (!v.isFinite()) {
                needsCopy = true
                break
            }
        }
        if (!needsCopy) return values
        return FloatArray(values.size) { i -> if (values[i].isFinite()) values[i] else fallback }
    }

    private fun computeRobustMadSigma(values: FloatArray): Float {
        if (values.isEmpty()) return 0f
        var finiteCount = 0
        for (v in values) if (v.isFinite()) finiteCount++
        if (finiteCount == 0) return 0f
        val sorted = FloatArray(finiteCount)
        var k = 0
        for (v in values) if (v.isFinite()) sorted[k++] = v
        sorted.sort()
        val median = if (finiteCount % 2 == 1) {
            sorted[finiteCount / 2]
        } else {
            0.5f * (sorted[finiteCount / 2 - 1] + sorted[finiteCount / 2])
        }
        for (i in 0 until finiteCount) {
            sorted[i] = abs(sorted[i] - median)
        }
        sorted.sort()
        val mad = if (finiteCount % 2 == 1) {
            sorted[finiteCount / 2]
        } else {
            0.5f * (sorted[finiteCount / 2 - 1] + sorted[finiteCount / 2])
        }
        return mad * 1.4826f
    }

    /**
     * Separable 2-pass box blur (triangular/pseudo-Gaussian kernel) with odd-reflection
     * boundary extension: `f(-k) = 2*f(0) - f(k)`. Preserves linear plane slopes with zero edge drift.
     */
    private fun separableBoxBlur(src: FloatArray, rows: Int, cols: Int, radius: Int): FloatArray {
        if (radius <= 0 || rows == 0 || cols == 0) return src.copyOf()
        val maxCol = cols - 1
        val maxRow = rows - 1
        val winSize = radius * 2 + 1
        val temp = FloatArray(rows * cols)
        val dst = FloatArray(rows * cols)

        fun sampleRowReflected(arr: FloatArray, rowOffset: Int, idx: Int): Float {
            return when {
                idx < 0 -> {
                    val m = (-idx).coerceAtMost(maxCol)
                    2f * arr[rowOffset] - arr[rowOffset + m]
                }
                idx > maxCol -> {
                    val m = (maxCol - (idx - maxCol)).coerceAtLeast(0)
                    2f * arr[rowOffset + maxCol] - arr[rowOffset + m]
                }
                else -> arr[rowOffset + idx]
            }
        }

        fun sampleColReflected(arr: FloatArray, col: Int, idx: Int): Float {
            return when {
                idx < 0 -> {
                    val m = (-idx).coerceAtMost(maxRow)
                    2f * arr[col] - arr[m * cols + col]
                }
                idx > maxRow -> {
                    val m = (maxRow - (idx - maxRow)).coerceAtLeast(0)
                    2f * arr[maxRow * cols + col] - arr[m * cols + col]
                }
                else -> arr[idx * cols + col]
            }
        }

        repeat(2) { pass ->
            val input = if (pass == 0) src else dst
            for (r in 0 until rows) {
                val ro = r * cols
                var sum = 0.0
                for (k in -radius..radius) {
                    sum += sampleRowReflected(input, ro, k)
                }
                for (c in 0 until cols) {
                    temp[ro + c] = (sum / winSize).toFloat()
                    if (c < maxCol) {
                        sum += sampleRowReflected(input, ro, c + radius + 1)
                        sum -= sampleRowReflected(input, ro, c - radius)
                    }
                }
            }
            for (c in 0 until cols) {
                var sum = 0.0
                for (k in -radius..radius) {
                    sum += sampleColReflected(temp, c, k)
                }
                for (r in 0 until rows) {
                    dst[r * cols + c] = (sum / winSize).toFloat()
                    if (r < maxRow) {
                        sum += sampleColReflected(temp, c, r + radius + 1)
                        sum -= sampleColReflected(temp, c, r - radius)
                    }
                }
            }
        }
        return dst
    }

    fun formatCellCoords(grid: ScalarGrid, row: Int, col: Int): Pair<Double, Double> {
        val fy = row.toDouble() / (grid.rows - 1).coerceAtLeast(1)
        val fx = col.toDouble() / (grid.cols - 1).coerceAtLeast(1)
        val lat = grid.bounds.maxLat - fy * (grid.bounds.maxLat - grid.bounds.minLat)
        val lon = grid.bounds.minLon + fx * (grid.bounds.maxLon - grid.bounds.minLon)
        return lat to lon
    }

    fun approxAreaWidthMeters(bounds: GeoBounds): Double {
        val metersPerDegLon = (111320.0 * cos(Math.toRadians(bounds.centerLat))).coerceAtLeast(1000.0)
        return abs(bounds.maxLon - bounds.minLon) * metersPerDegLon
    }
}
