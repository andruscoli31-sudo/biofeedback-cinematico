package com.biofeedback.kinematics.dsp

import kotlin.math.sqrt

enum class DistanceReliability(val label: String) {
    RELIABLE("Attendibile"),
    HIGH_UNCERTAINTY("Incertezza elevata"),
    UNAVAILABLE("Non disponibile")
}

/**
 * Stima di velocità e spostamento lineare per doppia integrazione dell'accelerazione "lineare"
 * (gravità rimossa), con correzione della deriva tramite Zero-Velocity Update (ZUPT).
 *
 * ATTENZIONE: la doppia integrazione di un'accelerometro MEMS NON fornisce una misura assoluta.
 * L'errore di posizione cresce con t² (σ ≈ ½·b·t², b = bias efficace in m/s², dovuto a
 * errore di inclinazione, bias e rumore). Per questo ogni stima è classificata:
 *   - ATTENDIBILE        σ ≤ [reliableSigmaM] (6 cm)  e  σ ≤ 25 % del percorso
 *   - INCERTEZZA ELEVATA σ ≤ [uncertainSigmaM]
 *   - NON DISPONIBILE    oltre
 */
class LinearMotionEstimator(
    @Volatile var effectiveBias: Double = 0.08,
    @Volatile var reliableSigmaM: Double = 0.06,
    @Volatile var uncertainSigmaM: Double = 0.5
) {
    /** Velocità (3D, mondo) e posizione dall'inizio del segmento di movimento. */
    private val v = DoubleArray(3)
    private val p = DoubleArray(3)
    private val vShort = DoubleArray(3)

    private val segV = ArrayList<DoubleArray>()
    private val segDt = ArrayList<Double>()
    var segmentTimeS = 0.0; private set
    private var segPeakSpeed = 0.0

    // risultati correnti
    var speed = 0.0; private set                 // |v| m/s
    var displacement = 0.0; private set          // |p| m (dall'inizio del segmento)
    var sigma = 0.0; private set                 // incertezza stimata (m)
    var reliability = DistanceReliability.RELIABLE; private set

    /** Accelerazione lungo la direzione del moto (m/s²): >0 accelera, <0 decelera. */
    var aParallel = 0.0; private set
    /** Velocità a memoria breve (leaky) usata solo per direzione/profilo, non per lo spostamento. */
    var shortSpeed = 0.0; private set

    // totali di sessione
    var distanceReliable = 0.0; private set
    var distanceUncertain = 0.0; private set
    var segmentsUnavailable = 0; private set
    var segments = 0; private set
    var lastSegmentDisplacement = 0.0; private set
    var peakSpeed = 0.0; private set
    private var movingTime = 0.0
    private var movingPath = 0.0
    val meanSpeed: Double get() = if (movingTime > 0) movingPath / movingTime else 0.0

    private val leakTau = 1.0

    fun reset() {
        v.fill(0.0); p.fill(0.0); vShort.fill(0.0); segV.clear(); segDt.clear(); segmentTimeS = 0.0
        segPeakSpeed = 0.0; speed = 0.0; displacement = 0.0; sigma = 0.0
        reliability = DistanceReliability.RELIABLE; aParallel = 0.0; shortSpeed = 0.0
        distanceReliable = 0.0; distanceUncertain = 0.0; segmentsUnavailable = 0; segments = 0
        lastSegmentDisplacement = 0.0; peakSpeed = 0.0; movingTime = 0.0; movingPath = 0.0
    }

    /**
     * @param a accelerazione lineare nel sistema mondo (gravità rimossa), m/s²
     * @param zeroVelocity true se il dispositivo è fermo (quiete rilevata)
     */
    fun update(a: DoubleArray, dt: Double, zeroVelocity: Boolean) {
        if (zeroVelocity) {
            if (segV.isNotEmpty()) endSegment()
            v.fill(0.0); p.fill(0.0); vShort.fill(0.0)
            segmentTimeS = 0.0; segPeakSpeed = 0.0
            speed = 0.0; displacement = 0.0; sigma = 0.0; shortSpeed = 0.0; aParallel = 0.0
            reliability = DistanceReliability.RELIABLE
            return
        }
        for (i in 0..2) {
            v[i] += a[i] * dt
            p[i] += v[i] * dt
            vShort[i] += (a[i] - vShort[i] / leakTau) * dt
        }
        segV.add(v.copyOf()); segDt.add(dt)
        if (segV.size > 60_000) { segV.removeAt(0); segDt.removeAt(0) }
        segmentTimeS += dt
        speed = norm3(v); displacement = norm3(p)
        if (speed > segPeakSpeed) segPeakSpeed = speed
        if (speed > peakSpeed && segmentTimeS < 6.0) peakSpeed = speed
        sigma = 0.5 * effectiveBias * segmentTimeS * segmentTimeS
        reliability = classify(sigma, displacement)

        shortSpeed = norm3(vShort)
        aParallel = if (shortSpeed > 0.03)
            (a[0] * vShort[0] + a[1] * vShort[1] + a[2] * vShort[2]) / shortSpeed else 0.0
    }

    private fun classify(sigma: Double, path: Double): DistanceReliability = when {
        sigma <= reliableSigmaM && sigma <= 0.25 * path -> DistanceReliability.RELIABLE
        sigma <= uncertainSigmaM -> DistanceReliability.HIGH_UNCERTAINTY
        else -> DistanceReliability.UNAVAILABLE
    }

    /** Chiude il segmento: rimuove la deriva (la velocità finale deve essere 0) e aggiorna i totali. */
    private fun endSegment() {
        val n = segV.size
        val vEnd = v.copyOf()
        var path = 0.0
        val pos = DoubleArray(3)
        var t = 0.0
        for (i in 0 until n) {
            val f = (i + 1).toDouble() / n
            val d = segDt[i]
            val cx = segV[i][0] - vEnd[0] * f
            val cy = segV[i][1] - vEnd[1] * f
            val cz = segV[i][2] - vEnd[2] * f
            path += sqrt(cx * cx + cy * cy + cz * cz) * d
            pos[0] += cx * d; pos[1] += cy * d; pos[2] += cz * d
            t += d
        }
        val net = norm3(pos)
        val sig = 0.5 * effectiveBias * t * t
        val isMovement = segPeakSpeed > 0.05 && path > 0.01
        if (isMovement) {
            segments++
            lastSegmentDisplacement = net
            when (classify(sig, path)) {
                DistanceReliability.RELIABLE -> distanceReliable += path
                DistanceReliability.HIGH_UNCERTAINTY -> distanceUncertain += path
                DistanceReliability.UNAVAILABLE -> segmentsUnavailable++
            }
            if (sig <= uncertainSigmaM) { movingTime += t; movingPath += path }
        }
        segV.clear(); segDt.clear()
    }
}
