package com.biofeedback.kinematics.feedback

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import com.biofeedback.kinematics.config.Timbre
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Sintetizzatore a due voci continue (accelerazione = tono ascendente, decelerazione = tono
 * discendente), campanella della quiete e segnali brevi per picchi ed eventi. Il rendering è separato da AudioTrack per poterlo testare.
 *
 * Il tono varia con continuità (slew-rate limitato) e ampiezza con rampe di 10 ms per evitare click.
 */
class ToneSynth(private val sampleRate: Int = 44100) {

    class Voice {
        @Volatile var targetFreq = 440.0
        @Volatile var targetAmp = 0.0
        /** Variazione massima della frequenza in Hz/s. */
        @Volatile var slew = 1e9
        var freq = 440.0; var amp = 0.0; var phase = 0.0
    }

    /** Suono breve con attacco e rilascio di 5 ms. */
    private inner class Beep {
        @Volatile var freq = 0.0
        @Volatile var amp = 0.0
        @Volatile var total = 0
        @Volatile var left = 0
        var phase = 0.0
        val fade = (0.005 * sampleRate).toInt()

        fun play(freqHz: Double, durationMs: Double, a: Double) {
            if (a <= 0.0) return
            freq = freqHz; amp = a
            total = (durationMs * sampleRate / 1000.0).toInt().coerceAtLeast(64)
            left = total
        }

        fun next(): Double {
            val l = left
            if (l <= 0) return 0.0
            val env = minOf(1.0, (total - l).toDouble() / fade, l.toDouble() / fade)
            phase = advance(phase, freq)
            left = l - 1
            return wave(phase, freq) * amp * env * 0.6
        }
    }

    /**
     * Campanella della quiete. [ring] produce lo squillo iniziale tipo sveglia (rintocchi rapidi per 0,7 s);
     * finché [targetAmp] > 0 segue un suono continuo di campana con un rintocco morbido ogni 1,5 s.
     */
    inner class Bell {
        @Volatile var freq = 880.0
        @Volatile var targetAmp = 0.0
        @Volatile private var ringRequested = false

        private val ratios = doubleArrayOf(1.0, 2.0, 2.76, 5.4)         // parziali inarmoniche tipiche di una campana
        private val gains = doubleArrayOf(0.5, 0.25, 0.3, 0.15)
        private val decays = DoubleArray(4) { exp(-1.0 / (sampleRate * doubleArrayOf(0.7, 0.5, 0.3, 0.12)[it])) }
        private val env = DoubleArray(4)
        private val phases = DoubleArray(4)
        private var amp = 0.0
        private var ringLeft = 0
        private var sinceStrike = 0
        private val rampStep = 1.0 / (0.03 * sampleRate)

        fun ring() { ringRequested = true }
        fun cancelRing() { ringRequested = false }

        private fun strike(force: Double) { for (k in env.indices) env[k] = maxOf(env[k], force); sinceStrike = 0 }

        fun next(): Double {
            val ta = targetAmp
            amp += (ta - amp).coerceIn(-rampStep, rampStep)
            if (amp <= 1e-4) { ringLeft = 0; if (ta <= 0.0) { env.fill(0.0); return 0.0 } }
            if (ringRequested) { ringRequested = false; ringLeft = (0.7 * sampleRate).toInt(); strike(1.0) }
            sinceStrike++
            if (ringLeft > 0) {
                ringLeft--
                if (sinceStrike >= sampleRate / 12) strike(1.0)
            } else if (sinceStrike >= sampleRate * 3 / 2) strike(0.45)
            var s = 0.0
            for (k in env.indices) {
                val f = freq * ratios[k]
                if (f > sampleRate * 0.45) continue
                phases[k] = advance(phases[k], f)
                env[k] *= decays[k]
                val sustain = if (k < 2) 0.22 else 0.0                  // fondo continuo: non si spegne fra i rintocchi
                s += sin(phases[k]) * gains[k] * (sustain + env[k])
            }
            return s * amp * 0.7
        }
    }

    val accelVoice = Voice()
    val decelVoice = Voice()
    private val voices = arrayOf(accelVoice, decelVoice)
    val bell = Bell()
    private val eventBeep = Beep()
    private val peakPing = Beep()

    @Volatile var timbre = Timbre.SINE

    fun beep(freqHz: Double, durationMs: Double, amp: Double) = eventBeep.play(freqHz, durationMs, amp)

    /** Segnale del punto di velocità massima: canale separato, non interrompe i suoni degli eventi. */
    fun ping(freqHz: Double, durationMs: Double, amp: Double) = peakPing.play(freqHz, durationMs, amp)

    fun silence() {
        accelVoice.targetAmp = 0.0; decelVoice.targetAmp = 0.0; eventBeep.left = 0; peakPing.left = 0
        bell.targetAmp = 0.0; bell.cancelRing()
    }

    private fun advance(phase: Double, f: Double): Double {
        val p = phase + 2.0 * PI * f / sampleRate
        return if (p > 2.0 * PI) p - 2.0 * PI else p
    }

    /** Forma d'onda del timbro scelto; le armoniche oltre la banda udibile/campionabile sono escluse. */
    private fun wave(phase: Double, f: Double): Double {
        val h = when (timbre) { Timbre.SINE -> return sin(phase); Timbre.ORGAN -> ORGAN; Timbre.STRINGS -> STRINGS }
        var s = 0.0
        for (k in h.indices) if (f * (k + 1) < sampleRate * 0.45) s += h[k] * sin(phase * (k + 1))
        return s
    }

    /** Genera [n] campioni PCM 16 bit mono. */
    fun render(out: ShortArray, n: Int) {
        val ampStep = 1.0 / (0.010 * sampleRate)
        for (i in 0 until n) {
            var s = 0.0
            for (v in voices) {
                val ta = v.targetAmp
                if (v.amp <= 1e-4 && ta > 0.0) v.freq = v.targetFreq          // partenza da silenzio: nessun glide
                val da = ta - v.amp
                v.amp += da.coerceIn(-ampStep, ampStep)
                if (v.amp > 1e-4) {
                    val step = v.slew / sampleRate
                    v.freq += (v.targetFreq - v.freq).coerceIn(-step, step)
                    v.phase = advance(v.phase, v.freq)
                    s += wave(v.phase, v.freq) * v.amp * 0.45
                }
            }
            s += eventBeep.next() + peakPing.next() + bell.next()
            out[i] = (s.coerceIn(-1.0, 1.0) * 32000).toInt().toShort()
        }
    }

    private companion object {
        val ORGAN = doubleArrayOf(0.55, 0.30, 0.0, 0.18, 0.0, 0.0, 0.0, 0.08)
        val STRINGS = doubleArrayOf(0.50, 0.25, 0.17, 0.125, 0.10, 0.083, 0.07)
    }

    // ---- uscita audio -----------------------------------------------------------------------
    private var track: AudioTrack? = null
    @Volatile private var running = false
    private var thread: Thread? = null

    @Synchronized
    fun start() {
        if (running) return
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            )
            .setBufferSizeInBytes(maxOf(minBuf, 2048))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        track = t
        running = true
        t.play()
        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val buf = ShortArray(512)
            while (running) {
                render(buf, buf.size)
                t.write(buf, 0, buf.size)
            }
        }, "tone-synth").also { it.start() }
    }

    @Synchronized
    fun stop() {
        running = false
        silence()
        thread?.join(500); thread = null
        track?.let { runCatching { it.stop() }; it.release() }
        track = null
    }
}
