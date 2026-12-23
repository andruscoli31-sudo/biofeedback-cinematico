package com.biofeedback.kinematics.feedback

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.os.SystemClock

/** Uscita vibratoria astratta (sostituibile nei test). */
interface HapticOutput {
    /** @param intensity 0..1 */
    fun pulse(intensity: Float, durationMs: Long)
    fun cancel()
}

/** Feedback vibratorio a impulsi, con intensità regolabile (se l'hardware supporta l'ampiezza). */
class Haptics(context: Context) : HapticOutput {

    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31)
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)

    private var busyUntil = 0L

    val available: Boolean get() = vibrator?.hasVibrator() == true

    override fun pulse(intensity: Float, durationMs: Long) {
        val v = vibrator ?: return
        if (!v.hasVibrator() || intensity <= 0.01f) return
        val now = SystemClock.elapsedRealtime()
        if (now < busyUntil) return
        busyUntil = now + durationMs
        val amp = if (v.hasAmplitudeControl()) (intensity * 255).toInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
        v.vibrate(VibrationEffect.createOneShot(durationMs, amp))
    }

    override fun cancel() { vibrator?.cancel(); busyUntil = 0 }
}
