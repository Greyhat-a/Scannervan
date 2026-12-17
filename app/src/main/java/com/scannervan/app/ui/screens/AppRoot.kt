
package com.scannervan.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scannervan.app.permissions.Permissions
import com.scannervan.app.ui.components.toast

enum class Destination(val label: String, val icon: ImageVector) {
    RADAR("Radar", Icons.Filled.TrackChanges),
    DETECTIONS("Detections", Icons.AutoMirrored.Filled.List),
    FIND("Find", Icons.Filled.MyLocation),
    SWEEP("Sweep", Icons.Filled.Visibility),
    SETTINGS("Settings", Icons.Filled.Settings),
}

@Composable
fun AppRoot(
    scannerVm: ScannerViewModel = hiltViewModel(),
    findVm: FindViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    var destination by rememberSaveable { mutableStateOf(Destination.RADAR) }
    val selected by scannerVm.selected.collectAsStateWithLifecycle()

    val radarScroll = rememberScrollState()
    val findScroll = rememberScrollState()
    val sweepScroll = rememberScrollState()
    val settingsScroll = rememberScrollState()
    val detectionsList = rememberLazyListState()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        scannerVm.setRequestingPermissions(false)
        if (Permissions.missing(context, Permissions.scan).isEmpty()) {
            scannerVm.start()
        } else {
            toast(context, "Scanning needs Bluetooth and Location permission. Use Settings to grant it.")
            scannerVm.stop()
        }
    }

    val requestStart: () -> Unit = {
        val missing = Permissions.missing(context, Permissions.scan)
        if (missing.isEmpty()) {
            scannerVm.start()
        } else {
            scannerVm.setRequestingPermissions(true)
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    val settings by scannerVm.settingsState.collectAsStateWithLifecycle()
    var askedOnce by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!askedOnce && settings.autoScan &&
            Permissions.missing(context, Permissions.scan).isNotEmpty()
        ) {
            askedOnce = true
            requestStart()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        scannerVm.onAppForeground()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        scannerVm.onAppBackground()
    }

    val onFind: () -> Unit = {
        val key = selected?.key
        if (key != null) {
            if (findVm.lock(key)) {
                scannerVm.clearSelection()
                destination = Destination.FIND
            } else {
                toast(context, "That signal cannot be located right now.")
            }
        }
    }

    Surface(
        Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val wide = maxWidth >= 600.dp
            val twoPane = maxWidth >= 900.dp

            val detailVisible = selected != null &&
                (destination == Destination.RADAR ||
                    destination == Destination.DETECTIONS)

            @Composable
            fun Content(modifier: Modifier) {
                Box(modifier) {
                    when (destination) {
                        Destination.RADAR ->
                            RadarScreen(onStartScan = requestStart, scroll = radarScroll)

                        Destination.DETECTIONS ->
                            DetectionsScreen(
                                onStartScan = requestStart,
                                listState = detectionsList
                            )

                        Destination.FIND ->
                            FindScreen(scroll = findScroll, onStartScan = requestStart)

                        Destination.SWEEP ->
                            SweepScreen(scroll = sweepScroll, onStartScan = requestStart)

                        Destination.SETTINGS ->
                            SettingsScreen(scroll = settingsScroll)
                    }
                }
            }

            @Composable
            fun Body(modifier: Modifier) {
                val sel = selected

                if (twoPane && detailVisible && sel != null) {
                    Row(modifier) {
                        Content(Modifier.weight(1f).fillMaxHeight())

                        Box(Modifier.width(380.dp).fillMaxHeight()) {
                            DetectionDetail(
                                signal = sel,
                                onClose = { scannerVm.clearSelection() },
                                onFind = onFind
                            )
                        }
                    }
                } else if (detailVisible && sel != null) {
                    BackHandler {
                        scannerVm.clearSelection()
                    }

                    DetectionDetail(
                        signal = sel,
                        onClose = { scannerVm.clearSelection() },
                        onFind = onFind,
                        modifier = modifier
                    )
                } else {
                    Content(modifier)
                }
            }

            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    NavigationRail {
                        for (d in Destination.entries) {
                            NavigationRailItem(
                                selected = destination == d,
                                onClick = {
                                    scannerVm.clearSelection()
                                    destination = d
                                },
                                icon = {
                                    Icon(d.icon, contentDescription = d.label)
                                },
                                label = { Text(d.label) }
                            )
                        }
                    }

                    Body(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                androidx.compose.foundation.layout.Column(
                    Modifier.fillMaxSize()
                ) {
                    Body(Modifier.weight(1f).fillMaxWidth())

                    NavigationBar {
                        for (d in Destination.entries) {
                            NavigationBarItem(
                                selected = destination == d,
                                onClick = {
                                    scannerVm.clearSelection()
                                    destination = d
                                },
                                icon = {
                                    Icon(d.icon, contentDescription = d.label)
                                },
                                label = { Text(d.label) }
                            )
                        }
                    }
                }
            }
        }
    }
}
