package com.biofeedback.kinematics.calibration

import kotlinx.serialization.Serializable

@Serializable
data class CalibrationCheck(val name: String, val ok: Boolean, val detail: String)

/** Risultato di una calibrazione: serializzato in JSON, salvato e allegato a ogni registrazione. */
@Serializable
data class CalibrationRecord(
    val timestampIso: String,
    val device: String,
    val androidSdk: Int,
    val requestedRateHz: Int,
    val measuredRateHz: Double,
    val gravityMs2: Double,
    val gyroBiasRadS: List<Double>,
    val gyroNoiseDegS: Double,
    val accNoiseMs2: Double,
    val referenceQuat: List<Double>,       // w,x,y,z della posizione di partenza
    val primaryAxis: Int,                  // 0 = X (roll), 1 = Y (pitch), 2 = Z (yaw)
    val axisEnergy: List<Double>,          // energia relativa del movimento per asse (somma = 1)
    val suggestedQuietAcc: Double,
    val suggestedQuietGyro: Double,
    val checks: List<CalibrationCheck>
) {
    val passed: Boolean get() = checks.all { it.ok }
    val axisName: String get() = listOf("X (roll)", "Y (pitch)", "Z (yaw)")[primaryAxis.coerceIn(0, 2)]
}
