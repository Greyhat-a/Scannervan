package com.scannervan.app.data

import com.scannervan.app.database.ObservationDao
import com.scannervan.app.database.SessionStatus
import com.scannervan.app.database.SessionType
import com.scannervan.app.domain.ScanCoordinator
import com.scannervan.app.sweep.SweepController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores a throttled log of what each scanning run actually observed, so it can be used as a
 * baseline later. Controlled by the "Log scans" setting. Does nothing while a sweep is recording.
 */
@Singleton
class ScanLogger @Inject constructor(
    private val coordinator: ScanCoordinator,
    private val sessions: SessionRepository,
    observationDao: ObservationDao,
    private val settings: SettingsRepository,
    private val sweep: SweepController,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val recorder = ObservationRecorder(observationDao, { settings.current.installSalt })
    private var sessionId: Long? = null
    private var accepted = 0
    private var obsJob: Job? = null
    private var flushJob: Job? = null

    init {
        scope.launch {
            coordinator.state.map { it.running }.distinctUntilChanged().collect { running ->
                if (running) begin() else end()
            }
        }
    }

    private suspend fun begin() {
        if (!settings.current.logScans) return
        val now = System.currentTimeMillis()
        val name = "Scan " + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(now))
        val id = try {
            sessions.create(SessionType.SCAN, name, now)
        } catch (_: Exception) {
            return
        }
        sessionId = id
        accepted = 0
        recorder.reset()
        obsJob = scope.launch {
            coordinator.observations.collect { o ->
                if (sweep.isRecording) return@collect
                if (recorder.offer(id, o, null, System.currentTimeMillis())) accepted++
            }
        }
        flushJob = scope.launch {
            while (isActive) {
                delay(3_000)
                recorder.flush()
            }
        }
    }

    private suspend fun end() {
        obsJob?.cancel()
        flushJob?.cancel()
        obsJob = null
        flushJob = null
        val id = sessionId ?: return
        sessionId = null
        try {
            recorder.flush()
            if (accepted == 0) {
                sessions.delete(id)
            } else {
                sessions.setStatus(id, SessionStatus.STOPPED, System.currentTimeMillis())
            }
        } catch (_: Exception) {
        }
    }
}
