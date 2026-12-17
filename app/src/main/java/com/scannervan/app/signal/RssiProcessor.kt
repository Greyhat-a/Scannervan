package com.scannervan.app.signal

import kotlin.math.abs
import kotlin.math.sqrt

data class SmoothingConfig(
    val window: Int = 8,
    val rejectOutliers: Boolean = true,
)

enum class Stability(val label: String) {
    Stable("Stable"),
    Moderate("Moderate"),
    Unstable("Unstable"),
    ;

    companion object {
        fun fromStdDev(sd: Double): Stability = when {
            sd <= 2.5 -> Stable
            sd <= 5.0 -> Moderate
            else -> Unstable
        }
    }
}

object RssiProcessor {
    fun mean(v: List<Double>): Double = if (v.isEmpty()) 0.0 else v.sum() / v.size

    /** Population standard deviation; 0 for fewer than two values. */
    fun stdDev(v: List<Double>): Double {
        if (v.size < 2) return 0.0
        val m = mean(v)
        var s = 0.0
        for (x in v) s += (x - m) * (x - m)
        return sqrt(s / v.size)
    }

    fun median(v: List<Double>): Double {
        if (v.isEmpty()) return 0.0
        val s = v.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2.0
    }

    /**
     * Drops readings far from the median (median absolute deviation based, with a floor so that
     * very quiet data is not over-trimmed). With fewer than five readings nothing is dropped.
     */
    fun rejectOutliers(values: List<Int>, minSpreadDb: Double = 6.0): List<Int> {
        if (values.size < 5) return values
        val d = values.map { it.toDouble() }
        val m = median(d)
        val mad = median(d.map { abs(it - m) })
        val threshold = maxOf(3.0 * 1.4826 * mad, minSpreadDb)
        val kept = values.filter { abs(it - m) <= threshold }
        return if (kept.isEmpty()) values else kept
    }

    fun movingAverage(values: List<Int>, window: Int): Double? {
        if (values.isEmpty()) return null
        val w = window.coerceAtLeast(1)
        val tail = values.takeLast(w)
        return tail.sum().toDouble() / tail.size
    }

    /** Readings after outlier rejection, drawn from a recent slice of the history. */
    fun cleaned(values: List<Int>, cfg: SmoothingConfig): List<Int> {
        val slice = values.takeLast(maxOf(cfg.window * 2, 5))
        return if (cfg.rejectOutliers) rejectOutliers(slice) else slice
    }

    fun smoothed(values: List<Int>, cfg: SmoothingConfig): Double? {
        if (values.isEmpty()) return null
        return movingAverage(cleaned(values, cfg), cfg.window)
    }

    fun stdDevOf(values: List<Int>, cfg: SmoothingConfig): Double =
        stdDev(cleaned(values, cfg).map { it.toDouble() })
}
