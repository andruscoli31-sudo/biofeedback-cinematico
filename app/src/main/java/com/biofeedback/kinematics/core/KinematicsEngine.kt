package com.biofeedback.kinematics.core

import com.biofeedback.kinematics.calibration.CalibrationRecord
import com.biofeedback.kinematics.dsp.G_STD
import com.biofeedback.kinematics.dsp.LinearMotionEstimator
import com.biofeedback.kinematics.dsp.LowPass
import com.biofeedback.kinematics.dsp.LowPass3
import com.biofeedback.kinematics.dsp.OrientationFilter
import com.biofeedback.kinematics.dsp.OscillationAnalyzer
import com.biofeedback.kinematics.dsp.Quat
import com.biofeedback.kinematics.dsp.QuietDetector
import com.biofeedback.kinematics.dsp.RAD2DEG
import com.biofeedback.kinematics.dsp.DistanceReliability
import com.biofeedback.kinematics.dsp.norm3
import kotlin.math.sqrt

/**
 * Pipeline di elaborazione, eseguita campione per campione sul thread dei sensori.
 * Puro Kotlin (nessuna dipendenza Android) → testabile con JUnit.
 */
class KinematicsEngine {

    private val filter = OrientationFilter()
    val linear = LinearMotionEstimator()
    val osc = OscillationAnalyzer()
    /** Rilevatore di quiete interno, usato per lo ZUPT (soglie dalla calibrazione). */
    val zupt = QuietDetector(0.35, 4.0, 0.15, 0.3)

    @Volatile var gyroBias = DoubleArray(3)
    @Volatile var gravity = G_STD
    @Volatile var primaryAxis = 2
    @Volatile private var qRef = Quat.IDENTITY
    @Volatile private var zeroRequested = false
    @Volatile var calibrated = false; private set

    private val lpGyro = LowPass3(0.02)
    private val lpLin = LowPass3(0.03)
    private val lpAngAcc = LowPass(0.05)
    private val lpRate = LowPass(0.08)
    private val lpJerk = LowPass(0.05)
    private val lpBaseline = LowPass(2.0)
    private var prevGyro: DoubleArray? = null
    private var prevMag = 0.0
    private var prevLin: DoubleArray? = null

    private var t0Ns = 0L
    private var lastNs = 0L
    private var rateHz = 0.0
    private var firstTick = true

    val charts = ChartBuffers()
    private var lastChartS = -1.0

    var last = KinematicState(); private set
    val currentQuat: Quat get() = filter.q

    fun applyCalibration(c: CalibrationRecord) {
        gyroBias = c.gyroBiasRadS.toDoubleArray()
        gravity = c.gravityMs2
        filter.gravity = c.gravityMs2
        primaryAxis = c.primaryAxis
        qRef = Quat(c.referenceQuat[0], c.referenceQuat[1], c.referenceQuat[2], c.referenceQuat[3])
        zupt.accThreshold = (c.suggestedQuietAcc * 1.2).coerceAtLeast(0.2)
        zupt.gyroThreshold = (c.suggestedQuietGyro * 1.2).coerceAtLeast(2.0)
        linear.effectiveBias = (0.06 + 2.0 * c.accNoiseMs2).coerceIn(0.06, 0.3)
        calibrated = true
    }

    /** Azzera gli angoli: la posizione attuale diventa l'origine. */
    fun zeroAngles() { zeroRequested = true }

    /** Azzera conteggi/distanze/oscillazioni (non l'orientamento né la calibrazione). */
    fun resetSession() {
        linear.reset(); osc.reset(); zupt.reset(); lastChartS = -1.0
    }

    fun process(s: SensorSample): KinematicState {
        if (firstTick) { t0Ns = s.tNs; lastNs = s.tNs; firstTick = false }
        var dt = (s.tNs - lastNs) / 1e9
        lastNs = s.tNs
        if (dt <= 0.0 || dt > 0.25) dt = 0.01
        val inst = 1.0 / dt
        rateHz = if (rateHz == 0.0) inst else rateHz + 0.02 * (inst - rateHz)
        val tS = (s.tNs - t0Ns) / 1e9

        // --- fusione sensori -------------------------------------------------------------
        val bias = gyroBias
        val g = doubleArrayOf(s.gx - bias[0], s.gy - bias[1], s.gz - bias[2])
        val a = doubleArrayOf(s.ax, s.ay, s.az)
        val q = filter.update(g, a, dt)
        if (zeroRequested) { qRef = q; zeroRequested = false; osc.reset() }
        val qRel = qRef.conj() * q
        val eul = qRel.eulerDeg()
        val tilt = qRel.totalAngleDeg()
        val primary = eul[primaryAxis.coerceIn(0, 2)]

        // --- cinematica angolare ---------------------------------------------------------
        val gs = lpGyro.update(g, dt)
        val gDeg = doubleArrayOf(gs[0] * RAD2DEG, gs[1] * RAD2DEG, gs[2] * RAD2DEG)
        val angVel = norm3(gDeg)
        val pg = prevGyro
        val angAccInst = if (pg == null) 0.0 else sqrt(
            (gDeg[0] - pg[0]).let { it * it } + (gDeg[1] - pg[1]).let { it * it } + (gDeg[2] - pg[2]).let { it * it }
        ) / dt
        prevGyro = gDeg
        val angAcc = lpAngAcc.update(angAccInst, dt)
        val rate = lpRate.update((angVel - prevMag) / dt, dt)
        prevMag = angVel

        // --- cinematica lineare ----------------------------------------------------------
        val aw = q.rotate(a)
        aw[2] -= gravity
        val al = lpLin.update(aw, dt)
        val linMag = norm3(al)
        val pl = prevLin
        val jerkInst = if (pl == null) 0.0 else sqrt(
            (al[0] - pl[0]).let { it * it } + (al[1] - pl[1]).let { it * it } + (al[2] - pl[2]).let { it * it }
        ) / dt
        prevLin = al
        val jerk = lpJerk.update(jerkInst, dt)

        val still = zupt.update(linMag, angVel, dt)
        linear.update(al, dt, still)

        // --- oscillazioni ----------------------------------------------------------------
        osc.update(primary, tS)
        val baseline = lpBaseline.update(primary, dt)

        val avail = linear.reliability != DistanceReliability.UNAVAILABLE
        val st = KinematicState(
            tNs = s.tNs, tS = tS,
            roll = eul[0], pitch = eul[1], yaw = eul[2], tilt = tilt, primaryAngle = primary,
            gx = gDeg[0], gy = gDeg[1], gz = gDeg[2], angVel = angVel, angAcc = angAcc, angSpeedRate = rate,
            linAcc = linMag, jerk = jerk, aParallel = linear.aParallel,
            speed = if (avail) linear.speed else Double.NaN,
            displacement = if (avail) linear.displacement else Double.NaN,
            sigma = linear.sigma, reliability = linear.reliability,
            distanceReliable = linear.distanceReliable, distanceUncertain = linear.distanceUncertain,
            segmentsUnavailable = linear.segmentsUnavailable, segments = linear.segments,
            lastSegmentDisplacement = linear.lastSegmentDisplacement,
            peakSpeed = linear.peakSpeed, meanSpeed = linear.meanSpeed,
            quiet = still, quietTimeS = zupt.quietTimeS,
            oscCount = osc.count, oscAmplitude = osc.lastAmplitudeDeg, oscMeanAmplitude = osc.meanAmplitudeDeg,
            oscFrequency = osc.frequencyHz, variability = osc.variability, regularity = osc.regularity,
            sampleRateHz = rateHz
        )
        last = st

        if (tS - lastChartS >= 0.04) {
            lastChartS = tS
            charts.push(
                mapOf(
                    Channel.ACC to floatArrayOf(linMag.toFloat()),
                    Channel.ANGVEL to floatArrayOf(angVel.toFloat()),
                    Channel.ANGLE to floatArrayOf(eul[0].toFloat(), eul[1].toFloat(), eul[2].toFloat()),
                    Channel.DISP to floatArrayOf(if (avail) linear.displacement.toFloat() else Float.NaN),
                    Channel.OSC to floatArrayOf((primary - baseline).toFloat())
                )
            )
        }
        return st
    }
}
