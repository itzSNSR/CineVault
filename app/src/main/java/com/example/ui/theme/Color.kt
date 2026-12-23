package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

// Dynamic CineVault palette. These are computed from [Appearance] snapshot
// state, so every composable that reads them recomposes immediately when the
// user changes the appearance mode or colour palette.

/** Primary brand accent. Follows the selected colour palette. */
val CinematicRed: Color get() = Appearance.accent

/** Deeper shade of the accent for pressed states and subtle gradients. */
val CrimsonRed: Color get() = lerp(Appearance.accent, Color.Black, 0.32f)

/** Secondary highlight coordinated with the active palette. */
val SecondaryHighlight: Color get() = Appearance.secondaryAccent

/** Fixed CineVault / CineMusic wordmark colours — independent of user palette selection. */
val BrandCineColor: Color get() = Appearance.brandCineColor
val BrandVaultPurple: Color get() = Appearance.brandVaultColor
val BrandMusicGreen: Color
    get() = if (Appearance.resolvedDark) Color(0xFF30C878) else Color(0xFF17874D)

/** Soft neutral highlight (never bleeds palette hues into clear glass). */
val GlassHighlight: Color
    get() = if (Appearance.isMinimal || Appearance.isLegacy) {
        Appearance.palette.textSecondary
    } else {
        lerp(Appearance.palette.textPrimary, Color.White, 0.45f)
    }

val ObsidianDark: Color get() = Appearance.palette.background
val ObsidianCard: Color get() = Appearance.palette.surface
val ObsidianElevated: Color get() = Appearance.palette.surfaceElevated
val TextPrimary: Color get() = Appearance.palette.textPrimary
val TextSecondary: Color get() = Appearance.palette.textSecondary
val OutlineSubtle: Color get() = Appearance.palette.outline

/** Readable accent foreground for labels and icons. */
val AccentContent: Color get() = Appearance.accentContent

/** Subtle accent-tinted container for selected controls. */
val AccentContainer: Color get() = Appearance.accentContainer

/** Readable text/icon colour on top of a solid accent fill. */
val OnAccent: Color get() = Appearance.onAccent
