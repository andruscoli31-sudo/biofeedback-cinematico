package com.biofeedback.kinematics.dsp

/**
 * Rilevatore di quiete con isteresi.
 *  - Entra in quiete quando tutte le condizioni attive restano sotto soglia per [minDurationS].
 *  - Esce solo quando una grandezza supera soglia × (1 + tolleranza): tollera le piccole
 *    oscillazioni fisiologiche senza "sfarfallare".
 */
class QuietDetector(
    @Volatile var accThreshold: Double?,      // m/s²   (null = condizione disattivata)
    @Volatile var gyroThreshold: Double?,     // °/s    (null = condizione disattivata)
    @Volatile var minDurationS: Double,
    @Volatile var tolerance: Double = 0.3
) {
    var quiet = false; private set
    /** Tempo (s) trascorso in quiete (0 se in movimento). */
    var quietTimeS = 0.0; private set
    private var below = 0.0

    fun update(linAcc: Double, gyroDegS: Double, dt: Double): Boolean {
        val k = if (quiet) 1.0 + tolerance else 1.0
        val okAcc = accThreshold?.let { linAcc <= it * k } ?: true
        val okGyro = gyroThreshold?.let { gyroDegS <= it * k } ?: true
        if (okAcc && okGyro) {
            below += dt
            if (!quiet && below >= minDurationS) quiet = true
        } else {
            below = 0.0; quiet = false
        }
        quietTimeS = if (quiet) quietTimeS + dt else 0.0
        return quiet
    }

    fun reset() { quiet = false; below = 0.0; quietTimeS = 0.0 }
}
