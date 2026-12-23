package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.HistoryEntity
import com.example.data.local.historyProvider
import com.example.data.local.resumePosition
import com.example.data.local.stripProviderPrefix
import com.example.data.model.Episode
import com.example.ui.components.EpisodeSearchField
import com.example.ui.components.GlassDensity
import com.example.ui.components.LiquidDots
import com.example.ui.components.LiquidFilterChip
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassIconButton
import com.example.ui.components.LiquidGlassSecondaryButton
import com.example.ui.components.MovieGridItem
import com.example.ui.glass.LocalGlassBackdrop
import com.example.ui.glass.cineBackdropLayer
import com.example.ui.glass.rememberCineLayerBackdrop
import com.example.ui.theme.*
import com.example.ui.viewmodel.DetailAvailability
import com.example.ui.viewmodel.MovieViewModel
import com.example.util.CineVaultShare
import com.example.util.EpisodeSearch
import kotlinx.coroutines.launch

private fun providerIconFor(provider: String): Int = when (provider) {
    CineVaultShare.PROVIDER_ANIFAM -> R.drawable.ic_provider_anifam
    CineVaultShare.PROVIDER_CASTLE -> R.drawable.ic_provider_castle
    else -> R.drawable.ic_provider_moviebox
}

private fun cleanAudioLabels(rawList: List<String>): List<String> = rawList
    .map { it.trim() }
    .filter { label ->
        if (label.isEmpty() || label.equals("null", ignoreCase = true)) return@filter false
        if (label.contains("@") || label.contains("http", ignoreCase = true)) return@filter false
        if (label.length > 28 && !label.contains(" ")) return@filter false
        val lower = label.lowercase()
        val junk = listOf("user_", "uploader", "admin", "bot", "rip", "web-dl", "x264", "x265", "hevc", "h264", "mp4")
        if (junk.any { lower.contains(it) }) return@filter false
        !label.all { it.isDigit() || it == '_' || it == '-' }
    }
    .distinct()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(viewModel: MovieViewModel) {
    val subject = viewModel.selectedSubject ?: return
    val allHistory by viewModel.historyList.collectAsState()
    val provider = remember(subject.id, viewModel.effectiveViewingProvider) {
        CineVaultShare.providerForSubject(subject.id, viewModel.effectiveViewingProvider)
    }
    val providerLabel = CineVaultShare.providerLabel(provider)
    val subjectRawId = remember(subject.id) { stripProviderPrefix(subject.id) }
    val subjectHistory = remember(allHistory, subjectRawId, provider) {
        allHistory.filter { entry ->
            entry.historyProvider == provider &&
                stripProviderPrefix(entry.subjectId) == subjectRawId
        }
    }
    val last = remember(subjectHistory) { subjectHistory.maxByOrNull { it.timestamp } }
    val resume = last?.takeIf { it.resumePosition > 0 }
    val lastWatchedEpisode = last?.takeIf { it.isTvShow && it.episode > 0 }

    var expanded by remember(subject.id) { mutableStateOf(false) }
    var overflows by remember(subject.id) { mutableStateOf(false) }
    var showAllEpisodesSheet by rememberSaveable(subject.id) { mutableStateOf(false) }
    val context = LocalContext.current
    val isWatchLater by viewModel.isFavoriteFlow(subject.id, provider).collectAsState(initial = false)
    val isHeartFav by viewModel.isHeartFavoriteFlow(subject.id, provider).collectAsState(initial = false)

    // Filter current title out of More Like This unconditionally.
    val recommendations = remember(viewModel.detailRecommendations, subjectRawId) {
        viewModel.detailRecommendations.filterNot { stripProviderPrefix(it.id) == subjectRawId }
    }
    val validCast = remember(subject.cast) {
        subject.cast.filter { it.name.isNotBlank() && !it.name.equals("Unknown", ignoreCase = true) }
    }
    val audioLabels = remember(subject.dubs, subject.resourceDetectors) {
        val raw = when {
            subject.dubs.isNotEmpty() -> subject.dubs
            subject.resourceDetectors.isNotEmpty() -> subject.resourceDetectors.map { it.name }
            else -> emptyList()
        }
        cleanAudioLabels(raw)
    }
    val detailAvail = viewModel.detailAvailability
    val actionsBlocked = detailAvail == DetailAvailability.COMING_SOON || detailAvail == DetailAvailability.CHECKING

    // Every Download press opens the shared configuration sheet first.
    var downloadOptions by remember(subject.id) { mutableStateOf<com.example.data.download.DownloadOptions?>(null) }
    var isPreparingDownload by remember(subject.id) { mutableStateOf(false) }
    val downloadScope = rememberCoroutineScope()
    fun openDownloadDialog(episode: Episode?) {
        if (isPreparingDownload) return
        isPreparingDownload = true
        downloadScope.launch {
            val options = runCatching { viewModel.prepareDownloadOptions(subject, episode) }.getOrNull()
            isPreparingDownload = false
            if (options == null) {
                Toast.makeText(context, "Download options are unavailable for this title", Toast.LENGTH_SHORT).show()
            } else {
                downloadOptions = options
            }
        }
    }

    val previewEpisodes = remember(viewModel.episodesList) { viewModel.episodesList.take(4) }

    fun historyForEpisode(ep: Episode): HistoryEntity? {
        return subjectHistory.firstOrNull {
            it.season == ep.seasonNumber && it.episode == ep.episodeNumber
        } ?: subjectHistory.firstOrNull {
            it.isTvShow && it.episode == ep.episodeNumber
        }
    }

    BackHandler { viewModel.closeDetail() }

    val detailBgBackdrop = rememberCineLayerBackdrop()
    val dark = Appearance.resolvedDark
    val controlAlpha = if (dark) GlassDensity.CONTROL_DARK else GlassDensity.CONTROL_LIGHT

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .cineBackdropLayer(detailBgBackdrop)
                .cineVaultScreenBackground()
        )
        CompositionLocalProvider(LocalGlassBackdrop provides detailBgBackdrop) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 36.dp)
            ) {
                // Backdrop / poster cover with single Back action and status-bar safe insets.
                item(key = "detail_cover") {
                    val coverBackdrop = rememberCineLayerBackdrop()
                    val hasDedicatedLandscape = remember(subject.backdrop, subject.poster) {
                        !subject.backdrop.isNullOrBlank() && subject.backdrop != subject.poster
                    }
                    val optimalBackdropUrl = remember(subject.backdrop, subject.poster) {
                        val sourceUrl = subject.backdrop?.ifBlank { null } ?: subject.poster
                        com.example.util.ImageOptimizer.getOptimalUrl(sourceUrl, 1080)
                    }
                    val ambientColor = remember(subject.averageHue) {
                        com.example.util.ImageOptimizer.parseAverageHue(subject.averageHue)
                    }
                    val placeholderPainter = remember(subject.blurHash, ambientColor) {
                        com.example.util.ImageOptimizer.getBlurHashPainter(subject.blurHash, 30, 20)
                            ?: androidx.compose.ui.graphics.painter.ColorPainter(ambientColor)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .cineBackdropLayer(coverBackdrop)
                        ) {
                            if (hasDedicatedLandscape) {
                                AsyncImage(
                                    model = coil.request.ImageRequest.Builder(context)
                                        .data(optimalBackdropUrl)
                                        .memoryCacheKey(optimalBackdropUrl)
                                        .diskCacheKey(optimalBackdropUrl)
                                        .precision(coil.size.Precision.INEXACT)
                                        .crossfade(Appearance.animationsEnabled)
                                        .build(),
                                    contentDescription = subject.name,
                                    contentScale = ContentScale.Crop,
                                    alignment = BiasAlignment(0f, -0.25f),
                                    placeholder = placeholderPainter,
                                    error = placeholderPainter,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                AsyncImage(
                                    model = optimalBackdropUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .blur(22.dp)
                                )
                                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)))
                                AsyncImage(
                                    model = coil.request.ImageRequest.Builder(context)
                                        .data(optimalBackdropUrl)
                                        .memoryCacheKey(optimalBackdropUrl)
                                        .diskCacheKey(optimalBackdropUrl)
                                        .precision(coil.size.Precision.INEXACT)
                                        .build(),
                                    contentDescription = subject.name,
                                    contentScale = ContentScale.Crop,
                                    alignment = BiasAlignment(0f, -0.40f),
                                    placeholder = placeholderPainter,
                                    error = placeholderPainter,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0f to Color.Black.copy(alpha = 0.45f),
                                                0.32f to Color.Transparent,
                                                0.72f to ObsidianDark.copy(alpha = 0.55f),
                                                1f to ObsidianDark
                                            )
                                        )
                                    )
                            )
                        }

                        LiquidGlassIconButton(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            size = 44.dp,
                            surfaceAlpha = controlAlpha,
                            backdrop = coverBackdrop,
                            onClick = { viewModel.closeDetail() },
                            modifier = Modifier
                                .statusBarsPadding()
                                .padding(top = 8.dp, start = 16.dp)
                                .align(Alignment.TopStart)
                                .testTag("detail_close_button")
                        )
                    }
                }

                // Title, metadata, actions (single Share, heart Favorite, Watch Later, Download) and synopsis.
                item(key = "detail_body") {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            text = subject.name,
                            fontSize = 24.sp,
                            lineHeight = 29.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Image(
                                    painter = painterResource(providerIconFor(provider)),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )
                                Text(providerLabel, color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                            val year = subject.year?.takeIf { it.isNotBlank() && it != "Not available" }
                            if (year != null) {
                                Text(year, color = TextSecondary, fontSize = 13.sp)
                            }
                            val rating = subject.rating?.takeIf {
                                it.isNotBlank() && it != "Not available" && it != "0" && it != "0.0"
                            }
                            if (rating != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Filled.Star,
                                        contentDescription = "Rating",
                                        tint = Color(0xFFF5C451),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Text(rating, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                            }
                            val duration = subject.duration?.takeIf { it.isNotBlank() && it != "Not available" }
                            if (duration != null) {
                                Text(duration, color = TextSecondary, fontSize = 13.sp)
                            }
                        }

                        if (subject.genres.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = subject.genres.joinToString(" · "),
                                fontSize = 12.sp,
                                color = TextSecondary,
                                lineHeight = 17.sp
                            )
                        }

                        if (audioLabels.isNotEmpty()) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.padding(top = 8.dp)
                            ) {
                                Icon(
                                    Icons.Filled.VolumeUp,
                                    contentDescription = "Audio",
                                    tint = TextSecondary,
                                    modifier = Modifier
                                        .padding(top = 1.dp)
                                        .size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = audioLabels.joinToString(", "),
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = TextSecondary
                                )
                            }
                        }

                        // MovieBox availability (checked inside details only; never on Home).
                        if (detailAvail == DetailAvailability.CHECKING) {
                            Row(
                                modifier = Modifier
                                    .padding(top = 10.dp)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Appearance.palette.surfaceElevated.copy(alpha = 0.7f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(color = AccentContent, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Checking availability…", color = TextSecondary, fontSize = 12.sp)
                            }
                        }
                        if (detailAvail == DetailAvailability.COMING_SOON) {
                            Column(
                                modifier = Modifier
                                    .padding(top = 10.dp)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Appearance.palette.surfaceElevated.copy(alpha = 0.85f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Schedule, contentDescription = null, tint = AccentContent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Coming Soon", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = viewModel.detailAvailabilityNote.ifBlank { "No playable audio or video stream was confirmed." },
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                        if (detailAvail == DetailAvailability.RETRY) {
                            Row(
                                modifier = Modifier
                                    .padding(top = 10.dp)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Appearance.palette.surfaceElevated.copy(alpha = 0.85f))
                                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Availability check failed", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        viewModel.detailAvailabilityNote.ifBlank { "Check connection and retry." },
                                        color = TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                                TextButton(onClick = { viewModel.checkDetailAvailability() }) {
                                    Text("Retry", color = AccentContent, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        // Compact playback progress info when resume exists.
                        if (resume != null) {
                            Spacer(Modifier.height(12.dp))
                            val pct = if (resume.totalTime > 0) (resume.seeTime.toFloat() / resume.totalTime.toFloat()).coerceIn(0f, 1f) else 0f
                            val label = buildString {
                                if (resume.isTvShow) append("S${resume.season} E${resume.episode} · ")
                                append(formatTime(resume.seeTime))
                                if (resume.totalTime > 0) append(" / ${formatTime(resume.totalTime)}")
                            }
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(label, color = TextSecondary, fontSize = 12.sp)
                                    TextButton(
                                        onClick = { viewModel.resumeHistory(resume, startOver = true) },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("start_over_button")
                                    ) {
                                        Icon(Icons.Filled.Replay, contentDescription = null, tint = AccentContent, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Start Over", color = AccentContent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { pct },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(CircleShape),
                                    color = CinematicRed,
                                    trackColor = Appearance.palette.outline.copy(alpha = 0.55f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Primary action row: solid Play/Resume + denser glass Favorite, Watch Later, Share, Download.
                        val firstEpisode = viewModel.episodesList.firstOrNull()
                        LiquidGlassButton(
                            text = if (resume != null) {
                                if (resume.isTvShow) "Resume S${resume.season} E${resume.episode}" else "Resume"
                            } else "Play",
                            icon = Icons.Filled.PlayArrow,
                            enabled = !actionsBlocked,
                            onClick = {
                                if (!actionsBlocked) {
                                    if (resume != null) viewModel.resumeHistory(resume)
                                    else if (firstEpisode != null && subject.isTvShow) viewModel.selectEpisode(firstEpisode)
                                    else viewModel.selectMovieDirect()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("play_movie_button")
                        )

                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DetailActionIconTile(
                                icon = if (isHeartFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                label = "Favorite",
                                tint = if (isHeartFav) Color(0xFFEF4444) else TextPrimary,
                                surfaceAlpha = controlAlpha,
                                modifier = Modifier.weight(1f).testTag("heart_favorite_button"),
                                onClick = { viewModel.toggleHeartFavorite(subject, provider) }
                            )
                            DetailActionIconTile(
                                icon = if (isWatchLater) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                label = "Watch Later",
                                tint = if (isWatchLater) AccentContent else TextPrimary,
                                surfaceAlpha = controlAlpha,
                                modifier = Modifier.weight(1f).testTag("favorite_button"),
                                onClick = { viewModel.toggleWatchLater(subject, provider) }
                            )
                            DetailActionIconTile(
                                icon = Icons.Filled.Share,
                                label = "Share",
                                tint = TextPrimary,
                                surfaceAlpha = controlAlpha,
                                modifier = Modifier.weight(1f).testTag("detail_share_action"),
                                onClick = {
                                    CineVaultShare.shareTitle(
                                        context = context,
                                        title = subject.name,
                                        year = subject.year,
                                        provider = provider,
                                        contentId = subject.id,
                                        type = if (subject.isTvShow) "series" else "movie"
                                    )
                                }
                            )
                            DetailActionIconTile(
                                icon = Icons.Filled.Download,
                                label = "Download",
                                tint = if ((!subject.isTvShow || viewModel.episodesList.isNotEmpty()) && !actionsBlocked) TextPrimary else TextSecondary.copy(alpha = 0.4f),
                                surfaceAlpha = controlAlpha,
                                enabled = (!subject.isTvShow || viewModel.episodesList.isNotEmpty()) && !actionsBlocked,
                                modifier = Modifier.weight(1f).testTag("download_button"),
                                onClick = {
                                    if (!actionsBlocked) openDownloadDialog(if (subject.isTvShow) viewModel.episodesList.firstOrNull() else null)
                                }
                            )
                        }

                        // Synopsis only when supplied by provider.
                        if (subject.description.isNotBlank()) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = subject.description,
                                fontSize = 14.sp,
                                color = TextSecondary,
                                lineHeight = 20.sp,
                                maxLines = if (expanded) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis,
                                onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow }
                            )
                            if (overflows || expanded) {
                                TextButton(
                                    onClick = { expanded = !expanded },
                                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        if (expanded) "Show less" else "Read more",
                                        color = AccentContent,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }

                // Compact 4-episode preview with "Show All Episodes" panel button.
                if (subject.isTvShow) {
                    item(key = "detail_episodes") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 24.dp, start = 16.dp, end = 16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Episodes",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                                if (viewModel.episodesList.size > 4) {
                                    TextButton(
                                        onClick = { showAllEpisodesSheet = true },
                                        modifier = Modifier.testTag("episodes_show_toggle")
                                    ) {
                                        Text(
                                            text = "Show All (${viewModel.episodesList.size})",
                                            color = AccentContent,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }

                            if (!viewModel.isAniFam && viewModel.effectiveViewingProvider != CineVaultShare.PROVIDER_ANIFAM && viewModel.seasonsList.size > 1) {
                                Spacer(Modifier.height(6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    itemsIndexed(viewModel.seasonsList.distinct(), key = { idx, s -> "season_${s}_$idx" }) { _, s ->
                                        LiquidFilterChip(
                                            selected = viewModel.selectedSeason == s,
                                            onClick = { viewModel.loadEpisodesForSeason(s) },
                                            label = "Season $s"
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            when {
                                viewModel.isLoadingEpisodes -> {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        LiquidDots(dotSize = 7.dp)
                                    }
                                }
                                viewModel.episodesList.isEmpty() -> {
                                    Text(
                                        "No episodes available for this season",
                                        color = TextSecondary,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(vertical = 12.dp)
                                    )
                                }
                                else -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        previewEpisodes.forEachIndexed { idx, ep ->
                                            EpisodeRow(
                                                episode = ep,
                                                currentSeason = viewModel.selectedSeason,
                                                historyEntry = historyForEpisode(ep),
                                                isLastWatched = lastWatchedEpisode?.let {
                                                    it.season == ep.seasonNumber && it.episode == ep.episodeNumber
                                                } == true,
                                                onPlay = { if (!actionsBlocked) viewModel.selectEpisode(ep) },
                                                onDownload = { if (!actionsBlocked) openDownloadDialog(ep) }
                                            )
                                            if (idx < previewEpisodes.lastIndex) {
                                                HorizontalDivider(color = Appearance.palette.outline.copy(alpha = 0.25f))
                                            }
                                        }
                                    }
                                    if (viewModel.episodesList.size > 4) {
                                        Spacer(Modifier.height(8.dp))
                                        LiquidGlassSecondaryButton(
                                            text = "Show All Episodes (${viewModel.episodesList.size})",
                                            onClick = { showAllEpisodesSheet = true },
                                            modifier = Modifier.fillMaxWidth().height(44.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Cast (shown only when valid cast info exists).
                if (validCast.isNotEmpty()) {
                    item(key = "detail_cast") {
                        Column(modifier = Modifier.padding(top = 24.dp)) {
                            Text(
                                text = if (provider == CineVaultShare.PROVIDER_ANIFAM) "Characters" else "Cast",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                itemsIndexed(validCast, key = { idx, c -> "${c.name}_${c.role}_$idx" }) { _, actor ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.width(72.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(CircleShape)
                                                .background(ObsidianCard),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (actor.avatar.isNotEmpty()) {
                                                AsyncImage(
                                                    model = actor.avatar,
                                                    contentDescription = actor.name,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Text(
                                                    actor.name.take(1).uppercase(),
                                                    color = TextSecondary,
                                                    fontSize = 18.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = actor.name,
                                            fontSize = 11.sp,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (actor.role.isNotBlank()) {
                                            Text(
                                                text = actor.role,
                                                fontSize = 10.sp,
                                                color = TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // More Like This (excluding current title).
                if (recommendations.isNotEmpty()) {
                    item(key = "detail_recs") {
                        Column(modifier = Modifier.padding(top = 24.dp)) {
                            Text(
                                text = "More Like This",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                itemsIndexed(recommendations, key = { idx, rec -> "rec_${rec.id}_$idx" }) { _, movie ->
                                    MovieGridItem(movie) {
                                        viewModel.selectSubject(movie)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAllEpisodesSheet && subject.isTvShow) {
        AllEpisodesBottomSheet(
            viewModel = viewModel,
            title = subject.name,
            provider = provider,
            historyForEpisode = ::historyForEpisode,
            lastWatchedEpisode = lastWatchedEpisode,
            onPlay = {
                showAllEpisodesSheet = false
                viewModel.selectEpisode(it)
            },
            onDownload = {
                showAllEpisodesSheet = false
                openDownloadDialog(it)
            },
            onDismiss = { showAllEpisodesSheet = false }
        )
    }

    downloadOptions?.let { options ->
        UniversalDownloadDialog(
            options = options,
            downloadedFiles = viewModel.downloadedFiles,
            resolveVariant = viewModel::downloadVariantOptions,
            onDismiss = { downloadOptions = null },
            onConfirm = { choice ->
                viewModel.startDownloadSelection(context, options.subject, choice)
                downloadOptions = null
            }
        )
    }
}

@Composable
private fun DetailActionIconTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    surfaceAlpha: Float,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val palette = Appearance.palette
    val dark = Appearance.resolvedDark
    val flat = Appearance.isMinimal || Appearance.isLegacy
    val shape = RoundedCornerShape(if (Appearance.isLegacy) 8.dp else 12.dp)
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp)
            .clip(shape)
            .background(
                when {
                    flat -> palette.surface
                    dark -> Color(0xFF171821).copy(alpha = surfaceAlpha)
                    else -> Color.White.copy(alpha = surfaceAlpha)
                }
            )
            .border(0.75.dp, palette.outline.copy(alpha = 0.55f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = if (enabled) TextPrimary else TextSecondary.copy(alpha = 0.5f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllEpisodesBottomSheet(
    viewModel: MovieViewModel,
    title: String,
    provider: String,
    historyForEpisode: (Episode) -> HistoryEntity?,
    lastWatchedEpisode: HistoryEntity?,
    onPlay: (Episode) -> Unit,
    onDownload: (Episode) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var episodeQuery by remember { mutableStateOf("") }
    val filtered = remember(viewModel.episodesList, episodeQuery) {
        EpisodeSearch.filter(viewModel.episodesList, episodeQuery)
    }
    val listState = rememberLazyListState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${viewModel.episodesList.size} episodes · Season ${viewModel.selectedSeason}",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            if (provider != CineVaultShare.PROVIDER_ANIFAM && viewModel.seasonsList.size > 1) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    itemsIndexed(viewModel.seasonsList.distinct(), key = { idx, s -> "sheet_season_${s}_$idx" }) { _, s ->
                        LiquidFilterChip(
                            selected = viewModel.selectedSeason == s,
                            onClick = { viewModel.loadEpisodesForSeason(s) },
                            label = "Season $s"
                        )
                    }
                }
            }

            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                EpisodeSearchField(
                    query = episodeQuery,
                    onQueryChange = { episodeQuery = it },
                    testTag = "episode_search_sheet"
                )
            }

            Spacer(Modifier.height(6.dp))

            if (viewModel.isLoadingEpisodes) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LiquidDots(dotSize = 7.dp)
                }
            } else if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No episodes match \"$episodeQuery\"", color = TextSecondary, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().testTag("episode_scroll_area"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    itemsIndexed(
                        items = filtered,
                        key = { idx, ep -> "${ep.seasonNumber}_${ep.episodeNumber}_${ep.episodeId}_$idx" }
                    ) { _, ep ->
                        EpisodeRow(
                            episode = ep,
                            currentSeason = viewModel.selectedSeason,
                            historyEntry = historyForEpisode(ep),
                            isLastWatched = lastWatchedEpisode?.let {
                                it.season == ep.seasonNumber && it.episode == ep.episodeNumber
                            } == true,
                            onPlay = { onPlay(ep) },
                            onDownload = { onDownload(ep) }
                        )
                        HorizontalDivider(color = Appearance.palette.outline.copy(alpha = 0.25f))
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: Episode,
    currentSeason: Int,
    historyEntry: HistoryEntity?,
    isLastWatched: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit
) {
    val palette = Appearance.palette
    val progress = if (historyEntry != null && historyEntry.totalTime > 0) {
        (historyEntry.seeTime.toFloat() / historyEntry.totalTime.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val inProgress = historyEntry != null && historyEntry.resumePosition > 0
    val watched = historyEntry != null && historyEntry.seeTime > 0 && historyEntry.resumePosition <= 0
    val rawTitle = episode.title.trim()
    val episodeLabel = if (episode.seasonNumber == currentSeason) {
        "E${episode.episodeNumber}"
    } else {
        "S${episode.seasonNumber} E${episode.episodeNumber}"
    }
    val duplicateTitle = rawTitle.isEmpty() ||
        rawTitle.equals("Episode ${episode.episodeNumber}", ignoreCase = true) ||
        rawTitle.equals("Episode ${episode.episodeNumber}:", ignoreCase = true) ||
        rawTitle.equals(episodeLabel, ignoreCase = true) ||
        rawTitle.equals("E${episode.episodeNumber}", ignoreCase = true)
    val mainLine = if (duplicateTitle) {
        "Episode ${episode.episodeNumber}"
    } else {
        "$episodeLabel · $rawTitle"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable { onPlay() }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Real episode artwork only when supplied; otherwise compact numbered badge (never repeats series poster).
        if (episode.stillPath.isNotBlank()) {
            AsyncImage(
                model = episode.stillPath,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                placeholder = androidx.compose.ui.graphics.painter.ColorPainter(palette.surfaceElevated),
                error = androidx.compose.ui.graphics.painter.ColorPainter(palette.surfaceElevated),
                modifier = Modifier
                    .size(width = 68.dp, height = 40.dp)
                    .clip(RoundedCornerShape(6.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(width = 40.dp, height = 36.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isLastWatched) Appearance.accentContainer else palette.surfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${episode.episodeNumber}",
                    color = if (isLastWatched) AccentContent else TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = mainLine,
                    fontSize = 14.sp,
                    fontWeight = if (inProgress || isLastWatched) FontWeight.SemiBold else FontWeight.Normal,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (watched) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = "Watched",
                        tint = AccentContent,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            if (inProgress && historyEntry != null) {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .width(72.dp)
                            .height(2.5.dp)
                            .clip(CircleShape),
                        color = CinematicRed,
                        trackColor = palette.outline
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = formatTime(historyEntry.seeTime),
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
        IconButton(
            onClick = onDownload,
            modifier = Modifier
                .size(40.dp)
                .testTag("episode_download_${episode.seasonNumber}_${episode.episodeNumber}")
        ) {
            Icon(
                Icons.Filled.Download,
                contentDescription = "Download episode ${episode.episodeNumber}",
                tint = TextSecondary,
                modifier = Modifier.size(19.dp)
            )
        }
        IconButton(
            onClick = onPlay,
            modifier = Modifier
                .size(40.dp)
                .testTag("episode_play_${episode.seasonNumber}_${episode.episodeNumber}")
        ) {
            Icon(
                Icons.Outlined.PlayCircleOutline,
                contentDescription = "Play episode ${episode.episodeNumber}",
                tint = AccentContent,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
