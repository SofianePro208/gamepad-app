package com.gamepad.hid.sensor

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Drives proportional device vibration from Xbox/XInput rumble motor intensities (0..255)
 * and subtle notification alerts (such as Presenter countdown completion).
 * Uses [VibratorManager] on Android 12+ (API 31+) with safe fallback to [Vibrator] on API 28–30.
 */
class RumbleController(context: Context) {
    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.applicationContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.applicationContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Throwable) {
        null
    }

    @Volatile
    private var enabled: Boolean = true

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        if (!enabled) cancel()
    }

    fun applyRumble(largeMotor: Int, smallMotor: Int) {
        try {
            val v = vibrator ?: return
            if (!enabled || !v.hasVibrator()) return

            val large = largeMotor.coerceIn(0, 255)
            val small = smallMotor.coerceIn(0, 255)
            val amplitude = maxOf(large, (small * 0.75f).toInt()).coerceIn(0, 255)
            if (amplitude <= 8) {
                v.cancel()
                return
            }

            val durationMs = if (large > small) 160L else 100L
            if (v.hasAmplitudeControl()) {
                v.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                val scaledMs = (35L + (amplitude / 255f) * 120L).toLong()
                v.vibrate(VibrationEffect.createOneShot(scaledMs, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (_: Throwable) {
        }
    }

    /**
     * Subtle triple-pulse vibration alert when Presenter countdown timer reaches zero.
     */
    fun playTimerAlert() {
        try {
            val v = vibrator ?: return
            if (!v.hasVibrator()) return
            val timings = longArrayOf(0, 120, 100, 120, 100, 220)
            val amplitudes = intArrayOf(0, 140, 0, 140, 0, 190)
            if (v.hasAmplitudeControl()) {
                v.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else {
                v.vibrate(VibrationEffect.createWaveform(timings, -1))
            }
        } catch (_: Throwable) {
        }
    }

    fun cancel() {
        try {
            vibrator?.cancel()
        } catch (_: Throwable) {
        }
    }
}
