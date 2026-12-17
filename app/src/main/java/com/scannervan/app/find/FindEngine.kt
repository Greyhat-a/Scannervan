package com.scannervan.app.find

import com.scannervan.app.signal.RssiProcessor
import com.scannervan.app.signal.SmoothingConfig
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class RssiSample(val timestampMs: Long, val rssi: Int)

enum class FindTrend(val label: String) {
    Collecting("Collecting baseline"),
    Stronger("Getting stronger"),
    Weaker("Getting weaker"),
    Steady("Steady"),
    Fluctuating("Fluctuating"),
    Lost("Signal lost"),
}

enum class BaselineRelation(val label: String) {
    Unknown("No baseline yet"),
    Stronger("Stronger than baseline"),
    Weaker("Weaker than baseline"),
    Similar("Similar to baseline"),
}

data class FindAnalysis(
    val sampleCount: Int = 0,
    val currentRssi: Double? = null,
    val baselineRssi: Double? = null,
    val deltaDb: Double? = null,
    val trend: FindTrend = FindTrend.Collecting,
    val vsBaseline: BaselineRelation = BaselineRelation.Unknown,
    val stdDevDb: Double = 0.0,
    val lastSampleMs: Long? = null,
)

data class FindConfig(
    val baselineSamples: Int = 6,
    val lostAfterMs: Long = 6_000L,
    val fluctuationStdDb: Double = 6.0,
    val trendThresholdDb: Double = 2.5,
    val baselineThresholdDb: Double = 3.0,
    val maxSamples: Int = 300,
    val smoothing: SmoothingConfig = SmoothingConfig(),
)

/** Tracks one locked signal. Pure logic: feed it readings, ask for an analysis. */
class FindEngine(private val config: FindConfig = FindConfig()) {
    private val samples = ArrayList<RssiSample>()
    private val baselinePool = ArrayList<Int>()
    private var baseline: Double? = null

    fun add(timestampMs: Long, rssi: Int) {
        samples.add(RssiSample(timestampMs, rssi))
        if (samples.size > config.maxSamples) samples.removeAt(0)
        if (baseline == null) {
            baselinePool.add(rssi)
            if (baselinePool.size >= config.baselineSamples) {
                val cleaned = RssiProcessor.rejectOutliers(baselinePool)
                baseline = RssiProcessor.mean(cleaned.map { it.toDouble() })
            }
        }
    }

    /** Discards the baseline; a new one is built from the next readings. */
    fun resetBaseline() {
        baseline = null
        baselinePool.clear()
    }

    fun samples(): List<RssiSample> = samples.toList()

    fun baselineRssi(): Double? = baseline

    fun analyze(nowMs: Long): FindAnalysis {
        val last = samples.lastOrNull() ?: return FindAnalysis()
        val values = samples.map { it.rssi }
        val current = RssiProcessor.smoothed(values, config.smoothing)
        val base = baseline
        val delta = if (current != null && base != null) current - base else null
        val vs = when {
            delta == null -> BaselineRelation.Unknown
            delta >= config.baselineThresholdDb -> BaselineRelation.Stronger
            delta <= -config.baselineThresholdDb -> BaselineRelation.Weaker
            else -> BaselineRelation.Similar
        }
        val recent8 = values.takeLast(8)
        val sd = RssiProcessor.stdDev(recent8.map { it.toDouble() })

        val trend = when {
            nowMs - last.timestampMs > config.lostAfterMs -> FindTrend.Lost
            values.size < MIN_FOR_TREND -> FindTrend.Collecting
            sd > config.fluctuationStdDb -> FindTrend.Fluctuating
            else -> {
                val n = values.size
                val recent = values.subList(n - 3, n).average()
                val from = maxOf(0, n - 8)
                val earlier = values.subList(from, n - 3).average()
                val d = recent - earlier
                when {
                    d >= config.trendThresholdDb -> FindTrend.Stronger
                    d <= -config.trendThresholdDb -> FindTrend.Weaker
                    else -> FindTrend.Steady
                }
            }
        }
        return FindAnalysis(
            sampleCount = values.size,
            currentRssi = current,
            baselineRssi = base,
            deltaDb = delta,
            trend = trend,
            vsBaseline = vs,
            stdDevDb = sd,
            lastSampleMs = last.timestampMs,
        )
    }

    private companion object {
        const val MIN_FOR_TREND = 6
    }
}

/** Maps signal strength to audio feedback parameters. Stronger means faster and higher. */
object BeepMapper {
    const val MIN_RSSI = -100.0
    const val MAX_RSSI = -40.0
    const val SLOWEST_MS = 1500.0
    const val FASTEST_MS = 90.0

    fun fraction(rssi: Double): Double = ((rssi - MIN_RSSI) / (MAX_RSSI - MIN_RSSI)).coerceIn(0.0, 1.0)

    fun intervalMs(rssi: Double): Long =
        (SLOWEST_MS - fraction(rssi) * (SLOWEST_MS - FASTEST_MS)).roundToLong()

    fun frequencyHz(rssi: Double): Int = (500.0 + fraction(rssi) * 1000.0).roundToInt()

    fun spokenFor(trend: FindTrend): String? = when (trend) {
        FindTrend.Stronger -> "Stronger"
        FindTrend.Weaker -> "Weaker"
        FindTrend.Fluctuating -> "Fluctuating"
        FindTrend.Lost -> "Signal lost"
        else -> null
    }
}
