package com.example.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives Firebase Cloud Messaging announcements sent from the Firebase Console
 * or an authorized backend sender. Never stores administrative credentials.
 */
class CineVaultMessagingService : FirebaseMessagingService() {

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title ?: message.data["title"] ?: return
        val body = message.notification?.body ?: message.data["body"] ?: return
        if (title.isBlank() || body.isBlank()) return
        CineVaultNotifications.showAnnouncement(applicationContext, title, body)
    }

    override fun onNewToken(token: String) {
        // Topic subscription stays controlled by the user's Announcements toggle.
        super.onNewToken(token)
    }
}
