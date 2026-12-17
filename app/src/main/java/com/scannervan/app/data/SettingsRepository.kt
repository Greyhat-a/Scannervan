package com.scannervan.app.data

import android.content.Context
import android.content.SharedPreferences
import com.scannervan.app.domain.BleScanMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Settings stored in SharedPreferences and exposed as a StateFlow. Works fully offline. */
@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs: SharedPreferences = context.getSharedPreferences("scanner_van_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    val current: AppSettings get() = _state.value

    @Synchronized
    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value)
        _state.value = next
        save(next)
    }

    private fun <T : Enum<T>> enumOr(name: String?, values: Array<T>, default: T): T =
        values.firstOrNull { it.name == name } ?: default

    private fun load(): AppSettings {
        val d = AppSettings()
        var s = AppSettings(
            themeMode = enumOr(prefs.getString("themeMode", null), ThemeMode.entries.toTypedArray(), d.themeMode),
            bleScanMode = enumOr(prefs.getString("bleScanMode", null), BleScanMode.entries.toTypedArray(), d.bleScanMode),
            wifiIntervalSec = prefs.getInt("wifiIntervalSec", d.wifiIntervalSec),
            bleExpirySec = prefs.getInt("bleExpirySec", d.bleExpirySec),
            wifiExpirySec = prefs.getInt("wifiExpirySec", d.wifiExpirySec),
            showBle = prefs.getBoolean("showBle", d.showBle),
            showWifi = prefs.getBoolean("showWifi", d.showWifi),
            autoScan = prefs.getBoolean("autoScan", d.autoScan),
            keepScanningInBackground = prefs.getBoolean("keepScanningInBackground", d.keepScanningInBackground),
            beepEnabled = prefs.getBoolean("beepEnabled", d.beepEnabled),
            voiceEnabled = prefs.getBoolean("voiceEnabled", d.voiceEnabled),
            vibrationEnabled = prefs.getBoolean("vibrationEnabled", d.vibrationEnabled),
            beepVolume = prefs.getFloat("beepVolume", d.beepVolume),
            smoothingWindow = prefs.getInt("smoothingWindow", d.smoothingWindow),
            rejectOutliers = prefs.getBoolean("rejectOutliers", d.rejectOutliers),
            bleRssiAt1m = prefs.getFloat("bleRssiAt1m", d.bleRssiAt1m.toFloat()).toDouble(),
            bleExponent = prefs.getFloat("bleExponent", d.bleExponent.toFloat()).toDouble(),
            bleCalibrated = prefs.getBoolean("bleCalibrated", d.bleCalibrated),
            wifiRssiAt1m = prefs.getFloat("wifiRssiAt1m", d.wifiRssiAt1m.toFloat()).toDouble(),
            wifiExponent = prefs.getFloat("wifiExponent", d.wifiExponent.toFloat()).toDouble(),
            wifiCalibrated = prefs.getBoolean("wifiCalibrated", d.wifiCalibrated),
            retentionDays = prefs.getInt("retentionDays", d.retentionDays),
            logScans = prefs.getBoolean("logScans", d.logScans),
            installSalt = prefs.getString("installSalt", "") ?: "",
            beaconId = prefs.getString("beaconId", "") ?: "",
        )
        var changed = false
        if (s.installSalt.isEmpty()) {
            s = s.copy(installSalt = UUID.randomUUID().toString())
            changed = true
        }
        if (s.beaconId.isEmpty()) {
            s = s.copy(beaconId = UUID.randomUUID().toString().replace("-", "").take(8).uppercase())
            changed = true
        }
        if (changed) save(s)
        return s
    }

    private fun save(s: AppSettings) {
        prefs.edit()
            .putString("themeMode", s.themeMode.name)
            .putString("bleScanMode", s.bleScanMode.name)
            .putInt("wifiIntervalSec", s.wifiIntervalSec)
            .putInt("bleExpirySec", s.bleExpirySec)
            .putInt("wifiExpirySec", s.wifiExpirySec)
            .putBoolean("showBle", s.showBle)
            .putBoolean("showWifi", s.showWifi)
            .putBoolean("autoScan", s.autoScan)
            .putBoolean("keepScanningInBackground", s.keepScanningInBackground)
            .putBoolean("beepEnabled", s.beepEnabled)
            .putBoolean("voiceEnabled", s.voiceEnabled)
            .putBoolean("vibrationEnabled", s.vibrationEnabled)
            .putFloat("beepVolume", s.beepVolume)
            .putInt("smoothingWindow", s.smoothingWindow)
            .putBoolean("rejectOutliers", s.rejectOutliers)
            .putFloat("bleRssiAt1m", s.bleRssiAt1m.toFloat())
            .putFloat("bleExponent", s.bleExponent.toFloat())
            .putBoolean("bleCalibrated", s.bleCalibrated)
            .putFloat("wifiRssiAt1m", s.wifiRssiAt1m.toFloat())
            .putFloat("wifiExponent", s.wifiExponent.toFloat())
            .putBoolean("wifiCalibrated", s.wifiCalibrated)
            .putInt("retentionDays", s.retentionDays)
            .putBoolean("logScans", s.logScans)
            .putString("installSalt", s.installSalt)
            .putString("beaconId", s.beaconId)
            .apply()
    }
}
