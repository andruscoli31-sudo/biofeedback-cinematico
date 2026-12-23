package com.biofeedback.kinematics.dsp

import kotlin.math.abs

/**
 * Conteggio e caratterizzazione delle oscillazioni su un segnale scalare (angolo in gradi).
 * Algoritmo "zig-zag" con isteresi: un estremo è confermato solo quando il segnale
 * si è allontanato da esso di almeno [minAmplitudeDeg].
 */
class OscillationAnalyzer(@Volatile var minAmplitudeDeg: Double = 3.0, private val window: Int = 8) {

    var count = 0; private set
    /** Ampiezza picco-picco dell'ultima semi-oscillazione (°). */
    var lastAmplitudeDeg = 0.0; private set
    var meanAmplitudeDeg = 0.0; private set
    var frequencyHz = 0.0; private set
    /** Variabilità (coefficiente di variazione medio di periodo e ampiezza), 0..1+; NaN se dati insufficienti. */
    var variability = Double.NaN; private set
    /** Regolarità 0..100 (100 = oscillazioni identiche); NaN se dati insufficienti. */
    var regularity = Double.NaN; private set

    private var dir = 0                     // +1 sale, -1 scende, 0 non determinato
    private var ext = 0.0; private var extT = 0.0
    private var lo = 0.0; private var loT = 0.0; private var hi = 0.0; private var hiT = 0.0
    private var started = false
    private var prevExtremeV = Double.NaN
    private var lastPeakT = Double.NaN
    private var lastEventT = 0.0
    private val amps = ArrayDeque<Double>()
    private val periods = ArrayDeque<Double>()

    fun reset() {
        count = 0; lastAmplitudeDeg = 0.0; meanAmplitudeDeg = 0.0; frequencyHz = 0.0
        variability = Double.NaN; regularity = Double.NaN
        dir = 0; started = false; prevExtremeV = Double.NaN; lastPeakT = Double.NaN
        amps.clear(); periods.clear()
    }

    /** @param t tempo in secondi (monotono) */
    fun update(x: Double, t: Double) {
        val h = minAmplitudeDeg
        if (!started) { lo = x; loT = t; hi = x; hiT = t; started = true; lastEventT = t; return }
        when (dir) {
            0 -> {
                if (x < lo) { lo = x; loT = t }
                if (x > hi) { hi = x; hiT = t }
                if (x - lo >= h) { dir = 1; ext = x; extT = t; prevExtremeV = lo }
                else if (hi - x >= h) { dir = -1; ext = x; extT = t; prevExtremeV = hi }
            }
            1 -> {
                if (x > ext) { ext = x; extT = t }
                else if (ext - x >= h) { register(ext, extT, true); dir = -1; ext = x; extT = t }
            }
            else -> {
                if (x < ext) { ext = x; extT = t }
                else if (x - ext >= h) { register(ext, extT, false); dir = 1; ext = x; extT = t }
            }
        }
        // nessun estremo da > 3 s: il movimento oscillatorio è terminato
        if (t - lastEventT > 3.0 && frequencyHz > 0.0) { frequencyHz = 0.0 }
    }

    private fun register(v: Double, t: Double, isPeak: Boolean) {
        lastEventT = t
        if (!prevExtremeV.isNaN()) {
            val amp = abs(v - prevExtremeV)
            lastAmplitudeDeg = amp
            push(amps, amp)
            meanAmplitudeDeg = amps.average()
        }
        prevExtremeV = v
        if (isPeak) {
            count++
            if (!lastPeakT.isNaN()) {
                val p = t - lastPeakT
                if (p > 0.05 && p < 10.0) {
                    push(periods, p)
                    frequencyHz = 1.0 / periods.average()
                }
            }
            lastPeakT = t
        }
        val cvA = coefficientOfVariation(amps.toList())
        val cvP = coefficientOfVariation(periods.toList())
        if (!cvA.isNaN() && !cvP.isNaN() && periods.size >= 3) {
            variability = (cvA + cvP) / 2.0
            regularity = (100.0 * (1.0 - (variability / 0.5))).coerceIn(0.0, 100.0)
        }
    }

    private fun push(q: ArrayDeque<Double>, v: Double) { q.addLast(v); while (q.size > window) q.removeFirst() }
}
