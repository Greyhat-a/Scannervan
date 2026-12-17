package com.scannervan.app.wifi

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.scannervan.app.domain.Observation
import com.scannervan.app.domain.RadioStatus
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.domain.WifiEvent
import com.scannervan.app.domain.WifiSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Derives a Wi-Fi channel number from centre frequency, or null if out of known bands. */
fun wifiChannelFor(frequencyMhz: Int): Int? = when (frequencyMhz) {
    2484 -> 14
    in 2412..2472 -> (frequencyMhz - 2407) / 5
    in 5160..5885 -> (frequencyMhz - 5000) / 5
    in 5955..7115 -> (frequencyMhz - 5950) / 5
    else -> null
}

fun channelWidthMhz(code: Int): Int? = when (code) {
    ScanResult.CHANNEL_WIDTH_20MHZ -> 20
    ScanResult.CHANNEL_WIDTH_40MHZ -> 40
    ScanResult.CHANNEL_WIDTH_80MHZ -> 80
    ScanResult.CHANNEL_WIDTH_160MHZ -> 160
    ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
    else -> null
}

@Singleton
class WifiScanner @Inject constructor(
    @ApplicationContext private val context: Context,
) : WifiSource {

    private val wifiManager get() = context.applicationContext.getSystemService(WifiManager::class.java)

    /** Fixed once per process so that a given scan result always maps to the same wall-clock time. */
    private val bootOffsetMs: Long = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    override fun availability(): RadioStatus {
        val wm = wifiManager ?: return RadioStatus.Unavailable
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)) return RadioStatus.Unavailable
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) return RadioStatus.PermissionDenied
        if (!wm.isWifiEnabled) return RadioStatus.Disabled
        val lm = context.getSystemService(LocationManager::class.java)
        if (lm != null && !lm.isLocationEnabled) return RadioStatus.LocationOff
        return RadioStatus.Idle
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    override fun events(intervalMs: Long): Flow<WifiEvent> = callbackFlow {
        val wm = wifiManager
        if (wm == null || availability() != RadioStatus.Idle) {
            close(IllegalStateException("Wi-Fi scanning not available"))
            return@callbackFlow
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                trySend(WifiEvent.Results(readResults(wm)))
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
            ContextCompat.RECEIVER_EXPORTED,
        )
        // Cached results first, so the user sees real data immediately.
        trySend(WifiEvent.Results(readResults(wm)))
        val job = launch {
            while (isActive) {
                // Foreground apps are limited to a few scans per 2 minutes; false means refused.
                val accepted = try {
                    wm.startScan()
                } catch (_: SecurityException) {
                    false
                }
                if (!accepted) trySend(WifiEvent.Throttled)
                delay(intervalMs)
            }
        }
        awaitClose {
            job.cancel()
            try {
                context.unregisterReceiver(receiver)
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun readResults(wm: WifiManager): List<Observation> {
        val results: List<ScanResult> = try {
            wm.scanResults
        } catch (_: SecurityException) {
            emptyList()
        }
        return results.map { it.toObservation() }
    }

    @Suppress("DEPRECATION")
    private fun ScanResult.toObservation(): Observation {
        // ScanResult.timestamp is microseconds since boot.
        val bssid = BSSID ?: ""
        return Observation(
            key = "wifi:$bssid",
            kind = SignalKind.WIFI,
            name = SSID?.takeIf { it.isNotBlank() },
            address = bssid,
            rssi = level,
            timestampMs = bootOffsetMs + timestamp / 1000L,
            frequencyMhz = frequency,
            channel = wifiChannelFor(frequency),
            channelWidthMhz = channelWidthMhz(channelWidth),
            capabilities = capabilities,
            supportsRtt = is80211mcResponder(),
        )
    }
}
