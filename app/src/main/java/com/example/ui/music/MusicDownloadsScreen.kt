package com.example.ui.music

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MusicDownloadEntity
import com.example.data.model.MusicDownloadState
import com.example.data.model.MusicSource
import com.example.music.MusicDownloadEngine
import com.example.music.MusicPlayerController
import com.example.ui.components.ActivePlaybackDeleteDialog
import com.example.ui.theme.*
import com.example.ui.viewmodel.MusicViewModel

import kotlinx.coroutines.launch

/**
 * Offline Music Downloads manager (Issues 16, 19, 38).
 *
 * - Separates Downloading (active/paused/waiting) from Failed and Saved offline.
 * - Visual album headings organize display ONLY; tapping any downloaded track plays
 *   through ALL following completed downloads across album headings (Issue 16).
 * - Long-press multi-select enables deduplicated bulk deletion with confirmation (Issue 38).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MusicDownloadsScreen(
    viewModel: MusicViewModel,
    bottomPadding: Dp,
    onBrowseMusic: () -> Unit = {}
) {
    val context = LocalContext.current
    val palette = Appearance.palette
    val scope = rememberCoroutineScope()
    val downloads by viewModel.downloads.collectAsState()
    val speeds by MusicDownloadEngine.liveSpeeds.collectAsState()
    val currentTrack by MusicPlayerController.currentTrack.collectAsState()

    var pendingCancel by remember { mutableStateOf<MusicDownloadEntity?>(null) }
    var pendingDelete by remember { mutableStateOf<MusicDownloadEntity?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    var bulkDeleteStatus by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        MusicDownloadEngine.verifyCompletedFiles(context)
    }

    val active = remember(downloads) {
        downloads.filter { it.downloadState in setOf(MusicDownloadState.QUEUED, MusicDownloadState.PREPARING, MusicDownloadState.TRANSFERRING, MusicDownloadState.VALIDATING, MusicDownloadState.WAITING_NETWORK, MusicDownloadState.PAUSED) }
    }
    val failed = remember(downloads) {
        downloads.filter { it.downloadState == MusicDownloadState.FAILED || it.downloadState == MusicDownloadState.MISSING }
    }
    val completed = remember(downloads) {
        downloads.filter { it.downloadState == MusicDownloadState.COMPLETED }
    }
    val freeBytes = remember(downloads.size) { MusicDownloadEngine.availableStorageBytes(context) }

    Column(modifier = Modifier.fillMaxSize().cineVaultScreenBackground()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Text("${selectedKeys.size} selected", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    selectedKeys = if (selectedKeys.size == completed.size) emptySet()
                    else completed.map { it.trackKey }.toSet()
                }) {
                    Text(if (selectedKeys.size == completed.size) "None" else "All", color = AccentContent, fontSize = 13.sp)
                }
                TextButton(
                    enabled = selectedKeys.isNotEmpty(),
                    onClick = { confirmBulkDelete = true }
                ) {
                    Text("Delete", color = if (selectedKeys.isNotEmpty()) MaterialTheme.colorScheme.error else TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                IconButton(onClick = { selectionMode = false; selectedKeys = emptySet() }) {
                    Icon(Icons.Filled.Close, contentDescription = "Cancel selection", tint = TextPrimary)
                }
            } else {
                Text("Downloads", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (failed.isNotEmpty()) {
                    TextButton(onClick = { MusicDownloadEngine.retryAllFailed(context) }) {
                        Text("Retry failed", color = BrandMusicGreen, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        bulkDeleteStatus?.let { msg ->
            Text(msg, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
        }

        if (downloads.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(14.dp))
                Text("No offline music yet", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Download supported songs from any three-dot menu to play them offline even in airplane mode.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(16.dp))
                TextButton(onClick = onBrowseMusic) {
                    Text("Browse music", color = BrandMusicGreen, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(top = 2.dp, bottom = bottomPadding),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "dl_summary") {
                    Text(
                        text = buildString {
                            append("${completed.size} saved")
                            if (active.isNotEmpty()) append(" · ${active.size} active")
                            if (failed.isNotEmpty()) append(" · ${failed.size} failed")
                            append(" · ${formatCompactBytes(freeBytes)} free")
                        },
                        color = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                if (active.isNotEmpty()) {
                    item(key = "hdr_active") {
                        Text("Downloading", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp))
                    }
                    items(active, key = { "act_${it.trackKey}" }) { item ->
                        val st = item.downloadState
                        val pct = if (item.expectedBytes > 0L) {
                            ((item.downloadedBytes * 100L) / item.expectedBytes).toInt().coerceIn(0, 100)
                        } else -1
                        val speed = speeds[item.trackKey] ?: 0L
                        val etaText = if (speed > 0L && item.expectedBytes > item.downloadedBytes) {
                            val secs = ((item.expectedBytes - item.downloadedBytes) / speed).coerceAtLeast(1L)
                            "${secs}s left"
                        } else ""

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 5.dp)
                                .clip(RoundedCornerShape(if (Appearance.isLegacy) 5.dp else 12.dp))
                                .background(palette.surface)
                                .padding(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MusicArtwork(item.artworkUrl, item.title, 46.dp, shape = musicRowShape)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val src = MusicSource.fromId(item.source).displayName
                                    Text(
                                        buildString {
                                            append(src)
                                            if (item.qualityLabel.isNotBlank()) append(" · ${item.qualityLabel}")
                                            if (pct in 0..100) append(" · $pct%") else append(" · ${st.label}")
                                        },
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (st == MusicDownloadState.PAUSED || st == MusicDownloadState.WAITING_NETWORK) {
                                            MusicDownloadEngine.resume(context, item.trackKey)
                                        } else {
                                            MusicDownloadEngine.pause(context, item.trackKey)
                                        }
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        if (st == MusicDownloadState.PAUSED || st == MusicDownloadState.WAITING_NETWORK) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                        contentDescription = if (st.isActive) "Pause" else "Resume",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(onClick = { pendingCancel = item }, modifier = Modifier.size(40.dp)) {
                                    Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(19.dp))
                                }
                            }
                            if (st.isActive) {
                                Spacer(Modifier.height(6.dp))
                                if (pct in 0..100) {
                                    LinearProgressIndicator(
                                        progress = { pct / 100f },
                                        color = BrandMusicGreen,
                                        trackColor = palette.outline.copy(alpha = 0.35f),
                                        modifier = Modifier.fillMaxWidth().height(3.dp)
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        color = BrandMusicGreen,
                                        trackColor = palette.outline.copy(alpha = 0.35f),
                                        modifier = Modifier.fillMaxWidth().height(3.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = listOfNotNull(
                                    if (item.expectedBytes > 0L) "${formatCompactBytes(item.downloadedBytes)} of ${formatCompactBytes(item.expectedBytes)}"
                                    else if (item.downloadedBytes > 0L) formatCompactBytes(item.downloadedBytes)
                                    else null,
                                    if (speed > 0L && st == MusicDownloadState.TRANSFERRING) formatSpeedCompact(speed) else null,
                                    etaText.takeIf { it.isNotBlank() && st == MusicDownloadState.TRANSFERRING },
                                    item.errorMessage.takeIf { it.isNotBlank() }
                                ).joinToString(" · "),
                                color = TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Separate Failed section (never counted as active or saved!).
                if (failed.isNotEmpty()) {
                    item(key = "hdr_failed") {
                        Text("Failed", color = MaterialTheme.colorScheme.error, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp))
                    }
                    items(failed, key = { "fail_${it.trackKey}" }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(if (Appearance.isLegacy) 5.dp else 12.dp))
                                .background(palette.surface)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicArtwork(item.artworkUrl, item.title, 46.dp, shape = musicRowShape)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.errorMessage.ifBlank { "File could not be verified" }, color = MaterialTheme.colorScheme.error, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { MusicDownloadEngine.resume(context, item.trackKey) }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Retry", tint = BrandMusicGreen, modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = { pendingCancel = item }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove", tint = TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                if (completed.isNotEmpty()) {
                    val grouped = completed.groupBy { it.groupLabel.ifBlank { it.album.ifBlank { "Saved offline" } } }
                    // Issue 16: Queue spans ALL completed downloads in displayed order across album headings.
                    val allOrderedTracks = grouped.values.flatten().map { it.toMusicTrack() }
                    grouped.forEach { (groupName, rows) ->
                        val groupKeys = rows.map { it.trackKey }.toSet()
                        val allGroupSelected = selectionMode && groupKeys.all { it in selectedKeys }
                        item(key = "grp_$groupName") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            if (selectionMode) {
                                                selectedKeys = if (allGroupSelected) selectedKeys - groupKeys else selectedKeys + groupKeys
                                            }
                                        },
                                        onLongClick = {
                                            selectionMode = true
                                            selectedKeys = selectedKeys + groupKeys
                                        }
                                    )
                                    .padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$groupName (${rows.size})",
                                    color = TextSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (selectionMode) {
                                    Text(
                                        if (allGroupSelected) "Deselect group" else "Select group",
                                        color = AccentContent,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                        items(rows, key = { "done_${it.trackKey}" }) { entity ->
                            val tr = entity.toMusicTrack()
                            val srcLabel = MusicSource.fromId(entity.source).displayName
                            val isSelected = entity.trackKey in selectedKeys
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (isSelected) AccentContent.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
                                    .combinedClickable(
                                        onClick = {
                                            if (selectionMode) {
                                                selectedKeys = if (isSelected) selectedKeys - entity.trackKey else selectedKeys + entity.trackKey
                                            } else {
                                                MusicPlayerController.playTrack(
                                                    context = context,
                                                    track = tr,
                                                    queueList = allOrderedTracks,
                                                    fromLabel = "Downloads",
                                                    isOfflineCollection = true
                                                )
                                            }
                                        },
                                        onLongClick = {
                                            selectionMode = true
                                            selectedKeys = selectedKeys + entity.trackKey
                                        }
                                    )
                                    .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (selectionMode) {
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { checked ->
                                            selectedKeys = if (checked) selectedKeys + entity.trackKey else selectedKeys - entity.trackKey
                                        },
                                        modifier = Modifier.padding(end = 6.dp)
                                    )
                                }
                                MusicArtwork(tr.artworkUrl, tr.title, 46.dp, shape = musicRowShape)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        tr.title,
                                        color = if (currentTrack?.stableKey == tr.stableKey) BrandMusicGreen else TextPrimary,
                                        fontSize = 15.sp,
                                        lineHeight = 20.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        listOfNotNull(
                                            tr.artist.takeIf { it.isNotBlank() },
                                            srcLabel,
                                            entity.qualityLabel.takeIf { it.isNotBlank() },
                                            entity.format.uppercase().takeIf { it.isNotBlank() },
                                            formatCompactBytes(entity.downloadedBytes)
                                        ).joinToString(" · "),
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!selectionMode) {
                                    IconButton(onClick = { pendingDelete = entity }, modifier = Modifier.size(44.dp)) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove download", tint = TextSecondary, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingCancel?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingCancel = null },
            containerColor = palette.surface,
            title = { Text("Remove transfer?", color = TextPrimary) },
            text = { Text("Stops and removes partial data for \"${item.title}\".", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = { MusicDownloadEngine.cancel(context, item.trackKey); pendingCancel = null }) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { pendingCancel = null }) { Text("Keep", color = TextSecondary) } }
        )
    }

    pendingDelete?.let { item ->
        val isPlayingThis = currentTrack?.stableKey == item.trackKey
        if (isPlayingThis) {
            ActivePlaybackDeleteDialog(
                fileLabel = item.title,
                onCancel = { pendingDelete = null },
                onStopAndDelete = {
                    val key = item.trackKey
                    pendingDelete = null
                    scope.launch {
                        MusicPlayerController.stop(context)
                        kotlinx.coroutines.delay(150L)
                        MusicDownloadEngine.removeCompletedDownload(context, key, deleteFile = true)
                    }
                }
            )
        } else {
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                containerColor = palette.surface,
                title = { Text("Remove offline file?", color = TextPrimary) },
                text = { Text("Deletes the saved audio for \"${item.title}\". Favorites and playlists are kept.", color = TextSecondary) },
                confirmButton = {
                    TextButton(onClick = { MusicDownloadEngine.removeCompletedDownload(context, item.trackKey, deleteFile = true); pendingDelete = null }) {
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel", color = TextSecondary) } }
            )
        }
    }

    if (confirmBulkDelete) {
        val chosen = completed.filter { it.trackKey in selectedKeys }
        val totalBytes = chosen.sumOf { it.downloadedBytes.coerceAtLeast(0L) }
        val includesPlaying = chosen.any { it.trackKey == currentTrack?.stableKey }
        if (includesPlaying) {
            ActivePlaybackDeleteDialog(
                fileLabel = currentTrack?.title,
                onCancel = { confirmBulkDelete = false },
                onStopAndDelete = {
                    val keys = chosen.map { it.trackKey }
                    confirmBulkDelete = false
                    selectionMode = false
                    selectedKeys = emptySet()
                    scope.launch {
                        MusicPlayerController.stop(context)
                        kotlinx.coroutines.delay(150L)
                        val (freed, fails) = MusicDownloadEngine.removeCompletedDownloadsBulk(context, keys, deleteFile = true)
                        bulkDeleteStatus = if (fails.isEmpty()) {
                            "Deleted ${keys.size} downloads (${formatCompactBytes(freed)} freed)"
                        } else {
                            "Deleted ${keys.size - fails.size}; failed: ${fails.joinToString(", ")}"
                        }
                    }
                }
            )
        } else {
            AlertDialog(
                onDismissRequest = { confirmBulkDelete = false },
                containerColor = palette.surface,
                title = { Text("Delete ${chosen.size} downloads?", color = TextPrimary) },
                text = {
                    Text(
                        "Frees about ${formatCompactBytes(totalBytes)}. Favorites, playlists and imported originals are preserved.",
                        color = TextSecondary
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val keys = chosen.map { it.trackKey }
                        confirmBulkDelete = false
                        selectionMode = false
                        selectedKeys = emptySet()
                        scope.launch {
                            val (freed, fails) = MusicDownloadEngine.removeCompletedDownloadsBulk(context, keys, deleteFile = true)
                            bulkDeleteStatus = if (fails.isEmpty()) {
                                "Deleted ${keys.size} downloads (${formatCompactBytes(freed)} freed)"
                            } else {
                                "Deleted ${keys.size - fails.size}; failed: ${fails.joinToString(", ")}"
                            }
                        }
                    }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = { TextButton(onClick = { confirmBulkDelete = false }) { Text("Cancel", color = TextSecondary) } }
            )
        }
    }
}
