package com.scannervan.app.domain

enum class SignalKind { BLE, WIFI }

/** One raw observation from a real scanner callback. Never synthesized. */
data class Observation(
    val key: String,
    val kind: SignalKind,
    val name: String?,
    val address: String?,
    val rssi: Int,
    val timestampMs: Long,
    val serviceUuids: List<String> = emptyList(),
    val manufacturerIds: List<Int> = emptyList(),
    val txPowerLevel: Int? = null,
    val connectable: Boolean? = null,
    val likelyPrivateAddress: Boolean = false,
    val frequencyMhz: Int? = null,
    val channel: Int? = null,
    val channelWidthMhz: Int? = null,
    val capabilities: String? = null,
    val supportsRtt: Boolean? = null,
    /** Set when the advertisement is a SCANNER VAN operator test beacon. */
    val testBeaconId: String? = null,
)

/** Aggregated view of repeated observations sharing a key. */
data class TrackedSignal(
    val latest: Observation,
    val rssiHistory: List<Int>,
    val firstSeenMs: Long,
    /** Time of the newest observation as reported by the radio/OS (Wi-Fi: scan time). */
    val lastSeenMs: Long,
    /** Time this app last received the signal from the OS. Used for expiry. */
    val lastReceivedMs: Long,
    val count: Int,
)

enum class RadioStatus {
    Idle, Scanning, Unavailable, Disabled, LocationOff, PermissionDenied, Throttled, Error
}

enum class ScanPhase { Idle, RequestingPermissions, Scanning, Paused, Unavailable, Error }

data class ScannerState(
    val phase: ScanPhase = ScanPhase.Idle,
    val bluetooth: RadioStatus = RadioStatus.Idle,
    val wifi: RadioStatus = RadioStatus.Idle,
    val lastScanMs: Long? = null,
    val message: String? = null,
) {
    /** True only while at least one scanner coroutine is genuinely running. */
    val running: Boolean get() = phase == ScanPhase.Scanning
}
