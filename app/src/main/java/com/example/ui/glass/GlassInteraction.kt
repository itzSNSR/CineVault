/*
 * Adapted from Kyant0/AndroidLiquidGlass catalog (Apache License 2.0, Copyright 2025 Kyant)
 * https://github.com/Kyant0/AndroidLiquidGlass
 * (InteractiveHighlight.kt, DampedDragAnimation.kt, DragGestureInspector.kt)
 * and ntvien/liquid-glass (Apache License 2.0, Copyright 2026 ntvien).
 *
 * Modified for CineVault: uses android.os.SystemClock.uptimeMillis(), exposes press deformation
 * values cleanly so icons/text can remain sharp and un-zoomed, and avoids interfering with taps.
 */

package com.example.ui.glass

import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Interactive press glow + directional deformation state (AGSL glow shader on API 33+).
 *
 * Unlike a standard ripple, this tracks the finger without consuming taps so `clickable`
 * still fires reliably on buttons and tabs.
 */
class CineInteractiveHighlight(
    private val animationScope: CoroutineScope,
    private val glowColor: Color = Color.White,
    private val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset }
) {
    private val pressSpec = spring<Float>(dampingRatio = 0.52f, stiffness = 360f, visibilityThreshold = 0.001f)
    private val posSpec = spring<Offset>(dampingRatio = 0.55f, stiffness = 360f, visibilityThreshold = Offset.VisibilityThreshold)

    private val pressAnimation = Animatable(0f, 0.001f)
    private val positionAnimation = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)

    private var startPosition = Offset.Zero
    val pressProgress: Float get() = pressAnimation.value
    val offset: Offset get() = positionAnimation.value - startPosition

    private val glowShader: Any? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            createGlowShader()
        } else null

    val drawModifier: Modifier = Modifier.drawWithContent {
        val progress = pressAnimation.value
        if (progress > 0.002f) {
            drawRect(
                glowColor.copy(alpha = 0.07f * progress),
                blendMode = BlendMode.Plus
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && glowShader != null) {
                val p = position(size, positionAnimation.value)
                drawGlowShader(
                    shader = glowShader,
                    size = size,
                    color = glowColor.copy(alpha = 0.16f * progress).toArgbInt(),
                    radius = (size.minDimension * 1.45f).coerceAtLeast(1f),
                    px = p.x.coerceIn(0f, size.width.coerceAtLeast(1f)),
                    py = p.y.coerceIn(0f, size.height.coerceAtLeast(1f)),
                    scope = this
                )
            } else {
                drawRect(
                    glowColor.copy(alpha = 0.14f * progress),
                    blendMode = BlendMode.Plus
                )
            }
        }
        drawContent()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun createGlowShader(): android.graphics.RuntimeShader =
        android.graphics.RuntimeShader(INTERACTIVE_GLOW_SHADER)

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun drawGlowShader(
        shader: Any,
        size: Size,
        color: Int,
        radius: Float,
        px: Float,
        py: Float,
        scope: androidx.compose.ui.graphics.drawscope.DrawScope
    ) {
        val runtime = shader as android.graphics.RuntimeShader
        runtime.setFloatUniform("size", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        runtime.setColorUniform("color", color)
        runtime.setFloatUniform("radius", radius)
        runtime.setFloatUniform("position", px, py)
        scope.drawRect(
            brush = ShaderBrush(runtime),
            blendMode = BlendMode.Plus
        )
    }

    /** Observes pointer press/drag/release in the Initial pass without swallowing clicks. */
    val pointerModifier: Modifier = Modifier.pointerInput(animationScope) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            startPosition = down.position
            animationScope.launch {
                launch { pressAnimation.animateTo(1f, pressSpec) }
                launch { positionAnimation.snapTo(startPosition) }
            }
            try {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == down.id }
                    if (pointer == null || !pointer.pressed) break
                    animationScope.launch { positionAnimation.snapTo(pointer.position) }
                }
            } finally {
                animationScope.launch {
                    launch { pressAnimation.animateTo(0f, pressSpec) }
                    launch { positionAnimation.animateTo(startPosition, posSpec) }
                }
            }
        }
    }

    private fun Color.toArgbInt(): Int {
        val a = (alpha * 255f + 0.5f).toInt().coerceIn(0, 255)
        val r = (red * 255f + 0.5f).toInt().coerceIn(0, 255)
        val g = (green * 255f + 0.5f).toInt().coerceIn(0, 255)
        val b = (blue * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}

/**
 * Interruptible damped spring driver for the floating glass navigation droplet.
 * Tracks position, velocity, press rise and squash/stretch deformation on graphics layer only.
 */
class CineDropletSpring(
    private val animationScope: CoroutineScope,
    initialValue: Float,
    val valueRange: ClosedFloatingPointRange<Float>,
    val pressedScale: Float = 1.18f,
    private val visibilityThreshold: Float = 0.001f
) {
    private val valueSpec = spring<Float>(dampingRatio = 0.86f, stiffness = 780f, visibilityThreshold = visibilityThreshold)
    private val velocitySpec = spring<Float>(dampingRatio = 0.55f, stiffness = 320f, visibilityThreshold = 0.01f)
    private val pressSpec = spring<Float>(dampingRatio = 0.92f, stiffness = 820f, visibilityThreshold = 0.001f)
    private val scaleXSpec = spring<Float>(dampingRatio = 0.58f, stiffness = 280f, visibilityThreshold = 0.001f)
    private val scaleYSpec = spring<Float>(dampingRatio = 0.68f, stiffness = 280f, visibilityThreshold = 0.001f)

    private val valueAnim = Animatable(initialValue, visibilityThreshold)
    private val velocityAnim = Animatable(0f, 0.01f)
    private val pressAnim = Animatable(0f, 0.001f)
    private val scaleXAnim = Animatable(1f, 0.001f)
    private val scaleYAnim = Animatable(1f, 0.001f)

    private val mutator = MutatorMutex()
    private val tracker = VelocityTracker()

    val value: Float get() = valueAnim.value
    val targetValue: Float get() = valueAnim.targetValue
    val velocity: Float get() = velocityAnim.value
    val pressProgress: Float get() = pressAnim.value
    val scaleX: Float get() = scaleXAnim.value
    val scaleY: Float get() = scaleYAnim.value

    fun press() {
        tracker.resetTracking()
        animationScope.launch {
            launch { pressAnim.animateTo(1f, pressSpec) }
            launch { scaleXAnim.animateTo(pressedScale, scaleXSpec) }
            launch { scaleYAnim.animateTo(pressedScale, scaleYSpec) }
        }
    }

    fun release() {
        animationScope.launch {
            val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f)
            if (abs(value - targetValue) > span * 0.04f) {
                runCatching {
                    snapshotFlow { valueAnim.value }
                        .filter { abs(it - valueAnim.targetValue) < span * 0.03f }
                        .first()
                }
            }
            launch { pressAnim.animateTo(0f, pressSpec) }
            launch { scaleXAnim.animateTo(1f, scaleXSpec) }
            launch { scaleYAnim.animateTo(1f, scaleYSpec) }
            launch { velocityAnim.animateTo(0f, velocitySpec) }
        }
    }

    fun snapTo(next: Float) {
        val clamped = next.coerceIn(valueRange)
        animationScope.launch {
            valueAnim.snapTo(clamped)
            recordVelocity(clamped)
        }
    }

    fun updateValue(next: Float) {
        val clamped = next.coerceIn(valueRange)
        animationScope.launch {
            valueAnim.animateTo(clamped, valueSpec) {
                recordVelocity(value)
            }
        }
    }

    fun animateTo(target: Float, animate: Boolean) {
        val clamped = target.coerceIn(valueRange)
        animationScope.launch {
            if (!animate) {
                valueAnim.snapTo(clamped)
                velocityAnim.snapTo(0f)
                pressAnim.snapTo(0f)
                scaleXAnim.snapTo(1f)
                scaleYAnim.snapTo(1f)
                return@launch
            }
            mutator.mutate {
                press()
                launch {
                    valueAnim.animateTo(clamped, valueSpec) {
                        recordVelocity(value)
                    }
                }
                release()
            }
        }
    }

    private fun recordVelocity(current: Float) {
        tracker.addPosition(SystemClock.uptimeMillis(), Offset(current, 0f))
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f)
        val normalized = (tracker.calculateVelocity().x / span).coerceIn(-12f, 12f)
        animationScope.launch {
            velocityAnim.snapTo(normalized)
        }
    }
}
