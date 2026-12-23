package com.example.ui.music

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MusicDownloadEntity
import com.example.data.model.MusicAudioQuality
import com.example.data.model.MusicDownloadState
import com.example.data.model.MusicPlaylist
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.data.model.RadioStation
import com.example.music.MusicDownloadEngine
import com.example.music.MusicPlayerController
import com.example.music.MusicPreferences
import com.example.music.MusicSourceResolver
import com.example.ui.theme.*
import com.example.ui.viewmodel.MusicViewModel
import com.example.util.CineVaultShare
import kotlinx.coroutines.launch

/**
 * Single state-aware three-dot sheet used across Home, Search, Artist, Album,
 * Playlist, Queue, Downloads, and Full Player.
 *
 * - Includes **Karaoke** & **Equalizer** shortcuts.
 * - Removed duplicate Song information entry (tap full-player cover art for details).
 * - First download or unremembered choice shows High/Medium/Low + **Remember my choice**.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicTrackMenuSheet(
    track: MusicTrack,
    viewModel: MusicViewModel,
    onDismiss: () -> Unit,
    onOpenLyrics: () -> Unit = {},
    onOpenKaraoke: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    onOpenArtist: () -> Unit = {},
    onOpenAlbum: () -> Unit = {},
    contextRemoveLabel: String? = null,
    onContextRemove: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val palette = Appearance.palette
    val liked by viewModel.likedTracks.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val isLiked = liked.any { it.trackKey == track.stableKey }
    val dlEntity: MusicDownloadEntity? = downloads.firstOrNull { it.trackKey == track.stableKey }
    val dlState = dlEntity?.downloadState

    var showPlaylistSheet by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showDeleteDownloadConfirm by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = if (Appearance.isLegacy) 6.dp else 18.dp,
            topEnd = if (Appearance.isLegacy) 6.dp else 18.dp),
        containerColor = palette.surface,
        contentColor = TextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = palette.outline) }
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            // Pinned track header.
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MusicArtwork(url = track.artworkUrl, fallbackLabel = track.title, size = 46.dp, shape = musicRowShape)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(track.title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(track.artist.takeIf { it.isNotBlank() }, track.album.takeIf { it.isNotBlank() }).joinToString(" · "),
                        color = TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            Spacer(Modifier.height(8.dp))

            // Primary shortcut trio: Favorite | Download | Add to playlist
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SheetShortcutTile(
                    icon = if (isLiked) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    label = if (isLiked) "Favorited" else "Favorite",
                    active = isLiked,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.toggleLikeTrack(track) }
                )

                val dlLabel = when (dlState) {
                    MusicDownloadState.COMPLETED -> "Downloaded"
                    MusicDownloadState.TRANSFERRING, MusicDownloadState.PREPARING, MusicDownloadState.VALIDATING -> "Downloading"
                    MusicDownloadState.QUEUED, MusicDownloadState.WAITING_NETWORK -> "Queued"
                    MusicDownloadState.PAUSED -> "Resume"
                    MusicDownloadState.FAILED, MusicDownloadState.MISSING -> "Retry"
                    null, MusicDownloadState.CANCELLED -> if (track.source.supportsOfflineDownload) "Download" else "Unavailable"
                }
                val dlIcon = when (dlState) {
                    MusicDownloadState.COMPLETED -> Icons.Filled.DownloadDone
                    MusicDownloadState.PAUSED -> Icons.Filled.PlayArrow
                    MusicDownloadState.FAILED, MusicDownloadState.MISSING -> Icons.Filled.Refresh
                    else -> Icons.Outlined.Download
                }
                SheetShortcutTile(
                    icon = dlIcon,
                    label = dlLabel,
                    active = dlState == MusicDownloadState.COMPLETED,
                    enabled = track.source.supportsOfflineDownload || dlState == MusicDownloadState.COMPLETED,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        when (dlState) {
                            MusicDownloadState.COMPLETED -> showDeleteDownloadConfirm = true
                            MusicDownloadState.PAUSED -> {
                                MusicDownloadEngine.resume(context, track.stableKey)
                                Toast.makeText(context, "Resuming download", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }
                            MusicDownloadState.TRANSFERRING, MusicDownloadState.PREPARING, MusicDownloadState.QUEUED -> {
                                MusicDownloadEngine.pause(context, track.stableKey)
                                onDismiss()
                            }
                            else -> {
                                if (!track.source.supportsOfflineDownload) {
                                    Toast.makeText(context, "Downloads unavailable for ${track.source.displayName}", Toast.LENGTH_SHORT).show()
                                } else if (MusicPreferences.downloadQualityRemembered) {
                                    MusicDownloadEngine.enqueue(
                                        context = context,
                                        track = track,
                                        quality = MusicPreferences.downloadQuality,
                                        fromRememberedPreference = true
                                    )
                                    onDismiss()
                                } else {
                                    showQualityDialog = true
                                }
                            }
                        }
                    }
                )

                SheetShortcutTile(
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    label = "Playlist",
                    modifier = Modifier.weight(1f),
                    onClick = { showPlaylistSheet = true }
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = palette.outline.copy(alpha = 0.35f))

            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 390.dp)) {
                item {
                    SheetActionRow(Icons.AutoMirrored.Filled.PlaylistPlay, "Play next") {
                        MusicPlayerController.playNext(context, track)
                        Toast.makeText(context, "Added to play next", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                }
                item {
                    SheetActionRow(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue") {
                        MusicPlayerController.addToQueue(context, track)
                        Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                }
                if (track.source == MusicSource.JIOSAAVN && MusicPreferences.isSourceEnabled(MusicSource.JIOSAAVN)) {
                    item {
                        SheetActionRow(Icons.Filled.Radio, "Start song radio") {
                            MusicPlayerController.startSongRadio(context, track)
                            onDismiss()
                        }
                    }
                }
                if (track.artistId.isNotBlank()) {
                    item {
                        SheetActionRow(Icons.Outlined.Person, "Go to artist") {
                            onDismiss()
                            onOpenArtist()
                        }
                    }
                }
                if (track.albumId.isNotBlank()) {
                    item {
                        SheetActionRow(Icons.Outlined.Album, "Go to album") {
                            onDismiss()
                            onOpenAlbum()
                        }
                    }
                }
                item {
                    SheetActionRow(Icons.Outlined.Lyrics, "Lyrics") {
                        onDismiss()
                        onOpenLyrics()
                    }
                }
                item {
                    // Issue 40: Never force green on inactive Karaoke; match sibling action styling.
                    SheetActionRow(Icons.Outlined.Mic, "Karaoke") {
                        onDismiss()
                        onOpenKaraoke()
                    }
                }
                item {
                    SheetActionRow(Icons.Outlined.Equalizer, "Equalizer") {
                        onDismiss()
                        onOpenEqualizer()
                    }
                }
                if (!track.isPodcast && !track.isRadioStream) {
                    item {
                        SheetActionRow(BrokenHeartVector, "Not Interested") {
                            MusicPlayerController.markNotInterested(context, track)
                            Toast.makeText(context, "Hidden — won't play again", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                    }
                }
                item {
                    SheetActionRow(Icons.Outlined.Share, "Share") {
                        CineVaultShare.shareMusic(context, track.title, track.artist, track.source.id, track.id, type = "song")
                        onDismiss()
                    }
                }
                item {
                    SheetActionRow(Icons.Outlined.Bedtime, "Sleep timer") {
                        showSleepDialog = true
                    }
                }
                if (dlState == MusicDownloadState.COMPLETED) {
                    item {
                        SheetActionRow(Icons.Outlined.DeleteOutline, "Remove download", tint = MaterialTheme.colorScheme.error) {
                            showDeleteDownloadConfirm = true
                        }
                    }
                }
                if (contextRemoveLabel != null && onContextRemove != null) {
                    item {
                        SheetActionRow(Icons.Outlined.RemoveCircleOutline, contextRemoveLabel, tint = MaterialTheme.colorScheme.error) {
                            onDismiss()
                            onContextRemove()
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    if (showQualityDialog) {
        val target by produceState<MusicTrack?>(null, track.stableKey, track.playbackId) {
            value = MusicSourceResolver.downloadTarget(track)
        }
        val ready = target
        val options = buildList {
            if (ready?.supports320 == true && ready.source == MusicSource.JIOSAAVN) add(MusicAudioQuality.HIGH)
            add(MusicAudioQuality.STANDARD)
            add(MusicAudioQuality.LOW)
        }
        var selected by remember(ready) { mutableStateOf(options.first()) }
        var rememberChoice by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            shape = RoundedCornerShape(if (Appearance.isLegacy) 6.dp else 16.dp),
            containerColor = palette.surface,
            title = { Text("Download quality", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(track.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    if (ready == null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = AccentContent)
                        Text("Checking available quality…", color = TextSecondary, fontSize = 12.sp)
                    } else {
                        Text(ready.source.displayName, color = AccentContent, fontSize = 12.sp)
                        options.forEach { quality ->
                            MusicChoiceRow(quality.label, selected == quality) { selected = quality }
                        }
                        if (!ready.supports320 && ready.source == MusicSource.JIOSAAVN) {
                            Text("320 kbps unavailable for this recording.", color = TextSecondary, fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { rememberChoice = !rememberChoice }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Remember my choice", color = TextPrimary, fontSize = 14.sp)
                            Text("Change anytime in Music settings", color = TextSecondary, fontSize = 11.sp)
                        }
                        Switch(
                            checked = rememberChoice,
                            onCheckedChange = { rememberChoice = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = Appearance.onAccent, checkedTrackColor = BrandMusicGreen)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = ready != null, onClick = {
                    if (rememberChoice) MusicPreferences.updateDownloadQuality(selected, rememberChoice = true)
                    MusicDownloadEngine.enqueue(context, track, selected,
                        fromRememberedPreference = rememberChoice, downloadTarget = ready)
                    Toast.makeText(context, "Downloading ${track.title} (${selected.shortLabel})", Toast.LENGTH_SHORT).show()
                    showQualityDialog = false
                    onDismiss()
                }) { Text("Download", color = BrandMusicGreen, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { showQualityDialog = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }

    if (showPlaylistSheet) {
        AddToPlaylistDialog(
            track = track,
            viewModel = viewModel,
            onDismiss = { showPlaylistSheet = false },
            onAdded = { showPlaylistSheet = false; onDismiss() }
        )
    }

    if (showSleepDialog) {
        SleepTimerDialog(onDismiss = { showSleepDialog = false })
    }

    if (showDeleteDownloadConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteDownloadConfirm = false },
            containerColor = palette.surface,
            title = { Text("Remove offline copy?", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Text("Deletes the downloaded audio file for \"${track.title}\". Your favorites and playlists are kept.", color = TextSecondary, fontSize = 14.sp)
            },
            confirmButton = {
                TextButton(onClick = {
                    MusicDownloadEngine.removeCompletedDownload(context, track.stableKey, deleteFile = true)
                    showDeleteDownloadConfirm = false
                    onDismiss()
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDeleteDownloadConfirm = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }
}

/** Shared long-press & overflow sheet for albums and playlists (HTML board 12 / Section 7). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicCollectionMenuSheet(
    playlist: MusicPlaylist,
    viewModel: MusicViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val palette = Appearance.palette
    val favAlbums by viewModel.favoriteAlbums.collectAsState()
    val isSaved = playlist.isAlbum && favAlbums.any { it.albumKey == playlist.stableKey }
    var showBatchQualityDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = if (Appearance.isLegacy) 6.dp else 18.dp,
            topEnd = if (Appearance.isLegacy) 6.dp else 18.dp),
        containerColor = palette.surface,
        contentColor = TextPrimary
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                MusicArtwork(playlist.artworkUrl, playlist.title, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(playlist.title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (playlist.isAlbum) "Album" else "Playlist", color = TextSecondary, fontSize = 13.sp)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Close", tint = TextSecondary) }
            }
            HorizontalDivider(color = palette.outline.copy(alpha = 0.35f), modifier = Modifier.padding(top = 8.dp))
            if (playlist.tracks.isNotEmpty()) {
                SheetActionRow(Icons.AutoMirrored.Filled.PlaylistPlay, "Play next in order") {
                    MusicPlayerController.playTracksNextInOrder(context, playlist.tracks)
                    Toast.makeText(context, "Added ${playlist.tracks.size} tracks next", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
                SheetActionRow(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue") {
                    MusicPlayerController.addTracksToQueue(context, playlist.tracks)
                    Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
                SheetActionRow(Icons.Outlined.Download, "Download eligible songs") {
                    if (MusicPreferences.downloadQualityRemembered) {
                        viewModel.downloadBatch(playlist.tracks, groupLabel = playlist.title) { res ->
                            Toast.makeText(context, "Queued ${res.enqueued} (${res.skippedExisting} already saved)", Toast.LENGTH_SHORT).show()
                        }
                        onDismiss()
                    } else {
                        showBatchQualityDialog = true
                    }
                }
            }
            if (playlist.isAlbum) {
                SheetActionRow(
                    if (isSaved) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    if (isSaved) "Remove from Library" else "Add to Library",
                    tint = if (isSaved) BrandMusicGreen else TextPrimary
                ) {
                    viewModel.toggleFavoriteAlbum(playlist)
                    onDismiss()
                }
            }
            if (playlist.localPlaylistId == null) {
                SheetActionRow(Icons.Outlined.Share, "Share") {
                    CineVaultShare.shareMusic(context, playlist.title, playlist.subtitle, playlist.source.id, playlist.id, type = if (playlist.isAlbum) "album" else "playlist")
                    onDismiss()
                }
            }
        }
    }

    if (showBatchQualityDialog) {
        BatchDownloadQualityDialog(
            label = playlist.title,
            trackCount = playlist.tracks.size,
            onDismiss = { showBatchQualityDialog = false },
            onConfirm = { quality, rememberChoice ->
                if (rememberChoice) MusicPreferences.updateDownloadQuality(quality, rememberChoice = true)
                showBatchQualityDialog = false
                viewModel.downloadBatch(playlist.tracks, quality = quality, groupLabel = playlist.title) { res ->
                    Toast.makeText(context, "Queued ${res.enqueued} (${res.skippedExisting} already saved)", Toast.LENGTH_SHORT).show()
                }
                onDismiss()
            }
        )
    }
}

/** Shared batch download quality prompt respecting "Ask every time" (Issues 11 & 37). */
@Composable
fun BatchDownloadQualityDialog(
    label: String,
    trackCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (MusicAudioQuality, Boolean) -> Unit
) {
    val palette = Appearance.palette
    var selected by remember { mutableStateOf(MusicPreferences.downloadQuality) }
    var rememberChoice by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        shape = RoundedCornerShape(if (Appearance.isLegacy) 6.dp else 16.dp),
        title = { Text("Download quality", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "$label · $trackCount ${if (trackCount == 1) "track" else "tracks"}",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                MusicAudioQuality.entries.forEach { quality ->
                    MusicChoiceRow(quality.label, selected == quality) { selected = quality }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { rememberChoice = !rememberChoice }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Remember my choice", color = TextPrimary, fontSize = 14.sp)
                        Text("Change anytime in Music settings", color = TextSecondary, fontSize = 11.sp)
                    }
                    Switch(
                        checked = rememberChoice,
                        onCheckedChange = { rememberChoice = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = Appearance.onAccent, checkedTrackColor = BrandMusicGreen)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected, rememberChoice) }) {
                Text("Download", color = BrandMusicGreen, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}

@Composable
internal fun MusicChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(musicRowShape)
            .background(AccentContent.copy(alpha = if (selected) .11f else 0f))
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 46.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = if (selected) AccentContent else TextPrimary,
            fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Filled.Check, null, Modifier.size(19.dp), tint = AccentContent)
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text("$label: ", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(value, color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SheetShortcutTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val palette = Appearance.palette
    val tint = when {
        !enabled -> TextSecondary.copy(alpha = 0.45f)
        active -> BrandMusicGreen
        else -> TextPrimary
    }
    Column(
        modifier = modifier
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(if (Appearance.isLegacy) 5.dp else 10.dp))
            .background(if (active) tint.copy(alpha = .11f) else palette.surfaceElevated)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color = TextPrimary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = tint, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun AddToPlaylistDialog(
    track: MusicTrack,
    viewModel: MusicViewModel,
    onDismiss: () -> Unit,
    onAdded: () -> Unit
) {
    val context = LocalContext.current
    val palette = Appearance.palette
    val scope = rememberCoroutineScope()
    val playlists by viewModel.playlists.collectAsState()
    var filter by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var duplicateTarget by remember { mutableStateOf<Pair<Long, String>?>(null) }

    val filtered = remember(playlists, filter) {
        if (filter.isBlank()) playlists else playlists.filter { it.name.contains(filter, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = { Text("Add to playlist", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("New playlist name", color = TextSecondary) },
                    singleLine = true,
                    trailingIcon = {
                        if (newName.isNotBlank()) {
                            TextButton(onClick = {
                                viewModel.createPlaylist(newName, track) {
                                    Toast.makeText(context, "Added to \"$newName\"", Toast.LENGTH_SHORT).show()
                                    onAdded()
                                }
                            }) { Text("Create", color = BrandMusicGreen) }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (playlists.size > 4) {
                    OutlinedTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        placeholder = { Text("Search playlists", color = TextSecondary) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                    items(filtered, key = { it.id }) { pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable {
                                    scope.launch {
                                        val count = viewModel.countInPlaylist(pl.id, track.stableKey)
                                        if (count > 0) duplicateTarget = pl.id to pl.name
                                        else {
                                            viewModel.addTrackToPlaylist(pl.id, track)
                                            Toast.makeText(context, "Added to ${pl.name}", Toast.LENGTH_SHORT).show()
                                            onAdded()
                                        }
                                    }
                                }
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(pl.name, color = TextPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = TextSecondary) } }
    )

    duplicateTarget?.let { (plId, plName) ->
        AlertDialog(
            onDismissRequest = { duplicateTarget = null },
            containerColor = palette.surface,
            title = { Text("Already in playlist", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text("\"${track.title}\" is already in \"$plName\". Add it again?", color = TextSecondary, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addTrackToPlaylist(plId, track)
                    Toast.makeText(context, "Added again to $plName", Toast.LENGTH_SHORT).show()
                    duplicateTarget = null
                    onAdded()
                }) { Text("Add anyway", color = BrandMusicGreen) }
            },
            dismissButton = { TextButton(onClick = { duplicateTarget = null }) { Text("Cancel", color = TextSecondary) } }
        )
    }
}

@Composable
fun SleepTimerDialog(onDismiss: () -> Unit) {
    val palette = Appearance.palette
    val remainingMs by MusicPlayerController.sleepRemainingMs.collectAsState()
    val endOfTrack by MusicPlayerController.sleepEndOfTrack.collectAsState()
    val currentTrack by MusicPlayerController.currentTrack.collectAsState()
    val remainingMin = remainingMs?.let { ((it + 59_999L) / 60_000L).toInt().coerceAtLeast(1) }

    var showCustom by remember { mutableStateOf(false) }
    var customHours by remember { mutableStateOf("0") }
    var customMinutes by remember { mutableStateOf("45") }

    val shape = RoundedCornerShape(if (Appearance.isLegacy) 6.dp else 16.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        shape = shape,
        title = { Text("Sleep timer", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (remainingMin != null) {
                    Text(
                        "Stops in ${if (remainingMin >= 60) "${remainingMin / 60}h ${remainingMin % 60}m" else "$remainingMin min"}",
                        color = AccentContent,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                } else if (endOfTrack) {
                    Text("Stops at end of current track", color = AccentContent, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
                }
                if (showCustom) {
                    val total = (customHours.toIntOrNull() ?: 0) * 60 + (customMinutes.toIntOrNull() ?: 0)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            value = customHours,
                            onValueChange = { customHours = it.filter(Char::isDigit).take(2) },
                            label = { Text("Hours") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            value = customMinutes,
                            onValueChange = { customMinutes = it.filter(Char::isDigit).take(3) },
                            label = { Text("Min") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (total !in 1..720) Text("Choose 1 minute to 12 hours", color = TextSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { showCustom = false }) { Text("Back", color = TextSecondary) }
                        TextButton(enabled = total in 1..720, onClick = {
                            MusicPlayerController.setSleepTimerMinutes(total)
                            onDismiss()
                        }) { Text("Set", color = if (total in 1..720) AccentContent else TextSecondary) }
                    }
                } else {
                    val durations = listOf(0 to "Off", 15 to "15 min", 30 to "30 min",
                        60 to "1 hour", 120 to "2 hours", 180 to "3 hours")
                    durations.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (minutes, label) ->
                                val off = minutes == 0 && remainingMs == null && !endOfTrack
                                Box(
                                    Modifier.weight(1f).clip(musicRowShape)
                                        .background(if (off) AccentContent.copy(alpha = .13f) else palette.surfaceElevated)
                                        .clickable {
                                            if (minutes == 0) MusicPlayerController.cancelSleepTimer()
                                            else MusicPlayerController.setSleepTimerMinutes(minutes)
                                            onDismiss()
                                        }.heightIn(min = 46.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(label, color = if (off) AccentContent else TextPrimary,
                                        fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                    if (currentTrack?.isRadioStream == false) {
                        MusicChoiceRow("End of ${if (currentTrack?.isPodcast == true) "episode" else "track"}", endOfTrack) {
                            MusicPlayerController.setSleepTimerEndOfTrack()
                            onDismiss()
                        }
                    }
                    TextButton(onClick = { showCustom = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Timer, null, Modifier.size(18.dp), tint = AccentContent)
                        Spacer(Modifier.width(8.dp))
                        Text("Custom duration", color = AccentContent)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = TextSecondary) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadioStationMenuSheet(
    station: RadioStation,
    viewModel: MusicViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val palette = Appearance.palette
    val favs by viewModel.radioFavorites.collectAsState()
    val current by MusicPlayerController.currentTrack.collectAsState()
    val isFav = favs.any { it.stationUuid == station.stationUuid }
    val isPlayingThis = current?.radioStationUuid == station.stationUuid
    var showDetails by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = if (Appearance.isLegacy) 6.dp else 18.dp,
            topEnd = if (Appearance.isLegacy) 6.dp else 18.dp),
        containerColor = palette.surface,
        contentColor = TextPrimary
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                MusicArtwork(url = station.favicon, fallbackLabel = station.name, size = 48.dp, isRadio = true)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(station.name, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(station.language.takeIf { it.isNotBlank() }, station.country.takeIf { it.isNotBlank() }).joinToString(" · "),
                        color = TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Close", tint = TextSecondary) }
            }
            HorizontalDivider(color = palette.outline.copy(alpha = 0.35f), modifier = Modifier.padding(top = 8.dp))
            SheetActionRow(
                if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                if (isFav) "Remove from favorite stations" else "Save station to favorites",
                tint = if (isFav) BrandMusicGreen else TextPrimary
            ) { viewModel.toggleFavoriteStation(station) }
            SheetActionRow(
                if (isPlayingThis) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                if (isPlayingThis) "Stop radio" else "Play live"
            ) {
                if (isPlayingThis) MusicPlayerController.stop(context) else MusicPlayerController.playStation(context, station)
                onDismiss()
            }
            SheetActionRow(Icons.Outlined.Info, "Station details") { showDetails = true }
            SheetActionRow(Icons.Outlined.Share, "Share station") {
                CineVaultShare.shareRadio(context, station.name, station.country, station.stationUuid)
                onDismiss()
            }
        }
    }

    if (showDetails) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            containerColor = palette.surface,
            title = { Text(station.name, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (station.country.isNotBlank()) InfoLine("Country", station.country)
                    if (station.language.isNotBlank()) InfoLine("Language", station.language)
                    if (station.tags.isNotBlank()) InfoLine("Tags", station.tags)
                    if (station.codec.isNotBlank()) {
                        InfoLine("Stream", if (station.bitrate > 0) "${station.codec} · ${station.bitrate} kbps" else station.codec)
                    }
                    Text("Live broadcasts cannot be sought or exported as tracks.", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
            },
            confirmButton = { TextButton(onClick = { showDetails = false }) { Text("Close", color = AccentContent) } }
        )
    }
}
