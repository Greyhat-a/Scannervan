package com.scannervan.app.ui.screens

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scannervan.app.data.AppSettings
import com.scannervan.app.data.SettingsRepository
import com.scannervan.app.domain.ScanCoordinator
import com.scannervan.app.domain.ScanPhase
import com.scannervan.app.domain.ScannerState
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.domain.classify
import com.scannervan.app.domain.displayName
import com.scannervan.app.permissions.Permissions
import com.scannervan.app.signal.DistanceEstimator
import com.scannervan.app.ui.SignalUi
import com.scannervan.app.ui.subtitleFor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ScannerViewModel @Inject constructor(
    private val coordinator: ScanCoordinator,
    private val settings: SettingsRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    val scanner: StateFlow<ScannerState> = coordinator.state
    val settingsState: StateFlow<AppSettings> = settings.state

    val signals: StateFlow<List<SignalUi>> = combine(coordinator.signals, settings.state) { map, s ->
        val ble = DistanceEstimator(s.model(SignalKind.BLE), s.smoothing())
        val wifi = DistanceEstimator(s.model(SignalKind.WIFI), s.smoothing())
        map.values
            .filter { if (it.latest.kind == SignalKind.BLE) s.showBle else s.showWifi }
            .map { t ->
                val o = t.latest
                val estimator = if (o.kind == SignalKind.BLE) ble else wifi
                SignalUi(
                    key = o.key,
                    kind = o.kind,
                    title = displayName(o),
                    subtitle = subtitleFor(o),
                    signalClass = classify(o),
                    rssi = o.rssi,
                    estimate = estimator.estimate(t.rssiHistory),
                    tracked = t,
                )
            }
            .sortedByDescending { it.rssi }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val selectedKeyFlow = MutableStateFlow<String?>(null)
    val selectedKey: StateFlow<String?> = selectedKeyFlow.asStateFlow()
    private var lastSelected: SignalUi? = null

    /** The selected signal. If it stops being observed, the last known copy is kept and marked gone. */
    val selected: StateFlow<SignalUi?> = combine(signals, selectedKeyFlow) { list, key ->
        if (key == null) {
            lastSelected = null
            null
        } else {
            val found = list.firstOrNull { it.key == key }
            if (found != null) {
                lastSelected = found
                found
            } else {
                lastSelected?.takeIf { it.key == key }?.copy(gone = true)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun select(key: String) {
        selectedKeyFlow.value = key
    }

    fun clearSelection() {
        selectedKeyFlow.value = null
    }

    fun setRequestingPermissions(requesting: Boolean) = coordinator.setRequestingPermissions(requesting)
    fun start() {
        coordinator.start()
    }

    fun pause() = coordinator.pause(byLifecycle = false)
    fun resume() {
        coordinator.resume()
    }

    fun stop() = coordinator.stop(userInitiated = true)
    fun clear() = coordinator.clear()

    /** Resumes after a lifecycle pause, or starts automatically if the user wants that and has not stopped scanning. */
    fun onAppForeground() {
        if (coordinator.isPausedByLifecycle) {
            coordinator.resume()
            return
        }
        val st = coordinator.state.value
        if (settings.current.autoScan && !coordinator.userStopped && st.phase == ScanPhase.Idle &&
            Permissions.missing(context, Permissions.scan).isEmpty()
        ) {
            coordinator.start()
        }
    }

    fun onAppBackground() {
        if (!settings.current.keepScanningInBackground) coordinator.pause(byLifecycle = true)
    }
}
