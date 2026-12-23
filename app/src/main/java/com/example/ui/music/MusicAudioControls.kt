package com.example.ui.music

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.music.MusicAudioEffects
import com.example.music.MusicDeviceAudio
import com.example.music.MusicPreferences
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal val LocalPlayerTint = compositionLocalOf { Color.White }

private enum class AudioMode(val title: String) {
    Volume("Volume"), Bass("Extra Bass"), Surround("Surround"), Crossfade("Crossfade")
}

// All four symbols are drawn in the same 24-unit viewport.
@Composable
private fun AudioModeIcon(mode: AudioMode, color: Color) {
    Canvas(Modifier.size(21.dp)) {
        val pen = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        scale(size.width / 24f, pivot = Offset.Zero) {
            fun outline(block: Path.() -> Unit) = drawPath(Path().apply(block), color, style = pen)
            when (mode) {
                AudioMode.Volume -> outline {
                    moveTo(3f, 9f); lineTo(7f, 9f); lineTo(12f, 5f)
                    lineTo(12f, 19f); lineTo(7f, 15f); lineTo(3f, 15f); close()
                    moveTo(15.5f, 9f); cubicTo(17f, 10f, 17f, 14f, 15.5f, 15f)
                    moveTo(18.5f, 5.5f); cubicTo(22f, 8.5f, 22f, 15.5f, 18.5f, 18.5f)
                }
                AudioMode.Bass -> {
                    drawRoundRect(color, Offset(4.5f, 2f), androidx.compose.ui.geometry.Size(15f, 20f),
                        androidx.compose.ui.geometry.CornerRadius(2.5f), style = pen)
                    drawCircle(color, 4.3f, Offset(12f, 14f), style = pen)
                    drawCircle(color, 1.6f, Offset(12f, 14f))
                    drawCircle(color, 1.35f, Offset(12f, 6f))
                }
                AudioMode.Surround -> {
                    drawCircle(color, 2.8f, Offset(12f, 9f), style = pen)
                    outline {
                        moveTo(7f, 17f); cubicTo(7f, 12f, 17f, 12f, 17f, 17f)
                        moveTo(5f, 7f); cubicTo(-3f, 13f, 5f, 20f, 12f, 20f)
                        cubicTo(19f, 20f, 27f, 13f, 19f, 7f)
                    }
                }
                AudioMode.Crossfade -> {
                    outline { moveTo(2f, 5f); cubicTo(13f, 5f, 11f, 19f, 22f, 19f) }
                    outline { moveTo(2f, 19f); cubicTo(13f, 19f, 11f, 5f, 22f, 5f) }
                    drawCircle(color, 1.65f, Offset(2f, 5f))
                    drawCircle(color, 1.65f, Offset(22f, 5f))
                }
            }
        }
    }
}

internal fun DrawScope.musicThumb(at: Offset, tint: Color, radius: Float, glass: Boolean) {
    if (glass) {
        drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = .34f), Color.Transparent),
            at, radius * 2.5f), radius * 2.5f, at)
    }
    drawCircle(Color.Black.copy(alpha = .18f), radius + 1.dp.toPx(), at + Offset(0f, .6.dp.toPx()))
    drawCircle(if (glass) lerp(tint, Color.White, .64f).copy(alpha = .9f) else tint, radius, at)
    if (glass) {
        drawCircle(Color.White.copy(alpha = .66f), radius, at, style = Stroke(.8.dp.toPx()))
        drawCircle(Color.White.copy(alpha = .92f), radius * .21f, at - Offset(radius * .25f, radius * .38f))
    }
}

/** Observe system changes while mounted. Android owns the level for each output route. */
@Composable
private fun rememberVolume(): MutableState<Pair<Int, Int>> {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val volume = remember(context) { mutableStateOf(MusicDeviceAudio.mediaVolume(context)) }
    DisposableEffect(context, owner) {
        val handler = Handler(Looper.getMainLooper())
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        fun refresh() { volume.value = MusicDeviceAudio.mediaVolume(context) }
        val routeRefresh = Runnable { refresh() }
        val route = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(devices: Array<AudioDeviceInfo>?) = changed()
            override fun onAudioDevicesRemoved(devices: Array<AudioDeviceInfo>?) = changed()
            private fun changed() {
                refresh()
                handler.removeCallbacks(routeRefresh)
                handler.postDelayed(routeRefresh, 350L)
            }
        }
        val settings = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) = refresh()
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) = refresh()
        }
        val lifecycle = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        owner.lifecycle.addObserver(lifecycle)
        runCatching { manager?.registerAudioDeviceCallback(route, handler) }
        runCatching { context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, settings) }
        runCatching {
            ContextCompat.registerReceiver(context, receiver, IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
                ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        onDispose {
            owner.lifecycle.removeObserver(lifecycle)
            runCatching { context.unregisterReceiver(receiver) }
            runCatching { context.contentResolver.unregisterContentObserver(settings) }
            runCatching { manager?.unregisterAudioDeviceCallback(route) }
            handler.removeCallbacks(routeRefresh)
        }
    }
    return volume
}

@Composable
internal fun SharedAudioAdjustmentRow(
    ambient: Boolean = false,
    volumeOnly: Boolean = false,
    allowVolumeCollapse: Boolean = false
) {
    val context = LocalContext.current
    var volume by rememberVolume()
    val max = volume.second.coerceAtLeast(1)
    val eq by MusicAudioEffects.eqSupported.collectAsState()
    val spatial by MusicAudioEffects.surroundSupported.collectAsState()
    val ink = if (ambient) Color.White else TextPrimary
    val tint = if (ambient) LocalPlayerTint.current else AccentContent
    val glass = !Appearance.isLegacy && !Appearance.isMinimal
    val motion = Appearance.animationsEnabled
    val shape = RoundedCornerShape(if (Appearance.isLegacy) 5.dp else 12.dp)
    var mode by remember(volumeOnly) { mutableStateOf(AudioMode.Volume) }
    // Radio and podcast controls have no mode buttons to reopen a hidden slider.
    val canCollapse = allowVolumeCollapse && !volumeOnly
    var volumeHidden by remember(canCollapse) { mutableStateOf(false) }
    val sliderVisible = !volumeHidden || mode != AudioMode.Volume
    var touching by remember { mutableStateOf(false) }
    var activity by remember { mutableIntStateOf(0) }
    LaunchedEffect(mode, activity, touching) {
        if (!touching && mode != AudioMode.Volume) {
            delay(3_500)
            if (!touching) mode = AudioMode.Volume
        }
    }

    val surround = MusicPreferences.surroundEnabled && MusicPreferences.surroundStrength > 0f
    val value = when (mode) {
        AudioMode.Volume -> volume.first.toFloat()
        AudioMode.Bass -> MusicPreferences.extraBassLevel
        AudioMode.Surround -> if (surround) MusicPreferences.surroundStrength else 0f
        AudioMode.Crossfade -> MusicPreferences.crossfadeSeconds.toFloat()
    }
    val limit = when (mode) {
        AudioMode.Volume -> max.toFloat()
        AudioMode.Crossfade -> 12f
        else -> 1f
    }
    val fraction = (value / limit).coerceIn(0f, 1f)
    val valueText = when {
        mode == AudioMode.Crossfade -> "${value.toInt()} s"
        mode != AudioMode.Volume && value == 0f -> "Off"
        mode == AudioMode.Bass && MusicPreferences.bassMode == com.example.data.model.BassMode.CLEAR_VOCALS ->
            // This saved curve cuts the low shelf. Keep it until a manual change.
            String.format(java.util.Locale.getDefault(), "−%.1f dB", 2f * value)
        fraction > 0f && fraction < .005f -> "<1%"
        else -> "${(fraction * 100).roundToInt()}%"
    }
    fun stepVolume(direction: Int) {
        MusicDeviceAudio.stepMediaVolume(context, direction)
        volume = MusicDeviceAudio.mediaVolume(context)
    }
    fun change(raw: Float) {
        if (!touching && mode != AudioMode.Volume) activity++
        when (mode) {
            AudioMode.Volume -> {
                MusicDeviceAudio.setMediaVolume(context, raw.roundToInt())
                volume = MusicDeviceAudio.mediaVolume(context)
            }
            AudioMode.Bass -> MusicPreferences.setExtraBass(raw)
            AudioMode.Surround -> MusicPreferences.setSpatialLevel(raw)
            AudioMode.Crossfade -> if (raw.roundToInt() != MusicPreferences.crossfadeSeconds)
                MusicPreferences.updateCrossfadeSeconds(raw.roundToInt())
        }
    }
    val thumbScale by animateFloatAsState(if (touching) 1.23f else 1f,
        tween(if (!motion) 0 else if (touching) 90 else 170), label = "adjustment thumb")

    Column(Modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = sliderVisible,
            enter = if (motion) expandVertically(tween(180), expandFrom = Alignment.Bottom) +
                fadeIn(tween(130)) else EnterTransition.None,
            exit = if (motion) shrinkVertically(tween(160), shrinkTowards = Alignment.Bottom) +
                fadeOut(tween(100)) else ExitTransition.None
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                when (mode) {
                    AudioMode.Volume -> IconButton({ stepVolume(-1) }, enabled = sliderVisible && !touching) {
                        Icon(Icons.Filled.Remove, "Volume down", Modifier.size(19.dp), tint = ink)
                    }
                    AudioMode.Surround -> IconButton({
                        change(if (surround) 0f else MusicPreferences.surroundStrength.takeIf { it > 0f } ?: .6f)
                    }, enabled = sliderVisible && !touching) {
                        Icon(Icons.Filled.PowerSettingsNew, if (surround) "Disable surround" else "Enable surround",
                            Modifier.size(20.dp), tint = if (surround) tint else ink)
                    }
                    else -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { AudioModeIcon(mode, tint) }
                }
                // Keep Material's keyboard, TalkBack, drag and tap handling. Paint a continuous rail
                // in place of the standard segmented track, ticks and vertical thumb.
                Slider(
                    value = value, onValueChange = { change(it) }, valueRange = 0f..limit,
                    enabled = sliderVisible,
                    steps = (limit.toInt() - 1).coerceAtLeast(0),
                    onValueChangeFinished = { activity++ },
                    modifier = Modifier.weight(1f).height(48.dp)
                        .semantics { contentDescription = mode.title; stateDescription = valueText }
                        .pointerInput(Unit) {
                            try {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    touching = true
                                    do {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                    } while (event.changes.any { it.pressed })
                                    touching = false
                                    activity++
                                }
                            } finally { touching = false }
                        }
                        .drawWithContent {
                            val inset = 6.dp.toPx().coerceAtMost(size.width / 2f)
                            val start = Offset(inset, center.y)
                            val end = Offset(size.width - inset, center.y)
                            val rtl = layoutDirection == LayoutDirection.Rtl
                            val thumb = androidx.compose.ui.geometry.lerp(start, end, if (rtl) 1f - fraction else fraction)
                            val width = 4.dp.toPx()
                            drawLine(ink.copy(alpha = .24f), start, end, width, StrokeCap.Round)
                            drawLine(tint, if (rtl) end else start, thumb, width, StrokeCap.Round)
                            musicThumb(thumb, tint, 6.5.dp.toPx() * thumbScale, glass)
                        }
                )
                Text(valueText, modifier = Modifier.widthIn(min = 44.dp), color = ink, fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1)
                if (mode == AudioMode.Volume) {
                    IconButton({ stepVolume(1) }, enabled = sliderVisible && !touching) {
                        Icon(Icons.Filled.Add, "Volume up", Modifier.size(19.dp), tint = ink)
                    }
                } else {
                    IconButton({ mode = AudioMode.Volume }, enabled = sliderVisible && !touching) {
                        Icon(Icons.Filled.Close, "Return to volume", Modifier.size(17.dp), tint = ink)
                    }
                }
            }
        }
        if (!volumeOnly) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                AudioMode.entries.forEach { option ->
                    val togglesVolume = canCollapse && option == AudioMode.Volume
                    val selected = sliderVisible && mode == option
                    val available = when (option) {
                        AudioMode.Bass -> eq
                        AudioMode.Surround -> spatial
                        else -> true
                    }
                    val color by animateColorAsState(
                        if (selected) tint else ink.copy(alpha = if (available) .72f else .35f),
                        tween(if (motion) 150 else 0), label = "audio mode"
                    )
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(shape)
                            .background(color.copy(alpha = if (selected) .15f else 0f))
                            .semantics {
                                if (togglesVolume) stateDescription = if (selected) "Expanded" else "Collapsed"
                            }
                            .selectable(
                                selected, enabled = available && !touching,
                                role = if (togglesVolume) Role.Button else Role.RadioButton
                            ) {
                                if (!touching) {
                                    volumeHidden = togglesVolume && selected
                                    mode = option
                                    activity++
                                }
                            }
                            .heightIn(min = 52.dp).padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                    ) {
                        AudioModeIcon(option, color)
                        Text(option.title, color = color, fontSize = 11.sp, lineHeight = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
