package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import com.example.music.EntertainmentMode
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.HistoryEntity
import com.example.data.local.RecentSearch
import com.example.data.local.historyProvider
import com.example.data.local.resumePosition
import com.example.data.local.titleKey
import com.example.ui.components.LiquidNavItem
import com.example.ui.components.LiquidNavigationBar
import com.example.ui.glass.CineBackdrop
import com.example.ui.glass.LocalGlassBackdrop
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel
import com.example.util.CineVaultShare

/** Liquid Glass 5-tab capsule destinations; Search sits in the detached right circle. */
private fun capsuleDestinations(mode: EntertainmentMode): List<Triple<String, String, ImageVector>> =
    if (mode == EntertainmentMode.MUSIC) {
        listOf(
            Triple("home", "Home", Icons.Default.Home),
            Triple("radio", "Radio", Icons.Default.Radio),
            Triple("download", "Downloads", Icons.Default.Download),
            Triple("library", "Library", Icons.Default.VideoLibrary),
            Triple("settings", "Settings", Icons.Default.Settings)
        )
    } else {
        listOf(
            Triple("home", "Home", Icons.Default.Home),
            Triple("livetv", "Live TV", Icons.Default.LiveTv),
            Triple("download", "Downloads", Icons.Default.Download),
            Triple("library", "Library", Icons.Default.VideoLibrary),
            Triple("settings", "Settings", Icons.Default.Settings)
        )
    }

/** Minimal & Boxy Legacy 6-tab docked bar: Search remains second, Settings integrated. */
private fun dockedDestinations(mode: EntertainmentMode): List<Triple<String, String, ImageVector>> =
    if (mode == EntertainmentMode.MUSIC) {
        listOf(
            Triple("home", "Home", Icons.Default.Home),
            Triple("search", "Search", Icons.Default.Search),
            Triple("radio", "Radio", Icons.Default.Radio),
            Triple("download", "Downloads", Icons.Default.Download),
            Triple("library", "Library", Icons.Default.VideoLibrary),
            Triple("settings", "Settings", Icons.Default.Settings)
        )
    } else {
        listOf(
            Triple("home", "Home", Icons.Default.Home),
            Triple("search", "Search", Icons.Default.Search),
            Triple("livetv", "Live TV", Icons.Default.LiveTv),
            Triple("download", "Downloads", Icons.Default.Download),
            Triple("library", "Library", Icons.Default.VideoLibrary),
            Triple("settings", "Settings", Icons.Default.Settings)
        )
    }

@Composable
fun CapsuleNavigation(
    active: String,
    restricted: Boolean,
    mode: EntertainmentMode = EntertainmentMode.CINEMA,
    backdrop: CineBackdrop = LocalGlassBackdrop.current,
    onSearchClick: (() -> Unit)? = null,
    seasonalOverlay: @Composable BoxScope.() -> Unit = {},
    navigate: (String) -> Unit
) {
    val flatStyle = Appearance.isMinimal || Appearance.isLegacy
    val rawCapsule = capsuleDestinations(mode)
    val rawDocked = dockedDestinations(mode)
    val tabs = if (restricted) rawCapsule.filter { it.first == "download" } else rawCapsule
    val dockedTabs = if (restricted) rawDocked.filter { it.first == "download" } else rawDocked
    val searchSelected = active == "search"

    fun matchesTab(tabId: String): Boolean = when (tabId) {
        "library" -> active in listOf("library", "history", "watchlist", "favorites", "artist", "album", "playlist")
        "settings" -> active in listOf("settings", "manage_categories", "customize_home", "notifications")
        else -> tabId == active
    }

    val activeList = if (flatStyle) dockedTabs else tabs
    val selected = activeList.indexOfFirst { matchesTab(it.first) }.coerceAtLeast(0)

    val items = tabs.map { (id, label, icon) -> LiquidNavItem(id, label, icon) }
    val dockedItems = dockedTabs.map { (id, label, icon) -> LiquidNavItem(id, label, icon) }

    LiquidNavigationBar(
        items = items,
        dockedItems = dockedItems,
        selectedIndex = selected,
        onSelected = { index -> navigate(items[index].id) },
        onDockedSelected = { index -> navigate(dockedItems[index].id) },
        backdrop = backdrop,
        searchSelected = searchSelected,
        onSearchClick = if (restricted) null else onSearchClick ?: { navigate("search") },
        seasonalOverlay = seasonalOverlay
    )
}

private fun openHistoryDetails(vm: MovieViewModel, entry: HistoryEntity) {
    vm.openFromLibrary(
        provider = entry.historyProvider,
        rawOrPrefixedId = entry.subjectId,
        name = entry.name,
        poster = entry.poster,
        isTvShow = entry.isTvShow
    )
}

private fun episodeTimeLabel(entry: HistoryEntity): String {
    val position = formatTime(entry.seeTime)
    return if (entry.totalTime > 0) "$position / ${formatTime(entry.totalTime)}" else position
}

/**
 * Universal Continue Watching collection across ALL providers.
 * Single item: adaptive full-width horizontal card (no empty space on right).
 * Multiple items: consistent horizontal carousel.
 */
@Composable
fun ContinueWatching(vm: MovieViewModel) {
    val history by vm.historyList.collectAsState()
    val entries = remember(history) {
        history.distinctBy { it.titleKey }
            .filter { it.resumePosition > 0 }
    }
    if (entries.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp)
    ) {
        Text(
            text = "Continue Watching",
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(10.dp))

        if (entries.size == 1) {
            ContinueWatchingSingleCard(
                vm = vm,
                entry = entries.first(),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(entries, key = { it.id }) { entry ->
                    ContinueWatchingCard(vm = vm, entry = entry)
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingMenu(
    vm: MovieViewModel,
    entry: HistoryEntity,
    expanded: Boolean,
    onDismiss: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = Appearance.palette.surface,
        shape = RoundedCornerShape(12.dp)
    ) {
        DropdownMenuItem(
            text = { Text("Resume", color = TextPrimary, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Filled.PlayArrow, null, tint = AccentContent, modifier = Modifier.size(18.dp)) },
            onClick = {
                onDismiss()
                vm.resumeHistory(entry)
            }
        )
        DropdownMenuItem(
            text = { Text("Details", color = TextPrimary, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Outlined.Info, null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
            onClick = {
                onDismiss()
                openHistoryDetails(vm, entry)
            }
        )
        if (entry.resumePosition > 0) {
            DropdownMenuItem(
                text = { Text("Start Over", color = TextPrimary, fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Filled.Replay, null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    vm.resumeHistory(entry, startOver = true)
                }
            )
        }
        DropdownMenuItem(
            text = { Text("Remove from Continue Watching", color = TextPrimary, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
            onClick = {
                onDismiss()
                vm.deleteHistoryForSubject(entry.subjectId, listOf(entry))
            }
        )
    }
}

@Composable
private fun ContinueWatchingSingleCard(
    vm: MovieViewModel,
    entry: HistoryEntity,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    val palette = Appearance.palette
    var menuOpen by remember(entry.id) { mutableStateOf(false) }
    val progress = (entry.seeTime.toFloat() / entry.totalTime.coerceAtLeast(1L)).coerceIn(0f, 1f)
    val epLabel = if (entry.isTvShow) "S${entry.season} E${entry.episode} · " else ""
    val sourceLabel = CineVaultShare.providerLabel(entry.historyProvider)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surface)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 132.dp, height = 84.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.surfaceElevated)
                .clickable { vm.resumeHistory(entry) }
        ) {
            if (entry.poster.isNotBlank()) {
                AsyncImage(
                    model = entry.poster,
                    contentDescription = entry.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.BottomCenter),
                color = CinematicRed,
                trackColor = Color.White.copy(alpha = 0.25f)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.name,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "$epLabel${episodeTimeLabel(entry)} · $sourceLabel",
                color = TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(CinematicRed)
                        .clickable { vm.resumeHistory(entry) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                        .testTag("continue_resume_${entry.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = OnAccent, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Resume", color = OnAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.surfaceElevated)
                        .clickable { openHistoryDetails(vm, entry) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                        .testTag("continue_details_${entry.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Details", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(34.dp).testTag("continue_menu_${entry.id}")
                    ) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More actions", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                    ContinueWatchingMenu(vm, entry, menuOpen) { menuOpen = false }
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    vm: MovieViewModel,
    entry: HistoryEntity
) {
    val shape = RoundedCornerShape(12.dp)
    val palette = Appearance.palette
    var menuOpen by remember(entry.id) { mutableStateOf(false) }
    val progress = (entry.seeTime.toFloat() / entry.totalTime.coerceAtLeast(1L)).coerceIn(0f, 1f)
    val epLabel = if (entry.isTvShow) "S${entry.season} E${entry.episode} · " else ""

    Column(
        modifier = Modifier
            .width(228.dp)
            .clip(shape)
            .background(palette.surface)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(118.dp)
                .background(palette.surfaceElevated)
                .clickable { vm.resumeHistory(entry) }
        ) {
            if (entry.poster.isNotBlank()) {
                AsyncImage(
                    model = entry.poster,
                    contentDescription = entry.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.BottomCenter),
                color = CinematicRed,
                trackColor = Color.White.copy(alpha = 0.25f)
            )
        }
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(
                entry.name,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "$epLabel${episodeTimeLabel(entry)}",
                color = TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(CinematicRed)
                        .clickable { vm.resumeHistory(entry) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("continue_resume_${entry.id}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = OnAccent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("Resume", color = OnAccent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "Details",
                    color = AccentContent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { openHistoryDetails(vm, entry) }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                        .testTag("continue_details_${entry.id}")
                )
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(30.dp).testTag("continue_menu_${entry.id}")
                    ) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More actions", tint = TextSecondary, modifier = Modifier.size(17.dp))
                    }
                    ContinueWatchingMenu(vm, entry, menuOpen) { menuOpen = false }
                }
            }
        }
    }
}

/** Compact recent search history with per-item delete and Clear all. */
@Composable
fun RecentSearches(vm: MovieViewModel, source: String, onSearch: (String) -> Unit) {
    val searches by vm.recentSearches.collectAsState()
    val relevant = remember(searches, source) { searches.filter { it.source == source } }
    if (relevant.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Recent searches",
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                "Clear all",
                color = AccentContent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { vm.clearSearchHistory() }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(relevant, key = { "${it.source}_${it.normalized}" }) { search ->
                val chipShape = RoundedCornerShape(if (Appearance.isLegacy) 6.dp else 10.dp)
                Row(
                    modifier = Modifier
                        .clip(chipShape)
                        .background(Appearance.palette.surface)
                        .border(0.75.dp, Appearance.palette.outline.copy(alpha = 0.55f), chipShape)
                        .clickable {
                            vm.rememberSearch(source, search.term)
                            onSearch(search.term)
                        }
                        .padding(start = 11.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        search.term,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 150.dp)
                    )
                    IconButton(
                        onClick = { vm.forgetSearch(search) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "Delete ${search.term}",
                            tint = TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    val palette = Appearance.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 58.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AccentContent,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
            if (subtitle.isNotBlank()) {
                Text(subtitle, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(
            imageVector = Icons.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextSecondary.copy(alpha = 0.7f),
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Universal Library across ALL providers.
 * Both redundant Settings shortcuts have been removed (Settings sits beside bottom nav).
 * No active-provider dropdown is shown here.
 */
@Composable
fun LibraryScreen(vm: MovieViewModel, navigate: (String) -> Unit, repeatSearch: (RecentSearch) -> Unit) {
    val searches by vm.recentSearches.collectAsState()
    val watchLater by vm.favoritesList.collectAsState()
    val heartFavorites by vm.heartFavoritesList.collectAsState()
    val history by vm.historyList.collectAsState()
    val favoriteChannels by vm.favoriteChannels.collectAsState()
    val recentlyWatched = remember(history) { history.distinctBy { it.titleKey }.take(10) }
    val palette = Appearance.palette

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .cineVaultScreenBackground(),
        contentPadding = PaddingValues(top = 18.dp, bottom = 114.dp)
    ) {
        item(key = "library_header") {
            Text(
                "Library",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // Universal Continue Watching (hidden when empty).
        item(key = "library_continue") {
            ContinueWatching(vm)
        }

        // Primary universal library entries.
        item(key = "library_rows") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp)
                    .background(palette.surface)
            ) {
                LibraryRow(
                    icon = Icons.Outlined.BookmarkBorder,
                    title = "Watch Later",
                    subtitle = if (watchLater.isNotEmpty()) "${watchLater.size} saved across all providers" else "Saved movies and series",
                    testTag = "library_watch_later",
                    onClick = { navigate("watchlist") }
                )
                HorizontalDivider(modifier = Modifier.padding(start = 52.dp), color = palette.outline.copy(alpha = 0.45f))
                LibraryRow(
                    icon = Icons.Filled.FavoriteBorder,
                    title = "Favorites",
                    subtitle = if (heartFavorites.isNotEmpty()) "${heartFavorites.size} favorited across all providers" else "Titles you loved",
                    testTag = "library_favorites",
                    onClick = { navigate("favorites") }
                )
                HorizontalDivider(modifier = Modifier.padding(start = 52.dp), color = palette.outline.copy(alpha = 0.45f))
                LibraryRow(
                    icon = Icons.Outlined.Tv,
                    title = "Live TV Favorites",
                    subtitle = if (favoriteChannels.isNotEmpty()) "${favoriteChannels.size} favorite channels" else "Favorite channels",
                    testTag = "library_live_tv_favorites",
                    onClick = { navigate("livetv") }
                )
                HorizontalDivider(modifier = Modifier.padding(start = 52.dp), color = palette.outline.copy(alpha = 0.45f))
                LibraryRow(
                    icon = Icons.Filled.History,
                    title = "Watch History",
                    subtitle = if (recentlyWatched.isNotEmpty()) "${history.distinctBy { it.titleKey }.size} titles watched" else "Playback history",
                    testTag = "library_watch_history",
                    onClick = { navigate("history") }
                )
            }
        }

        // Recently Watched preview (hidden when empty).
        if (recentlyWatched.isNotEmpty()) {
            item(key = "library_recent_watched") {
                Column(modifier = Modifier.padding(top = 24.dp)) {
                    Text(
                        "Recently Watched",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(recentlyWatched, key = { it.id }) { entry ->
                            Column(
                                modifier = Modifier
                                    .width(108.dp)
                                    .clickable { openHistoryDetails(vm, entry) }
                            ) {
                                AsyncImage(
                                    model = entry.poster,
                                    contentDescription = entry.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(2f / 3f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.surfaceElevated)
                                )
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    entry.name,
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        if (searches.isNotEmpty()) {
            item(key = "library_searches_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Recent Searches",
                        modifier = Modifier.weight(1f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Text(
                        "Clear all",
                        color = AccentContent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { vm.clearSearchHistory() }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
            items(searches, key = { "${it.source}_${it.normalized}" }) { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { repeatSearch(entry) }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.term, color = TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(entry.source, fontSize = 11.sp, color = TextSecondary)
                    }
                    IconButton(onClick = { vm.forgetSearch(entry) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.Close, "Delete ${entry.term}", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
