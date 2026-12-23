package com.example.ui.screens

import com.example.ui.theme.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.SpeakerGroup
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.ui.components.liquidGlass
import com.example.ui.theme.CinematicRed
import com.example.ui.theme.GlassHighlight
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.SurroundAudioProcessor
import com.example.util.SurroundMode

private val speedOptions = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private val subtitleColors = listOf(
    "White" to 0xFFFFFFFF.toInt(),
    "Warm" to 0xFFFFE082.toInt(),
    "Cyan" to 0xFFB2EBF2.toInt(),
    "Green" to 0xFFC5E1A5.toInt()
)

/** The four fixed categories of the in-player control sheet. */
internal enum class PlayerTab(val label: String, val icon: ImageVector) {
    PLAYBACK("Playback", Icons.Filled.PlayCircle),
    VIDEO("Video", Icons.Filled.Videocam),
    AUDIO("Audio", Icons.Filled.GraphicEq),
    SUBTITLES("Subtitles", Icons.Filled.Subtitles)
}

/**
 * The single advanced control surface shared by every provider and by offline playback.
 *
 * Controls are grouped into four fixed categories that sit directly under the title. The category
 * row itself never scrolls; only the selected category's content does. Switching categories is pure
 * Compose state, so it never recreates the player, never flushes the audio sink and never interrupts
 * playback.
 *
 * Each category receives its provider-specific controls through the `extra*` slots, so the same sheet
 * works for streaming, downloaded and live playback.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun UniversalPlayerSheet(
    player: ExoPlayer,
    speed: Float,
    onSpeed: (Float) -> Unit,
    resizeMode: Int,
    onResizeMode: (Int) -> Unit,
    subtitleLanguages: List<String>,
    selectedSubtitleLanguage: String?,
    subtitlesOff: Boolean,
    onSelectSubtitle: (String?) -> Unit,
    onRetrySubtitles: () -> Unit,
    subtitleScale: Float,
    onSubtitleScale: (Float) -> Unit,
    subtitleColor: Int,
    onSubtitleColor: (Int) -> Unit,
    subtitleBackground: Float,
    onSubtitleBackground: (Float) -> Unit,
    subtitlePosition: Float,
    onSubtitlePosition: (Float) -> Unit,
    subtitleDelayMs: Int,
    onSubtitleDelay: (Int) -> Unit,
    onDismiss: () -> Unit,
    onEmbedded: (String?) -> Unit = {},
    onAutoSubtitle: (() -> Unit)? = null,
    captionFailed: Boolean = false,
    online: Boolean = true,
    showSpeed: Boolean = true,
    display: DisplayPreferences? = null,
    surround: SurroundAudioProcessor? = null,
    extraPlayback: @Composable () -> Unit = {},
    extraVideo: @Composable () -> Unit = {},
    localAudioLabels: Map<Int, String> = emptyMap(),
    castleAudio: com.example.data.castle.CastleAudio? = null,
    extraAudio: @Composable () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTabName by rememberSaveable { mutableStateOf(PlayerTab.PLAYBACK.name) }
    val tab = PlayerTab.entries.firstOrNull { it.name == selectedTabName } ?: PlayerTab.PLAYBACK
    // One scroll position per category so switching tabs does not jump.
    val scrollStates = remember { mutableMapOf<PlayerTab, LazyListState>() }
    val configuration = LocalConfiguration.current
    val contentMaxHeight = (configuration.screenHeightDp.dp * 0.55f)
        .coerceAtMost(520.dp)
        .coerceAtLeast(200.dp)
    // Decoded audio format for the "Audio format" card; reported channels feed the Native 5.1 check.
    val audioFormat = rememberAudioFormat(player)
    LaunchedEffect(audioFormat?.channelCount, display) {
        val channels = audioFormat?.channelCount ?: 0
        if (channels > 0) display?.lastSourceChannels = channels
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = ObsidianDark) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Playback settings", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            PlayerTabRow(selected = tab, onSelect = { selectedTabName = it.name })

            LazyColumn(
                modifier = Modifier.heightIn(max = contentMaxHeight),
                state = scrollStates.getOrPut(tab) { LazyListState() },
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (tab) {
                    PlayerTab.PLAYBACK -> {
                        item { extraPlayback() }
                        if (showSpeed) item {
                            Section("Speed")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                speedOptions.forEach { value ->
                                    FilterChip(
                                        selected = kotlin.math.abs(speed - value) < 0.01f,
                                        onClick = { onSpeed(value) },
                                        label = { Text(speedLabel(value), fontSize = 12.sp) }
                                    )
                                }
                            }
                            Text(
                                "Long-press anywhere on the video for temporary 2× playback.",
                                color = TextSecondary, fontSize = 11.sp
                            )
                        }
                    }

                    PlayerTab.VIDEO -> {
                        item { extraVideo() }
                        item {
                            Section("Aspect ratio")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "Fit" to AspectRatioFrameLayout.RESIZE_MODE_FIT,
                                    "Fill" to AspectRatioFrameLayout.RESIZE_MODE_FILL,
                                    "Zoom" to AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                ).forEach { (label, mode) ->
                                    FilterChip(
                                        selected = resizeMode == mode,
                                        onClick = { onResizeMode(mode) },
                                        label = { Text(label, fontSize = 12.sp) }
                                    )
                                }
                            }
                        }
                    }

                    PlayerTab.AUDIO -> {
                        if (online) item { extraAudio() }
                        item {
                            Section("Audio track")
                            StreamTracks(player, C.TRACK_TYPE_AUDIO, localAudioLabels = localAudioLabels, castleAudio = castleAudio)
                        }
                        if (display != null) {
                            item { AudioFormatCard(audioFormat) }
                            item { SurroundSettings(surround, display) }
                        }
                    }

                    PlayerTab.SUBTITLES -> {
                        item {
                            Section("Subtitles")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = subtitlesOff,
                                    onClick = { onSelectSubtitle(null) },
                                    label = { Text("Off", fontSize = 12.sp) }
                                )
                                onAutoSubtitle?.let { auto ->
                                    TextButton(onClick = auto) { Text("Auto") }
                                }
                                subtitleLanguages.distinct().forEach { language ->
                                    FilterChip(
                                        selected = !subtitlesOff && selectedSubtitleLanguage.equals(language, true),
                                        onClick = { onSelectSubtitle(language) },
                                        label = { Text(language, fontSize = 12.sp) }
                                    )
                                }
                            }
                            StreamTracks(player, C.TRACK_TYPE_TEXT, onEmbedded)
                            if (online && (subtitleLanguages.isEmpty() || captionFailed)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (captionFailed) "Could not read this caption file." else "No external captions reported.",
                                        color = Color(0xFFFBBF24), fontSize = 12.sp, modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = onRetrySubtitles) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, tint = CinematicRed, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Retry", color = AccentContent, fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        item {
                            Section("Subtitle appearance")
                            Stepper("Text size", subtitleScale, 0.75f, 1.75f, onSubtitleScale)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                subtitleColors.forEach { (name, value) ->
                                    FilterChip(
                                        selected = subtitleColor == value,
                                        onClick = { onSubtitleColor(value) },
                                        label = { Text(name, fontSize = 12.sp) }
                                    )
                                }
                            }
                            Stepper("Background", subtitleBackground, 0f, 0.8f, onSubtitleBackground)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Low" to 0.04f, "Middle" to 0.10f, "High" to 0.18f).forEach { (name, value) ->
                                    FilterChip(
                                        selected = kotlin.math.abs(subtitlePosition - value) < 0.001f,
                                        onClick = { onSubtitlePosition(value) },
                                        label = { Text(name, fontSize = 12.sp) }
                                    )
                                }
                            }
                        }

                        if (!subtitlesOff && selectedSubtitleLanguage != null) item {
                            Section("Subtitle timing")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = when {
                                        subtitleDelayMs == 0 -> "In sync"
                                        subtitleDelayMs > 0 -> "+${"%.2f".format(subtitleDelayMs / 1000f)}s"
                                        else -> "${"%.2f".format(subtitleDelayMs / 1000f)}s"
                                    },
                                    color = GlassHighlight,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { onSubtitleDelay(subtitleDelayMs - 250) }) { Text("−0.25s", fontSize = 12.sp) }
                                TextButton(onClick = { onSubtitleDelay(0) }) { Text("Reset", fontSize = 12.sp) }
                                TextButton(onClick = { onSubtitleDelay(subtitleDelayMs + 250) }) { Text("+0.25s", fontSize = 12.sp) }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

/** Fixed category row: never scrolls, always visible above the category content. */
@Composable
private fun PlayerTabRow(selected: PlayerTab, onSelect: (PlayerTab) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PlayerTab.entries.forEach { tab ->
            val isSelected = tab == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) Appearance.accentContainer else ObsidianCard.copy(alpha = 0.5f))
                    .border(
                        1.dp,
                        if (isSelected) AccentContent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.06f),
                        RoundedCornerShape(12.dp)
                    )
                    .clickable(role = Role.Tab) { onSelect(tab) }
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    tab.icon,
                    contentDescription = null,
                    tint = if (isSelected) AccentContent else TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    tab.label,
                    color = if (isSelected) TextPrimary else TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Read-only summary of the audio actually being decoded, plus what the active output route supports.
 * Both values come from Media3, never from a hardcoded table.
 */
@Composable
private fun AudioFormatCard(format: Format?) {
    val context = LocalContext.current
    val channels = format?.channelCount ?: 0
    val codec = audioCodecLabel(format?.codecs, format?.sampleMimeType)
    val layout = channelLabel(channels)
    val rate = format?.sampleRate?.takeIf { it > 0 }
    val outputMax = remember(context) {
        runCatching { androidx.media3.exoplayer.audio.AudioCapabilities.getCapabilities(context).maxChannelCount }
            .getOrDefault(2)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianCard.copy(alpha = 0.6f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Section("Audio format")
            InfoRow("Source", buildString {
                if (codec.isNotEmpty()) append(codec)
                if (layout.isNotEmpty()) {
                    if (isNotEmpty()) append(" • ")
                    append(layout)
                }
                if (rate != null) {
                    if (isNotEmpty()) append(" • ")
                    append(khzLabel(rate))
                }
            }.ifEmpty { "Not reported" })
            Spacer(Modifier.height(4.dp))
            InfoRow("Output route", "${channelLabel(outputMax).ifEmpty { "Device default" }} supported")
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(value, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

private fun selectedAudioFormat(tracks: Tracks): Format? {
    val group = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected } ?: return null
    for (index in 0 until group.length) {
        if (group.isTrackSupported(index)) return group.getTrackFormat(index)
    }
    return if (group.length > 0) group.getTrackFormat(0) else null
}

/** Tracks the currently decoded audio [Format] so the info card follows track changes. */
@Composable
private fun rememberAudioFormat(player: ExoPlayer): Format? {
    var tracks by remember(player) { mutableStateOf(player.currentTracks) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(newTracks: Tracks) {
                tracks = newTracks
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    return selectedAudioFormat(tracks) ?: player.audioFormat
}

private fun khzLabel(sampleRate: Int): String {
    val value = sampleRate / 1000f
    return if (value == value.toInt().toFloat()) "${value.toInt()} kHz" else "%.1f kHz".format(value)
}

private fun audioCodecLabel(codecs: String?, mime: String?): String {
    val c = codecs?.trim().orEmpty()
    if (c.isNotEmpty()) {
        val upper = c.uppercase()
        return when {
            upper.contains("HE-AAC") || upper.contains("HEAAC") -> "AAC (HE)"
            upper.contains("MP4A") || upper.contains("AAC") -> "AAC"
            upper.contains("EC-3") || upper.contains("EAC3") -> "Dolby Digital Plus"
            upper.contains("AC-3") || upper.contains("AC3") -> "Dolby Digital"
            upper.contains("OPUS") -> "Opus"
            upper.contains("VORBIS") -> "Vorbis"
            upper.contains("FLAC") -> "FLAC"
            upper.contains("MP3") -> "MP3"
            upper.contains("TRUEHD") -> "Dolby TrueHD"
            upper.contains("DTS") -> "DTS"
            else -> c
        }
    }
    val m = mime?.lowercase().orEmpty()
    return when {
        m.startsWith("audio/mp4a") -> "AAC"
        m == "audio/ac3" -> "Dolby Digital"
        m == "audio/eac3" || m == "audio/eac3-joc" -> "Dolby Digital Plus"
        m.startsWith("audio/opus") -> "Opus"
        m.startsWith("audio/vorbis") -> "Vorbis"
        m.startsWith("audio/flac") -> "FLAC"
        m.startsWith("audio/mpeg") -> "MP3"
        m.startsWith("audio/raw") -> "PCM"
        m.startsWith("audio/") -> m.removePrefix("audio/").uppercase()
        else -> ""
    }
}

private fun channelLabel(count: Int): String = when (count) {
    0 -> ""
    1 -> "Mono 1.0"
    2 -> "Stereo 2.0"
    3 -> "2.1"
    4 -> "Quad 4.0"
    6 -> "5.1"
    8 -> "7.1"
    else -> "$count channels"
}

/** The four surround modes plus the Virtual 5.1 intensity slider. */
@Composable
private fun SurroundSettings(surround: SurroundAudioProcessor?, display: DisplayPreferences) {
    val context = LocalContext.current
    val selected = SurroundMode.fromKey(display.surroundMode)
    val sourceChannels = display.lastSourceChannels
    val outputMax = remember(context) {
        runCatching { androidx.media3.exoplayer.audio.AudioCapabilities.getCapabilities(context).maxChannelCount }
            .getOrDefault(2)
    }
    val nativeSupported = sourceChannels >= 6 && outputMax >= 6

    // Keep the live DSP stage in sync with the persisted preference.
    LaunchedEffect(surround, selected, display.surroundIntensity) {
        surround?.intensity = display.surroundIntensity / 100f
        surround?.mode = selected
    }

    Section("Surround sound")
    SurroundMode.entries.forEach { mode ->
        val enabled = mode != SurroundMode.NATIVE || nativeSupported
        SurroundModeCard(
            mode = mode,
            selected = selected == mode,
            enabled = enabled,
            onClick = { display.surroundMode = mode.name }
        )
    }
    if (selected == SurroundMode.VIRTUAL) {
        Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Surround intensity", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("${display.surroundIntensity}%", color = GlassHighlight, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = display.surroundIntensity / 100f,
            onValueChange = { display.surroundIntensity = (it * 100).toInt().coerceIn(0, 100) },
            valueRange = 0f..1f
        )
        Text("Recommended with headphones.", color = TextSecondary, fontSize = 11.sp)
    }
    TextButton(onClick = {
        display.surroundMode = SurroundMode.AUTO.name
        display.surroundIntensity = 60
    }) { Text("Reset to default", fontSize = 12.sp) }
}

@Composable
private fun SurroundModeCard(mode: SurroundMode, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val icon = when (mode) {
        SurroundMode.AUTO -> Icons.Filled.Tune
        SurroundMode.STEREO -> Icons.Filled.Speaker
        SurroundMode.NATIVE -> Icons.Filled.SpeakerGroup
        SurroundMode.VIRTUAL -> Icons.Filled.SurroundSound
    }
    val description = if (enabled) {
        mode.description
    } else {
        "Unavailable: the source and output route do not both report 6 channels."
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = when {
                !enabled -> ObsidianCard.copy(alpha = 0.3f)
                selected -> Appearance.accentContainer
                else -> ObsidianCard.copy(alpha = 0.55f)
            }
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected && enabled) GlassHighlight else TextSecondary.copy(alpha = if (enabled) 1f else 0.5f),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    mode.label,
                    color = if (enabled) TextPrimary else TextSecondary.copy(alpha = 0.6f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    description,
                    color = TextSecondary.copy(alpha = if (enabled) 0.9f else 0.6f),
                    fontSize = 11.sp
                )
            }
            if (selected && enabled) {
                Icon(Icons.Filled.RadioButtonChecked, contentDescription = null, tint = GlassHighlight, modifier = Modifier.size(18.dp))
            } else {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .border(1.5.dp, TextSecondary.copy(alpha = if (enabled) 0.65f else 0.3f), CircleShape)
                )
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
private fun Stepper(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    onChange: (Float) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { onChange((value - 0.125f).coerceAtLeast(min)) }) { Text("−", fontSize = 18.sp) }
            Text("${(value * 100).toInt()}%", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = { onChange((value + 0.125f).coerceAtMost(max)) }) { Text("+", fontSize = 18.sp) }
        }
    }
}

@Composable
fun FullScreenLockButton(
    locked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    seekOnly: Boolean = false
) {
    val scale by animateFloatAsState(
        targetValue = if (locked) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 560f),
        label = "full-lock-scale"
    )
    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .liquidGlass(
                radius = 19.dp,
                tint = if (locked) Color(0xFF0EA5E9) else Color.Black,
                alpha = if (locked) 0.6f else 0.32f,
                elevation = 4.dp
            )
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (locked) Icons.Filled.ScreenLockPortrait else Icons.Filled.LockOpen,
            contentDescription = if (locked) "Unlock player" else if (seekOnly) "Lock seeking" else "Lock all controls",
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun speedLabel(value: Float): String =
    if (value == value.toInt().toFloat()) "${value.toInt()}×" else "${value}×"

internal enum class PlayerLock { UNLOCKED, SEEK, FULL }

internal class DisplayPreferences(prefs: android.content.SharedPreferences) {
    var resize by mutableIntStateOf(prefs.getInt("resize", AspectRatioFrameLayout.RESIZE_MODE_FIT))
    var scale by mutableFloatStateOf(prefs.getFloat("scale", 1f))
    var color by mutableIntStateOf(prefs.getInt("color", android.graphics.Color.WHITE))
    var background by mutableFloatStateOf(prefs.getFloat("background", .35f))
    var position by mutableFloatStateOf(prefs.getFloat("position", .08f))
    var fullLock by mutableStateOf(prefs.getBoolean("full_lock", false))
    var decoder by mutableStateOf(prefs.getString("decoder", "Automatic") ?: "Automatic")

    /** [SurroundMode] name. Defaults to AUTO so existing users keep untouched audio. */
    var surroundMode by mutableStateOf(prefs.getString("surround_mode", SurroundMode.AUTO.name) ?: SurroundMode.AUTO.name)
    var surroundIntensity by mutableIntStateOf(prefs.getInt("surround_intensity", 60).coerceIn(0, 100))

    /** Channel count of the audio the current stream actually delivers (0 when unknown). */
    var lastSourceChannels by mutableIntStateOf(0)
}

@Composable
internal fun rememberDisplayPreferences(): DisplayPreferences {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("player_display", 0) }
    val options = remember(prefs) { DisplayPreferences(prefs) }
    LaunchedEffect(
        options.resize, options.scale, options.color, options.background, options.position,
        options.fullLock, options.decoder, options.surroundMode, options.surroundIntensity
    ) {
        prefs.edit().putInt("resize", options.resize).putFloat("scale", options.scale).putInt("color", options.color)
            .putFloat("background", options.background).putFloat("position", options.position)
            .putBoolean("full_lock", options.fullLock).putString("decoder", options.decoder)
            .putString("surround_mode", options.surroundMode)
            .putInt("surround_intensity", options.surroundIntensity).apply()
    }
    return options
}

/**
 * Renderers factory with the optional surround DSP stage installed.
 *
 * The processor is inserted through [DefaultAudioSink.DefaultAudioProcessorChain] so Media3's own
 * silence-skipping and speed/pitch processors keep running after it. When [surround] is null the
 * default Media3 sink is used unchanged.
 */
internal fun renderers(
    context: android.content.Context,
    decoder: String,
    surround: SurroundAudioProcessor? = null
): DefaultRenderersFactory = object : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: android.content.Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        val builder = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
        if (surround != null) {
            builder.setAudioProcessorChain(
                DefaultAudioSink.DefaultAudioProcessorChain(
                    arrayOf<AudioProcessor>(surround),
                    SilenceSkippingAudioProcessor(),
                    SonicAudioProcessor()
                )
            )
        }
        return builder.build()
    }
}.apply {
    setEnableDecoderFallback(true)
    setMediaCodecSelector { mime, secure, tunnel ->
        val codecs = MediaCodecUtil.getDecoderInfos(mime, secure, tunnel)
        if (!mime.startsWith("video/")) codecs else when (decoder) {
            "Software" -> codecs.sortedByDescending { it.softwareOnly }
            "Hardware" -> codecs.sortedByDescending { it.hardwareAccelerated }
            else -> codecs
        }
    }
}

@Composable
internal fun PlaybackPreferences(options: DisplayPreferences) {
    Section("Lock button")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!options.fullLock, { options.fullLock = false }, { Text("Seek only") })
        FilterChip(options.fullLock, { options.fullLock = true }, { Text("Full lock") })
    }
    Section("Preferred decoder")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Automatic", "Hardware", "Software").forEach { mode ->
            FilterChip(options.decoder == mode, { options.decoder = mode }, { Text(mode) })
        }
    }
    Text(
        "Changing the decoder applies from the next video you open.",
        color = TextSecondary, fontSize = 11.sp
    )
}

@Composable
internal fun PlayerLockControl(lock: PlayerLock, preferFull: Boolean, modifier: Modifier, change: (PlayerLock) -> Unit) {
    val focus = remember { FocusRequester() }
    FullScreenLockButton(
        locked = lock != PlayerLock.UNLOCKED,
        seekOnly = !preferFull,
        modifier = modifier.focusRequester(focus),
        onToggle = {
            change(if (lock != PlayerLock.UNLOCKED) PlayerLock.UNLOCKED else if (preferFull) PlayerLock.FULL else PlayerLock.SEEK)
        }
    )
    LaunchedEffect(lock) { if (lock == PlayerLock.FULL) focus.requestFocus() }
}

@Composable
private fun <T> OptionRow(label: String, options: List<T>, current: T?, name: (T) -> String, select: (T) -> Unit) {
    if (options.isEmpty()) return
    Section(label)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options) { item -> FilterChip(item == current, { select(item) }, { Text(name(item)) }) }
    }
}

/**
 * Playback category for streaming: lock preference, decoder, casting and, for series, the
 * season/episode controls that belong to the current playback session.
 */
@Composable
internal fun PlayerPlaybackSettings(
    vm: com.example.ui.viewmodel.MovieViewModel,
    subject: com.example.data.model.MovieSubject,
    casting: Boolean,
    display: DisplayPreferences,
    close: () -> Unit
) {
    PlaybackPreferences(display)
    if (subject.isTvShow) {
        OptionRow("Season", vm.seasonsList, vm.selectedSeason, { it.toString() }, vm::loadEpisodesForSeason)
        var query by remember { mutableStateOf("") }
        com.example.ui.components.EpisodeSearchField(query, { query = it })
        OptionRow(
            "Episode",
            com.example.util.EpisodeSearch.filter(vm.episodesList, query),
            vm.currentEpisode,
            { it.episodeNumber.toString() }
        ) {
            close()
            vm.selectEpisode(it)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (casting) "Casting" else "Cast to TV", color = TextPrimary)
        AndroidView(factory = { ctx ->
            val themed = android.view.ContextThemeWrapper(ctx, androidx.appcompat.R.style.Theme_AppCompat)
            androidx.mediarouter.app.MediaRouteButton(themed).apply {
                com.google.android.gms.cast.framework.CastButtonFactory.setUpMediaRouteButton(themed, this)
            }
        }, modifier = Modifier.size(48.dp))
    }
}

/** Video category for streaming: the qualities the provider actually reported for this stream. */
@Composable
internal fun PlayerVideoSettings(
    vm: com.example.ui.viewmodel.MovieViewModel,
    info: com.example.data.model.PlayInfo
) {
    val qualities = info.streamList.distinctBy { it.quality }
    OptionRow("Video quality", qualities, vm.selectedStream, { it.quality }) {
        vm.selectedStream = it
        vm.setDefaultStreamQualityPref(it.quality)
    }
    if (qualities.size <= 1) {
        Text(
            "This link reports a single quality. Fit / Fill / Zoom below change how it is displayed.",
            color = TextSecondary, fontSize = 11.sp
        )
    }
}

/** Audio category for streaming: the provider's own audio/source list (originals, dubs, tracks). */
@Composable
internal fun PlayerAudioSettings(
    vm: com.example.ui.viewmodel.MovieViewModel,
    subject: com.example.data.model.MovieSubject,
    livePositionMs: () -> Long = { vm.playbackProgressMs },
    activeResource: com.example.data.model.ResourceDetector? = vm.selectedResource,
    close: () -> Unit
) {
    OptionRow("Audio / source", (vm.originalSubjectDetail ?: subject).resourceDetectors, activeResource, { it.name }) {
        val pos = livePositionMs()
        close()
        vm.selectLanguageResource(it, livePositionMs = pos)
    }
}

internal fun applySubtitleStyle(view: androidx.media3.ui.PlayerView, display: DisplayPreferences) {
    view.subtitleView?.apply {
        setStyle(androidx.media3.ui.CaptionStyleCompat(display.color, android.graphics.Color.argb((255 * display.background).toInt(), 0, 0, 0),
            android.graphics.Color.TRANSPARENT, androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE, android.graphics.Color.BLACK, null))
        setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16f * display.scale)
        setBottomPaddingFraction(display.position)
    }
}
