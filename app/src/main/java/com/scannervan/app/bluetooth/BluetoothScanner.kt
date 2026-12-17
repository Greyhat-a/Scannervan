package com.scannervan.app.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.scannervan.app.domain.BleEvent
import com.scannervan.app.domain.BleScanMode
import com.scannervan.app.domain.BleSource
import com.scannervan.app.domain.Observation
import com.scannervan.app.domain.RadioStatus
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.domain.looksLikeResolvablePrivate
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BluetoothScanner @Inject constructor(
    @ApplicationContext private val context: Context,
) : BleSource {

    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    override fun availability(): RadioStatus {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) return RadioStatus.Unavailable
        val a = adapter ?: return RadioStatus.Unavailable
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN)
            != PackageManager.PERMISSION_GRANTED
        ) return RadioStatus.PermissionDenied
        val enabled = try {
            a.isEnabled
        } catch (_: SecurityException) {
            true
        }
        if (!enabled) return RadioStatus.Disabled
        return RadioStatus.Idle
    }

    /** Cold flow: scanning runs only while collected, and stops when collection is cancelled. */
    @SuppressLint("MissingPermission")
    override fun events(mode: BleScanMode): Flow<BleEvent> = callbackFlow {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null || availability() != RadioStatus.Idle) {
            close(IllegalStateException("BLE scanner not available"))
            return@callbackFlow
        }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                trySend(BleEvent.Result(result.toObservation()))
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                for (r in results) trySend(BleEvent.Result(r.toObservation()))
            }

            override fun onScanFailed(errorCode: Int) {
                trySend(BleEvent.Failed(errorCode))
            }
        }
        val androidMode = when (mode) {
            BleScanMode.LowPower -> ScanSettings.SCAN_MODE_LOW_POWER
            BleScanMode.Balanced -> ScanSettings.SCAN_MODE_BALANCED
            BleScanMode.LowLatency -> ScanSettings.SCAN_MODE_LOW_LATENCY
        }
        val settings = ScanSettings.Builder().setScanMode(androidMode).build()
        try {
            scanner.startScan(null, settings, callback)
        } catch (e: SecurityException) {
            close(e)
            return@callbackFlow
        } catch (e: IllegalStateException) {
            close(e)
            return@callbackFlow
        }
        awaitClose {
            try {
                scanner.stopScan(callback)
            } catch (_: SecurityException) {
                // Permission revoked while scanning; nothing left to stop.
            } catch (_: IllegalStateException) {
                // Adapter turned off underneath us.
            }
        }
    }

    private fun ScanResult.toObservation(): Observation {
        val record = scanRecord
        val mfr = record?.manufacturerSpecificData
        val ids = ArrayList<Int>()
        var beaconId: String? = null
        if (mfr != null) {
            for (i in 0 until mfr.size()) {
                val id = mfr.keyAt(i)
                ids.add(id)
                if (id == TEST_COMPANY_ID) {
                    val bytes = mfr.valueAt(i)
                    if (bytes != null && bytes.size >= 8 &&
                        bytes[0] == 'S'.code.toByte() && bytes[1] == 'V'.code.toByte() &&
                        bytes[2] == 'A'.code.toByte() && bytes[3] == 'N'.code.toByte()
                    ) {
                        beaconId = bytes.copyOfRange(4, 8).joinToString("") { b -> "%02X".format(b) }
                    }
                }
            }
        }
        val tx = record?.txPowerLevel
        val address = device.address
        return Observation(
            key = "ble:$address",
            kind = SignalKind.BLE,
            name = record?.deviceName?.takeIf { it.isNotBlank() },
            address = address,
            rssi = rssi,
            timestampMs = System.currentTimeMillis(),
            serviceUuids = record?.serviceUuids?.map { it.toString() } ?: emptyList(),
            manufacturerIds = ids,
            txPowerLevel = if (tx != null && tx != Int.MIN_VALUE) tx else null,
            connectable = isConnectable,
            likelyPrivateAddress = looksLikeResolvablePrivate(address),
            testBeaconId = beaconId,
        )
    }

    companion object {
        /** Bluetooth SIG company ID 0xFFFF is reserved for testing. Used by the operator test beacon. */
        const val TEST_COMPANY_ID = 0xFFFF
    }
}
