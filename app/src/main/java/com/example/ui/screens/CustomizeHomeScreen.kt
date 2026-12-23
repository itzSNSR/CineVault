package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.preferences.HomeLayoutPreferences
import com.example.data.preferences.PreferencesManager
import com.example.ui.components.LiquidFilterChip
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel
import com.example.util.HomeLayoutConfig
import com.example.util.HomeSectionEntry

@Composable
fun CustomizeHomeScreen(
    viewModel: MovieViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val palette = Appearance.palette
    val providers = listOf(
        PreferencesManager.PROVIDER_MOVIEBOX to "MovieBox",
        PreferencesManager.PROVIDER_ANIFAM to "AniFam",
        PreferencesManager.PROVIDER_CASTLE to "CASTLE"
    )
    var editingProvider by remember { mutableStateOf(viewModel.activeProvider) }
    val revision = HomeLayoutPreferences.revision
    val discovered = viewModel.getDiscoveredHomeSections(editingProvider)
    val saved = remember(editingProvider, revision) { HomeLayoutPreferences.getLayout(editingProvider) }

    val sections = remember(discovered, saved) {
        if (saved.orderedIds.isEmpty()) discovered
        else {
            val rank = saved.orderedIds.withIndex().associate { it.value to it.index }
            val known = discovered.filter { it.stableId in rank }.sortedBy { rank[it.stableId] ?: Int.MAX_VALUE }
            val added = discovered.filter { it.stableId !in rank }
            known + added
        }
    }

    var workingOrder by remember(sections) { mutableStateOf(sections) }
    var hiddenIds by remember(editingProvider, saved) { mutableStateOf(saved.hiddenIds) }
    var draggedId by remember { mutableStateOf<String?>(null) }
    var dragDeltaY by remember { mutableFloatStateOf(0f) }
    val rowHeightPx = with(LocalDensity.current) { 52.dp.toPx() }

    fun persist(nextOrder: List<HomeSectionEntry> = workingOrder, nextHidden: Set<String> = hiddenIds) {
        HomeLayoutPreferences.saveLayout(
            editingProvider,
            HomeLayoutConfig(
                orderedIds = nextOrder.map { it.stableId },
                hiddenIds = nextHidden
            )
        )
    }

    fun moveItem(from: Int, to: Int) {
        if (from == to || from !in workingOrder.indices || to !in workingOrder.indices) return
        val mutable = workingOrder.toMutableList()
        val item = mutable.removeAt(from)
        mutable.add(to, item)
        workingOrder = mutable
        persist(nextOrder = mutable)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .cineVaultScreenBackground()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
            }
            Text(
                text = "Customize Home",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = {
                    HomeLayoutPreferences.restoreDefault(editingProvider)
                    hiddenIds = emptySet()
                    workingOrder = viewModel.getDiscoveredHomeSections(editingProvider)
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(Icons.Filled.Restore, contentDescription = null, tint = AccentContent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset", color = AccentContent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }

        // Per-provider selector tabs.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            providers.forEach { (id, label) ->
                LiquidFilterChip(
                    selected = editingProvider == id,
                    onClick = { editingProvider = id },
                    label = label
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        if (workingOrder.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Open Home with this provider once to load its sections.",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                itemsIndexed(workingOrder, key = { _, item -> item.stableId }) { index, entry ->
                    val isDragging = draggedId == entry.stableId
                    val isVisible = entry.stableId !in hiddenIds

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragDeltaY else 0f
                                shadowElevation = if (isDragging) 6f else 0f
                            }
                            .semantics {
                                customActions = buildList {
                                    if (index > 0) {
                                        add(CustomAccessibilityAction("Move up") {
                                            moveItem(index, index - 1)
                                            true
                                        })
                                    }
                                    if (index < workingOrder.lastIndex) {
                                        add(CustomAccessibilityAction("Move down") {
                                            moveItem(index, index + 1)
                                            true
                                        })
                                    }
                                }
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .pointerInput(entry.stableId, workingOrder.size) {
                                    detectDragGestures(
                                        onDragStart = {
                                            draggedId = entry.stableId
                                            dragDeltaY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragDeltaY += dragAmount.y
                                            val currentIdx = workingOrder.indexOfFirst { it.stableId == entry.stableId }
                                            if (currentIdx != -1) {
                                                val steps = (dragDeltaY / rowHeightPx).toInt()
                                                if (steps != 0) {
                                                    val targetIdx = (currentIdx + steps).coerceIn(0, workingOrder.lastIndex)
                                                    if (targetIdx != currentIdx) {
                                                        moveItem(currentIdx, targetIdx)
                                                        dragDeltaY -= (targetIdx - currentIdx) * rowHeightPx
                                                    }
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            draggedId = null
                                            dragDeltaY = 0f
                                        },
                                        onDragCancel = {
                                            draggedId = null
                                            dragDeltaY = 0f
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.DragHandle,
                                contentDescription = "Drag to reorder ${entry.displayTitle}",
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Text(
                            text = entry.displayTitle,
                            color = if (isVisible) TextPrimary else TextSecondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 12.dp)
                        )

                        Switch(
                            checked = isVisible,
                            onCheckedChange = { checked ->
                                val next = if (checked) hiddenIds - entry.stableId else hiddenIds + entry.stableId
                                hiddenIds = next
                                persist(nextHidden = next)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Appearance.onAccent,
                                checkedTrackColor = Appearance.accent
                            )
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 64.dp, end = 16.dp),
                        color = palette.outline.copy(alpha = 0.28f)
                    )
                }
            }
        }
    }
}
