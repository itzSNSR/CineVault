package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.data.download.DownloadChoice
import com.example.data.download.DownloadEpisode
import com.example.data.download.DownloadOptions
import com.example.data.download.DownloadPreferences
import com.example.data.download.DownloadStorage
import com.example.data.download.OfflineSubtitlePack
import com.example.data.download.QualityFallback
import com.example.ui.components.EpisodeSearchField
import com.example.ui.components.LiquidFilterChip
import com.example.ui.components.LiquidGlassButton
import com.example.ui.theme.*
import com.example.util.SubtitlePreference
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/**
 * Refined unified download selection sheet:
 * - Fixed compact header
 * - Manual From/To numeric range selection (selects range without filtering list)
 * - Collapsible independently scrollable full episode list with downloaded indicators
 * - Video quality, Audio/source picker, Searchable subtitle picker
 * - Advanced Options (quality fallback policies)
 * - Friendly storage folder name + sticky Download button
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UniversalDownloadDialog(
    options: DownloadOptions,
    downloadedFiles: List<File> = emptyList(),
    resolveVariant: suspend (DownloadOptions, String?, DownloadEpisode?) -> com.example.data.model.PlayInfo,
    onDismiss: () -> Unit,
    onConfirm: (DownloadChoice) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val settings = DownloadPreferences.current
    val palette = Appearance.palette
    val scope = rememberCoroutineScope()

    val initialQuality = remember(options) {
        options.qualities.firstOrNull { it.equals(options.defaultQuality, true) }
            ?: options.qualities.firstOrNull { it.equals("1080p", true) }
            ?: options.qualities.firstOrNull().orEmpty()
    }
    var quality by remember(options) { mutableStateOf(initialQuality) }
    var audio by remember(options) {
        mutableStateOf(
            options.audios.firstOrNull {
                settings.preferredAudio != null &&
                    (it.name.equals(settings.preferredAudio, true) || it.resourceId == settings.preferredAudio)
            } ?: options.audios.firstOrNull { it.resourceId == options.selectedResourceId }
                ?: options.audios.firstOrNull()
        )
    }
    var fallback by remember(options) { mutableStateOf(QualityFallback.EXACT) }
    var subtitles by remember(options) {
        mutableStateOf(
            options.subtitleLanguages
                .filter { settings.autoSubtitles && requiresSubtitle(it, settings.preferredSubtitles) }
                .toSet()
        )
    }
    var season by remember(options) { mutableStateOf(options.preselectedSeason) }
    var episodeQuery by remember { mutableStateOf("") }
    var fromEpisode by remember { mutableStateOf("") }
    var toEpisode by remember { mutableStateOf("") }
    var rangeError by remember { mutableStateOf<String?>(null) }
    var episodeListExpanded by remember { mutableStateOf(false) }
    var advancedExpanded by remember { mutableStateOf(false) }
    var showSubtitlePicker by remember { mutableStateOf(false) }

    val selected = remember(options) {
        mutableStateListOf<DownloadEpisode>().apply {
            options.episodes.firstOrNull {
                it.season == options.preselectedSeason && it.number == options.preselectedEpisode
            }?.let { add(it) }
        }
    }

    val seasonEpisodes = remember(options, season) {
        options.episodes.filter { it.season == season }.sortedBy { it.number }
    }
    val downloadedEpSet = remember(options.subjectTitle, downloadedFiles, season) {
        val cleanShow = options.subjectTitle.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
        downloadedFiles.mapNotNull { file ->
            val name = file.nameWithoutExtension.lowercase(Locale.ROOT)
            val norm = name.replace(Regex("[^a-z0-9]"), "")
            if (cleanShow.isNotEmpty() && !norm.contains(cleanShow.take(10))) return@mapNotNull null
            val match = Regex("s0*${season}e0*(\\d+)", RegexOption.IGNORE_CASE).find(name)
            match?.groupValues?.getOrNull(1)?.toIntOrNull()
        }.toSet()
    }
    val episodeListState = rememberLazyListState()

    val probe = selected.lastOrNull() ?: seasonEpisodes.firstOrNull()
    val initialProbe = options.episodes.firstOrNull {
        it.season == options.preselectedSeason && (options.preselectedEpisode == null || it.number == options.preselectedEpisode)
    }
    val resource = audio?.resourceId ?: options.selectedResourceId
    val initial = resource == options.selectedResourceId && probe?.id == initialProbe?.id
    var qualities by remember(options, resource, probe) { mutableStateOf(if (initial) options.qualities else emptyList()) }
    var languages by remember(options, resource, probe) { mutableStateOf(if (initial) options.subtitleLanguages else emptyList()) }
    var loading by remember(options, resource, probe) { mutableStateOf(!initial) }

    LaunchedEffect(options, resource, probe) {
        if (!initial) {
            val info = resolveVariant(options, resource, probe)
            qualities = info.streamList.filter { it.url.isNotBlank() }.map { it.quality }.filter(String::isNotBlank).distinct()
            languages = info.subTitleList.map { it.language }.distinct()
        }
        if (qualities.none { it == quality }) {
            quality = qualities.firstOrNull { it == options.defaultQuality } ?: qualities.firstOrNull().orEmpty()
        }
        subtitles = languages.filter { lang ->
            subtitles.any { OfflineSubtitlePack.matches(lang, it) }
        }.toSet()
        loading = false
    }

    val estimatedBytes = options.durationMinutes?.takeIf { !options.isSeries && quality.isNotBlank() }
        ?.let { DownloadStorage.estimateEpisodeBytes(quality, it) } ?: 0L
    val directory = remember { DownloadStorage.directory(context) }
    val friendlyFolder = remember(directory) { friendlyStorageLabel(directory) }
    val available = remember { DownloadStorage.availableBytes(directory) }

    fun applyRangeSelection() {
        val low = fromEpisode.toIntOrNull()
        val high = toEpisode.toIntOrNull()
        if (low == null && high == null) {
            rangeError = "Enter a starting or ending episode number."
            return
        }
        val minAvail = seasonEpisodes.minOfOrNull { it.number } ?: 1
        val maxAvail = seasonEpisodes.maxOfOrNull { it.number } ?: 1
        val start = (low ?: high ?: minAvail)
        val end = (high ?: low ?: maxAvail)
        if (start > end) {
            rangeError = "From must be less than or equal to To."
            return
        }
        val matches = seasonEpisodes.filter { it.number in start..end }
        if (matches.isEmpty()) {
            rangeError = "No available episodes in $start–$end (available: $minAvail–$maxAvail)."
            return
        }
        rangeError = null
        // Check range episodes while preserving selections from other ranges/seasons.
        val existingIds = selected.map { it.id }.toSet()
        matches.forEach { ep ->
            if (ep.id !in existingIds) selected.add(ep)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianDark
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            // Fixed compact content header.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = options.poster,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp, 58.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianCard)
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        options.subjectTitle,
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (options.isSeries) "Season $season · ${seasonEpisodes.size} episodes" else "Movie download",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            HorizontalDivider(color = palette.outline.copy(alpha = 0.4f))

            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (options.isSeries) {
                    if (options.seasons.size > 1) {
                        item(key = "dl_seasons") {
                            SheetSectionLabel("Season")
                            Spacer(Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(options.seasons.sorted(), key = { it }) { value ->
                                    LiquidFilterChip(
                                        selected = season == value,
                                        onClick = {
                                            season = value
                                            fromEpisode = ""
                                            toEpisode = ""
                                            rangeError = null
                                        },
                                        label = "Season $value"
                                    )
                                }
                            }
                        }
                    }

                    // Manual numeric range selection (checks matching episodes without filtering the list).
                    item(key = "dl_range") {
                        SheetSectionLabel("Select episode range")
                        Spacer(Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = fromEpisode,
                                onValueChange = {
                                    fromEpisode = it.filter(Char::isDigit).take(5)
                                    rangeError = null
                                },
                                label = { Text("From", fontSize = 11.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = toEpisode,
                                onValueChange = {
                                    toEpisode = it.filter(Char::isDigit).take(5)
                                    rangeError = null
                                },
                                label = { Text("To", fontSize = 11.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { applyRangeSelection() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.surfaceElevated,
                                    contentColor = TextPrimary
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(52.dp)
                            ) {
                                Text("Select", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        if (rangeError != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(rangeError!!, color = Color(0xFFEF4444), fontSize = 11.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(
                                    onClick = {
                                        val existingIds = selected.map { it.id }.toSet()
                                        seasonEpisodes.forEach { if (it.id !in existingIds) selected.add(it) }
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) { Text("Select All", color = AccentContent, fontSize = 12.sp) }
                                TextButton(
                                    onClick = { selected.removeAll { it.season == season } },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) { Text("Deselect All", color = TextSecondary, fontSize = 12.sp) }
                            }
                            Text(
                                "${selected.size} selected",
                                color = AccentContent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Collapsible full episode list with search & direct jump.
                    item(key = "dl_episode_list") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.surface)
                                .clickable { episodeListExpanded = !episodeListExpanded }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Episode list (${seasonEpisodes.size})",
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (episodeListExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                tint = TextSecondary
                            )
                        }

                        AnimatedVisibility(visible = episodeListExpanded) {
                            Column(modifier = Modifier.padding(top = 8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        EpisodeSearchField(
                                            query = episodeQuery,
                                            onQueryChange = { episodeQuery = it },
                                            testTag = "download_episode_search"
                                        )
                                    }
                                    val jumpNum = episodeQuery.trim().toIntOrNull()
                                    if (jumpNum != null) {
                                        val targetIdx = seasonEpisodes.indexOfFirst { it.number == jumpNum }
                                        if (targetIdx >= 0) {
                                            TextButton(
                                                onClick = {
                                                    scope.launch { episodeListState.scrollToItem(targetIdx) }
                                                }
                                            ) { Text("Jump", color = AccentContent, fontSize = 12.sp) }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                val qLower = episodeQuery.trim().lowercase(Locale.ROOT)
                                val displayed = remember(seasonEpisodes, qLower) {
                                    if (qLower.isEmpty() || qLower.toIntOrNull() != null) seasonEpisodes
                                    else seasonEpisodes.filter {
                                        it.number.toString().contains(qLower) ||
                                            it.title.lowercase(Locale.ROOT).contains(qLower)
                                    }
                                }
                                LazyColumn(
                                    state = episodeListState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(260.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.surface)
                                ) {
                                    items(displayed, key = { it.id }) { episode ->
                                        val isSelected = selected.any { it.id == episode.id }
                                        val isDownloaded = episode.number in downloadedEpSet
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    if (isSelected) selected.removeAll { it.id == episode.id }
                                                    else selected.add(episode)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = isSelected,
                                                onCheckedChange = { checked ->
                                                    if (checked) {
                                                        if (!isSelected) selected.add(episode)
                                                    } else {
                                                        selected.removeAll { it.id == episode.id }
                                                    }
                                                },
                                                colors = CheckboxDefaults.colors(
                                                    checkedColor = CinematicRed,
                                                    checkmarkColor = OnAccent
                                                )
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                val epTitle = episode.title.trim()
                                                val hasDistinctTitle = epTitle.isNotEmpty() &&
                                                    !epTitle.equals("Episode ${episode.number}", ignoreCase = true)
                                                Text(
                                                    text = if (hasDistinctTitle) "E${episode.number} · $epTitle" else "Episode ${episode.number}",
                                                    color = TextPrimary,
                                                    fontSize = 13.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (isDownloaded) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(
                                                            Icons.Filled.CheckCircle,
                                                            contentDescription = null,
                                                            tint = Color(0xFF16A34A),
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("Downloaded", color = Color(0xFF16A34A), fontSize = 10.sp)
                                                    }
                                                }
                                            }
                                        }
                                        HorizontalDivider(color = palette.outline.copy(alpha = 0.2f))
                                    }
                                }
                            }
                        }
                    }
                }

                // Video quality.
                item(key = "dl_quality") {
                    SheetSectionLabel("Video quality")
                    Spacer(Modifier.height(6.dp))
                    if (qualities.isEmpty()) {
                        Text(
                            if (loading) "Checking available qualities…" else "No downloadable qualities reported.",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            qualities.forEach { value ->
                                LiquidFilterChip(
                                    selected = quality.equals(value, true),
                                    onClick = { quality = value },
                                    label = value
                                )
                            }
                        }
                    }
                }

                // Audio / source.
                if (options.audios.isNotEmpty()) {
                    item(key = "dl_audio") {
                        SheetSectionLabel("Audio / source")
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            options.audios.forEach { value ->
                                LiquidFilterChip(
                                    selected = audio == value,
                                    onClick = { audio = value },
                                    label = value.name
                                )
                            }
                        }
                    }
                }

                // Searchable subtitle picker button instead of dumping all languages as chips.
                if (languages.isNotEmpty()) {
                    item(key = "dl_subtitles") {
                        SheetSectionLabel("Subtitles")
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.surface)
                                .border(0.75.dp, palette.outline.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                .clickable { showSubtitlePicker = true }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Subtitles, contentDescription = null, tint = AccentContent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (subtitles.isEmpty()) "None" else subtitles.joinToString(", "),
                                color = TextPrimary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text("Choose", color = AccentContent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                // Advanced Options (quality fallback policies).
                if (options.isSeries && qualities.size > 1) {
                    item(key = "dl_advanced") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { advancedExpanded = !advancedExpanded }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Advanced options",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (advancedExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                tint = TextSecondary
                            )
                        }
                        AnimatedVisibility(visible = advancedExpanded) {
                            Column(modifier = Modifier.padding(top = 6.dp)) {
                                Text("When requested quality is unavailable", color = TextSecondary, fontSize = 12.sp)
                                Spacer(Modifier.height(6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    QualityFallback.entries.forEach { policy ->
                                        LiquidFilterChip(
                                            selected = fallback == policy,
                                            onClick = { fallback = policy },
                                            label = policy.label
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Storage summary with friendly folder name.
                item(key = "dl_summary") {
                    HorizontalDivider(color = palette.outline.copy(alpha = 0.35f))
                    Spacer(Modifier.height(8.dp))
                    SummaryRow("Items", if (options.isSeries) "${selected.size} episodes" else "1 movie")
                    if (estimatedBytes > 0) SummaryRow("Estimated size", "≈ ${DownloadStorage.formatBytes(estimatedBytes)}")
                    SummaryRow("Free space", DownloadStorage.formatBytes(available))
                    SummaryRow("Folder", friendlyFolder)
                }
            }

            // Sticky Download button.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ObsidianDark)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                LiquidGlassButton(
                    text = if (options.isSeries) "Download ${selected.size} episode${if (selected.size == 1) "" else "s"}" else "Download",
                    icon = Icons.Filled.Download,
                    enabled = !loading && quality in qualities && quality.isNotBlank() && (!options.isSeries || selected.isNotEmpty()),
                    onClick = {
                        if (quality.isBlank()) return@LiquidGlassButton
                        val uniqueSelection = selected.distinctBy { it.id }
                        if (options.isSeries && uniqueSelection.isEmpty()) return@LiquidGlassButton
                        onConfirm(
                            DownloadChoice(
                                episodes = uniqueSelection,
                                quality = quality,
                                resourceId = audio?.resourceId ?: options.selectedResourceId,
                                sourceId = options.sourceId,
                                provider = options.provider,
                                fallback = fallback,
                                subtitleLanguages = subtitles
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                )
            }
        }
    }

    if (showSubtitlePicker) {
        SearchableSubtitlePickerDialog(
            available = languages,
            selected = subtitles,
            onApply = {
                subtitles = it
                showSubtitlePicker = false
            },
            onDismiss = { showSubtitlePicker = false }
        )
    }
}

@Composable
private fun SearchableSubtitlePickerDialog(
    available: List<String>,
    selected: Set<String>,
    onApply: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = Appearance.palette
    var search by remember { mutableStateOf("") }
    val working = remember(selected) { mutableStateListOf<String>().apply { addAll(selected) } }
    val filtered = remember(available, search) {
        val q = search.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) available else available.filter { it.lowercase(Locale.ROOT).contains(q) }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.surface,
            modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Select subtitles", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search language", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { working.clear() },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text("Clear all (None)", color = TextSecondary, fontSize = 12.sp)
                }
                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                    items(filtered, key = { it }) { lang ->
                        val checked = working.any { it.equals(lang, true) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) working.removeAll { it.equals(lang, true) }
                                    else working.add(lang)
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    if (isChecked) {
                                        if (!checked) working.add(lang)
                                    } else {
                                        working.removeAll { it.equals(lang, true) }
                                    }
                                },
                                colors = CheckboxDefaults.colors(checkedColor = CinematicRed, checkmarkColor = OnAccent)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(lang, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            if (checked) Icon(Icons.Filled.Check, contentDescription = null, tint = AccentContent, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onApply(working.toSet()) },
                        colors = ButtonDefaults.buttonColors(containerColor = CinematicRed, contentColor = OnAccent)
                    ) { Text("Done") }
                }
            }
        }
    }
}

private fun friendlyStorageLabel(directory: File): String {
    val path = directory.absolutePath
    return when {
        path.contains("/Movies/CineVault", ignoreCase = true) -> "Movies / CineVault"
        path.contains("/Android/data/", ignoreCase = true) -> "App storage / CineVault"
        path.contains("/files/CineVault", ignoreCase = true) -> "Internal / CineVault"
        else -> directory.name.ifBlank { "CineVault" }
    }
}

@Composable
private fun SheetSectionLabel(text: String) {
    Text(text, color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextSecondary, fontSize = 12.sp)
        Text(value, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

private fun requiresSubtitle(language: String, preferred: Set<String>): Boolean {
    if (preferred.isEmpty()) return false
    val tag = SubtitlePreference.languageTag(language)
    return preferred.any { it.equals(tag, true) || it.equals(language, true) }
}
