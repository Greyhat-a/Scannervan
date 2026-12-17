package com.scannervan.app.domain

import kotlinx.coroutines.flow.Flow

enum class BleScanMode { LowPower, Balanced, LowLatency }

sealed interface BleEvent {
    data class Result(val observation: Observation) : BleEvent
    data class Failed(val errorCode: Int) : BleEvent
}

sealed interface WifiEvent {
    data class Results(val observations: List<Observation>) : WifiEvent

    /** Android refused startScan() (throttling). Cached results may still be delivered. */
    data object Throttled : WifiEvent
}

/** Abstraction over the Android BLE scanner so the engine can be unit tested. */
interface BleSource {
    /** Idle means "ready to scan". Anything else explains why scanning cannot run. */
    fun availability(): RadioStatus
    fun events(mode: BleScanMode): Flow<BleEvent>
}

interface WifiSource {
    fun availability(): RadioStatus
    fun events(intervalMs: Long): Flow<WifiEvent>
}

data class ScanConfig(
    val bleMode: BleScanMode = BleScanMode.Balanced,
    val wifiIntervalMs: Long = 30_000L,
    val bleExpiryMs: Long = 30_000L,
    val wifiExpiryMs: Long = 150_000L,
    val historySize: Int = 60,
    val flushMs: Long = 500L,
    val recheckEveryTicks: Int = 4,
    val retryBackoffMs: Long = 5_000L,
)
