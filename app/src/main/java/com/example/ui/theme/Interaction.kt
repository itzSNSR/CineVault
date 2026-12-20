package com.example.ui.theme

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Subtle, system-respecting haptic feedback shared by the bottom navigation.
 *
 * Drives the vibrator directly so the tick works on devices whose view haptic
 * engine ignores CLOCK_TICK or has the view flag disabled. Android's system
 * haptic/touch-feedback setting still stays in control, and the app's
 * Personalization toggle can disable it independently.
 */
object CineHaptics {
    fun tick(view: View) {
        if (!Appearance.hapticsEnabled) return
        if (!systemHapticsEnabled(view)) return
        if (vibrate(view.context)) return
        try {
            val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                HapticFeedbackConstants.CLOCK_TICK
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            }
            view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        } catch (_: Throwable) {
            // Haptic hardware is optional; never crash the UI.
        }
    }

    private fun vibrate(context: Context): Boolean {
        val vibrator = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Throwable) {
            null
        } ?: return false
        return try {
            if (!vibrator.hasVibrator()) return false
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                    vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                    vibrator.vibrate(VibrationEffect.createOneShot(12L, VibrationEffect.DEFAULT_AMPLITUDE))
                else -> {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(12L)
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun systemHapticsEnabled(view: View): Boolean {
        return try {
            Settings.System.getInt(
                view.context.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1
            ) != 0
        } catch (_: Throwable) {
            true
        }
    }
}

/** Respects the system animator scale and "Remove animations" accessibility setting. */
fun systemAnimationsEnabled(context: Context): Boolean = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        ValueAnimator.areAnimatorsEnabled()
    } else {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) != 0f
    }
} catch (_: Throwable) {
    true
}
