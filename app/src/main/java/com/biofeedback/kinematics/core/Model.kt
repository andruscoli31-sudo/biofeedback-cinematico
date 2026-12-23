package com.biofeedback.kinematics.core

import com.biofeedback.kinematics.dsp.DistanceReliability

/** Campione grezzo (accelerometro in m/s², giroscopio in rad/s, sistema del dispositivo). */
class SensorSample(
    val tNs: Long,
    val ax: Double, val ay: Double, val az: Double,
    val gx: Double, val gy: Double, val gz: Double
)

/** Stato cinematico calcolato per ogni campione. Angoli relativi alla posizione azzerata. */
data class KinematicState(
    val tNs: Long = 0,
    val tS: Double = 0.0,
    // angoli (°)
    val roll: Double = 0.0, val pitch: Double = 0.0, val yaw: Double = 0.0,
    val tilt: Double = 0.0,                 // escursione angolare totale dalla posizione zero
    val primaryAngle: Double = 0.0,         // angolo attorno all'asse principale di movimento
    // velocità / accelerazione angolare
    val gx: Double = 0.0, val gy: Double = 0.0, val gz: Double = 0.0,   // °/s
    val angVel: Double = 0.0,               // |ω| °/s
    val angAcc: Double = 0.0,               // |dω/dt| °/s²
    val angSpeedRate: Double = 0.0,         // d|ω|/dt °/s² (con segno: + accelera, − decelera)
    // lineari
    val linAcc: Double = 0.0,               // |a lineare| m/s²
    val jerk: Double = 0.0,                 // m/s³
    val aParallel: Double = 0.0,            // m/s² lungo la direzione del moto (con segno)
    val speed: Double = Double.NaN,         // m/s (NaN = non disponibile)
    val displacement: Double = Double.NaN,  // m dall'inizio del movimento (NaN = non disponibile)
    val sigma: Double = 0.0,                // incertezza stimata dello spostamento (m)
    val reliability: DistanceReliability = DistanceReliability.RELIABLE,
    val distanceReliable: Double = 0.0,
    val distanceUncertain: Double = 0.0,
    val segmentsUnavailable: Int = 0,
    val segments: Int = 0,
    val lastSegmentDisplacement: Double = 0.0,
    val peakSpeed: Double = 0.0,
    val meanSpeed: Double = 0.0,
    // quiete
    val quiet: Boolean = true,
    val quietTimeS: Double = 0.0,
    // oscillazioni
    val oscCount: Int = 0,
    val oscAmplitude: Double = 0.0,
    val oscMeanAmplitude: Double = 0.0,
    val oscFrequency: Double = 0.0,
    val variability: Double = Double.NaN,   // 0..1+
    val regularity: Double = Double.NaN,    // 0..100
    // qualità
    val sampleRateHz: Double = 0.0
)

enum class EventType { START, END }

/** Evento di biofeedback registrato. */
data class FeedbackEvent(
    val tNs: Long,
    val tS: Double,
    val source: String,
    val type: EventType,
    val value: Double,
    val outputs: String
)
