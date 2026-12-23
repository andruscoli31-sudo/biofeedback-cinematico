package com.biofeedback.kinematics.dsp

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Filtro complementare non lineare (Mahony) per la fusione giroscopio + accelerometro.
 *
 *  - Il giroscopio viene integrato per ottenere la dinamica (buona sul breve termine, deriva sul lungo).
 *  - L'accelerometro fornisce la direzione della gravità, che corregge roll e pitch (non l'imbardata!).
 *  - Il guadagno di correzione è ridotto quando |a| si discosta da 1 g (accelerazioni dinamiche
 *    non devono essere interpretate come inclinazione).
 *
 * L'imbardata (yaw, rotazione attorno alla verticale) NON è osservabile senza magnetometro e
 * deriva lentamente: va considerata relativa e a breve termine.
 */
class OrientationFilter(
    /** Guadagno proporzionale (1/s). Più alto = si fida di più dell'accelerometro. */
    @Volatile var kp: Double = 1.2,
    /** Scostamento di |a| da g (m/s²) oltre il quale la correzione si annulla. */
    @Volatile var accTolerance: Double = 3.0,
    @Volatile var gravity: Double = G_STD
) {
    var q: Quat = Quat.IDENTITY
        private set
    private var initialized = false

    fun reset() { initialized = false; q = Quat.IDENTITY }

    /**
     * @param g velocità angolare (rad/s) già depurata dal bias, nel sistema del corpo
     * @param a accelerazione misurata (m/s²), nel sistema del corpo (include la gravità)
     */
    fun update(g: DoubleArray, a: DoubleArray, dt: Double): Quat {
        val an = sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])
        if (!initialized) {
            if (an < 1.0) return q
            q = Quat.fromGravity(a[0], a[1], a[2]); initialized = true
            return q
        }
        var gx = g[0]; var gy = g[1]; var gz = g[2]
        if (an > 1.0) {
            val ux = a[0] / an; val uy = a[1] / an; val uz = a[2] / an
            // direzione verticale stimata nel sistema del corpo (terza riga della matrice di rotazione)
            val vx = 2 * (q.x * q.z - q.w * q.y)
            val vy = 2 * (q.y * q.z + q.w * q.x)
            val vz = q.w * q.w - q.x * q.x - q.y * q.y + q.z * q.z
            // errore = u × v
            val ex = uy * vz - uz * vy
            val ey = uz * vx - ux * vz
            val ez = ux * vy - uy * vx
            val trust = (1.0 - abs(an - gravity) / accTolerance).coerceIn(0.0, 1.0)
            val k = kp * trust
            gx += k * ex; gy += k * ey; gz += k * ez
        }
        // q̇ = ½ q ⊗ (0, ω)
        val qd = q * Quat(0.0, gx, gy, gz)
        q = Quat(
            q.w + 0.5 * qd.w * dt,
            q.x + 0.5 * qd.x * dt,
            q.y + 0.5 * qd.y * dt,
            q.z + 0.5 * qd.z * dt
        ).normalized()
        return q
    }
}
