package com.scannervan.app.radar

import com.scannervan.app.domain.stableUnit
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

data class RadarMarker(val key: String, val x: Float, val y: Float, val fraction: Double)

/**
 * Placement for the radar. Radius comes from the estimated distance. The angle is derived from
 * the signal key and is deliberately NOT a bearing: ordinary BLE and Wi-Fi signals carry no direction.
 */
object RadarLayout {
    val ringMeters: List<Double> = listOf(1.0, 3.0, 10.0, 30.0)
    const val MAX_METERS = 40.0

    fun radiusFraction(meters: Double): Double =
        (ln(1.0 + meters.coerceAtLeast(0.0)) / ln(1.0 + MAX_METERS)).coerceIn(0.0, 1.0)

    fun angleFor(key: String): Double = stableUnit(key) * 2.0 * Math.PI

    /** Marker positions relative to the radar centre, in pixels. */
    fun place(items: List<Pair<String, Double>>, radiusPx: Float): List<RadarMarker> =
        items.map { (key, meters) ->
            val f = radiusFraction(meters)
            val a = angleFor(key)
            RadarMarker(key, (cos(a) * f * radiusPx).toFloat(), (sin(a) * f * radiusPx).toFloat(), f)
        }

    /** Nearest marker within [hitRadiusPx] of the point (relative to centre), or null. */
    fun hitTest(markers: List<RadarMarker>, x: Float, y: Float, hitRadiusPx: Float): String? {
        var best: RadarMarker? = null
        var bestD = Float.MAX_VALUE
        for (m in markers) {
            val dx = m.x - x
            val dy = m.y - y
            val d = sqrt(dx * dx + dy * dy)
            if (d <= hitRadiusPx && d < bestD) {
                best = m
                bestD = d
            }
        }
        return best?.key
    }
}
