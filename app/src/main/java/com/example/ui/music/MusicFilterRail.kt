package com.example.ui.music

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.PodcastBrowseLanguage
import com.example.data.model.PodcastCatalog
import com.example.ui.theme.AccentContent
import com.example.ui.theme.Appearance
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
internal fun MusicLanguageFilters(
    languages: List<String>,
    selected: List<String>,
    onToggle: (String) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(languages, key = { it }) { language ->
            val checked = selected.any { it.equals(language, ignoreCase = true) }
            MusicFilterPill(
                label = language,
                selected = checked,
                modifier = Modifier.toggleable(checked, role = Role.Checkbox) { onToggle(language) }
            ) { ink ->
                val letter = when (language) {
                    "Malayalam" -> "മ"
                    "Tamil" -> "த"
                    "Hindi" -> "हि"
                    "Telugu" -> "తె"
                    "Punjabi" -> "ਪ"
                    "Kannada" -> "ಕ"
                    else -> language.take(1)
                }
                Box(
                    Modifier.size(24.dp).background(ink.copy(alpha = .13f), musicRowShape)
                        .clearAndSetSemantics { },
                    contentAlignment = Alignment.Center
                ) {
                    Text(letter, color = ink, fontSize = 13.sp, lineHeight = 16.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1)
                    if (checked) Icon(
                        Icons.Filled.Check, null,
                        Modifier.align(Alignment.BottomEnd).offset(3.dp, 2.dp)
                            .size(12.dp).background(ink, CircleShape).padding(1.dp),
                        tint = Appearance.accent
                    )
                }
            }
        }
    }
}

@Composable
internal fun MusicFilterRow(labels: List<String>, selected: String, onSelect: (String) -> Unit) {
    FilterChoices(labels, selected, onSelect) { label, active, modifier ->
        MusicFilterPill(label, active, modifier) { ink ->
            Icon(filterIcon(label), null, Modifier.size(18.dp), tint = ink)
        }
    }
}

@Composable
private fun MusicFilterPill(
    label: String,
    selected: Boolean,
    modifier: Modifier,
    leading: @Composable (Color) -> Unit
) {
    val shape = RoundedCornerShape(if (Appearance.isLegacy) 5.dp else 14.dp)
    val palette = Appearance.palette
    val glass = !Appearance.isMinimal && !Appearance.isLegacy
    val duration = if (Appearance.animationsEnabled) 165 else 0
    val fill by animateColorAsState(
        if (selected) Appearance.accent else palette.surfaceElevated,
        tween(duration), label = "filter fill"
    )
    val ink by animateColorAsState(
        if (selected) Appearance.onAccent else TextPrimary,
        tween(duration), label = "filter text"
    )
    val surface = if (glass) {
        val highlight = lerp(fill, Color.White, if (selected) .12f else .045f)
        Modifier.background(Brush.verticalGradient(listOf(highlight, fill)), shape)
            .border(1.dp, if (selected) ink.copy(alpha = .16f) else palette.outline, shape)
    } else Modifier.background(fill, shape)

    Box(Modifier.heightIn(min = 48.dp).clip(shape).then(modifier), contentAlignment = Alignment.Center) {
        Row(
            surface.heightIn(min = 38.dp).padding(start = 9.dp, end = 13.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            leading(ink)
            Text(label, color = ink, fontSize = 13.sp, lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

// Library shortcuts and the full podcast category list can select an off-screen item.
@Composable
private fun FilterChoices(
    labels: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    content: @Composable (String, Boolean, Modifier) -> Unit
) {
    val index = labels.indexOf(selected)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = index.coerceAtLeast(0))
    val motion = Appearance.animationsEnabled
    LaunchedEffect(index) {
        if (index < 0) return@LaunchedEffect
        val layout = state.layoutInfo
        val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
        if (item == null || item.offset < layout.viewportStartOffset ||
            item.offset + item.size > layout.viewportEndOffset) {
            if (motion) state.animateScrollToItem(index) else state.scrollToItem(index)
        }
    }
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(labels, key = { it }) { label ->
            val active = label == selected
            content(label, active, Modifier.selectable(active, role = Role.RadioButton) { onSelect(label) })
        }
    }
}

private enum class PodcastPicker { Category, Language }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PodcastFilters(
    category: String,
    languageCode: String,
    onCategory: (String) -> Unit,
    onLanguage: (String) -> Unit
) {
    val categories = remember { listOf("All") + PodcastCatalog.CATEGORIES.map { it.label } }
    val language = PodcastBrowseLanguage.fromCode(languageCode)
    var picker by remember { mutableStateOf<PodcastPicker?>(null) }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                Modifier.clip(musicRowShape)
                    .clickable(role = Role.Button) { picker = PodcastPicker.Category }
                    .heightIn(min = 48.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Categories", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(20.dp), tint = TextSecondary)
            }
            Row(
                Modifier.weight(1f, fill = false).clip(musicRowShape)
                    .clickable(role = Role.Button, onClickLabel = "Choose language and region") {
                        picker = PodcastPicker.Language
                    }
                    .heightIn(min = 48.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Outlined.Language, null, Modifier.size(17.dp), tint = AccentContent)
                Text(language.label, color = AccentContent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(17.dp), tint = AccentContent)
            }
        }
        FilterChoices(categories, category, onCategory) { label, active, modifier ->
            val shape = RoundedCornerShape(if (Appearance.isLegacy) 5.dp else 16.dp)
            val scale by animateFloatAsState(
                if (active) 1f else .91f, tween(if (Appearance.animationsEnabled) 180 else 0),
                label = "category icon"
            )
            Column(
                Modifier.widthIn(min = 62.dp).clip(shape).then(modifier).padding(horizontal = 4.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    Modifier.size(46.dp).graphicsLayer { scaleX = scale; scaleY = scale }
                        .background(if (active) Appearance.accent else Appearance.palette.surfaceElevated, shape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(filterIcon(label), null, Modifier.size(23.dp),
                        tint = if (active) Appearance.onAccent else TextPrimary)
                }
                Text(label, color = if (active) AccentContent else TextSecondary,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
            }
        }
    }

    val open = picker ?: return
    val byCategory = open == PodcastPicker.Category
    val options = PodcastBrowseLanguage.OPTIONS
    val index = if (byCategory) categories.indexOf(category) else options.indexOf(language)
    val corner = if (Appearance.isLegacy) 6.dp else 20.dp
    ModalBottomSheet(
        onDismissRequest = { picker = null },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = corner, topEnd = corner),
        containerColor = Appearance.palette.surface,
        contentColor = TextPrimary
    ) {
        Text(if (byCategory) "Categories" else "Language & region", fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 24.dp, bottom = 10.dp))
        LazyColumn(
            state = rememberLazyListState(initialFirstVisibleItemIndex = index.coerceAtLeast(0)),
            modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).selectableGroup(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp)
        ) {
            if (byCategory) {
                items(categories, key = { it }) { label ->
                    MusicChoiceRow(label, category == label) {
                        picker = null
                        onCategory(label)
                    }
                }
            } else {
                items(options, key = { it.code }) { option ->
                    MusicChoiceRow(option.label, language.code == option.code) {
                        picker = null
                        onLanguage(option.code)
                    }
                }
            }
        }
    }
}

private fun filterIcon(label: String): ImageVector = when (label) {
    "All" -> Icons.Outlined.GridView
    "Music", "Songs" -> Icons.Outlined.MusicNote
    "Artists" -> Icons.Outlined.People
    "Albums" -> Icons.Outlined.Album
    "Playlists" -> Icons.Outlined.LibraryMusic
    "Radio" -> Icons.Outlined.Radio
    "Favorites" -> Icons.Outlined.FavoriteBorder
    "Offline" -> Icons.Outlined.OfflinePin
    "Karaoke" -> Icons.Outlined.Mic
    "History" -> Icons.Outlined.History
    "Arts" -> Icons.Outlined.Palette
    "Business" -> Icons.Outlined.BusinessCenter
    "Comedy" -> Icons.Outlined.SentimentVerySatisfied
    "Education" -> Icons.Outlined.School
    "Fiction" -> Icons.Outlined.AutoStories
    "Health & Fitness" -> Icons.Outlined.MonitorHeart
    "Kids & Family" -> Icons.Outlined.FamilyRestroom
    "Leisure" -> Icons.Outlined.SportsEsports
    "News" -> Icons.Outlined.Newspaper
    "Science" -> Icons.Outlined.Science
    "Society & Culture" -> Icons.Outlined.Public
    "Sports" -> Icons.Outlined.SportsSoccer
    "Technology" -> Icons.Outlined.Memory
    "True Crime" -> Icons.Outlined.Fingerprint
    "TV & Film" -> Icons.Outlined.Movie
    else -> Icons.Outlined.Podcasts
}
