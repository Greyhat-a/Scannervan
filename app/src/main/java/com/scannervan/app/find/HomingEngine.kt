package com.scannervan.app.find

import kotlin.math.atan2
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A reading taken at one deliberate position. [headingDeg] is the compass heading the tablet was
 * pointing when the mark was made (the direction the user walked). [motionSinceLast] is null when
 * the device has no motion sensor, otherwise accumulated movement since the previous mark.
 */
data class PositionMark(
    val timestampMs: Long,
    val headingDeg: Double?,
    val meanRssi: Double?,
    val stdDevDb: Double,
    val samples: Int,
    val motionSinceLast: Double?,
) {
    fun isUsable(cfg: HomingConfig): Boolean =
        meanRssi != null && samples >= cfg.minSamples && stdDevDb <= cfg.maxStdDb
}

data class HomingConfig(
    val minSamples: Int = 6,
    val maxStdDb: Double = 6.0,
    val minDeltaDb: Double = 3.0,
    val noiseMultiplier: Double = 2.0,
    val minComparisons: Int = 3,
    val minConsistency: Double = 0.6,
    val minMotion: Double = 1.5,
)

sealed interface HomingVerdict {
    data class NeedMoreMarks(val have: Int) : HomingVerdict
    data class Inconclusive(val reason: String, val usableComparisons: Int) : HomingVerdict
    data class Promising(val bearingDeg: Double, val comparisons: Int, val consistency: Double) : HomingVerdict
}

/**
 * Movement-assisted hint. It never infers direction from one reading: it compares readings
 * taken at successive positions and only reports a direction when several clear, consistent
 * comparisons agree. Otherwise it says the result is inconclusive.
 */
object HomingEngine {
    fun evaluate(marks: List<PositionMark>, cfg: HomingConfig = HomingConfig()): HomingVerdict {
        if (marks.size < 2) return HomingVerdict.NeedMoreMarks(marks.size)

        var sumSin = 0.0
        var sumCos = 0.0
        var sumWeight = 0.0
        var used = 0
        var skippedUnstable = 0
        var skippedNoMovement = 0

        for (i in 1 until marks.size) {
            val a = marks[i - 1]
            val b = marks[i]
            if (!a.isUsable(cfg) || !b.isUsable(cfg) || b.headingDeg == null) {
                skippedUnstable++
                continue
            }
            val motion = b.motionSinceLast
            if (motion != null && motion < cfg.minMotion) {
                skippedNoMovement++
                continue
            }
            val delta = b.meanRssi!! - a.meanRssi!!
            val noise = sqrt(
                (a.stdDevDb * a.stdDevDb) / a.samples + (b.stdDevDb * b.stdDevDb) / b.samples,
            )
            if (abs(delta) < maxOf(cfg.minDeltaDb, cfg.noiseMultiplier * noise)) continue

            // Stronger after walking along the heading: the heading helps. Weaker: the opposite helps.
            val improvementHeading = if (delta > 0) b.headingDeg else b.headingDeg + 180.0
            val rad = Math.toRadians(improvementHeading)
            val w = abs(delta)
            sumSin += w * sin(rad)
            sumCos += w * cos(rad)
            sumWeight += w
            used++
        }

        if (used < cfg.minComparisons) {
            val extra = buildString {
                if (skippedUnstable > 0) append(" $skippedUnstable comparison(s) skipped: readings too few or too unstable.")
                if (skippedNoMovement > 0) append(" $skippedNoMovement skipped: no deliberate movement detected.")
            }
            return HomingVerdict.Inconclusive(
                "Only $used clear comparison(s); at least ${cfg.minComparisons} are needed.$extra",
                used,
            )
        }
        val resultant = sqrt(sumSin * sumSin + sumCos * sumCos) / sumWeight
        if (resultant < cfg.minConsistency) {
            return HomingVerdict.Inconclusive(
                "Readings point in different directions, so no direction can be suggested.",
                used,
            )
        }
        var bearing = Math.toDegrees(atan2(sumSin, sumCos))
        if (bearing < 0) bearing += 360.0
        return HomingVerdict.Promising(bearing, used, resultant)
    }

    fun compassPoint(deg: Double): String {
        val points = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val idx = (((deg % 360.0) + 360.0) % 360.0 / 45.0 + 0.5).toInt() % 8
        return points[idx]
    }
}
