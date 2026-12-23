package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.download.DownloadQueue
import com.example.data.download.DownloadStorage
import com.example.ui.theme.*
import com.example.ui.viewmodel.ActiveDownload

/**
 * Compact media-manager toolbar for Downloads. Shows only applicable actions
 * and tucks secondary batch operations into an overflow menu.
 */
@Composable
fun DownloadManagerToolbar(
    active: List<ActiveDownload>,
    selectionMode: Boolean,
    selectedCount: Int,
    onToggleSelection: () -> Unit,
    onCancelSelected: () -> Unit
) {
    val context = LocalContext.current
    val running = active.count { it.status == android.app.DownloadManager.STATUS_RUNNING }
    val paused = active.count { it.status == android.app.DownloadManager.STATUS_PAUSED }
    val queued = active.count { it.status == android.app.DownloadManager.STATUS_PENDING }
    val failed = active.count { it.status == android.app.DownloadManager.STATUS_FAILED }
    val totalSpeed = active.sumOf { it.bytesPerSecond }
    var menuOpen by remember { mutableStateOf(false) }

    val countsText = remember(running, paused, queued, failed) {
        buildList {
            if (running > 0) add("$running active")
            if (paused > 0) add("$paused paused")
            if (queued > 0) add("$queued queued")
            if (failed > 0) add("$failed failed")
        }.joinToString(" · ")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (totalSpeed > 0L) {
                Text(
                    text = "${DownloadStorage.formatBytes(totalSpeed)}/s",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (countsText.isNotBlank()) {
                Text(text = countsText, color = TextSecondary, fontSize = 12.sp)
            }
        }

        if (selectionMode) {
            TextButton(onClick = onCancelSelected, enabled = selectedCount > 0) {
                Text("Cancel ($selectedCount)", color = Color(0xFFEF4444), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            TextButton(onClick = onToggleSelection) {
                Text("Done", color = AccentContent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        } else {
            if (running > 0) {
                IconButton(onClick = { DownloadQueue.pauseAll(context) }) {
                    Icon(Icons.Filled.PauseCircle, contentDescription = "Pause all", tint = TextPrimary)
                }
            }
            if (paused > 0 || queued > 0) {
                IconButton(onClick = { DownloadQueue.resumeAll(context) }) {
                    Icon(Icons.Filled.PlayCircle, contentDescription = "Resume all", tint = AccentContent)
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More download actions", tint = TextSecondary)
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = Appearance.palette.surface,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (failed > 0) {
                        DropdownMenuItem(
                            text = { Text("Retry failed", color = TextPrimary, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Filled.Refresh, null, tint = AccentContent, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                menuOpen = false
                                DownloadQueue.retryFailed(context)
                            }
                        )
                    }
                    if (active.isNotEmpty()) {
                        DropdownMenuItem(
                            text = { Text("Select items", color = TextPrimary, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Filled.Checklist, null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                menuOpen = false
                                onToggleSelection()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Clear completed", color = TextPrimary, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Filled.DeleteSweep, null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            menuOpen = false
                            DownloadQueue.clearCompleted(context)
                        }
                    )
                }
            }
        }
    }
}
