package com.scannervan.app.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scannervan.app.database.NoteType
import com.scannervan.app.database.ScanSessionEntity
import com.scannervan.app.database.SweepRecordEntity
import com.scannervan.app.sweep.BaselineMatch
import com.scannervan.app.sweep.SweepStatus
import com.scannervan.app.ui.components.EmptyState
import com.scannervan.app.ui.components.KindIcon
import com.scannervan.app.ui.components.ScreenTitle
import com.scannervan.app.ui.components.SectionCard
import com.scannervan.app.ui.components.TintedPanel
import com.scannervan.app.ui.components.Tone
import com.scannervan.app.ui.components.TonePill
import com.scannervan.app.ui.components.formatClock
import com.scannervan.app.ui.components.formatDateTime
import com.scannervan.app.ui.components.formatElapsed
import com.scannervan.app.ui.components.rememberNow
import com.scannervan.app.ui.components.relativeTime
import com.scannervan.app.ui.components.toast
import com.scannervan.app.domain.SignalKind

@Composable
fun SweepScreen(
    scroll: ScrollState,
    onStartScan: () -> Unit,
    vm: SweepViewModel = hiltViewModel(),
    scannerVm: ScannerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val live by vm.live.collectAsStateWithLifecycle()
    val scanner by scannerVm.scanner.collectAsStateWithLifecycle()
    val sessions by vm.sessionList.collectAsStateWithLifecycle()
    val viewedId by vm.viewedId.collectAsStateWithLifecycle()
    val viewed by vm.viewedSession.collectAsStateWithLifecycle()
    val records by vm.records.collectAsStateWithLifecycle()
    val notes by vm.notes.collectAsStateWithLifecycle()
    val comparison by vm.comparison.collectAsStateWithLifecycle()
    val now by rememberNow()

    var newName by rememberSaveable { mutableStateOf("") }
    var baselineChoice by rememberSaveable { mutableStateOf<Long?>(null) }
    var showBaselineDialog by rememberSaveable { mutableStateOf(false) }
    var positionText by rememberSaveable { mutableStateOf("") }
    var noteText by rememberSaveable { mutableStateOf("") }
    var confirmDelete by rememberSaveable { mutableStateOf<Long?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) vm.writeReport(uri)
    }
    LaunchedEffect(Unit) {
        vm.messages.collect { toast(context, it) }
    }

    val isLive = live.sessionId != null && live.sessionId == viewedId
    val baselineName = sessions.firstOrNull { it.id == viewed?.baselineSessionId }?.name
    val entryByKey = comparison.associateBy { it.key }

    Column(
        Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("Sweep", "Offline wireless inspection with a record you can export")

        // ---------- Start / live controls ----------
        if (live.status == SweepStatus.Idle) {
            SectionCard("Start an inspection") {
                Text(
                    "A sweep records which Bluetooth LE and Wi-Fi signals your tablet observes while you walk the area, with timestamps and the positions you note. " +
                        "It only lists what the radios report. A signal appearing is not a finding that anything is wrong.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Name (for example, Meeting room A)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val candidates = vm.baselineCandidates(sessions, null)
                val chosen = candidates.firstOrNull { it.id == baselineChoice }
                Text(
                    "Baseline: " + (chosen?.let { "${it.name} (${formatDateTime(it.startedAtMs)})" } ?: "none"),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showBaselineDialog = true }, enabled = candidates.isNotEmpty()) {
                        Text("Choose baseline")
                    }
                    if (chosen != null) TextButton(onClick = { baselineChoice = null }) { Text("No baseline") }
                }
                if (candidates.isEmpty()) {
                    Text(
                        "No earlier sessions yet. After you finish a sweep, it can be used as the baseline for the next one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (!vm.start(newName, baselineChoice)) {
                        toast(context, "Scanning could not start. Check permissions and radios on the Radar tab.")
                        onStartScan()
                    } else {
                        newName = ""
                    }
                }) { Text("Start inspection") }
            }
        } else {
            SectionCard(null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(live.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Elapsed ${formatElapsed(now - live.startedAtMs)} · ${live.signalCount} signals recorded",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TonePill(
                        if (live.status == SweepStatus.Running) "Recording" else "Paused",
                        if (live.status == SweepStatus.Running) Tone.Good else Tone.Warn,
                    )
                }
                if (!scanner.running) {
                    Text(
                        "The scanner is not running, so no new observations are being recorded.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Button(onClick = onStartScan) { Text("Start scanning") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (live.status == SweepStatus.Running) {
                        Button(onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); vm.pause() }) { Text("Pause") }
                    } else {
                        Button(onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); vm.resume() }) { Text("Resume") }
                    }
                    OutlinedButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); vm.stop() }) { Text("Stop and save") }
                }
                live.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
            SectionCard("Approximate position") {
                Text(
                    "Type where you are, then tap Set. Observations from now on are labelled with it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Current: ${live.positionLabel ?: "not set"}", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = positionText,
                    onValueChange = { positionText = it },
                    label = { Text("For example, near the window") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = {
                    vm.setPosition(positionText)
                    positionText = ""
                }, enabled = positionText.isNotBlank()) { Text("Set position") }
            }
        }

        // ---------- Viewed session ----------
        val v = viewed
        if (v != null) {
            SectionCard(if (isLive) "Live results" else "Session: ${v.name}") {
                Text(
                    "Started ${formatDateTime(v.startedAtMs)}" + (v.endedAtMs?.let { " · ended ${formatDateTime(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Baseline: ${baselineName ?: "none"}", style = MaterialTheme.typography.bodyMedium)
                val candidates = vm.baselineCandidates(sessions, v.id)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showBaselineDialog = true }, enabled = candidates.isNotEmpty()) { Text("Compare with…") }
                    if (v.baselineSessionId != null) TextButton(onClick = { vm.setBaseline(null) }) { Text("Remove baseline") }
                }
                if (v.baselineSessionId != null) {
                    val newCount = comparison.count { it.match == BaselineMatch.NewSinceBaseline }
                    val missing = comparison.count { it.match == BaselineMatch.MissingFromCurrent }
                    Text(
                        "$newCount new since baseline · $missing in the baseline but not seen here.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Bluetooth addresses can rotate, so some \"new\" Bluetooth entries may be the same device. Wi-Fi entries compare more reliably.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        vm.prepareReport { _, fileName -> saveLauncher.launch(fileName) }
                    }) { Text("Save report") }
                    OutlinedButton(onClick = {
                        vm.prepareReport { text, _ ->
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "SCANNER VAN report: ${v.name}")
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(Intent.createChooser(send, "Share report"))
                        }
                    }) { Text("Share") }
                }
                if (!isLive) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { vm.closeViewed() }) { Text("Close") }
                        TextButton(onClick = { confirmDelete = v.id }) { Text("Delete this session") }
                    }
                }
            }

            SectionCard("Signals recorded (${records.size})") {
                if (records.isEmpty()) {
                    Text(
                        if (isLive) "Nothing recorded yet. Observations appear here as the scanner reports them."
                        else "This session recorded no signals.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                for (r in records) {
                    RecordRow(
                        r = r,
                        match = entryByKey[r.signalKey]?.match,
                        active = isLive && entryByKey[r.signalKey]?.active == true,
                        showActivity = isLive,
                        now = now,
                        onFlag = { vm.setFlagged(r.id, !r.flagged) },
                    )
                }
                val missing = comparison.filter { it.match == BaselineMatch.MissingFromCurrent }
                if (missing.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("In the baseline but not seen here", style = MaterialTheme.typography.titleSmall)
                    for (m in missing) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KindIcon(if (m.kind == SignalKind.BLE.name) SignalKind.BLE else SignalKind.WIFI)
                            Text(m.name ?: "(no name)", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            SectionCard("Notes and positions") {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Add an inspection note") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = {
                    vm.addNote(noteText, null)
                    noteText = ""
                }, enabled = noteText.isNotBlank()) { Text("Add note") }
                if (notes.isEmpty()) {
                    Text("No notes yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                for (n in notes) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                (if (n.type == NoteType.POSITION) "Position: " else "") + n.text,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                formatClock(n.createdAtMs) + (n.positionLabel?.let { " · at $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { vm.deleteNote(n.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete note")
                        }
                    }
                }
            }
        }

        // ---------- History ----------
        SectionCard("Past sessions") {
            val list = sessions.filter { it.id != viewedId }
            if (list.isEmpty()) {
                EmptyState("No stored sessions", "Finished sweeps and logged scans appear here, so they can be reviewed, exported or used as a baseline.")
            }
            for (s in list.take(30)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            (if (isSweepSession(s)) "Sweep" else "Scan log") + " · " + formatDateTime(s.startedAtMs) + " · " + s.status.lowercase(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isSweepSession(s)) TextButton(onClick = { vm.open(s.id) }) { Text("Open") }
                    IconButton(onClick = { confirmDelete = s.id }) { Icon(Icons.Filled.Delete, contentDescription = "Delete session") }
                }
            }
        }
    }

    if (showBaselineDialog) {
        val excludeId = if (live.status == SweepStatus.Idle) null else viewedId
        val candidates = vm.baselineCandidates(sessions, excludeId ?: viewed?.id)
        AlertDialog(
            onDismissRequest = { showBaselineDialog = false },
            title = { Text("Choose a baseline") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (candidates.isEmpty()) Text("No finished sessions available.")
                    for (c in candidates.take(12)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = (if (live.status == SweepStatus.Idle && viewed == null) baselineChoice else viewed?.baselineSessionId) == c.id,
                                onClick = {
                                    if (viewed != null) vm.setBaseline(c.id) else baselineChoice = c.id
                                    showBaselineDialog = false
                                },
                            )
                            Column {
                                Text(c.name, style = MaterialTheme.typography.bodyMedium)
                                Text(formatDateTime(c.startedAtMs), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBaselineDialog = false }) { Text("Close") } },
        )
    }

    val del = confirmDelete
    if (del != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete this session?") },
            text = { Text("Its recorded signals and notes are removed from this device. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteSession(del)
                    confirmDelete = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

private fun isSweepSession(s: ScanSessionEntity) = s.type == "SWEEP"

@Composable
private fun RecordRow(
    r: SweepRecordEntity,
    match: BaselineMatch?,
    active: Boolean,
    showActivity: Boolean,
    now: Long,
    onFlag: () -> Unit,
) {
    val kind = if (r.kind == SignalKind.BLE.name) SignalKind.BLE else SignalKind.WIFI
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KindIcon(kind)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(r.name ?: "(no name) ${r.shortAddress ?: ""}".trim(), style = MaterialTheme.typography.titleSmall)
                Text(
                    "${r.sightings} sightings · strongest ${r.strongestRssi} dBm" + (r.positionLabel?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "First ${formatClock(r.firstSeenMs)} · last ${formatClock(r.lastSeenMs)}" +
                        if (showActivity) " (${relativeTime(now, r.lastSeenMs)})" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (match) {
                        BaselineMatch.NewSinceBaseline -> TonePill("New since baseline", Tone.Info)
                        BaselineMatch.Matched -> TonePill("In baseline", Tone.Neutral)
                        else -> {}
                    }
                    if (showActivity && !active) TonePill("No longer seen", Tone.Neutral)
                    if (r.flagged) TonePill("Marked for inspection", Tone.Warn)
                }
            }
            TextButton(onClick = onFlag) {
                Icon(Icons.Filled.Flag, contentDescription = null)
                Text(if (r.flagged) " Unmark" else " Mark")
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
