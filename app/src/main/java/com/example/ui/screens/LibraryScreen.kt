package com.example.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import com.example.data.local.*
import com.example.ui.components.LiquidNavItem
import com.example.ui.components.LiquidNavigationBar
import com.example.ui.components.liquidGlass
import com.example.ui.glass.CineBackdrop
import com.example.ui.glass.LocalGlassBackdrop
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel

/**
 * Bottom navigation: Home, Search, Live TV, Downloads and Library.
 * Same five-tab order and dock position as v5.4.
 */
private val destinations = listOf(
    Triple("home", "Home", Icons.Default.Home),
    Triple("search", "Search", Icons.Default.Search),
    Triple("livetv", "Live TV", Icons.Default.LiveTv),
    Triple("download", "Downloads", Icons.Default.Download),
    Triple("library", "Library", Icons.Default.VideoLibrary)
)

@Composable
fun CapsuleNavigation(
    active: String,
    restricted: Boolean,
    backdrop: CineBackdrop = LocalGlassBackdrop.current,
    navigate: (String) -> Unit
) {
    val tabs = if (restricted) destinations.filter { it.first == "download" } else destinations
    val selected = tabs.indexOfFirst {
        it.first == active || (it.first == "library" && active in listOf("settings", "history", "watchlist", "manage_categories"))
    }
    val items = tabs.map { (id, label, icon) -> LiquidNavItem(id, label, icon) }
    LiquidNavigationBar(
        items = items,
        selectedIndex = selected.coerceAtLeast(0),
        onSelected = { index -> navigate(items[index].id) },
        backdrop = backdrop
    )
}

@Composable
fun ContinueWatching(vm: MovieViewModel) {
    val history by vm.historyList.collectAsState()
    val entries = history.filter { it.historyProvider == vm.activeProvider }
        .distinctBy { it.titleKey }
        .filter { it.resumePosition > 0 }
    if (entries.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(vertical = if (Appearance.isMinimal) 6.dp else GlassSpacing)) {
        Text(
            "Continue Watching",
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(GlassSpacing)
        ) {
            items(entries, key = { it.id }) { entry ->
                Column(
                    Modifier
                        .width(180.dp)
                        .liquidGlass(radius = 16.dp, alpha = 0.42f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { vm.resumeHistory(entry) }
                ) {
                    if (entry.poster.isNotBlank()) {
                        AsyncImage(entry.poster, null, Modifier.fillMaxWidth().height(92.dp), contentScale = ContentScale.Crop)
                    } else {
                        Box(Modifier.fillMaxWidth().height(70.dp).background(CinematicRed.copy(alpha = 0.18f)))
                    }
                    Column(Modifier.padding(10.dp)) {
                        Text(entry.name, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val ep = if (entry.isTvShow) "S${entry.season} E${entry.episode} · " else ""
                        Text("Resume · $ep${formatTime(entry.seeTime)}", color = AccentContent, style = MaterialTheme.typography.labelMedium)
                        LinearProgressIndicator(
                            progress = { (entry.seeTime.toFloat() / entry.totalTime.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(3.dp)),
                            color = AccentContent,
                            trackColor = Appearance.palette.outline
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RecentSearches(vm: MovieViewModel, source: String, onSearch: (String) -> Unit) {
    val searches by vm.recentSearches.collectAsState()
    val relevant = searches.filter { it.source == source }
    if (relevant.isEmpty()) return
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(relevant, key = { it.normalized }) { search ->
            InputChip(
                selected = false,
                onClick = { vm.rememberSearch(source, search.term); onSearch(search.term) },
                label = { Text(search.term, maxLines = 1) },
                trailingIcon = {
                    IconButton(onClick = { vm.forgetSearch(search) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, "Delete ${search.term}", modifier = Modifier.size(16.dp))
                    }
                }
            )
        }
    }
}

@Composable
fun LibraryScreen(vm: MovieViewModel, navigate: (String) -> Unit, repeatSearch: (RecentSearch) -> Unit) {
    val searches by vm.recentSearches.collectAsState()
    val providerLabel = when {
        vm.isAniFam -> "AniFam"
        vm.isCastle -> "CASTLE"
        else -> "MovieBox"
    }
    val basePad = if (Appearance.isMinimal) 12.dp else 16.dp
    LazyColumn(
        modifier = Modifier.fillMaxSize().cineVaultScreenBackground(),
        contentPadding = PaddingValues(start = basePad, end = basePad, top = basePad, bottom = 118.dp),
        verticalArrangement = Arrangement.spacedBy(if (Appearance.isMinimal) 8.dp else GlassSpacing)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Library", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                IconButton(onClick = { navigate("settings") }) {
                    Icon(Icons.Default.Settings, "Settings", tint = TextPrimary)
                }
            }
        }
        item { ContinueWatching(vm) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Active provider · $providerLabel",
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        items(listOf("Live TV", "Watchlist", "History")) { label ->
            val destination = when (label) {
                "Live TV" -> "livetv"
                else -> label.lowercase()
            }
            Text(
                label,
                Modifier
                    .fillMaxWidth()
                    .glass()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { navigate(destination) }
                    .padding(if (Appearance.isMinimal) 14.dp else 18.dp),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        }
        if (searches.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent searches", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    TextButton(onClick = { vm.clearSearchHistory() }) { Text("Clear all", color = AccentContent) }
                }
            }
            items(searches) { entry ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { repeatSearch(entry) }.padding(8.dp)) {
                        Text(entry.term, color = TextPrimary)
                        Text(entry.source, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    IconButton(onClick = { vm.forgetSearch(entry) }) {
                        Icon(Icons.Default.Close, "Delete ${entry.term}", tint = TextSecondary)
                    }
                }
            }
        }
    }
}
