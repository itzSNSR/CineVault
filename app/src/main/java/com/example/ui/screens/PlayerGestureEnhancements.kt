package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.exoplayer.ExoPlayer
import com.example.ui.theme.Appearance
import kotlin.math.abs
import kotlin.math.roundToInt

sealed interface PlayerGestureHud {
    data class Brightness(val percent: Int) : PlayerGestureHud
    data class Volume(val percent: Int, val level: Int, val max: Int) : PlayerGestureHud
    data class Seek(val positionMs: Long, val deltaMs: Long, val durationMs: Long) : PlayerGestureHud
}

/**
 * Adds left brightness, right volume and horizontal seek drags without
 * consuming taps. The existing detectTapGestures handler remains responsible
 * for single tap, double tap and long press.
 */
fun Modifier.playerDragGestures(
    player: ExoPlayer,
    seekEnabled: Boolean,
    onHud: (PlayerGestureHud?) -> Unit,
    onSeekCommit: (Long) -> Unit,
    enabled: Boolean = true
): Modifier = composed {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val density = LocalDensity.current
    val touchSlop = with(density) { 12.dp.toPx() }

    pointerInput(player, seekEnabled, enabled, activity, audioManager) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var mode = Mode.None
            var total = androidx.compose.ui.geometry.Offset.Zero
            var startBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
            if (startBrightness < 0f) startBrightness = 0.5f
            val startVolume = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
            val maxVolume = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
            val duration = player.duration
            val startPosition = player.currentPosition
            var targetPosition = startPosition
            val seekRangeMs = if (duration > 0) {
                minOf(duration.toFloat(), (duration * 0.25f).coerceIn(30_000f, 600_000f))
            } else 0f

            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                total += change.positionChange()

                if (mode == Mode.None && total.getDistance() > touchSlop) {
                    val horizontal = abs(total.x) > abs(total.y) * 1.15f
                    mode = when {
                        horizontal -> {
                            if (seekEnabled && duration > 0 && player.isCurrentMediaItemSeekable) {
                                Mode.Seek
                            } else {
                                // Consume the gesture so it cannot fall through as a tap
                                // when seek is locked or the media is unseekable.
                                Mode.Blocked
                            }
                        }
                        down.position.x < size.width / 2f -> Mode.Brightness
                        else -> Mode.Volume
                    }
                }

                when (mode) {
                    Mode.Brightness -> {
                        change.consume()
                        val value = (startBrightness - total.y / size.height * 1.5f).coerceIn(0.01f, 1f)
                        activity?.window?.let { window ->
                            val attributes = window.attributes
                            attributes.screenBrightness = value
                            window.attributes = attributes
                        }
                        onHud(PlayerGestureHud.Brightness((value * 100f).roundToInt()))
                    }

                    Mode.Volume -> {
                        change.consume()
                        if (maxVolume > 0) {
                            val value = (startVolume - total.y / size.height * maxVolume)
                                .roundToInt()
                                .coerceIn(0, maxVolume)
                            try {
                                audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                            } catch (_: SecurityException) {
                                // Do not crash if a device policy blocks volume changes.
                            }
                            onHud(
                                PlayerGestureHud.Volume(
                                    percent = (value * 100f / maxVolume).roundToInt(),
                                    level = value,
                                    max = maxVolume
                                )
                            )
                        }
                    }

                    Mode.Seek -> {
                        change.consume()
                        if (seekRangeMs > 0f) {
                            targetPosition = (startPosition + (total.x / size.width * seekRangeMs).toLong())
                                .coerceIn(0L, duration)
                            onHud(
                                PlayerGestureHud.Seek(
                                    positionMs = targetPosition,
                                    deltaMs = targetPosition - startPosition,
                                    durationMs = duration
                                )
                            )
                        }
                    }

                    Mode.Blocked -> change.consume()

                    Mode.None -> Unit
                }
            }

            when (mode) {
                Mode.Seek -> {
                    onSeekCommit(targetPosition)
                    onHud(null)
                }
                Mode.Brightness, Mode.Volume -> onHud(null)
                Mode.Blocked, Mode.None -> Unit
            }
        }
    }
}

private enum class Mode { None, Brightness, Volume, Seek, Blocked }

/**
 * Two-finger pinch/pan for the video surface. Single-pointer events are ignored
 * completely, so brightness, volume, seek drags and taps keep working unchanged.
 */
internal fun Modifier.playerPinchZoom(
    enabled: Boolean,
    onTransform: (zoomFactor: Float, pan: androidx.compose.ui.geometry.Offset) -> Unit
): Modifier = composed {
    pointerInput(enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            var lastDistance = 0f
            var sawMultiTouch = false
            while (true) {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size < 2) {
                    if (sawMultiTouch || event.changes.none { it.pressed }) break
                    continue
                }
                sawMultiTouch = true
                val first = pressed[0]
                val second = pressed[1]
                val distance = (first.position - second.position).getDistance().coerceAtLeast(1f)
                if (lastDistance == 0f) {
                    lastDistance = distance
                    continue
                }
                val factor = distance / lastDistance
                lastDistance = distance
                val pan = (first.positionChange() + second.positionChange()) / 2f
                first.consume()
                second.consume()
                onTransform(factor, pan)
            }
        }
    }
}

/**
 * Dark, high-contrast surface shared by every player gesture overlay. It stays
 * dark in both Light and Dark themes so it remains readable over bright video,
 * and it never paints a white rectangle.
 */
@Composable
private fun PlayerHudSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val minimal = Appearance.isMinimal
    val accent = Appearance.accentOnDark
    val surfaceModifier = if (minimal) {
        Modifier
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.84f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
    } else {
        // Dark frosted glass that stays dark in Light mode and over bright video.
        Modifier
            .shadow(
                4.dp,
                shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.45f),
                spotColor = Color.Black.copy(alpha = 0.38f)
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF181922).copy(alpha = 0.80f),
                        Color(0xFF0B0B10).copy(alpha = 0.76f)
                    )
                )
            )
            .background(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(60f, 0f),
                    radius = 220f
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.34f),
                        accent.copy(alpha = 0.24f),
                        Color.White.copy(alpha = 0.08f)
                    )
                ),
                shape = shape
            )
    }
    Box(
        modifier = modifier.then(surfaceModifier),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
fun PlayerGestureHud(
    hud: PlayerGestureHud?,
    modifier: Modifier = Modifier
) {
    var lastHud by remember { mutableStateOf<PlayerGestureHud?>(null) }
    LaunchedEffect(hud) { if (hud != null) lastHud = hud }
    AnimatedVisibility(
        visible = hud != null,
        enter = fadeIn(tween(140)) + scaleIn(tween(180), initialScale = 0.92f),
        exit = fadeOut(tween(220)) + scaleOut(tween(220), targetScale = 0.95f),
        modifier = modifier
    ) {
        when (val value = hud ?: lastHud) {
            is PlayerGestureHud.Brightness -> HudLevelCard(
                icon = Icons.Filled.BrightnessHigh,
                title = "Brightness",
                percent = value.percent
            )
            is PlayerGestureHud.Volume -> HudLevelCard(
                icon = Icons.Filled.VolumeUp,
                title = "Volume",
                percent = value.percent
            )
            is PlayerGestureHud.Seek -> PlayerHudSurface(modifier = Modifier.testTag("player_gesture_hud_seek")) {
                val accent = Appearance.accentOnDark
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = formatHudTime(value.positionMs),
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = (if (value.deltaMs >= 0) "+" else "-") + formatHudTime(abs(value.deltaMs)),
                        color = accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "of ${formatHudTime(value.durationMs)}",
                        color = Color.White.copy(alpha = 0.82f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            null -> Unit
        }
    }
}

@Composable
private fun HudLevelCard(
    icon: ImageVector,
    title: String,
    percent: Int
) {
    val accent = Appearance.accentOnDark
    val safePercent = percent.coerceIn(0, 100)
    PlayerHudSurface(modifier = Modifier.testTag("player_gesture_hud_${title.lowercase()}")) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.width(132.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        title,
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "$safePercent%",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.End
                    )
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White.copy(alpha = 0.24f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((safePercent / 100f).coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(accent)
                    )
                }
            }
        }
    }
}

/**
 * Double-tap feedback badge for rewind, forward and play/pause. Uses the same
 * dark high-contrast surface as the brightness and volume HUD.
 */
@Composable
fun PlayerTapBadge(
    icon: ImageVector,
    text: String?,
    modifier: Modifier = Modifier,
    circular: Boolean = false
) {
    val shape: Shape = if (circular) CircleShape else RoundedCornerShape(18.dp)
    val accent = Appearance.accentOnDark
    PlayerHudSurface(modifier = modifier, shape = shape) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (circular) 20.dp else 18.dp,
                vertical = if (circular) 16.dp else 13.dp
            ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                icon,
                contentDescription = text,
                tint = accent,
                modifier = Modifier.size(if (circular) 34.dp else 30.dp)
            )
            if (!text.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = text,
                    color = Color.White,
                    fontSize = if (circular) 10.sp else 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = if (circular) 1.sp else 0.sp
                )
            }
        }
    }
}

@Composable
fun SeekLockButton(
    locked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        targetValue = if (locked) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 560f),
        label = "seek-lock-scale"
    )
    val accent = Appearance.accent
    val onAccent = Appearance.onAccentColor(accent)
    val shape = CircleShape
    Box(
        modifier = modifier
            .size(38.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (locked) accent else Color.Black.copy(alpha = 0.62f))
            .border(1.dp, if (locked) Color.White.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.28f), shape)
            .clickable(role = Role.Button, onClick = onToggle)
            .testTag("seek_lock_button"),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
            contentDescription = if (locked) "Unlock seeking" else "Lock seeking",
            tint = if (locked) onAccent else Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun formatHudTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
