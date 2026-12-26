package com.chopchop.app.util

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.chopchop.app.data.Prefs

object HapticHelper {

    /**
     * Distinct tactile feedback so the user can tell in the dark whether the torch turned ON or OFF:
     * - ON: crisp double-pulse (45ms on, 55ms pause, 75ms on)
     * - OFF: single short soft click (50ms)
     */
    fun vibrateToggle(context: Context, turnedOn: Boolean) {
        if (!Prefs.isHapticEnabled(context)) return

        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return

        if (!vibrator.hasVibrator()) return

        val effect = if (turnedOn) {
            if (vibrator.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(
                    longArrayOf(0L, 45L, 55L, 75L),
                    intArrayOf(0, 200, 0, 255),
                    -1
                )
            } else {
                VibrationEffect.createWaveform(longArrayOf(0L, 45L, 55L, 75L), -1)
            }
        } else {
            val amp = if (vibrator.hasAmplitudeControl()) 160 else VibrationEffect.DEFAULT_AMPLITUDE
            VibrationEffect.createOneShot(50L, amp)
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK)
                    .build()
                vibrator.vibrate(effect, attrs)
            } else {
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vibrator.vibrate(effect, audioAttrs)
            }
        } catch (_: RuntimeException) {
            // Some OEM AppOps managers can deny background vibration even with VIBRATE declared.
        }
    }
}
