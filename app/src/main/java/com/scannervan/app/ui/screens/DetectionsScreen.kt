package com.scannervan.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scannervan.app.domain.ScanPhase
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.ui.components.EmptyState
import com.scannervan.app.ui.components.ScanStatusPanel
import com.scannervan.app.ui.components.ScreenTitle
import com.scannervan.app.ui.components.SignalRow

private enum class SortMode(val label: String) {
    Strongest("Strongest"),
    Nearest("Nearest"),
    Recent("Recently seen"),
    Name("Name"),
}

private enum class KindFilter(val label: String) { All("All"), Ble("Bluetooth LE"), Wifi("Wi-Fi") }

@Composable
fun DetectionsScreen(
    onStartScan: () -> Unit,
    listState: LazyListState,
    vm: ScannerViewModel = hiltViewModel(),
) {
    val signals by vm.signals.collectAsStateWithLifecycle()
    val state by vm.scanner.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(KindFilter.All) }
    var sort by rememberSaveable { mutableStateOf(SortMode.Strongest) }
    var query by rememberSaveable { mutableStateOf("") }

    val shown = signals
        .filter {
            when (filter) {
                KindFilter.All -> true
                KindFilter.Ble -> it.kind == SignalKind.BLE
                KindFilter.Wifi -> it.kind == SignalKind.WIFI
            }
        }
        .filter {
            val q = query.trim()
            q.isEmpty() || it.title.contains(q, ignoreCase = true) || it.subtitle.contains(q, ignoreCase = true) ||
                it.signalClass.label.contains(q, ignoreCase = true)
        }
        .let { list ->
            when (sort) {
                SortMode.Strongest -> list.sortedByDescending { it.rssi }
                SortMode.Nearest -> list.sortedBy { it.estimate?.meters ?: Double.MAX_VALUE }
                SortMode.Recent -> list.sortedByDescending { it.tracked.lastReceivedMs }
                SortMode.Name -> list.sortedBy { it.title.lowercase() }
            }
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        item { ScreenTitle("Detections", "${signals.size} signals observed right now") }
        item {
            Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ScanStatusPanel(
                    state = state,
                    signalCount = signals.size,
                    onStart = onStartScan,
                    onPause = vm::pause,
                    onResume = vm::resume,
                    onStop = vm::stop,
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search name, address or class") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (f in KindFilter.entries) {
                        FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in SortMode.entries) {
                        FilterChip(selected = sort == m, onClick = { sort = m }, label = { Text(m.label) })
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "Distances are estimates from signal strength.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = vm::clear, enabled = signals.isNotEmpty()) { Text("Clear list") }
                }
            }
        }
        if (shown.isEmpty()) {
            item {
                if (signals.isEmpty()) {
                    EmptyState(
                        title = if (state.phase == ScanPhase.Scanning) "Nothing detected yet" else "Not scanning",
                        body = if (state.phase == ScanPhase.Scanning) {
                            "Scanning is active but no signals have been reported. Nothing is shown unless a real scan returns it."
                        } else {
                            "Start scanning to look for nearby Bluetooth LE advertisers and Wi-Fi access points."
                        },
                    )
                } else {
                    EmptyState("No matches", "No observed signal matches the current filter or search.")
                }
            }
        } else {
            items(shown, key = { it.key }) { s ->
                SignalRow(s, onClick = { vm.select(s.key) })
            }
        }
        item { Column(Modifier.padding(bottom = 24.dp)) {} }
    }
}
