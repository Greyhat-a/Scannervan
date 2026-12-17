package com.scannervan.app

import com.scannervan.app.domain.BleEvent
import com.scannervan.app.domain.BleScanMode
import com.scannervan.app.domain.BleSource
import com.scannervan.app.domain.Observation
import com.scannervan.app.domain.RadioStatus
import com.scannervan.app.domain.ScanConfig
import com.scannervan.app.domain.ScanEngine
import com.scannervan.app.domain.ScanPhase
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.domain.WifiEvent
import com.scannervan.app.domain.WifiSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeBle(var status: RadioStatus = RadioStatus.Idle) : BleSource {
    val emissions = MutableSharedFlow<BleEvent>(extraBufferCapacity = 64)
    var failWith: Throwable? = null
    var starts = 0
    override fun availability() = status
    override fun events(mode: BleScanMode): Flow<BleEvent> = flow {
        starts++
        failWith?.let { throw it }
        emissions.collect { emit(it) }
    }
}

private class FakeWifi(var status: RadioStatus = RadioStatus.Idle) : WifiSource {
    val emissions = MutableSharedFlow<WifiEvent>(extraBufferCapacity = 64)
    override fun availability() = status
    override fun events(intervalMs: Long): Flow<WifiEvent> = flow { emissions.collect { emit(it) } }
}

class ScanEngineTest {
    private lateinit var scope: CoroutineScope
    private val fast = ScanConfig(flushMs = 20, recheckEveryTicks = 1, retryBackoffMs = 60)

    @Before fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    @After fun tearDown() {
        scope.cancel()
    }

    private fun engine(ble: BleSource, wifi: WifiSource) = ScanEngine(ble, wifi, scope, configProvider = { fast })

    private fun bleObs(addr: String, rssi: Int, ts: Long = System.currentTimeMillis()) =
        Observation("ble:$addr", SignalKind.BLE, null, addr, rssi, ts)

    private fun waitUntil(timeoutMs: Long = 2_000, cond: () -> Boolean) = runBlocking {
        val end = System.currentTimeMillis() + timeoutMs
        while (!cond() && System.currentTimeMillis() < end) delay(10)
        assertTrue("condition not met in time", cond())
    }

    @Test fun noDevicesIsAGenuineEmptyState() {
        val e = engine(FakeBle(), FakeWifi())
        assertTrue(e.start())
        waitUntil { e.state.value.bluetooth == RadioStatus.Scanning && e.state.value.wifi == RadioStatus.Scanning }
        runBlocking { delay(100) }
        assertTrue(e.signals.value.isEmpty())
        assertEquals(null, e.state.value.lastScanMs)
        assertTrue(e.state.value.running)
        e.stop()
    }

    @Test fun neverReportsScanningWhenStopped() {
        val e = engine(FakeBle(), FakeWifi())
        assertFalse(e.state.value.running)
        e.start()
        e.stop()
        assertFalse(e.state.value.running)
        assertEquals(RadioStatus.Idle, e.state.value.bluetooth)
        assertEquals(RadioStatus.Idle, e.state.value.wifi)
    }

    @Test fun bluetoothDisabledStillScansWifi() {
        val e = engine(FakeBle(RadioStatus.Disabled), FakeWifi())
        assertTrue(e.start())
        assertEquals(RadioStatus.Disabled, e.state.value.bluetooth)
        waitUntil { e.state.value.wifi == RadioStatus.Scanning }
        e.stop()
    }

    @Test fun wifiDisabledStillScansBluetooth() {
        val e = engine(FakeBle(), FakeWifi(RadioStatus.Disabled))
        assertTrue(e.start())
        assertEquals(RadioStatus.Disabled, e.state.value.wifi)
        waitUntil { e.state.value.bluetooth == RadioStatus.Scanning }
        e.stop()
    }

    @Test fun deniedPermissionsMeanNothingStarts() {
        val e = engine(FakeBle(RadioStatus.PermissionDenied), FakeWifi(RadioStatus.PermissionDenied))
        assertFalse(e.start())
        assertEquals(ScanPhase.Unavailable, e.state.value.phase)
        assertFalse(e.state.value.running)
        assertEquals(RadioStatus.PermissionDenied, e.state.value.bluetooth)
    }

    @Test fun unavailableHardwareIsReported() {
        val e = engine(FakeBle(RadioStatus.Unavailable), FakeWifi(RadioStatus.Unavailable))
        assertFalse(e.start())
        assertEquals(RadioStatus.Unavailable, e.state.value.bluetooth)
        assertEquals(RadioStatus.Unavailable, e.state.value.wifi)
    }

    @Test fun observationsReachSignalsAndDeduplicate() {
        val ble = FakeBle()
        val e = engine(ble, FakeWifi())
        e.start()
        waitUntil { e.state.value.bluetooth == RadioStatus.Scanning }
        runBlocking {
            delay(50)
            ble.emissions.emit(BleEvent.Result(bleObs("AA", -70)))
            ble.emissions.emit(BleEvent.Result(bleObs("AA", -72)))
            ble.emissions.emit(BleEvent.Result(bleObs("BB", -50)))
        }
        waitUntil { e.signals.value.size == 2 }
        waitUntil { e.signals.value["ble:AA"]?.count == 2 }
        assertEquals(listOf(-70, -72), e.signals.value["ble:AA"]!!.rssiHistory)
        assertTrue(e.state.value.lastScanMs != null)
        e.stop()
    }

    @Test fun repeatedCachedWifiResultsAreNotDoubleCounted() {
        val wifi = FakeWifi()
        val e = engine(FakeBle(RadioStatus.Unavailable), wifi)
        e.start()
        waitUntil { e.state.value.wifi == RadioStatus.Scanning }
        val o = Observation("wifi:X", SignalKind.WIFI, "Net", "X", -60, 12345, frequencyMhz = 2437)
        runBlocking {
            delay(50)
            repeat(3) { wifi.emissions.emit(WifiEvent.Results(listOf(o))) }
        }
        waitUntil { e.signals.value.containsKey("wifi:X") }
        runBlocking { delay(100) }
        assertEquals(1, e.signals.value["wifi:X"]!!.count)
        e.stop()
    }

    @Test fun throttlingIsReportedHonestly() {
        val wifi = FakeWifi()
        val e = engine(FakeBle(RadioStatus.Unavailable), wifi)
        e.start()
        waitUntil { e.state.value.wifi == RadioStatus.Scanning }
        runBlocking { delay(50); wifi.emissions.emit(WifiEvent.Throttled) }
        waitUntil { e.state.value.wifi == RadioStatus.Throttled }
        e.stop()
    }

    @Test fun interruptedScanIsReportedAndRecovers() {
        val ble = FakeBle()
        ble.failWith = IllegalStateException("adapter off")
        val e = engine(ble, FakeWifi(RadioStatus.Unavailable))
        e.start()
        waitUntil { e.state.value.bluetooth == RadioStatus.Error }
        ble.failWith = null
        waitUntil(3_000) { e.state.value.bluetooth == RadioStatus.Scanning }
        assertTrue(ble.starts >= 2)
        e.stop()
    }

    @Test fun radioSwitchedOffMidScanIsNoticed() {
        val ble = FakeBle()
        val e = engine(ble, FakeWifi(RadioStatus.Unavailable))
        e.start()
        waitUntil { e.state.value.bluetooth == RadioStatus.Scanning }
        ble.status = RadioStatus.Disabled
        waitUntil { e.state.value.bluetooth == RadioStatus.Disabled }
        waitUntil { e.state.value.phase == ScanPhase.Unavailable }
        assertFalse(e.state.value.running)
        e.stop()
    }

    @Test fun pauseKeepsSignalsAndResumeRestarts() {
        val ble = FakeBle()
        val e = engine(ble, FakeWifi(RadioStatus.Unavailable))
        e.start()
        waitUntil { e.state.value.bluetooth == RadioStatus.Scanning }
        runBlocking { delay(50); ble.emissions.emit(BleEvent.Result(bleObs("AA", -70))) }
        waitUntil { e.signals.value.isNotEmpty() }
        e.pause(byLifecycle = true)
        assertEquals(ScanPhase.Paused, e.state.value.phase)
        assertTrue(e.isPausedByLifecycle)
        assertTrue(e.signals.value.isNotEmpty())
        assertTrue(e.resume())
        waitUntil { e.state.value.bluetooth == RadioStatus.Scanning }
        e.stop()
    }

    @Test fun staleSignalsExpire() {
        val ble = FakeBle()
        val cfg = fast.copy(bleExpiryMs = 150)
        val e = ScanEngine(ble, FakeWifi(RadioStatus.Unavailable), scope, configProvider = { cfg })
        e.start()
        waitUntil { e.state.value.bluetooth == RadioStatus.Scanning }
        runBlocking { delay(50); ble.emissions.emit(BleEvent.Result(bleObs("AA", -70))) }
        waitUntil { e.signals.value.isNotEmpty() }
        waitUntil { e.signals.value.isEmpty() }
        e.stop()
    }

    @Test fun clearEmptiesEverything() {
        val ble = FakeBle()
        val e = engine(ble, FakeWifi(RadioStatus.Unavailable))
        e.start()
        waitUntil { e.state.value.bluetooth == RadioStatus.Scanning }
        runBlocking { delay(50); ble.emissions.emit(BleEvent.Result(bleObs("AA", -70))) }
        waitUntil { e.signals.value.isNotEmpty() }
        e.clear()
        assertTrue(e.signals.value.isEmpty())
        assertEquals(null, e.state.value.lastScanMs)
        e.stop()
    }
}
