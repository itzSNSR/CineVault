package com.example.ui.theme

import androidx.activity.ComponentActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.ui.glass.LocalGlassTier
import com.example.ui.glass.rememberGlassTier

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false, // Dynamic colours stay off to protect the CineVault identity
    content: @Composable () -> Unit,
) {
    // Keep the shared state in sync with the system setting for "Follow system".
    LaunchedEffect(darkTheme) {
        Appearance.systemDark = darkTheme
    }

    val accent = Appearance.accent
    val palette = Appearance.palette
    val isDark = Appearance.resolvedDark
    // Text/icons on solid accent fills are picked from the accent luminance so
    // they stay readable for every preset and custom colour (including light ones).
    val readableOnAccent = Appearance.onAccent
    val readableAccent = Appearance.accentContent

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = readableOnAccent,
            primaryContainer = accent.copy(alpha = 0.24f),
            onPrimaryContainer = readableAccent,
            secondary = GlassHighlight,
            onSecondary = palette.background,
            secondaryContainer = palette.surfaceElevated,
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.textSecondary,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.outline
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = readableOnAccent,
            primaryContainer = accent.copy(alpha = 0.16f),
            onPrimaryContainer = readableAccent,
            secondary = accent,
            onSecondary = readableOnAccent,
            secondaryContainer = palette.surfaceElevated,
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.textSecondary,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.outline
        )
    }

    val glassTier = rememberGlassTier()
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = {
            CompositionLocalProvider(LocalGlassTier provides glassTier) {
                SystemBarsForAppearance()
                content()
            }
        }
    )
}

/**
 * Keeps status-bar and navigation-bar icon contrast correct when the in-app
 * appearance differs from the system theme (for example Light mode while the
 * phone is in dark mode). Runs only when Appearance changes.
 */
@Composable
private fun SystemBarsForAppearance() {
    val dark = Appearance.resolvedDark
    val view = LocalView.current
    SideEffect {
        val activity = view.context as? ComponentActivity ?: return@SideEffect
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
    }
}
