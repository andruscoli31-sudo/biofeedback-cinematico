package com.biofeedback.kinematics

import com.biofeedback.kinematics.core.KinematicsEngine
import com.biofeedback.kinematics.core.SensorSample
import com.biofeedback.kinematics.dsp.DistanceReliability
import com.biofeedback.kinematics.dsp.G_STD
import com.biofeedback.kinematics.dsp.OrientationFilter
import com.biofeedback.kinematics.dsp.OscillationAnalyzer
import com.biofeedback.kinematics.dsp.Quat
import com.biofeedback.kinematics.dsp.QuietDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class DspTest {
    private val dt = 0.01
    private fun ns(i: Int) = (i * 1e7).toLong() + 1_000_000_000L

    @Test fun quaternionRotateGravityIsVertical() {
        // dispositivo inclinato di 30° attorno a X: la lettura dell'accelerometro deve tornare verticale nel mondo
        val th = 30 * PI / 180
        val a = doubleArrayOf(0.0, G_STD * sin(th), G_STD * cos(th))
        val q = Quat.fromGravity(a[0], a[1], a[2])
        val w = q.rotate(a)
        assertEquals(0.0, w[0], 1e-6); assertEquals(0.0, w[1], 1e-6); assertEquals(G_STD, w[2], 1e-6)
        assertEquals(30.0, q.eulerDeg()[0], 1e-6)
    }

    @Test fun orientationFollowsGyroRotationAboutX() {
        // rotazione di 90° attorno a X in 1.5 s, con bias del giroscopio non compensato 0.5 °/s
        val f = OrientationFilter()
        var q = Quat.IDENTITY
        val omega = (PI / 2) / 1.5
        val n = 150
        for (i in 0..n + 150) {
            val th = if (i <= n) omega * i * dt else PI / 2
            val a = doubleArrayOf(0.0, G_STD * sin(th), G_STD * cos(th))
            val w = if (i <= n) omega else 0.0
            q = f.update(doubleArrayOf(w + 0.5 * PI / 180, 0.0, 0.0), a, dt)
        }
        val e = q.eulerDeg()
        assertEquals(90.0, e[0], 2.5)
        assertEquals(0.0, e[1], 2.5)
    }

    @Test fun dynamicAccelerationDoesNotCorruptTilt() {
        // dispositivo fermo orizzontale ma con forte spinta laterale di 0.5 s: l'inclinazione non deve spostarsi molto
        val f = OrientationFilter()
        var q = Quat.IDENTITY
        for (i in 0..300) {
            val push = if (i in 100..150) 6.0 else 0.0
            q = f.update(doubleArrayOf(0.0, 0.0, 0.0), doubleArrayOf(push, 0.0, G_STD), dt)
        }
        assertTrue(abs(q.eulerDeg()[1]) < 6.0)
    }

    @Test fun quietDetectorHysteresis() {
        val d = QuietDetector(0.3, 4.0, 0.5, 0.5)
        var t = 0.0
        while (t < 0.4) { d.update(0.1, 1.0, dt); t += dt }
        assertFalse(d.quiet)
        while (t < 0.7) { d.update(0.1, 1.0, dt); t += dt }
        assertTrue(d.quiet)
        d.update(0.40, 1.0, dt)                 // 0.3 < 0.40 < 0.3*1.5: la tolleranza lo mantiene in quiete
        assertTrue(d.quiet)
        d.update(0.60, 1.0, dt)
        assertFalse(d.quiet)
        d.accThreshold = null; d.gyroThreshold = 4.0     // condizione accelerazione disattivata (OFF)
        repeat(100) { d.update(5.0, 1.0, dt) }
        assertTrue(d.quiet)
    }

    @Test fun oscillationCountFrequencyRegularity() {
        val o = OscillationAnalyzer(3.0)
        var i = 0
        while (i < 1000) { o.update(10 * sin(2 * PI * 1.0 * i * dt), i * dt); i++ }
        assertTrue("count ${o.count}", o.count in 9..11)
        assertEquals(1.0, o.frequencyHz, 0.05)
        assertEquals(20.0, o.lastAmplitudeDeg, 1.0)
        assertTrue("regolarità ${o.regularity}", o.regularity > 90)

        val r = Random(1)
        val o2 = OscillationAnalyzer(3.0)
        var ph = 0.0
        for (k in 0 until 3000) {
            val f = 0.7 + 1.2 * (0.5 + 0.5 * sin(k * 0.002))    // frequenza variabile
            ph += 2 * PI * f * dt
            o2.update((8 + 8 * r.nextDouble()) * sin(ph), k * dt)
        }
        assertTrue("regolarità irregolare ${o2.regularity}", o2.regularity < 70)
    }

    @Test fun noiseBelowHysteresisIsNotCounted() {
        val o = OscillationAnalyzer(3.0)
        val r = Random(2)
        for (k in 0 until 2000) o.update(r.nextGaussian() * 0.2, k * dt)
        assertEquals(0, o.count)
    }

    /** Spinta lineare nota: a = A sin(2πt/T) per T = 1 s → spostamento = A T² / 2π. */
    @Test fun linearDisplacementWithZuptAndReliability() {
        val e = KinematicsEngine()
        val r = Random(3)
        val A = 2.0; val T = 1.0
        val expected = A * T * T / (2 * PI)
        var i = 0
        fun feed(ax: Double) {
            e.process(SensorSample(ns(i), ax + r.nextGaussian() * 0.02, r.nextGaussian() * 0.02, G_STD + r.nextGaussian() * 0.02,
                r.nextGaussian() * 0.002, r.nextGaussian() * 0.002, r.nextGaussian() * 0.002)); i++
        }
        repeat(150) { feed(0.0) }                                         // 1.5 s fermo
        var maxDisp = 0.0
        for (k in 0 until 100) { feed(A * sin(2 * PI * k * dt / T)); maxDisp = maxOf(maxDisp, e.last.displacement.takeIf { !it.isNaN() } ?: 0.0) }
        repeat(200) { feed(0.0) }                                         // fermo: ZUPT chiude il segmento
        val s = e.last
        assertEquals(1, s.segments)
        assertEquals(expected, s.lastSegmentDisplacement, expected * 0.25)
        assertTrue("dist attendibile ${s.distanceReliable} / incerta ${s.distanceUncertain}", s.distanceReliable + s.distanceUncertain in expected * 0.7..expected * 1.4)
        assertTrue(s.quiet)
        assertEquals(0.0, s.speed, 1e-9)
    }

    @Test fun longMovementBecomesUnavailable() {
        val e = KinematicsEngine()
        var i = 0
        // movimento "continuo" con accelerazione 0.3 m/s² che non si ferma mai per 12 s: la deriva è incontrollabile
        repeat(150) { e.process(SensorSample(ns(i++), 0.0, 0.0, G_STD, 0.0, 0.0, 0.0)) }
        var sawHigh = false; var sawUnavailable = false
        repeat(1200) { k ->
            e.process(SensorSample(ns(i++), 0.8 * sin(k * 0.02), 0.0, G_STD, 0.0, 0.3, 0.0))
            if (e.last.reliability == DistanceReliability.HIGH_UNCERTAINTY) sawHigh = true
            if (e.last.reliability == DistanceReliability.UNAVAILABLE) sawUnavailable = true
        }
        assertTrue(sawHigh); assertTrue(sawUnavailable)
        assertTrue(e.last.displacement.isNaN())     // mai mostrata come misura
        assertTrue(e.last.speed.isNaN())
    }

    @Test fun engineAnglesAndZeroing() {
        val e = KinematicsEngine()
        e.primaryAxis = 0
        var i = 0
        repeat(100) { e.process(SensorSample(ns(i++), 0.0, 0.0, G_STD, 0.0, 0.0, 0.0)) }
        e.zeroAngles()
        val omega = PI / 2 / 1.0
        for (k in 0..100) {
            val th = omega * k * dt
            e.process(SensorSample(ns(i++), 0.0, G_STD * sin(th), G_STD * cos(th), omega, 0.0, 0.0))
        }
        assertEquals(90.0, e.last.roll, 3.0)
        assertEquals(90.0, e.last.tilt, 3.0)
        assertEquals(90.0, e.last.primaryAngle, 3.0)
    }
}
