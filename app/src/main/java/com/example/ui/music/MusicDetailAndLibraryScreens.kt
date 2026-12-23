package com.example.ui.music

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.data.model.KaraokeRecording
import com.example.data.model.MusicArtist
import com.example.data.model.MusicDownloadState
import com.example.data.model.MusicPlaylist
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.music.MusicDownloadEngine
import com.example.music.MusicPlayerController
import com.example.music.MusicPreferences
import com.example.ui.theme.*
import com.example.ui.viewmodel.MusicViewModel
import com.example.util.CineVaultShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

@Composable
fun MusicArtistDetailScreen(
    artist: MusicArtist,
    viewModel: MusicViewModel,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onOpenFullPlayer: () -> Unit = {},
    onOpenKaraoke: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {}
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val currentTrack by MusicPlayerController.currentTrack.collectAsState()
    val isPlaying by MusicPlayerController.isPlaying.collectAsState()
    val favArtists by viewModel.favoriteArtists.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val downloadedKeys = remember(downloads) {
        downloads.filter { it.downloadState == MusicDownloadState.COMPLETED }.map { it.trackKey }.toSet()
    }
    val isFav = favArtists.any { it.artistKey == artist.stableKey }
    var menuTrack by remember { mutableStateOf<MusicTrack?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .cineVaultScreenBackground()
            .pointerInput(Unit) { detectTapGestures {} }
    ) {
        LazyColumn(
            contentPadding = PaddingValues(bottom = bottomPadding),
            modifier = Modifier.fillMaxSize().statusBarsPadding()
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = {
                            CineVaultShare.shareMusic(context, artist.name, provider = artist.source.id, contentId = artist.id, type = "artist")
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share artist", tint = TextPrimary)
                    }
                }
            }
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MusicArtwork(
                        url = artist.artworkUrl,
                        fallbackLabel = artist.name,
                        size = 148.dp,
                        shape = CircleShape,
                        targetPx = MusicArtworkUrls.HEADER_ART_PX
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(artist.name, color = TextPrimary, fontSize = 23.sp, lineHeight = 28.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    if (artist.subtitle.isNotBlank()) {
                        Text(artist.subtitle, color = TextSecondary, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = {
                                if (artist.topSongs.isNotEmpty()) {
                                    MusicPlayerController.playTrack(context, artist.topSongs.first(), artist.topSongs, artist.name)
                                }
                            },
                            enabled = artist.topSongs.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandMusicGreen, contentColor = Color.Black),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = { viewModel.toggleFavoriteArtist(artist) },
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(
                                if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = null,
                                tint = if (isFav) BrandMusicGreen else TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isFav) "Following" else "Follow", color = TextPrimary)
                        }
                    }
                }
            }
            if (viewModel.isArtistLoading && artist.topSongs.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = BrandMusicGreen, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                    }
                }
            }
            if (artist.topSongs.isNotEmpty()) {
                item {
                    Text("Popular songs", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                }
                itemsIndexed(artist.topSongs, key = { _, t -> t.stableKey }) { idx, tr ->
                    MusicSongRow(
                        track = tr,
                        leadingIndex = idx + 1,
                        isCurrent = currentTrack?.stableKey == tr.stableKey,
                        isPlaying = isPlaying,
                        isDownloaded = tr.stableKey in downloadedKeys,
                        onPlay = { MusicPlayerController.playTrack(context, tr, artist.topSongs, artist.name) },
                        onMore = { menuTrack = tr }
                    )
                }
            }
            if (artist.albums.isNotEmpty()) {
                item {
                    Text("Albums", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 10.dp))
                }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(artist.albums, key = { it.stableKey }) { al ->
                            SquareMusicCard(al.title, al.year, al.artworkUrl, onClick = { viewModel.openPlaylistOrAlbum(al) })
                        }
                    }
                }
            }
            if (artist.relatedArtists.isNotEmpty()) {
                item {
                    Text("Related artists", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 10.dp))
                }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(artist.relatedArtists, key = { it.stableKey }) { rel ->
                            Column(
                                modifier = Modifier.width(86.dp).clickable { viewModel.openArtist(rel) },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                MusicArtwork(rel.artworkUrl, rel.name, 74.dp, shape = CircleShape)
                                Spacer(Modifier.height(6.dp))
                                Text(rel.name, color = TextPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }

    menuTrack?.let { tr ->
        MusicTrackMenuSheet(
            track = tr,
            viewModel = viewModel,
            onDismiss = { menuTrack = null },
            onOpenLyrics = { MusicPlayerController.playTrack(context, tr, artist.topSongs, artist.name); onOpenFullPlayer() },
            onOpenKaraoke = { MusicPlayerController.playTrack(context, tr, artist.topSongs, artist.name); onOpenKaraoke() },
            onOpenEqualizer = onOpenEqualizer,
            onOpenAlbum = { viewModel.openAlbumById(tr.albumId, tr.album, tr.artworkUrl, tr.source) }
        )
    }
}

@Composable
fun MusicAlbumPlaylistDetailScreen(
    playlist: MusicPlaylist,
    viewModel: MusicViewModel,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onOpenFullPlayer: () -> Unit = {},
    onOpenKaraoke: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {}
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val palette = Appearance.palette
    val currentTrack by MusicPlayerController.currentTrack.collectAsState()
    val isPlaying by MusicPlayerController.isPlaying.collectAsState()
    val favAlbums by viewModel.favoriteAlbums.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val downloadedKeys = remember(downloads) {
        downloads.filter { it.downloadState == MusicDownloadState.COMPLETED }.map { it.trackKey }.toSet()
    }
    val localId = playlist.localPlaylistId
    val liveLocalRows by if (localId != null) {
        viewModel.observePlaylistTrackRows(localId).collectAsState(initial = emptyList())
    } else {
        remember { mutableStateOf(emptyList()) }
    }
    val displayedTracks: List<MusicTrack> = if (localId != null) liveLocalRows.map { it.toMusicTrack() } else playlist.tracks
    val isFavAlbum = playlist.isAlbum && favAlbums.any { it.albumKey == playlist.stableKey }

    var menuTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var menuRowId by remember { mutableStateOf<Long?>(null) }
    var showOverflow by remember { mutableStateOf(false) }
    var showCollectionSheet by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember(playlist.title) { mutableStateOf(playlist.title) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    // Issue 37: Multi-select in albums/playlists
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var showBatchPlaylistPicker by remember { mutableStateOf(false) }
    var pendingBatchDownload by remember { mutableStateOf<List<MusicTrack>?>(null) }
    val selectedTracks = remember(displayedTracks, selectedIndices) {
        selectedIndices.sorted().mapNotNull { displayedTracks.getOrNull(it) }
    }
    val playlists by viewModel.playlists.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .cineVaultScreenBackground()
            .pointerInput(Unit) { detectTapGestures {} }
    ) {
        LazyColumn(
            contentPadding = PaddingValues(bottom = bottomPadding),
            modifier = Modifier.fillMaxSize().statusBarsPadding()
        ) {
            item {
                if (selectionMode) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.surface)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${selectedTracks.size} selected", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                selectedIndices = if (selectedIndices.size == displayedTracks.size) emptySet()
                                else displayedTracks.indices.toSet()
                            }) {
                                Text(if (selectedIndices.size == displayedTracks.size) "Deselect All" else "Select All", color = AccentContent, fontSize = 12.sp)
                            }
                            TextButton(onClick = { selectionMode = false; selectedIndices = emptySet() }) {
                                Text("Cancel", color = TextSecondary, fontSize = 12.sp)
                            }
                        }
                        if (selectedTracks.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TextButton(onClick = {
                                    MusicPlayerController.playTrack(context, selectedTracks.first(), selectedTracks, playlist.title)
                                    selectionMode = false; selectedIndices = emptySet()
                                }) { Text("Play", color = BrandMusicGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                                TextButton(onClick = {
                                    val s = selectedTracks.shuffled()
                                    MusicPlayerController.playTrack(context, s.first(), s, playlist.title)
                                    selectionMode = false; selectedIndices = emptySet()
                                }) { Text("Shuffle", color = TextPrimary, fontSize = 12.sp) }
                                TextButton(onClick = {
                                    MusicPlayerController.playTracksNextInOrder(context, selectedTracks)
                                    Toast.makeText(context, "Added ${selectedTracks.size} next", Toast.LENGTH_SHORT).show()
                                    selectionMode = false; selectedIndices = emptySet()
                                }) { Text("Next", color = TextPrimary, fontSize = 12.sp) }
                                TextButton(onClick = {
                                    MusicPlayerController.addTracksToQueue(context, selectedTracks)
                                    Toast.makeText(context, "Queued ${selectedTracks.size}", Toast.LENGTH_SHORT).show()
                                    selectionMode = false; selectedIndices = emptySet()
                                }) { Text("Queue", color = TextPrimary, fontSize = 12.sp) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = { showBatchPlaylistPicker = true }) {
                                    Text("Add to Playlist", color = AccentContent, fontSize = 12.sp)
                                }
                                TextButton(onClick = {
                                    if (MusicPreferences.downloadQualityRemembered) {
                                        viewModel.downloadBatch(selectedTracks, groupLabel = playlist.title) { res ->
                                            Toast.makeText(context, "Queued ${res.enqueued} downloads", Toast.LENGTH_SHORT).show()
                                        }
                                        selectionMode = false; selectedIndices = emptySet()
                                    } else {
                                        pendingBatchDownload = selectedTracks
                                    }
                                }) { Text("Download", color = TextPrimary, fontSize = 12.sp) }
                            }
                        }
                    }
                } else Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                    Spacer(Modifier.weight(1f))
                    if (localId == null) {
                        IconButton(
                            onClick = { showCollectionSheet = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More options", tint = TextPrimary)
                        }
                    } else {
                        Box {
                            IconButton(onClick = { showOverflow = true }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Playlist options", tint = TextPrimary)
                            }
                            DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }, containerColor = palette.surface) {
                                DropdownMenuItem(text = { Text("Rename", color = TextPrimary) }, onClick = { showOverflow = false; showRenameDialog = true })
                                DropdownMenuItem(text = { Text("Duplicate", color = TextPrimary) }, onClick = {
                                    showOverflow = false
                                    viewModel.duplicatePlaylist(localId)
                                    Toast.makeText(context, "Playlist duplicated", Toast.LENGTH_SHORT).show()
                                })
                                DropdownMenuItem(text = { Text("Delete playlist", color = MaterialTheme.colorScheme.error) }, onClick = { showOverflow = false; showDeleteConfirm = true })
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MusicArtwork(
                        url = playlist.artworkUrl.ifBlank { displayedTracks.firstOrNull()?.artworkUrl.orEmpty() },
                        fallbackLabel = playlist.title,
                        size = 116.dp,
                        shape = RoundedCornerShape(if (Appearance.isLegacy) 5.dp else 12.dp),
                        targetPx = MusicArtworkUrls.HEADER_ART_PX
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(playlist.title, color = TextPrimary, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (playlist.subtitle.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(playlist.subtitle, color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        val meta = buildList {
                            if (playlist.year.isNotBlank()) add(playlist.year)
                            if (displayedTracks.isNotEmpty()) add("${displayedTracks.size} tracks")
                        }.joinToString(" · ")
                        if (meta.isNotBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(meta, color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            if (displayedTracks.isNotEmpty()) {
                                MusicPlayerController.playTrack(context, displayedTracks.first(), displayedTracks, playlist.title)
                            }
                        },
                        enabled = displayedTracks.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandMusicGreen, contentColor = Color.Black),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Play", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = {
                            if (displayedTracks.isNotEmpty()) {
                                val shuffled = displayedTracks.shuffled()
                                MusicPlayerController.playTrack(context, shuffled.first(), shuffled, playlist.title)
                            }
                        },
                        enabled = displayedTracks.isNotEmpty(),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle", tint = TextPrimary, modifier = Modifier.size(18.dp))
                    }
                    if (playlist.isAlbum) {
                        IconButton(onClick = { viewModel.toggleFavoriteAlbum(playlist) }, modifier = Modifier.size(48.dp)) {
                            Icon(
                                if (isFavAlbum) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = "Save album",
                                tint = if (isFavAlbum) BrandMusicGreen else TextPrimary
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            if (MusicPreferences.downloadQualityRemembered) {
                                viewModel.downloadBatch(displayedTracks, groupLabel = playlist.title) { res ->
                                    val msg = buildString {
                                        append("Queued ${res.enqueued}")
                                        if (res.skippedExisting > 0) append(", ${res.skippedExisting} already saved")
                                        if (res.unsupported > 0) append(", ${res.unsupported} unavailable")
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            } else {
                                pendingBatchDownload = displayedTracks
                            }
                        },
                        enabled = displayedTracks.isNotEmpty(),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = "Download eligible tracks", tint = TextPrimary)
                    }
                }
            }

            if (viewModel.isPlaylistLoading && displayedTracks.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = BrandMusicGreen, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                    }
                }
            }

            itemsIndexed(displayedTracks, key = { idx, t -> if (localId != null) "row_${liveLocalRows.getOrNull(idx)?.rowId ?: idx}" else "tr_${idx}_${t.stableKey}" }) { idx, tr ->
                val isSelected = idx in selectedIndices
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isSelected) AccentContent.copy(alpha = 0.12f) else Color.Transparent),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectionMode) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { checked ->
                                selectedIndices = if (checked) selectedIndices + idx else selectedIndices - idx
                            },
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        MusicSongRow(
                            track = tr,
                            leadingIndex = if (playlist.isAlbum && !selectionMode) idx + 1 else null,
                            isCurrent = currentTrack?.stableKey == tr.stableKey,
                            isPlaying = isPlaying,
                            isDownloaded = tr.stableKey in downloadedKeys,
                            onPlay = {
                                if (selectionMode) {
                                    selectedIndices = if (isSelected) selectedIndices - idx else selectedIndices + idx
                                } else {
                                    MusicPlayerController.playTrack(context, tr, displayedTracks, playlist.title)
                                }
                            },
                            onMore = {
                                if (selectionMode) {
                                    selectedIndices = if (isSelected) selectedIndices - idx else selectedIndices + idx
                                } else {
                                    menuTrack = tr
                                    menuRowId = if (localId != null) liveLocalRows.getOrNull(idx)?.rowId else null
                                }
                            },
                            onLongClick = {
                                selectionMode = true
                                selectedIndices = selectedIndices + idx
                            }
                        )
                    }
                }
            }
        }
    }

    if (showCollectionSheet) {
        MusicCollectionMenuSheet(
            playlist = playlist.copy(tracks = displayedTracks),
            viewModel = viewModel,
            onDismiss = { showCollectionSheet = false }
        )
    }

    menuTrack?.let { tr ->
        val rowIdToRemove = menuRowId
        MusicTrackMenuSheet(
            track = tr,
            viewModel = viewModel,
            onDismiss = { menuTrack = null; menuRowId = null },
            onOpenLyrics = { MusicPlayerController.playTrack(context, tr, displayedTracks, playlist.title); onOpenFullPlayer() },
            onOpenKaraoke = { MusicPlayerController.playTrack(context, tr, displayedTracks, playlist.title); onOpenKaraoke() },
            onOpenEqualizer = onOpenEqualizer,
            onOpenArtist = { viewModel.openArtistById(tr.artistId, tr.artist, tr.source) },
            onOpenAlbum = { viewModel.openAlbumById(tr.albumId, tr.album, tr.artworkUrl, tr.source) },
            contextRemoveLabel = if (localId != null && rowIdToRemove != null) "Remove from playlist" else null,
            onContextRemove = if (localId != null && rowIdToRemove != null) {
                { viewModel.removeTrackRowFromPlaylist(localId, rowIdToRemove) }
            } else null
        )
    }

    if (showRenameDialog && localId != null) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = palette.surface,
            title = { Text("Rename playlist", color = TextPrimary) },
            text = {
                OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(onClick = { viewModel.renamePlaylist(localId, renameText); showRenameDialog = false }) {
                    Text("Save", color = BrandMusicGreen)
                }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }

    if (showDeleteConfirm && localId != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = palette.surface,
            title = { Text("Delete playlist?", color = TextPrimary) },
            text = { Text("Removes \"${playlist.title}\". Downloaded audio files are kept.", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deletePlaylist(localId)
                    showDeleteConfirm = false
                    onBack()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }

    pendingBatchDownload?.let { batch ->
        BatchDownloadQualityDialog(
            label = playlist.title,
            trackCount = batch.size,
            onDismiss = { pendingBatchDownload = null },
            onConfirm = { quality, rememberChoice ->
                if (rememberChoice) MusicPreferences.updateDownloadQuality(quality, rememberChoice = true)
                pendingBatchDownload = null
                viewModel.downloadBatch(batch, quality = quality, groupLabel = playlist.title) { res ->
                    val msg = buildString {
                        append("Queued ${res.enqueued}")
                        if (res.skippedExisting > 0) append(", ${res.skippedExisting} already saved")
                        if (res.unsupported > 0) append(", ${res.unsupported} unavailable")
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
                selectionMode = false
                selectedIndices = emptySet()
            }
        )
    }

    if (showBatchPlaylistPicker && selectedTracks.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showBatchPlaylistPicker = false },
            containerColor = palette.surface,
            title = { Text("Add ${selectedTracks.size} to playlist", color = TextPrimary) },
            text = {
                if (playlists.isEmpty()) {
                    Text("No playlists yet. Create one in Library.", color = TextSecondary, fontSize = 13.sp)
                } else {
                    Column {
                        playlists.forEach { targetPl ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        selectedTracks.forEach { viewModel.addTrackToPlaylist(targetPl.id, it) }
                                        Toast.makeText(context, "Added to ${targetPl.name}", Toast.LENGTH_SHORT).show()
                                        showBatchPlaylistPicker = false
                                        selectionMode = false
                                        selectedIndices = emptySet()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 12.dp)
                            ) {
                                Text(targetPl.name, color = TextPrimary, fontSize = 14.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBatchPlaylistPicker = false }) { Text("Close", color = TextSecondary) } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicLibraryScreen(
    viewModel: MusicViewModel,
    bottomPadding: Dp,
    onOpenFullPlayer: () -> Unit = {},
    onOpenKaraoke: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    onBrowseMusic: () -> Unit = {},
    onOpenRadio: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = Appearance.palette
    val liked by viewModel.likedTracks.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val counts by viewModel.playlistCounts.collectAsState()
    val countMap = remember(counts) { counts.associate { it.playlistId to it.count } }
    val favArtists by viewModel.favoriteArtists.collectAsState()
    val favAlbums by viewModel.favoriteAlbums.collectAsState()
    val history by viewModel.historyTracks.collectAsState()
    val radioFavs by viewModel.radioFavorites.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val completedDownloads = remember(downloads) {
        downloads.filter { it.downloadState == MusicDownloadState.COMPLETED }
    }
    val downloadedKeys = remember(completedDownloads) {
        completedDownloads.map { it.trackKey }.toSet()
    }
    val offlineCount = completedDownloads.size + viewModel.deviceTracks.size
    val currentTrack by MusicPlayerController.currentTrack.collectAsState()
    val isPlaying by MusicPlayerController.isPlaying.collectAsState()

    var sectionFilter by remember { mutableStateOf("Playlists") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showLibraryOverflow by remember { mutableStateOf(false) }
    var showOfflineAddSheet by remember { mutableStateOf(false) }
    var newPlName by remember { mutableStateOf("") }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var menuTrack by remember { mutableStateOf<MusicTrack?>(null) }

    // Karaoke recording management dialogs
    var renameRecording by remember { mutableStateOf<KaraokeRecording?>(null) }
    var renameRecName by remember { mutableStateOf("") }
    var deleteRecording by remember { mutableStateOf<KaraokeRecording?>(null) }
    var exportRecording by remember { mutableStateOf<KaraokeRecording?>(null) }

    LaunchedEffect(sectionFilter) {
        when (sectionFilter) {
            "Karaoke" -> viewModel.refreshKaraokeRecordings()
            "Offline" -> MusicDownloadEngine.verifyCompletedFiles(context)
        }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.scanDeviceMusic()
        } else {
            Toast.makeText(context, "Audio permission needed to scan device folders", Toast.LENGTH_SHORT).show()
        }
    }

    fun triggerDeviceScan() {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED) {
            viewModel.scanDeviceMusic()
        } else {
            audioPermLauncher.launch(perm)
        }
    }

    val pickSongsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.addPickedAudioFiles(uris)
            sectionFilter = "Offline"
            Toast.makeText(context, "Added ${uris.size} song(s)", Toast.LENGTH_SHORT).show()
        }
    }

    val importCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importCsvFile(uri, listName = "Imported playlist")
        }
    }

    val exportKaraokeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/mp4")
    ) { targetUri: Uri? ->
        val rec = exportRecording
        exportRecording = null
        if (targetUri != null && rec != null) {
            scope.launch(Dispatchers.IO) {
                val ok = runCatching {
                    val src = File(rec.filePath)
                    context.contentResolver.openOutputStream(targetUri)?.use { out ->
                        FileInputStream(src).use { input -> input.copyTo(out) }
                    } != null
                }.getOrDefault(false)
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        if (ok) "Saved to Files" else "Unable to save recording",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    val filters = listOf("Playlists", "Favorites", "Offline", "Karaoke", "Artists", "Albums", "Radio", "History")
    val cardShape = RoundedCornerShape(if (Appearance.isLegacy) 5.dp else 12.dp)

    Column(modifier = Modifier.fillMaxSize().cineVaultScreenBackground()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Library", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(
                onClick = {
                    if (sectionFilter == "Offline") showOfflineAddSheet = true
                    else showCreateDialog = true
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Filled.Add, contentDescription = if (sectionFilter == "Offline") "Add offline audio" else "Create playlist", tint = TextPrimary)
            }
            Box {
                IconButton(onClick = { showLibraryOverflow = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Library options", tint = TextPrimary)
                }
                DropdownMenu(
                    expanded = showLibraryOverflow,
                    onDismissRequest = { showLibraryOverflow = false },
                    containerColor = palette.surface
                ) {
                    DropdownMenuItem(
                        text = { Text("Import from other apps (CSV)", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.FileUpload, contentDescription = null, tint = TextSecondary) },
                        onClick = {
                            showLibraryOverflow = false
                            importCsvLauncher.launch(arrayOf("text/*", "application/csv", "*/*"))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add offline audio", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = TextSecondary) },
                        onClick = {
                            showLibraryOverflow = false
                            showOfflineAddSheet = true
                        }
                    )
                }
            }
        }

        // Permanent Favorites & Offline library collection cards.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PermanentCollectionCard(
                title = "Favorites",
                subtitle = if (liked.isEmpty()) "0 songs" else "${liked.size} ${if (liked.size == 1) "song" else "songs"}",
                icon = Icons.Filled.Favorite,
                iconTint = BrandMusicGreen,
                selected = sectionFilter == "Favorites",
                shape = cardShape,
                modifier = Modifier.weight(1f),
                onClick = { sectionFilter = "Favorites" }
            )
            PermanentCollectionCard(
                title = "Offline library",
                subtitle = if (offlineCount == 0) "Downloads & device" else "$offlineCount ${if (offlineCount == 1) "song" else "songs"}",
                icon = Icons.Outlined.LibraryMusic,
                iconTint = AccentContent,
                selected = sectionFilter == "Offline",
                shape = cardShape,
                modifier = Modifier.weight(1f),
                onClick = { sectionFilter = "Offline" }
            )
        }

        Spacer(Modifier.height(6.dp))

        MusicFilterRow(filters, sectionFilter) { sectionFilter = it }

        LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding), modifier = Modifier.fillMaxSize()) {
            when (sectionFilter) {
                "Playlists" -> {
                    if (playlists.isEmpty()) {
                        item {
                            EmptyLibraryState("No playlists yet", "Create a playlist or import songs from a CSV export.", "Create playlist") {
                                showCreateDialog = true
                            }
                        }
                    } else {
                        items(playlists, key = { "pl_${it.id}" }) { pl ->
                            val cnt = countMap[pl.id] ?: 0
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.openPlaylistOrAlbum(
                                            MusicPlaylist(
                                                id = "local_${pl.id}",
                                                source = MusicSource.LOCAL,
                                                title = pl.name,
                                                subtitle = "Playlist",
                                                trackCount = cnt,
                                                localPlaylistId = pl.id
                                            )
                                        )
                                    }
                                    .padding(horizontal = 16.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(46.dp).clip(musicRowShape).background(palette.surfaceElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = BrandMusicGreen)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("$cnt songs", color = TextSecondary, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
                "Favorites" -> {
                    if (liked.isEmpty()) {
                        item { EmptyLibraryState("No liked songs", "Tap the heart on any song to save it here.", "Discover music", onBrowseMusic) }
                    } else {
                        val tracks = liked.map { it.toMusicTrack() }
                        items(tracks, key = { "fav_${it.stableKey}" }) { tr ->
                            MusicSongRow(
                                track = tr,
                                isCurrent = currentTrack?.stableKey == tr.stableKey,
                                isPlaying = isPlaying,
                                isDownloaded = tr.stableKey in downloadedKeys,
                                onPlay = { MusicPlayerController.playTrack(context, tr, tracks, "Favorites") },
                                onMore = { menuTrack = tr }
                            )
                        }
                    }
                }
                "Offline" -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { triggerDeviceScan() },
                                modifier = Modifier.weight(1f).height(40.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (viewModel.isScanningDevice) "Scanning…" else "Scan device", color = TextPrimary, fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { pickSongsLauncher.launch(arrayOf("audio/*")) },
                                modifier = Modifier.weight(1f).height(40.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) {
                                Icon(Icons.Outlined.AudioFile, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Choose songs", color = TextPrimary, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                    val dlTracks = completedDownloads.map { it.toMusicTrack() }
                    val combined = dlTracks + viewModel.deviceTracks
                    if (combined.isEmpty() && !viewModel.isScanningDevice) {
                        item {
                            EmptyLibraryState(
                                "Offline library is empty",
                                "Download songs or tap Scan device / Choose songs to play local audio in place.",
                                "Add audio"
                            ) { showOfflineAddSheet = true }
                        }
                    } else {
                        if (dlTracks.isNotEmpty()) {
                            item {
                                Text("Downloaded in CineVault", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                            }
                            items(dlTracks, key = { "off_dl_${it.stableKey}" }) { tr ->
                                MusicSongRow(
                                    track = tr,
                                    isCurrent = currentTrack?.stableKey == tr.stableKey,
                                    isPlaying = isPlaying,
                                    isDownloaded = true,
                                    onPlay = { MusicPlayerController.playTrack(context, tr, combined, "Offline library") },
                                    onMore = { menuTrack = tr }
                                )
                            }
                        }
                        if (viewModel.deviceTracks.isNotEmpty()) {
                            item {
                                Text("On this device", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp))
                            }
                            items(viewModel.deviceTracks, key = { "off_dev_${it.stableKey}" }) { tr ->
                                MusicSongRow(
                                    track = tr,
                                    isCurrent = currentTrack?.stableKey == tr.stableKey,
                                    isPlaying = isPlaying,
                                    isDownloaded = false,
                                    onPlay = { MusicPlayerController.playTrack(context, tr, combined, "Offline library") },
                                    onMore = { menuTrack = tr }
                                )
                            }
                        }
                    }
                }
                "Karaoke" -> {
                    val recs = viewModel.karaokeRecordings
                    if (recs.isEmpty()) {
                        item {
                            EmptyLibraryState(
                                "No Karaoke recordings yet",
                                "Open any song's menu and choose Karaoke to sing and save private recordings here.",
                                "Open Karaoke",
                                onOpenKaraoke
                            )
                        }
                    } else {
                        items(recs, key = { "krec_${it.filePath}" }) { rec ->
                            KaraokeRecordingRow(
                                recording = rec,
                                onPlay = {
                                    val recTrack = MusicTrack(
                                        id = "karaoke_${rec.filePath.hashCode().toUInt()}",
                                        source = MusicSource.LOCAL,
                                        title = rec.name,
                                        artist = "Karaoke · ${rec.modeLabel}",
                                        durationSec = rec.durationMs / 1000L,
                                        localPath = rec.filePath,
                                        localFolder = "Karaoke",
                                        localFileSize = rec.sizeBytes
                                    )
                                    MusicPlayerController.playTrack(context, recTrack, listOf(recTrack), "Karaoke recordings")
                                },
                                onRename = {
                                    renameRecording = rec
                                    renameRecName = rec.name
                                },
                                onExport = {
                                    exportRecording = rec
                                    exportKaraokeLauncher.launch("${rec.name.replace(Regex("[^a-zA-Z0-9._ -]"), "_")}.m4a")
                                },
                                onShare = {
                                    runCatching {
                                        val file = File(rec.filePath)
                                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "audio/mp4"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Share recording"))
                                    }.onFailure {
                                        Toast.makeText(context, "Unable to share recording", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onDelete = { deleteRecording = rec }
                            )
                        }
                    }
                }
                "Artists" -> {
                    if (favArtists.isEmpty()) {
                        item { EmptyLibraryState("No followed artists", "Follow artists from their page to find them here.", "Discover music", onBrowseMusic) }
                    } else {
                        items(favArtists, key = { "fa_${it.artistKey}" }) { a ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    viewModel.openArtistById(a.rawId, a.name, MusicSource.fromId(a.source), a.artworkUrl)
                                }.padding(horizontal = 16.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MusicArtwork(a.artworkUrl, a.name, 46.dp, shape = CircleShape)
                                Spacer(Modifier.width(12.dp))
                                Text(a.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                "Albums" -> {
                    if (favAlbums.isEmpty()) {
                        item { EmptyLibraryState("No saved albums", "Heart any album to keep it in your library.", "Discover music", onBrowseMusic) }
                    } else {
                        items(favAlbums, key = { "fal_${it.albumKey}" }) { al ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    viewModel.openAlbumById(al.rawId, al.title, al.artworkUrl, MusicSource.fromId(al.source))
                                }.padding(horizontal = 16.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MusicArtwork(al.artworkUrl, al.title, 46.dp, shape = musicRowShape)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(al.title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (al.artist.isNotBlank()) Text(al.artist, color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                "Radio" -> {
                    if (radioFavs.isEmpty()) {
                        item { EmptyLibraryState("No saved stations", "Save favorite radio stations from the Radio tab.", "Browse Radio", onOpenRadio) }
                    } else {
                        items(radioFavs, key = { "rf_${it.stationUuid}" }) { rf ->
                            val st = rf.toStation()
                            RadioStationRow(
                                station = st,
                                isCurrent = currentTrack?.radioStationUuid == st.stationUuid,
                                isPlaying = isPlaying && currentTrack?.radioStationUuid == st.stationUuid,
                                onPlayStop = {
                                    if (currentTrack?.radioStationUuid == st.stationUuid && isPlaying) MusicPlayerController.stop(context)
                                    else MusicPlayerController.playStation(context, st)
                                },
                                onMore = { viewModel.toggleFavoriteStation(st) }
                            )
                        }
                    }
                }
                "History" -> {
                    if (history.isEmpty()) {
                        item { EmptyLibraryState("No listening history yet", "Songs you play will appear here.", "Discover music", onBrowseMusic) }
                    } else {
                        item {
                            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { confirmClearHistory = true }) {
                                    Text("Clear history", color = TextSecondary, fontSize = 12.sp)
                                }
                            }
                        }
                        val tracks = history.map { it.toMusicTrack() }
                        items(tracks, key = { "hist_${it.stableKey}" }) { tr ->
                            MusicSongRow(
                                track = tr,
                                isCurrent = currentTrack?.stableKey == tr.stableKey,
                                isPlaying = isPlaying,
                                isDownloaded = tr.stableKey in downloadedKeys,
                                onPlay = { MusicPlayerController.playTrack(context, tr, tracks, "History") },
                                onMore = { menuTrack = tr }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showOfflineAddSheet) {
        ModalBottomSheet(
            onDismissRequest = { showOfflineAddSheet = false },
            containerColor = palette.surface,
            contentColor = TextPrimary
        ) {
            Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
                Text(
                    "Add offline audio",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                )
                HorizontalDivider(color = palette.outline.copy(alpha = 0.35f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showOfflineAddSheet = false
                            sectionFilter = "Offline"
                            triggerDeviceScan()
                        }
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = TextPrimary)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("Scan device", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text("Index songs in place without copying files", color = TextSecondary, fontSize = 12.sp)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showOfflineAddSheet = false
                            pickSongsLauncher.launch(arrayOf("audio/*"))
                        }
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.AudioFile, contentDescription = null, tint = TextPrimary)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("Choose songs", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text("Pick specific audio files from storage or SD card", color = TextSecondary, fontSize = 12.sp)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Exclude voice notes", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text("Skip clips under 30s and WhatsApp/call folders", color = TextSecondary, fontSize = 12.sp)
                    }
                    Switch(
                        checked = MusicPreferences.excludeShortClips,
                        onCheckedChange = { MusicPreferences.updateExcludeShortClips(it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = BrandMusicGreen, checkedThumbColor = Color.Black)
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = palette.surface,
            title = { Text("Create playlist", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = newPlName,
                    onValueChange = { newPlName = it },
                    placeholder = { Text("Playlist name", color = TextSecondary) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.createPlaylist(newPlName)
                    newPlName = ""
                    showCreateDialog = false
                }) { Text("Create", color = BrandMusicGreen) }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }

    // Playlist CSV import preview dialog
    if (viewModel.isImporting || viewModel.importPreviewRows.isNotEmpty()) {
        val rows = viewModel.importPreviewRows
        val matchedCount = rows.count { it.selected && it.matchedTrack != null }
        val dupCount = rows.count { it.isDuplicate }
        val missingCount = rows.count { it.matchedTrack == null }
        AlertDialog(
            onDismissRequest = { if (!viewModel.isImporting) viewModel.clearImportPreview() },
            containerColor = palette.surface,
            title = { Text("Import playlist", color = TextPrimary) },
            text = {
                if (viewModel.isImporting) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(color = BrandMusicGreen, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                        Text("Matching songs…", color = TextSecondary, fontSize = 14.sp)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = viewModel.importPreviewName,
                            onValueChange = { viewModel.importPreviewName = it },
                            label = { Text("Playlist name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "$matchedCount matched · $dupCount duplicate · $missingCount missing",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !viewModel.isImporting && matchedCount > 0,
                    onClick = {
                        viewModel.commitImportedPlaylist { saved ->
                            Toast.makeText(context, "Saved $saved songs to playlist", Toast.LENGTH_SHORT).show()
                            sectionFilter = "Playlists"
                        }
                    }
                ) { Text("Save $matchedCount matched songs", color = BrandMusicGreen) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.clearImportPreview() }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    renameRecording?.let { rec ->
        AlertDialog(
            onDismissRequest = { renameRecording = null },
            containerColor = palette.surface,
            title = { Text("Rename recording", color = TextPrimary) },
            text = {
                OutlinedTextField(value = renameRecName, onValueChange = { renameRecName = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = renameRecName.trim().replace(Regex("[^a-zA-Z0-9._ -]"), "_").ifBlank { "recording" }
                    val src = File(rec.filePath)
                    val prefix = src.nameWithoutExtension.substringBefore("__", missingDelimiterValue = System.currentTimeMillis().toString())
                    val dest = File(src.parentFile, "${prefix}__${clean}.${src.extension.ifBlank { "m4a" }}")
                    if (src.renameTo(dest)) viewModel.refreshKaraokeRecordings()
                    renameRecording = null
                }) { Text("Save", color = BrandMusicGreen) }
            },
            dismissButton = { TextButton(onClick = { renameRecording = null }) { Text("Cancel", color = TextSecondary) } }
        )
    }

    deleteRecording?.let { rec ->
        AlertDialog(
            onDismissRequest = { deleteRecording = null },
            containerColor = palette.surface,
            title = { Text("Delete recording?", color = TextPrimary) },
            text = { Text("Deletes \"${rec.name}\" from this device.", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { File(rec.filePath).delete() }
                    viewModel.refreshKaraokeRecordings()
                    deleteRecording = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteRecording = null }) { Text("Cancel", color = TextSecondary) } }
        )
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            containerColor = palette.surface,
            title = { Text("Clear listening history?", color = TextPrimary) },
            text = { Text("Removes all songs from your CineMusic listening history. Favorites and downloads remain intact.", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = { viewModel.clearHistory(); confirmClearHistory = false }) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClearHistory = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }

    menuTrack?.let { tr ->
        MusicTrackMenuSheet(
            track = tr,
            viewModel = viewModel,
            onDismiss = { menuTrack = null },
            onOpenLyrics = { MusicPlayerController.playTrack(context, tr, listOf(tr), sectionFilter); onOpenFullPlayer() },
            onOpenKaraoke = { MusicPlayerController.playTrack(context, tr, listOf(tr), sectionFilter); onOpenKaraoke() },
            onOpenEqualizer = onOpenEqualizer,
            onOpenArtist = { viewModel.openArtistById(tr.artistId, tr.artist, tr.source) },
            onOpenAlbum = { viewModel.openAlbumById(tr.albumId, tr.album, tr.artworkUrl, tr.source) },
            contextRemoveLabel = if (sectionFilter == "History") "Remove from history" else null,
            onContextRemove = if (sectionFilter == "History") { { viewModel.removeFromHistory(tr.stableKey) } } else null
        )
    }
}

@Composable
private fun PermanentCollectionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    selected: Boolean,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = Appearance.palette
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) palette.surfaceElevated else palette.surface)
            .border(
                width = if (selected) 1.dp else 0.75.dp,
                color = if (selected) BrandMusicGreen.copy(alpha = 0.65f) else palette.outline.copy(alpha = 0.55f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun KaraokeRecordingRow(
    recording: KaraokeRecording,
    onPlay: () -> Unit,
    onRename: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = Appearance.palette
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(palette.surfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Mic, contentDescription = null, tint = BrandMusicGreen, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(recording.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                recording.modeLabel,
                formatMusicMs(recording.durationMs).takeIf { recording.durationMs > 0L },
                formatCompactBytes(recording.sizeBytes).takeIf { recording.sizeBytes > 0L }
            ).joinToString(" · ")
            Text(meta, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Recording options", tint = TextSecondary)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = palette.surface) {
                DropdownMenuItem(text = { Text("Play", color = TextPrimary) }, onClick = { menuOpen = false; onPlay() })
                DropdownMenuItem(text = { Text("Rename", color = TextPrimary) }, onClick = { menuOpen = false; onRename() })
                DropdownMenuItem(text = { Text("Save to Files", color = TextPrimary) }, onClick = { menuOpen = false; onExport() })
                DropdownMenuItem(text = { Text("Share", color = TextPrimary) }, onClick = { menuOpen = false; onShare() })
                DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) }, onClick = { menuOpen = false; onDelete() })
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(title: String, body: String, cta: String, onCta: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(body, color = TextSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        TextButton(onClick = onCta) {
            Text(cta, color = BrandMusicGreen, fontWeight = FontWeight.SemiBold)
        }
    }
}
