package com.scannervan.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.signal.Confidence
import com.scannervan.app.signal.DistanceEstimator
import com.scannervan.app.ui.SignalUi

@Composable
fun KindIcon(kind: SignalKind, modifier: Modifier = Modifier) {
    val vector: ImageVector = if (kind == SignalKind.BLE) Icons.Filled.Bluetooth else Icons.Filled.Wifi
    val tint = if (kind == SignalKind.BLE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    Surface(modifier = modifier.size(40.dp), shape = CircleShape, color = tint.copy(alpha = 0.12f)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(vector, contentDescription = if (kind == SignalKind.BLE) "Bluetooth LE" else "Wi-Fi", tint = tint, modifier = Modifier.size(22.dp))
        }
    }
}

/** Compact detection row: name, estimated distance, signal strength, bars. */
@Composable
fun SignalRow(signal: SignalUi, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KindIcon(signal.kind)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(signal.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    signal.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val est = signal.estimate
                    if (est != null) {
                        val prefix = if (est.confidence == Confidence.Low) "≈ ? " else "≈ "
                        Pill(
                            prefix + DistanceEstimator.formatMeters(est.meters),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            MaterialTheme.colorScheme.primary,
                        )
                    }
                    val c = signalColor(signal.rssi)
                    Pill("${signal.rssi} dBm", c.copy(alpha = 0.14f), c)
                    if (signal.gone) TonePill("gone", Tone.Neutral)
                }
            }
            SignalBars(signal.rssi)
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
