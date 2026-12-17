package com.scannervan.app.data

import com.scannervan.app.database.ObservationDao
import com.scannervan.app.database.ObservationEntity
import com.scannervan.app.domain.Identifier
import com.scannervan.app.domain.Observation
import com.scannervan.app.domain.shortAddress

/**
 * Turns live observations into stored samples. Samples are throttled so a chatty advertiser does
 * not flood the database, and identifiers are hashed or shortened before storage.
 */
class ObservationRecorder(
    private val dao: ObservationDao,
    private val salt: () -> String,
    private val minIntervalMs: Long = 5_000L,
    private val minChangeDb: Int = 6,
) {
    private val lock = Any()
    private val buffer = ArrayList<ObservationEntity>()
    private val last = HashMap<String, Pair<Long, Int>>()

    fun storedKey(o: Observation): String = Identifier.hashKey(o.key, salt())

    /** Returns true if the observation was accepted for storage. */
    fun offer(sessionId: Long, o: Observation, positionLabel: String?, nowMs: Long): Boolean {
        val key = storedKey(o)
        synchronized(lock) {
            val prev = last[key]
            if (prev != null) {
                val quiet = nowMs - prev.first < minIntervalMs
                val small = kotlin.math.abs(o.rssi - prev.second) < minChangeDb
                if (quiet && small) return false
            }
            last[key] = nowMs to o.rssi
            buffer.add(
                ObservationEntity(
                    sessionId = sessionId,
                    signalKey = key,
                    kind = o.kind.name,
                    name = o.name,
                    shortAddress = shortAddress(o.address),
                    rssi = o.rssi,
                    timestampMs = nowMs,
                    channel = o.channel,
                    frequencyMhz = o.frequencyMhz,
                    positionLabel = positionLabel,
                ),
            )
        }
        return true
    }

    suspend fun flush() {
        val batch = synchronized(lock) { ArrayList(buffer).also { buffer.clear() } }
        if (batch.isNotEmpty()) dao.insertAll(batch)
    }

    fun reset() {
        synchronized(lock) {
            buffer.clear()
            last.clear()
        }
    }
}
