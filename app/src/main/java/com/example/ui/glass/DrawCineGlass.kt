/*
 * Adapted from:
 * - Kyant0/AndroidLiquidGlass "backdrop" 2.0.1 (Apache License 2.0, Copyright 2025 Kyant)
 * - ntvien/liquid-glass (Apache License 2.0, Copyright 2026 ntvien)
 *   (RecordKey layer caching so alpha-only press changes skip re-recording)
 * - styropyr0/PrismalAGSL (MIT License, Copyright (c) 2026 Saurav Sajeev)
 *   (optical dome magnification uniform)
 *
 * Modified for CineVault: unified native shader glass modifier with API 33+ AGSL
 * magnification/refraction/dispersion, API 31-32 RenderEffect blur, API 24-30
 * lightweight frosted fallback, and Compose 1.7 compatibility.
 */

package com.example.ui.glass

import android.graphics.BlurMaskFilter
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import kotlin.math.PI
import kotlin.math.ceil

@Immutable
data class CineGlassHighlight(
    val width: Dp = 1.dp,
    val blurRadius: Dp = 0.5.dp,
    val alpha: Float = 1f,
    val color: Color = Color.White.copy(alpha = 0.55f),
    val angleDegrees: Float = 45f,
    val falloff: Float = 1.4f,
    val blendMode: BlendMode = BlendMode.Plus
)

@Immutable
data class CineGlassShadow(
    val radius: Dp = 16.dp,
    val offset: DpOffset = DpOffset(0.dp, 6.dp),
    val color: Color = Color.Black.copy(alpha = 0.22f),
    val alpha: Float = 1f
)

@Immutable
data class CineGlassInnerShadow(
    val radius: Dp = 8.dp,
    val offset: DpOffset = DpOffset(0.dp, 2.dp),
    val color: Color = Color.Black.copy(alpha = 0.16f),
    val alpha: Float = 1f
)

class CineGlassEffectParams {
    var blurRadiusPx: Float = 0f
    var refractionHeightPx: Float = 0f
    var refractionAmountPx: Float = 0f
    var depthEffect: Boolean = false
    var magnification: Float = 0f
    var chromaticAberration: Boolean = false
    var saturation: Float = 1.15f
}

/**
 * Draws a genuine native shader-based liquid glass surface behind composable content.
 *
 * - API 33+: Blur + AGSL convex dome magnification (magnifies backdrop only, never icons/text)
 *   + rounded-rect SDF curved edge refraction + optional chromatic dispersion + vibrancy
 *   + AGSL curved edge specular highlight + soft drop shadow + optional inner shadow.
 * - API 31-32: Native RenderEffect backdrop blur + curved edge rim highlight + soft shadow.
 * - API 24-30 / low-RAM: Translucent frosted fill + crisp edge highlight + soft shadow.
 *
 * Note: Callers pass [glassTransform] to deform only the glass background surface if desired,
 * keeping child icons/text un-zoomed and razor sharp.
 */
fun Modifier.drawCineGlass(
    backdrop: CineBackdrop,
    shape: () -> Shape,
    tier: GlassTier,
    effects: CineGlassEffectParams.(Density) -> Unit,
    highlight: (() -> CineGlassHighlight?)? = { CineGlassHighlight() },
    shadow: (() -> CineGlassShadow?)? = { CineGlassShadow() },
    innerShadow: (() -> CineGlassInnerShadow?)? = null,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    exportedBackdrop: CineLayerBackdrop? = null,
    onDrawSurface: (DrawScope.() -> Unit)? = null,
    fallbackSurfaceColor: Color = Color.Transparent,
    fallbackBorderColor: Color = Color.White.copy(alpha = 0.24f)
): Modifier {
    return this
        .then(
            if (shadow != null) {
                CineShadowElement(shape, shadow)
            } else {
                Modifier
            }
        )
        .then(
            if (innerShadow != null) {
                CineInnerShadowElement(shape, innerShadow)
            } else {
                Modifier
            }
        )
        .then(
            if (highlight != null) {
                CineHighlightElement(shape, highlight)
            } else {
                Modifier
            }
        )
        .then(
            CineBackdropDrawElement(
                backdrop = backdrop,
                shapeProvider = shape,
                tier = tier,
                effects = effects,
                layerBlock = layerBlock,
                exportedBackdrop = exportedBackdrop,
                onDrawSurface = onDrawSurface,
                fallbackSurfaceColor = fallbackSurfaceColor,
                fallbackBorderColor = fallbackBorderColor
            )
        )
}

private class CineBackdropDrawElement(
    val backdrop: CineBackdrop,
    val shapeProvider: () -> Shape,
    val tier: GlassTier,
    val effects: CineGlassEffectParams.(Density) -> Unit,
    val layerBlock: (GraphicsLayerScope.() -> Unit)?,
    val exportedBackdrop: CineLayerBackdrop?,
    val onDrawSurface: (DrawScope.() -> Unit)?,
    val fallbackSurfaceColor: Color,
    val fallbackBorderColor: Color
) : ModifierNodeElement<CineBackdropDrawNode>() {
    override fun create(): CineBackdropDrawNode = CineBackdropDrawNode(
        backdrop = backdrop,
        shapeProvider = shapeProvider,
        tier = tier,
        effects = effects,
        layerBlock = layerBlock,
        exportedBackdrop = exportedBackdrop,
        onDrawSurface = onDrawSurface,
        fallbackSurfaceColor = fallbackSurfaceColor,
        fallbackBorderColor = fallbackBorderColor
    )

    override fun update(node: CineBackdropDrawNode) {
        node.backdrop = backdrop
        node.shapeProvider = shapeProvider
        node.tier = tier
        node.effects = effects
        node.layerBlock = layerBlock
        if (node.exportedBackdrop !== exportedBackdrop) {
            node.exportedBackdrop?.layerCoordinates = null
            node.exportedBackdrop = exportedBackdrop
        }
        node.onDrawSurface = onDrawSurface
        node.fallbackSurfaceColor = fallbackSurfaceColor
        node.fallbackBorderColor = fallbackBorderColor
        node.invalidateEffectState()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "drawCineGlass"
        properties["tier"] = tier
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CineBackdropDrawElement) return false
        return backdrop == other.backdrop &&
            shapeProvider == other.shapeProvider &&
            tier == other.tier &&
            effects == other.effects &&
            layerBlock == other.layerBlock &&
            exportedBackdrop == other.exportedBackdrop &&
            onDrawSurface == other.onDrawSurface &&
            fallbackSurfaceColor == other.fallbackSurfaceColor &&
            fallbackBorderColor == other.fallbackBorderColor
    }

    override fun hashCode(): Int {
        var result = backdrop.hashCode()
        result = 31 * result + shapeProvider.hashCode()
        result = 31 * result + tier.hashCode()
        result = 31 * result + effects.hashCode()
        result = 31 * result + (layerBlock?.hashCode() ?: 0)
        result = 31 * result + (exportedBackdrop?.hashCode() ?: 0)
        result = 31 * result + (onDrawSurface?.hashCode() ?: 0)
        result = 31 * result + fallbackSurfaceColor.hashCode()
        result = 31 * result + fallbackBorderColor.hashCode()
        return result
    }
}

private class CineBackdropDrawNode(
    var backdrop: CineBackdrop,
    var shapeProvider: () -> Shape,
    var tier: GlassTier,
    var effects: CineGlassEffectParams.(Density) -> Unit,
    var layerBlock: (GraphicsLayerScope.() -> Unit)?,
    var exportedBackdrop: CineLayerBackdrop?,
    var onDrawSurface: (DrawScope.() -> Unit)?,
    var fallbackSurfaceColor: Color,
    var fallbackBorderColor: Color
) : LayoutModifierNode, DrawModifierNode, GlobalPositionAwareModifierNode, ObserverModifierNode, Modifier.Node() {

    private var graphicsLayer: GraphicsLayer? = null
    private var layoutCoordinates: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())
    private var padding by mutableFloatStateOf(0f)
    private var lastSize: Size = Size.Unspecified
    private var lastDirection: LayoutDirection? = null
    private var lastDensity: Float = -1f
    private var shaderCache: Any? = null
    private val params = CineGlassEffectParams()
    private val clipPath = Path()
    private val fallbackPaint = Paint()

    private val layoutLayerBlock: GraphicsLayerScope.() -> Unit = {
        clip = true
        shape = shapeProvider()
        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
    }

    private val recordBackdropBlock: DrawScope.() -> Unit = {
        val canvas = drawContext.canvas
        val pad = padding
        if (pad != 0f) canvas.translate(pad, pad)
        val density = requireDensity()
        with(backdrop) {
            drawBackdrop(
                density = density,
                coordinates = layoutCoordinates,
                layerBlock = layerBlock
            )
        }
        if (pad != 0f) canvas.translate(-pad, -pad)
    }

    private val drawBackdropLayer: DrawScope.() -> Unit = {
        val layer = graphicsLayer
        val hasBackdrop = backdrop !== CineEmptyBackdrop && tier != GlassTier.LEGACY && isRenderEffectSupported()
        if (hasBackdrop && layer != null) {
            val pad = padding.toInt().coerceAtLeast(0)
            val w = (size.width.toInt() + pad * 2).coerceAtLeast(1)
            val h = (size.height.toInt() + pad * 2).coerceAtLeast(1)
            val density = requireDensity()
            layer.record(size = IntSize(w, h)) {
                val prevDensity = drawContext.density
                drawContext.density = density
                try {
                    recordBackdropBlock()
                } finally {
                    drawContext.density = prevDensity
                }
            }
            layer.topLeft = if (pad != 0) IntOffset(-pad, -pad) else IntOffset.Zero
            drawLayer(layer)
        } else {
            val outline = shapeProvider().createOutline(size, layoutDirection, this)
            if (fallbackSurfaceColor.alpha > 0f) {
                fallbackPaint.color = fallbackSurfaceColor
                fallbackPaint.style = PaintingStyle.Fill
                drawContext.canvas.drawOutline(outline, fallbackPaint)
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(IntOffset.Zero, layerBlock = layoutLayerBlock)
        }
    }

    override fun ContentDrawScope.draw() {
        val currentDensity = density
        if (size != lastSize || layoutDirection != lastDirection || currentDensity != lastDensity) {
            lastSize = size
            lastDirection = layoutDirection
            lastDensity = currentDensity
            val s = size
            val d = layoutDirection
            val dens: Density = this
            observeReads {
                updateEffects(s, d, dens)
            }
        }

        drawBackdropLayer()
        onDrawSurface?.invoke(this)
        if (tier == GlassTier.LEGACY && fallbackBorderColor.alpha > 0f) {
            val outline = shapeProvider().createOutline(size, layoutDirection, this)
            fallbackPaint.color = fallbackBorderColor
            fallbackPaint.style = PaintingStyle.Stroke
            fallbackPaint.strokeWidth = 1.dp.toPx()
            drawContext.canvas.drawOutline(outline, fallbackPaint)
        }
        drawContent()

        exportedBackdrop?.graphicsLayer?.let { exported ->
            val intSize = size.toIntSize()
            if (intSize.width > 0 && intSize.height > 0) {
                val densityObj = requireDensity()
                exported.record(size = intSize) {
                    val prevDensity = drawContext.density
                    drawContext.density = densityObj
                    try {
                        drawBackdropLayer()
                        onDrawSurface?.invoke(this)
                    } finally {
                        drawContext.density = prevDensity
                    }
                }
            }
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            layoutCoordinates = if (backdrop.isCoordinatesDependent) coordinates else null
            exportedBackdrop?.layerCoordinates = coordinates
        }
    }

    override fun onObservedReadsChanged() {
        invalidateEffectState()
    }

    fun invalidateEffectState() {
        observeReads {
            val s = lastSize
            val d = lastDirection
            if (s != Size.Unspecified && s.width > 0f && s.height > 0f && d != null && isAttached) {
                updateEffects(s, d, requireDensity())
            }
        }
        invalidateDraw()
    }

    private fun updateEffects(size: Size, direction: LayoutDirection, density: Density) {
        if (tier == GlassTier.LEGACY || !isRenderEffectSupported()) {
            padding = 0f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                graphicsLayer?.renderEffect = null
            }
            return
        }
        params.blurRadiusPx = 0f
        params.refractionHeightPx = 0f
        params.refractionAmountPx = 0f
        params.depthEffect = false
        params.magnification = 0f
        params.chromaticAberration = false
        params.saturation = 1.15f
        params.effects(density)

        var nextPadding = 0f
        if (params.blurRadiusPx > 0.5f) {
            nextPadding = params.blurRadiusPx
        }
        if (tier == GlassTier.FULL && isRuntimeShaderSupported() &&
            (params.refractionHeightPx > 0f && params.refractionAmountPx > 0f || params.magnification > 0f)
        ) {
            // Keep modest padding around the glass when blur feeds the refraction shader.
            if (nextPadding > 0f && params.refractionHeightPx > 0f) {
                nextPadding = (nextPadding - params.refractionHeightPx).coerceAtLeast(0f)
            }
        }
        padding = nextPadding

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            var nativeEffect: AndroidRenderEffect? = null
            if (params.blurRadiusPx > 0.5f) {
                nativeEffect = AndroidRenderEffect.createBlurEffect(
                    params.blurRadiusPx,
                    params.blurRadiusPx,
                    Shader.TileMode.CLAMP
                )
            }
            if (tier == GlassTier.FULL && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val wantsRefraction = params.refractionHeightPx > 0f && params.refractionAmountPx > 0f
                val wantsMag = params.magnification > 0.001f
                if (wantsRefraction || wantsMag) {
                    val radii = extractCornerRadii(shapeProvider(), size, direction, density)
                    val cache = (shaderCache as? CineShaderCache)
                        ?: CineShaderCache().also { shaderCache = it }
                    val shader = if (params.chromaticAberration && wantsRefraction) {
                        cache.obtain("dispersion", ROUNDED_RECT_DISPERSION_SHADER)
                    } else {
                        cache.obtain("refraction", ROUNDED_RECT_REFRACTION_SHADER)
                    }
                    shader.setFloatUniform("size", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                    shader.setFloatUniform("offset", -nextPadding, -nextPadding)
                    shader.setFloatUniform("cornerRadii", radii)
                    shader.setFloatUniform("refractionHeight", if (wantsRefraction) params.refractionHeightPx else 0f)
                    shader.setFloatUniform("refractionAmount", if (wantsRefraction) -params.refractionAmountPx else 0f)
                    shader.setFloatUniform("depthEffect", if (params.depthEffect) 1f else 0f)
                    shader.setFloatUniform("magnification", params.magnification.coerceIn(0f, 0.35f))
                    shader.setFloatUniform("saturation", params.saturation.coerceIn(0.5f, 2.2f))
                    if (params.chromaticAberration && wantsRefraction) {
                        shader.setFloatUniform("chromaticAberration", 1f)
                    }
                    val shaderEffect = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
                    nativeEffect = if (nativeEffect != null) {
                        AndroidRenderEffect.createChainEffect(shaderEffect, nativeEffect)
                    } else {
                        shaderEffect
                    }
                }
            }
            graphicsLayer?.renderEffect = nativeEffect?.asComposeRenderEffect()
        }
    }

    override fun onAttach() {
        graphicsLayer = requireGraphicsContext().createGraphicsLayer()
        invalidateEffectState()
    }

    override fun onDetach() {
        val ctx = requireGraphicsContext()
        graphicsLayer?.let { ctx.releaseGraphicsLayer(it) }
        graphicsLayer = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            (shaderCache as? CineShaderCache)?.clear()
        }
        shaderCache = null
        layoutCoordinates = null
        exportedBackdrop?.layerCoordinates = null
        clipPath.reset()
        lastSize = Size.Unspecified
    }
}

private fun extractCornerRadii(
    shape: Shape,
    size: Size,
    direction: LayoutDirection,
    density: Density
): FloatArray {
    val maxRadius = (size.minDimension / 2f).coerceAtLeast(0f)
    return when (shape) {
        is AbsoluteRoundedCornerShape -> floatArrayOf(
            shape.topStart.toPx(size, density).coerceIn(0f, maxRadius),
            shape.topEnd.toPx(size, density).coerceIn(0f, maxRadius),
            shape.bottomEnd.toPx(size, density).coerceIn(0f, maxRadius),
            shape.bottomStart.toPx(size, density).coerceIn(0f, maxRadius)
        )
        is CornerBasedShape -> {
            val isLtr = direction == LayoutDirection.Ltr
            val tl = (if (isLtr) shape.topStart else shape.topEnd).toPx(size, density)
            val tr = (if (isLtr) shape.topEnd else shape.topStart).toPx(size, density)
            val br = (if (isLtr) shape.bottomEnd else shape.bottomStart).toPx(size, density)
            val bl = (if (isLtr) shape.bottomStart else shape.bottomEnd).toPx(size, density)
            floatArrayOf(
                tl.coerceIn(0f, maxRadius),
                tr.coerceIn(0f, maxRadius),
                br.coerceIn(0f, maxRadius),
                bl.coerceIn(0f, maxRadius)
            )
        }
        else -> floatArrayOf(maxRadius, maxRadius, maxRadius, maxRadius)
    }
}

// ---------------------------------------------------------------------------
// Curved edge specular highlight (RecordKey cached, AGSL on API 33+)
// ---------------------------------------------------------------------------

private class CineHighlightElement(
    val shapeProvider: () -> Shape,
    val highlight: () -> CineGlassHighlight?
) : ModifierNodeElement<CineHighlightNode>() {
    override fun create(): CineHighlightNode = CineHighlightNode(shapeProvider, highlight)

    override fun update(node: CineHighlightNode) {
        node.shapeProvider = shapeProvider
        node.highlight = highlight
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "cineHighlight"
    }

    override fun equals(other: Any?): Boolean =
        other is CineHighlightElement &&
            other.shapeProvider == shapeProvider &&
            other.highlight == highlight

    override fun hashCode(): Int = 31 * shapeProvider.hashCode() + highlight.hashCode()
}

private class CineHighlightNode(
    var shapeProvider: () -> Shape,
    var highlight: () -> CineGlassHighlight?
) : DrawModifierNode, Modifier.Node() {
    override val shouldAutoInvalidate: Boolean = false

    private var layer: GraphicsLayer? = null
    private val paint = Paint().apply { style = PaintingStyle.Stroke }
    private val clipPath = Path()
    private var shaderCache: Any? = null
    private var lastKey: Int = 0
    private var hasRecorded = false

    override fun ContentDrawScope.draw() {
        drawContent()
        val h = highlight() ?: return
        if (h.width.value <= 0f || h.alpha <= 0.001f) return
        val target = layer ?: return

        val widthPx = ceil(h.width.toPx().coerceAtMost(size.minDimension / 2f)).coerceAtLeast(1f)
        val blurPx = h.blurRadius.toPx().coerceAtLeast(0f)
        val outline = shapeProvider().createOutline(size, layoutDirection, this)
        val safeW = (ceil(size.width).toInt() + 2).coerceAtLeast(2)
        val safeH = (ceil(size.height).toInt() + 2).coerceAtLeast(2)

        val key = computeKey(safeW, safeH, widthPx, blurPx, h.color, h.angleDegrees, h.falloff, h.blendMode, outline)
        target.alpha = h.alpha
        target.blendMode = h.blendMode

        if (!hasRecorded || key != lastKey) {
            lastKey = key
            hasRecorded = true
            paint.color = h.color
            paint.strokeWidth = widthPx * 2f
            val framework = paint.asFrameworkPaint()
            framework.maskFilter = if (blurPx > 0.25f) {
                BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
            } else null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val cache = (shaderCache as? CineShaderCache)
                    ?: CineShaderCache().also { shaderCache = it }
                val shader = cache.obtain("highlight", DEFAULT_HIGHLIGHT_SHADER)
                val radii = extractCornerRadii(shapeProvider(), size, layoutDirection, this)
                shader.setFloatUniform("size", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                shader.setFloatUniform("cornerRadii", radii)
                shader.setColorUniform("color", h.color.toArgb())
                shader.setFloatUniform("angle", (h.angleDegrees * PI / 180.0).toFloat())
                shader.setFloatUniform("falloff", h.falloff.coerceAtLeast(0.1f))
                framework.shader = shader
            } else {
                framework.shader = null
            }

            target.record(size = IntSize(safeW, safeH)) {
                translate(1f, 1f) {
                    val canvas = drawContext.canvas
                    canvas.save()
                    clipToOutline(canvas, outline, clipPath)
                    canvas.drawOutline(outline, paint)
                    canvas.restore()
                }
            }
        }
        translate(-1f, -1f) { drawLayer(target) }
    }

    private fun computeKey(
        w: Int, h: Int, stroke: Float, blur: Float, color: Color,
        angle: Float, falloff: Float, blend: BlendMode, outline: Outline
    ): Int {
        var r = w
        r = 31 * r + h
        r = 31 * r + stroke.toBits()
        r = 31 * r + blur.toBits()
        r = 31 * r + color.hashCode()
        r = 31 * r + angle.toBits()
        r = 31 * r + falloff.toBits()
        r = 31 * r + blend.hashCode()
        r = 31 * r + outline.hashCode()
        return r
    }

    override fun onAttach() {
        layer = requireGraphicsContext().createGraphicsLayer()
    }

    override fun onDetach() {
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            (shaderCache as? CineShaderCache)?.clear()
        }
        shaderCache = null
        hasRecorded = false
        clipPath.reset()
    }
}

// ---------------------------------------------------------------------------
// Outer & Inner Shadows (RecordKey cached)
// ---------------------------------------------------------------------------

private class CineShadowElement(
    val shapeProvider: () -> Shape,
    val shadow: () -> CineGlassShadow?
) : ModifierNodeElement<CineShadowNode>() {
    override fun create(): CineShadowNode = CineShadowNode(shapeProvider, shadow)

    override fun update(node: CineShadowNode) {
        node.shapeProvider = shapeProvider
        node.shadow = shadow
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "cineShadow"
    }

    override fun equals(other: Any?): Boolean =
        other is CineShadowElement && other.shapeProvider == shapeProvider && other.shadow == shadow

    override fun hashCode(): Int = 31 * shapeProvider.hashCode() + shadow.hashCode()
}

private class CineShadowNode(
    var shapeProvider: () -> Shape,
    var shadow: () -> CineGlassShadow?
) : DrawModifierNode, Modifier.Node() {
    override val shouldAutoInvalidate: Boolean = false

    private var layer: GraphicsLayer? = null
    private val paint = Paint()
    private val maskPaint = Paint().apply { blendMode = BlendMode.Clear }
    private var lastKey: Int = 0
    private var hasRecorded = false

    override fun ContentDrawScope.draw() {
        val s = shadow()
        if (s != null && s.alpha > 0.001f && s.radius.value > 0f) {
            val target = layer
            if (target != null) {
                val radius = s.radius.toPx().coerceAtLeast(0.5f)
                val ox = s.offset.x.toPx()
                val oy = s.offset.y.toPx()
                val pad = radius * 2f
                val safeW = ceil(size.width + pad * 2f + kotlin.math.abs(ox)).toInt().coerceAtLeast(2)
                val safeH = ceil(size.height + pad * 2f + kotlin.math.abs(oy)).toInt().coerceAtLeast(2)
                val outline = shapeProvider().createOutline(size, layoutDirection, this)
                val key = (((safeW * 31 + safeH) * 31 + radius.toBits()) * 31 + s.color.hashCode()) * 31 + outline.hashCode()
                target.alpha = s.alpha
                if (!hasRecorded || key != lastKey) {
                    lastKey = key
                    hasRecorded = true
                    paint.color = s.color
                    paint.asFrameworkPaint().maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
                    target.record(size = IntSize(safeW, safeH)) {
                        translate(pad + ox, pad + oy) {
                            val canvas = drawContext.canvas
                            canvas.drawOutline(outline, paint)
                            canvas.translate(-ox, -oy)
                            canvas.drawOutline(outline, maskPaint)
                            canvas.translate(ox, oy)
                        }
                    }
                }
                translate(-pad, -pad) { drawLayer(target) }
            }
        }
        drawContent()
    }

    override fun onAttach() {
        layer = requireGraphicsContext().createGraphicsLayer().apply {
            compositingStrategy = LayerCompositingStrategy.Offscreen
        }
    }

    override fun onDetach() {
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
        hasRecorded = false
    }
}

private class CineInnerShadowElement(
    val shapeProvider: () -> Shape,
    val shadow: () -> CineGlassInnerShadow?
) : ModifierNodeElement<CineInnerShadowNode>() {
    override fun create(): CineInnerShadowNode = CineInnerShadowNode(shapeProvider, shadow)

    override fun update(node: CineInnerShadowNode) {
        node.shapeProvider = shapeProvider
        node.shadow = shadow
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "cineInnerShadow"
    }

    override fun equals(other: Any?): Boolean =
        other is CineInnerShadowElement && other.shapeProvider == shapeProvider && other.shadow == shadow

    override fun hashCode(): Int = 31 * shapeProvider.hashCode() + shadow.hashCode()
}

private class CineInnerShadowNode(
    var shapeProvider: () -> Shape,
    var shadow: () -> CineGlassInnerShadow?
) : DrawModifierNode, Modifier.Node() {
    override val shouldAutoInvalidate: Boolean = false

    private var layer: GraphicsLayer? = null
    private val paint = Paint()
    private val clipPath = Path()
    private var lastKey: Int = 0
    private var hasRecorded = false

    override fun ContentDrawScope.draw() {
        drawContent()
        val s = shadow() ?: return
        if (s.alpha <= 0.001f || s.radius.value <= 0f) return
        val target = layer ?: return

        val radius = s.radius.toPx().coerceAtLeast(0.5f)
        val ox = s.offset.x.toPx()
        val oy = s.offset.y.toPx()
        val safeW = ceil(size.width).toInt().coerceAtLeast(2)
        val safeH = ceil(size.height).toInt().coerceAtLeast(2)
        val outline = shapeProvider().createOutline(size, layoutDirection, this)
        val key = (((safeW * 31 + safeH) * 31 + radius.toBits()) * 31 + s.color.hashCode()) * 31 + outline.hashCode()
        target.alpha = s.alpha
        if (!hasRecorded || key != lastKey) {
            lastKey = key
            hasRecorded = true
            paint.color = s.color
            paint.style = PaintingStyle.Stroke
            paint.strokeWidth = radius * 2f
            paint.asFrameworkPaint().maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
            target.record(size = IntSize(safeW, safeH)) {
                val canvas = drawContext.canvas
                canvas.save()
                clipToOutline(canvas, outline, clipPath)
                canvas.translate(ox, oy)
                canvas.drawOutline(outline, paint)
                canvas.restore()
            }
        }
        drawLayer(target)
    }

    override fun onAttach() {
        layer = requireGraphicsContext().createGraphicsLayer().apply {
            compositingStrategy = LayerCompositingStrategy.Offscreen
        }
    }

    override fun onDetach() {
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
        hasRecorded = false
        clipPath.reset()
    }
}

private fun clipToOutline(
    canvas: androidx.compose.ui.graphics.Canvas,
    outline: Outline,
    scratchPath: Path
) {
    when (outline) {
        is Outline.Rectangle -> canvas.clipRect(outline.rect)
        is Outline.Rounded -> {
            scratchPath.reset()
            scratchPath.addRoundRect(outline.roundRect)
            canvas.clipPath(scratchPath)
        }
        is Outline.Generic -> canvas.clipPath(outline.path)
    }
}
