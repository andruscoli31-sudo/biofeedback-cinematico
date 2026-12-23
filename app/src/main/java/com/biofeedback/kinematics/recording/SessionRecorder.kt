package com.biofeedback.kinematics.recording

import com.biofeedback.kinematics.core.FeedbackEvent
import com.biofeedback.kinematics.core.KinematicState
import com.biofeedback.kinematics.core.SensorSample
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.BufferedWriter
import java.io.File
import java.util.Locale

@Serializable
data class SessionMeta(
    val id: String,
    val startIso: String,
    val durationS: Double = 0.0,
    val device: String,
    val androidSdk: Int,
    val sampleRateHz: Double = 0.0,
    val profileName: String,
    val profileJson: String,
    val calibrationJson: String? = null,
    val appVersion: String = "0.2.0",
    val mode: String = "singolo"
)

private sealed interface Row {
    class Data(val s: SensorSample, val k: KinematicState) : Row
    class Ev(val e: FeedbackEvent) : Row
}

/**
 * Scrive su disco, in un thread separato, tre file CSV:
 *  - raw.csv        dati grezzi dei sensori
 *  - processed.csv  parametri cinematici elaborati
 *  - events.csv     eventi di feedback
 * più meta.json (data, durata, dispositivo, profilo, calibrazione).
 * Il thread dei sensori non viene mai bloccato dalla scrittura.
 */
class SessionRecorder(val dir: File, private val meta: SessionMeta, scope: CoroutineScope) {

    private val ch = Channel<Row>(Channel.UNLIMITED)
    private val job: Job
    @Volatile var rows = 0L; private set
    private var firstNs = 0L

    init {
        dir.mkdirs()
        job = scope.launch(Dispatchers.IO) {
            val raw = open("raw.csv", "t_s,ax_ms2,ay_ms2,az_ms2,gx_rads,gy_rads,gz_rads")
            val pro = open("processed.csv", PROCESSED_HEADER)
            val ev = open("events.csv", "t_s,sorgente,tipo,valore,uscite")
            try {
                for (r in ch) when (r) {
                    is Row.Data -> {
                        val s = r.s; val k = r.k
                        raw.write(f("%.4f,%.5f,%.5f,%.5f,%.6f,%.6f,%.6f\n", k.tS, s.ax, s.ay, s.az, s.gx, s.gy, s.gz))
                        pro.write(processedLine(k))
                    }
                    is Row.Ev -> ev.write(
                        f("%.4f,\"%s\",%s,%.4f,%s\n", r.e.tS, r.e.source.replace("\"", "'"), r.e.type, r.e.value, r.e.outputs)
                    )
                }
            } finally {
                raw.close(); pro.close(); ev.close()
            }
        }
    }

    private fun open(name: String, header: String): BufferedWriter =
        File(dir, name).bufferedWriter().also { it.write(header); it.write("\n") }

    fun offer(s: SensorSample, k: KinematicState) {
        if (firstNs == 0L) firstNs = s.tNs
        rows++
        ch.trySend(Row.Data(s, k))
    }

    fun offerEvent(e: FeedbackEvent) { ch.trySend(Row.Ev(e)) }

    /** Chiude i file e scrive meta.json. */
    suspend fun finish(durationS: Double, sampleRateHz: Double) {
        ch.close()
        job.join()
        val m = meta.copy(durationS = durationS, sampleRateHz = sampleRateHz)
        File(dir, "meta.json").writeText(com.biofeedback.kinematics.config.AppJson.encodeToString(SessionMeta.serializer(), m))
    }

    companion object {
        const val PROCESSED_HEADER =
            "t_s,roll_deg,pitch_deg,yaw_deg,tilt_deg,angolo_principale_deg,velocita_angolare_degs,acc_angolare_degs2," +
                "acc_lineare_ms2,jerk_ms3,acc_parallela_ms2,velocita_lineare_ms,spostamento_m,incertezza_m," +
                "affidabilita,distanza_attendibile_m,distanza_incerta_m,quiete,oscillazioni,ampiezza_osc_deg,freq_osc_hz,regolarita_pct"

        private fun f(fmt: String, vararg a: Any) = String.format(Locale.US, fmt, *a)

        fun processedLine(k: KinematicState): String = f(
            "%.4f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.2f,%.4f,%.3f,%.4f,%s,%s,%.4f,%s,%.4f,%.4f,%d,%d,%.3f,%.3f,%s\n",
            k.tS, k.roll, k.pitch, k.yaw, k.tilt, k.primaryAngle, k.angVel, k.angAcc,
            k.linAcc, k.jerk, k.aParallel, nan(k.speed), nan(k.displacement), k.sigma,
            k.reliability.name, k.distanceReliable, k.distanceUncertain, if (k.quiet) 1 else 0,
            k.oscCount, k.oscAmplitude, k.oscFrequency, nan(k.regularity, 1)
        )

        private fun nan(v: Double, dec: Int = 4) = if (v.isNaN()) "" else String.format(Locale.US, "%.${dec}f", v)
    }
}
