package com.example.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Selectable interface style for the app chrome. */
enum class InterfaceStyle(val label: String, val description: String) {
    LIQUID_GLASS("Liquid Glass", "Translucent optical glass"),
    MINIMAL("Minimal", "Flat and clean"),
    BOXY_LEGACY("Boxy Legacy", "Classic square controls")
}

enum class AppearanceMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("System"),
    AMOLED("AMOLED")
}

enum class PosterLayout(val label: String) {
    NORMAL("Normal"),
    COMPACT("Compact")
}

data class AccentOption(val name: String, val color: Color)

/** Coordinated semantic colour palette generated from a preset or custom base hue. */
data class PalettePreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val primary: Color,
    val secondary: Color,
    val darkBackground: Color,
    val darkSurface: Color,
    val darkSurfaceElevated: Color,
    val darkOutline: Color,
    val lightBackground: Color,
    val lightSurface: Color,
    val lightSurfaceElevated: Color,
    val lightOutline: Color,
    val amoledSurface: Color,
    val amoledSurfaceElevated: Color,
    val amoledOutline: Color
)

data class CinePalette(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val outline: Color,
    val secondary: Color = Color(0xFF94A3B8)
)

/**
 * App-wide appearance preferences. Interface style, appearance mode and colour
 * palette are independent settings. Every field is backed by Compose snapshot
 * state, so changes apply immediately and persist in SharedPreferences.
 */
object Appearance {
    const val PREFS_NAME = "cinevault_appearance"

    private const val KEY_STYLE = "interface_style"
    private const val KEY_MODE = "appearance_mode"
    private const val KEY_PALETTE_ID = "palette_id"
    private const val KEY_ACCENT = "accent_hex"
    private const val KEY_SECONDARY = "secondary_hex"
    private const val KEY_TINT_STRENGTH = "tint_strength"
    private const val KEY_POSTER = "poster_layout"
    private const val KEY_ANIMATIONS = "animations_enabled"
    private const val KEY_HAPTICS = "haptics_enabled"

    /** Fixed CineVault brand colours — never altered by the user's selected palette. */
    val brandVaultPurpleLight = Color(0xFF7C3AED)
    val brandVaultPurpleDark = Color(0xFF9B6BFF)

    val defaultAccent = Color(0xFF7C3AED)
    const val DEFAULT_ACCENT_HEX = "#7C3AED"
    const val DEFAULT_PALETTE_ID = "amethyst"
    const val CUSTOM_PALETTE_ID = "custom"
    const val DEFAULT_TINT_STRENGTH = 0.35f

    /** Six coordinated palettes designed for Light, Dark and AMOLED modes. */
    val colorPalettes: List<PalettePreset> = listOf(
        PalettePreset(
            id = "amethyst",
            name = "Amethyst",
            subtitle = "Violet & slate",
            primary = Color(0xFF7C3AED),
            secondary = Color(0xFFA78BFA),
            darkBackground = Color(0xFF0C0B12),
            darkSurface = Color(0xFF16141F),
            darkSurfaceElevated = Color(0xFF211E2D),
            darkOutline = Color(0xFF332F44),
            lightBackground = Color(0xFFF6F5FA),
            lightSurface = Color(0xFFFFFFFF),
            lightSurfaceElevated = Color(0xFFEDEAF5),
            lightOutline = Color(0xFFD9D4E6),
            amoledSurface = Color(0xFF0D0C12),
            amoledSurfaceElevated = Color(0xFF171520),
            amoledOutline = Color(0xFF2B273A)
        ),
        PalettePreset(
            id = "ocean",
            name = "Ocean",
            subtitle = "Midnight blue",
            primary = Color(0xFF2563EB),
            secondary = Color(0xFF38BDF8),
            darkBackground = Color(0xFF090D14),
            darkSurface = Color(0xFF111824),
            darkSurfaceElevated = Color(0xFF1A2434),
            darkOutline = Color(0xFF2A384D),
            lightBackground = Color(0xFFF3F6FA),
            lightSurface = Color(0xFFFFFFFF),
            lightSurfaceElevated = Color(0xFFE7EEF6),
            lightOutline = Color(0xFFD0DBE8),
            amoledSurface = Color(0xFF0A0D12),
            amoledSurfaceElevated = Color(0xFF131922),
            amoledOutline = Color(0xFF222D3D)
        ),
        PalettePreset(
            id = "emerald",
            name = "Emerald",
            subtitle = "Forest & mint",
            primary = Color(0xFF0F9F77),
            secondary = Color(0xFF34D399),
            darkBackground = Color(0xFF09100E),
            darkSurface = Color(0xFF111B18),
            darkSurfaceElevated = Color(0xFF1A2823),
            darkOutline = Color(0xFF2A3D36),
            lightBackground = Color(0xFFF3F8F6),
            lightSurface = Color(0xFFFFFFFF),
            lightSurfaceElevated = Color(0xFFE6F1ED),
            lightOutline = Color(0xFFCEDED8),
            amoledSurface = Color(0xFF0A0F0D),
            amoledSurfaceElevated = Color(0xFF121B17),
            amoledOutline = Color(0xFF22302A)
        ),
        PalettePreset(
            id = "rosewood",
            name = "Rosewood",
            subtitle = "Berry & plum",
            primary = Color(0xFFBE295C),
            secondary = Color(0xFFF472B6),
            darkBackground = Color(0xFF120B0E),
            darkSurface = Color(0xFF1C1317),
            darkSurfaceElevated = Color(0xFF291C22),
            darkOutline = Color(0xFF3E2B34),
            lightBackground = Color(0xFFFAF4F6),
            lightSurface = Color(0xFFFFFFFF),
            lightSurfaceElevated = Color(0xFFF4E9ED),
            lightOutline = Color(0xFFE4D1D8),
            amoledSurface = Color(0xFF100A0D),
            amoledSurfaceElevated = Color(0xFF1B1216),
            amoledOutline = Color(0xFF322129)
        ),
        PalettePreset(
            id = "sunset",
            name = "Sunset",
            subtitle = "Amber & peach",
            primary = Color(0xFFD96420),
            secondary = Color(0xFFFB923C),
            darkBackground = Color(0xFF120E0B),
            darkSurface = Color(0xFF1C1612),
            darkSurfaceElevated = Color(0xFF282019),
            darkOutline = Color(0xFF3E3126),
            lightBackground = Color(0xFFFAF6F2),
            lightSurface = Color(0xFFFFFFFF),
            lightSurfaceElevated = Color(0xFFF4ECE4),
            lightOutline = Color(0xFFE4D7C9),
            amoledSurface = Color(0xFF100C09),
            amoledSurfaceElevated = Color(0xFF1A1410),
            amoledOutline = Color(0xFF32261D)
        ),
        PalettePreset(
            id = "graphite",
            name = "Graphite",
            subtitle = "Neutral monochrome",
            primary = Color(0xFF5B6270),
            secondary = Color(0xFF9AA3B2),
            darkBackground = Color(0xFF0C0D10),
            darkSurface = Color(0xFF16181D),
            darkSurfaceElevated = Color(0xFF20232A),
            darkOutline = Color(0xFF323640),
            lightBackground = Color(0xFFF4F5F7),
            lightSurface = Color(0xFFFFFFFF),
            lightSurfaceElevated = Color(0xFFECEEF2),
            lightOutline = Color(0xFFD5D9E0),
            amoledSurface = Color(0xFF0C0D10),
            amoledSurfaceElevated = Color(0xFF16181D),
            amoledOutline = Color(0xFF2B2E36)
        )
    )

    /** Kept for compatibility with helpers that iterate simple accent options. */
    val presets: List<AccentOption> get() = colorPalettes.map { AccentOption(it.name, it.primary) }

    private var prefs: SharedPreferences? = null

    var style by mutableStateOf(InterfaceStyle.LIQUID_GLASS)
        private set
    var mode by mutableStateOf(AppearanceMode.DARK)
        private set
    var selectedPaletteId by mutableStateOf(DEFAULT_PALETTE_ID)
        private set
    var accent by mutableStateOf(defaultAccent)
        private set
    var customSecondary by mutableStateOf<Color?>(null)
        private set
    var tintStrength by mutableFloatStateOf(DEFAULT_TINT_STRENGTH)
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
    val isLegacy: Boolean get() = style == InterfaceStyle.BOXY_LEGACY
    val resolvedDark: Boolean get() = when (mode) {
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
        AppearanceMode.AMOLED -> true
        AppearanceMode.SYSTEM -> systemDark
    }
    val isAmoled: Boolean get() = mode == AppearanceMode.AMOLED

    /** Signature CineVault purple for the wordmark, unaffected by palette selection. */
    val brandVaultColor: Color get() = if (resolvedDark) brandVaultPurpleDark else brandVaultPurpleLight

    /** Signature CineVault "Cine" wordmark colour: white in dark, dark in light. */
    val brandCineColor: Color get() = if (resolvedDark) Color.White else Color(0xFF14141A)

    val activePalettePreset: PalettePreset?
        get() = colorPalettes.firstOrNull { it.id == selectedPaletteId }

    val secondaryAccent: Color
        get() = customSecondary
            ?: activePalettePreset?.secondary
            ?: harmoniousSecondary(accent)

    val palette: CinePalette
        get() {
            val preset = activePalettePreset
            if (preset != null && selectedPaletteId != CUSTOM_PALETTE_ID) {
                return when {
                    isAmoled -> CinePalette(
                        background = Color(0xFF000000),
                        surface = preset.amoledSurface,
                        surfaceElevated = preset.amoledSurfaceElevated,
                        textPrimary = Color(0xFFF5F5F7),
                        textSecondary = Color(0xFFB5B5C0),
                        outline = preset.amoledOutline,
                        secondary = customSecondary ?: preset.secondary
                    )
                    resolvedDark -> CinePalette(
                        background = preset.darkBackground,
                        surface = preset.darkSurface,
                        surfaceElevated = preset.darkSurfaceElevated,
                        textPrimary = Color(0xFFF5F5F7),
                        textSecondary = Color(0xFFB6B6C2),
                        outline = preset.darkOutline,
                        secondary = customSecondary ?: preset.secondary
                    )
                    else -> CinePalette(
                        background = preset.lightBackground,
                        surface = preset.lightSurface,
                        surfaceElevated = preset.lightSurfaceElevated,
                        textPrimary = Color(0xFF15161B),
                        textSecondary = Color(0xFF5A5D6A),
                        outline = preset.lightOutline,
                        secondary = customSecondary ?: preset.secondary
                    )
                }
            }
            return generatePaletteFromBase(
                base = accent,
                dark = resolvedDark,
                amoled = isAmoled,
                tintStrength = tintStrength,
                secondaryOverride = customSecondary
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
        val savedHex = p.getString(KEY_ACCENT, DEFAULT_ACCENT_HEX) ?: DEFAULT_ACCENT_HEX
        val loadedAccent = parseHexColor(savedHex) ?: defaultAccent
        val savedPaletteId = p.getString(KEY_PALETTE_ID, null)
        selectedPaletteId = when {
            savedPaletteId != null && (savedPaletteId == CUSTOM_PALETTE_ID || colorPalettes.any { it.id == savedPaletteId }) -> savedPaletteId
            else -> colorPalettes.firstOrNull { formatHexColor(it.primary) == formatHexColor(loadedAccent) }?.id
                ?: if (formatHexColor(loadedAccent) == DEFAULT_ACCENT_HEX) DEFAULT_PALETTE_ID else CUSTOM_PALETTE_ID
        }
        accent = if (selectedPaletteId != CUSTOM_PALETTE_ID) {
            colorPalettes.firstOrNull { it.id == selectedPaletteId }?.primary ?: loadedAccent
        } else {
            loadedAccent
        }
        customSecondary = p.getString(KEY_SECONDARY, null)?.let { parseHexColor(it) }
        tintStrength = p.getFloat(KEY_TINT_STRENGTH, DEFAULT_TINT_STRENGTH).coerceIn(0f, 1f)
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

    fun updatePalette(paletteId: String) {
        val preset = colorPalettes.firstOrNull { it.id == paletteId } ?: return
        selectedPaletteId = preset.id
        accent = preset.primary
        customSecondary = null
        prefs?.edit()
            ?.putString(KEY_PALETTE_ID, preset.id)
            ?.putString(KEY_ACCENT, formatHexColor(preset.primary))
            ?.remove(KEY_SECONDARY)
            ?.apply()
    }

    fun updateAccent(color: Color, secondaryOverride: Color? = null, tint: Float? = null) {
        val matched = if (secondaryOverride == null && tint == null) {
            colorPalettes.firstOrNull { formatHexColor(it.primary) == formatHexColor(color) }
        } else null
        accent = color
        selectedPaletteId = matched?.id ?: CUSTOM_PALETTE_ID
        customSecondary = secondaryOverride
        if (tint != null) tintStrength = tint.coerceIn(0f, 1f)
        prefs?.edit()
            ?.putString(KEY_PALETTE_ID, selectedPaletteId)
            ?.putString(KEY_ACCENT, formatHexColor(color))
            ?.apply {
                if (secondaryOverride != null) putString(KEY_SECONDARY, formatHexColor(secondaryOverride))
                else remove(KEY_SECONDARY)
                if (tint != null) putFloat(KEY_TINT_STRENGTH, tintStrength)
            }
            ?.apply()
    }

    fun updateTintStrength(value: Float) {
        tintStrength = value.coerceIn(0f, 1f)
        selectedPaletteId = CUSTOM_PALETTE_ID
        prefs?.edit()
            ?.putString(KEY_PALETTE_ID, CUSTOM_PALETTE_ID)
            ?.putFloat(KEY_TINT_STRENGTH, tintStrength)
            ?.apply()
    }

    fun updateSecondaryHighlight(color: Color?) {
        customSecondary = color
        prefs?.edit()?.apply {
            if (color != null) putString(KEY_SECONDARY, formatHexColor(color))
            else remove(KEY_SECONDARY)
        }?.apply()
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
        selectedPaletteId = DEFAULT_PALETTE_ID
        accent = defaultAccent
        customSecondary = null
        tintStrength = DEFAULT_TINT_STRENGTH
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
    // Harmonious palette generation (pure Kotlin, JVM-testable)
    // ------------------------------------------------------------------

    fun generatePaletteFromBase(
        base: Color,
        dark: Boolean,
        amoled: Boolean,
        tintStrength: Float = DEFAULT_TINT_STRENGTH,
        secondaryOverride: Color? = null
    ): CinePalette {
        val t = tintStrength.coerceIn(0f, 1f)
        val (h, s, _) = rgbToHsl(base)
        val mutedSat = (s * (0.10f + 0.22f * t)).coerceIn(0f, 0.26f)
        val secondary = secondaryOverride ?: harmoniousSecondary(base)
        return when {
            amoled -> CinePalette(
                background = Color(0xFF000000),
                surface = hslToColor(h, (mutedSat * 0.7f).coerceAtMost(0.20f), 0.055f),
                surfaceElevated = hslToColor(h, (mutedSat * 0.8f).coerceAtMost(0.22f), 0.095f),
                textPrimary = Color(0xFFF5F5F7),
                textSecondary = Color(0xFFB5B5C0),
                outline = hslToColor(h, (mutedSat * 0.9f).coerceAtMost(0.24f), 0.18f),
                secondary = secondary
            )
            dark -> CinePalette(
                background = hslToColor(h, (mutedSat * 0.75f).coerceAtMost(0.20f), 0.052f),
                surface = hslToColor(h, (mutedSat * 0.85f).coerceAtMost(0.22f), 0.095f),
                surfaceElevated = hslToColor(h, (mutedSat * 0.95f).coerceAtMost(0.24f), 0.135f),
                textPrimary = Color(0xFFF5F5F7),
                textSecondary = Color(0xFFB6B6C2),
                outline = hslToColor(h, (mutedSat * 0.95f).coerceAtMost(0.24f), 0.22f),
                secondary = secondary
            )
            else -> {
                // Light mode keeps subtle near-white tinted backgrounds rather than saturated hues.
                val lightSat = (s * (0.08f + 0.20f * t)).coerceIn(0f, 0.22f)
                CinePalette(
                    background = hslToColor(h, lightSat, 0.965f),
                    surface = Color(0xFFFFFFFF),
                    surfaceElevated = hslToColor(h, (lightSat * 1.1f).coerceAtMost(0.24f), 0.935f),
                    textPrimary = Color(0xFF15161B),
                    textSecondary = Color(0xFF5A5D6A),
                    outline = hslToColor(h, (lightSat * 1.1f).coerceAtMost(0.24f), 0.855f),
                    secondary = secondary
                )
            }
        }
    }

    /** Generates an analogous harmonious highlight colour ~28 degrees away on the colour wheel. */
    fun harmoniousSecondary(base: Color): Color {
        val (h, s, l) = rgbToHsl(base)
        return hslToColor((h + 28f) % 360f, (s * 0.92f).coerceIn(0.18f, 0.88f), l.coerceIn(0.54f, 0.72f))
    }

    private fun rgbToHsl(color: Color): FloatArray {
        val r = color.red.coerceIn(0f, 1f)
        val g = color.green.coerceIn(0f, 1f)
        val b = color.blue.coerceIn(0f, 1f)
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val l = (maxC + minC) / 2f
        val s = if (delta == 0f) 0f else delta / (1f - abs(2f * l - 1f)).coerceAtLeast(0.0001f)
        val h = when {
            delta == 0f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        return floatArrayOf((h + 360f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    private fun hslToColor(h: Float, s: Float, l: Float): Color {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
        val m = l - c / 2f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = 1f
        )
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
