package com.scannervan.app.sweep

import com.scannervan.app.data.ObservationRecorder
import com.scannervan.app.data.SessionRepository
import com.scannervan.app.data.SettingsRepository
import com.scannervan.app.data.SweepRepository
import com.scannervan.app.database.ObservationDao
import com.scannervan.app.database.SessionStatus
import com.scannervan.app.database.SessionType
import com.scannervan.app.database.SweepRecordEntity
import com.scannervan.app.domain.Observation
import com.scannervan.app.domain.ScanCoordinator
import com.scannervan.app.domain.shortAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

enum class SweepStatus { Idle, Running, Paused }

data class SweepLiveState(
    val status: SweepStatus = SweepStatus.Idle,
    val sessionId: Long? = null,
    val name: String = "",
    val startedAtMs: Long = 0L,
    val positionLabel: String? = null,
    val signalCount: Int = 0,
    val error: String? = null,
)

/** Runs an operator-started inspection: records timestamped observations and per-signal totals. */
@Singleton
class SweepController @Inject constructor(
    private val coordinator: ScanCoordinator,
    private val sessions: SessionRepository,
    private val sweepRepo: SweepRepository,
    private val settings: SettingsRepository,
    observationDao: ObservationDao,
) {
    private class Live(
        val key: String,
        val kind: String,
        var name: String?,
        val shortAddr: String?,
        val firstSeen: Long,
        var lastSeen: Long,
        var sightings: Int,
        var strongest: Int,
        var last: Int,
        var position: String?,
    ) {
        var id: Long = 0
        var inserted = false
        var dirty = true
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val recorder = ObservationRecorder(observationDao, { settings.current.installSalt })
    private val live = LinkedHashMap<String, Live>()
    private val flushMutex = Mutex()
    private var job: Job? = null

    private val _state = MutableStateFlow(SweepLiveState())
    val state: StateFlow<SweepLiveState> = _state.asStateFlow()

    val isRecording: Boolean get() = _state.value.status == SweepStatus.Running

    /** Starts scanning if needed, then a new sweep. Returns false if no radio can scan. */
    fun start(name: String, baselineSessionId: Long?): Boolean {
        if (_state.value.status != SweepStatus.Idle) return false
        if (!coordinator.state.value.running && !coordinator.start()) return false
        val now = System.currentTimeMillis()
        val label = name.trim().ifEmpty { "Sweep" }
        synchronized(live) { live.clear() }
        recorder.reset()
        _state.value = SweepLiveState(status = SweepStatus.Running, name = label, startedAtMs = now)
        job = scope.launch {
            val id = try {
                sessions.create(SessionType.SWEEP, label, now, baselineSessionId)
            } catch (e: Exception) {
                _state.value = SweepLiveState(error = "Could not create the sweep record.")
                return@launch
            }
            _state.update { it.copy(sessionId = id) }
            val flusher = launch {
                while (isActive) {
                    delay(FLUSH_MS)
                    flush(id)
                }
            }
            try {
                coordinator.observations.collect { handle(it) }
            } finally {
                flusher.cancel()
            }
        }
        return true
    }

    fun pause() {
        val id = _state.value.sessionId ?: return
        if (_state.value.status != SweepStatus.Running) return
        _state.update { it.copy(status = SweepStatus.Paused) }
        scope.launch { sessions.setStatus(id, SessionStatus.PAUSED, null) }
    }

    fun resume() {
        val id = _state.value.sessionId ?: return
        if (_state.value.status != SweepStatus.Paused) return
        _state.update { it.copy(status = SweepStatus.Running) }
        scope.launch { sessions.setStatus(id, SessionStatus.RUNNING, null) }
    }

    fun stop() {
        val st = _state.value
        if (st.status == SweepStatus.Idle) return
        val id = st.sessionId
        job?.cancel()
        job = null
        _state.value = SweepLiveState()
        if (id != null) {
            scope.launch {
                flush(id)
                sessions.setStatus(id, SessionStatus.STOPPED, System.currentTimeMillis())
                synchronized(live) { live.clear() }
            }
        }
    }

    fun setPosition(label: String) {
        val st = _state.value
        val id = st.sessionId ?: return
        val clean = label.trim()
        if (clean.isEmpty()) return
        _state.update { it.copy(positionLabel = clean) }
        scope.launch { sweepRepo.addNote(id, null, clean, true, System.currentTimeMillis(), clean) }
    }

    fun addNote(sessionId: Long, text: String, signalKey: String?) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val position = _state.value.positionLabel
        scope.launch { sweepRepo.addNote(sessionId, signalKey, clean, false, System.currentTimeMillis(), position) }
    }

    fun setFlagged(recordId: Long, flagged: Boolean) {
        scope.launch { sweepRepo.setFlagged(recordId, flagged) }
    }

    fun deleteNote(noteId: Long) {
        scope.launch { sweepRepo.deleteNote(noteId) }
    }

    private fun handle(o: Observation) {
        val st = _state.value
        if (st.status != SweepStatus.Running) return
        val sid = st.sessionId ?: return
        val now = System.currentTimeMillis()
        val key = recorder.storedKey(o)
        val count = synchronized(live) {
            val r = live.getOrPut(key) {
                Live(key, o.kind.name, o.name, shortAddress(o.address), now, now, 0, o.rssi, o.rssi, st.positionLabel)
            }
            r.lastSeen = now
            r.sightings += 1
            r.last = o.rssi
            if (o.name != null) r.name = o.name
            if (o.rssi > r.strongest) {
                r.strongest = o.rssi
                r.position = st.positionLabel
            }
            r.dirty = true
            live.size
        }
        recorder.offer(sid, o, st.positionLabel, now)
        if (_state.value.signalCount != count) _state.update { it.copy(signalCount = count) }
    }

    private suspend fun flush(sessionId: Long) {
        flushMutex.withLock {
            class Snap(val live: Live, val strongest: Int, val last: Int, val sightings: Int, val lastSeen: Long, val position: String?, val name: String?)
            val snaps = ArrayList<Snap>()
            synchronized(live) {
                for (r in live.values) {
                    if (r.dirty) {
                        r.dirty = false
                        snaps.add(Snap(r, r.strongest, r.last, r.sightings, r.lastSeen, r.position, r.name))
                    }
                }
            }
            for (s in snaps) {
                val r = s.live
                if (!r.inserted) {
                    r.id = sweepRepo.insertRecord(
                        SweepRecordEntity(
                            sessionId = sessionId,
                            signalKey = r.key,
                            kind = r.kind,
                            name = s.name,
                            shortAddress = r.shortAddr,
                            firstSeenMs = r.firstSeen,
                            lastSeenMs = s.lastSeen,
                            sightings = s.sightings,
                            strongestRssi = s.strongest,
                            lastRssi = s.last,
                            positionLabel = s.position,
                        ),
                    )
                    r.inserted = true
                } else {
                    sweepRepo.updateStats(r.id, s.lastSeen, s.sightings, s.strongest, s.last, s.position, s.name)
                }
            }
            recorder.flush()
        }
    }

    private companion object {
        const val FLUSH_MS = 2_000L
    }
}
