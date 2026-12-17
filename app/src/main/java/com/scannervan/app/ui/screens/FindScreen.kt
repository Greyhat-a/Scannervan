package com.scannervan.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scannervan.app.beacon.BeaconAvailability
import com.scannervan.app.beacon.BeaconPower
import com.scannervan.app.beacon.BeaconRate
import com.scannervan.app.beacon.BeaconStatus
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.find.FindTrend
import com.scannervan.app.find.HomingConfig
import com.scannervan.app.find.HomingEngine
import com.scannervan.app.find.HomingVerdict
import com.scannervan.app.permissions.Permissions
import com.scannervan.app.ranging.RttState
import com.scannervan.app.signal.DistanceEstimator
import com.scannervan.app.ui.components.ChartPoint
import com.scannervan.app.ui.components.KeyValueRow
import com.scannervan.app.ui.components.RssiChart
import com.scannervan.app.ui.components.ScreenTitle
import com.scannervan.app.ui.components.SectionCard
import com.scannervan.app.ui.components.SignalRow
import com.scannervan.app.ui.components.Tone
import com.scannervan.app.ui.components.TonePill
import com.scannervan.app.ui.components.TintedPanel
import com.scannervan.app.ui.components.formatClock
import com.scannervan.app.ui.components.rememberNow
import com.scannervan.app.ui.components.toast
import com.scannervan.app.ui.components.toneColor
import java.util.Locale

private fun trendTone(t: FindTrend): Tone = when (t) {
    FindTrend.Stronger -> Tone.Good
    FindTrend.Weaker -> Tone.Warn
    FindTrend.Fluctuating -> Tone.Warn
    FindTrend.Lost -> Tone.Bad
    FindTrend.Steady -> Tone.Info
    FindTrend.Collecting -> Tone.Neutral
}

private fun dbm(v: Double?): String = if (v == null) "n/a" else String.format(Locale.US, "%.1f dBm", v)

@Composable
fun FindScreen(
    scroll: ScrollState,
    onStartScan: () -> Unit,
    findVm: FindViewModel = hiltViewModel(),
    scannerVm: ScannerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val ui by findVm.ui.collectAsStateWithLifecycle()
    val settings by findVm.settingsState.collectAsStateWithLifecycle()
    val signals by scannerVm.signals.collectAsStateWithLifecycle()
    val scanner by scannerVm.scanner.collectAsStateWithLifecycle()
    val beaconStatus by findVm.beaconStatus.collectAsStateWithLifecycle()
    val now by rememberNow()
    val target = ui.target

    Column(
        Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("Find", "Lock onto one signal and follow how its strength changes")

        if (target == null) {
            TintedPanel {
                Text("How Find works", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Pick a signal below. Find then watches only that signal, compares it with the starting baseline, and " +
                        "gives beeps, speech or vibration that follow the signal strength. " +
                        "Signal strength alone cannot tell you which way a transmitter is, so Find never claims a direction " +
                        "from a single reading. Walk, and watch the trend.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (!scanner.running) {
                SectionCard("Scanning is not running") {
                    Text(
                        "Start scanning so signals can be listed here.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = onStartScan) { Text("Start scanning") }
                }
            }
            SectionCard("Choose a signal to find") {
                if (signals.isEmpty()) {
                    Text(
                        if (scanner.running) "Nothing has been detected yet. Only real scan results are listed."
                        else "No signals to show.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column {
                        for (s in signals.take(20)) {
                            SignalRow(s, onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (!findVm.lock(s.key)) toast(context, "That signal is no longer being observed.")
                            })
                        }
                    }
                }
            }
        } else {
            // ----- Locked view -----
            SectionCard(null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Tracking", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(target.title, style = MaterialTheme.typography.titleMedium)
                        Text(target.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = { findVm.unlock() }) { Text("Stop tracking") }
                }
                if (!ui.scannerRunning) {
                    Text(
                        "Scanning is not running, so readings are not updating.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = toneColor(Tone.Warn),
                    )
                    Button(onClick = onStartScan) { Text("Start scanning") }
                }
                if (target.kind == SignalKind.WIFI) {
                    Text(
                        "Wi-Fi results only refresh about every ${settings.wifiIntervalSec} seconds because Android limits Wi-Fi scanning. " +
                            "Find works best on Bluetooth LE signals.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val a = ui.analysis
            SectionCard("Signal trend") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(dbm(a.currentRssi), style = MaterialTheme.typography.headlineMedium)
                    TonePill(a.trend.label, trendTone(a.trend))
                }
                KeyValueRow("Baseline", dbm(a.baselineRssi))
                val d = a.deltaDb
                KeyValueRow(
                    "Change from baseline",
                    if (d == null) "n/a" else String.format(Locale.US, "%+.1f dB", d),
                )
                KeyValueRow("Compared with baseline", a.vsBaseline.label)
                KeyValueRow("Readings", "${a.sampleCount}")
                KeyValueRow("Variation (last 8)", String.format(Locale.US, "±%.1f dB", a.stdDevDb))
                a.lastSampleMs?.let { KeyValueRow("Last reading", formatClock(it)) }
                RssiChart(
                    points = ui.samples.filter { now - it.timestampMs <= 60_000L }
                        .map { ChartPoint((it.timestampMs - now) / 1000.0, it.rssi.toDouble()) },
                    baseline = a.baselineRssi,
                    xMin = -60.0,
                    xMax = 0.0,
                    description = "Signal strength over the last minute",
                )
                Text(
                    "Last 60 seconds. The dashed line is the baseline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    findVm.resetBaseline()
                }) { Text("Reset baseline") }
            }

            SectionCard("Proximity") {
                val est = ui.estimate
                if (est == null) {
                    Text("Not enough readings yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("Estimated ≈ ${DistanceEstimator.formatMeters(est.meters)}", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Likely range ${DistanceEstimator.formatMeters(est.lowMeters)} to ${DistanceEstimator.formatMeters(est.highMeters)} · " +
                            "${est.band.label} · confidence ${est.confidence.label.lowercase()}.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Estimated from signal strength with " +
                            (if (est.userCalibrated) "your calibration" else "the default model") +
                            ". It is not a measurement.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (target.kind == SignalKind.WIFI) {
                    when (val r = ui.rtt) {
                        is RttState.Measured -> {
                            Text(
                                String.format(Locale.US, "Measured (Wi-Fi RTT): %.2f m ± %.2f m", r.distanceM, r.stdDevM),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "This is a genuine ranging measurement, separate from the estimate above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        is RttState.Ranging -> Text("Measuring with Wi-Fi RTT…", style = MaterialTheme.typography.bodySmall)
                        is RttState.Unsupported -> Text(
                            "Wi-Fi RTT: ${r.reason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        is RttState.Failed -> Text(
                            "Wi-Fi RTT: ${r.reason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        RttState.Idle -> if (!target.supportsRtt) {
                            Text(
                                "This access point does not advertise Wi-Fi RTT, so no measured distance is available.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            SectionCard("Audio and haptics") {
                SwitchRow("Beeps (faster when stronger)", settings.beepEnabled) { findVm.setBeep(it) }
                SwitchRow("Spoken announcements", settings.voiceEnabled) { findVm.setVoice(it) }
                SwitchRow("Vibration pulses", settings.vibrationEnabled, enabled = findVm.hasVibrator) { findVm.setVibration(it) }
                if (!findVm.hasVibrator) {
                    Text(
                        "This device has no vibration motor.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text("Beep volume", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = settings.beepVolume,
                    onValueChange = { findVm.setVolume(it) },
                    valueRange = 0f..1f,
                    enabled = settings.beepEnabled,
                )
                ui.lastSpoken?.let {
                    Text("Last announcement: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            HomingCard(
                ui = ui,
                onMark = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    findVm.markPosition()
                },
                onClear = { findVm.resetMarks() },
            )
        }

        BeaconCard(findVm, beaconStatus)
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun HomingCard(
    ui: com.scannervan.app.find.FindUiState,
    onMark: () -> Unit,
    onClear: () -> Unit,
) {
    val cfg = HomingConfig()
    SectionCard("Movement-assisted homing") {
        Text(
            "Compare readings after you deliberately move. Stand still for about five seconds, hold the tablet flat with its top edge " +
                "pointing the way you will walk, and tap Mark. Walk a few steps that way, stop, and Mark again. " +
                "A direction is only suggested after several clear, consistent comparisons.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!ui.hasHeadingSensor) {
            Text(
                "This device has no compass sensor, so marks cannot record a heading and no direction can be suggested.",
                style = MaterialTheme.typography.bodySmall,
                color = toneColor(Tone.Warn),
            )
        } else {
            val h = ui.headingDeg
            KeyValueRow(
                "Compass heading",
                if (h == null) "reading…" else String.format(Locale.US, "%03.0f° %s (magnetic)", h, HomingEngine.compassPoint(h.toDouble())),
            )
        }
        if (!ui.hasMotionSensor) {
            Text(
                "No motion sensor: movement between marks cannot be verified.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onMark, enabled = ui.analysis.sampleCount > 0) { Text("Mark position") }
            OutlinedButton(onClick = onClear, enabled = ui.marks.isNotEmpty()) { Text("Clear marks") }
        }
        if (ui.marks.isEmpty()) {
            Text("No marks yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ui.marks.takeLast(6).forEachIndexed { _, m ->
            val idx = ui.marks.indexOf(m) + 1
            val headingText = m.headingDeg?.let { String.format(Locale.US, "%03.0f° %s", it, HomingEngine.compassPoint(it)) } ?: "no heading"
            val moved = when {
                m.motionSinceLast == null -> "movement unverified"
                m.motionSinceLast >= cfg.minMotion -> "movement confirmed"
                else -> "little movement"
            }
            val reading = if (m.meanRssi == null) "no recent readings" else String.format(Locale.US, "%.1f dBm ±%.1f (%d readings)", m.meanRssi, m.stdDevDb, m.samples)
            Text(
                "#$idx · $headingText · $reading · $moved" + if (m.isUsable(cfg)) "" else " · not usable (too few or unstable readings)",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        when (val v = ui.verdict) {
            is HomingVerdict.NeedMoreMarks -> Text(
                "Mark at least two positions to compare.",
                style = MaterialTheme.typography.bodyMedium,
            )
            is HomingVerdict.Inconclusive -> {
                TonePill("Inconclusive", Tone.Warn)
                Text(v.reason, style = MaterialTheme.typography.bodyMedium)
            }
            is HomingVerdict.Promising -> {
                TonePill("Promising direction", Tone.Good)
                Text(
                    String.format(
                        Locale.US,
                        "The signal tended to strengthen toward %s (%.0f° magnetic) across %d clear comparisons. " +
                            "This is a hint, not a bearing. Keep checking as you move.",
                        HomingEngine.compassPoint(v.bearingDeg), v.bearingDeg, v.comparisons,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                DirectionArrow(v.bearingDeg, ui.headingDeg?.toDouble())
            }
        }
    }
}

@Composable
private fun DirectionArrow(bearingDeg: Double, headingDeg: Double?) {
    val color = MaterialTheme.colorScheme.primary
    val ring = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(120.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension / 2f - 4.dp.toPx()
            drawCircle(ring, r, c, style = Stroke(2.dp.toPx()))
            // Rotate relative to where the tablet is pointing now; fall back to north-up.
            val angle = (bearingDeg - (headingDeg ?: 0.0)).toFloat()
            rotate(angle, pivot = c) {
                val path = Path().apply {
                    moveTo(c.x, c.y - r * 0.8f)
                    lineTo(c.x + r * 0.28f, c.y + r * 0.1f)
                    lineTo(c.x, c.y - r * 0.05f)
                    lineTo(c.x - r * 0.28f, c.y + r * 0.1f)
                    close()
                }
                drawPath(path, color)
            }
        }
        Text(
            if (headingDeg == null) "Arrow is relative to north." else "Arrow is relative to where the tablet points now.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BeaconCard(vm: FindViewModel, status: BeaconStatus) {
    val context = LocalContext.current
    var rate by rememberSaveable { mutableStateOf(BeaconRate.Normal) }
    var power by rememberSaveable { mutableStateOf(BeaconPower.Medium) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) vm.startBeacon(rate, power) else toast(context, "Bluetooth advertise permission was not granted.")
    }
    val availability = vm.beaconAvailability()
    SectionCard("Test beacon") {
        Text(
            "Advertises a non-connectable test signal from this tablet so you can practise Find with a second device running SCANNER VAN. " +
                "It never connects to, probes or interrogates other devices.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        KeyValueRow("Beacon ID", vm.beaconId)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            when (status) {
                BeaconStatus.Advertising -> TonePill("Advertising", Tone.Good)
                BeaconStatus.Stopped -> TonePill("Stopped", Tone.Neutral)
                is BeaconStatus.Failed -> TonePill("Failed", Tone.Bad)
            }
        }
        if (status is BeaconStatus.Failed) {
            Text(status.message, style = MaterialTheme.typography.bodySmall, color = toneColor(Tone.Bad))
        }
        if (availability != BeaconAvailability.Ready && availability != BeaconAvailability.PermissionDenied) {
            Text(availability.message, style = MaterialTheme.typography.bodySmall, color = toneColor(Tone.Warn))
        }
        Text("Advertising rate", style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (r in BeaconRate.entries) {
                FilterChip(selected = rate == r, onClick = { rate = r }, label = { Text(r.label) })
            }
        }
        Text("Transmit power", style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in BeaconPower.entries) {
                FilterChip(selected = power == p, onClick = { power = p }, label = { Text(p.label) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status == BeaconStatus.Advertising) {
                OutlinedButton(onClick = { vm.stopBeacon() }) { Text("Stop advertising") }
            } else {
                Button(
                    onClick = {
                        if (Permissions.missing(context, Permissions.advertise).isEmpty()) vm.startBeacon(rate, power)
                        else launcher.launch(Permissions.advertise)
                    },
                    enabled = availability != BeaconAvailability.NoBle && availability != BeaconAvailability.NoAdvertiser,
                ) { Text("Start advertising") }
            }
        }
    }
}
