package com.scannervan.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.scannervan.app.domain.CompanyIds
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.signal.DistanceEstimator
import com.scannervan.app.ui.SignalUi
import com.scannervan.app.ui.components.ChartPoint
import com.scannervan.app.ui.components.KeyValueRow
import com.scannervan.app.ui.components.KindIcon
import com.scannervan.app.ui.components.Pill
import com.scannervan.app.ui.components.RssiChart
import com.scannervan.app.ui.components.SectionCard
import com.scannervan.app.ui.components.TintedPanel
import com.scannervan.app.ui.components.formatClock
import com.scannervan.app.ui.components.relativeTime
import com.scannervan.app.ui.components.rememberNow
import java.util.Locale

@Composable
fun DetectionDetail(
    signal: SignalUi,
    onClose: () -> Unit,
    onFind: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nowState = rememberNow()
    val now by nowState
    val t = signal.tracked
    val o = t.latest

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close details") }
            KindIcon(signal.kind)
            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(signal.title, style = MaterialTheme.typography.titleMedium)
                Pill(
                    signal.signalClass.label,
                    MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (signal.gone) {
                TintedPanel {
                    Text(
                        "No longer observed. Showing the last readings, seen ${relativeTime(now, t.lastReceivedMs)}.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            Button(onClick = onFind, enabled = !signal.gone, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.MyLocation, contentDescription = null)
                Text("  FIND this signal")
            }

            SectionCard("Estimated distance") {
                val est = signal.estimate
                if (est == null) {
                    Text("Not enough readings yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("≈ ${DistanceEstimator.formatMeters(est.meters)}", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Likely range ${DistanceEstimator.formatMeters(est.lowMeters)} to ${DistanceEstimator.formatMeters(est.highMeters)}. " +
                            "${est.band.label} (${est.band.rangeText}).",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(
                            "Confidence: ${est.confidence.label}",
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            MaterialTheme.colorScheme.primary,
                        )
                        Pill(
                            "Stability: ${est.stability.label}",
                            MaterialTheme.colorScheme.surfaceVariant,
                            MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "This is an estimate from signal strength using " +
                            (if (est.userCalibrated) "your calibration" else "the default, uncalibrated model") +
                            ". Walls, people and antenna orientation change signal strength, so treat it as a rough guide, not a measurement.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (o.supportsRtt == true) {
                        Text(
                            "This access point supports Wi-Fi RTT. Use FIND to get a genuinely measured distance.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            SectionCard("Signal strength") {
                val est = signal.estimate
                KeyValueRow("Latest", "${o.rssi} dBm")
                if (est != null) {
                    KeyValueRow("Smoothed", String.format(Locale.US, "%.1f dBm", est.smoothedRssi))
                    KeyValueRow("Variation", String.format(Locale.US, "±%.1f dB (%s)", est.stdDevDb, est.stability.label.lowercase()))
                }
                KeyValueRow("Readings kept", "${t.rssiHistory.size}")
                KeyValueRow("Total sightings", "${t.count}")
                RssiChart(
                    points = t.rssiHistory.mapIndexed { i, v -> ChartPoint(i.toDouble(), v.toDouble()) },
                    description = "Signal strength over the last ${t.rssiHistory.size} readings",
                )
                Text(
                    "Most recent readings, oldest on the left.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard("Observation details") {
                KeyValueRow("First seen", formatClock(t.firstSeenMs))
                KeyValueRow("Last update", "${formatClock(t.lastSeenMs)} (${relativeTime(now, t.lastSeenMs)})")
                if (o.kind == SignalKind.BLE) {
                    o.address?.let { KeyValueRow("Address", it) }
                    if (o.likelyPrivateAddress) {
                        Text(
                            "This looks like a private address that changes periodically, so one device can appear as several entries here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    o.testBeaconId?.let { KeyValueRow("Test beacon ID", it) }
                    o.connectable?.let { KeyValueRow("Connectable", if (it) "yes" else "no") }
                    o.txPowerLevel?.let { KeyValueRow("Advertised TX power", "$it dBm") }
                    if (o.manufacturerIds.isNotEmpty()) {
                        KeyValueRow("Manufacturer data", o.manufacturerIds.joinToString("\n") { CompanyIds.describe(it) })
                        Text(
                            "A manufacturer ID names the company that registered it, not the product.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (o.serviceUuids.isNotEmpty()) {
                        KeyValueRow("Service UUIDs", o.serviceUuids.joinToString("\n"))
                    }
                    if (o.manufacturerIds.isEmpty() && o.serviceUuids.isEmpty() && o.name == null) {
                        Text(
                            "This advertisement exposes no name, services or manufacturer data.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    KeyValueRow("Network name", o.name ?: "(hidden)")
                    o.address?.let { KeyValueRow("BSSID", it) }
                    o.channel?.let { KeyValueRow("Channel", "$it") }
                    o.frequencyMhz?.let { KeyValueRow("Frequency", "$it MHz") }
                    o.channelWidthMhz?.let { KeyValueRow("Channel width", "$it MHz") }
                    o.capabilities?.takeIf { it.isNotBlank() }?.let { KeyValueRow("Security", it) }
                    o.supportsRtt?.let { KeyValueRow("Wi-Fi RTT ranging", if (it) "supported" else "not supported") }
                }
            }
        }
    }
}
