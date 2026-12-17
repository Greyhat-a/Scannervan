package com.scannervan.app.signal

import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/** Log-distance path-loss parameters. */
data class CalibrationModel(
    val rssiAt1m: Double,
    val pathLossExponent: Double,
    val userCalibrated: Boolean,
) {
    companion object {
        val BLE_DEFAULT = CalibrationModel(-59.0, 2.4, false)
        val WIFI_DEFAULT = CalibrationModel(-40.0, 3.0, false)
    }
}

enum class DistanceBand(val label: String, val upperMeters: Double) {
    Immediate("Immediate", 1.0),
    Near("Near", 3.0),
    Room("Same room", 10.0),
    Far("Far", 30.0),
    Distant("Distant", Double.POSITIVE_INFINITY),
    ;

    val rangeText: String
        get() = when (this) {
            Immediate -> "under 1 m"
            Near -> "1 to 3 m"
            Room -> "3 to 10 m"
            Far -> "10 to 30 m"
            Distant -> "over 30 m"
        }

    companion object {
        fun of(meters: Double): DistanceBand = entries.first { meters < it.upperMeters }
    }
}

enum class Confidence(val label: String) { Low("Low"), Medium("Medium"), High("High") }

/** An estimate derived from signal strength. It is never a measured distance. */
data class DistanceEstimate(
    val meters: Double,
    val lowMeters: Double,
    val highMeters: Double,
    val band: DistanceBand,
    val confidence: Confidence,
    val stability: Stability,
    val smoothedRssi: Double,
    val stdDevDb: Double,
    val samples: Int,
    val userCalibrated: Boolean,
)

class DistanceEstimator(
    private val model: CalibrationModel,
    private val smoothing: SmoothingConfig = SmoothingConfig(),
) {
    fun metersFor(rssi: Double): Double {
        val exp = (model.rssiAt1m - rssi) / (10.0 * model.pathLossExponent)
        return 10.0.pow(exp).coerceIn(MIN_METERS, MAX_METERS)
    }

    fun estimate(history: List<Int>): DistanceEstimate? {
        val rssi = RssiProcessor.smoothed(history, smoothing) ?: return null
        val sd = RssiProcessor.stdDevOf(history, smoothing)
        val stability = Stability.fromStdDev(sd)
        val uncertaintyDb = sqrt(sd * sd + MODEL_UNCERTAINTY_DB * MODEL_UNCERTAINTY_DB)
        val meters = metersFor(rssi)
        val low = metersFor(rssi + uncertaintyDb)
        val high = metersFor(rssi - uncertaintyDb)
        val samples = history.size

        var confidence = when {
            samples < 3 -> Confidence.Low
            stability == Stability.Unstable -> Confidence.Low
            rssi < NOISE_FLOOR_DBM -> Confidence.Low
            stability == Stability.Stable && samples >= 8 -> Confidence.High
            else -> Confidence.Medium
        }
        // Without a calibration against a known transmitter the model is only a rough guide.
        if (!model.userCalibrated && confidence == Confidence.High) confidence = Confidence.Medium

        return DistanceEstimate(
            meters = meters,
            lowMeters = minOf(low, meters),
            highMeters = maxOf(high, meters),
            band = DistanceBand.of(meters),
            confidence = confidence,
            stability = stability,
            smoothedRssi = rssi,
            stdDevDb = sd,
            samples = samples,
            userCalibrated = model.userCalibrated,
        )
    }

    companion object {
        const val MIN_METERS = 0.1
        const val MAX_METERS = 200.0
        const val MODEL_UNCERTAINTY_DB = 5.0
        const val NOISE_FLOOR_DBM = -90.0

        /** Single-point calibration: known distance, fixed path-loss exponent. */
        fun calibrateRssiAt1m(smoothedRssi: Double, knownMeters: Double, pathLossExponent: Double): Double =
            smoothedRssi + 10.0 * pathLossExponent * log10(knownMeters)

        /** Two-point calibration solving for the exponent. Returns null if the data is not usable. */
        fun solveExponent(rssi1: Double, meters1: Double, rssi2: Double, meters2: Double): Double? {
            if (meters1 <= 0.0 || meters2 <= 0.0 || meters1 == meters2) return null
            val n = (rssi1 - rssi2) / (10.0 * log10(meters2 / meters1))
            return if (n.isNaN() || n < 1.0 || n > 6.0) null else n
        }

        fun formatMeters(m: Double): String =
            if (m < 10.0) String.format(Locale.US, "%.1f m", m) else String.format(Locale.US, "%.0f m", m)
    }
}
