package com.example.ui.music

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.MusicTrack
import com.example.music.MusicCacheManager
import com.example.ui.theme.Appearance
import com.example.ui.theme.BrandMusicGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * Smooth continuous super-ellipse (squircle) matching the owner's uploaded
 * full-player artwork preference — softer than a circle, cleaner than a plain rounded rect.
 */
fun SquircleShape(power: Float = 3.2f, steps: Int = 72): GenericShape = GenericShape { size, _ ->
    val rx = size.width / 2f
    val ry = size.height / 2f
    val cx = rx
    val cy = ry
    val exp = 2f / power.coerceIn(2f, 8f)
    for (i in 0..steps) {
        val theta = (2.0 * PI * i) / steps
        val ct = cos(theta).toFloat()
        val st = sin(theta).toFloat()
        val x = cx + sign(ct) * abs(ct).pow(exp) * rx
        val y = cy + sign(st) * abs(st).pow(exp) * ry
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

fun formatMusicDuration(seconds: Long): String {
    if (seconds <= 0L) return ""
    val m = seconds / 60L
    val s = seconds % 60L
    return String.format(Locale.US, "%d:%02d", m, s)
}

fun formatMusicMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val m = totalSec / 60L
    val s = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", m, s)
}

/** Keeps unit attached to number with non-breaking space so `MB/s` never wraps mid-unit. */
fun formatCompactBytes(bytes: Long): String {
    if (bytes <= 0L) return "0\u00A0B"
    return when {
        bytes >= 1_073_741_824L -> String.format(Locale.US, "%.1f\u00A0GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> String.format(Locale.US, "%.1f\u00A0MB", bytes / 1_048_576.0)
        bytes >= 1024L -> String.format(Locale.US, "%.0f\u00A0KB", bytes / 1024.0)
        else -> "$bytes\u00A0B"
    }
}

fun formatSpeedCompact(bytesPerSec: Long): String = "${formatCompactBytes(bytesPerSec)}/s"

internal val musicRowShape: RoundedCornerShape
    get() = RoundedCornerShape(if (Appearance.isLegacy) 4.dp else 8.dp)

@Composable
fun MusicArtwork(
    url: String,
    fallbackLabel: String,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    isRadio: Boolean = false,
    fill: Boolean = false,
    contentScale: ContentScale = ContentScale.Crop,
    showBackground: Boolean = true,
    targetPx: Int? = null
) {
    val palette = Appearance.palette
    val context = LocalContext.current
    // Ordered candidates: highest genuine resolution first, lower-res & scheme fallbacks next.
    val candidates = remember(url, isRadio) { MusicArtworkUrls.playbackCandidates(url, isRadio = isRadio) }
    var attempt by remember(candidates) { mutableIntStateOf(0) }
    val showPlaceholder = attempt >= candidates.size
    Box(
        modifier = modifier
            .then(if (fill) Modifier else Modifier.size(size))
            .clip(shape)
            .background(
                if (showBackground || showPlaceholder) palette.surfaceElevated else Color.Transparent
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!showPlaceholder) {
            val current = candidates[attempt]
            val isLocal = MusicArtworkUrls.isLocalUri(current)
            val dataModel: Any = when {
                current.startsWith("file://") -> Uri.parse(current).path?.let { java.io.File(it) } ?: current
                current.startsWith("content://") || current.startsWith("android.resource://") -> Uri.parse(current)
                else -> current
            }
            val px = targetPx ?: MusicArtworkUrls.tierPxForDp(size.value, fill)
            val smartCrop = !isRadio && contentScale == ContentScale.Crop
            val cacheSuffix = if (smartCrop) "_${px}_sc" else "_$px"
            val req = ImageRequest.Builder(context)
                .data(dataModel)
                .size(px)
                .apply { if (smartCrop) transformations(SmartLetterboxCropTransformation) }
                .memoryCacheKey("music_${current}$cacheSuffix")
                .diskCacheKey(if (isLocal) null else "music_${current}_$px")
                .crossfade(false)
                .build()
            AsyncImage(
                model = req,
                imageLoader = MusicCacheManager.musicImageLoader(context),
                contentDescription = "Artwork for $fallbackLabel",
                contentScale = contentScale,
                onError = { attempt += 1 },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Deliberate icon placeholder only when no genuine artwork exists or all candidates failed.
            Icon(
                imageVector = if (isRadio) Icons.Filled.Radio else Icons.Filled.MusicNote,
                contentDescription = null,
                tint = TextSecondary.copy(alpha = 0.72f),
                modifier = Modifier.size((size * 0.42f).coerceIn(18.dp, 48.dp))
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MusicSongRow(
    track: MusicTrack,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isDownloaded: Boolean = false,
    leadingIndex: Int? = null,
    onPlay: () -> Unit,
    onMore: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onPlay,
                onLongClick = onLongClick ?: onMore
            )
            .padding(start = 16.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
            .semantics {
                contentDescription = buildString {
                    append(track.title)
                    if (track.artist.isNotBlank()) append(", ${track.artist}")
                    if (isCurrent) append(if (isPlaying) ", playing" else ", paused")
                    if (isDownloaded) append(", downloaded")
                }
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIndex != null) {
            Box(
                modifier = Modifier.width(34.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (isCurrent) {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = BrandMusicGreen,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text(
                        text = leadingIndex.toString(),
                        color = TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        } else {
            Box(contentAlignment = Alignment.Center) {
                MusicArtwork(
                    url = track.artworkUrl,
                    fallbackLabel = track.title,
                    size = 46.dp,
                    shape = musicRowShape,
                    isRadio = track.isRadioStream
                )
                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(musicRowShape)
                            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = null,
                            tint = BrandMusicGreen,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = track.title,
                color = if (isCurrent) BrandMusicGreen else TextPrimary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isDownloaded) {
                    Icon(
                        imageVector = Icons.Filled.DownloadDone,
                        contentDescription = "Offline",
                        tint = BrandMusicGreen,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Text(
                    text = track.artist,
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        val dur = formatMusicDuration(track.durationSec)
        if (dur.isNotEmpty()) {
            Text(
                text = dur,
                color = TextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 6.dp, end = 2.dp)
            )
        }

        IconButton(
            onClick = onMore,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.MoreHoriz,
                contentDescription = "More options for ${track.title}",
                tint = TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
