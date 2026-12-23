package com.biofeedback.kinematics.dsp

/**
 * Riconosce in tempo reale il punto di velocità massima di ogni movimento.
 * Un massimo è certo solo quando la velocità ha iniziato a calare: il segnale arriva quindi
 * poco dopo il picco vero (il tempo di scendere del [drop] rispetto al massimo).
 */
class PeakDetector(private val drop: Double = 0.08, private val minDelta: Double = 5.0) {
    private var rising = false
    private var top = 0.0
    private var trough = 0.0

    /** @return il valore del picco nel campione in cui viene confermato, altrimenti null */
    fun update(v: Double): Double? {
        if (rising) {
            if (v > top) top = v
            else if (top - v >= maxOf(top * drop, minDelta)) { rising = false; trough = v; return top }
        } else {
            if (v < trough) trough = v
            // nuova salita: serve un aumento netto, così il rumore non genera picchi doppi
            else if (v - trough >= maxOf(top * 0.15, 2 * minDelta)) { rising = true; top = v }
        }
        return null
    }

    fun reset() { rising = false; top = 0.0; trough = 0.0 }
}
