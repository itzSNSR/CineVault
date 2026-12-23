package com.example.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val GlassSpacing = 12.dp

/**
 * Shared CineVault surface renderer for standard content and controls.
 *
 * Minimal: one flat neutral surface with a hairline outline.
 * Boxy Legacy: flat neutral surface with a squarer corner and a firmer outline.
 * Liquid Glass: restrained neutral frosted material - a controlled translucent
 * body, one thin soft edge highlight and a small natural shadow. No colour wash,
 * no bloom, no glossy diagonal sheen and no accent tint bleeding.
 *
 * For optical glass controls (navigation, provider selector, floating header)
 * the native shader engine in ui/glass/DrawCineGlass.kt is used instead.
 */
fun Modifier.cineGlassSurface(
    radius: Dp = 18.dp,
    alpha: Float = 0.52f,
    elevation: Dp = 0.dp,
    tint: Color = Color.Unspecified
): Modifier {
    val palette = Appearance.palette
    val explicitTint = tint != Color.Unspecified
    val baseTint = when {
        explicitTint -> tint
        Appearance.isAmoled -> Color(0xFF0E0E13)
        Appearance.resolvedDark -> Color(0xFF191A22)
        else -> Color(0xFFFFFFFF)
    }
    val darkGlass = Appearance.relativeLuminance(baseTint) < 0.38

    if (Appearance.isMinimal) {
        val shape = RoundedCornerShape(radius)
        val flat = if (explicitTint) baseTint else palette.surface
        val outline = if (explicitTint && darkGlass) Color.White.copy(alpha = 0.18f) else palette.outline
        return clip(shape)
            .background(flat)
            .border(1.dp, outline, shape)
    }

    if (Appearance.isLegacy) {
        val shape = RoundedCornerShape(radius.coerceAtMost(10.dp))
        val flat = if (explicitTint) baseTint else palette.surface
        return clip(shape)
            .background(flat)
            .border(1.dp, palette.outline, shape)
    }

    val shape = RoundedCornerShape(radius)
    val requested = alpha.coerceIn(0.20f, 0.92f)
    val bodyAlpha = if (darkGlass) {
        (0.34f + requested * 0.34f).coerceIn(0.38f, 0.66f)
    } else {
        (0.44f + requested * 0.30f).coerceIn(0.52f, 0.74f)
    }
    val shadowElevation = if (elevation <= 0.dp) 1.dp else elevation.coerceAtMost(4.dp)
    val ambient = if (darkGlass) Color.Black.copy(alpha = 0.28f) else Color(0xFF1A2235).copy(alpha = 0.10f)
    val spot = if (darkGlass) Color.Black.copy(alpha = 0.22f) else Color(0xFF1A2235).copy(alpha = 0.08f)
    val edgeTop = if (darkGlass) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.85f)
    val edgeBottom = if (darkGlass) Color.White.copy(alpha = 0.06f) else palette.outline.copy(alpha = 0.65f)

    return shadow(shadowElevation, shape, clip = false, ambientColor = ambient, spotColor = spot)
        .clip(shape)
        .drawWithCache {
            val corner = CornerRadius(radius.toPx(), radius.toPx())
            val body = Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to baseTint.copy(alpha = (bodyAlpha + 0.04f).coerceAtMost(0.76f)),
                    0.55f to baseTint.copy(alpha = bodyAlpha),
                    1f to baseTint.copy(alpha = (bodyAlpha - 0.04f).coerceAtLeast(0.30f))
                )
            )
            val edge = Brush.verticalGradient(
                colors = listOf(edgeTop, edgeBottom),
                startY = 0f,
                endY = size.height.coerceAtLeast(1f)
            )
            val strokeWidth = 1.dp.toPx()
            onDrawBehind {
                drawRoundRect(brush = body, cornerRadius = corner)
                drawRoundRect(
                    brush = edge,
                    cornerRadius = corner,
                    style = Stroke(width = strokeWidth)
                )
            }
        }
}

/**
 * Screen background shared by every main screen.
 * Minimal / Boxy Legacy: flat background colour.
 * Liquid Glass: clean neutral base with one very soft neutral light gradient so
 * translucent controls have depth beneath them. No accent colour wash.
 */
fun Modifier.cineVaultScreenBackground(): Modifier {
    val palette = Appearance.palette
    if (Appearance.isMinimal || Appearance.isLegacy || Appearance.isAmoled) return background(palette.background)
    val dark = Appearance.resolvedDark
    return drawWithCache {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val endTint = if (dark) {
            androidx.compose.ui.graphics.lerp(palette.background, Color.Black, 0.25f)
        } else {
            androidx.compose.ui.graphics.lerp(palette.background, palette.outline, 0.16f)
        }
        val base = Brush.verticalGradient(listOf(palette.background, endTint))
        val softLight = Brush.radialGradient(
            colors = listOf(
                (if (dark) palette.surfaceElevated else Color.White).copy(alpha = if (dark) 0.38f else 0.55f),
                Color.Transparent
            ),
            center = Offset(w * 0.14f, h * 0.02f),
            radius = maxOf(w, h) * 0.80f
        )
        onDrawBehind {
            drawRect(brush = base)
            drawRect(brush = softLight)
        }
    }
}

/** Shared card surface alias kept for existing call sites. */
fun Modifier.glass(radius: Dp = 18.dp, elevation: Dp = 0.dp): Modifier =
    cineGlassSurface(radius = radius, alpha = 0.50f, elevation = elevation)
