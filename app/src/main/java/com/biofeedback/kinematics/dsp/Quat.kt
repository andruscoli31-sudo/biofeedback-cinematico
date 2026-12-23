package com.biofeedback.kinematics.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

const val RAD2DEG = 180.0 / PI
const val DEG2RAD = PI / 180.0
const val G_STD = 9.80665

/**
 * Quaternione unitario (w, x, y, z).
 * Convenzione: q ruota i vettori dal sistema del corpo (smartphone) al sistema mondo (Z verso l'alto).
 */
data class Quat(val w: Double, val x: Double, val y: Double, val z: Double) {

    operator fun times(o: Quat) = Quat(
        w * o.w - x * o.x - y * o.y - z * o.z,
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w
    )

    fun conj() = Quat(w, -x, -y, -z)

    fun normalized(): Quat {
        val n = sqrt(w * w + x * x + y * y + z * z)
        return if (n < 1e-12) IDENTITY else Quat(w / n, x / n, y / n, z / n)
    }

    /** Ruota il vettore v (corpo → mondo). */
    fun rotate(v: DoubleArray): DoubleArray {
        val r00 = 1 - 2 * (y * y + z * z); val r01 = 2 * (x * y - w * z); val r02 = 2 * (x * z + w * y)
        val r10 = 2 * (x * y + w * z); val r11 = 1 - 2 * (x * x + z * z); val r12 = 2 * (y * z - w * x)
        val r20 = 2 * (x * z - w * y); val r21 = 2 * (y * z + w * x); val r22 = 1 - 2 * (x * x + y * y)
        return doubleArrayOf(
            r00 * v[0] + r01 * v[1] + r02 * v[2],
            r10 * v[0] + r11 * v[1] + r12 * v[2],
            r20 * v[0] + r21 * v[1] + r22 * v[2]
        )
    }

    /** Angolo di rotazione totale (gradi) rappresentato dal quaternione, 0..180. */
    fun totalAngleDeg(): Double = 2.0 * acos(abs(w).coerceIn(0.0, 1.0)) * RAD2DEG

    /** Angoli di Tait-Bryan ZYX in gradi: roll (asse X), pitch (asse Y), yaw (asse Z). */
    fun eulerDeg(): DoubleArray {
        val roll = atan2(2 * (w * x + y * z), 1 - 2 * (x * x + y * y))
        val pitch = asin((2 * (w * y - z * x)).coerceIn(-1.0, 1.0))
        val yaw = atan2(2 * (w * z + x * y), 1 - 2 * (y * y + z * z))
        return doubleArrayOf(roll * RAD2DEG, pitch * RAD2DEG, yaw * RAD2DEG)
    }

    companion object {
        val IDENTITY = Quat(1.0, 0.0, 0.0, 0.0)

        /**
         * Orientamento iniziale dalla sola gravità (imbardata arbitraria = 0).
         * (ax, ay, az): lettura dell'accelerometro a riposo (punta verso l'alto).
         */
        fun fromGravity(ax: Double, ay: Double, az: Double): Quat {
            val n = sqrt(ax * ax + ay * ay + az * az)
            if (n < 1e-6) return IDENTITY
            val ux = ax / n; val uy = ay / n; val uz = az / n
            // rotazione che porta u su ez: asse = u × ez = (uy, -ux, 0), w = 1 + u·ez
            if (1.0 + uz < 1e-9) return Quat(0.0, 1.0, 0.0, 0.0)
            return Quat(1.0 + uz, uy, -ux, 0.0).normalized()
        }
    }
}
