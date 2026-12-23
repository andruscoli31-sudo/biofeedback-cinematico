package com.biofeedback.kinematics

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.biofeedback.kinematics.calibration.CalibrationRecord
import com.biofeedback.kinematics.calibration.Calibrator
import com.biofeedback.kinematics.config.AppJson
import com.biofeedback.kinematics.config.Profile
import com.biofeedback.kinematics.config.ProfileRepository
import com.biofeedback.kinematics.core.Channel
import com.biofeedback.kinematics.core.FeedbackEvent
import com.biofeedback.kinematics.core.KinematicState
import com.biofeedback.kinematics.core.KinematicsEngine
import com.biofeedback.kinematics.core.SensorSample
import com.biofeedback.kinematics.feedback.FeedbackEngine
import com.biofeedback.kinematics.feedback.FeedbackFrame
import com.biofeedback.kinematics.feedback.Haptics
import com.biofeedback.kinematics.feedback.ToneSynth
import com.biofeedback.kinematics.recording.SessionData
import com.biofeedback.kinematics.recording.SessionMeta
import com.biofeedback.kinematics.recording.SessionRecorder
import com.biofeedback.kinematics.recording.SessionRepository
import com.biofeedback.kinematics.sensor.SensorHub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

data class LiveSnapshot(
    val state: KinematicState = KinematicState(),
    val feedback: FeedbackFrame = FeedbackFrame(),
    val charts: Map<Channel, List<FloatArray>> = emptyMap(),
    val events: List<FeedbackEvent> = emptyList()
)

enum class CalStep(val title: String) {
    PLACEMENT("1. Posizionamento"), AXES("2. Assi di riferimento"),
    ZERO("3. Posizione di partenza e quiete"), VERIFY("4. Verifica sensori")
}

data class CalUi(
    val step: CalStep = CalStep.PLACEMENT,
    val running: Boolean = false,
    val progress: Float = 0f,
    val message: String = "",
    val stepDone: Boolean = false,
    val record: CalibrationRecord? = null
)

/** I quattro feedback accesi e spenti dalla schermata Monitor. */
enum class FeedbackKind { QUIET, ACCEL, DECEL, PEAK }

data class RecState(val active: Boolean = false, val elapsedS: Double = 0.0, val id: String = "")

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx = app.applicationContext
    private val profileRepo = ProfileRepository(ctx)
    val sessionRepo = SessionRepository(ctx)

    private val engine = KinematicsEngine()
    private val synth = ToneSynth()
    private val haptics = Haptics(ctx)
    private val feedback = FeedbackEngine(synth, haptics)
    private val calibrator = Calibrator()
    private val hub = SensorHub(ctx, ::onSample)

    val hubInfo: String get() = hub.description
    val hasMagnetometer get() = hub.hasMagnetometer
    val maxRateHz get() = hub.maxRateHz
    val hasVibrator get() = haptics.available

    // ---- stato osservabile -------------------------------------------------------------------
    private val _snap = MutableStateFlow(LiveSnapshot())
    val snapshot: StateFlow<LiveSnapshot> = _snap.asStateFlow()

    private val _profiles = MutableStateFlow<List<Profile>>(emptyList())
    val profiles = _profiles.asStateFlow()
    private val _activeId = MutableStateFlow("")
    val activeId = _activeId.asStateFlow()

    private val _monitoring = MutableStateFlow(false)
    val monitoring = _monitoring.asStateFlow()
    private val _rec = MutableStateFlow(RecState())
    val rec = _rec.asStateFlow()
    private val _cal = MutableStateFlow(CalUi())
    val cal = _cal.asStateFlow()
    private val _sessions = MutableStateFlow<List<SessionMeta>>(emptyList())
    val sessions = _sessions.asStateFlow()
    private val _notice = MutableStateFlow<String?>(null)
    val notice = _notice.asStateFlow()
    private val _tiles = MutableStateFlow(profileRepo.visibleTiles)
    val tiles = _tiles.asStateFlow()
    private val _calInfo = MutableStateFlow<String?>(null)
    val calInfo = _calInfo.asStateFlow()

    val viewerA = MutableStateFlow<SessionData?>(null)
    val viewerB = MutableStateFlow<SessionData?>(null)

    // ---- interni -----------------------------------------------------------------------------
    @Volatile private var recorder: SessionRecorder? = null
    @Volatile private var recStartS = 0.0
    @Volatile private var calibrating = false
    private val recent = ArrayDeque<FeedbackEvent>()
    private var lastPub = 0L
    private var saveJob: Job? = null
    private var runningRate = 200
    private var lastCalibration: CalibrationRecord? = null
    private var zeroRecord: CalibrationRecord? = null

    val activeProfile: Profile get() = _profiles.value.firstOrNull { it.id == _activeId.value } ?: _profiles.value.first()

    init {
        _profiles.value = profileRepo.load()
        _activeId.value = profileRepo.activeId.takeIf { id -> _profiles.value.any { it.id == id } } ?: _profiles.value.first().id
        applyProfile()
        loadLastCalibration()
        refreshSessions()
    }

    // ---- pipeline sul thread dei sensori ------------------------------------------------------
    private fun onSample(s: SensorSample) {
        val k = engine.process(s)
        if (calibrating) {
            if (calibrator.feed(s.tNs, s.ax, s.ay, s.az, s.gx, s.gy, s.gz)) onCalPhaseFinished()
            else _cal.update { it.copy(progress = calibrator.progress) }
        }
        val ev = if (calibrating) emptyList() else feedback.update(k)
        recorder?.let { r ->
            r.offer(s, k)
            ev.forEach { r.offerEvent(it) }
        }
        if (ev.isNotEmpty()) synchronized(recent) {
            ev.forEach { recent.addLast(it) }
            while (recent.size > 8) recent.removeFirst()
        }
        val now = System.nanoTime()
        if (now - lastPub >= 50_000_000L) {
            lastPub = now
            val list = synchronized(recent) { recent.toList() }
            _snap.value = LiveSnapshot(k, feedback.frame(), engine.charts.snapshot(), list)
            if (recorder != null) _rec.update { it.copy(elapsedS = k.tS - recStartS) }
        }
    }

    // ---- monitoraggio ---------------------------------------------------------------------------
    fun startMonitoring() {
        if (_monitoring.value) return
        previewJob?.cancel(); synth.silence()
        applyProfile()
        engine.resetSession(); feedback.resetPeaks()
        runningRate = activeProfile.general.sampleRateHz
        if (!hub.hasAccelerometer || !hub.hasGyroscope) {
            _notice.value = "Questo dispositivo non dispone di accelerometro e giroscopio."
            return
        }
        synth.start()
        if (!hub.start(runningRate)) { _notice.value = "Impossibile avviare i sensori."; synth.stop(); return }
        _monitoring.value = true
    }

    fun stopMonitoring() {
        if (!_monitoring.value) return
        stopRecording()
        calibrating = false; calibrator.cancel()
        hub.stop(); feedback.silence(); synth.stop(); haptics.cancel()
        _monitoring.value = false
    }

    fun zeroAngles() = engine.zeroAngles()
    fun resetCounters() = hub.post { engine.resetSession(); feedback.resetPeaks() }
    fun dismissNotice() { _notice.value = null }

    fun toggleTile(id: String) {
        val n = _tiles.value.toMutableSet().also { if (!it.add(id)) it.remove(id) }
        _tiles.value = n; profileRepo.visibleTiles = n
    }

    /** Accende o spegne al volo un feedback del profilo attivo (schermata Monitor). */
    fun toggleFeedback(k: FeedbackKind) {
        val p = activeProfile
        updateProfile(
            when (k) {
                FeedbackKind.QUIET -> p.copy(quiet = p.quiet.copy(enabled = !p.quiet.enabled))
                FeedbackKind.ACCEL -> p.copy(accel = p.accel.copy(enabled = !p.accel.enabled))
                FeedbackKind.DECEL -> p.copy(decel = p.decel.copy(enabled = !p.decel.enabled))
                FeedbackKind.PEAK -> p.copy(peak = p.peak.copy(enabled = !p.peak.enabled))
            }
        )
    }

    private var previewJob: Job? = null

    /** Fa ascoltare un suono con le impostazioni attuali. A sensori attivi non serve: si sente il feedback vero. */
    fun previewSound(k: FeedbackKind) {
        if (_monitoring.value) { _notice.value = "Arresta il monitoraggio per ascoltare la prova del suono."; return }
        val p = activeProfile
        val vol = if (p.general.volume.enabled) p.general.volume.value.toDouble() else 0.0
        if (vol <= 0.0) { _notice.value = "L'intensità sonora è a zero."; return }
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            synth.silence(); synth.timbre = p.general.timbre; synth.start()
            try {
                when (k) {
                    FeedbackKind.QUIET -> {
                        synth.bell.freq = p.quiet.toneHz.or(880f).toDouble()
                        synth.bell.targetAmp = vol; synth.bell.ring(); delay(4000)
                    }
                    FeedbackKind.PEAK -> { synth.ping(p.peak.toneHz.toDouble(), 90.0, vol); delay(400) }
                    else -> {
                        val c = if (k == FeedbackKind.ACCEL) p.accel else p.decel
                        val v = if (k == FeedbackKind.ACCEL) synth.accelVoice else synth.decelVoice
                        val lo = c.fMinHz.or(100f).toDouble(); val hi = c.fMaxHz.or(2000f).toDouble()
                        v.slew = 1e9
                        for (i in 0..50) {
                            val t = i / 50.0
                            v.targetFreq = if (k == FeedbackKind.ACCEL) lo + (hi - lo) * t else hi - (hi - lo) * t
                            v.targetAmp = vol; delay(40)
                        }
                    }
                }
                synth.silence(); delay(120)
            } finally {
                if (!_monitoring.value) synth.stop()
            }
        }
    }

    // ---- profili ----------------------------------------------------------------------------------
    private fun applyProfile() {
        val p = activeProfile
        hub.post { feedback.profile = p }          // sul thread dei sensori: nessuna corsa con l'elaborazione
        engine.osc.minAmplitudeDeg = p.general.oscMinAmplitudeDeg.or(3f).toDouble()
        if (_monitoring.value && p.general.sampleRateHz != runningRate && recorder == null) {
            runningRate = p.general.sampleRateHz
            hub.start(runningRate)
        }
    }

    fun selectProfile(id: String) {
        _activeId.value = id; profileRepo.activeId = id; applyProfile()
    }

    fun updateProfile(p: Profile) {
        _profiles.update { l -> l.map { if (it.id == p.id) p else it } }
        if (p.id == _activeId.value) applyProfile()
        scheduleSave()
    }

    fun duplicateProfile(): String {
        val src = activeProfile
        val copy = src.copy(id = UUID.randomUUID().toString(), name = src.name + " (copia)", builtIn = false)
        _profiles.update { it + copy }
        selectProfile(copy.id); scheduleSave()
        return copy.id
    }

    fun deleteProfile(id: String) {
        val p = _profiles.value.firstOrNull { it.id == id } ?: return
        if (p.builtIn) return
        _profiles.update { l -> l.filter { it.id != id } }
        if (_activeId.value == id) selectProfile(_profiles.value.first().id)
        scheduleSave()
    }

    /** Ripristina i profili predefiniti alla versione originale (i profili personali restano). */
    fun resetBuiltIns() {
        val keep = _profiles.value.filter { !it.builtIn }
        profileRepo.save(keep)
        _profiles.value = profileRepo.load()
        if (_profiles.value.none { it.id == _activeId.value }) _activeId.value = _profiles.value.first().id
        applyProfile()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch(Dispatchers.IO) { delay(400); profileRepo.save(_profiles.value) }
    }

    // ---- registrazione --------------------------------------------------------------------------------
    fun startRecording() {
        if (!_monitoring.value || recorder != null) return
        val id = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        val p = activeProfile
        val meta = SessionMeta(
            id = id, startIso = Instant.now().toString(),
            device = "${Build.MANUFACTURER} ${Build.MODEL}", androidSdk = Build.VERSION.SDK_INT,
            profileName = p.name,
            profileJson = AppJson.encodeToString(Profile.serializer(), p),
            calibrationJson = lastCalibration?.let { AppJson.encodeToString(CalibrationRecord.serializer(), it) }
        )
        recStartS = engine.last.tS
        hub.post { engine.resetSession() }
        recorder = SessionRecorder(sessionRepo.newSessionDir(id), meta, viewModelScope)
        _rec.value = RecState(true, 0.0, id)
    }

    fun stopRecording() {
        val r = recorder ?: return
        recorder = null
        val dur = _rec.value.elapsedS
        val rate = engine.last.sampleRateHz
        _rec.value = RecState()
        viewModelScope.launch { r.finish(dur, rate); refreshSessions(); _notice.value = "Registrazione salvata" }
    }

    fun refreshSessions() {
        viewModelScope.launch(Dispatchers.IO) { _sessions.value = sessionRepo.list() }
    }

    fun deleteSession(id: String) {
        viewModelScope.launch(Dispatchers.IO) { sessionRepo.delete(id); _sessions.value = sessionRepo.list() }
    }

    fun openSession(id: String, slot: Int) {
        viewModelScope.launch {
            val d = withContext(Dispatchers.IO) { sessionRepo.load(id) }
            if (slot == 0) viewerA.value = d else viewerB.value = d
        }
    }

    fun closeViewer() { viewerA.value = null; viewerB.value = null }
    fun shareSession(id: String) = sessionRepo.share(id)

    // ---- calibrazione ---------------------------------------------------------------------------------
    private val calDir get() = File(ctx.filesDir, "calibrations").also { it.mkdirs() }

    private fun loadLastCalibration() {
        val f = File(calDir, "last.json")
        if (!f.exists()) return
        runCatching {
            val c = AppJson.decodeFromString(CalibrationRecord.serializer(), f.readText())
            engine.applyCalibration(c); lastCalibration = c
            _calInfo.value = "Calibrazione del ${c.timestampIso.take(16).replace('T', ' ')} UTC caricata (asse principale ${c.axisName}). " +
                "Va ripetuta ogni volta che lo smartphone viene riposizionato."
        }
    }

    fun calibrationReset() { calibrating = false; calibrator.cancel(); _cal.value = CalUi() }
    fun calibrationGoTo(step: CalStep) { _cal.update { it.copy(step = step, stepDone = false, progress = 0f, message = "") } }

    fun calibrationStartPhase(zero: Boolean) {
        if (!_monitoring.value) startMonitoring()
        if (!_monitoring.value) return
        calibrator.start(if (zero) Calibrator.Phase.ZERO else Calibrator.Phase.AXES)
        calibrating = true
        hub.post { feedback.silence() }
        _cal.update { it.copy(running = true, progress = 0f, stepDone = false, message = calibrator.message) }
    }

    private fun onCalPhaseFinished() {
        calibrating = false
        val phase = calibrator.finishedPhase
        if (phase == Calibrator.Phase.ZERO && calibrator.zeroValid) {
            val rec = buildRecord()          // include il quaternione di riferimento = posizione di partenza
            zeroRecord = rec
            engine.applyCalibration(rec)
            lastCalibration = rec
        } else if (phase == Calibrator.Phase.AXES && calibrator.axesValid) {
            engine.primaryAxis = calibrator.primaryAxis
        }
        _cal.update { it.copy(running = false, progress = 1f, stepDone = true, message = calibrator.message) }
    }

    private fun buildRecord(): CalibrationRecord {
        val q = engine.currentQuat
        val rate = engine.last.sampleRateHz
        return CalibrationRecord(
            timestampIso = Instant.now().toString(),
            device = "${Build.MANUFACTURER} ${Build.MODEL}", androidSdk = Build.VERSION.SDK_INT,
            requestedRateHz = runningRate, measuredRateHz = rate,
            gravityMs2 = calibrator.gravity, gyroBiasRadS = calibrator.gyroBias.toList(),
            gyroNoiseDegS = calibrator.gyroNoiseDegS, accNoiseMs2 = calibrator.accNoise,
            referenceQuat = listOf(q.w, q.x, q.y, q.z),
            primaryAxis = calibrator.primaryAxis, axisEnergy = calibrator.axisShare.toList(),
            suggestedQuietAcc = calibrator.suggestedQuietAcc(), suggestedQuietGyro = calibrator.suggestedQuietGyro(),
            checks = calibrator.buildChecks(runningRate, rate, hub.hasAccelerometer, hub.hasGyroscope)
        )
    }

    /** Fase 4: verifica e salvataggio del rapporto di calibrazione (JSON, ripetibile e documentato). */
    fun calibrationVerify() {
        val rate = engine.last.sampleRateHz
        val rec = (zeroRecord ?: buildRecord()).copy(
            primaryAxis = calibrator.primaryAxis, axisEnergy = calibrator.axisShare.toList(),
            measuredRateHz = rate,
            checks = calibrator.buildChecks(runningRate, rate, hub.hasAccelerometer, hub.hasGyroscope)
        )
        lastCalibration = rec
        engine.applyCalibration(rec)
        viewModelScope.launch(Dispatchers.IO) {
            val json = AppJson.encodeToString(CalibrationRecord.serializer(), rec)
            File(calDir, "cal_${rec.timestampIso.replace(':', '-')}.json").writeText(json)
            File(calDir, "last.json").writeText(json)
        }
        _cal.update { it.copy(step = CalStep.VERIFY, record = rec, stepDone = true) }
        _calInfo.value = "Calibrazione appena eseguita (asse principale ${rec.axisName})."
    }

    /** Applica alla quiete del profilo attivo le soglie suggerite dalla calibrazione. */
    fun applySuggestedQuiet() {
        val c = lastCalibration ?: return
        val p = activeProfile
        updateProfile(
            p.copy(
                quiet = p.quiet.copy(
                    accThreshold = p.quiet.accThreshold.copy(value = c.suggestedQuietAcc.toFloat(), enabled = true),
                    gyroThreshold = p.quiet.gyroThreshold.copy(value = c.suggestedQuietGyro.toFloat(), enabled = true)
                )
            )
        )
    }

    override fun onCleared() { previewJob?.cancel(); stopMonitoring(); super.onCleared() }
}
