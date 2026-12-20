package com.example.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Selectable interface style for the app chrome. */
enum class InterfaceStyle(val label: String, val description: String) {
    LIQUID_GLASS("Liquid Glass", "Translucent layered surfaces"),
    MINIMAL("Minimal", "Flat, clean and modern")
}

enum class AppearanceMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("Follow system"),
    AMOLED("AMOLED black")
}

enum class PosterLayout(val label: String) {
    NORMAL("Normal"),
    COMPACT("Compact")
}

data class AccentOption(val name: String, val color: Color)

data class CinePalette(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val outline: Color
)

/**
 * App-wide appearance preferences. Interface style, appearance mode and accent
 * colour are independent settings. Every field is backed by Compose snapshot
 * state, so changes apply to the composition immediately and are persisted to
 * a dedicated SharedPreferences file for the next launch.
 */
object Appearance {
    const val PREFS_NAME = "cinevault_appearance"

    private const val KEY_STYLE = "interface_style"
    private const val KEY_MODE = "appearance_mode"
    private const val KEY_ACCENT = "accent_hex"
    private const val KEY_POSTER = "poster_layout"
    private const val KEY_ANIMATIONS = "animations_enabled"
    private const val KEY_HAPTICS = "haptics_enabled"

    val defaultAccent = Color(0xFF7C3AED)
    const val DEFAULT_ACCENT_HEX = "#7C3AED"

    val presets: List<AccentOption> = listOf(
        AccentOption("Purple", Color(0xFF7C3AED)),
        AccentOption("Blue", Color(0xFF2563EB)),
        AccentOption("Green", Color(0xFF15803D)),
        AccentOption("Teal", Color(0xFF0F766E)),
        AccentOption("Pink", Color(0xFFBE185D)),
        AccentOption("Red", Color(0xFFDC2626)),
        AccentOption("Orange", Color(0xFFEA580C))
    )

    private var prefs: SharedPreferences? = null

    var style by mutableStateOf(InterfaceStyle.LIQUID_GLASS)
        private set
    var mode by mutableStateOf(AppearanceMode.DARK)
        private set
    var accent by mutableStateOf(defaultAccent)
        private set
    var posterLayout by mutableStateOf(PosterLayout.NORMAL)
        private set
    var animationsEnabled by mutableStateOf(true)
        private set
    var hapticsEnabled by mutableStateOf(true)
        private set

    /** Updated by MyApplicationTheme from isSystemInDarkTheme(). */
    var systemDark by mutableStateOf(true)

    val isMinimal: Boolean get() = style == InterfaceStyle.MINIMAL
    val resolvedDark: Boolean get() = when (mode) {
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
        AppearanceMode.AMOLED -> true
        AppearanceMode.SYSTEM -> systemDark
    }
    val isAmoled: Boolean get() = mode == AppearanceMode.AMOLED

    val palette: CinePalette
        get() = when {
            isAmoled -> CinePalette(
                background = Color(0xFF000000),
                surface = Color(0xFF0D0D10),
                surfaceElevated = Color(0xFF18181D),
                textPrimary = Color(0xFFF5F5F7),
                textSecondary = Color(0xFFB3B3BE),
                outline = Color(0xFF2C2C35)
            )
            resolvedDark -> CinePalette(
                background = Color(0xFF0B0B0F),
                surface = Color(0xFF16161C),
                surfaceElevated = Color(0xFF202027),
                textPrimary = Color(0xFFF5F5F7),
                textSecondary = Color(0xFFB6B6C2),
                outline = Color(0xFF33333E)
            )
            else -> CinePalette(
                background = Color(0xFFF4F5F8),
                surface = Color(0xFFFFFFFF),
                surfaceElevated = Color(0xFFECECF2),
                textPrimary = Color(0xFF14141A),
                textSecondary = Color(0xFF565664),
                outline = Color(0xFFD5D5DE)
            )
        }

    /** Readable foreground for text/icons placed on a solid accent fill. */
    val onAccent: Color get() = onAccentColor(accent)

    /** Accent shade adjusted for readable text/icons on the current background. */
    val accentContent: Color
        get() = if (resolvedDark) readableAccentOnDark(accent) else readableAccentOnLight(accent)

    /** Accent shade adjusted for readable use over dark video overlays. */
    val accentOnDark: Color get() = readableAccentOnDark(accent)

    /** Subtle accent tint used behind selected tabs, chips and selected cards. */
    val accentContainer: Color
        get() = accent.copy(alpha = if (resolvedDark) 0.22f else 0.14f)

    fun load(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        style = runCatching { InterfaceStyle.valueOf(p.getString(KEY_STYLE, null) ?: "") }
            .getOrDefault(InterfaceStyle.LIQUID_GLASS)
        mode = runCatching { AppearanceMode.valueOf(p.getString(KEY_MODE, null) ?: "") }
            .getOrDefault(AppearanceMode.DARK)
        accent = parseHexColor(p.getString(KEY_ACCENT, DEFAULT_ACCENT_HEX) ?: DEFAULT_ACCENT_HEX) ?: defaultAccent
        posterLayout = runCatching { PosterLayout.valueOf(p.getString(KEY_POSTER, null) ?: "") }
            .getOrDefault(PosterLayout.NORMAL)
        animationsEnabled = p.getBoolean(KEY_ANIMATIONS, true)
        hapticsEnabled = p.getBoolean(KEY_HAPTICS, true)
    }

    fun updateStyle(value: InterfaceStyle) {
        style = value
        prefs?.edit()?.putString(KEY_STYLE, value.name)?.apply()
    }

    fun updateMode(value: AppearanceMode) {
        mode = value
        prefs?.edit()?.putString(KEY_MODE, value.name)?.apply()
    }

    fun updateAccent(color: Color) {
        accent = color
        prefs?.edit()?.putString(KEY_ACCENT, formatHexColor(color))?.apply()
    }

    /** Applies a #RRGGBB or RRGGBB value. Returns false and keeps the old accent on bad input. */
    fun updateAccentHex(hex: String): Boolean {
        val parsed = parseHexColor(hex) ?: return false
        updateAccent(parsed)
        return true
    }

    fun updatePosterLayout(value: PosterLayout) {
        posterLayout = value
        prefs?.edit()?.putString(KEY_POSTER, value.name)?.apply()
    }

    fun updateAnimationsEnabled(value: Boolean) {
        animationsEnabled = value
        prefs?.edit()?.putBoolean(KEY_ANIMATIONS, value)?.apply()
    }

    fun updateHapticsEnabled(value: Boolean) {
        hapticsEnabled = value
        prefs?.edit()?.putBoolean(KEY_HAPTICS, value)?.apply()
    }

    fun resetDefaults() {
        style = InterfaceStyle.LIQUID_GLASS
        mode = AppearanceMode.DARK
        accent = defaultAccent
        posterLayout = PosterLayout.NORMAL
        animationsEnabled = true
        hapticsEnabled = true
        prefs?.edit()?.clear()?.apply()
    }

    fun hexString(color: Color): String = formatHexColor(color)

    /** Accepts "#RRGGBB" or "RRGGBB" (case-insensitive). Returns null for other values. */
    fun parseHexColor(input: String): Color? {
        val clean = input.trim().removePrefix("#")
        if (!clean.matches(Regex("^[0-9a-fA-F]{6}$"))) return null
        val rgb = clean.toLong(16)
        return Color(0xFF000000L or rgb)
    }

    fun formatHexColor(color: Color): String {
        val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
        val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
        val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
        return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }

    // ------------------------------------------------------------------
    // Contrast helpers (pure Kotlin, safe in JVM unit tests)
    // ------------------------------------------------------------------

    private val darkText = Color(0xFF101014)
    private val lightSurface = Color(0xFFF4F5F8)
    private val darkSurface = Color(0xFF111116)

    private fun channel(value: Float): Double {
        val c = value.toDouble().coerceIn(0.0, 1.0)
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    fun relativeLuminance(color: Color): Double =
        0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)

    fun contrastRatio(first: Color, second: Color): Double {
        val l1 = relativeLuminance(first)
        val l2 = relativeLuminance(second)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    /** Picks black or white text, whichever has the higher contrast on [color]. */
    fun onAccentColor(color: Color): Color {
        val whiteContrast = contrastRatio(Color.White, color)
        val darkContrast = contrastRatio(darkText, color)
        return if (whiteContrast >= darkContrast) Color.White else darkText
    }

    /** Lightens an accent until it is readable as text on a dark surface. */
    fun readableAccentOnDark(color: Color): Color {
        var candidate = color
        var steps = 0
        while (contrastRatio(candidate, darkSurface) < 4.5 && steps < 12) {
            candidate = lerp(candidate, Color.White, 0.16f)
            steps++
        }
        return candidate
    }

    /** Darkens an accent until it is readable as text on a light surface. */
    fun readableAccentOnLight(color: Color): Color {
        var candidate = color
        var steps = 0
        while (contrastRatio(candidate, lightSurface) < 4.5 && steps < 12) {
            candidate = lerp(candidate, Color.Black, 0.14f)
            steps++
        }
        return candidate
    }
}
