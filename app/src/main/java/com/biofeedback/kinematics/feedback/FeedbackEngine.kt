package com.biofeedback.kinematics.feedback

import com.biofeedback.kinematics.config.Comparator
import com.biofeedback.kinematics.config.DefaultProfiles
import com.biofeedback.kinematics.config.DynamicsConfig
import com.biofeedback.kinematics.config.DynSource
import com.biofeedback.kinematics.config.EventRule
import com.biofeedback.kinematics.config.Metric
import com.biofeedback.kinematics.config.OutputSel
import com.biofeedback.kinematics.config.PEAK_SCALE
import com.biofeedback.kinematics.config.Profile
import com.biofeedback.kinematics.core.EventType
import com.biofeedback.kinematics.core.FeedbackEvent
import com.biofeedback.kinematics.core.KinematicState
import com.biofeedback.kinematics.dsp.PeakDetector
import com.biofeedback.kinematics.dsp.QuietDetector
import kotlin.math.abs

enum class Status { OFF, IDLE, ACTIVE }

data class RuleStatus(val id: String, val name: String, val status: Status, val flash: Boolean)

/** Istantanea dello stato dei feedback per l'interfaccia. */
data class FeedbackFrame(
    val quiet: Status = Status.OFF,
    val accel: Status = Status.OFF,
    val decel: Status = Status.OFF,
    val accelLevel: Float = 0f,
    val decelLevel: Float = 0f,
    val peak: Status = Status.OFF,
    /** Valori istantanei confrontati con gli intervalli (già corretti per la sensibilità). */
    val accelValue: Double = 0.0,
    val decelValue: Double = 0.0,
    val lastPeak: Double = Double.NaN,                 // °/s, ultimo punto di velocità massima
    val maxPeak: Double = Double.NaN,                  // °/s, massimo della sessione
    val rules: List<RuleStatus> = emptyList(),
    val anyExceeded: Boolean = false
)

fun metricValue(m: Metric, s: KinematicState): Double = when (m) {
    Metric.ANGLE_PRIMARY -> s.primaryAngle
    Metric.ANGLE_ROLL -> s.roll
    Metric.ANGLE_PITCH -> s.pitch
    Metric.ANGLE_YAW -> s.yaw
    Metric.TILT -> s.tilt
    Metric.ANG_VEL -> s.angVel
    Metric.ANG_ACC -> s.angAcc
    Metric.LIN_ACC -> s.linAcc
    Metric.JERK -> s.jerk
    Metric.OSC_AMPLITUDE -> s.oscAmplitude
    Metric.OSC_FREQUENCY -> s.oscFrequency
    Metric.OSC_COUNT -> s.oscCount.toDouble()
    Metric.REGULARITY -> s.regularity
    Metric.DISPLACEMENT -> s.displacement          // NaN se non disponibile → la regola non scatta
    Metric.DISTANCE_RELIABLE -> s.distanceReliable
    Metric.QUIET_TIME -> s.quietTimeS
}

/** Filtro temporale: durata minima dell'evento + ritardo di attivazione del feedback. */
internal class Gate {
    var detected = false; private set
    var active = false; private set
    var detectedRise = false; private set
    var activeRise = false; private set
    var ended = false; private set
    private var held = 0.0
    private var sinceDetect = 0.0

    fun update(cond: Boolean, dtMs: Double, minMs: Double, delayMs: Double) {
        detectedRise = false; activeRise = false; ended = false
        if (!cond) {
            if (detected) ended = true
            detected = false; active = false; held = 0.0; sinceDetect = 0.0
            return
        }
        held += dtMs
        if (!detected && held >= minMs) { detected = true; detectedRise = true; sinceDetect = 0.0 }
        if (detected) {
            sinceDetect += dtMs
            if (!active && sinceDetect >= delayMs) { active = true; activeRise = true }
        }
    }

    fun reset() { detected = false; active = false; held = 0.0; sinceDetect = 0.0; detectedRise = false; activeRise = false; ended = false }
}

/**
 * Valuta le condizioni definite dal profilo e comanda suono / vibrazione / indicatori visivi.
 * Nessuna soglia è scritta nel codice: tutto proviene da [Profile].
 */
class FeedbackEngine(private val synth: ToneSynth, private val haptics: HapticOutput) {

    @Volatile
    var profile: Profile = DefaultProfiles.all().first()
        set(value) {
            // una regolazione sullo stesso profilo non interrompe i feedback in corso
            val changed = value.id != field.id
            field = value
            if (changed) resetAll()
        }

    private val quietDet = QuietDetector(0.35, 4.0, 0.8)
    private val quietGate = Gate()
    private val accelGate = Gate()
    private val decelGate = Gate()
    private val peakDet = PeakDetector()
    private var peakStatus = Status.OFF
    private var peakUntil = -1.0
    private var lastPeak = Double.NaN
    private var maxPeak = Double.NaN
    private var accelValue = 0.0
    private var decelValue = 0.0
    private var quietActiveS = 0.0
    private val ruleGates = HashMap<String, Gate>()
    private val lastFire = HashMap<String, Double>()
    private val flashUntil = HashMap<String, Double>()
    private var lastNs = 0L
    private var accelLevel = 0f
    private var decelLevel = 0f
    private var quietStatus = Status.OFF
    private var accelStatus = Status.OFF
    private var decelStatus = Status.OFF
    private var lastVib = 0.0

    private fun resetAll() {
        quietGate.reset(); accelGate.reset(); decelGate.reset(); ruleGates.clear(); lastFire.clear(); flashUntil.clear()
        quietDet.reset(); synth.silence(); haptics.cancel(); lastNs = 0L
        accelLevel = 0f; decelLevel = 0f; quietActiveS = 0.0; peakDet.reset(); peakUntil = -1.0
    }

    /** Azzera i valori di velocità massima (con i conteggi della sessione). */
    fun resetPeaks() { peakDet.reset(); lastPeak = Double.NaN; maxPeak = Double.NaN; peakUntil = -1.0 }

    fun silence() { resetAll() }

    /** @return eventi (inizio/fine) generati da questo campione */
    fun update(s: KinematicState): List<FeedbackEvent> {
        val p = profile
        val dt = if (lastNs == 0L) 0.01 else ((s.tNs - lastNs) / 1e9).coerceIn(0.0005, 0.25)
        lastNs = s.tNs
        val dtMs = dt * 1000.0
        val sens = p.general.sensitivity.coerceIn(0.1f, 10f).toDouble()
        val vol = if (p.general.volume.enabled) p.general.volume.value.toDouble() else 0.0
        val vib = if (p.general.vibrationIntensity.enabled) p.general.vibrationIntensity.value else 0f
        synth.timbre = p.general.timbre
        var events: MutableList<FeedbackEvent>? = null
        fun log(src: String, type: EventType, value: Double, out: OutputSel) {
            if (events == null) events = ArrayList(2)
            events!!.add(FeedbackEvent(s.tNs, s.tS, src, type, value, out.describe()))
        }

        // ---------------- A. QUIETE -------------------------------------------------------
        val q = p.quiet
        if (q.enabled && (q.accThreshold.enabled || q.gyroThreshold.enabled)) {
            quietDet.accThreshold = if (q.accThreshold.enabled) q.accThreshold.value / sens else null
            quietDet.gyroThreshold = if (q.gyroThreshold.enabled) q.gyroThreshold.value / sens else null
            quietDet.minDurationS = q.minDurationMs.or(0f) / 1000.0
            quietDet.tolerance = q.tolerance.or(0f).toDouble()
            val quiet = quietDet.update(s.linAcc, s.angVel, dt)
            quietGate.update(quiet, dtMs, 0.0, q.delayMs.or(0f).toDouble())
            if (quietGate.detectedRise) log("Quiete", EventType.START, s.quietTimeS, q.out)
            if (quietGate.ended) log("Quiete", EventType.END, s.quietTimeS, q.out)
            if (quietGate.activeRise) {
                quietActiveS = 0.0
                if (q.out.sound) synth.bell.ring()
                if (q.out.vibration) haptics.pulse(vib, 180)
            }
            // suono continuo per tutta la quiete, oppure per la durata impostata
            if (quietGate.active) quietActiveS += dt
            val sounding = quietGate.active && q.out.sound && (q.soundDurationS <= 0f || quietActiveS <= q.soundDurationS)
            synth.bell.freq = q.toneHz.or(880f).toDouble()
            synth.bell.targetAmp = if (sounding) vol else 0.0
            quietStatus = if (quietGate.active) Status.ACTIVE else Status.IDLE
        } else {
            quietStatus = Status.OFF; quietGate.reset(); quietDet.reset(); synth.bell.targetAmp = 0.0
        }

        // ---------------- B/C. ACCELERAZIONE / DECELERAZIONE -------------------------------
        val rawRate = { cfg: DynamicsConfig -> if (cfg.source == DynSource.LINEAR) s.aParallel else s.angSpeedRate }
        accelStatus = dynamics("Accelerazione", p.accel, true, rawRate(p.accel), sens, vol, vib, dtMs, accelGate, synth.accelVoice, s, ::log)
        accelLevel = lastLevel
        decelStatus = dynamics("Decelerazione", p.decel, false, -rawRate(p.decel), sens, vol, vib, dtMs, decelGate, synth.decelVoice, s, ::log)
        decelLevel = lastLevel

        accelValue = (rawRate(p.accel) * sens).coerceAtLeast(0.0)
        decelValue = (-rawRate(p.decel) * sens).coerceAtLeast(0.0)

        // ---------------- D. PUNTO DI VELOCITÀ MASSIMA --------------------------------------
        val pk = p.peak
        val peak = peakDet.update(s.angVel)            // sempre calcolato: il valore è mostrato anche a feedback spento
        if (peak != null) {
            lastPeak = peak
            if (maxPeak.isNaN() || peak > maxPeak) maxPeak = peak
            if (pk.enabled && pk.band.contains(peak, PEAK_SCALE, sens)) {
                log("Velocità massima", EventType.START, peak, pk.out)
                if (pk.out.sound) synth.ping(pk.toneHz.toDouble(), 90.0, vol)
                if (pk.out.vibration) haptics.pulse(vib, 70)
                peakUntil = s.tS + 0.4
            }
        }
        peakStatus = when { !pk.enabled -> Status.OFF; s.tS < peakUntil -> Status.ACTIVE; else -> Status.IDLE }

        // ---------------- EVENTI SPECIFICI -------------------------------------------------
        val ids = HashSet<String>()
        for (r in p.rules) {
            ids.add(r.id)
            val g = ruleGates.getOrPut(r.id) { Gate() }
            if (!r.enabled) { g.reset(); continue }
            val v = metricValue(r.metric, s)
            val cond = !v.isNaN() && (!r.onlyWhileMoving || !s.quiet) && ruleCondition(r, v, sens)
            g.update(cond, dtMs, r.minDurationMs.or(0f).toDouble(), r.delayMs.or(0f).toDouble())
            if (g.detectedRise) log(r.name, EventType.START, v, r.out)
            if (g.ended) log(r.name, EventType.END, v, r.out)
            val last = lastFire[r.id] ?: -1e9
            val repeat = r.repeatMs.enabled && g.active && (s.tS - last) * 1000.0 >= r.repeatMs.value
            if ((g.activeRise || repeat) && (s.tS - last) * 1000.0 >= r.cooldownMs.or(0f)) {
                lastFire[r.id] = s.tS
                if (r.out.sound) synth.beep(r.toneHz.toDouble(), r.beepMs.toDouble(), vol)
                if (r.out.vibration) haptics.pulse(vib, r.beepMs.toLong().coerceIn(60, 400))
                if (r.out.visual) flashUntil[r.id] = s.tS + 1.2
            }
        }
        ruleGates.keys.retainAll(ids)
        curT = s.tS
        return events ?: emptyList()
    }

    private var lastLevel = 0f
    private var curT = 0.0

    private fun dynamics(
        name: String, cfg: DynamicsConfig, ascending: Boolean, x: Double, sens: Double,
        vol: Double, vib: Float, dtMs: Double, gate: Gate, voice: ToneSynth.Voice, s: KinematicState,
        log: (String, EventType, Double, OutputSel) -> Unit
    ): Status {
        lastLevel = 0f
        if (!cfg.enabled) { voice.targetAmp = 0.0; gate.reset(); return Status.OFF }
        // attivo solo dentro l'intervallo: sotto la tolleranza minima e sopra la massima il feedback tace
        val scale = cfg.source.scale
        val thr = cfg.band.lo / sens
        val eps = if (cfg.source == DynSource.LINEAR) 0.05 else 5.0
        val cond = x > eps && cfg.band.contains(x, scale, sens) && !s.quiet
        gate.update(cond, dtMs, cfg.minDurationMs.or(0f).toDouble(), cfg.delayMs.or(0f).toDouble())
        if (gate.detectedRise) log(name, EventType.START, x, cfg.out)
        if (gate.ended) log(name, EventType.END, x, cfg.out)
        if (gate.active) {
            val full = (cfg.band.hi - cfg.band.lo) / sens
            val norm = ((x - thr) / full.coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)
            val fMin = cfg.fMinHz.or(100f).toDouble()
            val fMax = cfg.fMaxHz.or(2000f).toDouble()
            voice.slew = if (cfg.slewHzPerS.enabled) cfg.slewHzPerS.value.toDouble() else 1e9
            voice.targetFreq = if (ascending) fMin + (fMax - fMin) * norm else fMax - (fMax - fMin) * norm
            voice.targetAmp = if (cfg.out.sound) vol else 0.0
            if (cfg.out.vibration && s.tS - lastVib >= 0.08) {
                lastVib = s.tS
                haptics.pulse((vib * (0.4 + 0.6 * norm)).toFloat(), 60)
            }
            lastLevel = norm.toFloat().coerceAtLeast(0.02f)
            return Status.ACTIVE
        }
        voice.targetAmp = 0.0
        return Status.IDLE
    }

    private fun ruleCondition(r: EventRule, v: Double, sens: Double): Boolean {
        val mag = if (r.metric.signed) abs(v) else v
        val thr = if (r.metric.signed && v < 0 && r.negThreshold.enabled) r.negThreshold.value else r.threshold
        return when (r.comparator) {
            Comparator.ABOVE -> mag > thr / sens
            Comparator.BELOW -> mag < thr * sens
        }
    }

    fun frame(): FeedbackFrame {
        val p = profile
        val rules = p.rules.map { r ->
            val g = ruleGates[r.id]
            val flash = (flashUntil[r.id] ?: -1.0) > curT
            RuleStatus(r.id, r.name, when {
                !r.enabled -> Status.OFF
                g?.active == true -> Status.ACTIVE
                else -> Status.IDLE
            }, flash)
        }
        val exceeded = rules.any { it.status == Status.ACTIVE || it.flash }
        return FeedbackFrame(quietStatus, accelStatus, decelStatus, accelLevel, decelLevel, peakStatus,
            accelValue, decelValue, lastPeak, maxPeak, rules, exceeded)
    }
}
