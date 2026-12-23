/*
 * Adapted from ntvien/liquid-glass (Apache License 2.0, Copyright 2026 ntvien)
 * and Kyant0/AndroidLiquidGlass (Apache License 2.0, Copyright 2025 Kyant).
 *
 * Modified for CineVault: integrated with Appearance.isMinimal and older Android
 * compatibility down to API 24.
 */

package com.example.ui.glass

import android.app.ActivityManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/**
 * Runtime rendering tier for CineVault's native shader-based Liquid Glass engine.
 */
enum class GlassTier {
    /** Android 13+ (API 33+): Blur + AGSL optical magnification, curved SDF refraction, dispersion and highlights. */
    FULL,

    /** Android 12/12L (API 31-32): Native RenderEffect blur + curved edge rim highlight and shadow. */
    BLUR_ONLY,

    /** Android 7-11 (API 24-30), low-RAM devices, or battery saver: lightweight translucent frosted fallback. */
    LEGACY
}

val LocalGlassTier = staticCompositionLocalOf { GlassTier.LEGACY }

fun isRenderEffectSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

fun isRuntimeShaderSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

@Composable
fun rememberGlassTier(): GlassTier {
    val context = LocalContext.current
    val style = com.example.ui.theme.Appearance.style
    return remember(context, style) {
        if (com.example.ui.theme.Appearance.isMinimal || com.example.ui.theme.Appearance.isLegacy) {
            return@remember GlassTier.LEGACY
        }
        val activityManager = context.getSystemService(ActivityManager::class.java)
        val powerManager = context.getSystemService(PowerManager::class.java)
        when {
            activityManager?.isLowRamDevice == true -> GlassTier.LEGACY
            powerManager?.isPowerSaveMode == true && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> GlassTier.BLUR_ONLY
            powerManager?.isPowerSaveMode == true -> GlassTier.LEGACY
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> GlassTier.FULL
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> GlassTier.BLUR_ONLY
            else -> GlassTier.LEGACY
        }
    }
}
