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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max

val GlassSpacing = 12.dp

/**
 * Shared CineVault glass renderer.
 *
 * Minimal: one flat neutral surface with a hairline outline. No gradients,
 * no shadow, no blur and no accent wash.
 *
 * Liquid Glass: a clean, transparent neutral surface built from repeated
 * layers instead of opaque cards or metallic gradients -
 *  - a low-alpha frosted body fill,
 *  - a soft light bloom in the top-left corner (refraction),
 *  - a diagonal edge reflection across the glass,
 *  - a thin specular inner top line and a bright-to-soft outer edge,
 *  - a small, soft shadow for depth.
 * The selected accent colour is never used as a surface fill.
 */
fun Modifier.cineGlassSurface(
    radius: Dp = 18.dp,
    alpha: Float = 0.52f,
    elevation: Dp = 0.dp,
    tint: Color = Color.Unspecified
): Modifier {
    val palette = Appearance.palette
    val shape = RoundedCornerShape(radius)
    val explicitTint = tint != Color.Unspecified
    val baseTint = when {
        explicitTint -> tint
        Appearance.isAmoled -> Color(0xFF0E0E13)
        Appearance.resolvedDark -> Color(0xFF191A22)
        else -> Color(0xFFFFFFFF)
    }
    val darkGlass = Appearance.relativeLuminance(baseTint) < 0.38

    if (Appearance.isMinimal) {
        val flat = if (explicitTint) baseTint else palette.surface
        val outline = if (explicitTint && darkGlass) Color.White.copy(alpha = 0.20f) else palette.outline
        return clip(shape)
            .background(flat)
            .border(1.dp, outline, shape)
    }

    val requested = alpha.coerceIn(0.20f, 0.92f)
    val bodyAlpha = if (darkGlass) {
        (requested * 0.66f + 0.05f).coerceIn(0.30f, 0.64f)
    } else {
        (0.36f + requested * 0.28f).coerceIn(0.44f, 0.68f)
    }
    val shadowElevation = if (elevation <= 0.dp) 1.dp else elevation.coerceAtMost(6.dp)
    val ambient = if (darkGlass) Color.Black.copy(alpha = 0.38f) else Color(0xFF1A2235).copy(alpha = 0.14f)
    val spot = if (darkGlass) Color.Black.copy(alpha = 0.32f) else Color(0xFF1A2235).copy(alpha = 0.10f)
    val edgeLine = if (darkGlass) Color.White.copy(alpha = 0.22f) else palette.outline
    val whiteGlow = if (darkGlass) 0.12f else 0.55f

    return shadow(shadowElevation, shape, clip = false, ambientColor = ambient, spotColor = spot)
        .clip(shape)
        .drawWithCache {
            val corner = CornerRadius(radius.toPx(), radius.toPx())
            val body = Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to baseTint.copy(alpha = (bodyAlpha + (if (darkGlass) 0.06f else 0.05f)).coerceAtMost(0.78f)),
                    0.48f to baseTint.copy(alpha = bodyAlpha),
                    1f to baseTint.copy(alpha = (bodyAlpha - 0.05f).coerceAtLeast(0.26f))
                )
            )
            val bloom = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = whiteGlow), Color.Transparent),
                center = Offset(size.width * 0.16f, 0f),
                radius = max(size.width * 0.78f, 1f)
            )
            val refraction = Brush.linearGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    0.44f to Color.White.copy(alpha = if (darkGlass) 0.045f else 0.20f),
                    0.56f to Color.White.copy(alpha = if (darkGlass) 0.075f else 0.30f),
                    1f to Color.Transparent
                ),
                start = Offset(size.width * 0.05f, size.height),
                end = Offset(size.width * 0.95f, 0f)
            )
            val outerEdge = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (darkGlass) 0.34f else 0.95f),
                    Color.White.copy(alpha = if (darkGlass) 0.06f else 0.34f),
                    edgeLine.copy(alpha = if (darkGlass) 0.55f else 0.55f),
                    Color.White.copy(alpha = if (darkGlass) 0.14f else 0.46f)
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
            val topSpecular = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (darkGlass) 0.20f else 0.72f),
                    Color.Transparent
                ),
                endY = size.height * 0.42f
            )
            val strokeWidth = 1.dp.toPx()
            onDrawBehind {
                drawRoundRect(brush = body, cornerRadius = corner)
                drawRoundRect(brush = bloom, cornerRadius = corner)
                drawRoundRect(brush = refraction, cornerRadius = corner)
                drawRoundRect(
                    brush = topSpecular,
                    size = Size(size.width, size.height),
                    cornerRadius = corner,
                    style = Stroke(width = strokeWidth)
                )
                drawRoundRect(
                    brush = outerEdge,
                    cornerRadius = corner,
                    style = Stroke(width = strokeWidth)
                )
            }
        }
}

/**
 * Screen background shared by every main screen.
 * Minimal: flat background colour. Liquid Glass: clean neutral base with soft
 * ambient light pools so translucent glass surfaces have depth beneath them.
 * It is a static draw-cache layer, so it adds no per-frame rendering cost.
 */
fun Modifier.cineVaultScreenBackground(): Modifier {
    val palette = Appearance.palette
    if (Appearance.isMinimal) return background(palette.background)
    val dark = Appearance.resolvedDark
    val amoled = Appearance.isAmoled
    val accent = Appearance.accent
    return drawWithCache {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val span = max(w, h)
        val base = Brush.verticalGradient(
            listOf(
                palette.background,
                when {
                    amoled -> Color(0xFF030305)
                    dark -> Color(0xFF08080C)
                    else -> Color(0xFFEEF0F5)
                }
            )
        )
        val topGlow = Brush.radialGradient(
            colors = listOf(
                (if (dark) Color(0xFF1A1D30) else Color.White).copy(alpha = if (dark) 0.92f else 0.96f),
                Color.Transparent
            ),
            center = Offset(w * 0.08f, h * 0.03f),
            radius = span * 0.82f
        )
        val sideGlow = Brush.radialGradient(
            colors = listOf(
                (if (dark) Color(0xFF0D1824) else Color(0xFFDCE4F3)).copy(alpha = if (dark) 0.85f else 0.68f),
                Color.Transparent
            ),
            center = Offset(w * 0.96f, h * 0.42f),
            radius = span * 0.72f
        )
        val accentPool = Brush.radialGradient(
            colors = listOf(
                accent.copy(alpha = if (dark) 0.10f else 0.06f),
                Color.Transparent
            ),
            center = Offset(w * 0.14f, h * 0.96f),
            radius = span * 0.66f
        )
        onDrawBehind {
            drawRect(brush = base)
            drawRect(brush = topGlow)
            drawRect(brush = sideGlow)
            drawRect(brush = accentPool)
        }
    }
}

/** Shared card surface alias kept for existing call sites. */
fun Modifier.glass(radius: Dp = 18.dp, elevation: Dp = 0.dp): Modifier =
    cineGlassSurface(radius = radius, alpha = 0.54f, elevation = elevation)
