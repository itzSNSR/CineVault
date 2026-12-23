package com.example.music

import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import coil.Coil
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.decode.SvgDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.network.MusicHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages transient music thumbnail cache and derived artwork palettes separately
 * from permanent offline downloaded artwork under `filesDir/CineMusic/downloads/artwork`.
 *
 * Music artwork uses its own Coil ImageLoader whose disk cache lives inside
 * `cacheDir/music_thumb_cache`, so "Clear music thumbnail cache" really removes
 * music thumbnails (and never touches saved songs or downloaded artwork).
 */
object MusicCacheManager {
    private val paletteCache = ConcurrentHashMap<String, Color>()
    private val sanitizedPoisoned = AtomicBoolean(false)

    @Volatile
    private var musicLoader: ImageLoader? = null

    private val emulatedGpu: Boolean by lazy {
        listOf("/vendor/lib64", "/vendor/lib", "/system/lib64", "/system/lib")
            .any { File("$it/egl/libEGL_emulation.so").exists() }
    }

    fun cachePalette(key: String, color: Color) {
        if (key.isNotBlank()) paletteCache[key] = color
    }

    fun getPalette(key: String): Color? = paletteCache[key]

    fun musicThumbDir(context: Context): File =
        File(context.applicationContext.cacheDir, "music_thumb_cache")

    fun musicCoilDir(context: Context): File =
        File(musicThumbDir(context), "coil")

    fun musicArtworkDir(context: Context): File =
        File(musicThumbDir(context), "artwork").apply { mkdirs() }

    private fun prunePoisonedCacheOnce(context: Context) {
        if (!sanitizedPoisoned.compareAndSet(false, true)) return
        val dir = musicCoilDir(context)
        if (!dir.isDirectory) return
        Thread {
            runCatching {
                val files = dir.listFiles() ?: return@runCatching
                val header = ByteArray(96)
                for (f in files) {
                    if (!f.isFile || !f.name.endsWith(".1") && !f.name.endsWith(".0")) continue
                    if (f.length() == 0L) {
                        f.delete()
                        continue
                    }
                    if (!f.name.endsWith(".1")) continue
                    val n = f.inputStream().use { it.read(header) }
                    if (n <= 0) continue
                    val prefix = String(header, 0, n, Charsets.UTF_8).trimStart().lowercase()
                    if (prefix.startsWith("<!doctype") || prefix.startsWith("<html") || prefix.startsWith("{")) {
                        val stem = f.nameWithoutExtension
                        File(dir, "$stem.0").delete()
                        f.delete()
                    }
                }
            }
        }.start()
    }

    /** Dedicated Coil loader for music artwork with validated image HTTP client + SVG support. */
    fun musicImageLoader(context: Context): ImageLoader {
        musicLoader?.let { return it }
        synchronized(this) {
            musicLoader?.let { return it }
            val app = context.applicationContext
            prunePoisonedCacheOnce(app)
            val loader = ImageLoader.Builder(app)
                .okHttpClient(MusicHttpClient.imageClient)
                .components { add(SvgDecoder.Factory()) }
                .memoryCache {
                    MemoryCache.Builder(app)
                        .maxSizePercent(0.18)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(musicCoilDir(app))
                        .maxSizeBytes(160L * 1024 * 1024)
                        .build()
                }
                .allowHardware(!emulatedGpu)
                .allowRgb565(false)
                .respectCacheHeaders(false)
                .crossfade(false)
                .build()
            musicLoader = loader
            return loader
        }
    }

    /** Computes transient music thumbnail cache size in bytes (never counts offline downloads). */
    fun transientCacheBytes(context: Context): Long {
        val dir = musicThumbDir(context)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /** Clears only transient music thumbnails and derived palette cache. */
    @OptIn(ExperimentalCoilApi::class)
    fun clearMusicThumbnailCache(context: Context): Long {
        val app = context.applicationContext
        val before = transientCacheBytes(app)
        paletteCache.clear()
        MusicArtworkCache.clearPreparedBitmap()
        runCatching { com.example.ui.music.clearArtworkMeshCache() }
        runCatching { musicLoader?.memoryCache?.clear() }
        runCatching { musicLoader?.diskCache?.clear() }
        runCatching { Coil.imageLoader(app).memoryCache?.clear() }
        runCatching {
            val dir = musicThumbDir(app)
            if (dir.exists()) dir.deleteRecursively()
            musicThumbDir(app).mkdirs()
        }
        return before
    }

    /** Extracts a muted, high-contrast ambient tint color from an artwork bitmap. */
    fun extractAmbientColor(bitmap: android.graphics.Bitmap): Color? {
        return runCatching {
            val scaled = android.graphics.Bitmap.createScaledBitmap(bitmap, 16, 16, true)
            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            var count = 0L
            for (y in 0 until scaled.height) {
                for (x in 0 until scaled.width) {
                    val px = scaled.getPixel(x, y)
                    val a = AndroidColor.alpha(px)
                    if (a < 180) continue
                    val r = AndroidColor.red(px)
                    val g = AndroidColor.green(px)
                    val b = AndroidColor.blue(px)
                    val lum = (r * 299 + g * 587 + b * 114) / 1000
                    if (lum in 20..225) {
                        rSum += r
                        gSum += g
                        bSum += b
                        count++
                    }
                }
            }
            if (scaled !== bitmap) scaled.recycle()
            if (count == 0L) return@runCatching null
            val r = (rSum / count).toInt().coerceIn(0, 255)
            val g = (gSum / count).toInt().coerceIn(0, 255)
            val b = (bSum / count).toInt().coerceIn(0, 255)
            val hsv = FloatArray(3)
            AndroidColor.RGBToHSV(r, g, b, hsv)
            hsv[1] = (hsv[1] * 0.72f).coerceIn(0.18f, 0.65f)
            hsv[2] = hsv[2].coerceIn(0.28f, 0.58f)
            Color(AndroidColor.HSVToColor(hsv))
        }.getOrNull()
    }
}
