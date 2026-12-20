/*
 * Bottom navigation capsule and physics adapted from:
 * - Kyant0/AndroidLiquidGlass catalog LiquidBottomTabs.kt & DampedDragAnimation.kt
 *   (Apache License 2.0, Copyright 2025 Kyant)
 * - ntvien/liquid-glass LiquidTabBar.kt (Apache License 2.0, Copyright 2026 ntvien)
 * - styropyr0/PrismalAGSL droplet_magnify.agsl (MIT License, Copyright (c) 2026 Saurav Sajeev)
 */

package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.glass.CineBackdrop
import com.example.ui.glass.CineDropletSpring
import com.example.ui.glass.CineGlassHighlight
import com.example.ui.glass.CineGlassInnerShadow
import com.example.ui.glass.CineGlassShadow
import com.example.ui.glass.CineInteractiveHighlight
import com.example.ui.glass.GlassTier
import com.example.ui.glass.LocalGlassBackdrop
import com.example.ui.glass.LocalGlassTier
import com.example.ui.glass.drawCineGlass
import com.example.ui.theme.Appearance
import com.example.ui.theme.CineHaptics
import com.example.ui.theme.systemAnimationsEnabled
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sqrt

data class LiquidNavItem(
    val id: String,
    val label: String,
    val icon: ImageVector
)

/**
 * Floating native shader-based liquid glass capsule navigation bar.
 *
 * - Liquid Glass mode: restores the full floating glass capsule over the live scrolling content
 *   (no rectangular bar background behind it). Uses genuine AGSL backdrop blur, optical dome
 *   magnification of the content behind the glass (icons/labels stay sharp and un-zoomed),
 *   curved SDF edge refraction, curved specular rim highlights, interactive press glow,
 *   velocity-driven stretching/compression, gentle capsule follow while dragging, and subtle
 *   system-respecting haptics.
 * - Minimal mode: keeps the flat neutral aesthetic with hairline border, unchanged spring
 *   physics, drag-to-select and subtle haptic feedback.
 */
@Composable
fun LiquidGlassNavigation(
    items: List<LiquidNavItem>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: CineBackdrop = LocalGlassBackdrop.current,
    hapticsEnabled: Boolean = Appearance.hapticsEnabled
) {
    if (items.isEmpty()) return
    val safeSelected = selectedIndex.coerceIn(0, items.lastIndex)
    val minimal = Appearance.isMinimal
    val context = LocalContext.current
    val systemAnimate = remember(context) { systemAnimationsEnabled(context) }
    val animate = Appearance.animationsEnabled && systemAnimate

    if (minimal) {
        MinimalBottomNavigation(
            items = items,
            safeSelected = safeSelected,
            onSelected = onSelected,
            animate = animate,
            hapticsEnabled = hapticsEnabled,
            modifier = modifier
        )
        return
    }

    val dark = Appearance.resolvedDark
    val amoled = Appearance.isAmoled
    val palette = Appearance.palette
    val accent = Appearance.accent
    val tier = LocalGlassTier.current
    val view = LocalView.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val latestSelected = rememberUpdatedState(safeSelected)
    val latestOnSelected = rememberUpdatedState(onSelected)
    val latestHaptics = rememberUpdatedState(hapticsEnabled)

    // Neutral translucent glass surface tint respecting Light, Dark & AMOLED themes.
    val capsuleTint = when {
        amoled -> Color(0xFF0A0A10).copy(alpha = 0.36f)
        dark -> Color(0xFF13131A).copy(alpha = 0.30f)
        else -> Color(0xFFFAFAFC).copy(alpha = 0.36f)
    }
    val legacyCapsuleFill = when {
        amoled -> Color(0xFF0D0D12).copy(alpha = 0.88f)
        dark -> Color(0xFF1A1A22).copy(alpha = 0.82f)
        else -> Color(0xFFFFFFFF).copy(alpha = 0.86f)
    }

    val droplet = remember(scope, items.size) {
        CineDropletSpring(
            animationScope = scope,
            initialValue = safeSelected.toFloat(),
            valueRange = 0f..(items.size - 1).coerceAtLeast(0).toFloat(),
            pressedScale = 1.18f
        )
    }
    val panelOffsetAnim = remember { Animatable(0f) }

    var dragging by remember { mutableStateOf(false) }
    var dragLastTab by remember { mutableIntStateOf(safeSelected) }
    var dragCurrentIndex by remember { mutableFloatStateOf(safeSelected.toFloat()) }

    LaunchedEffect(safeSelected, animate, items.size) {
        if (!dragging) {
            droplet.animateTo(safeSelected.toFloat(), animate)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val outerWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val innerPadPx = with(density) { 4.dp.toPx() }
        val innerWidthPx = (outerWidthPx - innerPadPx * 2f).coerceAtLeast(1f)
        val tabWidthPx = innerWidthPx / items.size
        val lastIndex = (items.size - 1).toFloat()

        val panelOffsetPx by remember(density, outerWidthPx) {
            derivedStateOf {
                val fraction = (panelOffsetAnim.value / outerWidthPx).coerceIn(-1f, 1f)
                with(density) {
                    4.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val interactiveHighlight = remember(scope, dark) {
            CineInteractiveHighlight(
                animationScope = scope,
                glowColor = if (dark) Color.White else Color.White,
                position = { size, _ ->
                    val slotX = if (isLtr) {
                        (droplet.value + 0.5f) * tabWidthPx + innerPadPx
                    } else {
                        size.width - (droplet.value + 0.5f) * tabWidthPx - innerPadPx
                    }
                    Offset(slotX, size.height / 2f)
                }
            )
        }

        // Full floating glass capsule (no rectangular background behind it).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .graphicsLayer {
                    translationX = if (animate) panelOffsetPx else 0f
                    val p = if (animate) droplet.pressProgress else 0f
                    val expand = 1f + (with(density) { 10.dp.toPx() } / outerWidthPx) * p
                    scaleX = expand
                    scaleY = 1f + 0.03f * p
                }
                .drawCineGlass(
                    backdrop = backdrop,
                    shape = { CircleShape },
                    tier = tier,
                    effects = { d ->
                        with(d) {
                            blurRadiusPx = 7.dp.toPx()
                            refractionHeightPx = 22.dp.toPx()
                            refractionAmountPx = 24.dp.toPx()
                            depthEffect = true
                            magnification = 0.08f
                            saturation = if (dark) 1.42f else 1.28f
                        }
                    },
                    highlight = {
                        CineGlassHighlight(
                            width = 1.1.dp,
                            blurRadius = 0.5.dp,
                            alpha = if (dark) 0.85f else 0.95f,
                            color = Color.White.copy(alpha = if (dark) 0.42f else 0.82f),
                            angleDegrees = 52f,
                            falloff = 1.5f
                        )
                    },
                    shadow = {
                        CineGlassShadow(
                            radius = 18.dp,
                            offset = DpOffset(0.dp, 8.dp),
                            color = Color.Black.copy(alpha = if (dark) 0.42f else 0.18f),
                            alpha = 1f
                        )
                    },
                    onDrawSurface = {
                        drawRect(capsuleTint)
                    },
                    fallbackSurfaceColor = legacyCapsuleFill,
                    fallbackBorderColor = if (dark) Color.White.copy(alpha = 0.22f) else palette.outline
                )
                .then(interactiveHighlight.drawModifier)
                .then(interactiveHighlight.pointerModifier)
                .pointerInput(items.size, tabWidthPx, animate, isLtr) {
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            dragging = true
                            val rawPos = if (isLtr) {
                                (startOffset.x - innerPadPx) / tabWidthPx - 0.5f
                            } else {
                                (size.width - startOffset.x - innerPadPx) / tabWidthPx - 0.5f
                            }
                            val startValue = if (abs(rawPos - droplet.value) <= 1.1f) {
                                droplet.value
                            } else {
                                rawPos.coerceIn(0f, lastIndex)
                            }
                            dragCurrentIndex = startValue
                            dragLastTab = startValue.roundToInt().coerceIn(0, items.lastIndex)
                            if (animate) droplet.press()
                            if (startValue != droplet.value) droplet.snapTo(startValue)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val delta = (dragAmount / tabWidthPx) * if (isLtr) 1f else -1f
                            val next = (dragCurrentIndex + delta).coerceIn(0f, lastIndex)
                            dragCurrentIndex = next
                            if (animate) {
                                droplet.updateValue(next)
                                scope.launch {
                                    panelOffsetAnim.snapTo(panelOffsetAnim.value + dragAmount)
                                }
                            } else {
                                droplet.snapTo(next)
                            }
                            val nearest = next.roundToInt().coerceIn(0, items.lastIndex)
                            if (nearest != dragLastTab) {
                                dragLastTab = nearest
                                if (latestHaptics.value) CineHaptics.tick(view)
                            }
                        },
                        onDragEnd = {
                            val target = dragCurrentIndex.roundToInt().coerceIn(0, items.lastIndex)
                            dragging = false
                            droplet.animateTo(target.toFloat(), animate)
                            scope.launch {
                                panelOffsetAnim.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.8f, stiffness = 320f)
                                )
                            }
                            if (target != latestSelected.value) {
                                latestOnSelected.value(target)
                            }
                        },
                        onDragCancel = {
                            val target = latestSelected.value
                            dragging = false
                            droplet.animateTo(target.toFloat(), animate)
                            scope.launch {
                                panelOffsetAnim.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.8f, stiffness = 320f)
                                )
                            }
                        }
                    )
                }
        ) {
            // Sliding optical droplet indicator pill (sits beneath the crisp icons/labels).
            val pillTint = accent.copy(alpha = if (dark) 0.24f else 0.17f)
            val restNeutralTint = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
            val dropletBase = lerp(restNeutralTint, pillTint, 0.82f)
            val legacyPillFill = if (dark) {
                accent.copy(alpha = 0.30f)
            } else {
                accent.copy(alpha = 0.20f)
            }

            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .fillMaxHeight()
                    .width(with(density) { tabWidthPx.toDp() })
                    .graphicsLayer {
                        val pos = droplet.value
                        translationX = if (isLtr) pos * tabWidthPx else (lastIndex - pos) * tabWidthPx
                        if (animate) {
                            val v = (droplet.velocity / 3.5f).coerceIn(-0.22f, 0.22f)
                            val stretch = abs(v)
                            scaleX = (droplet.scaleX + stretch * 0.55f).coerceIn(0.92f, 1.38f)
                            scaleY = (droplet.scaleY - stretch * 0.32f).coerceIn(0.84f, 1.24f)
                        }
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                    }
                    .drawCineGlass(
                        backdrop = backdrop,
                        shape = { CircleShape },
                        tier = tier,
                        effects = { d ->
                            with(d) {
                                val p = if (animate) droplet.pressProgress else 0f
                                blurRadiusPx = (2.dp + 1.dp * p).toPx()
                                refractionHeightPx = (10.dp + 8.dp * p).toPx()
                                refractionAmountPx = (11.dp + 10.dp * p).toPx()
                                depthEffect = true
                                magnification = 0.05f + 0.09f * p
                                chromaticAberration = p > 0.06f && tier == GlassTier.FULL
                                saturation = 1.48f
                            }
                        },
                        highlight = {
                            val p = if (animate) droplet.pressProgress else 0f
                            CineGlassHighlight(
                                width = 1.dp,
                                blurRadius = 0.4.dp,
                                alpha = 0.65f + 0.35f * p,
                                color = Color.White.copy(alpha = if (dark) 0.50f else 0.90f),
                                angleDegrees = 55f,
                                falloff = 1.25f
                            )
                        },
                        shadow = {
                            val p = if (animate) droplet.pressProgress else 0f
                            CineGlassShadow(
                                radius = 8.dp + 6.dp * p,
                                offset = DpOffset(0.dp, 2.dp + 2.dp * p),
                                color = Color.Black.copy(alpha = if (dark) 0.26f else 0.12f),
                                alpha = 0.35f + 0.65f * p
                            )
                        },
                        innerShadow = {
                            val p = if (animate) droplet.pressProgress else 0f
                            CineGlassInnerShadow(
                                radius = 6.dp,
                                offset = DpOffset(0.dp, 1.5.dp),
                                color = Color.Black.copy(alpha = if (dark) 0.22f else 0.08f),
                                alpha = p
                            )
                        },
                        onDrawSurface = {
                            val p = if (animate) droplet.pressProgress else 0f
                            // More translucent while pressed/dragged so the live lens magnifies clearly.
                            drawRect(dropletBase.copy(alpha = dropletBase.alpha * (1f - 0.52f * p)))
                        },
                        fallbackSurfaceColor = legacyPillFill,
                        fallbackBorderColor = accent.copy(alpha = if (dark) 0.48f else 0.38f)
                    )
                    .testTag("nav_indicator")
            )

            // Crisp, un-zoomed tab icons and labels over the glass droplet.
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp)
                    .selectableGroup(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, item ->
                    val selected = index == safeSelected
                    val activeFraction by remember(index) {
                        derivedStateOf {
                            (1f - abs(droplet.value - index.toFloat())).coerceIn(0f, 1f)
                        }
                    }
                    val interactionSource = remember(item.id) { MutableInteractionSource() }
                    val itemTint = lerp(palette.textSecondary, palette.textPrimary, activeFraction)
                    val iconColor = lerp(palette.textSecondary, Appearance.accentContent, activeFraction * 0.45f)
                        .let { lerp(it, palette.textPrimary, activeFraction * 0.55f) }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .testTag("nav_${item.id}")
                            .selectable(
                                selected = selected,
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Tab,
                                onClick = {
                                    if (index != safeSelected) {
                                        if (hapticsEnabled) CineHaptics.tick(view)
                                        onSelected(index)
                                    }
                                }
                            ),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = iconColor,
                            modifier = Modifier.size(21.dp)
                        )
                        Text(
                            text = item.label,
                            color = itemTint,
                            fontSize = 10.sp,
                            fontWeight = if (activeFraction > 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Classic flat rectangular bottom navigation bar for Minimal UI.
 *
 * Docked edge-to-edge with a hairline top divider, solid neutral surface fill,
 * zero liquid/glass/stretch effects, and minimal color-only feedback.
 */
@Composable
private fun MinimalBottomNavigation(
    items: List<LiquidNavItem>,
    safeSelected: Int,
    onSelected: (Int) -> Unit,
    animate: Boolean,
    hapticsEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = Appearance.palette
    val accentContent = Appearance.accentContent
    val view = LocalView.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.surface)
            .navigationBarsPadding()
    ) {
        // Hairline top border separating the rectangular bar from screen content.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.outline)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == safeSelected
                val interactionSource = remember(item.id) { MutableInteractionSource() }
                val itemTint = if (selected) accentContent else palette.textSecondary
                val labelColor = if (selected) palette.textPrimary else palette.textSecondary

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("nav_${item.id}")
                        .selectable(
                            selected = selected,
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = {
                                if (index != safeSelected) {
                                    if (hapticsEnabled) CineHaptics.tick(view)
                                    onSelected(index)
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .width(28.dp)
                                .height(2.5.dp)
                                .background(accentContent)
                                .testTag("nav_indicator")
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = itemTint,
                            modifier = Modifier.size(21.dp)
                        )
                        Text(
                            text = item.label,
                            color = labelColor,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** Backwards-compatible name used by existing screens. */
@Composable
fun LiquidNavigationBar(
    items: List<LiquidNavItem>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: CineBackdrop = LocalGlassBackdrop.current
) {
    LiquidGlassNavigation(
        items = items,
        selectedIndex = selectedIndex,
        onSelected = onSelected,
        modifier = modifier,
        backdrop = backdrop
    )
}
