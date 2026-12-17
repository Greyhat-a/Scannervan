package com.scannervan.app.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scannervan.app.data.ThemeMode
import com.scannervan.app.domain.BleScanMode
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.permissions.Permissions
import com.scannervan.app.permissions.SystemIntents
import com.scannervan.app.permissions.SystemState
import com.scannervan.app.signal.DistanceEstimator
import com.scannervan.app.ui.components.ScreenTitle
import com.scannervan.app.ui.components.SectionCard
import com.scannervan.app.ui.components.Tone
import com.scannervan.app.ui.components.TonePill
import com.scannervan.app.ui.components.toast
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    scroll: ScrollState,
    vm: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val candidates by vm.candidates.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()

    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refresh++
        vm.refreshStats()
    }
    LaunchedEffect(Unit) { vm.messages.collect { toast(context, it) } }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh++
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh++
    }

    var showClearConfirm by rememberSaveable { mutableStateOf(false) }
    var calibKey by rememberSaveable { mutableStateOf<String?>(null) }
    var calibDistance by rememberSaveable { mutableStateOf("1.0") }
    var profileName by rememberSaveable { mutableStateOf("") }

    Column(
        Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("Settings", "Everything is stored on this device. Nothing is sent anywhere.")

        // ---------- Permissions and system ----------
        SectionCard("Permissions and system state") {
            check(refresh >= 0)
            val missing = Permissions.missing(context, Permissions.scan)
            for (p in Permissions.scan) {
                val granted = p !in missing
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Permissions.label(p), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            Permissions.reason(p),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TonePill(if (granted) "Granted" else "Not granted", if (granted) Tone.Good else Tone.Warn)
                }
            }
            if (missing.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { permissionLauncher.launch(missing.toTypedArray()) }) { Text("Grant") }
                    OutlinedButton(onClick = { SystemIntents.safeStart(context, SystemIntents.appDetails(context)) }) {
                        Text("App settings")
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SwitchStatusRow("Bluetooth", SystemState.bluetoothOn(context)) {
                SystemIntents.safeStart(context, SystemIntents.bluetooth())
            }
            SwitchStatusRow("Wi-Fi", SystemState.wifiOn(context)) {
                SystemIntents.safeStart(context, SystemIntents.wifi())
            }
            SwitchStatusRow("Location (needed for Wi-Fi results)", SystemState.locationOn(context)) {
                SystemIntents.safeStart(context, SystemIntents.location())
            }
        }

        // ---------- Appearance ----------
        SectionCard("Appearance") {
            ChipRow {
                for (m in ThemeMode.entries) {
                    FilterChip(
                        selected = s.themeMode == m,
                        onClick = { vm.update { it.copy(themeMode = m) } },
                        label = { Text(m.label) },
                    )
                }
            }
        }

        // ---------- Scanning ----------
        SectionCard("Scanning") {
            Text("Bluetooth LE scan mode", style = MaterialTheme.typography.titleSmall)
            ChipRow {
                for (m in BleScanMode.entries) {
                    FilterChip(
                        selected = s.bleScanMode == m,
                        onClick = { vm.update { it.copy(bleScanMode = m) } },
                        label = { Text(bleModeLabel(m)) },
                    )
                }
            }
            Text(
                "Low latency updates fastest but uses more battery. Changes apply the next time scanning starts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Wi-Fi scan interval: ${s.wifiIntervalSec} s", style = MaterialTheme.typography.titleSmall)
            Slider(
                value = s.wifiIntervalSec.toFloat(),
                onValueChange = { v -> vm.update { it.copy(wifiIntervalSec = v.roundToInt().coerceIn(10, 120)) } },
                valueRange = 10f..120f,
            )
            Text(
                "Android limits foreground apps to a few Wi-Fi scans every two minutes. Intervals shorter than about 30 s may return repeated results.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Forget a Bluetooth signal after: ${s.bleExpirySec} s", style = MaterialTheme.typography.titleSmall)
            Slider(
                value = s.bleExpirySec.toFloat(),
                onValueChange = { v -> vm.update { it.copy(bleExpirySec = v.roundToInt().coerceIn(10, 180)) } },
                valueRange = 10f..180f,
            )
            Text("Forget a Wi-Fi signal after: ${s.wifiExpirySec} s", style = MaterialTheme.typography.titleSmall)
            Slider(
                value = s.wifiExpirySec.toFloat(),
                onValueChange = { v -> vm.update { it.copy(wifiExpirySec = v.roundToInt().coerceIn(30, 600)) } },
                valueRange = 30f..600f,
            )
            ToggleRow("Show Bluetooth LE signals", s.showBle) { v -> vm.update { it.copy(showBle = v) } }
            ToggleRow("Show Wi-Fi signals", s.showWifi) { v -> vm.update { it.copy(showWifi = v) } }
            ToggleRow("Start scanning automatically when permissions are granted", s.autoScan) { v ->
                vm.update { it.copy(autoScan = v) }
            }
            ToggleRow("Keep scanning when the app is in the background", s.keepScanningInBackground) { v ->
                if (v && Permissions.missing(context, Permissions.notifications).isNotEmpty()) {
                    notifLauncher.launch(Permissions.notifications)
                }
                vm.setBackgroundScanning(v)
            }
            Text(
                "Background scanning shows a notification while it runs. Android may still limit scans when the screen is off.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---------- Find mode alerts ----------
        SectionCard("Find mode alerts") {
            ToggleRow("Beep (faster when stronger)", s.beepEnabled) { v -> vm.update { it.copy(beepEnabled = v) } }
            ToggleRow("Spoken guidance", s.voiceEnabled) { v -> vm.update { it.copy(voiceEnabled = v) } }
            ToggleRow("Vibration", s.vibrationEnabled) { v -> vm.update { it.copy(vibrationEnabled = v) } }
            Text("Beep volume: ${(s.beepVolume * 100).roundToInt()}%", style = MaterialTheme.typography.titleSmall)
            Slider(
                value = s.beepVolume,
                onValueChange = { v -> vm.update { it.copy(beepVolume = v.coerceIn(0.05f, 1f)) } },
                valueRange = 0.05f..1f,
            )
        }

        // ---------- Smoothing ----------
        SectionCard("Signal smoothing") {
            Text("Averaging window: ${s.smoothingWindow} readings", style = MaterialTheme.typography.titleSmall)
            Slider(
                value = s.smoothingWindow.toFloat(),
                onValueChange = { v -> vm.update { it.copy(smoothingWindow = v.roundToInt().coerceIn(3, 20)) } },
                valueRange = 3f..20f,
            )
            ToggleRow("Reject outlier readings", s.rejectOutliers) { v -> vm.update { it.copy(rejectOutliers = v) } }
            Text(
                "Signal strength jumps around because of walls, bodies and reflections. A longer window is steadier but reacts more slowly.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---------- Calibration ----------
        SectionCard("Distance calibration") {
            Text(
                "Distances are estimates from signal strength. They are only as good as the model behind them, and no calibration makes them exact. " +
                    "Calibrating with a signal at a distance you measured with a tape improves estimates for similar signals in similar surroundings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            for (kind in SignalKind.entries) {
                val m = s.model(kind)
                Text(
                    (if (kind == SignalKind.BLE) "Bluetooth LE" else "Wi-Fi") +
                        ": ${m.rssiAt1m.roundToInt()} dBm at 1 m, exponent ${"%.1f".format(m.pathLossExponent)}" +
                        if (m.userCalibrated) " (calibrated by you)" else " (generic default)",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Calibrate with a signal you can place at a known distance", style = MaterialTheme.typography.titleSmall)
            if (candidates.isEmpty()) {
                Text(
                    "No signals are being observed. Start scanning first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    "1. Put the device at a measured distance and keep the phone still.  2. Pick it below.  3. Enter the distance and calibrate.",
                    style = MaterialTheme.typography.bodySmall,
                )
                for (c in candidates.take(8)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.title, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                (if (c.kind == SignalKind.BLE) "Bluetooth" else "Wi-Fi") + " · ${c.rssi} dBm · ${c.readings} readings",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FilterChip(selected = calibKey == c.key, onClick = { calibKey = c.key }, label = { Text("Use") })
                    }
                }
                OutlinedTextField(
                    value = calibDistance,
                    onValueChange = { calibDistance = it.filter { ch -> ch.isDigit() || ch == '.' }.take(6) },
                    label = { Text("Measured distance (metres)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = calibKey != null,
                    onClick = {
                        val key = calibKey
                        val d = calibDistance.toDoubleOrNull()
                        if (key != null && d != null) vm.calibrateFrom(key, d)
                        else toast(context, "Choose a signal and enter a distance.")
                    },
                ) { Text("Calibrate") }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Manual values", style = MaterialTheme.typography.titleSmall)
            ManualCalibration(
                title = "Bluetooth LE",
                rssiAt1m = s.bleRssiAt1m,
                exponent = s.bleExponent,
                onChange = { r, n -> vm.setManual(SignalKind.BLE, r, n) },
                onReset = { vm.resetCalibration(SignalKind.BLE) },
            )
            ManualCalibration(
                title = "Wi-Fi",
                rssiAt1m = s.wifiRssiAt1m,
                exponent = s.wifiExponent,
                onChange = { r, n -> vm.setManual(SignalKind.WIFI, r, n) },
                onReset = { vm.resetCalibration(SignalKind.WIFI) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Saved profiles", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = profileName,
                onValueChange = { profileName = it },
                label = { Text("Profile name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.saveProfile(SignalKind.BLE, profileName); profileName = "" }) { Text("Save Bluetooth") }
                OutlinedButton(onClick = { vm.saveProfile(SignalKind.WIFI, profileName); profileName = "" }) { Text("Save Wi-Fi") }
            }
            if (profiles.isEmpty()) {
                Text("No saved profiles.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            for (p in profiles) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            (if (p.kind == SignalKind.BLE.name) "Bluetooth" else "Wi-Fi") +
                                " · ${p.rssiAt1m.roundToInt()} dBm at 1 m · exponent ${"%.1f".format(p.pathLossExponent)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { vm.applyProfile(p) }) { Text("Apply") }
                    IconButton(onClick = { vm.deleteProfile(p.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete profile")
                    }
                }
            }
        }

        // ---------- Data ----------
        SectionCard("Stored data") {
            Text("Keep stored sessions for", style = MaterialTheme.typography.titleSmall)
            ChipRow {
                for ((days, label) in listOf(7 to "7 days", 30 to "30 days", 90 to "90 days", 0 to "Forever")) {
                    FilterChip(
                        selected = s.retentionDays == days,
                        onClick = { vm.setRetention(days) },
                        label = { Text(label) },
                    )
                }
            }
            ToggleRow("Log scans to this device while scanning", s.logScans) { v -> vm.update { it.copy(logScans = v) } }
            Text(
                "Stored: ${stats.sessions} sessions · ${stats.observations} observations · ${stats.sweepRecords} sweep signals · ${stats.notes} notes. " +
                    "Hardware addresses are stored only as a salted hash plus the last few characters.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { showClearConfirm = true }) { Text("Clear all stored data") }
        }

        // ---------- Hardware ----------
        SectionCard("This device") {
            Text(
                "What this tablet's hardware and Android version actually offer.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            for (item in vm.hardwareItems) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            item.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TonePill(if (item.supported) "Yes" else "No", if (item.supported) Tone.Good else Tone.Neutral)
                }
            }
        }

        // ---------- About ----------
        SectionCard("About and limits") {
            Text("SCANNER VAN lists real Bluetooth LE advertisements and Wi-Fi access points that this device's radios report.", style = MaterialTheme.typography.bodyMedium)
            for (line in LIMITATIONS) {
                Text("• $line", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.padding(bottom = 24.dp)) {}
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear all stored data?") },
            text = { Text("This deletes every stored scan log, sweep, note and report source from this device. Calibration profiles and settings are kept. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearAllData()
                    showClearConfirm = false
                }) { Text("Delete everything") }
            },
            dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") } },
        )
    }
}

private val LIMITATIONS = listOf(
    "Distance shown is an estimate from signal strength, not a measurement. Walls, people and antennas change it a lot.",
    "Android gives no direction for Bluetooth or Wi-Fi signals. Radar markers are placed by estimated distance only; their angle means nothing.",
    "Only Wi-Fi access points that support RTT can be measured for real distance, and only on hardware that supports it.",
    "Bluetooth addresses can rotate, so one device may appear as several entries. Counts are approximate.",
    "The app cannot see non-Bluetooth, non-Wi-Fi transmitters (for example, many cellular, sub-GHz or wired devices).",
    "Detecting a signal is not evidence of wrongdoing. Treat entries marked for inspection as things to check by eye.",
    "Android limits scan frequency, and scanning may slow down when the screen is off.",
)

private fun bleModeLabel(m: BleScanMode): String = when (m) {
    BleScanMode.LowPower -> "Low power"
    BleScanMode.Balanced -> "Balanced"
    BleScanMode.LowLatency -> "Low latency"
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SwitchStatusRow(label: String, on: Boolean, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TonePill(if (on) "On" else "Off", if (on) Tone.Good else Tone.Warn)
        if (!on) TextButton(onClick = onOpen) { Text("Open settings") }
    }
}

@Composable
private fun ManualCalibration(
    title: String,
    rssiAt1m: Double,
    exponent: Double,
    onChange: (Double, Double) -> Unit,
    onReset: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("$title: ${rssiAt1m.roundToInt()} dBm at 1 m", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = rssiAt1m.toFloat().coerceIn(-90f, -20f),
            onValueChange = { onChange(it.roundToInt().toDouble(), exponent) },
            valueRange = -90f..-20f,
        )
        Text("Path-loss exponent: ${"%.1f".format(exponent)}", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = exponent.toFloat().coerceIn(1.5f, 4.5f),
            onValueChange = { onChange(rssiAt1m, (it * 10).roundToInt() / 10.0) },
            valueRange = 1.5f..4.5f,
        )
        TextButton(onClick = onReset) { Text("Reset $title to default") }
    }
}
