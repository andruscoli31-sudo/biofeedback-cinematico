package com.biofeedback.kinematics.config

import kotlinx.serialization.Serializable
import java.util.UUID

/** Parametro numerico con proprio interruttore ON/OFF indipendente. */
@Serializable
data class Param(val value: Float, val enabled: Boolean = true) {
    /** Valore effettivo: se il parametro è disattivato si usa [off]. */
    fun or(off: Float) = if (enabled) value else off
}

/** Quali uscite attiva un evento. Tutte false = "nessun feedback" (l'evento viene solo registrato). */
@Serializable
data class OutputSel(val sound: Boolean = true, val vibration: Boolean = true, val visual: Boolean = true) {
    fun describe(): String {
        val l = buildList { if (sound) add("suono"); if (vibration) add("vibrazione"); if (visual) add("visivo") }
        return if (l.isEmpty()) "nessuno" else l.joinToString("+")
    }
}

@Serializable
enum class Metric(val label: String, val unit: String, val signed: Boolean, val max: Float, val step: Float) {
    ANGLE_PRIMARY("Angolo asse principale", "°", true, 180f, 1f),
    ANGLE_ROLL("Angolo roll (X)", "°", true, 180f, 1f),
    ANGLE_PITCH("Angolo pitch (Y)", "°", true, 90f, 1f),
    ANGLE_YAW("Angolo yaw (Z, relativo)", "°", true, 180f, 1f),
    TILT("Escursione angolare totale", "°", false, 180f, 1f),
    ANG_VEL("Velocità angolare", "°/s", false, 400f, 5f),
    ANG_ACC("Accelerazione angolare", "°/s²", false, 2000f, 25f),
    LIN_ACC("Accelerazione lineare", "m/s²", false, 10f, 0.1f),
    JERK("Accelerazione improvvisa (jerk)", "m/s³", false, 100f, 1f),
    OSC_AMPLITUDE("Ampiezza oscillazione", "°", false, 90f, 1f),
    OSC_FREQUENCY("Frequenza oscillazione", "Hz", false, 5f, 0.1f),
    OSC_COUNT("Numero oscillazioni", "", false, 100f, 1f),
    REGULARITY("Regolarità del movimento", "%", false, 100f, 1f),
    DISPLACEMENT("Spostamento lineare (stima)", "m", false, 3f, 0.05f),
    DISTANCE_RELIABLE("Distanza attendibile cumulata", "m", false, 20f, 0.1f),
    QUIET_TIME("Durata della quiete", "s", false, 60f, 0.5f)
}

@Serializable
enum class Comparator(val label: String) { ABOVE("supera"), BELOW("scende sotto") }

@Serializable
enum class DynSource(val label: String, val unit: String, val scale: BandScale) {
    LINEAR("Lineare (lungo la direzione del moto)", "m/s²", BandScale(10f, 0.5f, 1)),
    ANGULAR("Angolare (variazione di |ω|)", "°/s²", BandScale(1000f, 50f, 0));

    val defaultBand get() = if (this == LINEAR) Band(1f, 5f) else Band(150f, 750f)
}

/** Scala a gradini di una barra di regolazione: da 0 a [max] con passo [step]. */
class BandScale(val max: Float, val step: Float, val decimals: Int)

/** Scala della velocità di picco (°/s). */
val PEAK_SCALE = BandScale(600f, 30f, 0)

/**
 * Intervallo di biofeedback: il feedback si attiva solo fra tolleranza minima [lo] e massima [hi].
 * Con [hi] sull'ultimo gradino della scala non c'è limite superiore.
 */
@Serializable
data class Band(val lo: Float, val hi: Float) {
    fun openTop(scale: BandScale) = hi >= scale.max
    fun contains(x: Double, scale: BandScale, sens: Double = 1.0) =
        x >= lo / sens && (openTop(scale) || x <= hi / sens)
}

/** Timbro dei toni di accelerazione, decelerazione ed eventi. */
@Serializable
enum class Timbre(val label: String) { SINE("Sinusoidale"), ORGAN("Organo"), STRINGS("Archi") }

@Serializable
data class GeneralConfig(
    val sampleRateHz: Int = 200,
    val timbre: Timbre = Timbre.SINE,
    val sensitivity: Float = 1f,                       // moltiplica la sensibilità: soglia effettiva = soglia / sensibilità
    val volume: Param = Param(0.7f),                   // intensità sonora 0..1
    val vibrationIntensity: Param = Param(0.6f),       // 0..1
    val oscMinAmplitudeDeg: Param = Param(3f)          // soglia di oscillazione: ampiezza minima per contare un'oscillazione
)

/** A. Feedback di quiete. */
@Serializable
data class QuietConfig(
    val enabled: Boolean = true,
    val accThreshold: Param = Param(0.35f),            // m/s²
    val gyroThreshold: Param = Param(4f),              // °/s
    val minDurationMs: Param = Param(800f),
    val tolerance: Param = Param(0.3f),                // isteresi in uscita (frazione della soglia)
    val delayMs: Param = Param(0f, false),
    val toneHz: Param = Param(880f),                   // altezza della campanella
    val soundDurationS: Float = 0f,                    // durata del suono continuo; 0 = per tutta la quiete
    val out: OutputSel = OutputSel()
)

/** B/C. Feedback di accelerazione (tono ascendente) e decelerazione (tono discendente). */
@Serializable
data class DynamicsConfig(
    val enabled: Boolean = false,
    val source: DynSource = DynSource.ANGULAR,
    val band: Band = source.defaultBand,               // intervallo che attiva il feedback, unità secondo [source]
    val minDurationMs: Param = Param(60f),
    val delayMs: Param = Param(0f, false),
    val fMinHz: Param = Param(100f),
    val fMaxHz: Param = Param(2000f),
    val slewHzPerS: Param = Param(2500f),              // velocità massima di variazione del tono
    val out: OutputSel = OutputSel()
)

/** D. Punto di velocità massima: segnale breve quando la velocità angolare raggiunge il picco e inizia a calare. */
@Serializable
data class PeakConfig(
    val enabled: Boolean = false,
    val band: Band = Band(60f, 600f),                  // °/s: sono segnalati solo i picchi in questo intervallo
    val toneHz: Float = 1500f,
    val out: OutputSel = OutputSel()
)

/** Regola evento generica (movimenti desiderati / indesiderati). */
@Serializable
data class EventRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Nuova regola",
    val enabled: Boolean = true,
    val metric: Metric = Metric.ANG_VEL,
    val comparator: Comparator = Comparator.ABOVE,
    val threshold: Float = 60f,
    /** Soglia diversa per i valori negativi (solo grandezze con segno, es. flessione vs estensione). */
    val negThreshold: Param = Param(30f, false),
    val minDurationMs: Param = Param(100f),
    val delayMs: Param = Param(0f, false),
    val cooldownMs: Param = Param(800f),
    val repeatMs: Param = Param(1000f, false),         // se attivo ripete il feedback finché la condizione persiste
    val onlyWhileMoving: Boolean = false,
    val toneHz: Float = 880f,
    val beepMs: Float = 150f,
    val out: OutputSel = OutputSel()
)

@Serializable
data class Profile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val general: GeneralConfig = GeneralConfig(),
    val quiet: QuietConfig = QuietConfig(),
    val accel: DynamicsConfig = DynamicsConfig(),
    val decel: DynamicsConfig = DynamicsConfig(),
    val peak: PeakConfig = PeakConfig(),
    val rules: List<EventRule> = emptyList(),
    val builtIn: Boolean = false
)
