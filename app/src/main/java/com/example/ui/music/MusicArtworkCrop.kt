package com.example.ui.music

import android.graphics.Bitmap
import coil.size.Size
import coil.transform.Transformation
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Smart letterbox/black-border detection and cropping for non-square music artwork (Issue 31).
 *
 * Rules:
 * - Genuine square (or near-square, within 5% aspect tolerance) covers are preserved untouched.
 * - Intentionally dark artwork is never mistaken for padding: a border row/column only qualifies
 *   if >=97% of its sampled pixels are near-black (max channel <= 22), mean luminance <= 14,
 *   standard deviation <= 8, and there is a genuine content edge beyond the border.
 * - Crops proportionally with zero stretching. Maximum crop per edge is capped at 25%.
 * - Radio station logos must NOT use this transformation (they keep ContentScale.Fit).
 */
object SmartArtworkCrop {
    data class CropRect(val left: Int, val top: Int, val width: Int, val height: Int)

    private const val SQUARE_TOLERANCE = 0.05f
    private const val MAX_BAR_FRACTION = 0.25f
    private const val MIN_BAR_FRACTION = 0.03f
    private const val BLACK_CHANNEL_MAX = 22
    private const val BLACK_MEAN_MAX = 14.0
    private const val BLACK_STDDEV_MAX = 8.0
    private const val BLACK_RATIO_MIN = 0.97
    private const val MIN_CONTENT_FRACTION = 0.50f
    private const val EDGE_CONTRAST_MIN = 10.0

    fun isNearSquare(width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return true
        return abs(width - height) <= max(width, height) * SQUARE_TOLERANCE
    }

    /**
     * Pure pixel-array detector (safe on JVM unit tests without Android Bitmap).
     * Returns null when no genuine black letterbox/pillarbox border should be cropped.
     */
    fun detectLetterboxRect(pixels: IntArray, width: Int, height: Int): CropRect? {
        if (width < 16 || height < 16) return null
        if (pixels.size < width * height) return null
        if (isNearSquare(width, height)) return null

        val maxTopBottom = (height * MAX_BAR_FRACTION).toInt()
        val maxLeftRight = (width * MAX_BAR_FRACTION).toInt()

        val topBar = countLeadingUniformBlack(width, height, maxTopBottom, horizontal = true, fromStart = true, pixels = pixels)
        val bottomBar = countLeadingUniformBlack(width, height, maxTopBottom, horizontal = true, fromStart = false, pixels = pixels)
        val leftBar = countLeadingUniformBlack(width, height, maxLeftRight, horizontal = false, fromStart = true, pixels = pixels)
        val rightBar = countLeadingUniformBlack(width, height, maxLeftRight, horizontal = false, fromStart = false, pixels = pixels)

        val validTop = if (topBar >= (height * MIN_BAR_FRACTION).toInt() && topBar < height) {
            if (hasEdgeContrast(width, height, topBar, horizontal = true, pixels = pixels)) topBar else 0
        } else 0
        val validBottom = if (bottomBar >= (height * MIN_BAR_FRACTION).toInt() && bottomBar < height) {
            if (hasEdgeContrast(width, height, height - 1 - bottomBar, horizontal = true, pixels = pixels)) bottomBar else 0
        } else 0
        val validLeft = if (leftBar >= (width * MIN_BAR_FRACTION).toInt() && leftBar < width) {
            if (hasEdgeContrast(width, height, leftBar, horizontal = false, pixels = pixels)) leftBar else 0
        } else 0
        val validRight = if (rightBar >= (width * MIN_BAR_FRACTION).toInt() && rightBar < width) {
            if (hasEdgeContrast(width, height, width - 1 - rightBar, horizontal = false, pixels = pixels)) rightBar else 0
        } else 0

        // Prefer cropping vertical bars for landscape frames and horizontal bars for portrait frames,
        // or symmetrical pairs whenever both edges are genuinely padded.
        val cropTop = validTop
        val cropBottom = validBottom
        val cropLeft = validLeft
        val cropRight = validRight

        if (cropTop == 0 && cropBottom == 0 && cropLeft == 0 && cropRight == 0) return null

        val newWidth = width - cropLeft - cropRight
        val newHeight = height - cropTop - cropBottom
        if (newWidth < (width * MIN_CONTENT_FRACTION).toInt() || newHeight < (height * MIN_CONTENT_FRACTION).toInt()) {
            return null
        }
        return CropRect(left = cropLeft, top = cropTop, width = newWidth, height = newHeight)
    }

    private fun lineStats(
        width: Int,
        height: Int,
        index: Int,
        horizontal: Boolean,
        pixels: IntArray
    ): Triple<Double, Double, Double> {
        val major = if (horizontal) width else height
        val step = (major / 64).coerceAtLeast(1)
        var n = 0
        var sum = 0.0
        var sumSq = 0.0
        var blackCount = 0
        var p = 0
        while (p < major) {
            val argb = if (horizontal) pixels[index * width + p] else pixels[p * width + index]
            val a = (argb ushr 24) and 0xFF
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            // Transparent pixels aren't black padding.
            if (a < 200) return Triple(255.0, 255.0, 0.0)
            val maxCh = max(r, max(g, b))
            val luma = 0.299 * r + 0.587 * g + 0.114 * b
            if (maxCh <= BLACK_CHANNEL_MAX) blackCount++
            sum += luma
            sumSq += luma * luma
            n++
            p += step
        }
        if (n == 0) return Triple(255.0, 255.0, 0.0)
        val mean = sum / n
        val variance = (sumSq / n - mean * mean).coerceAtLeast(0.0)
        val std = sqrt(variance)
        val blackRatio = blackCount.toDouble() / n.toDouble()
        return Triple(mean, std, blackRatio)
    }

    private fun countLeadingUniformBlack(
        width: Int,
        height: Int,
        maxLines: Int,
        horizontal: Boolean,
        fromStart: Boolean,
        pixels: IntArray
    ): Int {
        var count = 0
        for (i in 0 until maxLines) {
            val idx = if (fromStart) i else (if (horizontal) height - 1 - i else width - 1 - i)
            val (mean, std, blackRatio) = lineStats(width, height, idx, horizontal, pixels)
            if (blackRatio >= BLACK_RATIO_MIN && mean <= BLACK_MEAN_MAX && std <= BLACK_STDDEV_MAX) {
                count++
            } else {
                break
            }
        }
        return count
    }

    /** Requires real luminance/variance jump right inside the bar so dark moody art stays intact. */
    private fun hasEdgeContrast(
        width: Int,
        height: Int,
        firstInsideIdx: Int,
        horizontal: Boolean,
        pixels: IntArray
    ): Boolean {
        val maxIdx = if (horizontal) height - 1 else width - 1
        var peakMean = 0.0
        var peakStd = 0.0
        val lookAhead = 4
        for (offset in 0 until lookAhead) {
            val forward = (firstInsideIdx + offset).coerceIn(0, maxIdx)
            val (m, s, _) = lineStats(width, height, forward, horizontal, pixels)
            if (m > peakMean) peakMean = m
            if (s > peakStd) peakStd = s
        }
        return peakMean >= EDGE_CONTRAST_MIN || peakStd >= 12.0
    }

    /**
     * Crops genuine black borders off an Android Bitmap when it is non-square.
     * Returns the original [bitmap] unchanged for square covers or when no borders exist.
     */
    fun cropBitmapIfNonSquare(bitmap: Bitmap): Bitmap {
        if (bitmap.isRecycled) return bitmap
        val w = bitmap.width
        val h = bitmap.height
        if (isNearSquare(w, h) || w < 16 || h < 16) return bitmap

        val sw = if (w > 240) 240 else w
        val sh = if (h > 240) (h * 240f / w).toInt().coerceAtLeast(16) else h
        val sample = if (sw != w || sh != h) {
            Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        } else bitmap
        val rect = runCatching {
            val safe = if (sample.config == Bitmap.Config.HARDWARE) {
                sample.copy(Bitmap.Config.ARGB_8888, false)
            } else sample
            val px = IntArray(safe.width * safe.height)
            safe.getPixels(px, 0, safe.width, 0, 0, safe.width, safe.height)
            val r = detectLetterboxRect(px, safe.width, safe.height)
            if (safe !== sample && safe !== bitmap) safe.recycle()
            r
        }.getOrNull()
        val sampleW = sample.width
        val sampleH = sample.height
        if (sample !== bitmap) sample.recycle()
        if (rect == null) return bitmap

        val scaleX = w.toFloat() / sampleW.toFloat()
        val scaleY = h.toFloat() / sampleH.toFloat()
        val left = (rect.left * scaleX).toInt().coerceIn(0, w - 1)
        val top = (rect.top * scaleY).toInt().coerceIn(0, h - 1)
        val cw = (rect.width * scaleX).toInt().coerceIn(1, w - left)
        val ch = (rect.height * scaleY).toInt().coerceIn(1, h - top)
        if (cw == w && ch == h) return bitmap
        return runCatching { Bitmap.createBitmap(bitmap, left, top, cw, ch) }.getOrDefault(bitmap)
    }
}

/**
 * Coil 2 transformation that removes genuine black letterbox/pillarbox borders on non-square
 * artwork (e.g. YouTube 16:9 thumbnails) while leaving square album covers completely untouched.
 */
object SmartLetterboxCropTransformation : Transformation {
    override val cacheKey: String = "smart_letterbox_crop_v1"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap =
        SmartArtworkCrop.cropBitmapIfNonSquare(input)
}
