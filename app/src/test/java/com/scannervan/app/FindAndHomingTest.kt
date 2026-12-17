package com.scannervan.app

import com.scannervan.app.find.BaselineRelation
import com.scannervan.app.find.BeepMapper
import com.scannervan.app.find.FindEngine
import com.scannervan.app.find.FindTrend
import com.scannervan.app.find.HomingEngine
import com.scannervan.app.find.HomingVerdict
import com.scannervan.app.find.PositionMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FindAndHomingTest {
    private fun engineWith(vararg rssi: Int): FindEngine {
        val e = FindEngine()
        rssi.forEachIndexed { i, r -> e.add(1_000L * i, r) }
        return e
    }

    @Test fun noSamplesIsCollecting() {
        val a = FindEngine().analyze(0)
        assertEquals(FindTrend.Collecting, a.trend)
        assertNull(a.currentRssi)
    }

    @Test fun fewSamplesStillCollecting() {
        val a = engineWith(-70, -70, -70).analyze(3_000)
        assertEquals(FindTrend.Collecting, a.trend)
    }

    @Test fun risingSignalIsStronger() {
        val a = engineWith(-80, -78, -76, -74, -72, -70, -68, -66).analyze(8_000)
        assertEquals(FindTrend.Stronger, a.trend)
    }

    @Test fun fallingSignalIsWeaker() {
        val a = engineWith(-60, -62, -64, -66, -68, -70, -72, -74).analyze(8_000)
        assertEquals(FindTrend.Weaker, a.trend)
    }

    @Test fun flatSignalIsSteady() {
        val a = engineWith(-70, -71, -70, -69, -70, -71, -70, -70).analyze(8_000)
        assertEquals(FindTrend.Steady, a.trend)
    }

    @Test fun wildSignalIsFluctuating() {
        val a = engineWith(-50, -90, -52, -88, -55, -85, -50, -90).analyze(8_000)
        assertEquals(FindTrend.Fluctuating, a.trend)
    }

    @Test fun silenceMeansLost() {
        val a = engineWith(-70, -70, -70, -70, -70, -70, -70).analyze(6_000 + 60_000)
        assertEquals(FindTrend.Lost, a.trend)
    }

    @Test fun baselineIsBuiltThenCompared() {
        val e = engineWith(-80, -80, -80, -80, -80, -80)
        assertNotNull(e.baselineRssi())
        for (i in 6 until 16) e.add(1_000L * i, -65)
        val a = e.analyze(16_000)
        assertEquals(BaselineRelation.Stronger, a.vsBaseline)
        assertTrue(a.deltaDb!! > 3.0)
    }

    @Test fun resetBaselineClearsIt() {
        val e = engineWith(-80, -80, -80, -80, -80, -80)
        e.resetBaseline()
        assertNull(e.baselineRssi())
        assertEquals(BaselineRelation.Unknown, e.analyze(6_000).vsBaseline)
    }

    @Test fun beepGetsFasterAsSignalImproves() {
        assertTrue(BeepMapper.intervalMs(-50.0) < BeepMapper.intervalMs(-80.0))
        assertTrue(BeepMapper.frequencyHz(-50.0) > BeepMapper.frequencyHz(-80.0))
        assertEquals(1500L, BeepMapper.intervalMs(-120.0))
        assertEquals(90L, BeepMapper.intervalMs(-20.0))
    }

    @Test fun spokenOnlyForRealChanges() {
        assertNull(BeepMapper.spokenFor(FindTrend.Steady))
        assertNull(BeepMapper.spokenFor(FindTrend.Collecting))
        assertEquals("Signal lost", BeepMapper.spokenFor(FindTrend.Lost))
    }

    private fun mark(t: Long, heading: Double?, rssi: Double, sd: Double = 1.5, n: Int = 8, motion: Double? = 5.0) =
        PositionMark(t, heading, rssi, sd, n, motion)

    @Test fun oneMarkIsNotEnough() {
        assertTrue(HomingEngine.evaluate(listOf(mark(0, 0.0, -80.0))) is HomingVerdict.NeedMoreMarks)
    }

    @Test fun consistentImprovementGivesDirection() {
        val marks = listOf(
            mark(0, 90.0, -85.0), mark(1, 90.0, -78.0), mark(2, 95.0, -71.0), mark(3, 85.0, -64.0),
        )
        val v = HomingEngine.evaluate(marks)
        assertTrue(v is HomingVerdict.Promising)
        val p = v as HomingVerdict.Promising
        assertTrue(p.bearingDeg in 80.0..100.0)
        assertEquals("E", HomingEngine.compassPoint(p.bearingDeg))
    }

    @Test fun contradictoryMovesAreInconclusive() {
        val marks = listOf(
            mark(0, 0.0, -80.0), mark(1, 0.0, -70.0), mark(2, 180.0, -80.0), mark(3, 180.0, -70.0),
            mark(4, 90.0, -80.0), mark(5, 90.0, -70.0), mark(6, 270.0, -80.0),
        )
        assertTrue(HomingEngine.evaluate(marks) is HomingVerdict.Inconclusive)
    }

    @Test fun unstableReadingsAreNotUsed() {
        val marks = listOf(
            mark(0, 90.0, -85.0, sd = 9.0), mark(1, 90.0, -78.0, sd = 9.0),
            mark(2, 90.0, -71.0, sd = 9.0), mark(3, 90.0, -64.0, sd = 9.0),
        )
        assertTrue(HomingEngine.evaluate(marks) is HomingVerdict.Inconclusive)
    }

    @Test fun noMovementMeansNoComparison() {
        val marks = listOf(
            mark(0, 90.0, -85.0), mark(1, 90.0, -78.0, motion = 0.1),
            mark(2, 90.0, -71.0, motion = 0.1), mark(3, 90.0, -64.0, motion = 0.1),
        )
        assertTrue(HomingEngine.evaluate(marks) is HomingVerdict.Inconclusive)
    }

    @Test fun smallChangesAreInconclusive() {
        val marks = listOf(
            mark(0, 90.0, -70.0), mark(1, 90.0, -70.5), mark(2, 90.0, -69.8), mark(3, 90.0, -70.2),
        )
        assertTrue(HomingEngine.evaluate(marks) is HomingVerdict.Inconclusive)
    }

    @Test fun weakerWhenWalkingMeansOppositeDirection() {
        val marks = listOf(
            mark(0, 0.0, -60.0), mark(1, 0.0, -68.0), mark(2, 0.0, -76.0), mark(3, 0.0, -84.0),
        )
        val v = HomingEngine.evaluate(marks) as HomingVerdict.Promising
        assertEquals("S", HomingEngine.compassPoint(v.bearingDeg))
    }
}
