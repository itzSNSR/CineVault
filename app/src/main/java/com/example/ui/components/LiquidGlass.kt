/*
 * Native glass button interactions adapted from Kyant0/AndroidLiquidGlass
 * catalog LiquidButton.kt (Apache License 2.0, Copyright 2025 Kyant),
 * ntvien/liquid-glass (Apache License 2.0, Copyright 2026 ntvien), and
 * styropyr0/PrismalAGSL (MIT License, Copyright (c) 2026 Saurav Sajeev).
 *
 * Refined for CineVault 6.0: restrained optical glass with neutral edges,
 * lower magnification, no colour bleeding and clean flat Minimal / Boxy Legacy
 * variants.
 */

package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.glass.CineBackdrop
import com.example.ui.glass.CineGlassHighlight
import com.example.ui.glass.CineGlassShadow
import com.example.ui.glass.CineInteractiveHighlight
import com.example.ui.glass.LocalGlassBackdrop
import com.example.ui.glass.LocalGlassTier
import com.example.ui.theme.BrandMusicGreen
import com.example.ui.glass.drawCineGlass
import com.example.ui.theme.Appearance
import com.example.ui.theme.BrandCineColor
import com.example.ui.theme.BrandFontFamily
import com.example.ui.theme.BrandVaultPurple
import com.example.ui.theme.CinematicRed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.cineGlassSurface
import com.example.ui.theme.systemAnimationsEnabled
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.defaultMinSize
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Consistent Liquid Glass tint densities using the same optical material.
 * Navigation & header stay airy; buttons & floating utilities stay denser.
 */
object GlassDensity {
    const val NAV_DARK = 0.32f
    const val NAV_LIGHT = 0.38f
    const val NAV_AMOLED = 0.36f
    const val HEADER_DARK = 0.30f
    const val HEADER_LIGHT = 0.38f
    const val HEADER_SCROLLED_DARK = 0.50f
    const val HEADER_SCROLLED_LIGHT = 0.58f
    const val PROVIDER_DARK = 0.48f
    const val PROVIDER_LIGHT = 0.56f
    const val CONTROL_DARK = 0.64f
    const val CONTROL_LIGHT = 0.72f
    const val UTILITY_DARK = 0.70f
    const val UTILITY_LIGHT = 0.78f
}

/**
 * Translucent surface.
 * Minimal: flat neutral surface with a hairline outline.
 * Boxy Legacy: flat boxy surface with a firmer outline.
 * Liquid Glass: restrained neutral frosted material (no gradients or tint bleed).
 */
fun Modifier.liquidGlass(
    radius: Dp = 22.dp,
    tint: Color = Color.Unspecified,
    alpha: Float = 0.52f,
    elevation: Dp = 0.dp
): Modifier = cineGlassSurface(radius = radius, alpha = alpha, elevation = elevation, tint = tint)

/**
 * Reusable native shader-based liquid glass button container.
 *
 * The optical refraction runs on the sampled [backdrop] layer beneath the
 * content. Press deformation moves only the glass capsule, so icons and text
 * stay crisp. Minimal and Boxy Legacy use flat, boxy controls.
 */
@Composable
fun LiquidGlassSurfaceButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: CineBackdrop = LocalGlassBackdrop.current,
    shape: Shape = CircleShape,
    tint: Color = Color.Unspecified,
    tintAlpha: Float = 0.64f,
    enabled: Boolean = true,
    isInteractive: Boolean = true,
    horizontalPadding: Dp = 16.dp,
    verticalPadding: Dp = 10.dp,
    blurRadius: Dp = 2.5.dp,
    magnification: Float = 0.045f,
    refractionHeight: Dp = 10.dp,
    refractionAmount: Dp = 13.dp,
    surfaceAlpha: Float = -1f,
    content: @Composable RowScope.() -> Unit
) {
    val baseMagnification = magnification
    val baseBlur = blurRadius
    val baseRefractionHeight = refractionHeight
    val baseRefractionAmount = refractionAmount
    val legacy = Appearance.isLegacy
    val minimal = Appearance.isMinimal
    val dark = Appearance.resolvedDark
    val palette = Appearance.palette
    val tier = LocalGlassTier.current
    val context = LocalContext.current
    val animate = Appearance.animationsEnabled && remember(context) { systemAnimationsEnabled(context) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val highlight = remember(scope) {
        CineInteractiveHighlight(animationScope = scope, glowColor = Color.White)
    }
    val hasTint = tint.isSpecified
    val effectiveTint = if (hasTint) {
        if (enabled) tint else tint.copy(alpha = 0.42f)
    } else Color.Unspecified

    if (minimal || legacy) {
        val flatShape = if (legacy) RoundedCornerShape(8.dp) else RoundedCornerShape(12.dp)
        val fill = when {
            hasTint -> if (enabled) effectiveTint else effectiveTint.copy(alpha = 0.45f)
            legacy -> palette.surfaceElevated
            else -> palette.surface
        }
        val borderColor = when {
            hasTint -> Color.Transparent
            legacy -> palette.outline
            else -> palette.outline
        }
        val borderMod = if (borderColor == Color.Transparent) Modifier else Modifier.border(1.dp, borderColor, flatShape)
        Row(
            modifier = modifier
                .clip(flatShape)
                .background(fill)
                .then(borderMod)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content
        )
        return
    }

    val resolvedControlAlpha = if (surfaceAlpha >= 0f) {
        surfaceAlpha.coerceIn(0f, 1f)
    } else {
        if (dark) GlassDensity.CONTROL_DARK else GlassDensity.CONTROL_LIGHT
    }
    val neutralSurface = if (dark) {
        Color(0xFF161720).copy(alpha = if (enabled) resolvedControlAlpha else 0.36f)
    } else {
        Color(0xFFFFFFFF).copy(alpha = if (enabled) resolvedControlAlpha else 0.42f)
    }
    val legacyFill = when {
        hasTint -> effectiveTint.copy(alpha = if (enabled) tintAlpha else 0.46f)
        dark -> Color(0xFF1B1C25).copy(alpha = if (enabled) (resolvedControlAlpha + 0.14f).coerceAtMost(0.90f) else 0.44f)
        else -> Color(0xFFFFFFFF).copy(alpha = if (enabled) (resolvedControlAlpha + 0.14f).coerceAtMost(0.92f) else 0.50f)
    }
    val legacyBorder = if (hasTint) {
        Color.Transparent
    } else {
        if (dark) Color.White.copy(alpha = 0.16f) else palette.outline
    }

    val glassLayerTransform: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
        if (isInteractive && enabled && animate) {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val p = highlight.pressProgress
            val pressLiftPx = with(density) { 2.5.dp.toPx() }
            val scaleBase = 1f + (pressLiftPx / h) * p
            val maxOffset = size.minDimension.coerceAtLeast(1f)
            val off = highlight.offset
            translationX = maxOffset * tanh(0.035f * off.x / maxOffset)
            translationY = maxOffset * tanh(0.035f * off.y / maxOffset)
            val maxDragScale = pressLiftPx / h
            val angle = atan2(off.y, off.x)
            val aspectX = (w / h).coerceAtMost(1f)
            val aspectY = (h / w).coerceAtMost(1f)
            scaleX = scaleBase + maxDragScale * abs(cos(angle) * off.x / size.maxDimension.coerceAtLeast(1f)) * aspectX
            scaleY = scaleBase + maxDragScale * abs(sin(angle) * off.y / size.maxDimension.coerceAtLeast(1f)) * aspectY
        }
    }

    Box(
        modifier = modifier
            .then(
                if (isInteractive && enabled && animate) highlight.pointerModifier else Modifier
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // Primary solid accent buttons keep a clean solid fill; glass buttons refract backdrop.
        if (hasTint && tintAlpha >= 0.99f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(shape)
                    .background(if (enabled) effectiveTint else effectiveTint.copy(alpha = 0.45f))
            )
        } else {
            // Glass lens + press deformation layer (refracts backdrop only, never icons/text).
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer(glassLayerTransform)
                    .drawCineGlass(
                        backdrop = backdrop,
                        shape = { shape },
                        tier = tier,
                        effects = { d ->
                            val params = this
                            with(d) {
                                val p = if (isInteractive && enabled && animate) {
                                    highlight.pressProgress
                                } else 0f
                                params.blurRadiusPx = baseBlur.toPx()
                                params.refractionHeightPx = (baseRefractionHeight + 2.dp * p).toPx()
                                params.refractionAmountPx = (baseRefractionAmount + 2.5.dp * p).toPx()
                                params.depthEffect = true
                                params.magnification = baseMagnification + 0.02f * p
                                params.saturation = if (hasTint) 1.04f else 1.08f
                            }
                        },
                        highlight = {
                            val p = if (isInteractive && enabled && animate) {
                                highlight.pressProgress
                            } else 0f
                            CineGlassHighlight(
                                width = 0.85.dp,
                                blurRadius = 0.35.dp,
                                alpha = 0.48f + 0.18f * p,
                                color = Color.White.copy(alpha = if (dark || hasTint) 0.24f else 0.52f),
                                angleDegrees = 90f,
                                falloff = 1.8f
                            )
                        },
                        shadow = {
                            CineGlassShadow(
                                radius = if (enabled) 6.dp else 3.dp,
                                offset = DpOffset(0.dp, if (enabled) 2.5.dp else 1.5.dp),
                                color = Color.Black.copy(alpha = if (dark) 0.28f else 0.11f),
                                alpha = if (enabled) 1f else 0.5f
                            )
                        },
                        layerBlock = if (isInteractive && enabled && animate) glassLayerTransform else null,
                        onDrawSurface = {
                            if (hasTint) {
                                drawRect(effectiveTint.copy(alpha = if (enabled) tintAlpha else 0.38f))
                            } else {
                                drawRect(neutralSurface)
                            }
                        },
                        fallbackSurfaceColor = legacyFill,
                        fallbackBorderColor = legacyBorder
                    )
                    .then(if (isInteractive && enabled && animate) highlight.drawModifier else Modifier)
            )
        }

        // Crisp un-zoomed icons and text sit directly above the glass lens.
        Row(
            modifier = Modifier
                .graphicsLayer {
                    if (isInteractive && enabled && animate) {
                        val maxOffset = size.minDimension.coerceAtLeast(1f)
                        val off = highlight.offset
                        translationX = maxOffset * tanh(0.035f * off.x / maxOffset) * 0.25f
                        translationY = maxOffset * tanh(0.035f * off.y / maxOffset) * 0.25f
                    }
                }
                .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content
        )
    }
}

/** Primary action button (Play, Resume, Retry, Update Now, etc.). */
@Composable
fun LiquidGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Color = CinematicRed,
    enabled: Boolean = true,
    backdrop: CineBackdrop = LocalGlassBackdrop.current
) {
    val hasTint = accent.isSpecified
    val contentColor = if (hasTint) Appearance.onAccentColor(accent) else Appearance.palette.textPrimary
    val effectiveContent = if (enabled) contentColor else contentColor.copy(alpha = 0.65f)
    val buttonShape: Shape = if (Appearance.isLegacy) RoundedCornerShape(8.dp) else CircleShape
    LiquidGlassSurfaceButton(
        onClick = onClick,
        modifier = modifier,
        backdrop = backdrop,
        shape = buttonShape,
        tint = accent,
        tintAlpha = 1f,
        enabled = enabled,
        horizontalPadding = 16.dp,
        verticalPadding = 0.dp,
        blurRadius = 1.5.dp,
        magnification = 0.03f,
        refractionHeight = 8.dp,
        refractionAmount = 10.dp
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = effectiveContent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = effectiveContent,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Secondary denser clear glass action with crisp centered icon and label. */
@Composable
fun LiquidGlassSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    backdrop: CineBackdrop = LocalGlassBackdrop.current
) {
    val palette = Appearance.palette
    val dark = Appearance.resolvedDark
    val buttonShape: Shape = if (Appearance.isLegacy) RoundedCornerShape(8.dp) else CircleShape
    LiquidGlassSurfaceButton(
        onClick = onClick,
        modifier = modifier,
        backdrop = backdrop,
        shape = buttonShape,
        tint = Color.Unspecified,
        surfaceAlpha = if (dark) GlassDensity.CONTROL_DARK else GlassDensity.CONTROL_LIGHT,
        enabled = enabled,
        horizontalPadding = 14.dp,
        verticalPadding = 0.dp,
        blurRadius = 3.dp,
        magnification = 0.035f,
        refractionHeight = 9.dp,
        refractionAmount = 11.dp
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (enabled) palette.textPrimary else palette.textSecondary.copy(alpha = 0.5f),
                modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = if (enabled) palette.textPrimary else palette.textSecondary.copy(alpha = 0.55f),
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Compact refined tab chip. Selected state uses a quiet accent container and
 * readable accent text; no glossy capsule, no shader lens.
 */
@Composable
fun LiquidFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    backdrop: CineBackdrop = LocalGlassBackdrop.current
) {
    val palette = Appearance.palette
    val accent = Appearance.accent
    val accentContent = Appearance.accentContent
    val shape = if (Appearance.isLegacy) RoundedCornerShape(6.dp) else CircleShape
    val fill = when {
        selected -> Appearance.accentContainer
        else -> Color.Transparent
    }
    val borderColor = when {
        selected -> accent.copy(alpha = if (Appearance.resolvedDark) 0.48f else 0.36f)
        else -> palette.outline.copy(alpha = 0.50f)
    }
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .clip(shape)
            .background(fill)
            .border(1.dp, borderColor, shape)
            .selectable(
                selected = selected,
                role = Role.Tab,
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) accentContent else palette.textSecondary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

/** Circular (or boxy in Legacy) denser glass icon button for Watch Later, Favorite, Back, Share, etc. */
@Composable
fun LiquidGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = TextPrimary,
    size: Dp = 44.dp,
    surfaceAlpha: Float = -1f,
    backdrop: CineBackdrop = LocalGlassBackdrop.current
) {
    val palette = Appearance.palette
    val dark = Appearance.resolvedDark
    val tier = LocalGlassTier.current
    val context = LocalContext.current
    val animate = Appearance.animationsEnabled && remember(context) { systemAnimationsEnabled(context) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val highlight = remember(scope) {
        CineInteractiveHighlight(animationScope = scope, glowColor = Color.White)
    }
    val minimal = Appearance.isMinimal
    val legacy = Appearance.isLegacy
    val buttonShape: Shape = if (legacy) RoundedCornerShape(8.dp) else CircleShape

    if (minimal || legacy) {
        Box(
            modifier = modifier
                .size(size)
                .clip(buttonShape)
                .background(if (legacy) palette.surfaceElevated else palette.surface)
                .border(1.dp, palette.outline, buttonShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(size * 0.45f))
        }
        return
    }

    val resolvedAlpha = if (surfaceAlpha >= 0f) {
        surfaceAlpha.coerceIn(0f, 1f)
    } else {
        if (dark) GlassDensity.UTILITY_DARK else GlassDensity.UTILITY_LIGHT
    }
    val neutralSurface = if (dark) Color(0xFF161720).copy(alpha = resolvedAlpha) else Color.White.copy(alpha = resolvedAlpha)
    val glassTransform: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
        if (animate) {
            val h = this.size.height.coerceAtLeast(1f)
            val p = highlight.pressProgress
            val lift = with(density) { 2.5.dp.toPx() } / h
            val s = 1f + lift * p
            scaleX = s
            scaleY = s
            val maxOffset = this.size.minDimension.coerceAtLeast(1f)
            val off = highlight.offset
            translationX = maxOffset * tanh(0.035f * off.x / maxOffset)
            translationY = maxOffset * tanh(0.035f * off.y / maxOffset)
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .then(if (animate) highlight.pointerModifier else Modifier)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer(glassTransform)
                .drawCineGlass(
                    backdrop = backdrop,
                    shape = { CircleShape },
                    tier = tier,
                    effects = { d ->
                        with(d) {
                            val p = if (animate) highlight.pressProgress else 0f
                            blurRadiusPx = 3.dp.toPx()
                            refractionHeightPx = (9.dp + 2.dp * p).toPx()
                            refractionAmountPx = (10.dp + 2.5.dp * p).toPx()
                            depthEffect = true
                            magnification = 0.04f + 0.02f * p
                            saturation = 1.08f
                        }
                    },
                    highlight = {
                        CineGlassHighlight(
                            width = 0.85.dp,
                            blurRadius = 0.35.dp,
                            alpha = 0.50f,
                            color = Color.White.copy(alpha = if (dark) 0.24f else 0.54f),
                            angleDegrees = 90f,
                            falloff = 1.8f
                        )
                    },
                    shadow = {
                        CineGlassShadow(
                            radius = 6.dp,
                            offset = DpOffset(0.dp, 2.dp),
                            color = Color.Black.copy(alpha = if (dark) 0.28f else 0.11f)
                        )
                    },
                    layerBlock = if (animate) glassTransform else null,
                    onDrawSurface = { drawRect(neutralSurface) },
                    fallbackSurfaceColor = if (dark) Color(0xFF1A1B24).copy(alpha = (resolvedAlpha + 0.12f).coerceAtMost(0.90f)) else Color.White.copy(alpha = (resolvedAlpha + 0.12f).coerceAtMost(0.92f)),
                    fallbackBorderColor = if (dark) Color.White.copy(alpha = 0.16f) else palette.outline
                )
                .then(if (animate) highlight.drawModifier else Modifier)
        )
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size * 0.45f)
        )
    }
}

@Composable
fun LiquidDots(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    dotSize: Dp = 7.dp
) {
    val context = LocalContext.current
    val animate = Appearance.animationsEnabled && remember(context) { systemAnimationsEnabled(context) }
    val dotColor = if (color == Color.Unspecified) Appearance.accentContent else color
    if (!animate) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(0.45f, 0.78f, 0.45f).forEach { alpha ->
                Box(
                    Modifier
                        .size(dotSize)
                        .background(dotColor.copy(alpha = alpha), CircleShape)
                )
            }
        }
        return
    }
    val transition = rememberInfiniteTransition(label = "liquid-dots")
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(3) { index ->
            val animated by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 620, delayMillis = index * 110),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "dot-alpha-$index"
            )
            Box(
                Modifier
                    .size(dotSize)
                    .background(dotColor.copy(alpha = animated), CircleShape)
            )
        }
    }
}

/**
 * CineVault brand wordmark. This is the ONLY text that uses the fixed brand
 * font; the rest of the app respects the user's Android system font.
 * "Cine" is white in dark themes and dark in light themes; "Vault" keeps its
 * fixed signature purple regardless of the selected colour palette.
 */
@Composable
fun CineVaultWordmark(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 26.sp
) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = BrandCineColor)) { append("Cine") }
            withStyle(SpanStyle(color = BrandVaultPurple)) { append("Vault") }
        },
        modifier = modifier,
        fontFamily = BrandFontFamily,
        fontSize = fontSize,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.2).sp
    )
}

@Composable
fun CineMusicWordmark(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 26.sp
) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = BrandCineColor)) { append("Cine") }
            withStyle(SpanStyle(color = BrandMusicGreen)) { append("Music") }
        },
        modifier = modifier,
        fontFamily = BrandFontFamily,
        fontSize = fontSize,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.2).sp
    )
}
