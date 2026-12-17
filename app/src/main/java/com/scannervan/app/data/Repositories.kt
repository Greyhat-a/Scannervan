package com.scannervan.app.data

import com.scannervan.app.database.CalibrationDao
import com.scannervan.app.database.CalibrationProfileEntity
import com.scannervan.app.database.InspectionNoteEntity
import com.scannervan.app.database.NoteDao
import com.scannervan.app.database.NoteType
import com.scannervan.app.database.ObservationDao
import com.scannervan.app.database.ObservedSignalRow
import com.scannervan.app.database.ScanSessionEntity
import com.scannervan.app.database.SessionDao
import com.scannervan.app.database.SessionStatus
import com.scannervan.app.database.SweepRecordDao
import com.scannervan.app.database.SweepRecordEntity
import com.scannervan.app.sweep.CompareSignal
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

data class StorageStats(val sessions: Int, val observations: Int, val sweepRecords: Int, val notes: Int)

@Singleton
class SessionRepository @Inject constructor(
    private val sessions: SessionDao,
    private val observations: ObservationDao,
    private val records: SweepRecordDao,
    private val notes: NoteDao,
) {
    val allSessions: Flow<List<ScanSessionEntity>> = sessions.observeAll()

    fun observe(id: Long): Flow<ScanSessionEntity?> = sessions.observe(id)

    suspend fun create(type: String, name: String, nowMs: Long, baselineId: Long? = null): Long =
        sessions.insert(
            ScanSessionEntity(
                type = type, name = name, startedAtMs = nowMs, status = SessionStatus.RUNNING,
                baselineSessionId = baselineId,
            ),
        )

    suspend fun get(id: Long): ScanSessionEntity? = sessions.get(id)

    suspend fun setStatus(id: Long, status: String, endedAtMs: Long?) = sessions.setStatus(id, status, endedAtMs)

    suspend fun setBaseline(id: Long, baselineId: Long?) = sessions.setBaseline(id, baselineId)

    suspend fun delete(id: Long) = sessions.delete(id)

    /** Sessions left RUNNING by a crash or force-stop are closed on the next start. */
    suspend fun closeOrphans() = sessions.closeOrphans()

    suspend fun baselineSignals(sessionId: Long): List<CompareSignal> =
        observations.distinctSignals(sessionId).map { it.toCompare() }

    suspend fun purgeOlderThanDays(days: Int, nowMs: Long) {
        if (days > 0) sessions.deleteOlderThan(nowMs - days * 86_400_000L)
    }

    suspend fun clearAll() = sessions.deleteAll()

    suspend fun stats(): StorageStats =
        StorageStats(sessions.count(), observations.count(), records.count(), notes.count())

    private fun ObservedSignalRow.toCompare() = CompareSignal(signalKey, kind, name, lastSeenMs)
}

@Singleton
class SweepRepository @Inject constructor(
    private val records: SweepRecordDao,
    private val notes: NoteDao,
) {
    fun observeRecords(sessionId: Long): Flow<List<SweepRecordEntity>> = records.observeForSession(sessionId)
    fun observeNotes(sessionId: Long): Flow<List<InspectionNoteEntity>> = notes.observeForSession(sessionId)

    suspend fun getRecords(sessionId: Long): List<SweepRecordEntity> = records.getForSession(sessionId)
    suspend fun getNotes(sessionId: Long): List<InspectionNoteEntity> = notes.getForSession(sessionId)

    suspend fun insertRecord(r: SweepRecordEntity): Long = records.insert(r)

    suspend fun updateStats(
        id: Long, lastSeenMs: Long, sightings: Int, strongest: Int, last: Int, position: String?, name: String?,
    ) = records.updateStats(id, lastSeenMs, sightings, strongest, last, position, name)

    suspend fun setFlagged(id: Long, flagged: Boolean) = records.setFlagged(id, flagged)

    suspend fun addNote(sessionId: Long, signalKey: String?, text: String, isPosition: Boolean, nowMs: Long, position: String?) {
        notes.insert(
            InspectionNoteEntity(
                sessionId = sessionId,
                signalKey = signalKey,
                text = text,
                type = if (isPosition) NoteType.POSITION else NoteType.NOTE,
                createdAtMs = nowMs,
                positionLabel = position,
            ),
        )
    }

    suspend fun deleteNote(id: Long) = notes.delete(id)
}

@Singleton
class CalibrationRepository @Inject constructor(
    private val dao: CalibrationDao,
) {
    val profiles: Flow<List<CalibrationProfileEntity>> = dao.observeAll()

    suspend fun save(profile: CalibrationProfileEntity): Long = dao.insert(profile)

    suspend fun delete(id: Long) = dao.delete(id)
}
