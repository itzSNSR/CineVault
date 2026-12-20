package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {

    @Test fun presetsContainAllRequiredColours() {
        val names = Appearance.presets.map { it.name }
        assertEquals(listOf("Purple", "Blue", "Green", "Teal", "Pink", "Red", "Orange"), names)
        assertTrue(Appearance.presets.all { Appearance.formatHexColor(it.color).matches(Regex("#[0-9A-F]{6}")) })
        assertEquals("#7C3AED", Appearance.DEFAULT_ACCENT_HEX)
        assertEquals("#7C3AED", Appearance.formatHexColor(Appearance.defaultAccent))
    }

    @Test fun hexParsingAcceptsValidValuesAndRejectsInvalidOnes() {
        assertEquals("#3B82F6", Appearance.parseHexColor("#3B82F6")?.let { Appearance.formatHexColor(it) })
        assertEquals("#EC4899", Appearance.parseHexColor("ec4899")?.let { Appearance.formatHexColor(it) })
        assertNull(Appearance.parseHexColor("#12345"))
        assertNull(Appearance.parseHexColor("not-a-colour"))
        assertNull(Appearance.parseHexColor("#GGGGGG"))
        assertNotNull(Appearance.parseHexColor("  #22C55E  "))
    }

    @Test fun setAccentHexKeepsPreviousValueOnBadInput() {
        val before = Appearance.accent
        assertTrue(Appearance.updateAccentHex("#14B8A6"))
        assertEquals("#14B8A6", Appearance.hexString(Appearance.accent))
        assertFalse(Appearance.updateAccentHex("zzz"))
        assertEquals("#14B8A6", Appearance.hexString(Appearance.accent))
        Appearance.updateAccent(before)
    }

    @Test fun paletteFollowsModeSelection() {
        val previousMode = Appearance.mode
        Appearance.updateMode(AppearanceMode.AMOLED)
        assertEquals("#000000", Appearance.formatHexColor(Appearance.palette.background))
        Appearance.updateMode(AppearanceMode.LIGHT)
        assertFalse(Appearance.resolvedDark)
        assertTrue(Appearance.formatHexColor(Appearance.palette.textPrimary) != "#FFFFFF")
        Appearance.updateMode(AppearanceMode.DARK)
        assertTrue(Appearance.resolvedDark)
        assertEquals("#0B0B0F", Appearance.formatHexColor(Appearance.palette.background))
        Appearance.updateMode(previousMode)
    }

    @Test fun defaultsRestoreLiquidGlassDarkNormalAnimationsAndHaptics() {
        Appearance.updateStyle(InterfaceStyle.MINIMAL)
        Appearance.updatePosterLayout(PosterLayout.COMPACT)
        Appearance.updateAnimationsEnabled(false)
        Appearance.updateHapticsEnabled(false)
        Appearance.resetDefaults()
        assertEquals(InterfaceStyle.LIQUID_GLASS, Appearance.style)
        assertEquals(AppearanceMode.DARK, Appearance.mode)
        assertEquals(PosterLayout.NORMAL, Appearance.posterLayout)
        assertTrue(Appearance.animationsEnabled)
        assertTrue(Appearance.hapticsEnabled)
        assertEquals(Appearance.DEFAULT_ACCENT_HEX, Appearance.hexString(Appearance.accent))
    }

    @Test fun hapticsDefaultOnAndCanBeDisabledIndependently() {
        Appearance.resetDefaults()
        assertTrue(Appearance.hapticsEnabled)
        Appearance.updateHapticsEnabled(false)
        assertFalse(Appearance.hapticsEnabled)
        assertTrue(Appearance.animationsEnabled)
        assertEquals(InterfaceStyle.LIQUID_GLASS, Appearance.style)
        Appearance.resetDefaults()
    }

    @Test fun settingsAreIndependent() {
        Appearance.resetDefaults()
        Appearance.updateMode(AppearanceMode.LIGHT)
        Appearance.updateStyle(InterfaceStyle.MINIMAL)
        Appearance.updateAccentHex("#DC2626")
        Appearance.updatePosterLayout(PosterLayout.COMPACT)
        Appearance.updateAnimationsEnabled(false)
        // Changing one setting must not reset the others.
        Appearance.updateMode(AppearanceMode.AMOLED)
        assertEquals(InterfaceStyle.MINIMAL, Appearance.style)
        assertEquals("#DC2626", Appearance.hexString(Appearance.accent))
        assertEquals(PosterLayout.COMPACT, Appearance.posterLayout)
        assertFalse(Appearance.animationsEnabled)
        Appearance.updateStyle(InterfaceStyle.LIQUID_GLASS)
        assertEquals(AppearanceMode.AMOLED, Appearance.mode)
        Appearance.resetDefaults()
    }

    @Test fun accentForegroundsStayReadableForPresetsAndCustomColours() {
        val samples = Appearance.presets.map { it.color } + listOf(
            Color.White,
            Color(0xFFFFFF00),
            Color(0xFF000000),
            Color(0xFF777777),
            Color(0xFF00FF00)
        )
        for (color in samples) {
            val onAccent = Appearance.onAccentColor(color)
            assertTrue(
                "onAccent contrast for ${Appearance.formatHexColor(color)}",
                Appearance.contrastRatio(onAccent, color) >= 3.0
            )
            val onDark = Appearance.readableAccentOnDark(color)
            assertTrue(
                "dark-surface contrast for ${Appearance.formatHexColor(color)}",
                Appearance.contrastRatio(onDark, Color(0xFF111116)) >= 4.5
            )
            val onLight = Appearance.readableAccentOnLight(color)
            assertTrue(
                "light-surface contrast for ${Appearance.formatHexColor(color)}",
                Appearance.contrastRatio(onLight, Color(0xFFF4F5F8)) >= 4.5
            )
        }
        // Light accent must never get white text on top.
        assertEquals(Appearance.onAccentColor(Color.White), Appearance.onAccentColor(Color(0xFFFFFF00)))
        assertTrue(Appearance.onAccentColor(Color.White) != Color.White)
    }
}
