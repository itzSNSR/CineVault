package com.example.ui.music

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.music.MusicCacheManager
import com.example.ui.theme.Appearance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Animated ambient artwork mesh backdrop adapted directly from BitChord's `ArtworkMeshBackdrop`.
 *
 * Instead of quantising into arbitrary colour blobs (which washes a mostly-dark sleeve into one
 * loud swatch) or running a live full-screen `RenderEffect` blur every frame, the cover is:
 * 1. Averaged into a coarse 6x6 grid preserving true colour proportions.
 * 2. Flipped so row 0 matches the sleeve's bottom edge, while rows below are rotated sideways
 *    (cyclic shift + seeded mirror) so neighbours stay continuous with zero mirror reflection.
 * 3. Smoothstep-interpolated to a 32x32 texture and softly box-blurred off the main thread.
 * 4. Drawn via a single hardware bilinear `drawImage` with smooth crossfade between tracks and
 *    subtle GPU-only breathing/drift when animations are enabled and the screen is resumed.
 */
@Immutable
class ArtworkMesh internal constructor(internal val image: ImageBitmap)

private const val MESH_GRID = 6
private const val MESH_TEX = 32
private const val MESH_PX = 120
private const val MESH_SAMPLE = 128
private const val MESH_BLUR_RADIUS = 1
private const val MESH_BLUR_PASSES = 3
private const val MESH_ATTEMPTS = 3
private const val MESH_RETRY_DELAY_MS = 1_500L
private const val MESH_FADE_MS = 900
private const val MESH_CACHE_ENTRIES = 64
private const val MESH_VIBRANCE = 1.12f
private const val MESH_FLOOR = 0.045f

private val meshCache = object : LinkedHashMap<String, ArtworkMesh>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, ArtworkMesh>): Boolean =
        size > MESH_CACHE_ENTRIES
}

/** Clears cached ambient meshes (safe to call alongside transient thumbnail cache clears). */
fun clearArtworkMeshCache() {
    synchronized(meshCache) { meshCache.clear() }
}

private fun cachedMesh(key: String): ArtworkMesh? =
    synchronized(meshCache) { meshCache[key] }

private fun putMesh(key: String, mesh: ArtworkMesh) {
    synchronized(meshCache) { meshCache[key] = mesh }
}

/**
 * Loads and caches the [ArtworkMesh] for [artworkUrl] using CineVault's Coil 2 loader.
 * Ignores stale completions when the user rapidly skips tracks.
 */
@Composable
fun rememberArtworkMesh(
    artworkUrl: String?,
    isRadio: Boolean = false
): ArtworkMesh? {
    val context = LocalContext.current
    val cleanUrl = artworkUrl?.trim().orEmpty()
    val cacheKey = if (cleanUrl.isNotEmpty()) "${if (isRadio) "r:" else "m:"}$cleanUrl" else ""
    var currentUrl by remember { mutableStateOf(cacheKey) }
    currentUrl = cacheKey

    // Hold the outgoing mesh until the next cover has decoded.
    var mesh by remember {
        mutableStateOf(if (cacheKey.isNotEmpty()) cachedMesh(cacheKey) else null)
    }

    LaunchedEffect(cacheKey, isRadio) {
        if (cleanUrl.isBlank()) {
            mesh = null
            return@LaunchedEffect
        }
        cachedMesh(cacheKey)?.let {
            mesh = it
            return@LaunchedEffect
        }
        val loader = MusicCacheManager.musicImageLoader(context)
        val candidates = MusicArtworkUrls.playbackCandidates(cleanUrl, isRadio = isRadio)
        repeat(MESH_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(MESH_RETRY_DELAY_MS)
            for (candidate in candidates) {
                val dataModel: Any = when {
                    candidate.startsWith("file://") -> Uri.parse(candidate).path?.let { File(it) } ?: candidate
                    candidate.startsWith("content://") || candidate.startsWith("android.resource://") -> Uri.parse(candidate)
                    else -> candidate
                }
                val req = ImageRequest.Builder(context)
                    .data(dataModel)
                    .size(MESH_PX)
                    .allowHardware(false)
                    .apply { if (!isRadio) transformations(SmartLetterboxCropTransformation) }
                    .build()
                val result = runCatching { loader.execute(req) }.getOrNull()
                if (currentUrl != cacheKey) return@LaunchedEffect
                val bmp = (result as? SuccessResult)?.drawable?.let { (it as? BitmapDrawable)?.bitmap }
                if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                    val computed = withContext(Dispatchers.Default) {
                        buildArtworkMesh(bmp, cleanUrl.hashCode())
                    }
                    if (computed != null) {
                        putMesh(cacheKey, computed)
                        if (currentUrl == cacheKey) mesh = computed
                        return@LaunchedEffect
                    }
                }
            }
        }
        if (currentUrl == cacheKey) mesh = null
    }
    return mesh
}

/**
 * Draws the animated (or static, when animations are disabled / paused) artwork mesh backdrop.
 *
 * Crossfades smoothly between track meshes over 900 ms. When [Appearance.animationsEnabled] is
 * true and the host lifecycle is resumed, adds a subtle GPU-only drift/breathing motion so the
 * backdrop feels alive without paying CPU or `RenderEffect` blur cost.
 */
@Composable
fun ArtworkMeshBackdrop(
    mesh: ArtworkMesh?,
    modifier: Modifier = Modifier,
    fallback: Color = if (Appearance.isAmoled) Color.Black else Color(0xFF0E0F13),
    seam: () -> Dp = { 0.dp },
    isActive: Boolean = true
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val animateMotion = Appearance.animationsEnabled && isActive && isResumed
    val reduceAnimation = !Appearance.animationsEnabled

    // Smooth crossfade between outgoing and incoming meshes (handles rapid skips cleanly).
    var shown by remember { mutableStateOf(mesh) }
    var incoming by remember { mutableStateOf<ArtworkMesh?>(null) }
    var fadingToFallback by remember { mutableStateOf(false) }
    val fade = remember { Animatable(0f) }

    LaunchedEffect(mesh, reduceAnimation) {
        incoming?.let { shown = it }
        incoming = null
        fadingToFallback = false
        val current = shown
        if (mesh === current) return@LaunchedEffect
        if (reduceAnimation) {
            shown = mesh
            return@LaunchedEffect
        }
        incoming = mesh
        fadingToFallback = mesh == null
        fade.snapTo(0f)
        fade.animateTo(1f, tween(MESH_FADE_MS, easing = FastOutSlowInEasing))
        shown = mesh
        incoming = null
        fadingToFallback = false
    }

    // Only the graphics layer observes phase changes. Pause and resume at the same position.
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animateMotion, mesh != null) {
        if (!animateMotion || mesh == null) return@LaunchedEffect
        val turn = (2.0 * PI).toFloat()
        var previous = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                phase = (phase + (now - previous).coerceAtMost(100_000_000L) / 22_000_000_000f * turn) % turn
                previous = now
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(fallback)
            .graphicsLayer {
                if (!reduceAnimation) {
                    val s = 1.07f + .018f * sin(phase * 2f)
                    scaleX = s
                    scaleY = s
                    translationX = size.width * .022f * sin(phase)
                    translationY = size.height * .018f * cos(phase)
                }
            }
    ) {
        val seamY = seam().toPx().coerceIn(0f, size.height)
        val base = shown
        val baseAlpha = if (fadingToFallback) 1f - fade.value else 1f
        val overlay = incoming
        val overlayAlpha = fade.value

        base?.let { drawMesh(it, seamY, baseAlpha) }
        overlay?.let { drawMesh(it, seamY, overlayAlpha) }

        // Contrast scrim keeps white player & lyrics typography readable over bright sleeves
        // without washing out dark sleeves.
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Black.copy(alpha = .42f),
                .29f to Color.Black.copy(alpha = .21f),
                .60f to Color.Black.copy(alpha = .44f),
                1f to Color.Black.copy(alpha = .62f)
            )
        )
    }
}

private fun DrawScope.drawMesh(mesh: ArtworkMesh, seamY: Float, alpha: Float) {
    if (alpha <= 0.001f) return
    val image = mesh.image
    val width = size.width.roundToInt().coerceAtLeast(1)
    // Fill an inset-art player's entire backdrop without stretching a square texture.
    if (seamY <= .5f) {
        val aspect = size.width / size.height.coerceAtLeast(1f)
        val w = (image.height * aspect).roundToInt().coerceIn(1, image.width)
        val h = (image.width / aspect.coerceAtLeast(.01f)).roundToInt().coerceIn(1, image.height)
        drawImage(image, IntOffset((image.width - w) / 2, (image.height - h) / 2), IntSize(w, h),
            IntOffset.Zero, IntSize(width, size.height.roundToInt().coerceAtLeast(1)),
            alpha = alpha, filterQuality = FilterQuality.Low)
        return
    } else {
        drawImage(
            image = image,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(image.width, 1),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(width, seamY.roundToInt().coerceAtLeast(1)),
            alpha = alpha,
            filterQuality = FilterQuality.Low
        )
    }
    drawImage(
        image = image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset(0, seamY.roundToInt()),
        dstSize = IntSize(width, (size.height - seamY).roundToInt().coerceAtLeast(1)),
        alpha = alpha,
        filterQuality = FilterQuality.Low
    )
}

private fun buildArtworkMesh(source: Bitmap, seed: Int): ArtworkMesh? {
    val safe = if (source.config == Bitmap.Config.HARDWARE) {
        runCatching { source.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return null
    } else source
    val width = safe.width
    val height = safe.height
    if (width < 1 || height < 1) {
        if (safe !== source) safe.recycle()
        return null
    }

    val cols = MESH_GRID.coerceAtMost(width)
    val rows = MESH_GRID.coerceAtMost(height)
    val rowStep = (height / MESH_SAMPLE).coerceAtLeast(1)
    val colStep = (width / MESH_SAMPLE).coerceAtLeast(1)

    val cells = rows * cols
    val red = LongArray(cells)
    val green = LongArray(cells)
    val blue = LongArray(cells)
    val count = IntArray(cells)

    val line = IntArray(width)
    var y = 0
    while (y < height) {
        safe.getPixels(line, 0, width, 0, y, width, 1)
        val rowBase = ((height - 1 - y) * rows / height) * cols
        var x = 0
        while (x < width) {
            val cell = rowBase + x * cols / width
            val pixel = line[x]
            red[cell] += (pixel shr 16) and 0xFF
            green[cell] += (pixel shr 8) and 0xFF
            blue[cell] += pixel and 0xFF
            count[cell]++
            x += colStep
        }
        y += rowStep
    }
    if (safe !== source) safe.recycle()

    val grid = IntArray(cells) { cell ->
        val n = count[cell].coerceAtLeast(1)
        argb((red[cell] / n).toInt(), (green[cell] / n).toInt(), (blue[cell] / n).toInt()).lifted()
    }
    val texels = grid.rotatedBelowSeam(cols, rows, seed).resampled(cols, rows, MESH_TEX)
    val scratch = IntArray(texels.size)
    repeat(MESH_BLUR_PASSES) {
        boxBlurPass(texels, scratch, MESH_TEX, MESH_TEX, MESH_BLUR_RADIUS, horizontal = true)
        boxBlurPass(scratch, texels, MESH_TEX, MESH_TEX, MESH_BLUR_RADIUS, horizontal = false)
    }
    val bmp = Bitmap.createBitmap(texels, MESH_TEX, MESH_TEX, Bitmap.Config.ARGB_8888)
    return ArtworkMesh(bmp.asImageBitmap())
}

private fun IntArray.rotatedBelowSeam(cols: Int, rows: Int, seed: Int): IntArray {
    if (rows <= 1) return this
    val random = Random(seed)
    val mirror = random.nextBoolean()
    val shift = random.nextInt(cols)
    val out = copyOf()
    for (row in 1 until rows) {
        val base = row * cols
        for (x in 0 until cols) {
            val src = if (mirror) cols - 1 - x else x
            out[base + x] = this[base + (src + shift) % cols]
        }
    }
    return out
}

private fun IntArray.resampled(cols: Int, rows: Int, size: Int): IntArray {
    val out = IntArray(size * size)
    for (ty in 0 until size) {
        val fy = (ty + 0.5f) / size * rows - 0.5f
        val y0 = floor(fy).toInt().coerceIn(0, rows - 1)
        val y1 = (y0 + 1).coerceAtMost(rows - 1)
        val wy = smoothstep(fy - y0)
        for (tx in 0 until size) {
            val fx = (tx + 0.5f) / size * cols - 0.5f
            val x0 = floor(fx).toInt().coerceIn(0, cols - 1)
            val x1 = (x0 + 1).coerceAtMost(cols - 1)
            val wx = smoothstep(fx - x0)
            val top = lerpArgb(this[y0 * cols + x0], this[y0 * cols + x1], wx)
            val bottom = lerpArgb(this[y1 * cols + x0], this[y1 * cols + x1], wx)
            out[ty * size + tx] = lerpArgb(top, bottom, wy)
        }
    }
    return out
}

private fun boxBlurPass(
    source: IntArray,
    target: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    horizontal: Boolean
) {
    val major = if (horizontal) width else height
    val minor = if (horizontal) height else width
    val window = radius * 2 + 1
    repeat(minor) { fixed ->
        var red = 0
        var green = 0
        var blue = 0
        fun pixel(at: Int): Int {
            val position = at.coerceIn(0, major - 1)
            return if (horizontal) source[fixed * width + position]
            else source[position * width + fixed]
        }
        for (offset in -radius..radius) {
            val color = pixel(offset)
            red += (color shr 16) and 0xFF
            green += (color shr 8) and 0xFF
            blue += color and 0xFF
        }
        repeat(major) { moving ->
            val index = if (horizontal) fixed * width + moving else moving * width + fixed
            target[index] = argb(
                (red + window / 2) / window,
                (green + window / 2) / window,
                (blue + window / 2) / window
            )
            val leaving = pixel(moving - radius)
            val entering = pixel(moving + radius + 1)
            red += ((entering shr 16) and 0xFF) - ((leaving shr 16) and 0xFF)
            green += ((entering shr 8) and 0xFF) - ((leaving shr 8) and 0xFF)
            blue += (entering and 0xFF) - (leaving and 0xFF)
        }
    }
}

private fun smoothstep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

private fun lerpArgb(from: Int, to: Int, t: Float): Int {
    if (t <= 0f) return from
    if (t >= 1f) return to
    fun channel(shift: Int): Int {
        val a = (from shr shift) and 0xFF
        val b = (to shr shift) and 0xFF
        return (a + ((b - a) * t)).roundToInt().coerceIn(0, 255)
    }
    return argb(channel(16), channel(8), channel(0))
}

private fun argb(red: Int, green: Int, blue: Int): Int =
    (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

private fun Int.lifted(): Int {
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(this, it) }
    hsl[1] = (hsl[1] * MESH_VIBRANCE).coerceAtMost(1f)
    hsl[2] = hsl[2].coerceIn(MESH_FLOOR, .56f)
    return ColorUtils.HSLToColor(hsl)
}
