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
internal fun StreamTracks(player: ExoPlayer, type: Int, onSelect: (String?) -> Unit = {}) {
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
        groups.forEach { group ->
            items(group.length) { index ->
                val format = group.getTrackFormat(index)
                if (!group.isTrackSupported(index) || format.id?.startsWith("cv-sub-") == true) return@items
                val language = format.language
                val label = format.label ?: language?.let { java.util.Locale.forLanguageTag(it).displayLanguage }
                    ?: (if (type == C.TRACK_TYPE_AUDIO) "Audio" else "Captions") + " ${index + 1}"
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
