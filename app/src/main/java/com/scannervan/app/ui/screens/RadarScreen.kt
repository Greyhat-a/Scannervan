package com.scannervan.app.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scannervan.app.domain.ScanPhase
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.signal.Confidence
import com.scannervan.app.ui.components.EmptyState
import com.scannervan.app.ui.components.Pill
import com.scannervan.app.ui.components.RadarItem
import com.scannervan.app.ui.components.RadarView
import com.scannervan.app.ui.components.ScanStatusPanel
import com.scannervan.app.ui.components.ScreenTitle
import com.scannervan.app.ui.components.SectionCard
import com.scannervan.app.ui.components.SignalRow

@Composable
fun RadarScreen(
    onStartScan: () -> Unit,
    scroll: ScrollState,
    vm: ScannerViewModel = hiltViewModel(),
) {
    val signals by vm.signals.collectAsStateWithLifecycle()
    val state by vm.scanner.collectAsStateWithLifecycle()
    val selectedKey by vm.selectedKey.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val wide = LocalConfiguration.current.screenWidthDp >= 840

    val items = signals.mapNotNull { s ->
        val est = s.estimate ?: return@mapNotNull null
        RadarItem(s.key, est.meters, s.kind, est.confidence == Confidence.Low)
    }

    val statusPanel: @Composable () -> Unit = {
        ScanStatusPanel(
            state = state,
            signalCount = signals.size,
            onStart = onStartScan,
            onPause = vm::pause,
            onResume = vm::resume,
            onStop = vm::stop,
        )
    }

    val radarCard: @Composable () -> Unit = {
        SectionCard("Estimated proximity") {
            RadarView(
                items = items,
                selectedKey = selectedKey,
                onTap = { key ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    vm.select(key)
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("●", color = MaterialTheme.colorScheme.primary)
                Text("Bluetooth LE", style = MaterialTheme.typography.bodySmall)
                Text("■", color = MaterialTheme.colorScheme.tertiary)
                Text("Wi-Fi", style = MaterialTheme.typography.bodySmall)
                Text("○", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Low confidence", style = MaterialTheme.typography.bodySmall)
            }
            Text(
                "Rings show estimated distance from signal strength, not measured distance. " +
                    "A marker's angle is arbitrary: ordinary Bluetooth and Wi-Fi signals carry no direction. " +
                    "Tap a marker for details.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (signals.isEmpty()) {
                EmptyState(
                    title = if (state.phase == ScanPhase.Scanning) "Nothing detected yet" else "Not scanning",
                    body = if (state.phase == ScanPhase.Scanning) {
                        "Scanning is active but no signals have been reported. Only real scan results are ever shown."
                    } else {
                        "Start scanning to look for nearby Bluetooth LE advertisers and Wi-Fi access points."
                    },
                )
            }
        }
    }

    val breakdown: @Composable () -> Unit = {
        if (signals.isNotEmpty()) {
            SectionCard("Signal classes") {
                val groups = signals.groupBy { it.signalClass }.entries.sortedByDescending { it.value.size }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (g in groups.take(3)) {
                        Pill(
                            "${g.key.label}: ${g.value.size}",
                            MaterialTheme.colorScheme.surfaceVariant,
                            MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (groups.size > 3) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (g in groups.drop(3)) {
                            Pill(
                                "${g.key.label}: ${g.value.size}",
                                MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                val privateCount = signals.count { it.kind == SignalKind.BLE && it.tracked.latest.likelyPrivateAddress }
                if (privateCount > 0) {
                    Text(
                        "$privateCount Bluetooth entries use changing private addresses, so the device count can be higher than the number of physical devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    val nearest: @Composable () -> Unit = {
        if (signals.isNotEmpty()) {
            SectionCard("Strongest signals") {
                Column {
                    for (s in signals.take(6)) {
                        SignalRow(s, onClick = { vm.select(s.key) })
                    }
                }
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("Radar", "Live view of what the tablet's radios can hear")
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(12.dp)) { radarCard() }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    statusPanel()
                    breakdown()
                    nearest()
                }
            }
        } else {
            statusPanel()
            radarCard()
            breakdown()
            nearest()
        }
    }
}
