package com.biofeedback.kinematics.core

enum class Channel(val label: String, val unit: String, val seriesNames: List<String>) {
    ACC("Accelerazione", "m/s²", listOf("|a lineare|")),
    ANGVEL("Velocità angolare", "°/s", listOf("|ω|")),
    ANGLE("Angolo", "°", listOf("Roll", "Pitch", "Yaw")),
    DISP("Spostamento stimato", "m", listOf("|d|")),
    OSC("Oscillazioni", "°", listOf("segnale"))
}

/** Buffer circolare (dati decimati) per i grafici in tempo reale. */
class ChartBuffers(private val size: Int = 250) {
    private val data = Channel.values().associateWith { ch -> Array(ch.seriesNames.size) { FloatArray(size) } }
    private var head = 0
    var count = 0; private set

    @Synchronized
    fun push(values: Map<Channel, FloatArray>) {
        for ((ch, arr) in data) {
            val v = values[ch] ?: continue
            for (i in arr.indices) arr[i][head] = v.getOrElse(i) { Float.NaN }
        }
        head = (head + 1) % size
        if (count < size) count++
    }

    /** Copia ordinata dal più vecchio al più recente. */
    @Synchronized
    fun snapshot(): Map<Channel, List<FloatArray>> = data.mapValues { (_, series) ->
        series.map { s ->
            FloatArray(count) { i -> s[(head - count + i + size * 2) % size] }
        }
    }
}
