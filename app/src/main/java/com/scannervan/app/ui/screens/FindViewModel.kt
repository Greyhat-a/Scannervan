package com.scannervan.app.ui.screens

import androidx.lifecycle.ViewModel
import com.scannervan.app.audio.FindAudio
import com.scannervan.app.beacon.BeaconAdvertiser
import com.scannervan.app.beacon.BeaconAvailability
import com.scannervan.app.beacon.BeaconPower
import com.scannervan.app.beacon.BeaconRate
import com.scannervan.app.beacon.BeaconStatus
import com.scannervan.app.data.AppSettings
import com.scannervan.app.data.SettingsRepository
import com.scannervan.app.find.FindController
import com.scannervan.app.find.FindUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class FindViewModel @Inject constructor(
    private val controller: FindController,
    private val settings: SettingsRepository,
    private val beacon: BeaconAdvertiser,
    private val audio: FindAudio,
) : ViewModel() {
    val ui: StateFlow<FindUiState> = controller.ui
    val settingsState: StateFlow<AppSettings> = settings.state
    val beaconStatus: StateFlow<BeaconStatus> = beacon.status
    val hasVibrator: Boolean get() = audio.hasVibrator
    val beaconId: String get() = beacon.beaconId

    fun lock(key: String): Boolean = controller.lock(key)
    fun unlock() = controller.unlock()
    fun resetBaseline() = controller.resetBaseline()
    fun markPosition() = controller.markPosition()
    fun resetMarks() = controller.resetMarks()

    fun setBeep(on: Boolean) = settings.update { it.copy(beepEnabled = on) }
    fun setVoice(on: Boolean) = settings.update { it.copy(voiceEnabled = on) }
    fun setVibration(on: Boolean) = settings.update { it.copy(vibrationEnabled = on) }
    fun setVolume(v: Float) = settings.update { it.copy(beepVolume = v) }

    fun beaconAvailability(): BeaconAvailability = beacon.availability()
    fun startBeacon(rate: BeaconRate, power: BeaconPower) = beacon.start(rate, power)
    fun stopBeacon() = beacon.stop()
}
