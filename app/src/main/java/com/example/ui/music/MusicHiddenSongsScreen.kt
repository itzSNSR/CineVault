package com.example.ui.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.music.MusicHiddenTracksStore
import com.example.ui.theme.*
import kotlinx.coroutines.launch

/**
 * Shared broken-heart vector matching the user's BitChord design (Issue 39).
 * Used identically across the song menu, Music Settings entry, and Hidden Songs screen.
 */
val BrokenHeartVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "BrokenHeart",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.Transparent),
            stroke = SolidColor(Color.White),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(12f, 20.5f)
            lineTo(4.6f, 13.1f)
            curveTo(2.4f, 10.9f, 2.4f, 7.2f, 4.7f, 5.1f)
            curveTo(6.7f, 3.2f, 9.8f, 3.6f, 11.4f, 5.7f)
            lineTo(12f, 6.5f)
            lineTo(12.6f, 5.7f)
            curveTo(14.2f, 3.6f, 17.3f, 3.2f, 19.3f, 5.1f)
            curveTo(21.6f, 7.2f, 21.6f, 10.9f, 19.4f, 13.1f)
            close()
        }
        path(
            fill = SolidColor(Color.Transparent),
            stroke = SolidColor(Color.White),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(12f, 6.5f)
            lineTo(10.3f, 10.2f)
            lineTo(13.6f, 12.1f)
            lineTo(11.3f, 15.8f)
            lineTo(12f, 19.8f)
        }
    }.build()
}

/**
 * Direct Music Settings -> Hidden Songs management screen (Issue 39).
 * Supports search, manual Add, single Unhide, and bulk Unhide.
 */
@Composable
fun MusicHiddenSongsScreen(
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val palette = Appearance.palette
    val scope = rememberCoroutineScope()
    val hiddenList by MusicHiddenTracksStore.entities.collectAsState()

    var query by remember { mutableStateOf("") }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var addTitle by remember { mutableStateOf("") }
    var addArtist by remember { mutableStateOf("") }

    val filtered = remember(hiddenList, query) {
        val q = query.trim()
        if (q.isEmpty()) hiddenList
        else hiddenList.filter { it.title.contains(q, true) || it.artist.contains(q, true) }
    }

    Box(modifier = Modifier.fillMaxSize().cineVaultScreenBackground()) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
                Icon(BrokenHeartVector, contentDescription = null, tint = AccentContent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Hidden songs", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (selectedKeys.isNotEmpty()) {
                    TextButton(onClick = {
                        val keys = selectedKeys.toList()
                        selectedKeys = emptySet()
                        scope.launch { MusicHiddenTracksStore.unhideBulk(context, keys) }
                    }) {
                        Text("Unhide (${selectedKeys.size})", color = AccentContent, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    IconButton(onClick = { addTitle = ""; addArtist = ""; showAddDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "Add hidden song", tint = TextPrimary)
                    }
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search hidden songs", color = TextSecondary) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = TextSecondary) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear", tint = TextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            )

            Text(
                "These songs are skipped and excluded from Auto Queue, Radio, and recommendations across JioSaavn and YouTube Music. Downloaded files are never deleted.",
                color = TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (hiddenList.isEmpty()) "No hidden songs yet.\nUse Not Interested in any song menu."
                        else "No matches for \"$query\".",
                        color = TextSecondary,
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 28.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.trackKey }) { entity ->
                        val isSelected = entity.trackKey in selectedKeys
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedKeys = if (isSelected) selectedKeys - entity.trackKey else selectedKeys + entity.trackKey
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { checked ->
                                    selectedKeys = if (checked) selectedKeys + entity.trackKey else selectedKeys - entity.trackKey
                                }
                            )
                            MusicArtwork(entity.artworkUrl, entity.title, 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entity.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(entity.artist.ifBlank { "Unknown artist" }, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TextButton(onClick = {
                                scope.launch { MusicHiddenTracksStore.unhide(context, entity.trackKey) }
                            }) {
                                Icon(Icons.Outlined.RestoreFromTrash, contentDescription = null, tint = AccentContent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Unhide", color = AccentContent, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = palette.surface,
            title = { Text("Hide a song manually", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = addTitle, onValueChange = { addTitle = it }, label = { Text("Song title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = addArtist, onValueChange = { addArtist = it }, label = { Text("Artist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val t = addTitle.trim()
                    if (t.isNotEmpty()) {
                        val manual = MusicTrack(
                            id = "manual_${t.lowercase().hashCode()}_${addArtist.lowercase().hashCode()}",
                            source = MusicSource.LOCAL,
                            title = t,
                            artist = addArtist.trim()
                        )
                        scope.launch { MusicHiddenTracksStore.hide(context, manual) }
                        showAddDialog = false
                    }
                }) { Text("Hide", color = AccentContent) }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }
}
