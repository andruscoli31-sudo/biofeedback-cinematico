package com.biofeedback.kinematics.feedback

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Sintetizzatore a due voci continue (accelerazione = tono ascendente, decelerazione = tono
 * discendente) più "beep" per gli eventi. Il rendering è separato da AudioTrack per poterlo testare.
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

    val accelVoice = Voice()
    val decelVoice = Voice()

    @Volatile private var beepFreq = 0.0
    @Volatile private var beepAmp = 0.0
    @Volatile private var beepTotal = 0
    @Volatile private var beepLeft = 0
    private var beepPhase = 0.0

    fun beep(freqHz: Double, durationMs: Double, amp: Double) {
        if (amp <= 0.0) return
        beepFreq = freqHz; beepAmp = amp
        beepTotal = (durationMs * sampleRate / 1000.0).toInt().coerceAtLeast(64)
        beepLeft = beepTotal
    }

    fun silence() {
        accelVoice.targetAmp = 0.0; decelVoice.targetAmp = 0.0; beepLeft = 0
    }

    /** Genera [n] campioni PCM 16 bit mono. */
    fun render(out: ShortArray, n: Int) {
        val ampStep = 1.0 / (0.010 * sampleRate)
        val twoPi = 2.0 * PI
        val fade = (0.005 * sampleRate).toInt()
        for (i in 0 until n) {
            var s = 0.0
            for (v in arrayOf(accelVoice, decelVoice)) {
                val ta = v.targetAmp
                if (v.amp <= 1e-4 && ta > 0.0) v.freq = v.targetFreq          // partenza da silenzio: nessun glide
                val da = ta - v.amp
                v.amp += da.coerceIn(-ampStep, ampStep)
                if (v.amp > 1e-4) {
                    val step = v.slew / sampleRate
                    v.freq += (v.targetFreq - v.freq).coerceIn(-step, step)
                    v.phase += twoPi * v.freq / sampleRate
                    if (v.phase > twoPi) v.phase -= twoPi
                    s += sin(v.phase) * v.amp * 0.45
                }
            }
            val bl = beepLeft
            if (bl > 0) {
                val elapsed = beepTotal - bl
                val env = minOf(1.0, elapsed.toDouble() / fade, bl.toDouble() / fade)
                beepPhase += twoPi * beepFreq / sampleRate
                if (beepPhase > twoPi) beepPhase -= twoPi
                s += sin(beepPhase) * beepAmp * env * 0.6
                beepLeft = bl - 1
            }
            out[i] = (s.coerceIn(-1.0, 1.0) * 32000).toInt().toShort()
        }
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
