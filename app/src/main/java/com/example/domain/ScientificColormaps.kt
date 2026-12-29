package com.example.domain

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.example.data.model.ColormapKind

object ScientificColormaps {

    private val terrainStops = listOf(
        Color(0xFF162C46),
        Color(0xFF1D6270),
        Color(0xFF339365),
        Color(0xFFA0BD58),
        Color(0xFFE0AA52),
        Color(0xFFBB6640),
        Color(0xFFF2EAE0)
    )

    private val divergingStops = listOf(
        Color(0xFF0D47A1),
        Color(0xFF00B8F4),
        Color(0xFFD8E6F0),
        Color(0xFFFF9E44),
        Color(0xFFE5223B)
    )

    private val viridisStops = listOf(
        Color(0xFF440154),
        Color(0xFF3B528B),
        Color(0xFF21918C),
        Color(0xFF5EC962),
        Color(0xFFFDE725)
    )

    private val plasmaStops = listOf(
        Color(0xFF0D0887),
        Color(0xFF6A00A8),
        Color(0xFFB12A90),
        Color(0xFFE16462),
        Color(0xFFFCA636),
        Color(0xFFF0F921)
    )

    private val radarThermalStops = listOf(
        Color(0xFF042B5E),
        Color(0xFF00C8FF),
        Color(0xFF2EE6A6),
        Color(0xFFFFD43B),
        Color(0xFFFF7A18),
        Color(0xFFE6193C)
    )

    private val copperSlopeStops = listOf(
        Color(0xFF0A1017),
        Color(0xFF3F2014),
        Color(0xFF964C23),
        Color(0xFFF09641),
        Color(0xFFFFE4B5)
    )

    fun colorFor(tRaw: Float, kind: ColormapKind): Color {
        val stops = when (kind) {
            ColormapKind.TERRAIN -> terrainStops
            ColormapKind.DIVERGING_LRM -> divergingStops
            ColormapKind.VIRIDIS -> viridisStops
            ColormapKind.PLASMA -> plasmaStops
            ColormapKind.RADAR_THERMAL -> radarThermalStops
            ColormapKind.COPPER_SLOPE -> copperSlopeStops
        }
        val t = tRaw.coerceIn(0f, 1f)
        val scaled = t * (stops.size - 1)
        val idx = scaled.toInt().coerceIn(0, stops.size - 2)
        val frac = scaled - idx
        return lerp(stops[idx], stops[idx + 1], frac)
    }

    fun grayscaleShade(value: Float): Color {
        val v = value.coerceIn(0f, 1f)
        val r = (0.06f + v * 0.88f).coerceIn(0f, 1f)
        val g = (0.09f + v * 0.85f).coerceIn(0f, 1f)
        val b = (0.14f + v * 0.80f).coerceIn(0f, 1f)
        return Color(r, g, b)
    }
}
