package com.example.ui.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.example.data.model.EnhancementMode
import com.example.music.EqPreset
import com.example.music.EqPresets
import com.example.music.MusicAudioEffects
import com.example.music.MusicPreferences
import com.example.ui.theme.*
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Six-band Equalizer + Miniature Curve Preset Cards + Bass + 5.1 Surround + Enhancement
 *.
 */
@Composable
fun MusicEqAndSoundScreen(onBack: () -> Unit) {
    BackHandler { onBack() }
    val palette = Appearance.palette
    val eqSupported by MusicAudioEffects.eqSupported.collectAsState()

    var showSaveDialog by remember { mutableStateOf(false) }
    var savePresetName by remember { mutableStateOf("") }
    var pendingDeletePreset by remember { mutableStateOf<String?>(null) }

    val eqEnabled = MusicPreferences.eqEnabled
    val gains = MusicPreferences.eqGainsDb
    val activePresetName = MusicPreferences.eqPresetName
    val customPresets = MusicPreferences.eqCustomPresets

    Box(
        modifier = Modifier
            .fillMaxSize()
            .cineVaultScreenBackground()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
                Text("Equalizer & effects", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = {
                        MusicPreferences.resetEqToFlat()
                        MusicAudioEffects.applyCurrent()
                    }
                ) {
                    Text("Reset", color = AccentContent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }

            // Pinned EQ switch + fixed-height main 6-band graph above scrollable presets.
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Six-band EQ", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        if (!eqSupported) "EQ unavailable on this audio path" else "$activePresetName · ±6 dB",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = eqEnabled,
                    enabled = eqSupported,
                    onCheckedChange = {
                        MusicPreferences.updateEqEnabled(it)
                        MusicAudioEffects.applyCurrent()
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = Appearance.onAccent, checkedTrackColor = BrandMusicGreen)
                )
            }

            EqMainGraph(
                gains = gains,
                enabled = eqEnabled && eqSupported,
                onChangeBand = { bandIdx, newDb ->
                    // Atomically update only the touched band against the latest stored profile.
                    // Never capture a stale 6-element list in the gesture coroutine (Issue 30).
                    MusicPreferences.updateEqBand(bandIdx, newDb, persistNow = false)
                    MusicAudioEffects.applyCurrent()
                },
                onGestureFinished = {
                    MusicPreferences.flushEqProfile()
                    MusicAudioEffects.applyCurrent()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .alpha(if (eqEnabled && eqSupported) 1f else 0.45f)
            )

            // Frequency labels row directly under main graph, aligned with dp handle padding.
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                EqPresets.bandLabels.forEachIndexed { idx, label ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, color = TextSecondary, fontSize = 11.sp)
                        val db = gains.getOrElse(idx) { 0f }
                        val text = formatEqDbLabel(db)
                        Text(text, color = if (eqEnabled) TextPrimary else TextSecondary, fontSize = 10.sp)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = palette.outline.copy(alpha = 0.35f))

            // Scrollable preset curves + independent Bass / Surround / Enhancement controls.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 28.dp)
            ) {
                PresetRowSection(
                    title = "Popular",
                    presets = EqPresets.popular,
                    activeName = activePresetName,
                    enabled = eqEnabled && eqSupported,
                    onSelect = { preset ->
                        MusicPreferences.updateEqGains(preset.gainsDb, preset.name)
                        MusicAudioEffects.applyCurrent()
                    }
                )

                PresetRowSection(
                    title = "Legacy",
                    presets = EqPresets.legacy,
                    activeName = activePresetName,
                    enabled = eqEnabled && eqSupported,
                    onSelect = { preset ->
                        MusicPreferences.updateEqGains(preset.gainsDb, preset.name)
                        MusicAudioEffects.applyCurrent()
                    }
                )

                // My presets row with Save as + custom curves regenerated from saved gains.
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("My presets", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { savePresetName = ""; showSaveDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = null, tint = BrandMusicGreen, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save as", color = BrandMusicGreen, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }

                if (customPresets.isEmpty()) {
                    Text(
                        "Adjust the six dots above and tap Save as to keep your own curve.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(customPresets.entries.toList(), key = { it.key }) { (name, values) ->
                            Box {
                                EqPresetPreviewCard(
                                    preset = EqPreset(name, values),
                                    selected = activePresetName == name,
                                    enabled = eqEnabled && eqSupported,
                                    onClick = {
                                        MusicPreferences.updateEqGains(values, name)
                                        MusicAudioEffects.applyCurrent()
                                    }
                                )
                                IconButton(
                                    onClick = { pendingDeletePreset = name },
                                    modifier = Modifier.align(Alignment.TopEnd).size(26.dp)
                                ) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete $name", tint = TextSecondary, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))
                HorizontalDivider(color = palette.outline.copy(alpha = 0.35f))

                // Same continuous controls and preference state as the player and Music settings.
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(if (Appearance.isLegacy) 6.dp else 14.dp))
                    .background(palette.surface).padding(horizontal = 6.dp, vertical = 6.dp)) {
                    SharedAudioAdjustmentRow()
                }

                // Enhancement section (Off / Automatically / Always)
                Spacer(Modifier.height(18.dp))
                Text("Music enhancement", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp, bottom = 6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surface)
                ) {
                    EnhancementMode.entries.forEachIndexed { idx, mode ->
                        val sel = MusicPreferences.enhancementMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    MusicPreferences.updateEnhancementMode(mode)
                                    MusicAudioEffects.applyCurrent()
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mode.label, color = if (sel) BrandMusicGreen else TextPrimary, fontSize = 14.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                                Text(mode.description, color = TextSecondary, fontSize = 11.sp)
                            }
                            if (sel) Icon(Icons.Filled.Check, contentDescription = "Selected", tint = BrandMusicGreen, modifier = Modifier.size(18.dp))
                        }
                        if (idx < EnhancementMode.entries.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(start = 16.dp), color = palette.outline.copy(alpha = 0.3f))
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            containerColor = palette.surface,
            title = { Text("Save EQ preset", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = savePresetName,
                    onValueChange = { savePresetName = it },
                    placeholder = { Text("Preset name", color = TextSecondary) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (savePresetName.isNotBlank()) {
                        MusicPreferences.saveCustomEqPreset(savePresetName, gains)
                        showSaveDialog = false
                    }
                }) { Text("Save", color = BrandMusicGreen) }
            },
            dismissButton = { TextButton(onClick = { showSaveDialog = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }

    pendingDeletePreset?.let { name ->
        AlertDialog(
            onDismissRequest = { pendingDeletePreset = null },
            containerColor = palette.surface,
            title = { Text("Delete \"$name\"?", color = TextPrimary) },
            text = { Text("Removes this saved custom EQ preset.", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    MusicPreferences.deleteCustomEqPreset(name)
                    pendingDeletePreset = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDeletePreset = null }) { Text("Cancel", color = TextSecondary) } }
        )
    }
}

@Composable
private fun PresetRowSection(
    title: String,
    presets: List<EqPreset>,
    activeName: String,
    enabled: Boolean,
    onSelect: (EqPreset) -> Unit
) {
    Text(title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp))
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(presets, key = { it.name }) { preset ->
            EqPresetPreviewCard(
                preset = preset,
                selected = activeName.equals(preset.name, ignoreCase = true),
                enabled = enabled,
                onClick = { onSelect(preset) }
            )
        }
    }
}

/** Miniature curve card driven by the EXACT same 6 gain values & interpolation as the main graph. */
@Composable
private fun EqPresetPreviewCard(
    preset: EqPreset,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val palette = Appearance.palette
    val strokeColor = if (selected) BrandMusicGreen else TextSecondary.copy(alpha = 0.65f)
    Column(
        modifier = Modifier
            .width(104.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) BrandMusicGreen.copy(alpha = 0.14f) else palette.surface)
            .border(1.dp, if (selected) BrandMusicGreen else palette.outline.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(38.dp)) {
            val midY = size.height / 2f
            // Common zero line across every card so Flat is horizontal and curves compare directly.
            drawLine(
                color = palette.outline.copy(alpha = 0.55f),
                start = Offset(0f, midY),
                end = Offset(size.width, midY),
                strokeWidth = 1.dp.toPx()
            )
            val path = buildSmoothEqPath(
                gains = preset.gainsDb,
                usableW = size.width,
                usableH = (size.height - 8.dp.toPx()).coerceAtLeast(1f),
                padX = 0f,
                padY = 4.dp.toPx()
            )
            drawPath(path = path, color = strokeColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        }
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (selected) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = BrandMusicGreen, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
            }
            Text(
                preset.name,
                color = if (selected) BrandMusicGreen else TextPrimary,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatEqDbLabel(db: Float): String {
    val snapped = (db * 2f).roundToInt() / 2f
    val prefix = if (snapped > 0f) "+" else ""
    return if (snapped % 1f == 0f) "$prefix${snapped.toInt()}" else "$prefix${"%.1f".format(snapped)}"
}

@Composable
private fun EqMainGraph(
    gains: List<Float>,
    enabled: Boolean,
    onChangeBand: (Int, Float) -> Unit,
    onGestureFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = Appearance.palette
    val accent = BrandMusicGreen
    val density = LocalDensity.current
    val padXPx = with(density) { 14.dp.toPx() }
    val padYPx = with(density) { 16.dp.toPx() }
    val touchSlopPx = with(density) { 6.dp.toPx() }

    // Always read the latest callbacks/gains inside long-lived pointerInput coroutines
    // so touching band 4 never replays a stale flat copy captured during an earlier drag.
    val latestOnChange by rememberUpdatedState(onChangeBand)
    val latestOnFinish by rememberUpdatedState(onGestureFinished)
    val latestGains by rememberUpdatedState(gains)
    var activeBand by remember { mutableIntStateOf(-1) }

    Canvas(
        modifier = modifier
            .pointerInput(enabled, padXPx, padYPx) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val usableW = (size.width.toFloat() - padXPx * 2f).coerceAtLeast(1f)
                    val usableH = (size.height.toFloat() - padYPx * 2f).coerceAtLeast(1f)
                    val chosen = (0..5).minByOrNull { i ->
                        val bx = padXPx + i * (usableW / 5f)
                        abs(down.position.x - bx)
                    } ?: return@awaitEachGesture
                    val initialGain = latestGains.getOrElse(chosen) { 0f }.coerceIn(-6f, 6f)
                    val downY = down.position.y
                    var dragged = false
                    activeBand = chosen
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val totalDy = change.position.y - downY
                            if (!dragged && abs(totalDy) >= touchSlopPx) {
                                dragged = true
                            }
                            if (dragged) {
                                change.consume()
                                // Vertical drag relative to initial gain: touching without moving never alters gain.
                                val deltaDb = -(totalDy / usableH) * 12f
                                val rawDb = (initialGain + deltaDb).coerceIn(-6f, 6f)
                                val snappedDb = (rawDb * 2f).roundToInt() / 2f
                                latestOnChange(chosen, snappedDb)
                            } else if (abs(change.positionChange().y) > 0f) {
                                // Claim vertical touch gently so the parent scroll view does not steal the drag.
                                change.consume()
                            }
                        }
                    } finally {
                        if (dragged) latestOnFinish()
                        activeBand = -1
                    }
                }
            }
    ) {
        val usableW = (size.width - padXPx * 2f).coerceAtLeast(1f)
        val usableH = (size.height - padYPx * 2f).coerceAtLeast(1f)
        val midY = padYPx + usableH / 2f

        // Vertical guide lines + zero line
        for (i in 0..5) {
            val x = padXPx + i * (usableW / 5f)
            drawLine(palette.outline.copy(alpha = 0.25f), Offset(x, padYPx), Offset(x, size.height - padYPx), 1.dp.toPx())
        }
        drawLine(palette.outline.copy(alpha = 0.65f), Offset(padXPx, midY), Offset(size.width - padXPx, midY), 1.dp.toPx())

        val linePath = buildSmoothEqPath(gains, usableW, usableH, padX = padXPx, padY = padYPx)
        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(padXPx + usableW, size.height - padYPx)
            lineTo(padXPx, size.height - padYPx)
            close()
        }
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(accent.copy(alpha = 0.34f), Color.Transparent),
                startY = padYPx,
                endY = size.height - padYPx
            )
        )
        drawPath(path = linePath, color = accent, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))

        // 6 hollow vertical drag handles locked horizontally
        for (i in 0..5) {
            val g = gains.getOrElse(i) { 0f }.coerceIn(-6f, 6f)
            val x = padXPx + i * (usableW / 5f)
            val y = padYPx + usableH * (1f - (g + 6f) / 12f)
            val radius = if (activeBand == i) 8.5.dp.toPx() else 7.dp.toPx()
            drawCircle(color = palette.background, radius = radius, center = Offset(x, y))
            drawCircle(color = accent, radius = radius, center = Offset(x, y), style = Stroke(width = 2.4.dp.toPx()))
        }
    }
}

private fun buildSmoothEqPath(
    gains: List<Float>,
    usableW: Float,
    usableH: Float,
    padX: Float = 0f,
    padY: Float = 0f
): Path {
    val pts = List(6) { i ->
        val g = gains.getOrElse(i) { 0f }.coerceIn(-6f, 6f)
        val x = padX + i * (usableW / 5f)
        val y = padY + usableH * (1f - (g + 6f) / 12f)
        Offset(x, y)
    }
    return Path().apply {
        moveTo(pts[0].x, pts[0].y)
        for (i in 1 until pts.size) {
            val a = pts[i - 1]
            val b = pts[i]
            val half = (a.x + b.x) / 2f
            cubicTo(half, a.y, half, b.y, b.x, b.y)
        }
    }
}
