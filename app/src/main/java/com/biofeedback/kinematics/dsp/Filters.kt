package com.biofeedback.kinematics.dsp

import kotlin.math.abs
import kotlin.math.sqrt

/** Passa-basso del primo ordine con costante di tempo tau (secondi). */
class LowPass(private val tau: Double, private var y: Double = 0.0) {
    private var init = false
    fun update(x: Double, dt: Double): Double {
        if (!init) { y = x; init = true; return y }
        val a = dt / (tau + dt)
        y += a * (x - y)
        return y
    }
    fun value() = y
    fun reset(v: Double = 0.0) { y = v; init = false }
}

/** Passa-basso vettoriale (3 componenti). */
class LowPass3(private val tau: Double) {
    private val f = Array(3) { LowPass(tau) }
    fun update(v: DoubleArray, dt: Double): DoubleArray =
        doubleArrayOf(f[0].update(v[0], dt), f[1].update(v[1], dt), f[2].update(v[2], dt))
    fun reset() = f.forEach { it.reset() }
}

/** Media e deviazione standard incrementali (Welford). */
class RunningStats {
    var n = 0L; private set
    var mean = 0.0; private set
    private var m2 = 0.0
    fun add(x: Double) { n++; val d = x - mean; mean += d / n; m2 += d * (x - mean) }
    val std: Double get() = if (n > 1) sqrt(m2 / (n - 1)) else 0.0
    fun reset() { n = 0; mean = 0.0; m2 = 0.0 }
}

fun norm3(v: DoubleArray) = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])

fun coefficientOfVariation(values: List<Double>): Double {
    if (values.size < 2) return Double.NaN
    val m = values.average()
    if (abs(m) < 1e-9) return Double.NaN
    val s = sqrt(values.sumOf { (it - m) * (it - m) } / (values.size - 1))
    return s / abs(m)
}
