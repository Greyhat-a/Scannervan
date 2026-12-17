package com.scannervan.app.ranging

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.net.wifi.rtt.RangingRequest
import android.net.wifi.rtt.RangingResult
import android.net.wifi.rtt.RangingResultCallback
import android.net.wifi.rtt.WifiRttManager
import android.os.Build
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class HardwareItem(val name: String, val supported: Boolean, val detail: String)

/** Reports what this device's hardware and OS genuinely offer. It only reads capability flags. */
@Singleton
class HardwareInspector @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private fun has(feature: String): Boolean = context.packageManager.hasSystemFeature(feature)

    fun inspect(): List<HardwareItem> {
        val sm = context.getSystemService(SensorManager::class.java)
        val items = ArrayList<HardwareItem>()
        items += HardwareItem(
            "Bluetooth LE scanning", has(PackageManager.FEATURE_BLUETOOTH_LE),
            "Required for BLE detection. Signal strength (RSSI) only; no direction.",
        )
        items += HardwareItem(
            "Wi-Fi", has(PackageManager.FEATURE_WIFI),
            "Visible access points are listed from Android's scan results. Android limits how often scans can run.",
        )
        val rtt = has("android.hardware.wifi.rtt")
        items += HardwareItem(
            "Wi-Fi RTT ranging (802.11mc)", rtt,
            if (rtt) "Can measure real distance to access points that support RTT. Used in Find mode for those access points."
            else "Not available, so Wi-Fi distances are estimates from signal strength.",
        )
        val uwb = has("android.hardware.uwb")
        items += HardwareItem(
            "Ultra-wideband (UWB)", uwb,
            if (uwb) "Hardware present. UWB ranging needs a cooperating UWB peer, so it is not used for ordinary BLE or Wi-Fi signals."
            else "Not available.",
        )
        val cs = has("android.hardware.bluetooth_le.channel_sounding")
        items += HardwareItem(
            "Bluetooth channel sounding", cs,
            if (cs) "Hardware reports support. It needs a cooperating peer, so ordinary advertisers are still estimated from RSSI."
            else "Not reported by this device.",
        )
        val rangingService = Build.VERSION.SDK_INT >= 36 && context.getSystemService("ranging") != null
        items += HardwareItem(
            "Android 16 ranging service", rangingService,
            if (rangingService) "Present. This app reports it but only uses ranging methods that can measure signals without a peer (Wi-Fi RTT)."
            else "Not present on this device or Android version.",
        )
        items += HardwareItem(
            "Compass (rotation vector)", sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null,
            "Used to label deliberate position marks in Find mode.",
        )
        val motion = sm?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) != null ||
            sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
        items += HardwareItem("Motion sensor", motion, "Used to confirm you actually moved between position marks.")
        val vib = try {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator?.hasVibrator() == true
        } catch (_: Exception) {
            false
        }
        items += HardwareItem("Vibration motor", vib, "Optional haptic feedback in Find mode.")
        return items
    }
}

sealed interface RttState {
    data object Idle : RttState
    data class Unsupported(val reason: String) : RttState
    data object Ranging : RttState
    data class Measured(val distanceM: Double, val stdDevM: Double, val atMs: Long) : RttState
    data class Failed(val reason: String) : RttState
}

/**
 * Genuine Wi-Fi RTT distance measurement to one access point, when the hardware and the access
 * point both support it. The result is a measurement, kept separate from RSSI estimates.
 */
@Singleton
class WifiRttRanger @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val _state = MutableStateFlow<RttState>(RttState.Idle)
    val state: StateFlow<RttState> = _state.asStateFlow()

    private var inFlight = false

    fun reset() {
        inFlight = false
        _state.value = RttState.Idle
    }

    @SuppressLint("MissingPermission")
    fun rangeOnce(bssid: String) {
        if (inFlight) return
        if (!context.packageManager.hasSystemFeature("android.hardware.wifi.rtt")) {
            _state.value = RttState.Unsupported("This device has no Wi-Fi RTT hardware.")
            return
        }
        val rtt = context.getSystemService(WifiRttManager::class.java)
        if (rtt == null || !rtt.isAvailable) {
            _state.value = RttState.Unsupported("Wi-Fi RTT is currently unavailable (Wi-Fi or Location may be off).")
            return
        }
        val wm = context.applicationContext.getSystemService(WifiManager::class.java)
        val target: ScanResult? = try {
            wm?.scanResults?.firstOrNull { it.BSSID.equals(bssid, ignoreCase = true) && it.is80211mcResponder() }
        } catch (_: SecurityException) {
            null
        }
        if (target == null) {
            _state.value = RttState.Unsupported("This access point does not advertise Wi-Fi RTT support.")
            return
        }
        inFlight = true
        _state.value = RttState.Ranging
        try {
            val request = RangingRequest.Builder().addAccessPoint(target).build()
            rtt.startRanging(
                request,
                ContextCompat.getMainExecutor(context),
                object : RangingResultCallback() {
                    override fun onRangingFailure(code: Int) {
                        inFlight = false
                        _state.value = RttState.Failed("Ranging failed (code $code).")
                    }

                    override fun onRangingResults(results: List<RangingResult>) {
                        inFlight = false
                        val r = results.firstOrNull()
                        _state.value = if (r != null && r.status == RangingResult.STATUS_SUCCESS) {
                            RttState.Measured(r.distanceMm / 1000.0, r.distanceStdDevMm / 1000.0, System.currentTimeMillis())
                        } else {
                            RttState.Failed("The access point did not return a distance.")
                        }
                    }
                },
            )
        } catch (e: SecurityException) {
            inFlight = false
            _state.value = RttState.Failed("Permission needed for Wi-Fi ranging.")
        } catch (e: IllegalStateException) {
            inFlight = false
            _state.value = RttState.Failed("Wi-Fi ranging is not ready.")
        }
    }
}
