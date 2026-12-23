package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.notifications.CineVaultNotifications
import com.example.ui.theme.*

/**
 * Settings -> Notifications.
 * Four independent switches matching required defaults:
 * - CineVault announcements: ON
 * - MovieBox releases: OFF
 * - Downloads: ON
 * - Playback: ON
 */
@Composable
fun NotificationsSettingsScreen(onBack: () -> Unit) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = Appearance.palette
    val notifPrefs = remember(context) { context.getSharedPreferences("cinevault_notifications_ui", Context.MODE_PRIVATE) }
    var hasPermission by remember { mutableStateOf(CineVaultNotifications.hasPostPermission(context)) }
    var alreadyPrompted by remember { mutableStateOf(notifPrefs.getBoolean("post_notif_prompted", false)) }
    val firebaseReady = remember(context) { CineVaultNotifications.isFirebaseConfigured(context) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = CineVaultNotifications.hasPostPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted && CineVaultNotifications.hasPostPermission(context)
        alreadyPrompted = true
        notifPrefs.edit().putBoolean("post_notif_prompted", true).apply()
    }

    fun requestPermissionIfEligible() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPermission && !alreadyPrompted) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!hasPermission) {
            CineVaultNotifications.openAppNotificationSettings(context)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .cineVaultScreenBackground()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
            }
            Spacer(Modifier.width(4.dp))
            Text("Notifications", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
        }

        if (!hasPermission) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Notifications are turned off",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (alreadyPrompted) {
                            "Enable them in Android system settings to receive alerts."
                        } else {
                            "Allow notifications for download progress and updates."
                        },
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { requestPermissionIfEligible() }) {
                    Text(
                        text = if (alreadyPrompted) "Open Settings" else "Allow",
                        color = AccentContent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surface)
        ) {
            NotificationToggleRow(
                title = "CineVault announcements",
                subtitle = if (firebaseReady) {
                    "Updates, maintenance notices and seasonal messages"
                } else {
                    "Remote announcements are currently unavailable in this build"
                },
                checked = CineVaultNotifications.announcementsEnabled,
                onCheckedChange = { enabled ->
                    if (enabled) requestPermissionIfEligible()
                    CineVaultNotifications.updateAnnouncementsEnabled(context, enabled)
                }
            )
            HorizontalDivider(modifier = Modifier.padding(start = 16.dp), color = palette.outline.copy(alpha = 0.4f))
            NotificationToggleRow(
                title = "MovieBox releases",
                subtitle = "Optional release alerts after opt-in",
                checked = CineVaultNotifications.movieBoxEnabled,
                onCheckedChange = { enabled ->
                    if (enabled) requestPermissionIfEligible()
                    CineVaultNotifications.updateMovieBoxEnabled(context, enabled)
                }
            )
            HorizontalDivider(modifier = Modifier.padding(start = 16.dp), color = palette.outline.copy(alpha = 0.4f))
            NotificationToggleRow(
                title = "Downloads",
                subtitle = "Progress, completion and failure updates (disabling never stops downloads)",
                checked = CineVaultNotifications.downloadsEnabled,
                onCheckedChange = { CineVaultNotifications.updateDownloadsEnabled(it) }
            )
            HorizontalDivider(modifier = Modifier.padding(start = 16.dp), color = palette.outline.copy(alpha = 0.4f))
            NotificationToggleRow(
                title = "Playback",
                subtitle = "Optional playback alerts (active background media controls remain available while playing)",
                checked = CineVaultNotifications.playbackEnabled,
                onCheckedChange = { CineVaultNotifications.updatePlaybackEnabled(it) }
            )
        }

        Spacer(Modifier.height(12.dp))
        TextButton(
            onClick = { CineVaultNotifications.openAppNotificationSettings(context) },
            modifier = Modifier.align(Alignment.Start)
        ) {
            Text("Manage in Android Settings", color = AccentContent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun NotificationToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Appearance.onAccent,
                checkedTrackColor = Appearance.accent
            )
        )
    }
}
