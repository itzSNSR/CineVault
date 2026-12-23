package com.example.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.Appearance
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Shared confirmation dialog shown before deleting any downloaded movie,
 * music track, or podcast episode that is currently playing.
 * Playback is only stopped after the user explicitly chooses "Stop & Delete".
 */
@Composable
fun ActivePlaybackDeleteDialog(
    fileLabel: String? = null,
    onCancel: () -> Unit,
    onStopAndDelete: () -> Unit
) {
    val palette = Appearance.palette
    val message = if (!fileLabel.isNullOrBlank()) {
        "\"$fileLabel\" is currently playing. Stop playback and delete the downloaded file?"
    } else {
        "This file is currently playing. Stop playback and delete the downloaded file?"
    }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = palette.surface,
        shape = RoundedCornerShape(if (Appearance.isLegacy) 10.dp else 18.dp),
        title = {
            Text(
                text = "Currently playing",
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Text(
                text = message,
                color = TextSecondary,
                fontSize = 13.5.sp,
                lineHeight = 19.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onStopAndDelete) {
                Text(
                    text = "Stop & Delete",
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}
