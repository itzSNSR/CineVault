/*
 * Adapted from CineVault-Santa for Android.
 * Uses the provided 32-frame sprite sheet `res/drawable-nodpi/santa_walk.png` (8x4 cells, 160x160 px).
 */

package com.example.seasonal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.R
import com.example.ui.theme.Appearance
import com.example.ui.theme.systemAnimationsEnabled
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

/**
 * Walking Santa overlay placed directly on the straight top edge of the
 * floating bottom navigation capsule. Disappears completely and stops its
 * frame clock whenever Animations is OFF, playback is active, outside the
 * seasonal window, or the app is backgrounded.
 */
@Composable
fun SeasonalNavSanta(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val motionAllowed = Appearance.animationsEnabled && remember(context) { systemAnimationsEnabled(context) }
    if (!visible || !SeasonalFeatureController.isActive || !motionAllowed) return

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

    var elapsedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isResumed, motionAllowed) {
        if (!isResumed || !motionAllowed) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (isActive) {
            val frame = withFrameNanos { it }
            val dtMs = ((frame - lastNanos) / 1_000_000L).coerceIn(0L, 64L)
            lastNanos = frame
            elapsedMs += dtMs
        }
    }

    SantaWalker(
        sheetId = R.drawable.santa_walk,
        elapsedMillis = { elapsedMs },
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
    )
}

@Composable
private fun SantaWalker(
    sheetId: Int,
    elapsedMillis: () -> Long,
    modifier: Modifier
) {
    val atlas = ImageBitmap.imageResource(sheetId)
    Canvas(modifier) {
        val side = size.height.roundToInt()
        if (side <= 0 || size.width < side) return@Canvas
        val stride = side * 116f / 240f
        val available = size.width - side
        val cycles = (available / stride).toInt().coerceAtLeast(1)
        val travel = cycles * stride
        val walkingMs = cycles * 1280L
        val half = walkingMs + 640L
        val clock = elapsedMillis().coerceAtLeast(0L) % (2L * half)
        val returning = clock >= half
        val phase = clock % half
        val moving = phase.coerceAtMost(walkingMs)
        val frame = ((moving / 40L) % 32L).toInt()
        val distance = (moving.toFloat() / 1280f) * stride
        val left = (available - travel) / 2f + if (returning) travel - distance else distance
        val mirror = returning != (phase >= walkingMs + 320L)
        val pivot = Offset(left + side * 0.5f, size.height * 0.5f)
        scale(if (mirror) -1f else 1f, 1f, pivot) {
            drawImage(
                image = atlas,
                srcOffset = IntOffset((frame % 8) * 160, (frame / 8) * 160),
                srcSize = IntSize(160, 160),
                dstOffset = IntOffset(left.roundToInt(), (side * 10f / 240f).roundToInt()),
                dstSize = IntSize(side, side)
            )
        }
    }
}
