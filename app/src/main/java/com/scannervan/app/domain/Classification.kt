package com.scannervan.app.domain

import java.security.MessageDigest

enum class SignalClass(val label: String) {
    BleNamed("BLE · named"),
    BleAnonymous("BLE · anonymous"),
    Wifi24("Wi-Fi 2.4 GHz"),
    Wifi5("Wi-Fi 5 GHz"),
    Wifi6("Wi-Fi 6 GHz"),
    WifiOther("Wi-Fi"),
}

fun classify(o: Observation): SignalClass = when (o.kind) {
    SignalKind.BLE -> if (o.name != null || o.testBeaconId != null) SignalClass.BleNamed else SignalClass.BleAnonymous
    SignalKind.WIFI -> when (o.frequencyMhz) {
        null -> SignalClass.WifiOther
        in 2400..2500 -> SignalClass.Wifi24
        in 4900..5900 -> SignalClass.Wifi5
        in 5925..7125 -> SignalClass.Wifi6
        else -> SignalClass.WifiOther
    }
}

/** A few Bluetooth SIG company identifiers that are certain. The ID names a company, not a device. */
object CompanyIds {
    private val names = mapOf(
        0x0006 to "Microsoft",
        0x000F to "Broadcom",
        0x004C to "Apple",
        0x0059 to "Nordic Semiconductor",
        0x0075 to "Samsung Electronics",
        0x0087 to "Garmin",
        0x009E to "Bose",
        0x00E0 to "Google",
        0x012D to "Sony",
    )

    fun name(id: Int): String? = names[id]

    fun describe(id: Int): String {
        val hex = "0x" + id.toString(16).uppercase().padStart(4, '0')
        val n = name(id)
        return if (n != null) "$hex ($n)" else hex
    }
}

fun displayName(o: Observation): String =
    o.name
        ?: o.testBeaconId?.let { "SCANNER VAN test beacon $it" }
        ?: if (o.kind == SignalKind.BLE) "Unnamed BLE advertiser" else "Hidden network"

/** Last few characters of an address, enough to tell entries apart without showing everything. */
fun shortAddress(address: String?): String =
    if (address == null) "" else if (address.length <= 8) address else "…" + address.takeLast(8)

/**
 * BLE random resolvable private addresses have the two most significant bits of the first octet
 * set to 01. Such addresses change periodically, so one device can appear as several sources.
 * This is a heuristic: a public address can coincidentally look the same.
 */
fun looksLikeResolvablePrivate(address: String?): Boolean {
    if (address == null || address.length < 2) return false
    val first = address.substring(0, 2).toIntOrNull(16) ?: return false
    return (first and 0xC0) == 0x40
}

/** Deterministic value in [0,1) derived from a key (FNV-1a). Used for placement that implies no direction. */
fun stableUnit(key: String): Double {
    var h = -3750763034362895579L // FNV offset basis 0xcbf29ce484222325
    for (b in key.toByteArray(Charsets.UTF_8)) {
        h = h xor (b.toLong() and 0xFF)
        h *= 1099511628211L
    }
    return (h ushr 11).toDouble() / (1L shl 53).toDouble()
}

object Identifier {
    /** Salted one-way hash so stored records can be compared without storing full hardware addresses. */
    fun hashKey(key: String, salt: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest((salt + "|" + key).toByteArray(Charsets.UTF_8))
        val sb = StringBuilder()
        for (i in 0 until 8) sb.append(String.format("%02x", bytes[i].toInt() and 0xFF))
        return sb.toString()
    }
}
