package com.scannervan.app.data

import com.scannervan.app.domain.BleScanMode
import com.scannervan.app.domain.ScanConfig
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.signal.CalibrationModel
import com.scannervan.app.signal.SmoothingConfig

enum class ThemeMode(val label: String) { Light("Light"), Dark("Dark"), System("System") }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.Light,

    val bleScanMode: BleScanMode = BleScanMode.Balanced,
    val wifiIntervalSec: Int = 30,
    val bleExpirySec: Int = 30,
    val wifiExpirySec: Int = 150,
    val showBle: Boolean = true,
    val showWifi: Boolean = true,
    val autoScan: Boolean = true,
    val keepScanningInBackground: Boolean = false,

    val beepEnabled: Boolean = true,
    val voiceEnabled: Boolean = true,
    val vibrationEnabled: Boolean = false,
    val beepVolume: Float = 0.6f,

    val smoothingWindow: Int = 8,
    val rejectOutliers: Boolean = true,

    val bleRssiAt1m: Double = CalibrationModel.BLE_DEFAULT.rssiAt1m,
    val bleExponent: Double = CalibrationModel.BLE_DEFAULT.pathLossExponent,
    val bleCalibrated: Boolean = false,
    val wifiRssiAt1m: Double = CalibrationModel.WIFI_DEFAULT.rssiAt1m,
    val wifiExponent: Double = CalibrationModel.WIFI_DEFAULT.pathLossExponent,
    val wifiCalibrated: Boolean = false,

    /** 0 means keep stored data until the user clears it. */
    val retentionDays: Int = 30,
    val logScans: Boolean = true,

    val installSalt: String = "",
    val beaconId: String = "",
) {
    fun model(kind: SignalKind): CalibrationModel = when (kind) {
        SignalKind.BLE -> CalibrationModel(bleRssiAt1m, bleExponent, bleCalibrated)
        SignalKind.WIFI -> CalibrationModel(wifiRssiAt1m, wifiExponent, wifiCalibrated)
    }

    fun smoothing(): SmoothingConfig = SmoothingConfig(smoothingWindow, rejectOutliers)

    fun scanConfig(): ScanConfig = ScanConfig(
        bleMode = bleScanMode,
        wifiIntervalMs = wifiIntervalSec * 1000L,
        bleExpiryMs = bleExpirySec * 1000L,
        wifiExpiryMs = wifiExpirySec * 1000L,
    )
}
