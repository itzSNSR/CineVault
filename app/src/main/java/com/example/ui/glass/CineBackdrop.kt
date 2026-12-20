/*
 * Adapted from Kyant0/AndroidLiquidGlass "backdrop" 2.0.1 (Apache License 2.0, Copyright 2025 Kyant)
 * https://github.com/Kyant0/AndroidLiquidGlass
 * and ntvien/liquid-glass (Apache License 2.0, Copyright 2026 ntvien)
 * https://github.com/ntvien/liquid-glass
 *
 * Modified for CineVault: Android Compose 1.7 compatible APIs (no Compose 1.8 GraphicsLayerScope
 * fields or Kotlin context parameters), safe bounds guards, and CompositionLocal scoping.
 */

package com.example.ui.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.DefaultCameraDistance
import androidx.compose.ui.graphics.DefaultShadowColor
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawTransform
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toIntSize
import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Source of pixels sampled and refracted by native glass surfaces. */
@Stable
interface CineBackdrop {
    val isCoordinatesDependent: Boolean

    fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    )
}

object CineEmptyBackdrop : CineBackdrop {
    override val isCoordinatesDependent: Boolean = false

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) = Unit
}

/** Provides the nearest non-recursive backdrop layer to glass buttons/controls inside a screen. */
val LocalGlassBackdrop = staticCompositionLocalOf<CineBackdrop> { CineEmptyBackdrop }

@Composable
fun rememberCineLayerBackdrop(
    graphicsLayer: GraphicsLayer = rememberGraphicsLayer(),
    onDraw: ContentDrawScope.() -> Unit = DefaultLayerDraw
): CineLayerBackdrop {
    return remember(graphicsLayer, onDraw) {
        CineLayerBackdrop(graphicsLayer, onDraw)
    }
}

private val DefaultLayerDraw: ContentDrawScope.() -> Unit = { drawContent() }

@Stable
class CineLayerBackdrop internal constructor(
    val graphicsLayer: GraphicsLayer,
    internal val onDraw: ContentDrawScope.() -> Unit
) : CineBackdrop {
    override val isCoordinatesDependent: Boolean = true

    internal var layerCoordinates: LayoutCoordinates? by mutableStateOf(null)
    private var inverseLayerScope: CineInverseLayerScope? = null

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        val targetCoords = coordinates ?: return
        val sourceCoords = layerCoordinates ?: return
        if (!targetCoords.isAttached || !sourceCoords.isAttached) return
        if (graphicsLayer.size.width <= 0 || graphicsLayer.size.height <= 0) return

        withTransform({
            if (layerBlock != null) {
                val scope = inverseLayerScope?.apply { reset() }
                    ?: CineInverseLayerScope().also { inverseLayerScope = it }
                with(scope) { inverseTransform(density, layerBlock) }
            }
            val offset = try {
                sourceCoords.localPositionOf(targetCoords)
            } catch (_: Exception) {
                targetCoords.positionInWindow() - sourceCoords.positionInWindow()
            }
            translate(-offset.x, -offset.y)
        }) {
            drawLayer(graphicsLayer)
        }
    }
}

@Composable
fun rememberCineCombinedBackdrop(
    first: CineBackdrop,
    second: CineBackdrop
): CineBackdrop = remember(first, second) {
    CineCombinedBackdrop(first, second)
}

@Immutable
private class CineCombinedBackdrop(
    private val first: CineBackdrop,
    private val second: CineBackdrop
) : CineBackdrop {
    override val isCoordinatesDependent: Boolean =
        first.isCoordinatesDependent || second.isCoordinatesDependent

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        with(first) { drawBackdrop(density, coordinates, layerBlock) }
        with(second) { drawBackdrop(density, coordinates, layerBlock) }
    }
}

/** Records a composable subtree into [backdrop] so sibling overlays can refract and magnify it. */
fun Modifier.cineBackdropLayer(backdrop: CineLayerBackdrop): Modifier =
    this then CineLayerBackdropElement(backdrop)

private class CineLayerBackdropElement(
    val backdrop: CineLayerBackdrop
) : ModifierNodeElement<CineLayerBackdropNode>() {
    override fun create(): CineLayerBackdropNode = CineLayerBackdropNode(backdrop)

    override fun update(node: CineLayerBackdropNode) {
        if (node.backdrop != backdrop) {
            node.backdrop.layerCoordinates = null
            node.backdrop = backdrop
        }
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "cineBackdropLayer"
        properties["backdrop"] = backdrop
    }

    override fun equals(other: Any?): Boolean =
        other is CineLayerBackdropElement && other.backdrop === backdrop

    override fun hashCode(): Int = backdrop.hashCode()
}

private class CineLayerBackdropNode(
    var backdrop: CineLayerBackdrop
) : DrawModifierNode, GlobalPositionAwareModifierNode, Modifier.Node() {
    override fun ContentDrawScope.draw() {
        drawContent()
        val intSize = size.toIntSize()
        if (intSize.width <= 0 || intSize.height <= 0) return
        val density = requireDensity()
        backdrop.graphicsLayer.record(size = intSize) {
            val prevDensity = drawContext.density
            drawContext.density = density
            try {
                backdrop.onDraw(this@draw)
            } finally {
                drawContext.density = prevDensity
            }
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            backdrop.layerCoordinates = coordinates
        }
    }

    override fun onDetach() {
        backdrop.layerCoordinates = null
    }
}

/** Inverts scale/rotation from a glass layer transform so backdrop sampling aligns 1:1. */
private class CineInverseLayerScope : GraphicsLayerScope {
    override var size: Size = Size.Unspecified
    override var density: Float = 1f
    override var fontScale: Float = 1f
    override var scaleX: Float = 1f
    override var scaleY: Float = 1f
    override var alpha: Float = 1f
    override var translationX: Float = 0f
    override var translationY: Float = 0f
    override var shadowElevation: Float = 0f
    override var ambientShadowColor: Color = DefaultShadowColor
    override var spotShadowColor: Color = DefaultShadowColor
    override var rotationX: Float = 0f
    override var rotationY: Float = 0f
    override var rotationZ: Float = 0f
    override var cameraDistance: Float = DefaultCameraDistance
    override var transformOrigin: TransformOrigin = TransformOrigin.Center
    override var shape: Shape = RectangleShape
    override var clip: Boolean = false
    override var renderEffect: RenderEffect? = null
    override var compositingStrategy: CompositingStrategy = CompositingStrategy.Auto

    private var matrix: Matrix? = null

    fun DrawTransform.inverseTransform(
        density: Density,
        layerBlock: GraphicsLayerScope.() -> Unit
    ) {
        this@CineInverseLayerScope.size = size
        this@CineInverseLayerScope.density = density.density
        fontScale = density.fontScale
        layerBlock()

        if (rotationZ == 0f) {
            if (scaleX != 0f && scaleY != 0f && (scaleX != 1f || scaleY != 1f)) {
                scale(1f / scaleX, 1f / scaleY, Offset.Zero)
            }
            return
        }
        val m = matrix ?: Matrix().also { matrix = it }
        if (m.values.size < 16) return
        val rz = rotationZ * (PI / 180.0)
        val rsz = sin(rz).toFloat()
        val rcz = cos(rz).toFloat()
        val a00 = rcz * scaleX
        val a01 = rsz * scaleY
        val a10 = -rsz * scaleX
        val a11 = rcz * scaleY
        val det = a00 * a11 - a01 * a10
        if (det == 0f) return
        val invDet = 1f / det
        m[0, 0] = a11 * invDet
        m[0, 1] = -a01 * invDet
        m[1, 0] = -a10 * invDet
        m[1, 1] = a00 * invDet
        transform(m)
    }

    fun reset() {
        size = Size.Unspecified
        density = 1f
        fontScale = 1f
        scaleX = 1f
        scaleY = 1f
        alpha = 1f
        translationX = 0f
        translationY = 0f
        shadowElevation = 0f
        ambientShadowColor = DefaultShadowColor
        spotShadowColor = DefaultShadowColor
        rotationX = 0f
        rotationY = 0f
        rotationZ = 0f
        cameraDistance = DefaultCameraDistance
        transformOrigin = TransformOrigin.Center
        shape = RectangleShape
        clip = false
        renderEffect = null
        compositingStrategy = CompositingStrategy.Auto
        matrix = null
    }
}
