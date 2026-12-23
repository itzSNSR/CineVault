package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {

    @Test fun coordinatedPalettesContainAllSixOptions() {
        val ids = Appearance.colorPalettes.map { it.id }
        assertEquals(listOf("amethyst", "ocean", "emerald", "rosewood", "sunset", "graphite"), ids)
        assertTrue(Appearance.colorPalettes.all { Appearance.formatHexColor(it.primary).matches(Regex("#[0-9A-F]{6}")) })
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

    @Test fun paletteFollowsModeAndStaysSubtleInLightMode() {
        Appearance.resetDefaults()
        Appearance.updatePalette("ocean")
        Appearance.updateMode(AppearanceMode.AMOLED)
        assertEquals("#000000", Appearance.formatHexColor(Appearance.palette.background))

        Appearance.updateMode(AppearanceMode.LIGHT)
        assertFalse(Appearance.resolvedDark)
        assertTrue(Appearance.relativeLuminance(Appearance.palette.background) > 0.85)
        assertTrue(Appearance.formatHexColor(Appearance.palette.textPrimary) != "#FFFFFF")

        Appearance.updateMode(AppearanceMode.DARK)
        assertTrue(Appearance.resolvedDark)
        assertTrue(Appearance.relativeLuminance(Appearance.palette.background) < 0.05)
        Appearance.resetDefaults()
    }

    @Test fun brandVaultPurpleStaysFixedAcrossPalettes() {
        Appearance.resetDefaults()
        val darkPurple = Appearance.brandVaultColor
        Appearance.updatePalette("sunset")
        assertEquals(darkPurple, Appearance.brandVaultColor)
        Appearance.updateMode(AppearanceMode.LIGHT)
        val lightPurple = Appearance.brandVaultColor
        Appearance.updatePalette("emerald")
        assertEquals(lightPurple, Appearance.brandVaultColor)
        Appearance.resetDefaults()
    }

    @Test fun customBaseColorGeneratesPureBlackAmoledAndReadableLight() {
        val amoled = Appearance.generatePaletteFromBase(Color(0xFF0EA5E9), dark = true, amoled = true)
        assertEquals("#000000", Appearance.formatHexColor(amoled.background))
        val light = Appearance.generatePaletteFromBase(Color(0xFFDC2626), dark = false, amoled = false)
        assertTrue(Appearance.relativeLuminance(light.background) > 0.85)
    }

    @Test fun defaultsRestoreLiquidGlassDarkAmethystNormalAnimationsAndHaptics() {
        Appearance.updateStyle(InterfaceStyle.MINIMAL)
        Appearance.updatePalette("emerald")
        Appearance.updatePosterLayout(PosterLayout.COMPACT)
        Appearance.updateAnimationsEnabled(false)
        Appearance.updateHapticsEnabled(false)
        Appearance.resetDefaults()
        assertEquals(InterfaceStyle.LIQUID_GLASS, Appearance.style)
        assertEquals(AppearanceMode.DARK, Appearance.mode)
        assertEquals(Appearance.DEFAULT_PALETTE_ID, Appearance.selectedPaletteId)
        assertEquals(PosterLayout.NORMAL, Appearance.posterLayout)
        assertTrue(Appearance.animationsEnabled)
        assertTrue(Appearance.hapticsEnabled)
        assertEquals(Appearance.DEFAULT_ACCENT_HEX, Appearance.hexString(Appearance.accent))
    }

    @Test fun settingsAreIndependent() {
        Appearance.resetDefaults()
        Appearance.updateMode(AppearanceMode.LIGHT)
        Appearance.updateStyle(InterfaceStyle.MINIMAL)
        Appearance.updateAccentHex("#DC2626")
        Appearance.updatePosterLayout(PosterLayout.COMPACT)
        Appearance.updateAnimationsEnabled(false)
        Appearance.updateMode(AppearanceMode.AMOLED)
        assertEquals(InterfaceStyle.MINIMAL, Appearance.style)
        assertEquals("#DC2626", Appearance.hexString(Appearance.accent))
        assertEquals(PosterLayout.COMPACT, Appearance.posterLayout)
        assertFalse(Appearance.animationsEnabled)
        Appearance.updateStyle(InterfaceStyle.BOXY_LEGACY)
        assertEquals(AppearanceMode.AMOLED, Appearance.mode)
        Appearance.resetDefaults()
    }

    @Test fun accentForegroundsStayReadableForPalettesAndCustomColours() {
        val samples = Appearance.colorPalettes.map { it.primary } + listOf(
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
        assertEquals(Appearance.onAccentColor(Color.White), Appearance.onAccentColor(Color(0xFFFFFF00)))
        assertTrue(Appearance.onAccentColor(Color.White) != Color.White)
    }
}
