package com.scannervan.app.ui.screens

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scannervan.app.data.SessionRepository
import com.scannervan.app.data.SweepRepository
import com.scannervan.app.database.InspectionNoteEntity
import com.scannervan.app.database.NoteType
import com.scannervan.app.database.ScanSessionEntity
import com.scannervan.app.database.SessionType
import com.scannervan.app.database.SweepRecordEntity
import com.scannervan.app.sweep.BaselineMatch
import com.scannervan.app.sweep.CompareSignal
import com.scannervan.app.sweep.ComparisonEntry
import com.scannervan.app.sweep.ReportBuilder
import com.scannervan.app.sweep.ReportInput
import com.scannervan.app.sweep.ReportNote
import com.scannervan.app.sweep.ReportRecord
import com.scannervan.app.sweep.SweepComparator
import com.scannervan.app.sweep.SweepController
import com.scannervan.app.sweep.SweepLiveState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val GONE_AFTER_MS = 90_000L

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SweepViewModel @Inject constructor(
    private val controller: SweepController,
    private val sessions: SessionRepository,
    private val sweepRepo: SweepRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    val live: StateFlow<SweepLiveState> = controller.state

    /** Finished sweeps and logged scans, newest first. */
    val sessionList: StateFlow<List<ScanSessionEntity>> = sessions.allSessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val opened = MutableStateFlow<Long?>(null)

    /** The session being shown: an opened past session, otherwise the live sweep. */
    val viewedId: StateFlow<Long?> = combine(live, opened) { l, o -> o ?: l.sessionId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val viewedSession: StateFlow<ScanSessionEntity?> = viewedId
        .flatMapLatest { id -> if (id == null) flowOf(null) else sessions.observe(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val records: StateFlow<List<SweepRecordEntity>> = viewedId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else sweepRepo.observeRecords(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val notes: StateFlow<List<InspectionNoteEntity>> = viewedId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else sweepRepo.observeNotes(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val baselineSignals: StateFlow<List<CompareSignal>?> = viewedSession
        .map { it?.baselineSessionId }
        .distinctUntilChanged()
        .flatMapLatest { bid ->
            flow { emit(if (bid == null) null else sessions.baselineSignals(bid)) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val ticker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(2_000)
        }
    }

    val comparison: StateFlow<List<ComparisonEntry>> = combine(records, baselineSignals, ticker) { recs, base, now ->
        SweepComparator.compare(
            recs.map { CompareSignal(it.signalKey, it.kind, it.name, it.lastSeenMs) },
            base,
            now,
            GONE_AFTER_MS,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _pendingReport = MutableStateFlow<String?>(null)
    val pendingReport: StateFlow<String?> = _pendingReport.asStateFlow()

    /** Sessions that can serve as a baseline: finished ones with stored observations. */
    fun baselineCandidates(all: List<ScanSessionEntity>, excludeId: Long?): List<ScanSessionEntity> =
        all.filter { it.status == "STOPPED" && it.id != excludeId }

    fun start(name: String, baselineId: Long?): Boolean {
        opened.value = null
        return controller.start(name, baselineId)
    }

    fun pause() = controller.pause()
    fun resume() = controller.resume()

    fun stop() {
        val id = live.value.sessionId
        controller.stop()
        opened.value = id
    }

    fun open(id: Long) {
        opened.value = id
    }

    fun closeViewed() {
        opened.value = null
    }

    fun setPosition(label: String) = controller.setPosition(label)

    fun addNote(text: String, signalKey: String?) {
        val id = viewedId.value ?: return
        controller.addNote(id, text, signalKey)
    }

    fun deleteNote(id: Long) = controller.deleteNote(id)
    fun setFlagged(recordId: Long, flagged: Boolean) = controller.setFlagged(recordId, flagged)

    fun setBaseline(baselineId: Long?) {
        val id = viewedId.value ?: return
        viewModelScope.launch { sessions.setBaseline(id, baselineId) }
    }

    fun deleteSession(id: Long) {
        viewModelScope.launch {
            if (opened.value == id) opened.value = null
            sessions.delete(id)
            _messages.emit("Deleted.")
        }
    }

    /** Builds the plain-text report for the session being viewed. */
    suspend fun buildReport(): String? {
        val id = viewedId.value ?: return null
        val session = sessions.get(id) ?: return null
        val recs = sweepRepo.getRecords(id)
        val notes = sweepRepo.getNotes(id)
        val baselineId = session.baselineSessionId
        val baselineSession = baselineId?.let { sessions.get(it) }
        val baseline = baselineId?.let { sessions.baselineSignals(it) }
        val entries = SweepComparator.compare(
            recs.map { CompareSignal(it.signalKey, it.kind, it.name, it.lastSeenMs) },
            baseline,
            System.currentTimeMillis(),
            GONE_AFTER_MS,
        )
        val byKey = entries.associateBy { it.key }
        val liveNow = live.value.sessionId == id
        val rows = recs.map { r ->
            ReportRecord(
                name = r.name,
                kind = r.kind,
                shortAddress = r.shortAddress,
                firstSeenMs = r.firstSeenMs,
                lastSeenMs = r.lastSeenMs,
                sightings = r.sightings,
                strongestRssi = r.strongestRssi,
                positionLabel = r.positionLabel,
                flagged = r.flagged,
                match = byKey[r.signalKey]?.match,
                active = liveNow && byKey[r.signalKey]?.active == true,
            )
        } + entries.filter { it.match == BaselineMatch.MissingFromCurrent }.map { e ->
            ReportRecord(
                name = e.name,
                kind = e.kind,
                shortAddress = null,
                firstSeenMs = e.lastSeenMs,
                lastSeenMs = e.lastSeenMs,
                sightings = 0,
                strongestRssi = null,
                positionLabel = null,
                flagged = false,
                match = e.match,
                active = false,
            )
        }
        return ReportBuilder.build(
            ReportInput(
                sessionName = session.name,
                startedMs = session.startedAtMs,
                endedMs = session.endedAtMs,
                baselineName = baselineSession?.name,
                records = rows,
                notes = notes.map { ReportNote(it.createdAtMs, it.text, it.positionLabel, it.type == NoteType.POSITION) },
                appVersion = appVersion(),
            ),
        )
    }

    /** Prepares the report; the screen then asks Android where to save it or who to share it with. */
    fun prepareReport(onReady: (String, String) -> Unit) {
        viewModelScope.launch {
            val text = buildReport()
            val name = viewedSession.value?.name ?: "sweep"
            if (text == null) _messages.emit("Nothing to export.") else {
                _pendingReport.value = text
                onReady(text, "scanner-van-" + name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-') + ".txt")
            }
        }
    }

    fun writeReport(uri: Uri) {
        val text = _pendingReport.value ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
                } catch (_: Exception) {
                    false
                }
            }
            _messages.emit(if (ok) "Report saved." else "Could not save the report.")
        }
    }

    private fun appVersion(): String = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    fun isSweepSession(s: ScanSessionEntity) = s.type == SessionType.SWEEP
}
