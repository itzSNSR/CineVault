package com.example.seasonal

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.example.ui.components.CineVaultWordmark

/**
 * Seasonal brand wordmark hook.
 *
 * Uses the standard CineVault wordmark.
 */
@Composable
fun SeasonalBrandLogo(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 26.sp
) {
    CineVaultWordmark(modifier = modifier, fontSize = fontSize)
}
