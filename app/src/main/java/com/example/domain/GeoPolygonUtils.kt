package com.example.domain

import com.example.data.model.GeoBounds
import com.example.data.model.GeoPoint
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object GeoPolygonUtils {

    private const val EARTH_RADIUS_M = 6371000.0
    private const val METERS_PER_DEG_LAT = 111320.0

    fun computePolygonBounds(points: List<GeoPoint>): GeoBounds? {
        val valid = points.filter { it.lat.isFinite() && it.lon.isFinite() }
        if (valid.isEmpty()) return null
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        for (p in valid) {
            if (p.lat < minLat) minLat = p.lat
            if (p.lat > maxLat) maxLat = p.lat
            if (p.lon < minLon) minLon = p.lon
            if (p.lon > maxLon) maxLon = p.lon
        }
        // Ensure a minimum practical scan box (~120m) so DEM interpolation stays valid
        val centerLat = (minLat + maxLat) / 2.0
        val metersPerDegLon = (METERS_PER_DEG_LAT * cos(Math.toRadians(centerLat))).coerceAtLeast(1000.0)
        val minDLat = 60.0 / METERS_PER_DEG_LAT
        val minDLon = 60.0 / metersPerDegLon
        if (maxLat - minLat < minDLat * 2) {
            minLat = centerLat - minDLat
            maxLat = centerLat + minDLat
        }
        val centerLon = (minLon + maxLon) / 2.0
        if (maxLon - minLon < minDLon * 2) {
            minLon = centerLon - minDLon
            maxLon = centerLon + minDLon
        }
        return GeoBounds(
            minLat = minLat.coerceIn(-84.0, 84.0),
            maxLat = maxLat.coerceIn(-84.0, 84.0),
            minLon = minLon.coerceIn(-180.0, 180.0),
            maxLon = maxLon.coerceIn(-180.0, 180.0)
        )
    }

    fun computeAreaSqMeters(points: List<GeoPoint>): Double {
        val valid = points.filter { it.lat.isFinite() && it.lon.isFinite() }
        if (valid.size < 3) return 0.0
        val refLat = valid.map { it.lat }.average()
        val refLon = valid.map { it.lon }.average()
        val mPerDegLon = METERS_PER_DEG_LAT * cos(Math.toRadians(refLat))
        var sum = 0.0
        for (i in valid.indices) {
            val a = valid[i]
            val b = valid[(i + 1) % valid.size]
            val ax = (a.lon - refLon) * mPerDegLon
            val ay = (a.lat - refLat) * METERS_PER_DEG_LAT
            val bx = (b.lon - refLon) * mPerDegLon
            val by = (b.lat - refLat) * METERS_PER_DEG_LAT
            sum += ax * by - bx * ay
        }
        return (abs(sum) * 0.5).takeIf { it.isFinite() } ?: 0.0
    }

    fun computePerimeterMeters(points: List<GeoPoint>): Double {
        if (points.size < 2) return 0.0
        val count = if (points.size >= 3) points.size else points.size - 1
        var total = 0.0
        for (i in 0 until count) {
            total += haversineMeters(points[i], points[(i + 1) % points.size])
        }
        return total
    }

    fun haversineMeters(a: GeoPoint, b: GeoPoint): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val h = sin(dLat / 2.0) * sin(dLat / 2.0) +
            cos(lat1) * cos(lat2) * sin(dLon / 2.0) * sin(dLon / 2.0)
        return 2.0 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt((1.0 - h).coerceAtLeast(0.0)))
    }

    /**
     * Ray-casting point-in-polygon check in lat/lon space.
     * Returns true when polygon has fewer than 3 points (no mask).
     */
    fun isPointInPolygon(lat: Double, lon: Double, polygon: List<GeoPoint>): Boolean {
        if (polygon.size < 3) return true
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val yi = polygon[i].lat
            val xi = polygon[i].lon
            val yj = polygon[j].lat
            val xj = polygon[j].lon
            val intersects = ((yi > lat) != (yj > lat)) &&
                (lon < (xj - xi) * (lat - yi) / ((yj - yi).takeIf { abs(it) > 1e-12 } ?: 1e-12) + xi)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    fun approxWidthMeters(bounds: GeoBounds): Double {
        val mPerDegLon = (METERS_PER_DEG_LAT * cos(Math.toRadians(bounds.centerLat))).coerceAtLeast(1000.0)
        val w = abs(bounds.maxLon - bounds.minLon) * mPerDegLon
        val h = abs(bounds.maxLat - bounds.minLat) * METERS_PER_DEG_LAT
        return hypot(w, h) / sqrt(2.0)
    }

    fun formatAreaFa(areaSqM: Double): String {
        return if (areaSqM >= 10000.0) {
            String.format(Locale.US, "%.2f هکتار", areaSqM / 10000.0)
        } else {
            String.format(Locale.US, "%d مترمربع", areaSqM.roundToInt())
        }
    }

    fun formatDistanceFa(meters: Double): String {
        return if (meters >= 1000.0) {
            String.format(Locale.US, "%.2f کیلومتر", meters / 1000.0)
        } else {
            String.format(Locale.US, "%d متر", meters.roundToInt())
        }
    }

    fun aspectDegToPersianLabel(azimuthDeg: Float): String {
        val norm = ((azimuthDeg % 360f) + 360f) % 360f
        return when {
            norm < 22.5f || norm >= 337.5f -> "شمال"
            norm < 67.5f -> "شمال‌شرق"
            norm < 112.5f -> "شرق"
            norm < 157.5f -> "جنوب‌شرق"
            norm < 202.5f -> "جنوب"
            norm < 247.5f -> "جنوب‌غرب"
            norm < 292.5f -> "غرب"
            else -> "شمال‌غرب"
        }
    }
}
