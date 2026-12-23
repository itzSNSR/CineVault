package com.example.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.SystemClock
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.data.network.MusicHttpClient
import com.example.ui.music.MusicArtworkUrls
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Prepares durable local artwork for native media notifications and lock-screen
 * controls. Decodes raster images via [BitmapFactory] and falls back to Coil
 * (including [coil.decode.SvgDecoder]) for SVG / ICO Radio logos, then saves a
 * bounded 544px JPEG atomically to the disposable music artwork cache.
 */
object MusicArtworkCache {
    private const val NOTIFICATION_PX = MusicArtworkUrls.NOTIFICATION_ART_PX
    private const val FAILURE_TTL_MS = 5 * 60_000L
    private const val MAX_EMBED_BYTES = 480_000L
    private val failedAttempts = ConcurrentHashMap<String, Long>()
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap<String, Deferred<Payload?>>()

    data class Payload(val fileUri: String?, val bytes: ByteArray?)

    // Media3 builds a notification synchronously. Warm just the next bounded JPEG on
    // the existing IO path, keyed by content so a late preload cannot supply another cover.
    private class Prepared(val bytes: ByteArray, val bitmap: Bitmap)
    @Volatile private var prepared: Prepared? = null

    internal fun preparedBitmap(bytes: ByteArray): Bitmap? {
        val entry = prepared ?: return null
        return entry.bitmap.takeIf { !it.isRecycled && entry.bytes.contentEquals(bytes) }
    }

    internal fun clearPreparedBitmap() {
        // Media3 may still be displaying this bitmap. Drop our reference without recycling it.
        prepared = null
    }

    internal suspend fun prepareForSession(payload: Payload?): Payload? {
        val bytes = payload?.bytes ?: return payload
        if (preparedBitmap(bytes) != null) return payload
        withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            // Full-size offline artwork stays on the service's sampled decode path.
            if (bounds.outWidth in 1..NOTIFICATION_PX && bounds.outHeight in 1..NOTIFICATION_PX) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { prepared = Prepared(bytes, it) }
            }
        }
        return payload
    }

    private fun keyFor(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    private fun inflightKey(url: String, isRadio: Boolean): String =
        "${if (isRadio) "r:" else "m:"}${url.trim()}"

    private fun artFile(context: Context, url: String): File =
        File(MusicCacheManager.musicArtworkDir(context), "art_${keyFor(url)}.jpg")

    private fun payloadFromFile(file: File): Payload {
        val bytes = runCatching { if (file.length() <= MAX_EMBED_BYTES) file.readBytes() else null }.getOrNull()
        return Payload(fileUri = Uri.fromFile(file).toString(), bytes = bytes)
    }

    private fun isValidLocalImage(file: File?): Boolean {
        if (file == null || !file.isFile || file.length() <= 128L) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    private fun wasRecentlyFailed(candidate: String): Boolean {
        val ts = failedAttempts[candidate] ?: return false
        if (SystemClock.elapsedRealtime() - ts > FAILURE_TTL_MS) {
            failedAttempts.remove(candidate)
            return false
        }
        return true
    }

    /** Quick non-blocking check for artwork already in the disposable cache. */
    fun cachedPayload(
        context: Context,
        artworkUrl: String,
        offlinePath: String? = null,
        isRadio: Boolean = false
    ): Payload? {
        val app = context.applicationContext
        if (!offlinePath.isNullOrBlank()) {
            val f = fileFromPath(offlinePath)
            if (isValidLocalImage(f)) return payloadFromFile(f!!)
        }
        if (artworkUrl.startsWith("file://")) {
            val f = fileFromPath(artworkUrl)
            if (isValidLocalImage(f)) return payloadFromFile(f!!)
            return null
        }
        if (artworkUrl.startsWith("content://") || artworkUrl.startsWith("android.resource://")) {
            return Payload(fileUri = artworkUrl, bytes = null)
        }
        for (candidate in MusicArtworkUrls.playbackCandidates(artworkUrl, isRadio = isRadio)) {
            val f = artFile(app, candidate)
            if (isValidLocalImage(f)) return payloadFromFile(f)
        }
        return null
    }

    private fun fileFromPath(path: String): File? = runCatching { File(Uri.parse(path).path ?: path) }.getOrNull()

    /**
     * Downloads (bounded), downscales and caches notification artwork.
     * Supports raster images as well as SVG/ICO logos through Coil.
     */
    suspend fun ensureCached(
        context: Context,
        artworkUrl: String,
        offlinePath: String? = null,
        isRadio: Boolean = false
    ): Payload? {
        val app = context.applicationContext
        cachedPayload(app, artworkUrl, offlinePath, isRadio)?.let { return prepareForSession(it) }
        val url = artworkUrl.trim()
        if (url.isBlank()) return null
        // Local/content/resource URIs are never sent to the network fetcher. If the
        // local file was invalid, cachedPayload already returned null and there is
        // nothing honest left to download for that exact artwork reference.
        if (MusicArtworkUrls.isLocalUri(url)) return null
        // Single-flight per URL: the player, the MediaSession legacy bridge and the
        // notification provider can ask for the same artwork at the same moment. One
        // shared download avoids racing on the same temp file (which used to lose
        // artwork intermittently and mark the candidate as failed for minutes).
        val flightKey = inflightKey(url, isRadio)
        inFlight[flightKey]?.let { return it.await() }
        // Start only the task that won putIfAbsent, including when two callers race.
        val job = downloadScope.async(start = CoroutineStart.LAZY) {
            prepareForSession(runCatching { downloadLocked(app, url, isRadio) }.getOrNull())
        }
        val winner = inFlight.putIfAbsent(flightKey, job)
        if (winner != null) {
            job.cancel()
            return winner.await()
        }
        job.invokeOnCompletion { inFlight.remove(flightKey, job) }
        return job.await()
    }

    private suspend fun downloadLocked(app: Context, artworkUrl: String, isRadio: Boolean): Payload? {
        cachedPayload(app, artworkUrl, isRadio = isRadio)?.let { return it }
        for (candidate in MusicArtworkUrls.playbackCandidates(artworkUrl, isRadio = isRadio)) {
            if (!candidate.startsWith("http://", ignoreCase = true) &&
                !candidate.startsWith("https://", ignoreCase = true)
            ) continue
            if (wasRecentlyFailed(candidate)) continue
            val target = artFile(app, candidate)
            val jpegBytes = fetchAndEncodeJpeg(app, candidate, isRadio)
            if (jpegBytes != null && jpegBytes.isNotEmpty()) {
                val written = runCatching {
                    val tmp = File(target.parentFile, "${target.name}.${System.nanoTime()}.tmp")
                    tmp.writeBytes(jpegBytes)
                    if (!tmp.renameTo(target)) tmp.copyTo(target, overwrite = true).also { tmp.delete() }
                    true
                }.getOrDefault(false)
                if (written && isValidLocalImage(target)) {
                    failedAttempts.remove(candidate)
                    return payloadFromFile(target)
                }
            }
            // Another process/attempt may have produced the file meanwhile; reuse it.
            if (isValidLocalImage(target)) {
                failedAttempts.remove(candidate)
                return payloadFromFile(target)
            }
            failedAttempts[candidate] = SystemClock.elapsedRealtime()
        }
        return null
    }

    private suspend fun fetchAndEncodeJpeg(app: Context, candidate: String, isRadio: Boolean): ByteArray? {
        val direct = runCatching {
            val req = Request.Builder()
                .url(candidate)
                .header("User-Agent", MusicHttpClient.USER_AGENT)
                .build()
            MusicHttpClient.imageClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bytes = resp.body?.bytes() ?: return@use null
                if (bytes.size < 64) return@use null
                shrinkForNotification(bytes, isRadio = isRadio)
            }
        }.getOrNull()
        if (direct != null) return direct

        // Fallback via Coil (decodes SVG / ICO / edge image types cleanly into a Bitmap).
        return runCatching {
            val req = ImageRequest.Builder(app)
                .data(candidate)
                .size(NOTIFICATION_PX)
                .allowHardware(false)
                .build()
            val result = MusicCacheManager.musicImageLoader(app).execute(req)
            if (result is SuccessResult) {
                val bmp = (result.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                compressBitmapForNotification(bmp, isRadio = isRadio)
            } else null
        }.getOrNull()
    }

    fun shrinkForNotification(raw: ByteArray, isRadio: Boolean = false): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (bounds.outWidth / sample > 640 || bounds.outHeight / sample > 640) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return@runCatching null
        val encoded = compressBitmapForNotification(decoded, isRadio = isRadio)
        decoded.recycle()
        encoded
    }.getOrNull()

    private fun compressBitmapForNotification(bitmap: Bitmap, isRadio: Boolean = false): ByteArray? = runCatching {
        val cropped = if (!isRadio) com.example.ui.music.SmartArtworkCrop.cropBitmapIfNonSquare(bitmap) else bitmap
        val maxDim = maxOf(cropped.width, cropped.height)
        val scaled = if (maxDim > NOTIFICATION_PX) {
            val scale = NOTIFICATION_PX.toFloat() / maxDim.toFloat()
            Bitmap.createScaledBitmap(
                cropped,
                (cropped.width * scale).toInt().coerceAtLeast(1),
                (cropped.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else cropped
        val bos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 86, bos)
        if (scaled !== cropped && scaled !== bitmap) scaled.recycle()
        if (cropped !== bitmap) cropped.recycle()
        bos.toByteArray()
    }.getOrNull()
}
