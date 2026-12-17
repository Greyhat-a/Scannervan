package com.scannervan.app.beacon

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.scannervan.app.bluetooth.BluetoothScanner
import com.scannervan.app.data.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class BeaconAvailability(val message: String) {
    Ready("Ready to advertise."),
    NoBle("This device has no Bluetooth LE."),
    BluetoothOff("Bluetooth is turned off."),
    PermissionDenied("Bluetooth advertise permission is not granted."),
    NoAdvertiser("This device cannot advertise over Bluetooth LE (no advertiser available)."),
}

sealed interface BeaconStatus {
    data object Stopped : BeaconStatus
    data object Advertising : BeaconStatus
    data class Failed(val message: String) : BeaconStatus
}

enum class BeaconPower(val label: String, val androidValue: Int) {
    Low("Low", AdvertiseSettings.ADVERTISE_TX_POWER_LOW),
    Medium("Medium", AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM),
    High("High", AdvertiseSettings.ADVERTISE_TX_POWER_HIGH),
}

enum class BeaconRate(val label: String, val androidValue: Int) {
    Slow("Slow", AdvertiseSettings.ADVERTISE_MODE_LOW_POWER),
    Normal("Normal", AdvertiseSettings.ADVERTISE_MODE_BALANCED),
    Fast("Fast", AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY),
}

/**
 * Operator-controlled test beacon. It advertises a non-connectable packet that identifies this
 * app (manufacturer ID 0xFFFF, which is reserved for testing, plus "SVAN" and a random per-install id).
 * It never connects to or probes other devices.
 */
@Singleton
class BeaconAdvertiser @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
) {
    private val _status = MutableStateFlow<BeaconStatus>(BeaconStatus.Stopped)
    val status: StateFlow<BeaconStatus> = _status.asStateFlow()

    private var callback: AdvertiseCallback? = null

    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    fun availability(): BeaconAvailability {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) return BeaconAvailability.NoBle
        val a = adapter ?: return BeaconAvailability.NoBle
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE)
            != PackageManager.PERMISSION_GRANTED
        ) return BeaconAvailability.PermissionDenied
        val enabled = try {
            a.isEnabled
        } catch (_: SecurityException) {
            true
        }
        if (!enabled) return BeaconAvailability.BluetoothOff
        val advertiserOk = try {
            a.isMultipleAdvertisementSupported && a.bluetoothLeAdvertiser != null
        } catch (_: SecurityException) {
            false
        }
        if (!advertiserOk) return BeaconAvailability.NoAdvertiser
        return BeaconAvailability.Ready
    }

    val beaconId: String get() = settings.current.beaconId

    @SuppressLint("MissingPermission")
    fun start(rate: BeaconRate, power: BeaconPower) {
        val avail = availability()
        if (avail != BeaconAvailability.Ready) {
            _status.value = BeaconStatus.Failed(avail.message)
            return
        }
        stop()
        val advertiser = adapter?.bluetoothLeAdvertiser
        if (advertiser == null) {
            _status.value = BeaconStatus.Failed(BeaconAvailability.NoAdvertiser.message)
            return
        }
        val idBytes = hexToBytes(settings.current.beaconId)
        val payload = byteArrayOf('S'.code.toByte(), 'V'.code.toByte(), 'A'.code.toByte(), 'N'.code.toByte()) + idBytes
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .addManufacturerData(BluetoothScanner.TEST_COMPANY_ID, payload)
            .build()
        val adSettings = AdvertiseSettings.Builder()
            .setAdvertiseMode(rate.androidValue)
            .setTxPowerLevel(power.androidValue)
            .setConnectable(false)
            .setTimeout(0)
            .build()
        val cb = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
                _status.value = BeaconStatus.Advertising
            }

            override fun onStartFailure(errorCode: Int) {
                callback = null
                _status.value = BeaconStatus.Failed(describeFailure(errorCode))
            }
        }
        callback = cb
        try {
            advertiser.startAdvertising(adSettings, data, cb)
        } catch (e: SecurityException) {
            callback = null
            _status.value = BeaconStatus.Failed("Permission was revoked.")
        } catch (e: IllegalStateException) {
            callback = null
            _status.value = BeaconStatus.Failed("Bluetooth is not ready.")
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        val cb = callback
        if (cb != null) {
            try {
                adapter?.bluetoothLeAdvertiser?.stopAdvertising(cb)
            } catch (_: Exception) {
            }
        }
        callback = null
        _status.value = BeaconStatus.Stopped
    }

    private fun describeFailure(code: Int): String = when (code) {
        AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE -> "Advertisement data too large."
        AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "Too many advertisers are active on this device."
        AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED -> "Advertising is already running."
        AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "Advertising is not supported on this device."
        else -> "Advertising failed (code $code)."
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.padEnd(8, '0').take(8)
        return ByteArray(4) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }
}
