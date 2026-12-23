package com.example.ui.screens

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.dp
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer

internal suspend fun PointerInputScope.playbackGestures(player: ExoPlayer, onTap: (Offset) -> Unit, onDoubleTap: (Offset) -> Unit) {
    var previous: Float? = null
    detectTapGestures(onTap = onTap, onDoubleTap = onDoubleTap,
        onLongPress = {
            previous = player.playbackParameters.speed
            player.setPlaybackSpeed(2f)
        },
        onPress = {
            try { tryAwaitRelease() } finally {
                previous?.let(player::setPlaybackSpeed)
                previous = null
            }
        })
}

/**
 * YouTube-style progressive tapping.
 *
 * A tap sequence keeps its own counter: every tap after the first seeks another
 * five seconds in the same direction and the HUD reports the accumulated amount
 * (5, 10, 15 … capped at 90). Changing side starts a fresh count, so an earlier
 * rewind is never double-counted. A single tap still only toggles the controls,
 * and a 500 ms hold keeps the existing 2x speed gesture.
 */
internal suspend fun PointerInputScope.progressiveTapGestures(
    player: ExoPlayer,
    onSingleTap: (Offset) -> Unit,
    onCenterDoubleTap: () -> Unit,
    onSeekStep: (left: Boolean, accumulatedSeconds: Int) -> Unit
) {
    var streak = 0
    var accumulated = 0
    var lastLeft: Boolean? = null
    var lastTapAt = 0L
    var previousSpeed: Float? = null
    detectTapGestures(
        // onDoubleTap is deliberately absent: every tap must be reported immediately so
        // the third, fourth … tap can extend the same gesture. A double-tap handler would
        // consume only pairs and make the 5/10/15 second ladder impossible.
        onTap = { offset ->
            val now = System.currentTimeMillis()
            if (now - lastTapAt > 420L) {
                streak = 0
                accumulated = 0
                lastLeft = null
            }
            lastTapAt = now
            streak++
            if (streak == 1) {
                onSingleTap(offset)
            } else {
                val left = offset.x < size.width * 0.35f
                val right = offset.x > size.width * 0.65f
                if (!left && !right) {
                    if (streak == 2) onCenterDoubleTap()
                } else {
                    accumulated = if (lastLeft == null || lastLeft == left) accumulated + 5 else 5
                    lastLeft = left
                    onSeekStep(left, accumulated.coerceAtMost(90))
                }
            }
        },
        onLongPress = {
            previousSpeed = player.playbackParameters.speed
            player.setPlaybackSpeed(2f)
        },
        onPress = {
            try { tryAwaitRelease() } finally {
                previousSpeed?.let(player::setPlaybackSpeed)
                previousSpeed = null
            }
        }
    )
}

/** Groups from the prepared media item, including adaptive stream audio and embedded captions. */
@Composable
internal fun StreamTracks(
    player: ExoPlayer, type: Int, onSelect: (String?) -> Unit = {},
    localAudioLabels: Map<Int, String> = emptyMap(),
    castleAudio: com.example.data.castle.CastleAudio? = null
) {
    var tracks by remember(player) { mutableStateOf(player.currentTracks) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(current: Tracks) { tracks = current }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val groups = tracks.groups.filter { it.type == type }
    if (groups.isEmpty()) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        groups.forEachIndexed { groupIndex, group ->
            items(group.length) { index ->
                val format = group.getTrackFormat(index)
                if (!group.isTrackSupported(index) || format.id?.startsWith("cv-sub-") == true) return@items
                // Castle source changes go through the resolver. Keep alternate channel layouts
                // for the active language accessible without a competing language selector.
                if (castleAudio != null && !group.isTrackSelected(index)) {
                    val tag = com.example.data.castle.audioTag(format.language)
                        ?: com.example.data.castle.audioTag(format.label)
                    if (tag == null || tag != castleAudio.language) return@items
                }
                // MergingMediaSource prefixes each child group ID with its source number.
                val child = group.mediaTrackGroup.id.substringBefore(':').toIntOrNull()
                val localName = child?.let { localAudioLabels[it] }
                val language = format.language?.takeUnless { it == "und" }
                    ?: com.example.util.SubtitlePreference.languageTag(localName)
                val number = groups.take(groupIndex).sumOf { it.length } + index + 1
                val label = format.label?.takeIf { it.isNotBlank() }
                    ?: language?.let { java.util.Locale.forLanguageTag(it).displayLanguage }?.takeIf { it.isNotBlank() }
                    ?: (if (type == C.TRACK_TYPE_AUDIO) "Audio" else "Captions") + " $number"
                FilterChip(selected = group.isTrackSelected(index), onClick = {
                    onSelect(language)
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(type, false)
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index)).build()
                }, label = { Text(label) })
            }
        }
    }
}
