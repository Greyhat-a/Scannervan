package com.scannervan.app.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object SessionType {
    const val SCAN = "SCAN"
    const val SWEEP = "SWEEP"
}

object SessionStatus {
    const val RUNNING = "RUNNING"
    const val PAUSED = "PAUSED"
    const val STOPPED = "STOPPED"
}

object NoteType {
    const val NOTE = "NOTE"
    const val POSITION = "POSITION"
}

/** A scan session (automatic log) or a sweep session (operator-started inspection). */
@Entity(tableName = "scan_sessions")
data class ScanSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val name: String,
    val startedAtMs: Long,
    val endedAtMs: Long? = null,
    val status: String,
    val baselineSessionId: Long? = null,
)

/**
 * A throttled sample of one signal. [signalKey] is a salted hash, not the hardware address, and
 * [shortAddress] only keeps the last few characters.
 */
@Entity(
    tableName = "observations",
    foreignKeys = [
        ForeignKey(
            entity = ScanSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId", "signalKey"])],
)
data class ObservationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val signalKey: String,
    val kind: String,
    val name: String?,
    val shortAddress: String?,
    val rssi: Int,
    val timestampMs: Long,
    val channel: Int?,
    val frequencyMhz: Int?,
    val positionLabel: String?,
)

/** One row per distinct signal in a sweep, with running totals. */
@Entity(
    tableName = "sweep_records",
    foreignKeys = [
        ForeignKey(
            entity = ScanSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId", "signalKey"], unique = true)],
)
data class SweepRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val signalKey: String,
    val kind: String,
    val name: String?,
    val shortAddress: String?,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val sightings: Int,
    val strongestRssi: Int,
    val lastRssi: Int,
    val positionLabel: String?,
    val flagged: Boolean = false,
)

@Entity(
    tableName = "inspection_notes",
    foreignKeys = [
        ForeignKey(
            entity = ScanSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId"])],
)
data class InspectionNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val signalKey: String?,
    val text: String,
    val type: String,
    val createdAtMs: Long,
    val positionLabel: String?,
)

@Entity(tableName = "calibration_profiles")
data class CalibrationProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: String,
    val rssiAt1m: Double,
    val pathLossExponent: Double,
    val knownDistanceM: Double?,
    val createdAtMs: Long,
)

/** Result row for baseline comparison. */
data class ObservedSignalRow(
    val signalKey: String,
    val kind: String,
    val name: String?,
    val lastSeenMs: Long,
)
