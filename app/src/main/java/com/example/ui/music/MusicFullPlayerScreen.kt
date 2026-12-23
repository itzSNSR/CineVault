package com.example.ui.music

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.data.model.MusicDownloadState
import com.example.data.model.MusicLyrics
import com.example.data.model.MusicQueueItem
import com.example.data.model.MusicTrack
import com.example.data.network.LrcLibClient
import com.example.music.BestPartRepository
import com.example.music.BestPartResult
import com.example.music.MusicCacheManager
import com.example.music.MusicDeviceAudio
import com.example.music.MusicPlayerController
import com.example.music.MusicPreferences
import com.example.music.MusicRepeatMode
import com.example.ui.theme.*
import com.example.ui.viewmodel.MusicViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** One playback surface and transport for artwork, lyrics and queue in both orientations. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MusicFullPlayerScreen(
    viewModel: MusicViewModel,
    onCollapse: () -> Unit,
    onOpenEqualizer: () -> Unit = {},
    onOpenKaraoke: () -> Unit = {},
    initialShowLyrics: Boolean = false
) {
    val context = LocalContext.current
    val palette = Appearance.palette
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val track by MusicPlayerController.currentTrack.collectAsState()
    val queue by MusicPlayerController.queue.collectAsState()
    val currentIndex by MusicPlayerController.currentIndex.collectAsState()
    val isPlaying by MusicPlayerController.isPlaying.collectAsState()
    val isBuffering by MusicPlayerController.isBuffering.collectAsState()
    val positionMs by MusicPlayerController.positionMs.collectAsState()
    val durationMs by MusicPlayerController.durationMs.collectAsState()
    val shuffle by MusicPlayerController.shuffleEnabled.collectAsState()
    val repeatMode by MusicPlayerController.repeatMode.collectAsState()
    val codecLabel by MusicPlayerController.activeCodecLabel.collectAsState()
    val bitrateKbps by MusicPlayerController.activeBitrateKbps.collectAsState()
    val playbackSource by MusicPlayerController.activePlaybackSource.collectAsState()
    val statusText by MusicPlayerController.playbackStatusText.collectAsState()
    val error by MusicPlayerController.errorMessage.collectAsState()
    val lyrics by MusicPlayerController.lyrics.collectAsState()
    val lyricsLoading by MusicPlayerController.isLyricsLoading.collectAsState()
    val playingFrom by MusicPlayerController.playingFromLabel.collectAsState()

    val liked by viewModel.likedTracks.collectAsState()
    val downloads by viewModel.downloads.collectAsState()

    val current = track
    if (current == null) {
        LaunchedEffect(Unit) { onCollapse() }
        return
    }

    val isRadio = current.isRadioStream
    val isPodcast = current.isPodcast
    val isLiked = liked.any { it.trackKey == current.stableKey }
    val dlEntity = downloads.firstOrNull { it.trackKey == current.stableKey }

    // Preserve lyrics view across track transitions; disable only for radio/podcasts.
    var showLyrics by remember(initialShowLyrics) { mutableStateOf(!isRadio && !isPodcast && initialShowLyrics) }
    LaunchedEffect(isRadio, isPodcast) {
        if (isRadio || isPodcast) showLyrics = false
    }
    DisposableEffect(showLyrics) {
        MusicPlayerController.setLyricsViewportActive(showLyrics)
        onDispose { MusicPlayerController.setLyricsViewportActive(false) }
    }
    var showMenu by remember { mutableStateOf(false) }
    var showDetailsSheet by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var queueMenuTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var queueMenuOccurrenceId by remember { mutableStateOf<Long?>(null) }
    var isScrubbing by remember(current.stableKey) { mutableStateOf(false) }
    var scrubPreviewMs by remember(current.stableKey) { mutableLongStateOf(0L) }
    var selectedLyricRange by remember(current.stableKey) { mutableStateOf<Pair<Int, Int>?>(null) }
    var showLyricSharePreview by remember(current.stableKey) { mutableStateOf(false) }

    LaunchedEffect(showLyrics) { if (!showLyrics) selectedLyricRange = null }

    // Best Part: resolved from cached real YouTube replay heat or a repeated synced chorus.
    // Never runs for live radio or podcasts; hidden whenever no genuine signal exists.
    var bestPart by remember(current.stableKey) { mutableStateOf<BestPartResult?>(null) }
    val effectiveDurationMs = durationMs.takeIf { it > 0L } ?: (current.durationSec * 1000L)
    LaunchedEffect(current.stableKey, lyrics, effectiveDurationMs, MusicPreferences.showBestPart, isRadio, isPodcast) {
        bestPart = null
        if (isRadio || isPodcast || !MusicPreferences.showBestPart) return@LaunchedEffect
        if (lyrics == null && effectiveDurationMs <= 0L) return@LaunchedEffect
        bestPart = withContext(Dispatchers.IO) {
            try {
                BestPartRepository.lookup(context, current, lyrics, effectiveDurationMs)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    // Back dismisses top surface first (selection -> lyrics -> minimize player).
    BackHandler {
        when {
            selectedLyricRange != null -> selectedLyricRange = null
            showLyrics -> showLyrics = false
            showQueue -> showQueue = false
            else -> onCollapse()
        }
    }

    // Extract & cache ambient cover palette once per artwork URL using MusicCacheManager + fallback candidates.
    val defaultAmbient = if (Appearance.isAmoled) Color(0xFF101318) else palette.surfaceElevated
    var rawAmbient by remember {
        mutableStateOf(MusicCacheManager.getPalette(current.artworkUrl) ?: defaultAmbient)
    }
    LaunchedEffect(current.artworkUrl, isRadio) {
        val url = current.artworkUrl
        if (url.isBlank()) {
            rawAmbient = defaultAmbient
            return@LaunchedEffect
        }
        MusicCacheManager.getPalette(url)?.let {
            rawAmbient = it
            return@LaunchedEffect
        }
        rawAmbient = withContext(Dispatchers.IO) {
            val loader = MusicCacheManager.musicImageLoader(context)
            for (candidate in MusicArtworkUrls.playbackCandidates(url, isRadio = isRadio)) {
                val extracted = runCatching {
                    val dataModel: Any = when {
                        candidate.startsWith("file://") -> android.net.Uri.parse(candidate).path?.let { java.io.File(it) } ?: candidate
                        candidate.startsWith("content://") || candidate.startsWith("android.resource://") -> android.net.Uri.parse(candidate)
                        else -> candidate
                    }
                    val req = ImageRequest.Builder(context)
                        .data(dataModel)
                        .size(64)
                        .allowHardware(false)
                        .build()
                    val result = loader.execute(req)
                    if (result is SuccessResult) {
                        val bmp = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                        bmp?.let { MusicCacheManager.extractAmbientColor(it) }
                    } else null
                }.getOrNull()
                if (extracted != null) {
                    MusicCacheManager.cachePalette(url, extracted)
                    return@withContext extracted
                }
            }
            defaultAmbient
        }
    }
    val ambientColor by animateColorAsState(
        targetValue = rawAmbient,
        animationSpec = if (Appearance.animationsEnabled) tween(420) else tween(0),
        label = "player_ambient"
    )
    // One persistent backdrop spans the artwork, lyrics and queue.
    val artworkMesh = rememberArtworkMesh(artworkUrl = current.artworkUrl, isRadio = isRadio)
    val fallbackBackdrop = if (Appearance.isAmoled) Color.Black else Color(0xFF0E0F13)

    val displayPos = if (isScrubbing) scrubPreviewMs else positionMs
    val motion = Appearance.animationsEnabled
    val handle = rememberMusicDrag()
    val dragThresholdPx = with(density) { 48.dp.toPx() }
    val tint = androidx.compose.ui.graphics.lerp(
        androidx.compose.ui.graphics.lerp(ambientColor, Appearance.accentOnDark, .18f),
        Color.White, .62f
    ).copy(alpha = 1f)
    val togglePlayback: () -> Unit = {
        if (error != null) MusicPlayerController.retryCurrent(context)
        else MusicPlayerController.togglePlayPause(context)
    }

    CompositionLocalProvider(LocalPlayerTint provides tint) {
        // Keep taps within the full player.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = handle.distance }
                .background(fallbackBackdrop)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .pointerInput(Unit) { detectTapGestures { } }
        ) {
            ArtworkMeshBackdrop(
                mesh = artworkMesh,
                fallback = fallbackBackdrop,
                isActive = isPlaying,
                modifier = Modifier.matchParentSize()
            )
            BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding()) {
                val split = maxWidth >= 540.dp && maxWidth > maxHeight
                val compact = maxWidth < 360.dp || maxHeight < 780.dp
                val gutter = (maxWidth * .055f).coerceIn(14.dp, 24.dp)
                val grip = if (compact) 22.dp else 26.dp
                // Keep the sleeve or the pinned queue and at least one row visible on short phones.
                val minimumStage = if (showQueue) minOf(270.dp, maxHeight * .54f)
                    else minOf(188.dp, maxHeight * .32f)
                val header = grip + if (showQueue) 0.dp else 48.dp
                val deckLimit = (maxHeight - header - minimumStage).coerceAtLeast(100.dp)
                Column(Modifier.fillMaxSize()) {
                    // Pull down to dismiss the active surface.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(showLyrics, showQueue) {
                                val maxPull = 320.dp.toPx()
                                detectVerticalDragGestures(
                                    onVerticalDrag = { _, drag ->
                                        handle.move((handle.distance + drag).coerceIn(0f, maxPull))
                                    },
                                    onDragCancel = { handle.settle() },
                                    onDragEnd = {
                                        val dismiss = handle.distance > dragThresholdPx
                                        if (dismiss && !showQueue && !showLyrics) {
                                            // The host continues the downward slide from this offset.
                                            onCollapse()
                                        } else {
                                            if (dismiss) {
                                                showQueue = false
                                                showLyrics = false
                                            }
                                            handle.settle()
                                        }
                                    }
                                )
                            }
                            .height(grip),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.40f))
                        )
                    }

                    if (!showQueue) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { if (showLyrics) showLyrics = false else onCollapse() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Filled.KeyboardArrowDown,
                                    contentDescription = if (showLyrics) "Back to artwork" else "Minimize player",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = when {
                                        isRadio -> "Live Radio"
                                        showLyrics -> "Lyrics"
                                        playingFrom.isBlank() || playingFrom.equals("CineMusic", ignoreCase = true) -> "Now playing"
                                        else -> "Playing from $playingFrom"
                                    },
                                    color = if (isRadio) BrandMusicGreen else Color.White.copy(alpha = 0.95f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val topSubtitle = when {
                                    statusText.isNotBlank() -> statusText
                                    showLyrics -> current.title
                                    else -> ""
                                }
                                if (topSubtitle.isNotBlank()) {
                                    Text(
                                        text = topSubtitle,
                                        color = Color.White.copy(alpha = 0.68f),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (showLyrics && selectedLyricRange != null) {
                                IconButton(onClick = { showLyricSharePreview = true }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Outlined.Share, contentDescription = "Share selected lyrics", tint = BrandMusicGreen)
                                }
                            } else if (showLyrics) {
                                IconButton(onClick = { showMenu = true }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "More options", tint = Color.White)
                                }
                            } else {
                                IconButton(onClick = { showDetailsSheet = true }) {
                                    Icon(Icons.Outlined.Info, "Song information", tint = Color.White, modifier = Modifier.size(22.dp))
                                }
                            }
                        }
                    }

                    val stage: @Composable () -> Unit = {
                        if (showQueue) {
                            InlineQueuePanel(viewModel) { track, occurrence ->
                                queueMenuOccurrenceId = occurrence
                                queueMenuTrack = track
                            }
                        } else {
                            AnimatedContent(
                                targetState = showLyrics,
                                modifier = Modifier.fillMaxSize().clipToBounds(),
                                transitionSpec = {
                                    val time = if (motion) 260 else 0
                                    val direction = if (targetState) 1 else -1
                                    slideInVertically(tween(time)) { direction * it } togetherWith
                                        slideOutVertically(tween(time)) { -direction * it }
                                },
                                label = "artwork and lyrics"
                            ) { lyricsOpen ->
                                if (lyricsOpen) {
                                    Box(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                                        SyncedLyricsViewport(
                                            lyrics, lyricsLoading, positionMs, selectedLyricRange,
                                            onSelectRange = { selectedLyricRange = it },
                                            onSeek = { MusicPlayerController.seekTo(it) },
                                            onSwipeDownToArtwork = { showLyrics = false }
                                        )
                                    }
                                } else {
                                    MusicArtworkStack(
                                        current, queue, currentIndex, bestPart, togglePlayback,
                                        onLyrics = { if (!isRadio && !isPodcast) showLyrics = true },
                                        onInfo = { showDetailsSheet = true }
                                    )
                                }
                            }
                        }
                    }
                    val deck: @Composable () -> Unit = {
                        PlayerTransportSection(
                            current = current,
                            isRadio = isRadio,
                            isLiked = isLiked,
                            isPlaying = isPlaying,
                            isBuffering = isBuffering,
                            displayPos = displayPos,
                            durationMs = effectiveDurationMs,
                            positionMs = positionMs,
                            shuffle = shuffle,
                            repeatMode = repeatMode,
                            error = error,
                            lyrics = lyrics,
                            showLyrics = showLyrics,
                            showQueue = showQueue,
                            scrubbing = isScrubbing,
                            compact = compact,
                            cancelScrub = { isScrubbing = false },
                            onToggleLike = { viewModel.toggleLikeTrack(current) },
                            onScrubChange = { isScrubbing = true; scrubPreviewMs = it },
                            onScrubFinish = { isScrubbing = false; MusicPlayerController.seekTo(scrubPreviewMs) },
                            onPrev = {
                                if (isRadio) MusicPlayerController.skipPreviousStation(context)
                                else MusicPlayerController.skipPrevious(context)
                            },
                            onPlayPause = togglePlayback,
                            onNext = {
                                if (isRadio) MusicPlayerController.skipNextStation(context)
                                else MusicPlayerController.skipNext(context)
                            },
                            onStop = { MusicPlayerController.stop(context); onCollapse() },
                            onMenu = { showMenu = true },
                            onToggleLyrics = { if (!isRadio && !isPodcast) { showQueue = false; showLyrics = !showLyrics } },
                            onQueue = { if (showLyrics) showLyrics = false; showQueue = !showQueue }
                        )
                    }
                    if (split) {
                        Row(Modifier.fillMaxSize().padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(.92f).fillMaxHeight().clipToBounds()) { stage() }
                            Box(Modifier.weight(1.08f).padding(horizontal = 12.dp)) { deck() }
                        }
                    } else {
                        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) { stage() }
                        Box(Modifier.fillMaxWidth().heightIn(max = deckLimit)
                            .padding(horizontal = gutter, vertical = if (compact) 4.dp else 8.dp)) {
                            deck()
                        }
                    }
                }
            }
        }
    }

    if (showDetailsSheet) {
        SongDetailsSheet(
            current = current,
            isRadio = isRadio,
            playingFrom = playingFrom,
            codecLabel = codecLabel,
            bitrateKbps = bitrateKbps,
            playbackSource = playbackSource,
            dlCompleted = dlEntity?.takeIf { it.downloadState == MusicDownloadState.COMPLETED },
            onDismiss = { showDetailsSheet = false }
        )
    }

    if (showMenu) {
        if (isRadio && !current.radioStationUuid.isNullOrBlank()) {
            val activeKbps by MusicPlayerController.activeBitrateKbps.collectAsState()
            RadioStationMenuSheet(
                station = com.example.data.model.RadioStation(
                    stationUuid = current.radioStationUuid,
                    name = current.title,
                    streamUrl = current.streamUrl.orEmpty(),
                    favicon = current.artworkUrl,
                    country = current.radioCountry,
                    language = current.radioLanguage,
                    tags = current.radioTags,
                    homepage = current.radioHomepage,
                    codec = codecLabel,
                    bitrate = activeKbps
                ),
                viewModel = viewModel,
                onDismiss = { showMenu = false }
            )
        } else {
            MusicTrackMenuSheet(
                track = current,
                viewModel = viewModel,
                onDismiss = { showMenu = false },
                onOpenLyrics = { if (!isRadio && !isPodcast) showLyrics = true },
                onOpenKaraoke = { onCollapse(); onOpenKaraoke() },
                onOpenEqualizer = { onCollapse(); onOpenEqualizer() },
                onOpenArtist = {
                    onCollapse()
                    viewModel.openArtistById(current.artistId, current.artist, current.source)
                },
                onOpenAlbum = {
                    onCollapse()
                    viewModel.openAlbumById(current.albumId, current.album, current.artworkUrl, current.source)
                }
            )
        }
    }

    queueMenuTrack?.let { tr ->
        MusicTrackMenuSheet(
            track = tr,
            viewModel = viewModel,
            onDismiss = { queueMenuTrack = null; queueMenuOccurrenceId = null },
            contextRemoveLabel = if (queueMenuOccurrenceId != null) "Remove from queue" else null,
            onContextRemove = queueMenuOccurrenceId?.let { occ -> { MusicPlayerController.removeQueueOccurrence(occ) } },
            onOpenLyrics = {
                queueMenuTrack = null
                if (!tr.isRadioStream && !tr.isPodcast && tr.stableKey == current.stableKey) {
                    showQueue = false
                    showLyrics = true
                }
            },
            onOpenKaraoke = { queueMenuTrack = null; onCollapse(); onOpenKaraoke() },
            onOpenEqualizer = { queueMenuTrack = null; onCollapse(); onOpenEqualizer() },
            onOpenArtist = {
                queueMenuTrack = null
                onCollapse()
                viewModel.openArtistById(tr.artistId, tr.artist, tr.source)
            },
            onOpenAlbum = {
                queueMenuTrack = null
                onCollapse()
                viewModel.openAlbumById(tr.albumId, tr.album, tr.artworkUrl, tr.source)
            }
        )
    }

    if (showLyricSharePreview && selectedLyricRange != null && lyrics != null) {
        val (s, e) = selectedLyricRange!!
        val linesToShare = lyrics!!.syncedLines.ifEmpty {
            lyrics!!.plainText.lines().filter { it.isNotBlank() }.map { com.example.data.model.LrcLine(0L, it) }
        }.slice(s.coerceAtLeast(0)..e.coerceAtMost((lyrics!!.syncedLines.ifEmpty { lyrics!!.plainText.lines().filter { it.isNotBlank() } }).lastIndex)).map { it.text }

        AlertDialog(
            onDismissRequest = { showLyricSharePreview = false },
            containerColor = palette.surface,
            title = { Text("Share lyrics", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(ambientColor, Color(0xFF15141B))))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(current.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(current.artist, color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    linesToShare.forEach { ln ->
                        Text(ln, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 22.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row {
                            Text("Cine", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                            Text("Vault", color = BrandVaultPurple, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        }
                        Text("Music", color = BrandMusicGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val file = withContext(Dispatchers.IO) {
                            LyricShareRenderer.renderToFile(
                                context,
                                current.title,
                                current.artist,
                                linesToShare,
                                ambientColor.toArgb()
                            )
                        }
                        if (file != null) {
                            LyricShareRenderer.shareLyricImage(context, file, current.title, current.artist, current.source.id, current.id)
                        } else {
                            Toast.makeText(context, "Unable to create lyric image", Toast.LENGTH_SHORT).show()
                        }
                        showLyricSharePreview = false
                        selectedLyricRange = null
                    }
                }) { Text("Share image", color = BrandMusicGreen, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showLyricSharePreview = false }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SongDetailsSheet(
    current: MusicTrack,
    isRadio: Boolean,
    playingFrom: String,
    codecLabel: String,
    bitrateKbps: Int,
    playbackSource: String,
    dlCompleted: com.example.data.local.MusicDownloadEntity?,
    onDismiss: () -> Unit
) {
    val palette = Appearance.palette
    val legacy = Appearance.isLegacy
    val sheetShape = RoundedCornerShape(
        topStart = if (legacy) 12.dp else 18.dp,
        topEnd = if (legacy) 12.dp else 18.dp
    )
    val cardShape = RoundedCornerShape(if (legacy) 8.dp else 12.dp)
    val discoverySource = if (isRadio) "Radio Browser" else current.source.displayName
    val effectivePlaybackSource = when {
        playbackSource.isNotBlank() -> playbackSource
        isRadio -> "Radio Browser"
        current.localPath != null -> "Offline file"
        else -> discoverySource
    }
    val effectiveCodec = when {
        codecLabel.isNotBlank() -> codecLabel.uppercase()
        dlCompleted != null && dlCompleted.format.isNotBlank() -> dlCompleted.format.uppercase()
        else -> ""
    }
    val effectiveKbps = when {
        bitrateKbps > 0 -> bitrateKbps
        dlCompleted != null && dlCompleted.bitrateKbps > 0 -> dlCompleted.bitrateKbps
        else -> 0
    }
    val durationSec = if (current.durationSec > 0) current.durationSec else dlCompleted?.durationSec ?: 0L
    val albumName = current.album.ifBlank { dlCompleted?.album.orEmpty() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = sheetShape,
        containerColor = palette.surface,
        contentColor = TextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = palette.outline) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
        ) {
            // Header: small album artwork + title + artist.
            Row(verticalAlignment = Alignment.CenterVertically) {
                MusicArtwork(
                    url = current.artworkUrl,
                    fallbackLabel = current.title,
                    size = 52.dp,
                    shape = RoundedCornerShape(if (legacy) 5.dp else 10.dp),
                    isRadio = isRadio
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        current.title,
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        current.artist,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val facts = buildList {
                if (albumName.isNotBlank()) add("Album" to albumName)
                if (durationSec > 0L) add("Duration" to formatMusicDuration(durationSec))
                if (current.releaseYear.isNotBlank()) add("Year" to current.releaseYear)
            }
            if (facts.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(palette.surfaceElevated)
                        .padding(horizontal = 14.dp, vertical = 2.dp)
                ) {
                    facts.forEachIndexed { index, (label, value) ->
                        if (index > 0) HorizontalDivider(color = palette.outline.copy(alpha = 0.35f))
                        DetailLine(label, value)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(palette.surfaceElevated)
                    .padding(horizontal = 14.dp, vertical = 2.dp)
            ) {
                DetailLine("Discovery", discoverySource)
                HorizontalDivider(color = palette.outline.copy(alpha = 0.35f))
                DetailLine("Playback", effectivePlaybackSource)
                if (!isRadio && playingFrom.isNotBlank() && playingFrom != discoverySource && playingFrom != effectivePlaybackSource) {
                    HorizontalDivider(color = palette.outline.copy(alpha = 0.35f))
                    DetailLine("Playing from", playingFrom)
                }
            }

            val tech = buildList {
                if (effectiveKbps > 0) add("Bitrate" to "$effectiveKbps kbps")
                if (effectiveCodec.isNotBlank()) add("Codec" to effectiveCodec)
                if (dlCompleted != null) {
                    if (dlCompleted.downloadedBytes > 0L) add("File size" to formatCompactBytes(dlCompleted.downloadedBytes))
                    if (dlCompleted.qualityLabel.isNotBlank()) add("Downloaded" to dlCompleted.qualityLabel)
                }
            }
            if (tech.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Technical",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(palette.surfaceElevated)
                        .padding(horizontal = 14.dp, vertical = 2.dp)
                ) {
                    tech.forEachIndexed { index, (label, value) ->
                        if (index > 0) HorizontalDivider(color = palette.outline.copy(alpha = 0.35f))
                        DetailLine(label, value)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
        Text(label, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.width(96.dp))
        Text(value, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun BestPartPill(
    bestPart: BestPartResult,
    onJump: (BestPartResult) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = if (Appearance.isLegacy) RoundedCornerShape(6.dp) else CircleShape
    Row(
        modifier.clip(shape)
            .background(Color.Black.copy(alpha = .62f))
            .border(1.dp, Color.White.copy(alpha = .22f), shape)
            .clickable(onClickLabel = "Skip to the best part") { onJump(bestPart) }
            .semantics { contentDescription = "Best Part, starts at ${formatMusicMs(bestPart.startMs)}" }
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(15.dp), tint = Color.White)
        Spacer(Modifier.width(6.dp))
        Text("Best Part", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PlayerTransportSection(
    current: MusicTrack,
    isRadio: Boolean,
    isLiked: Boolean,
    isPlaying: Boolean,
    isBuffering: Boolean,
    displayPos: Long,
    durationMs: Long,
    positionMs: Long,
    shuffle: Boolean,
    repeatMode: MusicRepeatMode,
    error: String?,
    lyrics: MusicLyrics?,
    showLyrics: Boolean,
    showQueue: Boolean,
    scrubbing: Boolean,
    compact: Boolean,
    cancelScrub: () -> Unit,
    onToggleLike: () -> Unit,
    onScrubChange: (Long) -> Unit,
    onScrubFinish: () -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onStop: () -> Unit,
    onMenu: () -> Unit,
    onToggleLyrics: () -> Unit,
    onQueue: () -> Unit
) {
    val context = LocalContext.current
    val animations = Appearance.animationsEnabled
    val tint = LocalPlayerTint.current
    val glass = !Appearance.isLegacy && !Appearance.isMinimal
    var outputs by remember { mutableStateOf(MusicDeviceAudio.connectedOutputs(context)) }
    val lyricsLoading by MusicPlayerController.isLyricsLoading.collectAsState()
    var showOutputDialog by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val deviceCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>?) {
                outputs = MusicDeviceAudio.connectedOutputs(context)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>?) {
                outputs = MusicDeviceAudio.connectedOutputs(context)
            }
        }
        runCatching { am?.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper())) }
        onDispose {
            runCatching { am?.unregisterAudioDeviceCallback(deviceCallback) }
        }
    }

    val currentOutput = outputs.firstOrNull()
    val currentOutputName = currentOutput?.name ?: "Device audio"
    val currentOutputCaption = currentOutput?.caption ?: "Phone speaker"
    val outputIcon = when (currentOutput?.kind) {
        "Bluetooth", "Bluetooth LE" -> Icons.Outlined.BluetoothAudio
        "Speaker", "Earpiece", null -> Icons.Outlined.PhoneAndroid
        "USB" -> Icons.Outlined.Usb
        else -> Icons.Outlined.Headphones
    }
    val lyricPreview = remember(lyrics, positionMs) {
        val synced = lyrics?.syncedLines.orEmpty()
        if (synced.isEmpty()) null else {
            val idx = LrcLibClient.findActiveLineIndex(synced, positionMs)
            synced.getOrNull(idx)?.text?.takeIf { it.isNotBlank() }
                ?: synced.firstOrNull { it.timeMs > positionMs && it.text.isNotBlank() }?.text
        }
    }

    val isPodcast = current.isPodcast
    val autoQueueOn by MusicPlayerController.effectiveAutoQueueEnabled.collectAsState()
    var podcastSpeed by remember { mutableFloatStateOf(1f) }
    var showPodcastSleepDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Keep Lyrics, the output selector and Queue reachable even with large accessibility text.
        val scroll = rememberScrollState()
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false)
                .drawWithContent {
                    drawContent()
                    val range = scroll.maxValue
                    if (range > 0 && range < Int.MAX_VALUE) {
                        val h = size.height
                        val travel = h * range / (h + range)
                        val top = travel * scroll.value / range
                        val x = size.width + 6.dp.toPx()
                        drawLine(tint.copy(alpha = .5f), Offset(x, top), Offset(x, top + h - travel),
                            strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
                .verticalScroll(scroll)
        ) {
            if (!showLyrics && !showQueue) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(current.title, color = Color.White, fontSize = if (compact) 20.sp else 23.sp,
                            lineHeight = if (compact) 25.sp else 28.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(2.dp))
                        Text(current.artist, color = Color.White.copy(alpha = 0.76f), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!isRadio && !isPodcast) {
                        IconButton(onClick = onToggleLike, modifier = Modifier.size(44.dp)) {
                            Icon(
                                imageVector = if (isLiked) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                contentDescription = if (isLiked) "Remove from favorites" else "Add to favorites",
                                tint = if (isLiked) BrandMusicGreen else Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    IconButton(onClick = onMenu, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Filled.MoreHoriz, contentDescription = "Options", tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(24.dp))
                    }
                }
                if (!isRadio && !isPodcast && (lyricsLoading || !lyricPreview.isNullOrBlank())) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onToggleLyrics)
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.MusicNote, contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = lyricPreview?.takeIf { it.isNotBlank() }
                                ?: if (lyricsLoading) "Finding the lyrics…" else "Lyrics",
                            color = Color.White.copy(alpha = if (lyricPreview.isNullOrBlank()) 0.62f else 0.92f),
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.62f), modifier = Modifier.size(20.dp))
                    }
                }
            }

            if (error != null) {
                Spacer(Modifier.height(6.dp))
                Text(error, color = Color(0xFFFF8F8F), fontSize = 13.sp)
            }

            Spacer(Modifier.height(if (compact) 2.dp else 8.dp))

            if (isRadio) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(BrandMusicGreen))
                    Text("Live broadcast — seeking disabled", color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp)
                }
                Spacer(Modifier.height(10.dp))
            } else {
                val safeDuration = durationMs.coerceAtLeast(1L)
                DisposableEffect(current.stableKey, safeDuration) {
                    onDispose { cancelScrub() }
                }
                // Wave progress: played section flows subtly during real playback and is straight when paused.
                var wavePhase by remember { mutableFloatStateOf(0f) }
                LaunchedEffect(isPlaying, Appearance.animationsEnabled) {
                    if (!isPlaying || !Appearance.animationsEnabled) {
                        wavePhase = 0f
                        return@LaunchedEffect
                    }
                    var startNs = 0L
                    while (true) {
                        withFrameNanos { now ->
                            if (startNs == 0L) startNs = now
                            wavePhase = ((now - startNs) % 1_200_000_000L) / 1_200_000_000f
                        }
                    }
                }
                val radius by animateFloatAsState(
                    if (scrubbing) 7.5f else 5.5f, tween(if (animations) 135 else 0), label = "seek thumb"
                )
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (compact) 32.dp else 36.dp)
                        .semantics {
                            contentDescription = "Playback position"
                            progressBarRangeInfo = ProgressBarRangeInfo(
                                displayPos.toFloat().coerceIn(0f, safeDuration.toFloat()), 0f..safeDuration.toFloat()
                            )
                            setProgress { target ->
                                if (durationMs <= 0) false else {
                                    onScrubChange(target.toLong().coerceIn(0, safeDuration))
                                    onScrubFinish()
                                    true
                                }
                            }
                        }
                        .pointerInput(current.stableKey, safeDuration, durationMs > 0L) {
                            if (durationMs <= 0L) return@pointerInput
                            detectTapGestures { offset ->
                                val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                onScrubChange((frac * safeDuration).toLong())
                                onScrubFinish()
                            }
                        }
                        .pointerInput(current.stableKey, safeDuration, durationMs > 0L) {
                            if (durationMs <= 0L) return@pointerInput
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    onScrubChange((frac * safeDuration).toLong())
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    onScrubChange((frac * safeDuration).toLong())
                                },
                                onDragEnd = { onScrubFinish() },
                                onDragCancel = cancelScrub
                            )
                        }
                ) {
                    val frac = (displayPos.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                    val cy = size.height / 2f
                    val played = size.width * frac
                    val strokeW = 3.dp.toPx()
                    drawLine(
                        color = Color.White.copy(alpha = 0.28f),
                        start = Offset(played, cy),
                        end = Offset(size.width, cy),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round
                    )
                    if (isPlaying && animations && played > 1f) {
                        val path = Path()
                        val amp = 2.4.dp.toPx()
                        val phase = wavePhase * 2f * Math.PI.toFloat()
                        var x = 0f
                        path.moveTo(0f, cy + kotlin.math.sin(phase) * amp)
                        while (x <= played) {
                            val y = cy + kotlin.math.sin((x / size.width.coerceAtLeast(1f)) * 28f + phase) * amp *
                                ((played - x) / 12.dp.toPx()).coerceIn(0f, 1f)
                            path.lineTo(x, y)
                            x += 2f
                        }
                        path.lineTo(played, cy)
                        drawPath(path = path, color = tint, style = Stroke(width = strokeW, cap = StrokeCap.Round))
                    } else {
                        drawLine(tint, Offset(0f, cy), Offset(played, cy), strokeWidth = strokeW, cap = StrokeCap.Round)
                    }
                    musicThumb(Offset(played, cy), tint, radius.dp.toPx(), glass)
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(formatMusicMs(displayPos), color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp, lineHeight = 16.sp)
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (durationMs > 0L) "-${formatMusicMs((durationMs - displayPos).coerceAtLeast(0L))}" else "--:--",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 12.sp, lineHeight = 16.sp
                    )
                }
            }

            Spacer(Modifier.height(if (compact) 0.dp else 6.dp))

            MusicTransport(isRadio, isPodcast, isPlaying, isBuffering, error != null, onPrev, onPlayPause, onNext, compact)
            SharedAudioAdjustmentRow(
                ambient = true,
                volumeOnly = isRadio || isPodcast,
                allowVolumeCollapse = true
            )
        }

        // Keep the output label with its action so a long device name cannot push controls down.
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            if (isPodcast) {
                val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                TextButton(onClick = {
                    val idx = speeds.indexOfFirst { kotlin.math.abs(it - podcastSpeed) < 0.05f }
                    val next = speeds[(idx + 1) % speeds.size]
                    podcastSpeed = next
                    MusicPlayerController.setPlaybackSpeed(next)
                }) {
                    Text("${if (podcastSpeed % 1f == 0f) podcastSpeed.toInt() else podcastSpeed}x", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                IconButton(onClick = { showPodcastSleepDialog = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.Bedtime, contentDescription = "Sleep timer", tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(22.dp))
                }
                IconButton(onClick = onQueue, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Episode queue", tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(24.dp))
                }
            } else {
                if (!isRadio) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleLyrics)
                            .semantics { contentDescription = if (showLyrics) "Close lyrics" else "Lyrics" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (showLyrics) Icons.Filled.KeyboardArrowDown else Icons.Outlined.Lyrics,
                            contentDescription = null,
                            tint = if (showLyrics) tint else Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                } else {
                    IconButton(onClick = onStop, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.Stop, contentDescription = "Stop radio", tint = Color.White.copy(alpha = 0.78f), modifier = Modifier.size(22.dp))
                    }
                }
                Column(
                    modifier = Modifier.fillMaxWidth(.46f).heightIn(min = 48.dp)
                        .clip(musicRowShape)
                        .clickable {
                            outputs = MusicDeviceAudio.connectedOutputs(context)
                            showOutputDialog = true
                        }
                        .semantics { contentDescription = "Audio output: $currentOutputName" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(outputIcon, null, Modifier.size(21.dp), tint = Color.White)
                    Text(currentOutputCaption, color = Color.White.copy(alpha = .76f), fontSize = 11.sp,
                        lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!isRadio) {
                    val queueLit = showQueue || shuffle || repeatMode != MusicRepeatMode.OFF || autoQueueOn
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onQueue)
                            .semantics { contentDescription = "Queue" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = null,
                            tint = if (queueLit) tint else Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(24.dp)
                        )
                        if (repeatMode == MusicRepeatMode.ONE) {
                            Icon(
                                imageVector = Icons.Filled.RepeatOne,
                                contentDescription = "Repeat one on",
                                tint = tint,
                                modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp).size(12.dp)
                            )
                        }
                        if (shuffle) {
                            Icon(
                                imageVector = Icons.Filled.Shuffle,
                                contentDescription = "Shuffle on",
                                tint = tint,
                                modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 6.dp, start = 6.dp).size(12.dp)
                            )
                        }
                    }
                }
            }
        }

        if (showPodcastSleepDialog) {
            SleepTimerDialog(onDismiss = { showPodcastSleepDialog = false })
        }

        if (isPodcast) {
            Text(currentOutputCaption, color = Color.White.copy(alpha = .76f), fontSize = 11.sp,
                lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }

    if (showOutputDialog) {
        val palette = Appearance.palette
        AlertDialog(
            onDismissRequest = { showOutputDialog = false },
            containerColor = palette.surface,
            shape = RoundedCornerShape(if (Appearance.isLegacy) 6.dp else 16.dp),
            title = { Text("Audio output", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (outputs.isEmpty()) Text(currentOutputName, color = TextPrimary, fontSize = 14.sp)
                    outputs.forEach { out ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Speaker, contentDescription = null, tint = if (out.id == currentOutput?.id) BrandMusicGreen else TextSecondary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(out.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(out.kind, color = TextSecondary, fontSize = 11.sp)
                            }
                            if (out.id == currentOutput?.id) {
                                Text("Active", color = BrandMusicGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    if (outputs.size <= 1) {
                        Spacer(Modifier.height(6.dp))
                        Text("Connect Bluetooth, USB or wired headphones to add another output.", color = TextSecondary, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Manage audio routing in Android sound settings.", color = TextSecondary, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showOutputDialog = false
                    runCatching { context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
                }) { Text("Sound settings", color = BrandMusicGreen) }
            },
            dismissButton = {
                TextButton(onClick = { showOutputDialog = false }) { Text("Close", color = TextSecondary) }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SyncedLyricsViewport(
    lyrics: com.example.data.model.MusicLyrics?,
    isLoading: Boolean,
    positionMs: Long,
    selectedRange: Pair<Int, Int>?,
    onSelectRange: (Pair<Int, Int>?) -> Unit,
    onSeek: (Long) -> Unit,
    onSwipeDownToArtwork: () -> Unit
) {
    val motion = Appearance.animationsEnabled
    val tint = LocalPlayerTint.current
    val pull = rememberMusicDrag()
    val dismissAt = with(LocalDensity.current) { 64.dp.toPx() }
    val dismiss by rememberUpdatedState(onSwipeDownToArtwork)
    val emptyArea = Modifier.fillMaxSize()
        .graphicsLayer { translationY = pull.distance }
        .pointerInput(dismissAt) {
            detectVerticalDragGestures(
                onVerticalDrag = { _, dy -> pull.move((pull.distance + dy).coerceIn(0f, dismissAt * 2)) },
                onDragCancel = { pull.settle() },
                onDragEnd = {
                    if (pull.distance >= dismissAt) dismiss()
                    pull.settle()
                }
            )
        }
    if (isLoading) {
        Box(modifier = emptyArea, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
        }
        return
    }
    if (lyrics == null || (lyrics.syncedLines.isEmpty() && lyrics.plainText.isBlank())) {
        Box(
            modifier = emptyArea,
            contentAlignment = Alignment.Center
        ) {
            Text("Lyrics not available for this track.", color = Color.White.copy(alpha = 0.72f), fontSize = 14.sp, textAlign = TextAlign.Center)
        }
        return
    }

    val lines = remember(lyrics) {
        if (lyrics.syncedLines.isNotEmpty()) lyrics.syncedLines
        else lyrics.plainText.lines().filter { it.isNotBlank() }.map { com.example.data.model.LrcLine(-1L, it) }
    }
    val isSynced = lyrics.isSynced
    val listState = rememberLazyListState()
    val activeIdx = remember(lines, positionMs, isSynced) {
        if (isSynced) LrcLibClient.findActiveLineIndex(lines, positionMs) else -1
    }
    var followActive by remember(lyrics) { mutableStateOf(true) }
    var firstPosition by remember(lyrics) { mutableStateOf(true) }
    val browsing by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(browsing) { if (browsing) followActive = false }

    LaunchedEffect(lyrics, activeIdx, followActive, motion) {
        if (!followActive || !isSynced || activeIdx < 0) return@LaunchedEffect
        if (firstPosition || !motion) listState.scrollToItem(activeIdx)
        else listState.animateScrollToItem(activeIdx)
        firstPosition = false
    }

    // Only borrow unconsumed movement at the top edge. Reverse before scrolling the list.
    val lyricsNestedScroll = remember(dismissAt, pull) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && pull.distance > 0f && available.y < 0f) {
                    val consumed = maxOf(available.y, -pull.distance)
                    pull.move(pull.distance + consumed)
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    pull.move((pull.distance + available.y).coerceAtMost(dismissAt * 2f))
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val shouldClose = pull.distance >= dismissAt
                pull.settle()
                if (shouldClose) dismiss()
                return if (shouldClose) available else Velocity.Zero
            }
        }
    }

    val glowRadius = with(LocalDensity.current) { 5.dp.toPx() }
    BoxWithConstraints(modifier = Modifier.fillMaxSize().nestedScroll(lyricsNestedScroll)) {
        LazyColumn(
            state = listState,
            contentPadding = if (isSynced) PaddingValues(top = maxHeight * .33f, bottom = maxHeight * .55f)
                else PaddingValues(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
            modifier = Modifier.fillMaxSize().graphicsLayer { translationY = pull.distance }
        ) {
            itemsIndexed(lines) { idx, line ->
                val isCurrent = isSynced && idx == activeIdx
                val inSelection = selectedRange != null && idx in selectedRange.first..selectedRange.second
                val ink by animateColorAsState(
                    when {
                        inSelection -> tint
                        isCurrent || !isSynced -> Color.White
                        else -> Color.White.copy(alpha = .58f)
                    }, tween(if (motion) 190 else 0), label = "lyric line"
                )
                val wordTime = if (isCurrent && !inSelection && line.words.isNotEmpty()) positionMs else null
                val rendered = remember(lines, idx, wordTime, motion) {
                    buildAnnotatedString {
                        if (wordTime != null) {
                            // Use only provider time tags. The parser's fallback end is an estimate.
                            line.words.forEachIndexed { wordIndex, w ->
                                val end = line.words.getOrNull(wordIndex + 1)?.startMs
                                    ?: lines.getOrNull(idx + 1)?.timeMs
                                val frac = when {
                                    wordTime < w.startMs -> 0f
                                    end == null || end <= w.startMs || !motion -> 1f
                                    else -> ((wordTime - w.startMs).toFloat() / (end - w.startMs)).coerceIn(0f, 1f)
                                }
                                val wordColor = androidx.compose.ui.graphics.lerp(
                                    Color.White.copy(alpha = 0.42f),
                                    Color.White,
                                    frac
                                )
                                withStyle(SpanStyle(color = wordColor)) {
                                    append(w.text)
                                }
                            }
                        } else {
                            append(line.text)
                        }
                    }
                }
                Text(
                    text = rendered,
                    color = ink,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 30.sp,
                    style = if (isCurrent && !inSelection && !Appearance.isMinimal && !Appearance.isLegacy) {
                        androidx.compose.ui.text.TextStyle(
                            shadow = androidx.compose.ui.graphics.Shadow(
                                color = tint.copy(alpha = .23f), offset = Offset.Zero, blurRadius = glowRadius
                            )
                        )
                    } else androidx.compose.ui.text.TextStyle.Default,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (inSelection) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                        .combinedClickable(
                            onClick = {
                                if (selectedRange != null) {
                                    onSelectRange(minOf(selectedRange.first, idx) to maxOf(selectedRange.second, idx))
                                } else if (isSynced && line.timeMs >= 0L) {
                                    followActive = true
                                    onSeek(line.timeMs)
                                }
                            },
                            onLongClick = {
                                onSelectRange(idx to idx)
                            }
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            if (lyrics.sourceLabel.isNotBlank()) {
                item {
                    Text(
                        "Source: ${lyrics.sourceLabel}${if (!isSynced) " · plain lyrics" else ""}",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 8.dp, start = 6.dp)
                    )
                }
            }
        }

        if (isSynced && !followActive && activeIdx >= 0) {
            Row(modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)) {
                TextButton(
                    onClick = { followActive = true },
                    modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = .76f))
                ) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Return to current", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Inline queue (reference que.webp): pinned current track, four mode pills,
// Continue Playing heading and upcoming-only list above the persistent deck.
// ---------------------------------------------------------------------------

@Composable
private fun InlineQueuePanel(
    viewModel: MusicViewModel,
    onOpenTrackMenu: (MusicTrack, Long?) -> Unit
) {
    val context = LocalContext.current
    val queue by MusicPlayerController.queue.collectAsState()
    val currentIndex by MusicPlayerController.currentIndex.collectAsState()
    val currentTrack by MusicPlayerController.currentTrack.collectAsState()
    val playingFrom by MusicPlayerController.playingFromLabel.collectAsState()
    val shuffle by MusicPlayerController.shuffleEnabled.collectAsState()
    val repeatMode by MusicPlayerController.repeatMode.collectAsState()
    val liked by viewModel.likedTracks.collectAsState()

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var selectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var addMenuOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var showSavePlaylistDialog by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }

    val likedKeys = remember(liked) { liked.mapTo(mutableSetOf()) { it.trackKey } }
    val upcoming = remember(queue, currentIndex) {
        if (currentIndex !in queue.indices) emptyList() else queue.subList(currentIndex + 1, queue.size)
    }

    // The current song is pinned above the list, so opening the queue or changing song starts at
    // next up and never requires scrolling past already-played songs.
    LaunchedEffect(currentTrack?.stableKey, queue.getOrNull(currentIndex)?.occurrenceId) {
        if (upcoming.isNotEmpty()) listState.scrollToItem(0)
    }
    // Drop selection for rows that left the queue (played, removed or cleared).
    LaunchedEffect(upcoming) {
        if (selectedIds.isNotEmpty()) {
            val alive = upcoming.map { it.occurrenceId }.toSet()
            selectedIds = selectedIds.intersect(alive)
        }
    }
    val scrolledAway by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 96 }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        val current = currentTrack
        if (current != null) {
            // The transport omits its own title and favorite while this row is visible.
            val currentLiked = liked.any { it.trackKey == current.stableKey }
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MusicArtwork(
                    url = current.artworkUrl,
                    fallbackLabel = current.title,
                    size = 52.dp,
                    shape = RoundedCornerShape(if (Appearance.isLegacy) 5.dp else 10.dp),
                    isRadio = current.isRadioStream,
                    targetPx = MusicArtworkUrls.CARD_ART_PX
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(current.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(current.artist, color = Color.White.copy(alpha = 0.68f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!current.isRadioStream) {
                    IconButton(onClick = { viewModel.toggleLikeTrack(current) }, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = if (currentLiked) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = if (currentLiked) "Remove from favorites" else "Add to favorites",
                            tint = if (currentLiked) BrandMusicGreen else Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                IconButton(onClick = { onOpenTrackMenu(current, null) }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Filled.MoreHoriz, contentDescription = "Song options", tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(24.dp))
                }
            }

            if (!current.isRadioStream && !current.isPodcast) {
                val autoQueueOn by MusicPlayerController.effectiveAutoQueueEnabled.collectAsState()
                val sleepRemainingMs by MusicPlayerController.sleepRemainingMs.collectAsState()
                val sleepEndOfTrack by MusicPlayerController.sleepEndOfTrack.collectAsState()
                var showQueueSleepPicker by remember { mutableStateOf(false) }

                // Issue 27: Final 4 equal-size pills: Shuffle | Repeat | ∞ Auto Queue | Sleep Timer.
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QueueTogglePill(
                        icon = Icons.Filled.Shuffle,
                        label = "Shuffle",
                        state = if (shuffle) "Shuffle on" else "Shuffle off",
                        active = shuffle,
                        onClick = { MusicPlayerController.toggleShuffle() },
                        modifier = Modifier.weight(1f)
                    )
                    QueueTogglePill(
                        icon = if (repeatMode == MusicRepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        label = "Repeat",
                        state = when (repeatMode) {
                            MusicRepeatMode.OFF -> "Repeat off"
                            MusicRepeatMode.ALL -> "Repeat all"
                            MusicRepeatMode.ONE -> "Repeat one"
                        },
                        active = repeatMode != MusicRepeatMode.OFF,
                        onClick = { MusicPlayerController.cycleRepeatMode() },
                        modifier = Modifier.weight(1f)
                    )
                    QueueTogglePill(
                        icon = Icons.Filled.AllInclusive,
                        label = "Auto Queue",
                        state = if (autoQueueOn) "Auto Queue on" else "Auto Queue off",
                        active = autoQueueOn,
                        onClick = { MusicPlayerController.toggleAutoQueue() },
                        modifier = Modifier.weight(1f)
                    )
                    val sleepActive = sleepRemainingMs != null || sleepEndOfTrack
                    val sleepShortLabel = when {
                        sleepEndOfTrack -> "End"
                        sleepRemainingMs != null -> {
                            val mins = ((sleepRemainingMs!! + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
                            if (mins >= 60) "${mins / 60}h${if (mins % 60 > 0) "${mins % 60}" else ""}" else "${mins}m"
                        }
                        else -> null
                    }
                    QueueTogglePill(
                        icon = Icons.Outlined.Bedtime,
                        label = "Sleep timer",
                        state = sleepShortLabel ?: "Off",
                        active = sleepActive,
                        badgeText = sleepShortLabel,
                        onClick = { MusicPlayerController.cycleSleepTimerPill() },
                        onLongClick = { showQueueSleepPicker = true },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (showQueueSleepPicker) {
                    SleepTimerDialog(onDismiss = { showQueueSleepPicker = false })
                }

                val autoPlayed = upcoming.any { it.fromAutoQueue }
                val headingSubtitle = when {
                    upcoming.isEmpty() && autoQueueOn -> "Auto Queue is on"
                    upcoming.isEmpty() -> "Queue is empty"
                    autoPlayed -> "From AutoPlay"
                    playingFrom.isNotBlank() && !playingFrom.equals("Live Radio", ignoreCase = true) -> "From $playingFrom"
                    else -> "From Queue"
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (upcoming.isEmpty()) "Up next" else "Continue playing",
                            color = Color.White,
                            fontSize = 16.sp,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(headingSubtitle, color = Color.White.copy(alpha = 0.62f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (upcoming.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                selectMode = !selectMode
                                selectedIds = emptySet()
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(if (selectMode) "Done" else "Select", color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (!selectMode) {
                            Box {
                                IconButton(onClick = { addMenuOpen = true }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Queue actions", tint = Color.White.copy(alpha = 0.92f), modifier = Modifier.size(24.dp))
                                }
                                DropdownMenu(expanded = addMenuOpen, onDismissRequest = { addMenuOpen = false }, containerColor = Appearance.palette.surface) {
                                    DropdownMenuItem(
                                        text = { Text("Save upcoming as playlist", color = TextPrimary) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = TextPrimary) },
                                        onClick = {
                                            addMenuOpen = false
                                            playlistName = ""
                                            selectedIds = upcoming.map { it.occurrenceId }.toSet()
                                            showSavePlaylistDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Clear upcoming", color = TextPrimary) },
                                        leadingIcon = { Icon(Icons.Filled.ClearAll, contentDescription = null, tint = TextPrimary) },
                                        onClick = { addMenuOpen = false; confirmClear = true }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectMode) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text("${selectedIds.size} selected", color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, modifier = Modifier.weight(1f))
                val allSelected = upcoming.isNotEmpty() && upcoming.all { it.occurrenceId in selectedIds }
                TextButton(onClick = {
                    selectedIds = if (allSelected) emptySet() else upcoming.map { it.occurrenceId }.toSet()
                }) { Text(if (allSelected) "Clear" else "Select all", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp) }
                TextButton(
                    enabled = selectedIds.isNotEmpty(),
                    onClick = { playlistName = ""; showSavePlaylistDialog = true }
                ) {
                    Text(
                        "Save playlist",
                        color = if (selectedIds.isEmpty()) Color.White.copy(alpha = 0.4f) else BrandMusicGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 2.dp, bottom = 18.dp)
            ) {
                itemsIndexed(upcoming, key = { _, item -> item.occurrenceId }) { _, item ->
                    QueueUpcomingRow(
                        item = item,
                        liked = item.track.stableKey in likedKeys,
                        onFavorite = { viewModel.toggleLikeTrack(item.track) },
                        currentIndex = currentIndex,
                        queue = queue,
                        selectMode = selectMode,
                        selected = item.occurrenceId in selectedIds,
                        onToggleSelect = {
                            selectedIds = if (item.occurrenceId in selectedIds) selectedIds - item.occurrenceId else selectedIds + item.occurrenceId
                        },
                        onPlay = { MusicPlayerController.jumpToQueueOccurrence(context, item.occurrenceId) },
                        onOpenMenu = { onOpenTrackMenu(item.track, item.occurrenceId) },
                        onMove = { from, to -> MusicPlayerController.moveQueueItem(from, to) }
                    )
                }
                if (upcoming.isEmpty()) {
                    item(key = "queue_empty") {
                        val emptyAutoOn by MusicPlayerController.effectiveAutoQueueEnabled.collectAsState()
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(34.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("Nothing else is queued.", color = Color.White.copy(alpha = 0.78f), fontSize = 14.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (emptyAutoOn) "Similar songs are added automatically as you listen."
                                else "Turn on Auto Queue to keep similar music playing.",
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
            QueueReturnToCurrentChip(
                visible = upcoming.isNotEmpty() && scrolledAway,
                onClick = {
                    // Returns to the pinned current track header and next-up row.
                    if (upcoming.isNotEmpty()) {
                        scope.launch {
                            if (Appearance.animationsEnabled) listState.animateScrollToItem(0)
                            else listState.scrollToItem(0)
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
            )
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = Appearance.palette.surface,
            title = { Text("Clear upcoming queue?", color = TextPrimary) },
            text = { Text("Keeps the current song playing and removes upcoming items.", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = { MusicPlayerController.clearUpcoming(); confirmClear = false }) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }

    if (showSavePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showSavePlaylistDialog = false },
            containerColor = Appearance.palette.surface,
            title = { Text("Save as playlist", color = TextPrimary) },
            text = {
                Column {
                    Text("${selectedIds.size} selected songs will be saved in queue order.", color = TextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = playlistName,
                        onValueChange = { playlistName = it },
                        placeholder = { Text("Playlist name", color = TextSecondary) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = playlistName.isNotBlank() && selectedIds.isNotEmpty(),
                    onClick = {
                        val tracks = queue.filter { it.occurrenceId in selectedIds }.map { it.track }
                        val name = playlistName.trim()
                        if (tracks.isNotEmpty() && name.isNotEmpty()) {
                            viewModel.createPlaylistWithTracks(name, tracks) { _ ->
                                Toast.makeText(context, "Saved \"$name\"", Toast.LENGTH_SHORT).show()
                            }
                        }
                        showSavePlaylistDialog = false
                        selectedIds = emptySet()
                        selectMode = false
                    }
                ) { Text("Save", color = BrandMusicGreen) }
            },
            dismissButton = { TextButton(onClick = { showSavePlaylistDialog = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }
}

/** Reference queue mode pill: rounded capsule, white fill with dark ink when active. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueTogglePill(
    icon: ImageVector,
    label: String,
    state: String,
    active: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    badgeText: String? = null,
    modifier: Modifier = Modifier
) {
    val duration = if (Appearance.animationsEnabled) 180 else 0
    val fill by animateColorAsState(
        targetValue = if (active) LocalPlayerTint.current else Color.White.copy(alpha = 0.12f),
        animationSpec = tween(duration),
        label = "queue_pill_fill"
    )
    val ink by animateColorAsState(
        targetValue = if (active) Color(0xFF101114) else Color.White,
        animationSpec = tween(duration),
        label = "queue_pill_ink"
    )
    Box(
        modifier = modifier
            .height(46.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .semantics {
                contentDescription = label
                stateDescription = state
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(if (Appearance.isLegacy) 5.dp else 12.dp))
                .background(fill),
            contentAlignment = Alignment.Center
        ) {
            if (!badgeText.isNullOrBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
                    Text(badgeText, color = ink, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            } else {
                Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueUpcomingRow(
    item: MusicQueueItem,
    liked: Boolean,
    onFavorite: () -> Unit,
    currentIndex: Int,
    queue: List<MusicQueueItem>,
    selectMode: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onPlay: () -> Unit,
    onOpenMenu: () -> Unit,
    onMove: (from: Int, to: Int) -> Unit
) {
    val latestQueue by rememberUpdatedState(queue)
    val drag = rememberMusicDrag()
    var rowHeightPx by remember { mutableIntStateOf(0) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { rowHeightPx = it.height }
            .graphicsLayer { translationY = drag.distance }
            .background(if (selected) Color.White.copy(alpha = 0.10f) else Color.Transparent)
            .combinedClickable(
                onClick = { if (selectMode) onToggleSelect() else onPlay() },
                onLongClick = { if (!selectMode) onOpenMenu() }
            )
            .padding(start = 16.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectMode) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onToggleSelect() },
                colors = CheckboxDefaults.colors(checkedColor = BrandMusicGreen, checkmarkColor = Color.White),
                modifier = Modifier.padding(end = 6.dp)
            )
        }
        MusicArtwork(
            url = item.track.artworkUrl,
            fallbackLabel = item.track.title,
            size = 44.dp,
            shape = musicRowShape,
            isRadio = item.track.isRadioStream,
            targetPx = MusicArtworkUrls.ROW_ART_PX
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.track.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (item.fromAutoQueue) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.AllInclusive, contentDescription = "Added by Auto Queue", tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(14.dp))
                }
            }
            Text(
                item.track.artist,
                color = Color.White.copy(alpha = 0.64f),
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!selectMode) {
            if (!item.track.isRadioStream && !item.track.isPodcast) {
                IconButton(onClick = onFavorite, modifier = Modifier.size(44.dp)) {
                    Icon(if (liked) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        if (liked) "Remove from favorites" else "Add to favorites",
                        Modifier.size(21.dp), tint = if (liked) BrandMusicGreen else Color.White.copy(alpha = .8f))
                }
            }
            IconButton(onClick = onOpenMenu, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Filled.MoreHoriz, "Track options", Modifier.size(22.dp), tint = Color.White)
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .semantics {
                        contentDescription = "Reorder ${item.track.title}"
                        val index = queue.indexOfFirst { it.occurrenceId == item.occurrenceId }
                        customActions = buildList {
                            if (index > currentIndex + 1) add(CustomAccessibilityAction("Move up") {
                                onMove(index, index - 1)
                                true
                            })
                            if (index > currentIndex && index < queue.lastIndex) add(CustomAccessibilityAction("Move down") {
                                onMove(index, index + 1)
                                true
                            })
                        }
                    }
                    .pointerInput(item.occurrenceId, currentIndex) {
                        detectDragGestures(
                            onDragStart = { drag.move(0f) },
                            onDragCancel = { drag.settle() },
                            onDragEnd = { drag.settle() },
                            onDrag = { change, delta ->
                                change.consume()
                                val rowHeight = rowHeightPx.coerceAtLeast(1).toFloat()
                                val offset = drag.distance + delta.y
                                val from = latestQueue.indexOfFirst { it.occurrenceId == item.occurrenceId }
                                val direction = if (kotlin.math.abs(offset) > rowHeight * .56f) (offset / rowHeight).roundToInt().coerceIn(-1, 1) else 0
                                val to = from + direction
                                if (direction != 0 && from > currentIndex && to in (currentIndex + 1)..latestQueue.lastIndex) {
                                    onMove(from, to)
                                    drag.move(offset - direction * rowHeight)
                                } else drag.move(offset.coerceIn(-rowHeight * .5f, rowHeight * .5f))
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.DragHandle, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Floating "Return to current" chip; top-level so the plain AnimatedVisibility overload is used. */
@Composable
private fun QueueReturnToCurrentChip(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(if (Appearance.animationsEnabled) 160 else 0)),
        exit = fadeOut(tween(if (Appearance.animationsEnabled) 120 else 0)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = null, tint = BrandMusicGreen, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Return to current", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
