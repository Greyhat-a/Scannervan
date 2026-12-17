package com.scannervan.app.domain

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Single source of truth for scanner state. A radio is only reported as Scanning while its
 * collector coroutine is actually running. Contains no Android types so it is unit-testable.
 */
class ScanEngine(
    private val ble: BleSource,
    private val wifi: WifiSource,
    private val scope: CoroutineScope,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val configProvider: () -> ScanConfig = { ScanConfig() },
) {
    private val _state = MutableStateFlow(ScannerState())
    val state: StateFlow<ScannerState> = _state.asStateFlow()

    private val _signals = MutableStateFlow<Map<String, TrackedSignal>>(emptyMap())
    val signals: StateFlow<Map<String, TrackedSignal>> = _signals.asStateFlow()

    private val _observations = MutableSharedFlow<Observation>(
        extraBufferCapacity = 1024,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** Every genuinely new observation, for Find, Sweep and logging. */
    val observations: SharedFlow<Observation> = _observations.asSharedFlow()

    private class Pending(val o: Observation, val receivedMs: Long)

    private val lock = Any()
    private val pending = ArrayList<Pending>()
    private val wifiTimestamps = HashMap<String, Long>()

    private var bleJob: Job? = null
    private var wifiJob: Job? = null
    private var tickJob: Job? = null
    private var config: ScanConfig = configProvider()
    private var lastBleLaunchMs = 0L
    private var lastWifiLaunchMs = 0L
    private var pausedByLifecycle = false

    /** Whether a pause came from the app leaving the foreground (so it can resume automatically). */
    val isPausedByLifecycle: Boolean get() = pausedByLifecycle

    fun setRequestingPermissions(requesting: Boolean) {
        _state.update {
            when {
                requesting && it.phase != ScanPhase.Scanning -> it.copy(phase = ScanPhase.RequestingPermissions)
                !requesting && it.phase == ScanPhase.RequestingPermissions -> it.copy(phase = ScanPhase.Idle)
                else -> it
            }
        }
    }

    /** Returns true if at least one radio started scanning. */
    fun start(): Boolean {
        if (_state.value.phase == ScanPhase.Scanning) return true
        cancelJobs()
        pausedByLifecycle = false
        config = configProvider()
        val bleAvail = ble.availability()
        val wifiAvail = wifi.availability()
        val anyRunnable = bleAvail == RadioStatus.Idle || wifiAvail == RadioStatus.Idle
        _state.update {
            ScannerState(
                phase = if (anyRunnable) ScanPhase.Scanning else ScanPhase.Unavailable,
                bluetooth = bleAvail,
                wifi = wifiAvail,
                lastScanMs = it.lastScanMs,
                message = if (anyRunnable) null else "No radio can scan right now. See the status of each radio.",
            )
        }
        if (!anyRunnable) return false
        if (bleAvail == RadioStatus.Idle) launchBle()
        if (wifiAvail == RadioStatus.Idle) launchWifi()
        tickJob = scope.launch {
            var ticks = 0
            while (isActive) {
                delay(config.flushMs)
                flush()
                ticks++
                if (ticks % config.recheckEveryTicks == 0) maintain()
            }
        }
        return true
    }

    fun pause(byLifecycle: Boolean = false) {
        if (_state.value.phase != ScanPhase.Scanning) return
        cancelJobs()
        flush()
        pausedByLifecycle = byLifecycle
        _state.update {
            it.copy(
                phase = ScanPhase.Paused,
                bluetooth = RadioStatus.Idle,
                wifi = RadioStatus.Idle,
                message = if (byLifecycle) "Paused while the app is in the background." else "Paused.",
            )
        }
    }

    fun resume(): Boolean {
        if (_state.value.phase != ScanPhase.Paused) return false
        return start()
    }

    fun stop() {
        cancelJobs()
        flush()
        pausedByLifecycle = false
        _state.update {
            it.copy(phase = ScanPhase.Idle, bluetooth = RadioStatus.Idle, wifi = RadioStatus.Idle, message = null)
        }
    }

    fun clear() {
        synchronized(lock) {
            pending.clear()
            wifiTimestamps.clear()
        }
        _signals.value = emptyMap()
        _state.update { it.copy(lastScanMs = null) }
    }

    private fun cancelJobs() {
        bleJob?.cancel(); wifiJob?.cancel(); tickJob?.cancel()
        bleJob = null; wifiJob = null; tickJob = null
    }

    private fun launchBle() {
        lastBleLaunchMs = clock()
        bleJob = scope.launch {
            setBle(RadioStatus.Scanning)
            try {
                ble.events(config.bleMode).collect { e ->
                    when (e) {
                        is BleEvent.Result -> ingest(e.observation)
                        is BleEvent.Failed -> {
                            setBle(RadioStatus.Error)
                            _state.update { it.copy(message = "Bluetooth scan failed (code ${e.errorCode}). Retrying.") }
                            throw ScanFailure()
                        }
                    }
                }
                // Flow completed without cancellation: the scanner is no longer running.
                setBle(RadioStatus.Error)
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                setBle(RadioStatus.Error)
            }
        }
    }

    private fun launchWifi() {
        lastWifiLaunchMs = clock()
        wifiJob = scope.launch {
            setWifi(RadioStatus.Scanning)
            try {
                wifi.events(config.wifiIntervalMs).collect { e ->
                    when (e) {
                        is WifiEvent.Results -> {
                            e.observations.forEach { ingest(it) }
                            setWifi(RadioStatus.Scanning)
                        }
                        WifiEvent.Throttled -> setWifi(RadioStatus.Throttled)
                    }
                }
                setWifi(RadioStatus.Error)
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                setWifi(RadioStatus.Error)
            }
        }
    }

    private class ScanFailure : RuntimeException()

    private fun setBle(s: RadioStatus) = _state.update { it.copy(bluetooth = s) }
    private fun setWifi(s: RadioStatus) = _state.update { it.copy(wifi = s) }

    private fun ingest(o: Observation) {
        val now = clock()
        var fresh = true
        synchronized(lock) {
            if (o.kind == SignalKind.WIFI) {
                val prev = wifiTimestamps.put(o.key, o.timestampMs)
                fresh = prev != o.timestampMs
            }
            pending.add(Pending(o, now))
        }
        if (fresh) _observations.tryEmit(o)
    }

    /**
     * Reports radios that went away (Bluetooth switched off, permission revoked) and restarts
     * a radio that has become available again or failed, with a back-off.
     */
    private fun maintain() {
        if (_state.value.phase != ScanPhase.Scanning) return
        val now = clock()
        val bleAvail = ble.availability()
        val wifiAvail = wifi.availability()

        val bleActive = bleJob?.isActive == true
        val wifiActive = wifiJob?.isActive == true

        if (bleActive && bleAvail != RadioStatus.Idle) {
            bleJob?.cancel(); bleJob = null; setBle(bleAvail)
        } else if (!bleActive && bleAvail != RadioStatus.Idle) {
            if (_state.value.bluetooth != bleAvail) setBle(bleAvail)
        } else if (!bleActive && bleAvail == RadioStatus.Idle && now - lastBleLaunchMs >= config.retryBackoffMs) {
            launchBle()
        }

        if (wifiActive && wifiAvail != RadioStatus.Idle) {
            wifiJob?.cancel(); wifiJob = null; setWifi(wifiAvail)
        } else if (!wifiActive && wifiAvail != RadioStatus.Idle) {
            if (_state.value.wifi != wifiAvail) setWifi(wifiAvail)
        } else if (!wifiActive && wifiAvail == RadioStatus.Idle && now - lastWifiLaunchMs >= config.retryBackoffMs) {
            launchWifi()
        }

        val anyActive = bleJob?.isActive == true || wifiJob?.isActive == true
        val anyRecoverable = bleAvail == RadioStatus.Idle || wifiAvail == RadioStatus.Idle
        if (!anyActive && !anyRecoverable) {
            tickJob?.cancel(); tickJob = null
            _state.update {
                it.copy(phase = ScanPhase.Unavailable, message = "Scanning stopped: no radio is available any more.")
            }
        }
    }

    internal fun flush() {
        val batch = synchronized(lock) { pending.toList().also { pending.clear() } }
        val now = clock()
        val cfg = config
        _signals.update { old ->
            val m = LinkedHashMap(old)
            for (p in batch) {
                val o = p.o
                val t = m[o.key]
                if (t == null) {
                    m[o.key] = TrackedSignal(o, listOf(o.rssi), o.timestampMs, o.timestampMs, p.receivedMs, 1)
                } else {
                    val isNewReading = o.kind == SignalKind.BLE || o.timestampMs != t.latest.timestampMs
                    m[o.key] = if (isNewReading) {
                        t.copy(
                            latest = o,
                            rssiHistory = (t.rssiHistory + o.rssi).takeLast(cfg.historySize),
                            lastSeenMs = maxOf(t.lastSeenMs, o.timestampMs),
                            lastReceivedMs = p.receivedMs,
                            count = t.count + 1,
                        )
                    } else {
                        t.copy(lastReceivedMs = p.receivedMs)
                    }
                }
            }
            val iter = m.entries.iterator()
            while (iter.hasNext()) {
                val e = iter.next().value
                val limit = if (e.latest.kind == SignalKind.BLE) cfg.bleExpiryMs else cfg.wifiExpiryMs
                if (now - e.lastReceivedMs > limit) iter.remove()
            }
            m
        }
        if (batch.isNotEmpty()) _state.update { it.copy(lastScanMs = now) }
    }
}
