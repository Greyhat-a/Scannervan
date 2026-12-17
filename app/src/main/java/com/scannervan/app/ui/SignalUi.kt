package com.scannervan.app.ui

import com.scannervan.app.domain.Observation
import com.scannervan.app.domain.SignalClass
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.domain.TrackedSignal
import com.scannervan.app.domain.shortAddress
import com.scannervan.app.signal.DistanceEstimate

/** What the screens show for one observed signal. Built only from real scanner data. */
data class SignalUi(
    val key: String,
    val kind: SignalKind,
    val title: String,
    val subtitle: String,
    val signalClass: SignalClass,
    val rssi: Int,
    val estimate: DistanceEstimate?,
    val tracked: TrackedSignal,
    val gone: Boolean = false,
)

fun subtitleFor(o: Observation): String = when (o.kind) {
    SignalKind.BLE -> buildString {
        append("BLE")
        o.address?.let { append(" · ").append(shortAddress(it)) }
        if (o.likelyPrivateAddress) append(" · private address")
    }
    SignalKind.WIFI -> buildString {
        append("Wi-Fi")
        o.channel?.let { append(" · ch ").append(it) }
        o.frequencyMhz?.let { append(" · ").append(if (it < 3000) "2.4 GHz" else if (it < 5900) "5 GHz" else "6 GHz") }
    }
}
