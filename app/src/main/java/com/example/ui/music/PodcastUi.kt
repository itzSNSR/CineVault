package com.example.ui.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.PodcastDownloadEntity
import com.example.data.local.PodcastEpisodeProgressEntity
import com.example.data.local.PodcastFollowEntity
import com.example.data.model.MusicTrack
import com.example.data.model.PodcastBrowseLanguage
import com.example.data.model.PodcastEpisode
import com.example.data.model.PodcastShow
import com.example.music.MusicPlayerController
import com.example.ui.components.ActivePlaybackDeleteDialog
import com.example.ui.theme.*
import com.example.ui.viewmodel.PodcastViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Free Podcasts page, shown from the Radio screen's "Podcasts" card.
 *
 * Discovery and search use the free Apple Podcasts catalogue. Episodes come from each
 * show's public RSS feed. Playback uses the shared Media3 player and notification in a
 * separate podcast context (never Auto Queue), with speed, skip, sleep timer, local
 * follow, continue listening, position restore and offline downloads.
 */
@Composable
fun PodcastSection(
    bottomPadding: Dp,
    podcastViewModel: PodcastViewModel = viewModel()
) {
    val context = LocalContext.current
    val follows by podcastViewModel.follows.collectAsState()
    val progressList by podcastViewModel.progressList.collectAsState()
    val downloads by podcastViewModel.downloads.collectAsState()
    val currentTrack by MusicPlayerController.currentTrack.collectAsState()
    val isPlaying by MusicPlayerController.isPlaying.collectAsState()
    val sleepEndEpochMs by MusicPlayerController.sleepEndEpochMs.collectAsState()
    val sleepEndOfTrack by MusicPlayerController.sleepEndOfTrack.collectAsState()

    var showSleepDialog by remember { mutableStateOf(false) }
    var showFeedBox by remember { mutableStateOf(false) }
    var showContinueScreen by remember { mutableStateOf(false) }
    var feedUrl by remember { mutableStateOf("") }
    var pendingStopDeleteEpisodeKey by remember { mutableStateOf<Pair<String, String>?>(null) }
    val podScope = rememberCoroutineScope()

    fun requestDeletePodcastDownload(episodeKey: String, title: String) {
        val activePodKey = MusicPlayerController.currentTrack.value?.takeIf { it.isPodcast }?.podcastEpisodeKey
        if (activePodKey == episodeKey) {
            pendingStopDeleteEpisodeKey = episodeKey to title
        } else {
            podcastViewModel.deleteDownload(episodeKey)
        }
    }

    LaunchedEffect(Unit) { podcastViewModel.initIfNeeded() }

    Column(modifier = Modifier.fillMaxSize()) {
        val current = currentTrack
        if (current != null && current.isPodcast) {
            PodcastNowPlayingBar(
                track = current,
                isPlaying = isPlaying,
                speed = podcastViewModel.playbackSpeed,
                sleepLabel = when {
                    sleepEndOfTrack -> "Sleep timer: end of episode"
                    sleepEndEpochMs != null -> "Sleep timer: on"
                    else -> "Sleep timer: off"
                },
                onSeekBack = { MusicPlayerController.seekBy(-10_000L) },
                onPlayPause = { MusicPlayerController.togglePlayPause(context) },
                onSeekForward = { MusicPlayerController.seekBy(30_000L) },
                onCycleSpeed = { podcastViewModel.cycleSpeed() },
                onOpenSleep = { showSleepDialog = true }
            )
        }
        val show = podcastViewModel.selectedShow
        if (show != null) {
            PodcastShowDetail(
                show = show,
                episodes = podcastViewModel.episodes,
                isLoading = podcastViewModel.isLoadingEpisodes,
                error = podcastViewModel.episodeError,
                isFollowed = follows.any { it.showId == show.id },
                downloads = downloads,
                downloadingKeys = podcastViewModel.downloadingKeys,
                downloadProgress = podcastViewModel.downloadProgress,
                downloadError = podcastViewModel.downloadError,
                currentEpisodeKey = current?.takeIf { it.isPodcast }?.podcastEpisodeKey,
                isPlaying = isPlaying,
                bottomPadding = bottomPadding,
                onBack = { podcastViewModel.closeShow() },
                onToggleFollow = { podcastViewModel.toggleFollow(show) },
                onRetry = { podcastViewModel.retryEpisodes() },
                onPlayEpisode = { ep ->
                    if (current?.isPodcast == true && current.podcastEpisodeKey == ep.episodeKey) {
                        MusicPlayerController.togglePlayPause(context)
                    } else {
                        podcastViewModel.playEpisode(ep)
                    }
                },
                onDownload = { ep -> podcastViewModel.downloadEpisode(ep) },
                onDeleteDownload = { key ->
                    val label = podcastViewModel.episodes.firstOrNull { it.episodeKey == key }?.title
                        ?: downloads.firstOrNull { it.episodeKey == key }?.episodeTitle
                        ?: "Podcast episode"
                    requestDeletePodcastDownload(key, label)
                },
                onDismissDownloadError = { podcastViewModel.dismissDownloadError() }
            )
        } else if (showContinueScreen) {
            PodcastContinueListeningScreen(
                progressList = progressList,
                currentEpisodeKey = current?.takeIf { it.isPodcast }?.podcastEpisodeKey,
                bottomPadding = bottomPadding,
                onBack = { showContinueScreen = false },
                onResume = { ep -> podcastViewModel.resumeFromProgress(ep) },
                onRemove = { key -> podcastViewModel.removeProgress(key) }
            )
        } else {
            PodcastDiscovery(
                viewModel = podcastViewModel,
                follows = follows,
                progressList = progressList,
                downloads = downloads,
                bottomPadding = bottomPadding,
                showFeedBox = showFeedBox,
                feedUrl = feedUrl,
                onToggleFeedBox = { showFeedBox = !showFeedBox },
                onFeedUrlChange = { feedUrl = it },
                onAddFeed = { podcastViewModel.addFeedByUrl(feedUrl) },
                onOpenContinueListening = { showContinueScreen = true },
                onDeleteDownload = { key, title -> requestDeletePodcastDownload(key, title) }
            )
        }
    }

    pendingStopDeleteEpisodeKey?.let { (key, title) ->
        ActivePlaybackDeleteDialog(
            fileLabel = title,
            onCancel = { pendingStopDeleteEpisodeKey = null },
            onStopAndDelete = {
                pendingStopDeleteEpisodeKey = null
                podScope.launch {
                    MusicPlayerController.stop(context)
                    delay(150L)
                    podcastViewModel.deleteDownload(key)
                }
            }
        )
    }

    if (showSleepDialog) {
        PodcastSleepDialog(onDismiss = { showSleepDialog = false })
    }
}

// ---------------------------------------------------------------- now playing

@Composable
private fun PodcastNowPlayingBar(
    track: MusicTrack,
    isPlaying: Boolean,
    speed: Float,
    sleepLabel: String,
    onSeekBack: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekForward: () -> Unit,
    onCycleSpeed: () -> Unit,
    onOpenSleep: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Appearance.palette.surface)
            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MusicArtwork(track.artworkUrl, track.album.ifBlank { track.title }, 40.dp, shape = RoundedCornerShape(9.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                track.title,
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                track.artist,
                color = TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onSeekBack, modifier = Modifier.size(38.dp)) {
            Icon(Icons.Filled.Replay10, contentDescription = "Back 10 seconds", tint = TextPrimary, modifier = Modifier.size(21.dp))
        }
        IconButton(onClick = onPlayPause, modifier = Modifier.size(40.dp)) {
            Icon(
                if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isPlaying) "Pause episode" else "Play episode",
                tint = BrandMusicGreen,
                modifier = Modifier.size(26.dp)
            )
        }
        IconButton(onClick = onSeekForward, modifier = Modifier.size(38.dp)) {
            Icon(Icons.Filled.Forward30, contentDescription = "Forward 30 seconds", tint = TextPrimary, modifier = Modifier.size(21.dp))
        }
        TextButton(onClick = onCycleSpeed, contentPadding = PaddingValues(horizontal = 6.dp)) {
            Text(formatSpeed(speed), color = AccentContent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        IconButton(onClick = onOpenSleep, modifier = Modifier.size(38.dp)) {
            Icon(Icons.Filled.Timer, contentDescription = sleepLabel, tint = TextSecondary, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PodcastSleepDialog(onDismiss: () -> Unit) {
    val options = listOf(
        "Turn off" to -1,
        "10 minutes" to 10,
        "20 minutes" to 20,
        "30 minutes" to 30,
        "45 minutes" to 45,
        "60 minutes" to 60,
        "End of episode" to 0
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Appearance.palette.surface,
        title = { Text("Sleep timer", color = TextPrimary) },
        text = {
            Column {
                options.forEach { (label, minutes) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                when {
                                    minutes < 0 -> MusicPlayerController.cancelSleepTimer()
                                    minutes == 0 -> MusicPlayerController.setSleepTimerEndOfTrack()
                                    else -> MusicPlayerController.setSleepTimerMinutes(minutes)
                                }
                                onDismiss()
                            }
                            .padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Timer,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(label, color = TextPrimary, fontSize = 15.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = TextSecondary) } }
    )
}

// ---------------------------------------------------------------- discovery

@Composable
private fun PodcastDiscovery(
    viewModel: PodcastViewModel,
    follows: List<PodcastFollowEntity>,
    progressList: List<PodcastEpisodeProgressEntity>,
    downloads: List<PodcastDownloadEntity>,
    bottomPadding: Dp,
    showFeedBox: Boolean,
    feedUrl: String,
    onToggleFeedBox: () -> Unit,
    onFeedUrlChange: (String) -> Unit,
    onAddFeed: () -> Unit,
    onOpenContinueListening: () -> Unit,
    onDeleteDownload: (String, String) -> Unit
) {
    val context = LocalContext.current
    val continueItems = progressList.filter { item ->
        !item.isFinished && item.positionMs >= 5_000L &&
            (item.durationSec <= 0L || item.positionMs < item.durationSec * 1000L - 10_000L)
    }

    LazyColumn(
        contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "pod_search_row") {
            var showPodOverflow by remember { mutableStateOf(false) }
            var showPodInfo by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PodcastSearchField(
                    value = viewModel.query,
                    onValueChange = { viewModel.updateQuery(it) },
                    onClear = { viewModel.clearQuery() },
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { showPodInfo = true }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.Info, contentDescription = "Podcast search tip", tint = AccentContent, modifier = Modifier.size(19.dp))
                }
                Box {
                    IconButton(onClick = { showPodOverflow = true }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Podcast options", tint = TextPrimary, modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(
                        expanded = showPodOverflow,
                        onDismissRequest = { showPodOverflow = false },
                        containerColor = Appearance.palette.surface
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (showFeedBox) "Hide RSS link" else "Add podcast by link", color = TextPrimary) },
                            onClick = { showPodOverflow = false; onToggleFeedBox() }
                        )
                        DropdownMenuItem(
                            text = { Text("Refresh", color = TextPrimary) },
                            onClick = { showPodOverflow = false; viewModel.refresh() }
                        )
                    }
                }
            }
            if (showPodInfo) {
                AlertDialog(
                    onDismissRequest = { showPodInfo = false },
                    containerColor = Appearance.palette.surface,
                    shape = RoundedCornerShape(if (Appearance.isLegacy) 10.dp else 18.dp),
                    title = { Text("Finding podcasts", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
                    text = {
                        Text(
                            "Can't find your podcast? Some shows may be missing from filtered results. Search by podcast name, language or keyword.",
                            color = TextSecondary,
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { showPodInfo = false }) { Text("Got it", color = AccentContent) }
                    }
                )
            }
        }

        viewModel.feedNotice?.let { notice ->
            item(key = "pod_feed_notice") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(notice, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { viewModel.dismissFeedNotice() }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        if (showFeedBox) {
            item(key = "pod_feed_box") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = feedUrl,
                        onValueChange = onFeedUrlChange,
                        placeholder = { Text("https://example.com/feed.xml", color = TextSecondary, fontSize = 12.sp) },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = TextPrimary, fontSize = 13.sp),
                        colors = podcastFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onAddFeed, enabled = !viewModel.isProbingFeed) {
                        Text(if (viewModel.isProbingFeed) "Checking…" else "Load", color = BrandMusicGreen, fontSize = 13.sp)
                    }
                }
            }
        }

        item(key = "pod_categories") {
            PodcastFilters(
                category = viewModel.selectedCategory,
                languageCode = viewModel.selectedLanguageCode,
                onCategory = viewModel::selectCategory,
                onLanguage = viewModel::selectLanguage
            )
        }

        if (continueItems.isNotEmpty()) {
            // Issue 22: Single concise entry on Podcast Home opening the separate grouped screen.
            val groupedContinue = continueItems.groupBy { it.showId }
            val lead = continueItems.first()
            item(key = "pod_continue_entry") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
                        .clip(RoundedCornerShape(if (Appearance.isLegacy) 10.dp else 16.dp))
                        .background(Appearance.palette.surface)
                        .clickable(onClick = onOpenContinueListening)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MusicArtwork(
                        lead.showArtworkUrl.ifBlank { lead.artworkUrl },
                        lead.showTitle,
                        50.dp,
                        shape = RoundedCornerShape(10.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Continue Listening",
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "${continueItems.size} unfinished across ${groupedContinue.size} ${if (groupedContinue.size == 1) "show" else "shows"} · ${lead.showTitle}",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = "Open Continue Listening",
                        tint = AccentContent
                    )
                }
            }
        }

        if (follows.isNotEmpty()) {
            item(key = "pod_followed_hdr") {
                PodcastSectionHeader("Followed podcasts")
            }
            item(key = "pod_followed_rail") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(follows, key = { "fol_${it.showId}" }) { follow ->
                        FollowedShowCard(follow) { viewModel.openShow(follow.toShow()) }
                    }
                }
            }
        }

        if (downloads.isNotEmpty()) {
            item(key = "pod_downloads_hdr") {
                PodcastSectionHeader("Downloaded episodes")
            }
            items(downloads.take(30), key = { "pdl_${it.episodeKey}" }) { dl ->
                DownloadedEpisodeRow(
                    item = dl,
                    isCurrent = MusicPlayerController.currentTrack.value?.podcastEpisodeKey == dl.episodeKey,
                    onPlay = {
                        if (MusicPlayerController.currentTrack.value?.podcastEpisodeKey == dl.episodeKey) {
                            MusicPlayerController.togglePlayPause(context)
                        } else {
                            viewModel.playEpisode(
                                dl.toEpisode(),
                                queue = downloads.map { it.toEpisode() },
                                startPositionMs = progressList.firstOrNull { p -> p.episodeKey == dl.episodeKey && !p.isFinished }?.positionMs
                            )
                        }
                    },
                    onRemove = { onDeleteDownload(dl.episodeKey, dl.episodeTitle) }
                )
            }
        }

        item(key = "pod_results_hdr") {
            val q = viewModel.query.trim()
            val heading = when {
                q.isNotBlank() -> "Podcast results"
                viewModel.selectedCategory != "All" -> viewModel.selectedCategory
                else -> "Top podcasts · " + PodcastBrowseLanguage.fromCode(viewModel.selectedLanguageCode).label
            }
            PodcastSectionHeader(heading)
        }

        when {
            viewModel.isLoading && viewModel.shows.isEmpty() -> item(key = "pod_loading") {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(4) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Appearance.palette.surfaceElevated)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.72f)
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Appearance.palette.surfaceElevated)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.45f)
                                        .height(11.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Appearance.palette.surfaceElevated.copy(alpha = 0.7f))
                                )
                            }
                        }
                    }
                }
            }
            viewModel.shows.isEmpty() -> item(key = "pod_empty") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Filled.Podcasts, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        viewModel.error ?: "No podcasts to show yet.",
                        color = TextSecondary,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { viewModel.retryDiscovery() }) {
                        Text("Retry", color = BrandMusicGreen)
                    }
                }
            }
            else -> {
                // Issue 21: Artwork-led Popular shelf above the full discovery list.
                val popularRail = viewModel.shows.take(8)
                if (popularRail.size >= 3 && viewModel.query.isBlank()) {
                    item(key = "pod_popular_rail") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(popularRail, key = { "pop_${it.id}" }) { show ->
                                Column(
                                    modifier = Modifier
                                        .width(124.dp)
                                        .clickable { viewModel.openShow(show) }
                                ) {
                                    MusicArtwork(
                                        show.artworkUrl,
                                        show.title,
                                        124.dp,
                                        shape = RoundedCornerShape(14.dp),
                                        targetPx = MusicArtworkUrls.CARD_ART_PX
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        show.title,
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 16.sp
                                    )
                                    if (show.artist.isNotBlank()) {
                                        Text(
                                            show.artist,
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "pod_discover_subhdr") {
                    PodcastSectionHeader(if (viewModel.query.isBlank()) "Discover shows" else "All matches")
                }
                items(viewModel.shows, key = { "show_${it.id}" }) { show ->
                    PodcastShowRow(
                        show = show,
                        followed = follows.any { it.showId == show.id },
                        onOpen = { viewModel.openShow(show) },
                        onToggleFollow = { viewModel.toggleFollow(show) }
                    )
                }
                if (viewModel.error != null) {
                    item(key = "pod_results_err") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(viewModel.error.orEmpty(), color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { viewModel.retryDiscovery() }) {
                                Text("Retry", color = BrandMusicGreen, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PodcastSectionHeader(title: String) {
    Text(
        title,
        color = TextPrimary,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)
    )
}

@Composable
private fun PodcastSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text("Search podcasts", color = TextSecondary, fontSize = 13.sp) },
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(color = TextPrimary, fontSize = 13.sp),
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = onClear, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear podcast search", tint = TextSecondary, modifier = Modifier.size(16.dp))
                }
            }
        } else null,
        shape = RoundedCornerShape(12.dp),
        colors = podcastFieldColors(),
        modifier = modifier.height(52.dp)
    )
}

@Composable
private fun podcastFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedContainerColor = Appearance.palette.surface,
    unfocusedContainerColor = Appearance.palette.surface,
    focusedBorderColor = AccentContent,
    unfocusedBorderColor = Appearance.palette.outline
)

@Composable
private fun PodcastShowRow(
    show: PodcastShow,
    followed: Boolean,
    onOpen: () -> Unit,
    onToggleFollow: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MusicArtwork(show.artworkUrl, show.title, 60.dp, shape = RoundedCornerShape(12.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                show.title,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (show.artist.isNotBlank()) {
                Text(show.artist, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val meta = listOfNotNull(
                show.primaryGenre.takeIf { it.isNotBlank() } ?: show.genres.substringBefore(",").trim().takeIf { it.isNotBlank() },
                show.trackCount.takeIf { it > 0 }?.let { "$it episodes" }
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(meta, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(onClick = onToggleFollow, modifier = Modifier.size(44.dp)) {
            Icon(
                if (followed) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                contentDescription = if (followed) "Unfollow podcast" else "Follow podcast",
                tint = if (followed) BrandMusicGreen else TextSecondary,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun FollowedShowCard(follow: PodcastFollowEntity, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(96.dp).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        MusicArtwork(follow.artworkUrl, follow.title, 86.dp, shape = RoundedCornerShape(14.dp))
        Spacer(Modifier.height(5.dp))
        Text(
            follow.title,
            color = TextPrimary,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ContinueListeningRow(
    item: PodcastEpisodeProgressEntity,
    isCurrent: Boolean,
    onResume: () -> Unit,
    onRemove: () -> Unit
) {
    val remainingMin = if (item.durationSec > 0L) {
        ((item.durationSec * 1000L - item.positionMs).coerceAtLeast(0L) / 60_000L).toInt()
    } else -1
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onResume)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MusicArtwork(item.artworkUrl.ifBlank { item.showArtworkUrl }, item.showTitle, 50.dp, shape = RoundedCornerShape(10.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.episodeTitle,
                color = if (isCurrent) BrandMusicGreen else TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(item.showTitle, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (remainingMin >= 0) "${formatPosition(item.positionMs)} played · $remainingMin min left" else "${formatPosition(item.positionMs)} played",
                color = TextSecondary,
                fontSize = 11.sp
            )
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Remove from continue listening", tint = TextSecondary, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onResume, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Filled.PlayArrow, contentDescription = "Resume episode", tint = BrandMusicGreen, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun DownloadedEpisodeRow(
    item: PodcastDownloadEntity,
    isCurrent: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MusicArtwork(item.artworkUrl.ifBlank { item.showArtworkUrl }, item.showTitle, 46.dp, shape = RoundedCornerShape(10.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.episodeTitle,
                color = if (isCurrent) BrandMusicGreen else TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sizeMb = item.sizeBytes / (1024f * 1024f)
            Text(
                listOfNotNull(
                    item.showTitle.takeIf { it.isNotBlank() },
                    "Downloaded",
                    if (item.sizeBytes > 0L) String.format(Locale.US, "%.1f MB", sizeMb) else null
                ).joinToString(" · "),
                color = TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Remove download", tint = TextSecondary, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onPlay, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Filled.PlayArrow, contentDescription = "Play downloaded episode", tint = BrandMusicGreen, modifier = Modifier.size(24.dp))
        }
    }
}

// ---------------------------------------------------------------- continue listening (separate screen)

/**
 * Issue 22: Dedicated Continue Listening screen grouped by podcast show into
 * folder-like cards. Shows only unfinished episodes with progress & remaining time.
 */
@Composable
private fun PodcastContinueListeningScreen(
    progressList: List<PodcastEpisodeProgressEntity>,
    currentEpisodeKey: String?,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onResume: (PodcastEpisodeProgressEntity) -> Unit,
    onRemove: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val unfinished = remember(progressList) {
        progressList.filter { item ->
            !item.isFinished && item.positionMs >= 5_000L &&
                (item.durationSec <= 0L || item.positionMs < item.durationSec * 1000L - 10_000L)
        }
    }
    val grouped = remember(unfinished) { unfinished.groupBy { it.showId.ifBlank { it.showTitle } } }
    var expandedShowIds by remember { mutableStateOf(setOf<String>()) }

    LazyColumn(
        contentPadding = PaddingValues(bottom = bottomPadding),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "cl_top") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to podcasts", tint = TextPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Continue Listening", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${unfinished.size} unfinished across ${grouped.size} ${if (grouped.size == 1) "show" else "shows"}",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }
        if (grouped.isEmpty()) {
            item(key = "cl_empty") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Filled.Podcasts, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("All caught up — no unfinished episodes.", color = TextSecondary, fontSize = 14.sp)
                }
            }
        } else {
            grouped.forEach { (groupKey, eps) ->
                val lead = eps.first()
                val isExpanded = groupKey in expandedShowIds || grouped.size == 1
                item(key = "cl_show_$groupKey") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 5.dp)
                            .clip(RoundedCornerShape(if (Appearance.isLegacy) 10.dp else 16.dp))
                            .background(Appearance.palette.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedShowIds = if (groupKey in expandedShowIds) expandedShowIds - groupKey else expandedShowIds + groupKey
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicArtwork(
                                lead.showArtworkUrl.ifBlank { lead.artworkUrl },
                                lead.showTitle,
                                52.dp,
                                shape = RoundedCornerShape(10.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    lead.showTitle,
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${eps.size} unfinished ${if (eps.size == 1) "episode" else "episodes"}",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Icon(
                                if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (isExpanded) "Collapse" else "Expand",
                                tint = TextSecondary
                            )
                        }
                        if (isExpanded) {
                            eps.forEach { item ->
                                val progress = if (item.durationSec > 0L) {
                                    (item.positionMs.toFloat() / (item.durationSec * 1000f)).coerceIn(0f, 1f)
                                } else 0f
                                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                                    ContinueListeningRow(
                                        item = item,
                                        isCurrent = currentEpisodeKey == item.episodeKey,
                                        onResume = { onResume(item) },
                                        onRemove = { onRemove(item.episodeKey) }
                                    )
                                    if (item.durationSec > 0L) {
                                        LinearProgressIndicator(
                                            progress = { progress },
                                            color = BrandMusicGreen,
                                            trackColor = Appearance.palette.outline.copy(alpha = 0.25f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp)
                                                .height(3.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- show detail

@Composable
private fun PodcastShowDetail(
    show: PodcastShow,
    episodes: List<PodcastEpisode>,
    isLoading: Boolean,
    error: String?,
    isFollowed: Boolean,
    downloads: List<PodcastDownloadEntity>,
    downloadingKeys: Set<String>,
    downloadProgress: Map<String, Float>,
    downloadError: String?,
    currentEpisodeKey: String?,
    isPlaying: Boolean,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onToggleFollow: () -> Unit,
    onRetry: () -> Unit,
    onPlayEpisode: (PodcastEpisode) -> Unit,
    onDownload: (PodcastEpisode) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onDismissDownloadError: () -> Unit
) {
    val progressMap = downloadProgress
    LazyColumn(
        contentPadding = PaddingValues(bottom = bottomPadding),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "show_top") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to podcasts", tint = TextPrimary, modifier = Modifier.size(22.dp))
                }
                Text("Podcast", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = onToggleFollow,
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Icon(
                        if (isFollowed) Icons.Filled.Check else Icons.Filled.BookmarkBorder,
                        contentDescription = null,
                        tint = if (isFollowed) BrandMusicGreen else AccentContent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (isFollowed) "Following" else "Follow", color = TextPrimary, fontSize = 13.sp)
                }
            }
        }
        item(key = "show_info") {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                MusicArtwork(show.artworkUrl, show.title, 104.dp, shape = RoundedCornerShape(16.dp))
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        show.title,
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (show.artist.isNotBlank()) {
                        Text(show.artist, color = TextSecondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (show.genres.isNotBlank()) {
                        Text(show.genres, color = TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (episodes.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = BrandMusicGreen, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "Play latest · ${episodes.size} episodes",
                                color = BrandMusicGreen,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable { onPlayEpisode(episodes.first()) }
                            )
                        }
                    }
                    Text(
                        "Episodes play from the show's public RSS feed. Free, no login.",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
        if (downloadError != null) {
            item(key = "show_dl_err") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(downloadError, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismissDownloadError) {
                        Text("Dismiss", color = AccentContent, fontSize = 12.sp)
                    }
                }
            }
        }
        when {
            isLoading -> item(key = "show_loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = BrandMusicGreen, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                }
            }
            error != null && episodes.isEmpty() -> item(key = "show_error") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(error, color = TextSecondary, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onRetry) {
                        Text("Retry", color = BrandMusicGreen)
                    }
                }
            }
            episodes.isEmpty() -> item(key = "show_empty") {
                Text(
                    "No playable episodes were found in this podcast feed.",
                    color = TextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp)
                )
            }
            else -> {
                item(key = "show_eps_hdr") { PodcastSectionHeader("Episodes") }
                items(episodes, key = { "ep_${it.episodeKey}" }) { episode ->
                    val downloaded = downloads.any { it.episodeKey == episode.episodeKey }
                    val downloading = episode.episodeKey in downloadingKeys
                    PodcastEpisodeRow(
                        episode = episode,
                        isCurrent = currentEpisodeKey == episode.episodeKey,
                        isPlaying = isPlaying && currentEpisodeKey == episode.episodeKey,
                        downloaded = downloaded,
                        downloading = downloading,
                        downloadFraction = progressMap[episode.episodeKey],
                        onPlay = { onPlayEpisode(episode) },
                        onDownload = { onDownload(episode) },
                        onDeleteDownload = { onDeleteDownload(episode.episodeKey) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PodcastEpisodeRow(
    episode: PodcastEpisode,
    isCurrent: Boolean,
    isPlaying: Boolean,
    downloaded: Boolean,
    downloading: Boolean,
    downloadFraction: Float?,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onDeleteDownload: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(start = 16.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MusicArtwork(episode.bestArtworkUrl, episode.showTitle, 48.dp, shape = RoundedCornerShape(10.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                episode.title,
                color = if (isCurrent) BrandMusicGreen else TextPrimary,
                fontSize = 14.sp,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val meta = buildList {
                if (episode.publishedAt > 0L) add(formatPodcastDate(episode.publishedAt))
                if (episode.durationSec > 0L) add(formatPodcastDuration(episode.durationSec))
                if (downloaded) add("Downloaded")
                if (downloading) add("Downloading…")
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(meta, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (episode.description.isNotBlank()) {
                Text(
                    episode.description,
                    color = TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        when {
            downloading -> Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                val frac = downloadFraction
                if (frac != null && frac in 0.01f..0.99f) {
                    CircularProgressIndicator(
                        progress = { frac },
                        color = BrandMusicGreen,
                        trackColor = Appearance.palette.outline.copy(alpha = 0.28f),
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    CircularProgressIndicator(color = BrandMusicGreen, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                }
            }
            downloaded -> IconButton(onClick = onDeleteDownload, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Filled.DownloadDone,
                    contentDescription = "Downloaded. Tap to remove the offline copy",
                    tint = BrandMusicGreen,
                    modifier = Modifier.size(20.dp)
                )
            }
            else -> IconButton(onClick = onDownload, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Filled.Download,
                    contentDescription = "Download episode for offline listening",
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        IconButton(onClick = onPlay, modifier = Modifier.size(42.dp)) {
            Icon(
                if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isPlaying) "Pause episode" else "Play episode",
                tint = if (isCurrent) BrandMusicGreen else TextPrimary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

// ---------------------------------------------------------------- formatting

private fun formatSpeed(speed: Float): String = when {
    speed == speed.toInt().toFloat() -> "${speed.toInt()}.0×"
    else -> String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.') + "×"
}

private fun formatPodcastDuration(seconds: Long): String {
    if (seconds <= 0L) return ""
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

private fun formatPosition(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L)) / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

private fun formatPodcastDate(epochMs: Long): String = runCatching {
    SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(epochMs))
}.getOrDefault("")
