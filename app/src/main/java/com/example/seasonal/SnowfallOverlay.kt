package com.example.seasonal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.ui.theme.Appearance
import com.example.ui.theme.systemAnimationsEnabled
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private data class Snowflake(
    val startX: Float,
    val startY: Float,
    val speedDp: Float,
    val radiusDp: Float,
    val swayDp: Float,
    val swaySpeed: Float,
    val phase: Float,
    val alpha: Float,
    val depth: Float
)

private fun createSnowflakes(count: Int): List<Snowflake> {
    val random = Random(20261222)
    return List(count.coerceIn(16, 40)) { index ->
        val depth = if (index % 3 == 0) 0.55f else 1f
        Snowflake(
            startX = random.nextFloat(),
            startY = random.nextFloat(),
            // Slow gentle drift — avoids rain-like vertical speed.
            speedDp = (10f + random.nextFloat() * 14f) * depth,
            radiusDp = (1.1f + random.nextFloat() * 1.6f) * depth,
            swayDp = 12f + random.nextFloat() * 20f,
            swaySpeed = 0.28f + random.nextFloat() * 0.42f,
            phase = random.nextFloat() * (2f * PI.toFloat()),
            alpha = (0.20f + random.nextFloat() * 0.30f) * (if (depth < 1f) 0.72f else 1f),
            depth = depth
        )
    }
}

/**
 * Gentle drifting Canvas snowfall with zero snow accumulation and zero touch
 * interception. Stops its clock and hides completely when Animations is OFF,
 * playback is active, outside the seasonal window, or the app is backgrounded.
 */
@Composable
fun SnowfallOverlay(
    modifier: Modifier = Modifier,
    particleCount: Int = 28
) {
    val context = LocalContext.current
    val motionAllowed = Appearance.animationsEnabled && remember(context) { systemAnimationsEnabled(context) }
    if (!SeasonalFeatureController.isActive || !motionAllowed) return

    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isResumed = when (event) {
                Lifecycle.Event.ON_RESUME -> true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> false
                else -> isResumed
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val particles = remember(particleCount) { createSnowflakes(particleCount) }
    var timeSeconds by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isResumed, motionAllowed) {
        if (!isResumed || !motionAllowed) return@LaunchedEffect
        var lastFrame = withFrameNanos { it }
        while (isActive) {
            val frame = withFrameNanos { it }
            val dt = ((frame - lastFrame) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastFrame = frame
            timeSeconds = (timeSeconds + dt) % 600f
        }
    }

    val snowColor = if (Appearance.resolvedDark) Color.White else Color(0xFFCBD5E1)
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        particles.forEach { p ->
            val yNorm = (p.startY + (timeSeconds * p.speedDp * density) / h) % 1f
            val sway = sin(timeSeconds * p.swaySpeed + p.phase) * p.swayDp.dp.toPx()
            val driftX = timeSeconds * 4.5f * density * p.depth
            val x = ((p.startX * w + sway + driftX) % w + w) % w
            drawCircle(
                color = snowColor.copy(alpha = p.alpha),
                radius = p.radiusDp.dp.toPx(),
                center = Offset(x, yNorm * h)
            )
        }
    }
}

/** Single snowfall entry point; hidden during playback and whenever Animations is OFF. */
@Composable
fun SeasonalSnowLayer(
    visible: Boolean,
    tabKey: String = "",
    modifier: Modifier = Modifier
) {
    if (!visible || !SeasonalFeatureController.isActive) return
    SnowfallOverlay(modifier = modifier)
}
