package com.scannervan.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.scannervan.app.domain.RadioStatus
import com.scannervan.app.domain.ScanPhase
import com.scannervan.app.domain.ScannerState
import com.scannervan.app.permissions.SystemIntents

data class RadioInfo(val label: String, val detail: String, val tone: Tone)

fun describeRadio(isBluetooth: Boolean, status: RadioStatus): RadioInfo {
    val name = if (isBluetooth) "Bluetooth LE" else "Wi-Fi"
    return when (status) {
        RadioStatus.Idle -> RadioInfo("Not scanning", "This radio is not scanning right now.", Tone.Neutral)
        RadioStatus.Scanning -> RadioInfo("Scanning", "Receiving results from this radio.", Tone.Good)
        RadioStatus.Unavailable -> RadioInfo("Not supported", "$name is not available to apps on this device.", Tone.Bad)
        RadioStatus.Disabled -> RadioInfo("Turned off", "Turn $name on in system settings to scan.", Tone.Warn)
        RadioStatus.LocationOff -> RadioInfo(
            "Location is off",
            "Android only returns Wi-Fi scan results while Location is on. The app does not read your location.",
            Tone.Warn,
        )
        RadioStatus.PermissionDenied -> RadioInfo("Permission needed", "Grant the permission so this radio can scan.", Tone.Warn)
        RadioStatus.Throttled -> RadioInfo(
            "Limited by Android",
            "Android limits how often Wi-Fi can be scanned. The latest available results are shown.",
            Tone.Warn,
        )
        RadioStatus.Error -> RadioInfo("Error", "The scanner stopped unexpectedly. It retries automatically.", Tone.Bad)
    }
}

fun phaseTitle(phase: ScanPhase): String = when (phase) {
    ScanPhase.Idle -> "Stopped"
    ScanPhase.RequestingPermissions -> "Waiting for permission"
    ScanPhase.Scanning -> "Scanning"
    ScanPhase.Paused -> "Paused"
    ScanPhase.Unavailable -> "Cannot scan"
    ScanPhase.Error -> "Error"
}

@Composable
fun ScanStatusPanel(
    state: ScannerState,
    signalCount: Int,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val nowState = rememberNow()
    val now by nowState
    val phaseTone = when (state.phase) {
        ScanPhase.Scanning -> Tone.Good
        ScanPhase.Paused, ScanPhase.RequestingPermissions -> Tone.Warn
        ScanPhase.Unavailable, ScanPhase.Error -> Tone.Bad
        ScanPhase.Idle -> Tone.Neutral
    }
    SectionCard(null, modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("Signals observed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("$signalCount", style = MaterialTheme.typography.headlineSmall)
            }
            TonePill(phaseTitle(state.phase), phaseTone)
        }
        RadioRow("Bluetooth LE", true, state.bluetooth) { intent -> SystemIntents.safeStart(context, intent) }
        RadioRow("Wi-Fi", false, state.wifi) { intent -> SystemIntents.safeStart(context, intent) }
        val last = state.lastScanMs
        Text(
            if (last != null) "Last scan data: ${formatClock(last)} (${relativeTime(now, last)})" else "Last scan data: none yet",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (state.phase) {
                ScanPhase.Scanning -> {
                    Button(onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onPause() }) { Text("Pause") }
                    OutlinedButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onStop() }) { Text("Stop") }
                }
                ScanPhase.Paused -> {
                    Button(onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onResume() }) { Text("Resume") }
                    OutlinedButton(onClick = onStop) { Text("Stop") }
                }
                ScanPhase.RequestingPermissions -> {
                    Button(onClick = {}, enabled = false) { Text("Waiting for permission") }
                }
                else -> {
                    Button(onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onStart() }) { Text("Start scanning") }
                }
            }
        }
    }
}

@Composable
private fun RadioRow(
    name: String,
    isBluetooth: Boolean,
    status: RadioStatus,
    onOpen: (android.content.Intent) -> Unit,
) {
    val context = LocalContext.current
    val info = describeRadio(isBluetooth, status)
    val intent = SystemIntents.forStatus(context, isBluetooth, status)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(name, style = MaterialTheme.typography.bodyMedium)
            TonePill(info.label, info.tone)
        }
        if (status != RadioStatus.Idle && status != RadioStatus.Scanning) {
            Text(info.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (intent != null) {
                TextButton(onClick = { onOpen(intent) }, modifier = Modifier.padding(0.dp)) { Text("Open settings") }
            }
        }
    }
}
