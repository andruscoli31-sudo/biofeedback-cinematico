package com.biofeedback.kinematics.calibration

import com.biofeedback.kinematics.dsp.DEG2RAD
import com.biofeedback.kinematics.dsp.G_STD
import com.biofeedback.kinematics.dsp.RAD2DEG
import com.biofeedback.kinematics.dsp.RunningStats
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Raccolta dati per le fasi di calibrazione guidata.
 *  - Fase ASSI: l'operatore esegue alcuni movimenti lenti nel piano principale; si misura
 *    l'energia del giroscopio per asse → asse principale di movimento.
 *  - Fase ZERO: dispositivo fermo nella posizione di partenza; si misurano bias del giroscopio,
 *    gravità, rumore (→ soglie di quiete suggerite).
 */
class Calibrator {

    enum class Phase { IDLE, AXES, ZERO }

    var phase = Phase.IDLE; private set
    var progress = 0f; private set
    var message = ""; private set
    var finishedPhase: Phase? = null; private set

    private var t0 = 0L
    private val axisEnergy = DoubleArray(3)
    private val gyroMean = Array(3) { RunningStats() }
    private val accNorm = RunningStats()
    private var samples = 0L

    // risultati
    var primaryAxis = 2; private set
    var axisShare = doubleArrayOf(0.0, 0.0, 1.0); private set
    var axisMotionRmsDegS = 0.0; private set
    var gyroBias = DoubleArray(3); private set
    var gyroNoiseDegS = 0.0; private set
    var accNoise = 0.0; private set
    var gravity = G_STD; private set
    var zeroValid = false; private set
    var axesValid = false; private set

    val axesDurationS = 6.0
    val zeroDurationS = 4.0

    fun start(p: Phase) {
        phase = p; progress = 0f; t0 = 0L; samples = 0; finishedPhase = null
        axisEnergy.fill(0.0); gyroMean.forEach { it.reset() }; accNorm.reset()
        message = if (p == Phase.AXES) "Eseguire 3-4 movimenti lenti e ampi nel piano principale (es. flesso-estensione)"
        else "Mantenere il segmento IMMOBILE nella posizione di partenza"
    }

    fun cancel() { phase = Phase.IDLE; progress = 0f }

    /** @return true quando la fase è terminata con questo campione */
    fun feed(tNs: Long, ax: Double, ay: Double, az: Double, gx: Double, gy: Double, gz: Double): Boolean {
        if (phase == Phase.IDLE) return false
        if (t0 == 0L) t0 = tNs
        val el = (tNs - t0) / 1e9
        val dur = if (phase == Phase.AXES) axesDurationS else zeroDurationS
        samples++
        if (phase == Phase.AXES) {
            axisEnergy[0] += gx * gx; axisEnergy[1] += gy * gy; axisEnergy[2] += gz * gz
        } else if (el > 0.5) {                       // scarta il primo mezzo secondo (assestamento)
            gyroMean[0].add(gx); gyroMean[1].add(gy); gyroMean[2].add(gz)
            accNorm.add(sqrt(ax * ax + ay * ay + az * az))
        }
        progress = (el / dur).toFloat().coerceIn(0f, 1f)
        if (el >= dur) { finish(); return true }
        return false
    }

    private fun finish() {
        val p = phase
        if (p == Phase.AXES) {
            val tot = axisEnergy.sum()
            if (samples > 0 && tot > 0) {
                axisShare = DoubleArray(3) { axisEnergy[it] / tot }
                primaryAxis = axisShare.indices.maxByOrNull { axisShare[it] } ?: 2
                axisMotionRmsDegS = sqrt(tot / samples) * RAD2DEG
            }
            axesValid = axisMotionRmsDegS > 10.0
            message = if (axesValid)
                "Asse principale: ${listOf("X", "Y", "Z")[primaryAxis]} (${"%.0f".format(axisShare[primaryAxis] * 100)} % dell'energia)"
            else "Movimento insufficiente (RMS ${"%.1f".format(axisMotionRmsDegS)} °/s): ripetere"
        } else if (p == Phase.ZERO) {
            gyroBias = DoubleArray(3) { gyroMean[it].mean }
            gyroNoiseDegS = sqrt((0..2).sumOf { gyroMean[it].std * gyroMean[it].std } / 3.0) * RAD2DEG
            accNoise = accNorm.std
            gravity = if (accNorm.n > 10) accNorm.mean else G_STD
            val biasDeg = sqrt(gyroBias.sumOf { it * it }) * RAD2DEG
            zeroValid = gyroNoiseDegS < 3.0 && biasDeg < 15.0 && accNorm.n > 20
            message = if (zeroValid) "Posizione di partenza acquisita"
            else "Dispositivo non abbastanza fermo (rumore ${"%.1f".format(gyroNoiseDegS)} °/s): ripetere"
        }
        finishedPhase = p
        phase = Phase.IDLE
        progress = 1f
    }

    /** Soglie di quiete suggerite a partire dal rumore misurato. */
    fun suggestedQuietAcc() = (6 * accNoise + 0.15).coerceIn(0.2, 1.0)
    fun suggestedQuietGyro() = (6 * gyroNoiseDegS).coerceIn(2.0, 10.0)

    /** Controlli di verifica del corretto funzionamento dei sensori. */
    fun buildChecks(requestedHz: Int, measuredHz: Double, hasAccel: Boolean, hasGyro: Boolean): List<CalibrationCheck> {
        val biasDeg = sqrt(gyroBias.sumOf { it * it }) * RAD2DEG
        return listOf(
            CalibrationCheck("Accelerometro presente", hasAccel, if (hasAccel) "OK" else "assente"),
            CalibrationCheck("Giroscopio presente", hasGyro, if (hasGyro) "OK" else "assente"),
            CalibrationCheck("Frequenza di campionamento", measuredHz >= 0.85 * requestedHz,
                "richiesta $requestedHz Hz, misurata ${"%.0f".format(measuredHz)} Hz"),
            CalibrationCheck("Modulo della gravità", abs(gravity - G_STD) < 0.5,
                "${"%.2f".format(gravity)} m/s² (atteso 9.81 ± 0.5)"),
            CalibrationCheck("Rumore giroscopio a riposo", gyroNoiseDegS < 1.5,
                "${"%.2f".format(gyroNoiseDegS)} °/s (atteso < 1.5)"),
            CalibrationCheck("Bias giroscopio", biasDeg < 5.0, "${"%.2f".format(biasDeg)} °/s (atteso < 5)"),
            CalibrationCheck("Asse principale identificato", axesValid,
                if (axesValid) "asse ${listOf("X", "Y", "Z")[primaryAxis]}" else "movimento insufficiente"),
            CalibrationCheck("Posizione di partenza stabile", zeroValid, if (zeroValid) "OK" else "dispositivo non fermo")
        )
    }
}
