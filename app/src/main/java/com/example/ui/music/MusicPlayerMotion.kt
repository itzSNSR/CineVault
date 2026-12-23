package com.example.ui.music

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.MusicQueueItem
import com.example.data.model.MusicTrack
import com.example.music.BestPartResult
import com.example.music.MusicPlayerController
import com.example.ui.theme.Appearance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Direct manipulation while down, interruptible settling only after release. */
@Stable
internal class MusicDrag(private val scope: CoroutineScope) {
    var distance by mutableFloatStateOf(0f)
        private set
    private var springJob: Job? = null

    fun move(value: Float) {
        springJob?.cancel()
        springJob = null
        distance = value
    }

    fun settle() {
        springJob?.cancel()
        if (!Appearance.animationsEnabled || distance == 0f) {
            distance = 0f
            return
        }
        springJob = scope.launch {
            animate(distance, 0f, animationSpec = spring(dampingRatio = .86f, stiffness = 420f)) { value, _ ->
                distance = value
            }
        }
    }
}

@Composable
internal fun rememberMusicDrag(): MusicDrag {
    val scope = rememberCoroutineScope()
    return remember(scope) { MusicDrag(scope) }
}

@Composable
internal fun MusicTransportButton(
    description: String,
    touch: Dp,
    glyph: Dp,
    color: Color,
    onClick: () -> Unit,
    playing: Boolean? = null,
    loading: Boolean = false,
    background: Color = Color.Transparent,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val motion = Appearance.animationsEnabled
    val press by animateFloatAsState(if (pressed && motion) .91f else 1f,
        if (motion) spring(dampingRatio = .75f, stiffness = 720f) else snap(), label = "transport press")
    val progress by animateFloatAsState(if (playing == true) 1f else 0f,
        if (motion) spring(dampingRatio = .9f, stiffness = 550f) else snap(), label = "play to pause")
    Box(
        Modifier.size(touch).semantics { contentDescription = description }
            .clickable(source, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(touch * .9f).graphicsLayer { scaleX = press; scaleY = press }
                .background(background, if (Appearance.isLegacy) RoundedCornerShape(8.dp) else CircleShape),
            contentAlignment = Alignment.Center
        ) {
            when {
                loading -> CircularProgressIndicator(Modifier.size(glyph * .62f), color, strokeWidth = 2.dp)
                icon != null -> Icon(icon, null, Modifier.size(glyph), tint = color)
                else -> Canvas(Modifier.size(glyph)) {
                    // Two halves of a triangle become two bars, with a small optical shift.
                    val p = progress.coerceIn(0f, 1f)
                    val u = size.minDimension / 24f
                    fun v(a: Float, b: Float) = (a + (b - a) * p) * u
                    val shape = Path().apply {
                        moveTo(v(6f, 5f), v(3.5f, 4f)); lineTo(v(13.5f, 9.5f), v(7.75f, 4f))
                        lineTo(v(13.5f, 9.5f), v(16.25f, 20f)); lineTo(v(6f, 5f), v(20.5f, 20f)); close()
                        moveTo(v(13.5f, 14.5f), v(7.75f, 4f)); lineTo(v(21f, 19f), v(12f, 4f))
                        lineTo(v(21f, 19f), v(12f, 20f)); lineTo(v(13.5f, 14.5f), v(16.25f, 20f)); close()
                    }
                    drawPath(shape, color)
                    drawPath(shape, color, style = Stroke(u, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
}

@Composable
internal fun MusicTransport(
    radio: Boolean, podcast: Boolean, playing: Boolean, loading: Boolean, retry: Boolean,
    previous: () -> Unit, toggle: () -> Unit, next: () -> Unit, compact: Boolean
) {
    val tint = LocalPlayerTint.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically) {
        MusicTransportButton(
            when { podcast -> "Back 10 seconds"; radio -> "Previous station"; else -> "Previous" },
            56.dp, if (podcast) 34.dp else 42.dp, Color.White,
            { if (podcast) MusicPlayerController.seekBy(-10_000L) else previous() },
            icon = if (podcast) Icons.Filled.Replay10 else Icons.Filled.SkipPrevious
        )
        MusicTransportButton(
            when { retry -> "Retry"; playing -> "Pause"; else -> "Play" },
            if (compact) 64.dp else 76.dp, if (compact) 32.dp else 38.dp, Color(0xFF111418),
            toggle, playing, loading, tint, if (retry) Icons.Filled.Refresh else null
        )
        MusicTransportButton(
            when { podcast -> "Forward 30 seconds"; radio -> "Next station"; else -> "Next" },
            56.dp, if (podcast) 34.dp else 42.dp, Color.White,
            { if (podcast) MusicPlayerController.seekBy(30_000L) else next() },
            icon = if (podcast) Icons.Filled.Forward30 else Icons.Filled.SkipNext
        )
    }
}

@Composable
internal fun MusicArtworkStack(
    track: MusicTrack, queue: List<MusicQueueItem>, index: Int, bestPart: BestPartResult?,
    onTap: () -> Unit, onLyrics: () -> Unit, onInfo: () -> Unit
) {
    val context = LocalContext.current
    val radio = track.isRadioStream
    val previous = if (radio || index <= 0) null else queue.getOrNull(index - 1)
    val next = if (radio || index < 0) null else queue.getOrNull(index + 1)
    val x = rememberMusicDrag()
    val y = rememberMusicDrag()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val motion = Appearance.animationsEnabled
    var lastIndex by remember { mutableIntStateOf(index) }
    var lastTrack by remember { mutableStateOf(track.stableKey) }
    LaunchedEffect(index, track.stableKey) {
        if (lastTrack != track.stableKey) {
            val step = (index - lastIndex).coerceIn(-1, 1)
            val inset = with(density) { 26.dp.toPx() }
            x.move(if (motion) step * inset else 0f)
            x.settle()
            y.move(0f)
        }
        lastIndex = index
        lastTrack = track.stableKey
    }
    val tap by rememberUpdatedState(onTap)
    val lyrics by rememberUpdatedState(onLyrics)
    val info by rememberUpdatedState(onInfo)
    val coverShape = RoundedCornerShape(when {
        Appearance.isLegacy -> 5.dp
        Appearance.isMinimal -> 11.dp
        else -> 18.dp
    })
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().clip(androidx.compose.ui.graphics.RectangleShape)
            .pointerInput(track.stableKey, index, previous?.occurrenceId, next?.occurrenceId) {
                val travel = minOf(144.dp.toPx(), size.width * .38f)
                val threshold = minOf(58.dp.toPx(), travel * .55f)
                val vertical = minOf(62.dp.toPx(), size.height * .34f)
                var horizontal: Boolean? = null
                try {
                    detectDragGestures(
                        onDragStart = { horizontal = null },
                        onDrag = { change, delta ->
                            change.consume()
                            if (horizontal == null) horizontal = abs(delta.x) > abs(delta.y)
                            if (horizontal == true) {
                                val candidate = x.distance + delta.x
                                val blocked = !radio && (if (candidate < 0) next == null else previous == null)
                                val limit = if (blocked) travel * .16f else travel
                                x.move(candidate.coerceIn(-limit, limit))
                            } else {
                                val up = if (radio || track.isPodcast) 0f else -travel
                                y.move((y.distance + delta.y).coerceIn(up, travel))
                            }
                        },
                        onDragCancel = { x.settle(); y.settle() },
                        onDragEnd = {
                            when {
                                horizontal == true && x.distance <= -threshold -> {
                                    if (radio) MusicPlayerController.skipNextStation(context)
                                    else next?.let { MusicPlayerController.jumpToQueueOccurrence(context, it.occurrenceId) }
                                }
                                horizontal == true && x.distance >= threshold -> {
                                    if (radio) MusicPlayerController.skipPreviousStation(context)
                                    else previous?.let { MusicPlayerController.jumpToQueueOccurrence(context, it.occurrenceId) }
                                }
                                horizontal == false && y.distance < -vertical -> lyrics()
                                horizontal == false && y.distance > vertical -> info()
                            }
                            x.settle(); y.settle()
                        }
                    )
                } finally { x.settle(); y.settle() }
            },
        contentAlignment = Alignment.Center
    ) {
        val neighbors = previous != null || next != null
        val margin = if (neighbors) (maxWidth * .092f).coerceIn(28.dp, 44.dp) else 24.dp
        val edge = minOf(maxWidth - margin * 2, maxHeight - 16.dp, 480.dp).coerceAtLeast(1.dp)
        val side = edge * .84f
        val offset = (edge - side) / 2 + (margin * .56f)
        listOfNotNull(previous, next).forEach { neighbor ->
            val direction = if (neighbor.occurrenceId == previous?.occurrenceId) -1f else 1f
            key(neighbor.occurrenceId) {
                MusicArtwork(
                    url = neighbor.track.artworkUrl, fallbackLabel = neighbor.track.title,
                    size = side, shape = coverShape, isRadio = neighbor.track.isRadioStream,
                    targetPx = MusicArtworkUrls.CARD_ART_PX,
                    modifier = Modifier.graphicsLayer {
                        val bringForward = (-direction * x.distance / 128.dp.toPx()).coerceIn(0f, 1f)
                        translationX = direction * offset.toPx() * (1f - bringForward)
                        translationY = y.distance * .5f
                        scaleX = 1f + .18f * bringForward
                        scaleY = scaleX
                    }.clip(coverShape).clickable(onClickLabel = "Play ${neighbor.track.title}") {
                        MusicPlayerController.jumpToQueueOccurrence(context, neighbor.occurrenceId)
                    }
                )
            }
        }
        Box(Modifier.size(edge).graphicsLayer {
            translationX = x.distance
            translationY = y.distance
            val pull = (maxOf(abs(x.distance), abs(y.distance)) / 128.dp.toPx()).coerceIn(0f, 1f)
            scaleX = 1f - .06f * pull
            scaleY = scaleX
        }) {
            MusicArtwork(
                url = track.artworkUrl, fallbackLabel = track.title, size = edge, shape = coverShape,
                isRadio = radio, contentScale = if (radio) ContentScale.Fit else ContentScale.Crop,
                targetPx = MusicArtworkUrls.PLAYER_ART_PX,
                modifier = Modifier.graphicsLayer {
                    this.shape = coverShape
                    shadowElevation = if (Appearance.isMinimal || Appearance.isLegacy) 0f else 12.dp.toPx()
                }.clip(coverShape).clickable(onClickLabel = "Play or pause") { tap() }
            )
            if (bestPart != null && edge >= 116.dp) {
                BestPartPill(bestPart, { MusicPlayerController.seekTo(it.startMs) },
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
            }
        }
    }
}
