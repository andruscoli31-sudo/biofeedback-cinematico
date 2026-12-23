package com.biofeedback.kinematics.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import com.biofeedback.kinematics.core.SensorSample

/**
 * Accesso a accelerometro e giroscopio tramite SensorManager.
 * Il giroscopio "guida" il campionamento: a ogni suo evento si emette un campione
 * accoppiato con l'ultima lettura dell'accelerometro (stessa frequenza richiesta, timestamp del sensore).
 */
class SensorHub(context: Context, private val onSample: (SensorSample) -> Unit) {

    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accel: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyro: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val hasAccelerometer get() = accel != null
    val hasGyroscope get() = gyro != null
    val hasMagnetometer get() = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null
    val description: String
        get() = "Acc: ${accel?.name ?: "assente"} | Gyro: ${gyro?.name ?: "assente"}"

    /** Frequenza massima supportata dal giroscopio (Hz), 0 se non disponibile. */
    val maxRateHz: Int get() = gyro?.minDelay?.takeIf { it > 0 }?.let { 1_000_000 / it } ?: 0

    private var thread: HandlerThread? = null
    @Volatile private var ax = 0.0
    @Volatile private var ay = 0.0
    @Volatile private var az = 0.0
    @Volatile private var haveAcc = false
    @Volatile var running = false; private set

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            when (e.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> {
                    ax = e.values[0].toDouble(); ay = e.values[1].toDouble(); az = e.values[2].toDouble()
                    haveAcc = true
                }
                Sensor.TYPE_GYROSCOPE -> if (haveAcc) {
                    onSample(
                        SensorSample(
                            e.timestamp, ax, ay, az,
                            e.values[0].toDouble(), e.values[1].toDouble(), e.values[2].toDouble()
                        )
                    )
                }
            }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    /** @return false se mancano i sensori necessari */
    @Synchronized
    fun start(rateHz: Int): Boolean {
        if (running) stop()
        if (accel == null || gyro == null) return false
        val th = HandlerThread("sensor-thread", android.os.Process.THREAD_PRIORITY_URGENT_AUDIO).also { it.start() }
        thread = th
        val handler = Handler(th.looper)
        val period = 1_000_000 / rateHz.coerceIn(10, 500)
        haveAcc = false
        sm.registerListener(listener, accel, period, 0, handler)
        sm.registerListener(listener, gyro, period, 0, handler)
        running = true
        return true
    }

    @Synchronized
    fun stop() {
        sm.unregisterListener(listener)
        thread?.let { it.quitSafely(); runCatching { it.join(300) } }; thread = null
        running = false
    }

    /** Esegue [block] sul thread dei sensori (per modificare lo stato senza race). */
    fun post(block: () -> Unit) { thread?.let { Handler(it.looper).post(block) } ?: block() }
}
