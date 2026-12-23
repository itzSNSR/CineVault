package com.example.music

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.MainActivity
import com.example.R
import com.example.data.local.MovieDatabase
import com.example.data.local.MusicLikedTrackEntity
import com.example.notifications.CineVaultNotifications
import com.example.ui.music.MusicArtworkUrls
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.io.File

/**
 * Authoritative Android Media3 MediaSessionService for CineMusic and Radio.
 * Configures [DefaultMediaNotificationProvider] with the monochrome CineVault
 * icon on the playback channel so lock-screen, shade, and Bluetooth controls
 * work reliably on Android 14–16.
 *
 * Adds a Like/Unlike heart action to the Music notification (hidden for live Radio).
 */
@OptIn(UnstableApi::class)
class MusicPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val likeCommand = SessionCommand(ACTION_LIKE, Bundle.EMPTY)

    /**
     * Like/Unlike heart for the Music notification. [CommandButton.SLOT_OVERFLOW] keeps the
     * button visible: Android 13+ media controls show up to two overflow-slot buttons in
     * slots 4 and 5, next to Previous / Play-Pause / Next (it is not a hidden menu). Media3
     * 1.5.1 forwards this custom command to System UI as a custom action. Live Radio sends
     * empty preferences, so no heart is shown for radio.
     */
    private fun likeButton(liked: Boolean): CommandButton =
        CommandButton.Builder(
            if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED
        )
            .setDisplayName(if (liked) "Unlike" else "Like")
            .setSessionCommand(likeCommand)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()

    private val sessionCallback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val available = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                .buildUpon()
                .add(likeCommand)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(available)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.commandCode == SessionCommand.COMMAND_CODE_CUSTOM &&
                customCommand.customAction == ACTION_LIKE
            ) {
                toggleLikeFromNotification()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
        }
    }

    override fun onCreate() {
        super.onCreate()
        CineVaultNotifications.ensureChannels(applicationContext)

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CineVaultNotifications.CHANNEL_PLAYBACK)
            .setChannelName(R.string.playback_channel_name)
            .build()
        notificationProvider.setSmallIcon(R.drawable.ic_cv_monochrome)
        setMediaNotificationProvider(notificationProvider)

        val sessionPlayer = MusicPlayerController.getOrCreateSessionPlayer(applicationContext)

        val forwardingPlayer = object : ForwardingPlayer(sessionPlayer) {
            override fun getAvailableCommands(): Player.Commands {
                val base = super.getAvailableCommands().buildUpon()
                val isRadio = MusicPlayerController.currentTrack.value?.isRadioStream == true
                if (isRadio) {
                    // Live Radio: no seek, but previous/next station controls stay available.
                    base.remove(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                    base.remove(COMMAND_SEEK_FORWARD)
                    base.remove(COMMAND_SEEK_BACK)
                    base.add(COMMAND_STOP)
                    base.add(COMMAND_SEEK_TO_NEXT)
                    base.add(COMMAND_SEEK_TO_PREVIOUS)
                    base.add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    base.add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                } else {
                    base.add(COMMAND_SEEK_TO_NEXT)
                    base.add(COMMAND_SEEK_TO_PREVIOUS)
                    base.add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    base.add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    base.add(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                }
                return base.build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                val isRadio = MusicPlayerController.currentTrack.value?.isRadioStream == true
                return when (command) {
                    COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                    COMMAND_SEEK_FORWARD,
                    COMMAND_SEEK_BACK -> !isRadio && super.isCommandAvailable(command)
                    COMMAND_SEEK_TO_NEXT,
                    COMMAND_SEEK_TO_PREVIOUS,
                    COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ->
                        if (isRadio) MusicPlayerController.radioContext.value.size > 1
                        else super.isCommandAvailable(command)
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun hasNextMediaItem(): Boolean =
                if (MusicPlayerController.currentTrack.value?.isRadioStream == true)
                    MusicPlayerController.radioContext.value.size > 1
                else true

            override fun hasPreviousMediaItem(): Boolean =
                if (MusicPlayerController.currentTrack.value?.isRadioStream == true)
                    MusicPlayerController.radioContext.value.size > 1
                else true

            private fun isRadioNow(): Boolean =
                MusicPlayerController.currentTrack.value?.isRadioStream == true

            override fun seekToNext() {
                if (isRadioNow()) MusicPlayerController.skipNextStation(applicationContext)
                else MusicPlayerController.skipNext(applicationContext)
            }

            override fun seekToNextMediaItem() {
                if (isRadioNow()) MusicPlayerController.skipNextStation(applicationContext)
                else MusicPlayerController.skipNext(applicationContext)
            }

            override fun seekToPrevious() {
                if (isRadioNow()) MusicPlayerController.skipPreviousStation(applicationContext)
                else MusicPlayerController.skipPrevious(applicationContext)
            }

            override fun seekToPreviousMediaItem() {
                if (isRadioNow()) MusicPlayerController.skipPreviousStation(applicationContext)
                else MusicPlayerController.skipPrevious(applicationContext)
            }

            override fun stop() {
                // Media3 routes the notification delete intent (dismiss / swipe-away) and
                // COMMAND_STOP here. While a track is active, pause instead of tearing the
                // session down, so playback and the media controls do not vanish. A full stop
                // is still used when nothing is playing.
                if (playWhenReady || isPlaying) {
                    pause()
                } else {
                    MusicPlayerController.stop(applicationContext)
                    stopSelf()
                }
            }
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            901,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("open_music_player", true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val session = MediaSession.Builder(this, forwardingPlayer)
            // Reuse the same completed or pending decode for the platform session and
            // notification. Rebuilding controls must not start another blank-icon cycle.
            .setBitmapLoader(CacheBitmapLoader(MusicBitmapLoader(applicationContext, serviceScope)))
            .setCallback(sessionCallback)
            .setSessionActivity(openAppIntent)
            .build()
        mediaSession = session
        // Explicitly register the session with MediaSessionService so MediaNotificationManager
        // immediately tracks playback and promotes to foreground even before external binds.
        addSession(session)

        // Keep the notification Like heart in sync with the current track and liked state.
        val dao = MovieDatabase.getDatabase(applicationContext).musicDao()
        serviceScope.launch {
            combine(
                MusicPlayerController.currentTrack,
                dao.observeLikedTracks()
            ) { track, liked -> track to liked }
                .collect { (track, liked) ->
                    val session = mediaSession ?: return@collect
                    if (track == null || track.isRadioStream || track.isPodcast) {
                        session.setMediaButtonPreferences(emptyList())
                    } else {
                        val isLiked = liked.any { it.trackKey == track.stableKey }
                        session.setMediaButtonPreferences(listOf(likeButton(isLiked)))
                    }
                }
        }
    }

    private fun toggleLikeFromNotification() {
        val track = MusicPlayerController.currentTrack.value ?: return
        if (track.isRadioStream || track.isPodcast) return
        serviceScope.launch(Dispatchers.IO) {
            runCatching {
                val dao = MovieDatabase.getDatabase(applicationContext).musicDao()
                if (dao.countLikedTrack(track.stableKey) > 0) {
                    dao.unlikeTrack(track.stableKey)
                } else {
                    dao.likeTrack(
                        MusicLikedTrackEntity(
                            trackKey = track.stableKey,
                            source = track.source.id,
                            rawId = track.id,
                            title = track.title,
                            artist = track.artist,
                            album = track.album,
                            albumId = track.albumId,
                            artistId = track.artistId,
                            artworkUrl = track.artworkUrl,
                            durationSec = track.durationSec
                        )
                    )
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        val playing = player != null && player.playWhenReady
        val hasTrack = MusicPlayerController.currentTrack.value != null
        if (!playing && !hasTrack) {
            stopSelf()
            return
        }
        if (playing && hasTrack) {
            // Keep foreground playback alive through track transitions and app swipes.
            return
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        MusicArtworkCache.clearPreparedBitmap()
        MusicPlayerController.onServiceDestroyed()
        super.onDestroy()
    }

    companion object {
        const val ACTION_LIKE = "com.example.cinevault.music.LIKE"
    }

    /**
     * Routes Media3 notification and lock-screen artwork requests through
     * [MusicArtworkCache] and [MusicCacheManager.musicImageLoader] (User-Agent,
     * DoH fallback, HTTP scheme fallback, and SVG/ICO decoding) instead of
     * Media3's raw HttpURLConnection loader.
     */
    private class MusicBitmapLoader(
        private val appContext: Context,
        private val scope: CoroutineScope
    ) : BitmapLoader {
        override fun supportsMimeType(mimeType: String): Boolean =
            mimeType.lowercase().startsWith("image/")

        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
            MusicArtworkCache.preparedBitmap(data)?.let { return Futures.immediateFuture(it) }
            val future = SettableFuture.create<Bitmap>()
            scope.launch(Dispatchers.IO) {
                val bmp = decodeScaledBytes(data)
                if (bmp != null) future.set(bmp)
                else future.setException(IllegalArgumentException("Unable to decode notification bitmap"))
            }
            return future
        }

        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
            val future = SettableFuture.create<Bitmap>()
            scope.launch(Dispatchers.IO) {
                val raw = uri.toString()
                val bmp: Bitmap? = runCatching {
                    if (raw.startsWith("http://") || raw.startsWith("https://")) {
                        val isRadioHint = uri.getQueryParameter("cv_radio") == "1" ||
                            raw.contains("radio", ignoreCase = true) ||
                            raw.contains("favicon", ignoreCase = true)
                        val payload = MusicArtworkCache.ensureCached(
                            appContext,
                            raw,
                            isRadio = isRadioHint
                        )
                        payload?.bytes?.let { bytes ->
                            MusicArtworkCache.preparedBitmap(bytes) ?: decodeScaledBytes(bytes)
                        }?.let { return@runCatching it }
                        val cachedFile = payload?.fileUri?.let { runCatching { Uri.parse(it).path }.getOrNull() }
                            ?.let { File(it) }
                        if (cachedFile != null && cachedFile.isFile) {
                            decodeScaledFile(cachedFile)?.let { return@runCatching it }
                        }
                    } else if (raw.startsWith("file://") || raw.startsWith("/")) {
                        val file = uri.path?.let { File(it) }
                        if (file != null && file.isFile) {
                            decodeScaledFile(file)?.let { return@runCatching it }
                        }
                    } else if (raw.startsWith("content://")) {
                        val bytes = runCatching {
                            appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        }.getOrNull()
                        if (bytes != null) decodeScaledBytes(bytes)?.let { return@runCatching it }
                    }
                    // Fallback (SVG / ICO logos, unusual URIs): decode through the music Coil loader.
                    val dataModel: Any = if (raw.startsWith("file://")) {
                        uri.path?.let { File(it) } ?: uri
                    } else uri
                    val req = ImageRequest.Builder(appContext)
                        .data(dataModel)
                        .size(MusicArtworkUrls.NOTIFICATION_ART_PX)
                        .allowHardware(false)
                        .build()
                    val result = MusicCacheManager.musicImageLoader(appContext).execute(req)
                    (result as? SuccessResult)?.let { (it.drawable as? BitmapDrawable)?.bitmap }
                }.getOrNull()
                if (bmp != null) future.set(bmp)
                else future.setException(IllegalStateException("Unable to load notification artwork for $raw"))
            }
            return future
        }

        private fun sampleSizeFor(width: Int, height: Int): Int {
            var sample = 1
            // Downscale gently: keep up to 2x the notification size so the large icon stays sharp.
            val limit = MusicArtworkUrls.NOTIFICATION_ART_PX * 2
            while (width / sample > limit || height / sample > limit) sample *= 2
            return sample
        }

        private fun decodeScaledBytes(data: ByteArray): Bitmap? = runCatching {
            if (data.isEmpty()) return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            BitmapFactory.decodeByteArray(
                data,
                0,
                data.size,
                BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight) }
            )
        }.getOrNull()

        private fun decodeScaledFile(file: File): Bitmap? = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight) }
            )
        }.getOrNull()
    }
}
