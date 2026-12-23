package com.biofeedback.kinematics

import com.biofeedback.kinematics.config.Comparator
import com.biofeedback.kinematics.config.DynamicsConfig
import com.biofeedback.kinematics.config.DynSource
import com.biofeedback.kinematics.config.EventRule
import com.biofeedback.kinematics.config.Metric
import com.biofeedback.kinematics.config.OutputSel
import com.biofeedback.kinematics.config.Param
import com.biofeedback.kinematics.config.Profile
import com.biofeedback.kinematics.config.QuietConfig
import com.biofeedback.kinematics.config.AppJson
import com.biofeedback.kinematics.config.DefaultProfiles
import com.biofeedback.kinematics.core.EventType
import com.biofeedback.kinematics.core.FeedbackEvent
import com.biofeedback.kinematics.core.KinematicState
import com.biofeedback.kinematics.feedback.FeedbackEngine
import com.biofeedback.kinematics.feedback.HapticOutput
import com.biofeedback.kinematics.feedback.Status
import com.biofeedback.kinematics.feedback.ToneSynth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class FeedbackTest {

    private class FakeHaptics : HapticOutput {
        var pulses = 0
        override fun pulse(intensity: Float, durationMs: Long) { pulses++ }
        override fun cancel() {}
    }

    private val synth = ToneSynth()
    private val hap = FakeHaptics()
    private fun engine(p: Profile) = FeedbackEngine(synth, hap).also { it.profile = p }
    private val off = DynamicsConfig(enabled = false)

    private fun st(i: Int, linAcc: Double = 0.0, angVel: Double = 0.0, rate: Double = 0.0, quiet: Boolean = false, tilt: Double = 0.0) =
        KinematicState(tNs = i * 10_000_000L + 1, tS = i * 0.01, linAcc = linAcc, angVel = angVel, angSpeedRate = rate,
            quiet = quiet, tilt = tilt, sampleRateHz = 100.0)

    private fun run(e: FeedbackEngine, n: Int, start: Int = 0, mk: (Int) -> KinematicState): List<FeedbackEvent> {
        val ev = ArrayList<FeedbackEvent>()
        for (i in start until start + n) ev += e.update(mk(i))
        return ev
    }

    @Test fun quietFeedbackStartsAfterMinDurationAndEnds() {
        val p = Profile(name = "t", quiet = QuietConfig(minDurationMs = Param(500f)), accel = off, decel = off)
        val e = engine(p)
        val ev1 = run(e, 30) { st(it, 0.05, 1.0, quiet = true) }
        assertTrue(ev1.none { it.source == "Quiete" })
        val ev2 = run(e, 40, 30) { st(it, 0.05, 1.0, quiet = true) }
        assertTrue(ev2.any { it.source == "Quiete" && it.type == EventType.START })
        assertEquals(Status.ACTIVE, e.frame().quiet)
        assertTrue(hap.pulses >= 1)
        val ev3 = run(e, 5, 70) { st(it, 3.0, 80.0) }
        assertTrue(ev3.any { it.source == "Quiete" && it.type == EventType.END })
        assertEquals(Status.IDLE, e.frame().quiet)
    }

    @Test fun accelerationToneRisesWithIntensityDecelerationToneFalls() {
        val p = Profile(name = "t", quiet = QuietConfig(enabled = false),
            accel = DynamicsConfig(enabled = true, source = DynSource.ANGULAR, threshold = Param(100f), fullScale = Param(500f)),
            decel = DynamicsConfig(enabled = true, source = DynSource.ANGULAR, threshold = Param(100f), fullScale = Param(500f)))
        val e = engine(p)
        run(e, 20) { st(it, rate = 200.0, angVel = 50.0) }
        val fLow = synth.accelVoice.targetFreq
        assertTrue(synth.accelVoice.targetAmp > 0 && synth.decelVoice.targetAmp == 0.0)
        run(e, 20, 20) { st(it, rate = 500.0, angVel = 50.0) }
        val fHigh = synth.accelVoice.targetFreq
        assertTrue("ascendente: $fLow → $fHigh", fHigh > fLow)

        run(e, 20, 40) { st(it, rate = -200.0, angVel = 50.0) }
        val dLow = synth.decelVoice.targetFreq
        assertTrue(synth.decelVoice.targetAmp > 0 && synth.accelVoice.targetAmp == 0.0)
        run(e, 20, 60) { st(it, rate = -500.0, angVel = 50.0) }
        val dHigh = synth.decelVoice.targetFreq
        assertTrue("discendente: $dLow → $dHigh", dHigh < dLow)
        run(e, 20, 80) { st(it, rate = 0.0, angVel = 5.0) }
        assertEquals(0.0, synth.decelVoice.targetAmp, 0.0)
    }

    @Test fun feedbacksAreIndependent() {
        val acc = DynamicsConfig(enabled = true, threshold = Param(100f))
        val e = engine(Profile(name = "t", quiet = QuietConfig(enabled = false), accel = acc, decel = off))
        run(e, 20) { st(it, rate = -600.0, angVel = 50.0) }              // decelerazione ma decel OFF
        assertEquals(0.0, synth.decelVoice.targetAmp, 0.0)
        assertEquals(Status.OFF, e.frame().decel)
        assertEquals(Status.OFF, e.frame().quiet)
    }

    @Test fun sensitivityAndParamOffChangeBehaviour() {
        val acc = DynamicsConfig(enabled = true, threshold = Param(300f))
        val base = Profile(name = "t", quiet = QuietConfig(enabled = false), accel = acc, decel = off)
        var e = engine(base)
        run(e, 20) { st(it, rate = 200.0, angVel = 50.0) }
        assertEquals(Status.IDLE, e.frame().accel)                     // 200 < 300
        e = engine(base.copy(general = base.general.copy(sensitivity = 2f)))   // soglia effettiva 150
        run(e, 20) { st(it, rate = 200.0, angVel = 50.0) }
        assertEquals(Status.ACTIVE, e.frame().accel)
        e = engine(base.copy(accel = acc.copy(threshold = Param(300f, false))))   // soglia OFF: proporzionale fin da subito
        run(e, 20) { st(it, rate = 50.0, angVel = 50.0) }
        assertEquals(Status.ACTIVE, e.frame().accel)
    }

    @Test fun ruleWithSeparateNegativeThreshold() {
        val rule = EventRule(name = "flessione/estensione", metric = Metric.ANGLE_PRIMARY, threshold = 45f,
            negThreshold = Param(20f, true), minDurationMs = Param(50f), out = OutputSel(false, false, true))
        val e = engine(Profile(name = "t", quiet = QuietConfig(enabled = false), accel = off, decel = off, rules = listOf(rule)))
        fun s(i: Int, a: Double) = st(i).copy(primaryAngle = a)
        var ev = run(e, 20) { s(it, 30.0) }
        assertTrue(ev.isEmpty())                                       // +30 < 45
        ev = run(e, 20, 20) { s(it, -30.0) }
        assertTrue(ev.any { it.type == EventType.START })              // −30 supera la soglia negativa 20
        assertTrue(e.frame().rules[0].flash)
    }

    @Test fun ruleNoOutputStillLogsEvent() {
        val rule = EventRule(name = "solo log", metric = Metric.ANG_VEL, threshold = 50f, out = OutputSel(false, false, false),
            minDurationMs = Param(0f, false))
        val e = engine(Profile(name = "t", quiet = QuietConfig(enabled = false), accel = off, decel = off, rules = listOf(rule)))
        val before = hap.pulses
        val ev = run(e, 10) { st(it, angVel = 100.0) }
        assertEquals("nessuno", ev.first().outputs)
        assertEquals(before, hap.pulses)
        assertFalse(e.frame().rules[0].flash)
    }

    @Test fun belowRuleOnlyWhileMoving() {
        val rule = EventRule(name = "troppo lento", metric = Metric.ANG_VEL, comparator = Comparator.BELOW, threshold = 10f,
            onlyWhileMoving = true, minDurationMs = Param(100f))
        val e = engine(Profile(name = "t", quiet = QuietConfig(enabled = false), accel = off, decel = off, rules = listOf(rule)))
        var ev = run(e, 30) { st(it, angVel = 2.0, quiet = true) }
        assertTrue(ev.isEmpty())                                       // fermo: nessuna segnalazione
        ev = run(e, 30, 30) { st(it, angVel = 2.0, quiet = false) }
        assertTrue(ev.any { it.type == EventType.START })
    }

    @Test fun unavailableDisplacementNeverTriggers() {
        val rule = EventRule(name = "distanza", metric = Metric.DISPLACEMENT, threshold = 0.1f, minDurationMs = Param(0f, false))
        val e = engine(Profile(name = "t", quiet = QuietConfig(enabled = false), accel = off, decel = off, rules = listOf(rule)))
        val ev = run(e, 20) { st(it).copy(displacement = Double.NaN) }
        assertTrue(ev.isEmpty())
    }

    @Test fun profilesSerializeAndSynthRenders() {
        DefaultProfiles.all().forEach {
            val s = AppJson.encodeToString(Profile.serializer(), it)
            assertEquals(it, AppJson.decodeFromString(Profile.serializer(), s))
        }
        // sintesi: tono a 1000 Hz → ~1000 attraversamenti per secondo ×2
        val sy = ToneSynth(44100)
        sy.accelVoice.targetFreq = 1000.0; sy.accelVoice.targetAmp = 0.8
        val buf = ShortArray(44100)
        sy.render(buf, buf.size)
        var zc = 0
        for (i in 1 until buf.size) if ((buf[i - 1] < 0) != (buf[i] < 0)) zc++
        assertTrue("zero crossings $zc", abs(zc - 2000) < 20)
        assertTrue(buf.maxOf { abs(it.toInt()) } > 5000)
    }
}
