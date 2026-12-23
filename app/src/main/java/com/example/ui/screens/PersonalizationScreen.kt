package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.seasonal.SeasonalFeatureController
import com.example.ui.components.LiquidFilterChip
import com.example.ui.theme.*
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Clean, native-style Personalization settings page.
 * No oversized Live Preview card, no SELECTED badges, no redundant paragraphs.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsPersonalizationPage() {
    val palette = Appearance.palette
    val accent = Appearance.accent
    val style = Appearance.style
    val mode = Appearance.mode
    val selectedPaletteId = Appearance.selectedPaletteId
    val posterLayout = Appearance.posterLayout
    val animations = Appearance.animationsEnabled
    val haptics = Appearance.hapticsEnabled
    val hapticView = LocalView.current
    val context = LocalContext.current
    var showColorPicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Interface style with compact previews.
        PersonalizationSection(title = "Interface style") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InterfaceStyle.entries.forEach { option ->
                    val selected = style == option
                    val cardShape = RoundedCornerShape(if (option == InterfaceStyle.BOXY_LEGACY) 6.dp else 12.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(cardShape)
                            .background(palette.surface)
                            .border(
                                width = if (selected) 1.5.dp else 0.75.dp,
                                color = if (selected) Appearance.accentContent else palette.outline.copy(alpha = 0.65f),
                                shape = cardShape
                            )
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { Appearance.updateStyle(option) }
                            )
                            .padding(8.dp)
                            .testTag("personalization_style_${option.name.lowercase(Locale.US)}"),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        StylePreview(option = option)
                        Text(
                            option.label,
                            color = if (selected) palette.textPrimary else palette.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Appearance mode.
        PersonalizationSection(title = "Appearance") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppearanceMode.entries.forEach { option ->
                    LiquidFilterChip(
                        selected = mode == option,
                        onClick = { Appearance.updateMode(option) },
                        label = option.label,
                        modifier = Modifier.testTag("personalization_mode_${option.name.lowercase(Locale.US)}")
                    )
                }
            }
        }

        // Coordinated colour palettes.
        PersonalizationSection(title = "Colour palette") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surface)
            ) {
                Appearance.colorPalettes.forEachIndexed { index, preset ->
                    val selected = selectedPaletteId == preset.id
                    val bgSwatch = when {
                        Appearance.isAmoled -> Color(0xFF000000)
                        Appearance.resolvedDark -> preset.darkBackground
                        else -> preset.lightBackground
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { Appearance.updatePalette(preset.id) }
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("personalization_palette_${preset.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Coordinated swatch trio: primary, secondary, background.
                        Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                            listOf(bgSwatch, preset.secondary, preset.primary).forEach { swatch ->
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(1.dp, palette.surface, CircleShape)
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(preset.name, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(preset.subtitle, color = palette.textSecondary, fontSize = 12.sp)
                        }
                        if (selected) {
                            Icon(Icons.Filled.Check, contentDescription = "Active", tint = Appearance.accentContent, modifier = Modifier.size(18.dp))
                        }
                    }
                    if (index < Appearance.colorPalettes.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(start = 74.dp), color = palette.outline.copy(alpha = 0.4f))
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(start = 14.dp), color = palette.outline.copy(alpha = 0.4f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showColorPicker = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("personalization_custom_color_open"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(accent)
                            .border(1.dp, palette.outline, CircleShape)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Custom colour", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (selectedPaletteId == Appearance.CUSTOM_PALETTE_ID) Appearance.hexString(accent)
                            else "Generate harmonious palette",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Poster layout with compact visual previews.
        PersonalizationSection(title = "Poster layout") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PosterLayout.entries.forEach { option ->
                    val selected = posterLayout == option
                    val cardShape = RoundedCornerShape(12.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(cardShape)
                            .background(palette.surface)
                            .border(
                                width = if (selected) 1.5.dp else 0.75.dp,
                                color = if (selected) Appearance.accentContent else palette.outline.copy(alpha = 0.65f),
                                shape = cardShape
                            )
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { Appearance.updatePosterLayout(option) }
                            )
                            .padding(10.dp)
                            .testTag("personalization_poster_${option.name.lowercase(Locale.US)}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val cols = if (option == PosterLayout.COMPACT) 4 else 3
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            repeat(cols) {
                                Box(
                                    modifier = Modifier
                                        .width(if (option == PosterLayout.COMPACT) 16.dp else 22.dp)
                                        .height(if (option == PosterLayout.COMPACT) 24.dp else 32.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(palette.surfaceElevated)
                                )
                            }
                        }
                        Text(
                            option.label,
                            color = if (selected) palette.textPrimary else palette.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Interaction toggles (native list style).
        PersonalizationSection(title = "Behavior") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Animations", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Stop all optional motion, shimmer, glass springs, snowfall and Santa when off",
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = animations,
                        onCheckedChange = { Appearance.updateAnimationsEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Appearance.onAccent,
                            checkedTrackColor = accent
                        ),
                        modifier = Modifier.testTag("personalization_animations")
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(start = 14.dp), color = palette.outline.copy(alpha = 0.4f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Haptic feedback", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Subtle ticks on navigation changes",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = haptics,
                        onCheckedChange = { enabled ->
                            Appearance.updateHapticsEnabled(enabled)
                            if (enabled) CineHaptics.tick(hapticView)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Appearance.onAccent,
                            checkedTrackColor = accent
                        ),
                        modifier = Modifier.testTag("personalization_haptics")
                    )
                }
                if (SeasonalFeatureController.isSeasonWindow) {
                    HorizontalDivider(modifier = Modifier.padding(start = 14.dp), color = palette.outline.copy(alpha = 0.4f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Seasonal effects", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("Gentle snowfall and walking Santa", color = palette.textSecondary, fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = !SeasonalFeatureController.userDisabled,
                            onCheckedChange = { SeasonalFeatureController.setUserEnabled(context, it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Appearance.onAccent,
                                checkedTrackColor = accent
                            ),
                            modifier = Modifier.testTag("personalization_christmas_effects")
                        )
                    }
                }
            }
        }

        TextButton(
            onClick = { Appearance.resetDefaults() },
            modifier = Modifier.testTag("personalization_reset")
        ) {
            Text("Reset to defaults", color = Appearance.accentContent, fontWeight = FontWeight.Medium, fontSize = 13.sp)
        }

        Spacer(Modifier.height(16.dp))
    }

    if (showColorPicker) {
        CustomColorPickerDialog(
            initial = accent,
            initialTint = Appearance.tintStrength,
            onApply = { picked, tint ->
                Appearance.updateAccent(picked, tint = tint)
                showColorPicker = false
            },
            onDismiss = { showColorPicker = false }
        )
    }
}

@Composable
private fun StylePreview(option: InterfaceStyle) {
    val palette = Appearance.palette
    val dark = Appearance.resolvedDark
    val accent = Appearance.accent
    val screenShape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(screenShape)
            .background(palette.background)
            .border(0.75.dp, palette.outline.copy(alpha = 0.45f), screenShape)
            .padding(5.dp)
    ) {
        when (option) {
            InterfaceStyle.LIQUID_GLASS -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.65f)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (dark) 0.18f else 0.78f))
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(12.dp)
                            .clip(CircleShape)
                            .background(if (dark) Color(0xFF1F202B) else Color.White)
                            .padding(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(0.35f)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.45f))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(if (dark) Color(0xFF1F202B) else Color.White)
                    )
                }
            }
            InterfaceStyle.MINIMAL -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.surfaceElevated)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(12.dp)
                        .background(palette.surface)
                ) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.outline))
                    Box(Modifier.align(Alignment.TopStart).padding(start = 6.dp).width(12.dp).height(2.dp).background(accent))
                }
            }
            InterfaceStyle.BOXY_LEGACY -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .padding(top = 8.dp)
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.outline)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(13.dp)
                        .background(palette.surfaceElevated)
                ) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.outline))
                    Box(Modifier.align(Alignment.TopStart).padding(start = 6.dp).width(14.dp).height(3.dp).background(accent))
                }
            }
        }
    }
}

@Composable
private fun PersonalizationSection(title: String, content: @Composable () -> Unit) {
    val palette = Appearance.palette
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            title,
            color = palette.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        content()
    }
}

private fun colorToHsv(color: Color): FloatArray {
    val hsv = FloatArray(3)
    val argb = android.graphics.Color.rgb(
        (color.red * 255f).roundToInt().coerceIn(0, 255),
        (color.green * 255f).roundToInt().coerceIn(0, 255),
        (color.blue * 255f).roundToInt().coerceIn(0, 255)
    )
    android.graphics.Color.colorToHSV(argb, hsv)
    return hsv
}

private fun hsvToColor(hue: Float, saturation: Float, value: Float): Color = Color(
    android.graphics.Color.HSVToColor(
        floatArrayOf(hue.coerceIn(0f, 360f), saturation.coerceIn(0f, 1f), value.coerceIn(0f, 1f))
    )
)

/**
 * Custom base-colour picker (no RGB sliders) that auto-generates a coordinated
 * palette plus optional advanced editing (surface tint strength).
 */
@Composable
private fun CustomColorPickerDialog(
    initial: Color,
    initialTint: Float,
    onApply: (Color, Float) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = Appearance.palette
    val initialHsv = remember(initial) { colorToHsv(initial) }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember { mutableFloatStateOf(initialHsv[1]) }
    var value by remember { mutableFloatStateOf(initialHsv[2]) }
    var tintStrength by remember { mutableFloatStateOf(initialTint) }
    var advancedOpen by remember { mutableStateOf(false) }
    var hexInput by remember { mutableStateOf(Appearance.hexString(initial)) }
    var hexError by remember { mutableStateOf(false) }

    val previewColor = hsvToColor(hue, sat, value)
    val hueColor = hsvToColor(hue, 1f, 1f)
    val generated = remember(previewColor, tintStrength, Appearance.resolvedDark, Appearance.isAmoled) {
        Appearance.generatePaletteFromBase(
            base = previewColor,
            dark = Appearance.resolvedDark,
            amoled = Appearance.isAmoled,
            tintStrength = tintStrength
        )
    }

    fun syncHex() {
        hexInput = Appearance.hexString(hsvToColor(hue, sat, value))
        hexError = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .imePadding(),
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(0.75.dp, palette.outline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Custom palette", color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)

                // Coordinated preview swatches.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(generated.background, generated.surface, generated.secondary, previewColor).forEach { sw ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(sw)
                                .border(1.dp, palette.outline, CircleShape)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        Appearance.hexString(previewColor),
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Saturation / brightness spectrum.
                val spectrumShape = RoundedCornerShape(12.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(spectrumShape)
                        .border(0.75.dp, palette.outline, spectrumShape)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { pos ->
                                    sat = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    value = (1f - pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    sat = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    value = (1f - change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                },
                                onDragEnd = { syncHex() },
                                onDragCancel = { syncHex() }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { pos ->
                                sat = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                value = (1f - pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                syncHex()
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRect(brush = Brush.horizontalGradient(listOf(Color.White, hueColor)))
                        drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                        val cx = sat * size.width
                        val cy = (1f - value) * size.height
                        drawCircle(Color.Black.copy(alpha = 0.35f), 10.dp.toPx(), Offset(cx, cy), style = Stroke(1.dp.toPx()))
                        drawCircle(Color.White, 8.5.dp.toPx(), Offset(cx, cy), style = Stroke(2.dp.toPx()))
                    }
                }

                // Single hue slider.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
                            )
                        )
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { pos -> hue = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) * 359.9f },
                                onDrag = { change, _ ->
                                    change.consume()
                                    hue = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) * 359.9f
                                },
                                onDragEnd = { syncHex() },
                                onDragCancel = { syncHex() }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { pos ->
                                hue = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) * 359.9f
                                syncHex()
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = (hue / 360f).coerceIn(0f, 1f) * size.width
                        drawCircle(Color.Black.copy(alpha = 0.25f), 10.dp.toPx(), Offset(cx, size.height / 2f))
                        drawCircle(Color.White, 8.dp.toPx(), Offset(cx, size.height / 2f))
                    }
                }

                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { input ->
                        val limited = input.take(7)
                        hexInput = limited
                        val parsed = Appearance.parseHexColor(limited)
                        if (parsed != null) {
                            hexError = false
                            val hsv = colorToHsv(parsed)
                            hue = hsv[0]; sat = hsv[1]; value = hsv[2]
                        } else {
                            hexError = limited.isNotBlank()
                        }
                    },
                    label = { Text("HEX (optional)", color = palette.textSecondary) },
                    singleLine = true,
                    isError = hexError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("personalization_hex_input")
                )

                // Optional advanced editing.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { advancedOpen = !advancedOpen }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Advanced", color = palette.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Icon(if (advancedOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = palette.textSecondary)
                }
                AnimatedVisibility(visible = advancedOpen) {
                    Column {
                        Text("Surface tint intensity (${(tintStrength * 100).roundToInt()}%)", color = palette.textSecondary, fontSize = 12.sp)
                        Slider(
                            value = tintStrength,
                            onValueChange = { tintStrength = it },
                            colors = SliderDefaults.colors(thumbColor = previewColor, activeTrackColor = previewColor)
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            val def = colorToHsv(Appearance.defaultAccent)
                            hue = def[0]; sat = def[1]; value = def[2]
                            tintStrength = Appearance.DEFAULT_TINT_STRENGTH
                            hexInput = Appearance.hexString(Appearance.defaultAccent)
                            hexError = false
                        }
                    ) { Text("Reset", color = palette.textSecondary) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Cancel", color = palette.textSecondary) }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = { onApply(previewColor, tintStrength) },
                        colors = ButtonDefaults.buttonColors(containerColor = previewColor, contentColor = Appearance.onAccentColor(previewColor))
                    ) { Text("Apply") }
                }
            }
        }
    }
}
