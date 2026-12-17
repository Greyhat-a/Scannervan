package com.scannervan.app.permissions

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.scannervan.app.domain.RadioStatus

object Permissions {
    /** Needed to scan: BLE scan, Bluetooth state, and location (Android requires it for Wi-Fi results). */
    val scan = arrayOf(
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.ACCESS_FINE_LOCATION,
    )
    val advertise = arrayOf(Manifest.permission.BLUETOOTH_ADVERTISE)
    val notifications = arrayOf(Manifest.permission.POST_NOTIFICATIONS)

    fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun missing(context: Context, permissions: Array<String>): List<String> =
        permissions.filter { !isGranted(context, it) }

    fun label(permission: String): String = when (permission) {
        Manifest.permission.BLUETOOTH_SCAN -> "Bluetooth scan"
        Manifest.permission.BLUETOOTH_CONNECT -> "Bluetooth state"
        Manifest.permission.BLUETOOTH_ADVERTISE -> "Bluetooth advertise"
        Manifest.permission.ACCESS_FINE_LOCATION -> "Location"
        Manifest.permission.POST_NOTIFICATIONS -> "Notifications"
        else -> permission.substringAfterLast('.')
    }

    fun reason(permission: String): String = when (permission) {
        Manifest.permission.BLUETOOTH_SCAN -> "Lets the app listen for nearby Bluetooth LE advertisements."
        Manifest.permission.BLUETOOTH_CONNECT -> "Lets the app read whether Bluetooth is on. The app never connects to devices."
        Manifest.permission.BLUETOOTH_ADVERTISE -> "Only used by the optional test beacon that you start yourself."
        Manifest.permission.ACCESS_FINE_LOCATION ->
            "Android requires this to return Wi-Fi scan results. Your location is not read, stored or sent anywhere."
        Manifest.permission.POST_NOTIFICATIONS -> "Only used for the notice shown while background scanning is on."
        else -> ""
    }
}

/** Reads real system switches so the app can explain exactly why a radio cannot scan. */
object SystemState {
    fun bluetoothOn(context: Context): Boolean = try {
        context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
    } catch (_: SecurityException) {
        false
    }

    fun wifiOn(context: Context): Boolean =
        context.applicationContext.getSystemService(WifiManager::class.java)?.isWifiEnabled == true

    fun locationOn(context: Context): Boolean =
        context.getSystemService(LocationManager::class.java)?.isLocationEnabled == true
}

object SystemIntents {
    fun appDetails(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun bluetooth(): Intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    fun wifi(): Intent = Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    fun location(): Intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Which system screen helps with a given radio problem, or null if nothing can help. */
    fun forStatus(context: Context, isBluetooth: Boolean, status: RadioStatus): Intent? = when (status) {
        RadioStatus.Disabled -> if (isBluetooth) bluetooth() else wifi()
        RadioStatus.LocationOff -> location()
        RadioStatus.PermissionDenied -> appDetails(context)
        else -> null
    }

    fun safeStart(context: Context, intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            // No activity can handle it on this device.
        }
    }
}
