package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

// Dynamic CineVault palette. These are computed from [Appearance] snapshot
// state, so every composable that reads them recomposes immediately when the
// user changes the appearance mode or accent colour.

/** Primary brand accent. Follows the selected accent colour. */
val CinematicRed: Color get() = Appearance.accent

/** Deeper shade of the accent for pressed states and subtle gradients. */
val CrimsonRed: Color get() = lerp(Appearance.accent, Color.Black, 0.32f)

/** Soft highlight derived from the accent (or a neutral sheen in Minimal mode). */
val GlassHighlight: Color
    get() = if (Appearance.isMinimal) {
        Appearance.palette.textSecondary
    } else {
        lerp(Appearance.accent, Color.White, 0.62f)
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
