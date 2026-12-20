package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CineVaultWordmark
import com.example.ui.components.LiquidFilterChip
import com.example.ui.components.liquidGlass
import com.example.ui.theme.Appearance
import com.example.ui.theme.AppearanceMode
import com.example.ui.theme.CineHaptics
import com.example.ui.theme.InterfaceStyle
import com.example.ui.theme.PosterLayout
import com.example.ui.theme.glass
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Personalization page hosted inside Settings. Interface style, appearance
 * mode and accent colour are independent controls. Every control writes to the
 * shared [Appearance] state and persists immediately, so the preview and the
 * whole app update without a restart.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsPersonalizationPage() {
    val palette = Appearance.palette
    val accent = Appearance.accent
    val style = Appearance.style
    val mode = Appearance.mode
    val posterLayout = Appearance.posterLayout
    val animations = Appearance.animationsEnabled
    val haptics = Appearance.hapticsEnabled
    val hapticView = LocalView.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Text(
            text = "Changes apply to the whole app immediately and are saved for the next launch.",
            color = palette.textSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )

        LivePreviewCard()

        // Interface style
        PersonalizationSection(title = "Interface style") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InterfaceStyle.entries.forEach { option ->
                    val selected = style == option
                    val shape = RoundedCornerShape(14.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (selected) Appearance.accentContainer else palette.surface)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) Appearance.accentContent else palette.outline,
                                shape = shape
                            )
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { Appearance.updateStyle(option) }
                            )
                            .padding(12.dp)
                            .testTag("personalization_style_${option.name.lowercase(Locale.US)}"),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            option.label,
                            color = if (selected) Appearance.accentContent else palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            option.description,
                            color = palette.textSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        }

        // Appearance mode
        PersonalizationSection(title = "Appearance") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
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

        // Accent colour presets
        PersonalizationSection(title = "Accent colour") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Appearance.presets.forEach { preset ->
                    val selected = Appearance.hexString(accent) == Appearance.hexString(preset.color)
                    val ringShape = CircleShape
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(48.dp)
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { Appearance.updateAccent(preset.color) }
                            )
                            .testTag("personalization_accent_${preset.name.lowercase(Locale.US)}")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(ringShape)
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) Appearance.accentContent else palette.outline,
                                    shape = ringShape
                                )
                                .padding(4.dp)
                                .clip(ringShape)
                                .background(preset.color),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = "Selected",
                                    tint = Appearance.onAccentColor(preset.color),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            preset.name,
                            color = if (selected) palette.textPrimary else palette.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Custom RGB picker + HEX input
        PersonalizationSection(title = "Custom colour") {
            CustomAccentPicker()
        }

        // Poster layout
        PersonalizationSection(title = "Poster layout") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PosterLayout.entries.forEach { option ->
                    LiquidFilterChip(
                        selected = posterLayout == option,
                        onClick = { Appearance.updatePosterLayout(option) },
                        label = option.label,
                        modifier = Modifier.testTag("personalization_poster_${option.name.lowercase(Locale.US)}")
                    )
                }
            }
        }

        // Haptic feedback
        PersonalizationSection(title = "Haptic feedback") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Bottom navigation haptics", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "Subtle ticks when switching tabs or dragging the indicator. Follows Android system haptics.",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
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
                        checkedTrackColor = accent,
                        uncheckedThumbColor = palette.textSecondary,
                        uncheckedTrackColor = palette.outline,
                        uncheckedBorderColor = palette.outline
                    ),
                    modifier = Modifier.testTag("personalization_haptics")
                )
            }
        }

        // Animations
        PersonalizationSection(title = "Animations") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Interface animations", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "Shimmer placeholders, loaders and auto-scrolling banners",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = animations,
                    onCheckedChange = { Appearance.updateAnimationsEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Appearance.onAccent,
                        checkedTrackColor = accent,
                        uncheckedThumbColor = palette.textSecondary,
                        uncheckedTrackColor = palette.outline,
                        uncheckedBorderColor = palette.outline
                    ),
                    modifier = Modifier.testTag("personalization_animations")
                )
            }
        }

        OutlinedButton(
            onClick = { Appearance.resetDefaults() },
            modifier = Modifier.testTag("personalization_reset"),
            shape = RoundedCornerShape(12.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, palette.outline),
            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                contentColor = Appearance.accentContent
            )
        ) {
            Text("Reset to default", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }

        Spacer(Modifier.height(72.dp))
    }
}

@Composable
private fun LivePreviewCard() {
    val palette = Appearance.palette
    val accent = Appearance.accent
    val onAccent = Appearance.onAccent
    val accentContent = Appearance.accentContent
    val minimal = Appearance.isMinimal
    val shape = RoundedCornerShape(18.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("personalization_preview")
            .then(
                if (minimal) {
                    Modifier.clip(shape).background(palette.surface).border(1.dp, palette.outline, shape)
                } else {
                    Modifier.glass(18.dp)
                }
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Live preview",
            color = palette.textSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            CineVaultWordmark(fontSize = 20.sp)
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Appearance.accentContainer)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text("SELECTED", color = accentContent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Mini content surface
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (minimal) {
                        Modifier.clip(RoundedCornerShape(14.dp)).background(palette.surfaceElevated).border(1.dp, palette.outline, RoundedCornerShape(14.dp))
                    } else {
                        Modifier.liquidGlass(radius = 14.dp, alpha = 0.44f)
                    }
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Continue watching", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(palette.outline)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(accent)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = onAccent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play", color = onAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Appearance.accentContainer)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text("Category", color = accentContent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(18.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .padding(2.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(onAccent)
                    )
                }
            }
        }

        // Mini floating pills navigation with a subtle accent selection
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Home", "Search", "Library").forEachIndexed { index, label ->
                val selected = index == 0
                val pillShape = RoundedCornerShape(12.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (selected) {
                                Modifier
                                    .shadow(3.dp, pillShape, clip = false)
                                    .clip(pillShape)
                                    .background(Appearance.accentContainer)
                                    .border(1.dp, Appearance.accentContent.copy(alpha = 0.45f), pillShape)
                            } else {
                                Modifier
                            }
                        )
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        color = if (selected) palette.textPrimary else palette.textSecondary,
                        fontSize = 9.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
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
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp
        )
        content()
    }
}

@Composable
private fun CustomAccentPicker() {
    val palette = Appearance.palette
    val accent = Appearance.accent
    var hexInput by remember { mutableStateOf(Appearance.hexString(accent)) }
    var hexError by remember { mutableStateOf(false) }

    LaunchedEffect(accent) {
        val formatted = Appearance.hexString(accent)
        if (hexInput.trim().uppercase(Locale.US) != formatted) {
            hexInput = formatted
        }
        hexError = false
    }

    fun apply(rf: Float, gf: Float, bf: Float) {
        Appearance.updateAccent(Color(rf.coerceIn(0f, 1f), gf.coerceIn(0f, 1f), bf.coerceIn(0f, 1f)))
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent)
                    .border(1.dp, palette.outline, RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Selected colour", color = palette.textSecondary, fontSize = 11.sp)
                Text(
                    Appearance.hexString(accent),
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.height(2.dp))
        RgbSliderRow(label = "R", value = accent.red) { apply(it, accent.green, accent.blue) }
        RgbSliderRow(label = "G", value = accent.green) { apply(accent.red, it, accent.blue) }
        RgbSliderRow(label = "B", value = accent.blue) { apply(accent.red, accent.green, it) }

        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = hexInput,
            onValueChange = { input ->
                hexInput = input
                val parsed = Appearance.parseHexColor(input)
                if (parsed != null) {
                    hexError = false
                    Appearance.updateAccent(parsed)
                } else {
                    hexError = input.isNotBlank()
                }
            },
            label = { Text("HEX colour", color = palette.textSecondary) },
            placeholder = { Text("#RRGGBB", color = palette.textSecondary.copy(alpha = 0.6f)) },
            singleLine = true,
            isError = hexError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = palette.textPrimary,
                unfocusedTextColor = palette.textPrimary,
                focusedBorderColor = Appearance.accentContent,
                unfocusedBorderColor = palette.outline,
                errorBorderColor = Color(0xFFEF4444),
                cursorColor = Appearance.accentContent,
                focusedLabelColor = Appearance.accentContent,
                unfocusedLabelColor = palette.textSecondary,
                errorLabelColor = Color(0xFFEF4444),
                focusedContainerColor = palette.surface,
                unfocusedContainerColor = palette.surface
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("personalization_hex_input")
        )
        Text(
            text = if (hexError) "Use #RRGGBB, for example #DC2626" else "Enter a 6-digit HEX colour or use the RGB sliders.",
            color = if (hexError) Color(0xFFEF4444) else palette.textSecondary,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun RgbSliderRow(label: String, value: Float, onChange: (Float) -> Unit) {
    val palette = Appearance.palette
    val accentContent = Appearance.accentContent
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = palette.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(18.dp)
        )
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onChange,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = accentContent,
                activeTrackColor = accentContent,
                inactiveTrackColor = palette.outline,
                disabledThumbColor = accentContent,
                disabledActiveTrackColor = accentContent,
                disabledInactiveTrackColor = palette.outline
            ),
            modifier = Modifier
                .weight(1f)
                .testTag("personalization_slider_${label.lowercase(Locale.US)}")
        )
        Text(
            (value * 255f).roundToInt().coerceIn(0, 255).toString(),
            color = palette.textPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            modifier = Modifier.width(32.dp)
        )
    }
}
