package com.scannervan.app.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Insert
    suspend fun insert(session: ScanSessionEntity): Long

    @Update
    suspend fun update(session: ScanSessionEntity)

    @Query("SELECT * FROM scan_sessions ORDER BY startedAtMs DESC")
    fun observeAll(): Flow<List<ScanSessionEntity>>

    @Query("SELECT * FROM scan_sessions WHERE id = :id")
    suspend fun get(id: Long): ScanSessionEntity?

    @Query("SELECT * FROM scan_sessions WHERE id = :id")
    fun observe(id: Long): Flow<ScanSessionEntity?>

    @Query("UPDATE scan_sessions SET baselineSessionId = :baselineId WHERE id = :id")
    suspend fun setBaseline(id: Long, baselineId: Long?)

    @Query("UPDATE scan_sessions SET status = :status, endedAtMs = :endedAtMs WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, endedAtMs: Long?)

    @Query("UPDATE scan_sessions SET status = 'STOPPED', endedAtMs = startedAtMs WHERE status != 'STOPPED' AND endedAtMs IS NULL")
    suspend fun closeOrphans()

    @Query("DELETE FROM scan_sessions WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM scan_sessions WHERE startedAtMs < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long)

    @Query("DELETE FROM scan_sessions")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM scan_sessions")
    suspend fun count(): Int
}

@Dao
interface ObservationDao {
    @Insert
    suspend fun insertAll(items: List<ObservationEntity>)

    @Query(
        "SELECT signalKey AS signalKey, kind AS kind, MAX(name) AS name, MAX(timestampMs) AS lastSeenMs " +
            "FROM observations WHERE sessionId = :sessionId GROUP BY signalKey, kind",
    )
    suspend fun distinctSignals(sessionId: Long): List<ObservedSignalRow>

    @Query("SELECT COUNT(*) FROM observations")
    suspend fun count(): Int
}

@Dao
interface SweepRecordDao {
    @Insert
    suspend fun insert(record: SweepRecordEntity): Long

    @Query(
        "UPDATE sweep_records SET lastSeenMs = :lastSeenMs, sightings = :sightings, " +
            "strongestRssi = :strongestRssi, lastRssi = :lastRssi, positionLabel = :positionLabel, name = :name " +
            "WHERE id = :id",
    )
    suspend fun updateStats(
        id: Long,
        lastSeenMs: Long,
        sightings: Int,
        strongestRssi: Int,
        lastRssi: Int,
        positionLabel: String?,
        name: String?,
    )

    @Query("UPDATE sweep_records SET flagged = :flagged WHERE id = :id")
    suspend fun setFlagged(id: Long, flagged: Boolean)

    @Query("SELECT * FROM sweep_records WHERE sessionId = :sessionId ORDER BY firstSeenMs ASC")
    fun observeForSession(sessionId: Long): Flow<List<SweepRecordEntity>>

    @Query("SELECT * FROM sweep_records WHERE sessionId = :sessionId ORDER BY firstSeenMs ASC")
    suspend fun getForSession(sessionId: Long): List<SweepRecordEntity>

    @Query("SELECT COUNT(*) FROM sweep_records")
    suspend fun count(): Int
}

@Dao
interface NoteDao {
    @Insert
    suspend fun insert(note: InspectionNoteEntity): Long

    @Query("SELECT * FROM inspection_notes WHERE sessionId = :sessionId ORDER BY createdAtMs DESC")
    fun observeForSession(sessionId: Long): Flow<List<InspectionNoteEntity>>

    @Query("SELECT * FROM inspection_notes WHERE sessionId = :sessionId ORDER BY createdAtMs ASC")
    suspend fun getForSession(sessionId: Long): List<InspectionNoteEntity>

    @Query("DELETE FROM inspection_notes WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM inspection_notes")
    suspend fun count(): Int
}

@Dao
interface CalibrationDao {
    @Insert
    suspend fun insert(profile: CalibrationProfileEntity): Long

    @Query("SELECT * FROM calibration_profiles ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<CalibrationProfileEntity>>

    @Query("DELETE FROM calibration_profiles WHERE id = :id")
    suspend fun delete(id: Long)
}
