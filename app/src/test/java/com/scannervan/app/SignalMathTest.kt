package com.scannervan.app

import com.scannervan.app.signal.Confidence
import com.scannervan.app.signal.CalibrationModel
import com.scannervan.app.signal.DistanceBand
import com.scannervan.app.signal.DistanceEstimator
import com.scannervan.app.signal.RssiProcessor
import com.scannervan.app.signal.SmoothingConfig
import com.scannervan.app.signal.Stability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalMathTest {
    @Test fun movingAverageUsesLastWindow() {
        assertEquals(-70.0, RssiProcessor.movingAverage(listOf(-90, -70, -70, -70), 3)!!, 1e-9)
        assertNull(RssiProcessor.movingAverage(emptyList(), 3))
    }

    @Test fun outlierIsRejected() {
        val data = listOf(-70, -71, -69, -70, -72, -30, -70)
        val cleaned = RssiProcessor.rejectOutliers(data)
        assertTrue(-30 !in cleaned)
        assertEquals(6, cleaned.size)
    }

    @Test fun fewReadingsAreNeverTrimmed() {
        val data = listOf(-70, -30, -90)
        assertEquals(data, RssiProcessor.rejectOutliers(data))
    }

    @Test fun stdDevOfConstantIsZero() {
        assertEquals(0.0, RssiProcessor.stdDev(listOf(-60.0, -60.0, -60.0)), 1e-9)
    }

    @Test fun stabilityBuckets() {
        assertEquals(Stability.Stable, Stability.fromStdDev(1.0))
        assertEquals(Stability.Moderate, Stability.fromStdDev(4.0))
        assertEquals(Stability.Unstable, Stability.fromStdDev(8.0))
    }

    @Test fun distanceAtReferenceRssiIsOneMeter() {
        val est = DistanceEstimator(CalibrationModel(-59.0, 2.0, true))
        assertEquals(1.0, est.metersFor(-59.0), 1e-9)
    }

    @Test fun distanceIncreasesAsSignalWeakens() {
        val est = DistanceEstimator(CalibrationModel(-59.0, 2.0, true))
        assertTrue(est.metersFor(-80.0) > est.metersFor(-70.0))
        assertEquals(10.0, est.metersFor(-79.0), 1e-9)
    }

    @Test fun noReadingsMeansNoEstimate() {
        assertNull(DistanceEstimator(CalibrationModel.BLE_DEFAULT).estimate(emptyList()))
    }

    @Test fun stableCalibratedReadingsGiveHighConfidence() {
        val est = DistanceEstimator(CalibrationModel(-59.0, 2.0, true), SmoothingConfig(8, true))
        val e = est.estimate(List(12) { -65 })
        assertNotNull(e)
        assertEquals(Confidence.High, e!!.confidence)
        assertTrue(e.lowMeters <= e.meters && e.meters <= e.highMeters)
    }

    @Test fun uncalibratedNeverClaimsHighConfidence() {
        val est = DistanceEstimator(CalibrationModel(-59.0, 2.0, false))
        assertEquals(Confidence.Medium, est.estimate(List(12) { -65 })!!.confidence)
    }

    @Test fun unstableReadingsGiveLowConfidence() {
        val est = DistanceEstimator(CalibrationModel(-59.0, 2.0, true), SmoothingConfig(8, false))
        val e = est.estimate(listOf(-50, -90, -55, -88, -52, -91, -50, -89))
        assertEquals(Confidence.Low, e!!.confidence)
    }

    @Test fun veryWeakSignalIsLowConfidence() {
        val est = DistanceEstimator(CalibrationModel(-59.0, 2.0, true))
        assertEquals(Confidence.Low, est.estimate(List(12) { -97 })!!.confidence)
    }

    @Test fun singlePointCalibrationRoundTrips() {
        val n = 2.4
        val smoothed = -71.0
        val at1m = DistanceEstimator.calibrateRssiAt1m(smoothed, 3.0, n)
        val est = DistanceEstimator(CalibrationModel(at1m, n, true))
        assertEquals(3.0, est.metersFor(smoothed), 1e-6)
    }

    @Test fun twoPointExponent() {
        // rssi drops 20 dB between 1 m and 10 m, so n = 2.0
        assertEquals(2.0, DistanceEstimator.solveExponent(-59.0, 1.0, -79.0, 10.0)!!, 1e-9)
        assertNull(DistanceEstimator.solveExponent(-59.0, 2.0, -70.0, 2.0))
        assertNull(DistanceEstimator.solveExponent(-59.0, 1.0, -59.0, 10.0))
    }

    @Test fun bands() {
        assertEquals(DistanceBand.Immediate, DistanceBand.of(0.5))
        assertEquals(DistanceBand.Near, DistanceBand.of(2.0))
        assertEquals(DistanceBand.Room, DistanceBand.of(5.0))
        assertEquals(DistanceBand.Far, DistanceBand.of(20.0))
        assertEquals(DistanceBand.Distant, DistanceBand.of(80.0))
    }
}
