package com.scannervan.app.find

import com.scannervan.app.audio.FindAudio
import com.scannervan.app.data.SettingsRepository
import com.scannervan.app.domain.ScanCoordinator
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.domain.displayName
import com.scannervan.app.domain.shortAddress
import com.scannervan.app.ranging.RttState
import com.scannervan.app.ranging.WifiRttRanger
import com.scannervan.app.sensors.MotionSensors
import com.scannervan.app.signal.DistanceEstimate
import com.scannervan.app.signal.DistanceEstimator
import com.scannervan.app.signal.RssiProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class FindTarget(
    val key: String,
    val kind: SignalKind,
    val title: String,
    val subtitle: String,
    val address: String?,
    val supportsRtt: Boolean,
)

data class FindUiState(
    val target: FindTarget? = null,
    val analysis: FindAnalysis = FindAnalysis(),
    val samples: List<RssiSample> = emptyList(),
    val estimate: DistanceEstimate? = null,
    val marks: List<PositionMark> = emptyList(),
    val verdict: HomingVerdict = HomingVerdict.NeedMoreMarks(0),
    val headingDeg: Float? = null,
    val hasHeadingSensor: Boolean = false,
    val hasMotionSensor: Boolean = false,
    val rtt: RttState = RttState.Idle,
    val scannerRunning: Boolean = false,
    val lastSpoken: String? = null,
)

/**
 * Locks onto one observed signal and tracks only that signal. Everything shown comes from real
 * readings of that signal. Audio and haptics follow the smoothed signal strength.
 */
@Singleton
class FindController @Inject constructor(
    private val coordinator: ScanCoordinator,
    private val settings: SettingsRepository,
    private val audio: FindAudio,
    private val motion: MotionSensors,
    private val rtt: WifiRttRanger,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private val _ui = MutableStateFlow(FindUiState())
    val ui: StateFlow<FindUiState> = _ui.asStateFlow()

    private var engine: FindEngine? = null
    private var target: FindTarget? = null
    private val marks = ArrayList<PositionMark>()
    private var jobs: List<Job> = emptyList()
    private var active = false
    private var lastMotionAtMark = 0.0
    @Volatile private var audioRssi: Double? = null
    private var lastTrend: FindTrend? = null
    private var lastSpokenAtMs = 0L

    val isLocked: Boolean get() = target != null

    /** Locks onto a currently observed signal. Returns false if it is not being observed right now. */
    fun lock(key: String): Boolean {
        val tracked = coordinator.signals.value[key] ?: return false
        unlock()
        val o = tracked.latest
        val s = settings.current
        val eng = FindEngine(FindConfig(smoothing = s.smoothing()))
        val tgt = FindTarget(
            key = key,
            kind = o.kind,
            title = displayName(o),
            subtitle = (if (o.kind == SignalKind.BLE) "Bluetooth LE" else "Wi-Fi") +
                (if (o.address != null) " · " + shortAddress(o.address) else ""),
            address = o.address,
            supportsRtt = o.supportsRtt == true,
        )
        synchronized(lock) {
            engine = eng
            target = tgt
            marks.clear()
            eng.add(System.currentTimeMillis(), o.rssi)
        }
        lastTrend = null
        lastSpokenAtMs = 0L
        audioRssi = o.rssi.toDouble()
        rtt.reset()
        audio.open()
        motion.start()
        lastMotionAtMark = motion.motionEnergy.value
        active = true
        if (!coordinator.state.value.running) coordinator.start()

        val collector = scope.launch {
            coordinator.observations.filter { it.key == key }.collect { obs ->
                synchronized(lock) { engine?.add(System.currentTimeMillis(), obs.rssi) }
            }
        }
        val ticker = scope.launch {
            while (isActive) {
                publish()
                delay(250)
            }
        }
        val beeper = scope.launch {
            while (isActive) {
                val a = _ui.value.analysis
                val r = audioRssi
                val st = settings.current
                if (a.trend != FindTrend.Lost && r != null && (st.beepEnabled || st.vibrationEnabled)) {
                    if (st.beepEnabled) audio.beep(BeepMapper.frequencyHz(r), st.beepVolume)
                    if (st.vibrationEnabled) audio.vibrate()
                    delay(BeepMapper.intervalMs(r))
                } else {
                    delay(200)
                }
            }
        }
        val list = arrayListOf(collector, ticker, beeper)
        if (tgt.kind == SignalKind.WIFI && tgt.supportsRtt && tgt.address != null) {
            val addr = tgt.address
            list.add(
                scope.launch {
                    while (isActive) {
                        rtt.rangeOnce(addr)
                        delay(3_000)
                    }
                },
            )
        }
        jobs = list
        publish()
        return true
    }

    fun unlock() {
        jobs.forEach { it.cancel() }
        jobs = emptyList()
        if (active) {
            audio.close()
            motion.stop()
            active = false
        }
        rtt.reset()
        synchronized(lock) {
            engine = null
            target = null
            marks.clear()
        }
        audioRssi = null
        _ui.value = FindUiState()
    }

    /** Discards the baseline; a new one is built from the next readings. */
    fun resetBaseline() {
        synchronized(lock) { engine?.resetBaseline() }
        publish()
    }

    fun resetMarks() {
        synchronized(lock) { marks.clear() }
        lastMotionAtMark = motion.motionEnergy.value
        publish()
    }

    /** Records the current reading at the current position. Stand still for a few seconds first. */
    fun markPosition() {
        val now = System.currentTimeMillis()
        val samples = synchronized(lock) { engine?.samples() } ?: return
        val recent = samples.filter { now - it.timestampMs <= RECENT_WINDOW_MS }.takeLast(12).map { it.rssi }
        val cleaned = RssiProcessor.rejectOutliers(recent)
        val mean = if (cleaned.isEmpty()) null else cleaned.average()
        val sd = RssiProcessor.stdDev(cleaned.map { it.toDouble() })
        val energy = motion.motionEnergy.value
        val moved = if (motion.hasMotion) energy - lastMotionAtMark else null
        lastMotionAtMark = energy
        val mark = PositionMark(now, motion.heading.value?.toDouble(), mean, sd, cleaned.size, moved)
        synchronized(lock) { marks.add(mark) }
        publish()
    }

    private class Snapshot(
        val tgt: FindTarget,
        val analysis: FindAnalysis,
        val samples: List<RssiSample>,
        val marks: List<PositionMark>,
    )

    private fun publish() {
        val now = System.currentTimeMillis()
        val snap: Snapshot = synchronized(lock) {
            val eng = engine
            val t = target
            if (eng == null || t == null) null else Snapshot(t, eng.analyze(now), eng.samples(), ArrayList(marks))
        } ?: return
        val tgt = snap.tgt
        val analysis = snap.analysis
        val samples = snap.samples
        val markCopy = snap.marks
        val s = settings.current
        val estimate = DistanceEstimator(s.model(tgt.kind), s.smoothing()).estimate(samples.map { it.rssi })
        val last3 = samples.takeLast(3).map { it.rssi }
        if (last3.isNotEmpty()) audioRssi = last3.average()
        val spoken = maybeSpeak(analysis)
        val verdict = HomingEngine.evaluate(markCopy)
        _ui.update {
            it.copy(
                target = tgt,
                analysis = analysis,
                samples = samples,
                estimate = estimate,
                marks = markCopy,
                verdict = verdict,
                headingDeg = motion.heading.value,
                hasHeadingSensor = motion.hasHeading,
                hasMotionSensor = motion.hasMotion,
                rtt = rtt.state.value,
                scannerRunning = coordinator.state.value.running,
                lastSpoken = spoken ?: it.lastSpoken,
            )
        }
    }

    private fun maybeSpeak(a: FindAnalysis): String? {
        val trend = a.trend
        val prev = lastTrend
        if (trend == prev) return null
        lastTrend = trend
        if (!settings.current.voiceEnabled) return null
        val now = System.currentTimeMillis()
        val text = (if (prev == FindTrend.Lost && trend != FindTrend.Lost) "Signal found" else BeepMapper.spokenFor(trend))
            ?: return null
        if (trend != FindTrend.Lost && now - lastSpokenAtMs < SPEAK_GAP_MS) return null
        lastSpokenAtMs = now
        audio.speak(text)
        return text
    }

    private companion object {
        const val RECENT_WINDOW_MS = 8_000L
        const val SPEAK_GAP_MS = 3_000L
    }
}
