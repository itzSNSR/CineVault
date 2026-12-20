/*
 * Native glass button interactions adapted from Kyant0/AndroidLiquidGlass
 * catalog LiquidButton.kt (Apache License 2.0, Copyright 2025 Kyant),
 * ntvien/liquid-glass (Apache License 2.0, Copyright 2026 ntvien), and
 * styropyr0/PrismalAGSL (MIT License, Copyright (c) 2026 Saurav Sajeev).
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
import androidx.compose.ui.graphics.BlendMode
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
import com.example.ui.glass.drawCineGlass
import com.example.ui.theme.Appearance
import com.example.ui.theme.CinematicRed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.cineGlassSurface
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Refined translucent surface.
 * Minimal: flat neutral surface with a hairline outline. Liquid Glass: transparent
 * layered glass with edge highlight and soft shadow.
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
 * The optical magnification and refraction run strictly on the sampled [backdrop] layer
 * drawn beneath the button content. Interactive press deformation swells and stretches
 * ONLY the glass capsule itself while icons and text remain razor sharp and un-zoomed.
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
    horizontalPadding: Dp = 18.dp,
    verticalPadding: Dp = 10.dp,
    blurRadius: Dp = 2.5.dp,
    magnification: Float = 0.09f,
    refractionHeight: Dp = 12.dp,
    refractionAmount: Dp = 18.dp,
    content: @Composable RowScope.() -> Unit
) {
    val baseMagnification = magnification
    val baseBlur = blurRadius
    val baseRefractionHeight = refractionHeight
    val baseRefractionAmount = refractionAmount
    val minimal = Appearance.isMinimal
    val dark = Appearance.resolvedDark
    val palette = Appearance.palette
    val tier = LocalGlassTier.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val highlight = remember(scope) {
        CineInteractiveHighlight(
            animationScope = scope,
            glowColor = Color.White
        )
    }
    val hasTint = tint.isSpecified
    val effectiveTint = if (hasTint) {
        if (enabled) tint else tint.copy(alpha = 0.42f)
    } else Color.Unspecified

    if (minimal) {
        val minimalShape = RoundedCornerShape(12.dp)
        val fill = if (hasTint) effectiveTint else palette.surface
        val borderMod = if (hasTint) Modifier else Modifier.border(1.dp, palette.outline, minimalShape)
        Row(
            modifier = modifier
                .clip(minimalShape)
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

    val neutralSurface = if (dark) {
        Color(0xFF1A1B24).copy(alpha = if (enabled) 0.28f else 0.16f)
    } else {
        Color(0xFFFFFFFF).copy(alpha = if (enabled) 0.34f else 0.20f)
    }
    val legacyFill = when {
        hasTint -> effectiveTint.copy(alpha = if (enabled) 0.88f else 0.46f)
        dark -> Color(0xFF1C1C26).copy(alpha = if (enabled) 0.72f else 0.44f)
        else -> Color(0xFFFFFFFF).copy(alpha = if (enabled) 0.80f else 0.50f)
    }
    val legacyBorder = if (hasTint) {
        Color.White.copy(alpha = if (dark) 0.32f else 0.50f)
    } else {
        if (dark) Color.White.copy(alpha = 0.24f) else palette.outline
    }

    val glassLayerTransform: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
        if (isInteractive && enabled && Appearance.animationsEnabled) {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val p = highlight.pressProgress
            val pressLiftPx = with(density) { 4.dp.toPx() }
            val scaleBase = 1f + (pressLiftPx / h) * p
            val maxOffset = size.minDimension.coerceAtLeast(1f)
            val off = highlight.offset
            translationX = maxOffset * tanh(0.05f * off.x / maxOffset)
            translationY = maxOffset * tanh(0.05f * off.y / maxOffset)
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
                if (isInteractive && enabled) highlight.pointerModifier else Modifier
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
        // Glass lens + press deformation layer (magnifies backdrop ONLY, never the icons/text).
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
                            val p = if (isInteractive && enabled && Appearance.animationsEnabled) {
                                highlight.pressProgress
                            } else 0f
                            params.blurRadiusPx = baseBlur.toPx()
                            params.refractionHeightPx = (baseRefractionHeight + 2.dp * p).toPx()
                            params.refractionAmountPx = (baseRefractionAmount + 4.dp * p).toPx()
                            params.depthEffect = true
                            params.magnification = baseMagnification + 0.04f * p
                            params.saturation = if (hasTint) 1.25f else 1.42f
                        }
                    },
                    highlight = {
                        val p = if (isInteractive && enabled && Appearance.animationsEnabled) {
                            highlight.pressProgress
                        } else 0f
                        CineGlassHighlight(
                            width = 1.dp,
                            blurRadius = 0.45.dp,
                            alpha = 0.80f + 0.20f * p,
                            color = Color.White.copy(alpha = if (dark || hasTint) 0.44f else 0.82f),
                            angleDegrees = 48f,
                            falloff = 1.4f
                        )
                    },
                    shadow = {
                        CineGlassShadow(
                            radius = if (enabled) 10.dp else 4.dp,
                            offset = DpOffset(0.dp, if (enabled) 4.dp else 2.dp),
                            color = if (hasTint) {
                                effectiveTint.copy(alpha = if (dark) 0.34f else 0.24f)
                            } else {
                                Color.Black.copy(alpha = if (dark) 0.34f else 0.14f)
                            },
                            alpha = if (enabled) 1f else 0.5f
                        )
                    },
                    layerBlock = if (isInteractive && enabled && Appearance.animationsEnabled) glassLayerTransform else null,
                    onDrawSurface = {
                        if (hasTint) {
                            drawRect(effectiveTint, blendMode = BlendMode.Hue)
                            drawRect(effectiveTint.copy(alpha = if (enabled) tintAlpha else 0.38f))
                        } else {
                            drawRect(neutralSurface)
                        }
                    },
                    fallbackSurfaceColor = legacyFill,
                    fallbackBorderColor = legacyBorder
                )
                .then(if (isInteractive && enabled) highlight.drawModifier else Modifier)
        )

        // Crisp un-zoomed icons and text sit directly above the glass lens.
        Row(
            modifier = Modifier
                .graphicsLayer {
                    if (isInteractive && enabled && Appearance.animationsEnabled) {
                        val maxOffset = size.minDimension.coerceAtLeast(1f)
                        val off = highlight.offset
                        translationX = maxOffset * tanh(0.05f * off.x / maxOffset) * 0.35f
                        translationY = maxOffset * tanh(0.05f * off.y / maxOffset) * 0.35f
                    }
                }
                .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content
        )
    }
}

/** Primary action button (Play, Resume, Details & Play, Retry, Update Now, etc.). */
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
    LiquidGlassSurfaceButton(
        onClick = onClick,
        modifier = modifier,
        backdrop = backdrop,
        shape = CircleShape,
        tint = accent,
        tintAlpha = 0.66f,
        enabled = enabled,
        horizontalPadding = 18.dp,
        verticalPadding = 11.dp,
        blurRadius = 2.dp,
        magnification = 0.09f,
        refractionHeight = 14.dp,
        refractionAmount = 20.dp
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = effectiveContent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = text,
            color = effectiveContent,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Secondary clear glass action with neutral text and an accent-tinted icon. */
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
    val accentContent = Appearance.accentContent
    LiquidGlassSurfaceButton(
        onClick = onClick,
        modifier = modifier,
        backdrop = backdrop,
        shape = CircleShape,
        tint = Color.Unspecified,
        enabled = enabled,
        horizontalPadding = 14.dp,
        verticalPadding = 10.dp,
        blurRadius = 3.dp,
        magnification = 0.08f,
        refractionHeight = 12.dp,
        refractionAmount = 16.dp
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (enabled) accentContent else palette.textSecondary.copy(alpha = 0.5f),
                modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = if (enabled) palette.textPrimary else palette.textSecondary.copy(alpha = 0.55f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Selectable chip. Only the selected state uses the accent colour and shader lens. */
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
    val minimal = Appearance.isMinimal
    val dark = Appearance.resolvedDark
    val tier = LocalGlassTier.current
    val shape = CircleShape

    if (minimal) {
        Box(
            modifier = modifier
                .clip(shape)
                .background(if (selected) Appearance.accentContainer else palette.surfaceElevated)
                .border(
                    width = 1.dp,
                    color = if (selected) accentContent.copy(alpha = 0.55f) else palette.outline,
                    shape = shape
                )
                .selectable(
                    selected = selected,
                    role = Role.Tab,
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onClick
                )
                .padding(horizontal = 15.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected) accentContent else TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
        return
    }

    val surfaceModifier = if (selected) {
        Modifier.drawCineGlass(
            backdrop = backdrop,
            shape = { shape },
            tier = tier,
            effects = { d ->
                with(d) {
                    blurRadiusPx = 2.5.dp.toPx()
                    refractionHeightPx = 10.dp.toPx()
                    refractionAmountPx = 12.dp.toPx()
                    depthEffect = true
                    magnification = 0.06f
                    saturation = 1.35f
                }
            },
            highlight = {
                CineGlassHighlight(
                    width = 0.9.dp,
                    blurRadius = 0.4.dp,
                    color = Color.White.copy(alpha = if (dark) 0.40f else 0.78f),
                    angleDegrees = 50f,
                    falloff = 1.4f
                )
            },
            shadow = {
                CineGlassShadow(
                    radius = 6.dp,
                    offset = DpOffset(0.dp, 2.dp),
                    color = accent.copy(alpha = if (dark) 0.28f else 0.16f)
                )
            },
            onDrawSurface = {
                drawRect(Appearance.accentContainer)
            },
            fallbackSurfaceColor = Appearance.accentContainer,
            fallbackBorderColor = accentContent.copy(alpha = 0.52f)
        )
    } else {
        Modifier.liquidGlass(radius = 50.dp, alpha = 0.42f)
    }

    Box(
        modifier = modifier
            .then(surfaceModifier)
            .selectable(
                selected = selected,
                role = Role.Tab,
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick
            )
            .padding(horizontal = 15.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) accentContent else TextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

/** Circular native glass icon button (Watchlist, Back, Search, etc.). */
@Composable
fun LiquidGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = TextPrimary,
    size: Dp = 40.dp,
    backdrop: CineBackdrop = LocalGlassBackdrop.current
) {
    val palette = Appearance.palette
    val dark = Appearance.resolvedDark
    val tier = LocalGlassTier.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val highlight = remember(scope) {
        CineInteractiveHighlight(animationScope = scope, glowColor = Color.White)
    }

    if (Appearance.isMinimal) {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(palette.surface)
                .border(1.dp, palette.outline, CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(size * 0.48f))
        }
        return
    }

    val neutralSurface = if (dark) Color(0xFF1A1B24).copy(alpha = 0.28f) else Color.White.copy(alpha = 0.34f)
    val glassTransform: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
        if (Appearance.animationsEnabled) {
            val h = this.size.height.coerceAtLeast(1f)
            val p = highlight.pressProgress
            val lift = with(density) { 4.dp.toPx() } / h
            val s = 1f + lift * p
            scaleX = s
            scaleY = s
            val maxOffset = this.size.minDimension.coerceAtLeast(1f)
            val off = highlight.offset
            translationX = maxOffset * tanh(0.05f * off.x / maxOffset)
            translationY = maxOffset * tanh(0.05f * off.y / maxOffset)
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .then(highlight.pointerModifier)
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
                            val p = if (Appearance.animationsEnabled) highlight.pressProgress else 0f
                            blurRadiusPx = 2.5.dp.toPx()
                            refractionHeightPx = (10.dp + 2.dp * p).toPx()
                            refractionAmountPx = (14.dp + 4.dp * p).toPx()
                            depthEffect = true
                            magnification = 0.08f + 0.04f * p
                            saturation = 1.40f
                        }
                    },
                    highlight = {
                        CineGlassHighlight(
                            width = 1.dp,
                            blurRadius = 0.45.dp,
                            color = Color.White.copy(alpha = if (dark) 0.44f else 0.84f),
                            angleDegrees = 48f,
                            falloff = 1.35f
                        )
                    },
                    shadow = {
                        CineGlassShadow(
                            radius = 8.dp,
                            offset = DpOffset(0.dp, 3.dp),
                            color = Color.Black.copy(alpha = if (dark) 0.34f else 0.14f)
                        )
                    },
                    layerBlock = if (Appearance.animationsEnabled) glassTransform else null,
                    onDrawSurface = { drawRect(neutralSurface) },
                    fallbackSurfaceColor = if (dark) Color(0xFF1E1E28).copy(alpha = 0.72f) else Color.White.copy(alpha = 0.82f),
                    fallbackBorderColor = if (dark) Color.White.copy(alpha = 0.24f) else palette.outline
                )
                .then(highlight.drawModifier)
        )
        // Icon stays sharp and un-zoomed.
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size * 0.48f)
        )
    }
}

@Composable
fun LiquidDots(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    dotSize: Dp = 7.dp
) {
    val transition = rememberInfiniteTransition(label = "liquid-dots")
    val dotColor = if (color == Color.Unspecified) Appearance.accentContent else color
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
            val alpha = if (Appearance.animationsEnabled) animated else 0.75f
            Box(
                Modifier
                    .size(dotSize)
                    .background(dotColor.copy(alpha = alpha), CircleShape)
            )
        }
    }
}

@Composable
fun CineVaultWordmark(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 26.sp
) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = TextPrimary)) { append("Cine") }
            withStyle(SpanStyle(color = Appearance.accentContent)) { append("Vault") }
        },
        modifier = modifier,
        fontSize = fontSize,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.6).sp
    )
}
