package com.scannervan.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scannervan.app.data.AppSettings
import com.scannervan.app.data.CalibrationRepository
import com.scannervan.app.data.SessionRepository
import com.scannervan.app.data.SettingsRepository
import com.scannervan.app.data.StorageStats
import com.scannervan.app.database.CalibrationProfileEntity
import com.scannervan.app.domain.ScanCoordinator
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.domain.displayName
import com.scannervan.app.ranging.HardwareInspector
import com.scannervan.app.ranging.HardwareItem
import com.scannervan.app.signal.CalibrationModel
import com.scannervan.app.signal.DistanceEstimator
import com.scannervan.app.signal.RssiProcessor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A currently observed signal that can be used as the reference for a calibration. */
data class CalibrationCandidate(val key: String, val kind: SignalKind, val title: String, val readings: Int, val rssi: Int)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repo: SettingsRepository,
    private val coordinator: ScanCoordinator,
    private val sessions: SessionRepository,
    private val calibration: CalibrationRepository,
    hardware: HardwareInspector,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = repo.state

    val profiles: StateFlow<List<CalibrationProfileEntity>> = calibration.profiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val candidates: StateFlow<List<CalibrationCandidate>> = coordinator.signals
        .map { map ->
            map.values
                .map { t ->
                    CalibrationCandidate(t.latest.key, t.latest.kind, displayName(t.latest), t.rssiHistory.size, t.latest.rssi)
                }
                .sortedByDescending { it.rssi }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val hardwareItems: List<HardwareItem> = hardware.inspect()

    private val _stats = MutableStateFlow(StorageStats(0, 0, 0, 0))
    val stats: StateFlow<StorageStats> = _stats.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        refreshStats()
    }

    fun update(transform: (AppSettings) -> AppSettings) = repo.update(transform)

    fun setBackgroundScanning(enabled: Boolean) {
        repo.update { it.copy(keepScanningInBackground = enabled) }
        coordinator.applyBackgroundSetting()
    }

    fun setRetention(days: Int) {
        repo.update { it.copy(retentionDays = days) }
        if (days > 0) {
            viewModelScope.launch {
                sessions.purgeOlderThanDays(days, System.currentTimeMillis())
                refreshStats()
            }
        }
    }

    fun refreshStats() {
        viewModelScope.launch {
            try {
                _stats.value = sessions.stats()
            } catch (_: Exception) {
                // Leave the previous numbers in place.
            }
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            try {
                sessions.clearAll()
                _messages.emit("All stored sessions, sweeps and notes were deleted.")
            } catch (_: Exception) {
                _messages.emit("Could not clear stored data.")
            }
            refreshStats()
        }
    }

    /**
     * Single-point calibration from a real signal at a distance the user measured. Needs enough
     * readings to smooth out noise, and the signal must still be observed.
     */
    fun calibrateFrom(key: String, knownMeters: Double): Boolean {
        val tracked = coordinator.signals.value[key]
        if (tracked == null) {
            say("That signal is no longer being observed.")
            return false
        }
        if (knownMeters < 0.3 || knownMeters > 30.0) {
            say("Enter a distance between 0.3 and 30 metres.")
            return false
        }
        val s = repo.current
        if (tracked.rssiHistory.size < MIN_READINGS) {
            say("Hold still and wait for at least $MIN_READINGS readings (have ${tracked.rssiHistory.size}).")
            return false
        }
        val smoothed = RssiProcessor.smoothed(tracked.rssiHistory, s.smoothing())
        if (smoothed == null) {
            say("Not enough clean readings yet.")
            return false
        }
        val kind = tracked.latest.kind
        val exponent = if (kind == SignalKind.BLE) s.bleExponent else s.wifiExponent
        val at1m = DistanceEstimator.calibrateRssiAt1m(smoothed, knownMeters, exponent)
        repo.update {
            if (kind == SignalKind.BLE) it.copy(bleRssiAt1m = at1m, bleCalibrated = true)
            else it.copy(wifiRssiAt1m = at1m, wifiCalibrated = true)
        }
        say("Calibrated ${if (kind == SignalKind.BLE) "Bluetooth" else "Wi-Fi"}: ${"%.0f".format(at1m)} dBm at 1 m.")
        return true
    }

    fun setManual(kind: SignalKind, rssiAt1m: Double, exponent: Double) {
        repo.update {
            if (kind == SignalKind.BLE) it.copy(bleRssiAt1m = rssiAt1m, bleExponent = exponent, bleCalibrated = true)
            else it.copy(wifiRssiAt1m = rssiAt1m, wifiExponent = exponent, wifiCalibrated = true)
        }
    }

    fun resetCalibration(kind: SignalKind) {
        val d = if (kind == SignalKind.BLE) CalibrationModel.BLE_DEFAULT else CalibrationModel.WIFI_DEFAULT
        repo.update {
            if (kind == SignalKind.BLE) it.copy(bleRssiAt1m = d.rssiAt1m, bleExponent = d.pathLossExponent, bleCalibrated = false)
            else it.copy(wifiRssiAt1m = d.rssiAt1m, wifiExponent = d.pathLossExponent, wifiCalibrated = false)
        }
        say("Calibration reset to the generic defaults.")
    }

    fun saveProfile(kind: SignalKind, name: String) {
        val s = repo.current
        val m = s.model(kind)
        val label = name.trim().ifEmpty { "Profile ${System.currentTimeMillis() % 10000}" }
        viewModelScope.launch {
            calibration.save(
                CalibrationProfileEntity(
                    name = label,
                    kind = kind.name,
                    rssiAt1m = m.rssiAt1m,
                    pathLossExponent = m.pathLossExponent,
                    knownDistanceM = null,
                    createdAtMs = System.currentTimeMillis(),
                ),
            )
            _messages.emit("Saved \"$label\".")
        }
    }

    fun applyProfile(p: CalibrationProfileEntity) {
        val kind = if (p.kind == SignalKind.BLE.name) SignalKind.BLE else SignalKind.WIFI
        setManual(kind, p.rssiAt1m, p.pathLossExponent)
        say("Applied \"${p.name}\".")
    }

    fun deleteProfile(id: Long) {
        viewModelScope.launch { calibration.delete(id) }
    }

    private fun say(text: String) {
        _messages.tryEmit(text)
    }

    companion object {
        const val MIN_READINGS = 8
    }
}
