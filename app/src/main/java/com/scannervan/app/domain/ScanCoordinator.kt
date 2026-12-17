package com.scannervan.app.domain

import android.content.Context
import com.scannervan.app.bluetooth.BluetoothScanner
import com.scannervan.app.data.SettingsRepository
import com.scannervan.app.service.ScanService
import com.scannervan.app.wifi.WifiScanner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Hilt-managed wrapper around [ScanEngine]. All scanning state lives in the engine. */
@Singleton
class ScanCoordinator @Inject constructor(
    ble: BluetoothScanner,
    wifi: WifiScanner,
    private val settings: SettingsRepository,
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val engine = ScanEngine(ble, wifi, scope, configProvider = { settings.current.scanConfig() })

    val state: StateFlow<ScannerState> = engine.state
    val signals: StateFlow<Map<String, TrackedSignal>> = engine.signals
    val observations: SharedFlow<Observation> = engine.observations

    /** True once the user pressed Stop, so automatic start-up does not undo their choice. */
    @Volatile var userStopped: Boolean = false
        private set

    val isPausedByLifecycle: Boolean get() = engine.isPausedByLifecycle

    fun setRequestingPermissions(requesting: Boolean) = engine.setRequestingPermissions(requesting)

    fun start(): Boolean {
        userStopped = false
        val ok = engine.start()
        if (ok && settings.current.keepScanningInBackground) ScanService.start(context)
        return ok
    }

    fun pause(byLifecycle: Boolean = false) {
        engine.pause(byLifecycle)
        if (!byLifecycle) ScanService.stop(context)
    }

    fun resume(): Boolean {
        val ok = engine.resume()
        if (ok && settings.current.keepScanningInBackground) ScanService.start(context)
        return ok
    }

    fun stop(userInitiated: Boolean = true) {
        if (userInitiated) userStopped = true
        engine.stop()
        ScanService.stop(context)
    }

    fun clear() = engine.clear()

    /** Applies the "keep scanning in background" setting to a scan that is already running. */
    fun applyBackgroundSetting() {
        val scanning = engine.state.value.phase == ScanPhase.Scanning
        if (settings.current.keepScanningInBackground && scanning) ScanService.start(context)
        else if (!settings.current.keepScanningInBackground) ScanService.stop(context)
    }
}
