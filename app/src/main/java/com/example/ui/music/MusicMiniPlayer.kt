package com.example.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.music.MusicPlayerController
import com.example.ui.glass.CineBackdrop
import com.example.ui.glass.CineGlassHighlight
import com.example.ui.glass.CineGlassShadow
import com.example.ui.glass.LocalGlassBackdrop
import com.example.ui.glass.LocalGlassTier
import com.example.ui.glass.drawCineGlass
import com.example.ui.theme.Appearance
import com.example.ui.theme.BrandMusicGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/** Compact transport with direct drag expansion and swipe-down hiding while playback continues. */
@Composable
fun MusicMiniPlayer(
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: CineBackdrop = LocalGlassBackdrop.current
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val track by MusicPlayerController.currentTrack.collectAsState()
    val isPlaying by MusicPlayerController.isPlaying.collectAsState()
    val isBuffering by MusicPlayerController.isBuffering.collectAsState()
    val positionMs by MusicPlayerController.positionMs.collectAsState()
    val durationMs by MusicPlayerController.durationMs.collectAsState()
    val statusText by MusicPlayerController.playbackStatusText.collectAsState()
    val error by MusicPlayerController.errorMessage.collectAsState()

    val current = track ?: return
    val isRadio = current.isRadioStream
    val progress = if (!isRadio && durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val flatStyle = Appearance.isMinimal || Appearance.isLegacy
    val shape = if (Appearance.isLegacy) RoundedCornerShape(8.dp) else RoundedCornerShape(if (flatStyle) 12.dp else 17.dp)
    val dark = Appearance.resolvedDark
    val palette = Appearance.palette
    val tier = LocalGlassTier.current
    val tintColor = if (dark) Color(0xFF14151D).copy(alpha = 0.68f) else Color.White.copy(alpha = 0.78f)
    val narrow = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 365
    val dragThresholdPx = with(density) { 42.dp.toPx() }
    val maxDragPx = with(density) { 148.dp.toPx() }
    val drag = rememberMusicDrag()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (narrow) 9.dp else 14.dp)
            .heightIn(min = 64.dp)
            .graphicsLayer { translationY = drag.distance }
            .then(
                if (flatStyle) {
                    Modifier
                        .clip(shape)
                        .background(palette.surfaceElevated)
                        .border(0.75.dp, palette.outline, shape)
                } else {
                    Modifier.drawCineGlass(
                        backdrop = backdrop,
                        shape = { shape },
                        tier = tier,
                        effects = { d ->
                            with(d) {
                                blurRadiusPx = 10.dp.toPx()
                                refractionHeightPx = 12.dp.toPx()
                                refractionAmountPx = 6.dp.toPx()
                                depthEffect = true
                                magnification = 0.03f
                                saturation = 1.08f
                            }
                        },
                        highlight = {
                            CineGlassHighlight(
                                width = 0.85.dp,
                                blurRadius = 0.4.dp,
                                alpha = if (dark) 0.48f else 0.70f,
                                color = Color.White.copy(alpha = if (dark) 0.24f else 0.50f),
                                angleDegrees = 90f,
                                falloff = 1.8f
                            )
                        },
                        shadow = {
                            CineGlassShadow(
                                radius = 8.dp,
                                offset = DpOffset(0.dp, 2.dp),
                                color = Color.Black.copy(alpha = if (dark) 0.28f else 0.12f)
                            )
                        },
                        onDrawSurface = { drawRect(tintColor) },
                        fallbackSurfaceColor = palette.surfaceElevated.copy(alpha = 0.94f),
                        fallbackBorderColor = palette.outline
                    )
                }
            )
            .clip(shape)
            .pointerInput(dragThresholdPx) {
                detectVerticalDragGestures(
                    onVerticalDrag = { change, delta ->
                        change.consume()
                        drag.move((drag.distance + delta).coerceIn(-maxDragPx, maxDragPx))
                    },
                    onDragCancel = { drag.settle() },
                    onDragEnd = {
                        when {
                            drag.distance < -dragThresholdPx -> onExpand()
                            drag.distance > dragThresholdPx -> MusicPlayerController.setMiniPlayerHidden(true)
                        }
                        drag.settle()
                    }
                )
            }
            .clickable(onClick = onExpand)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth().heightIn(min = 64.dp)
                .padding(start = 9.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MusicArtwork(
                url = current.artworkUrl,
                fallbackLabel = current.title,
                size = if (narrow) 42.dp else 46.dp,
                shape = musicRowShape,
                isRadio = isRadio
            )
            Spacer(Modifier.width(if (narrow) 8.dp else 10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = current.title,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (isRadio) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(BrandMusicGreen)
                        )
                    }
                    Text(
                        text = when {
                            error != null -> error ?: "Playback error"
                            statusText.isNotBlank() -> statusText
                            isRadio -> "LIVE · ${current.artist}"
                            else -> current.artist
                        },
                        color = if (error != null) Color(0xFFEF6B6B) else TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val isPodcast = current.isPodcast
            MusicTransportButton(
                when { isPodcast -> "Back 10 seconds"; isRadio -> "Previous station"; else -> "Previous track" },
                if (narrow) 40.dp else 44.dp, 24.dp, TextPrimary, {
                    when {
                        isPodcast -> MusicPlayerController.seekBy(-10_000L)
                        isRadio -> MusicPlayerController.skipPreviousStation(context)
                        else -> MusicPlayerController.skipPrevious(context)
                    }
                }, icon = if (isPodcast) Icons.Filled.Replay10 else Icons.Filled.SkipPrevious
            )
            MusicTransportButton(
                when { error != null -> "Retry"; isPlaying -> "Pause"; else -> "Play" },
                48.dp, 24.dp, TextPrimary, {
                    if (error != null) MusicPlayerController.retryCurrent(context)
                    else MusicPlayerController.togglePlayPause(context)
                }, playing = isPlaying, loading = isBuffering, background = TextPrimary.copy(alpha = .1f)
            )
            MusicTransportButton(
                when { isPodcast -> "Forward 30 seconds"; isRadio -> "Next station"; else -> "Next track" },
                if (narrow) 40.dp else 44.dp, 24.dp, TextPrimary, {
                    when {
                        isPodcast -> MusicPlayerController.seekBy(30_000L)
                        isRadio -> MusicPlayerController.skipNextStation(context)
                        else -> MusicPlayerController.skipNext(context)
                    }
                }, icon = if (isPodcast) Icons.Filled.Forward30 else Icons.Filled.SkipNext
            )
        }

        // Thin clipped progress line strictly along bottom edge for finite tracks only.
        if (!isRadio && durationMs > 0L) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(palette.outline.copy(alpha = 0.25f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress)
                        .background(BrandMusicGreen)
                )
            }
        }
    }
}
