package com.biofeedback.kinematics

import com.biofeedback.kinematics.config.Band
import com.biofeedback.kinematics.config.Comparator
import com.biofeedback.kinematics.config.PeakConfig
import com.biofeedback.kinematics.config.Timbre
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
            accel = DynamicsConfig(enabled = true, source = DynSource.ANGULAR, band = Band(100f, 600f)),
            decel = DynamicsConfig(enabled = true, source = DynSource.ANGULAR, band = Band(100f, 600f)))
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
        val acc = DynamicsConfig(enabled = true, band = Band(100f, 700f))
        val e = engine(Profile(name = "t", quiet = QuietConfig(enabled = false), accel = acc, decel = off))
        run(e, 20) { st(it, rate = -600.0, angVel = 50.0) }              // decelerazione ma decel OFF
        assertEquals(0.0, synth.decelVoice.targetAmp, 0.0)
        assertEquals(Status.OFF, e.frame().decel)
        assertEquals(Status.OFF, e.frame().quiet)
    }

    @Test fun sensitivityAndParamOffChangeBehaviour() {
        val acc = DynamicsConfig(enabled = true, band = Band(300f, 900f))
        val base = Profile(name = "t", quiet = QuietConfig(enabled = false), accel = acc, decel = off)
        var e = engine(base)
        run(e, 20) { st(it, rate = 200.0, angVel = 50.0) }
        assertEquals(Status.IDLE, e.frame().accel)                     // 200 < 300
        e = engine(base.copy(general = base.general.copy(sensitivity = 2f)))   // soglia effettiva 150
        run(e, 20) { st(it, rate = 200.0, angVel = 50.0) }
        assertEquals(Status.ACTIVE, e.frame().accel)
        e = engine(base.copy(accel = acc.copy(band = Band(0f, 900f))))   // nessuna tolleranza minima: proporzionale fin da subito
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

    @Test fun toneOnlyInsideBand() {
        val acc = DynamicsConfig(enabled = true, band = Band(200f, 600f))
        val e = engine(Profile(name = "t", quiet = QuietConfig(enabled = false), accel = acc, decel = off))
        run(e, 20) { st(it, rate = 150.0, angVel = 50.0) }
        assertEquals("sotto la tolleranza minima", 0.0, synth.accelVoice.targetAmp, 0.0)
        run(e, 20, 20) { st(it, rate = 400.0, angVel = 50.0) }
        assertTrue("dentro l'intervallo", synth.accelVoice.targetAmp > 0)
        run(e, 20, 40) { st(it, rate = 800.0, angVel = 50.0) }
        assertEquals("oltre la tolleranza massima", 0.0, synth.accelVoice.targetAmp, 0.0)
        // cursore massimo a fondo scala = nessun limite superiore
        val open = engine(Profile(name = "t", quiet = QuietConfig(enabled = false), accel = acc.copy(band = Band(200f, 1000f)), decel = off))
        run(open, 20) { st(it, rate = 3000.0, angVel = 50.0) }
        assertTrue(synth.accelVoice.targetAmp > 0)
        assertEquals(2000.0, synth.accelVoice.targetFreq, 1.0)
    }

    @Test fun quietSoundLastsForWholeQuietOrSetDuration() {
        val q = QuietConfig(minDurationMs = Param(100f))
        val e = engine(Profile(name = "t", quiet = q, accel = off, decel = off))
        run(e, 6000) { st(it, 0.05, 1.0, quiet = true) }                  // 60 s fermo
        assertTrue("continuo per tutta la quiete", synth.bell.targetAmp > 0)
        run(e, 3, 6000) { st(it, 3.0, 80.0) }
        assertEquals("tace appena ci si muove", 0.0, synth.bell.targetAmp, 0.0)

        val e2 = engine(Profile(name = "t", quiet = q.copy(soundDurationS = 3f), accel = off, decel = off))
        run(e2, 250) { st(it, 0.05, 1.0, quiet = true) }
        assertTrue(synth.bell.targetAmp > 0)
        run(e2, 100, 250) { st(it, 0.05, 1.0, quiet = true) }
        assertEquals("durata impostata trascorsa", 0.0, synth.bell.targetAmp, 0.0)
        assertEquals(Status.ACTIVE, e2.frame().quiet)
    }

    @Test fun changingSettingsDoesNotRestartQuiet() {
        val p = Profile(name = "t", quiet = QuietConfig(minDurationMs = Param(100f)), accel = off, decel = off)
        val e = engine(p)
        run(e, 50) { st(it, 0.05, 1.0, quiet = true) }
        e.profile = p.copy(general = p.general.copy(timbre = Timbre.ORGAN))
        val ev = run(e, 50, 50) { st(it, 0.05, 1.0, quiet = true) }
        assertTrue(ev.none { it.source == "Quiete" })
        e.profile = p.copy(quiet = p.quiet.copy(enabled = false))
        run(e, 2, 100) { st(it, 0.05, 1.0, quiet = true) }
        assertEquals(0.0, synth.bell.targetAmp, 0.0)
        assertEquals(Status.OFF, e.frame().quiet)
    }

    @Test fun peakSpeedSignalledOncePerMovement() {
        val base = Profile(name = "t", quiet = QuietConfig(enabled = false), accel = off, decel = off, peak = PeakConfig(enabled = true, band = Band(60f, 300f)))
        val e = engine(base)
        // 4 oscillazioni da 1 s, velocità massima 200 °/s, con rumore
        fun v(i: Int, a: Double) = abs(sin(PI * i / 100.0)) * a + 1.5 * sin(i * 2.3)
        val ev = run(e, 400) { st(it, angVel = v(it, 200.0)) }.filter { it.source == "Velocità massima" }
        assertEquals(4, ev.size)
        ev.forEachIndexed { i, x ->
            assertEquals(200.0, x.value, 4.0)
            assertTrue("ritardo ${x.tS - (i + 0.5)}", x.tS - (i + 0.5) in 0.0..0.2)
        }
        assertEquals(200.0, e.frame().maxPeak, 4.0)
        // picchi fuori intervallo: misurati ma non segnalati
        assertTrue(run(e, 400, 400) { st(it, angVel = v(it, 40.0)) }.isEmpty())
        assertTrue(run(e, 400, 800) { st(it, angVel = v(it, 400.0)) }.isEmpty())
        assertEquals(400.0, e.frame().maxPeak, 4.0)
    }

    @Test fun defaultsRequestedByAndrea() {
        DefaultProfiles.all().forEach {
            assertEquals(200, it.general.sampleRateHz)
            assertEquals(Timbre.SINE, it.general.timbre)
            for (d in listOf(it.accel, it.decel)) { assertEquals(100f, d.fMinHz.value, 0f); assertEquals(2000f, d.fMaxHz.value, 0f) }
        }
        assertEquals(3, Timbre.values().size)
    }

    private fun rms(b: ShortArray, from: Int, to: Int) = kotlin.math.sqrt((from until to).sumOf { b[it].toDouble() * b[it] } / (to - from))

    @Test fun bellRingsThenSustainsThenStops() {
        val sy = ToneSynth(44100)
        sy.bell.targetAmp = 0.7; sy.bell.ring()
        val b = ShortArray(44100 * 10); sy.render(b, b.size)
        val ring = rms(b, 2000, 30000)
        assertTrue("squillo più forte del suono continuo", ring > 1.5 * rms(b, 44100 * 5, 44100 * 8))
        // nessun buco nel suono continuo, a finestre di 50 ms
        for (w in 0 until 10 * 20 - 1) assertTrue("silenzio a ${w * 50} ms", rms(b, w * 2205 + 1500, (w + 1) * 2205 + 1500) > 300)
        sy.bell.targetAmp = 0.0
        val t = ShortArray(8820); sy.render(t, t.size)
        assertEquals(0.0, rms(t, 4410, 8820), 0.0)
    }

    @Test fun timbresDifferAndNeverClip() {
        val outs = Timbre.values().map { tb ->
            val sy = ToneSynth(44100); sy.timbre = tb
            sy.accelVoice.targetFreq = 440.0; sy.accelVoice.targetAmp = 1.0
            ShortArray(8820).also { sy.render(it, it.size) }
        }
        outs.forEach { o -> assertTrue(o.maxOf { abs(it.toInt()) } in 5000..31000) }
        assertFalse(outs[0].contentEquals(outs[1])); assertFalse(outs[1].contentEquals(outs[2]))
    }
}
