package com.scannervan.app

import com.scannervan.app.domain.CompanyIds
import com.scannervan.app.domain.Identifier
import com.scannervan.app.domain.Observation
import com.scannervan.app.domain.SignalClass
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.domain.classify
import com.scannervan.app.domain.looksLikeResolvablePrivate
import com.scannervan.app.domain.stableUnit
import com.scannervan.app.radar.RadarLayout
import com.scannervan.app.sweep.BaselineMatch
import com.scannervan.app.sweep.CompareSignal
import com.scannervan.app.sweep.ReportBuilder
import com.scannervan.app.sweep.ReportInput
import com.scannervan.app.sweep.ReportRecord
import com.scannervan.app.sweep.SweepComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarSweepClassifyTest {
    @Test fun stableUnitIsStableAndInRange() {
        val a = stableUnit("ble:AA:BB:CC:DD:EE:FF")
        assertEquals(a, stableUnit("ble:AA:BB:CC:DD:EE:FF"), 0.0)
        assertTrue(a >= 0.0 && a < 1.0)
        assertNotEquals(a, stableUnit("ble:AA:BB:CC:DD:EE:00"), 0.0)
    }

    @Test fun radiusGrowsWithDistance() {
        assertTrue(RadarLayout.radiusFraction(1.0) < RadarLayout.radiusFraction(5.0))
        assertTrue(RadarLayout.radiusFraction(5.0) < RadarLayout.radiusFraction(30.0))
        assertEquals(1.0, RadarLayout.radiusFraction(500.0), 0.0)
        assertEquals(0.0, RadarLayout.radiusFraction(0.0), 0.0)
    }

    @Test fun placementIsRepeatable() {
        val items = listOf("a" to 2.0, "b" to 8.0)
        assertEquals(RadarLayout.place(items, 200f), RadarLayout.place(items, 200f))
    }

    @Test fun hitTestFindsNearestWithinRadius() {
        val markers = RadarLayout.place(listOf("a" to 2.0, "b" to 20.0), 300f)
        val a = markers[0]
        assertEquals("a", RadarLayout.hitTest(markers, a.x + 3f, a.y - 3f, 20f))
        assertNull(RadarLayout.hitTest(markers, 9999f, 9999f, 20f))
    }

    @Test fun comparatorWithoutBaselineJustObserves() {
        val cur = listOf(CompareSignal("k1", "WIFI", "Net", 1000))
        val r = SweepComparator.compare(cur, null, 2000, 60_000)
        assertEquals(1, r.size)
        assertEquals(BaselineMatch.NoBaseline, r[0].match)
        assertTrue(r[0].active)
    }

    @Test fun comparatorFindsNewAndMissing() {
        val base = listOf(CompareSignal("old", "WIFI", "Old", 0), CompareSignal("same", "WIFI", "Same", 0))
        val cur = listOf(CompareSignal("same", "WIFI", "Same", 5000), CompareSignal("new", "BLE", null, 5000))
        val r = SweepComparator.compare(cur, base, 5000, 60_000).associateBy { it.key }
        assertEquals(BaselineMatch.Matched, r["same"]!!.match)
        assertEquals(BaselineMatch.NewSinceBaseline, r["new"]!!.match)
        assertEquals(BaselineMatch.MissingFromCurrent, r["old"]!!.match)
        assertFalse(r["old"]!!.active)
    }

    @Test fun quietSignalIsNotActive() {
        val cur = listOf(CompareSignal("k", "BLE", null, 0))
        assertFalse(SweepComparator.compare(cur, null, 120_000, 60_000)[0].active)
    }

    @Test fun reportStatesLimitsAndDoesNotCallAnythingSuspicious() {
        val text = ReportBuilder.build(
            ReportInput(
                "Test", 0, 1000, null,
                listOf(ReportRecord("Net", "WIFI", "…EE:FF", 0, 500, 3, -60, "Room A", true, null, true)),
                emptyList(), "0.2.0",
            ),
        )
        assertTrue(text.contains("not evidence of"))
        assertTrue(text.contains("MARKED FOR INSPECTION"))
        assertFalse(text.lowercase().contains("suspicious device"))
    }

    private fun obs(kind: SignalKind, name: String?, freq: Int? = null) =
        Observation("k", kind, name, "AA:BB:CC:DD:EE:FF", -60, 0, frequencyMhz = freq)

    @Test fun classification() {
        assertEquals(SignalClass.BleNamed, classify(obs(SignalKind.BLE, "Tag")))
        assertEquals(SignalClass.BleAnonymous, classify(obs(SignalKind.BLE, null)))
        assertEquals(SignalClass.Wifi24, classify(obs(SignalKind.WIFI, "n", 2437)))
        assertEquals(SignalClass.Wifi5, classify(obs(SignalKind.WIFI, "n", 5180)))
        assertEquals(SignalClass.Wifi6, classify(obs(SignalKind.WIFI, "n", 6055)))
        assertEquals(SignalClass.WifiOther, classify(obs(SignalKind.WIFI, "n", null)))
    }

    @Test fun privateAddressHeuristic() {
        assertTrue(looksLikeResolvablePrivate("4A:11:22:33:44:55"))
        assertTrue(looksLikeResolvablePrivate("7F:11:22:33:44:55"))
        assertFalse(looksLikeResolvablePrivate("00:11:22:33:44:55"))
        assertFalse(looksLikeResolvablePrivate("C0:11:22:33:44:55"))
        assertFalse(looksLikeResolvablePrivate(null))
    }

    @Test fun companyNames() {
        assertEquals("0x004C (Apple)", CompanyIds.describe(0x004C))
        assertEquals("0x1234", CompanyIds.describe(0x1234))
    }

    @Test fun hashedIdentifiersAreStableSaltedAndShort() {
        val a = Identifier.hashKey("wifi:AA:BB", "salt1")
        assertEquals(a, Identifier.hashKey("wifi:AA:BB", "salt1"))
        assertNotEquals(a, Identifier.hashKey("wifi:AA:BB", "salt2"))
        assertEquals(16, a.length)
        assertFalse(a.contains("AA:BB"))
    }
}
