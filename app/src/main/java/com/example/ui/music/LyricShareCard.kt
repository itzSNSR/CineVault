package com.example.ui.music

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.util.CineVaultShare
import java.io.File
import java.io.FileOutputStream

/**
 * Generates an accessible high-contrast lyric share PNG card:
 * - Ambient gradient backdrop
 * - Track & artist header
 * - Selected consecutive lyric lines (no URLs inside the image!)
 * - **CineVault** wordmark at the bottom (white Cine + purple Vault) with green **Music** directly below.
 */
object LyricShareRenderer {

    fun renderToFile(
        context: Context,
        title: String,
        artist: String,
        lines: List<String>,
        ambientHex: Int = AndroidColor.rgb(54, 34, 46)
    ): File? = runCatching {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // Ambient backdrop gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(ambientHex, AndroidColor.rgb(18, 16, 22)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 48f, 48f, bgPaint)

        // Track title + artist header
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(200, 240, 240, 245)
            textSize = 32f
        }
        val safeTitle = truncateGraphemes(title, 40)
        val safeArtist = truncateGraphemes(artist, 52)
        canvas.drawText(safeTitle, 84f, 140f, titlePaint)
        canvas.drawText(safeArtist, 84f, 190f, artistPaint)

        // Selected lyric lines
        val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = if (lines.sumOf { it.length } > 160) 48f else 60f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val joined = lines.joinToString("\n")
        val layout = StaticLayout.Builder.obtain(joined, 0, joined.length, lyricPaint, w - 168)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(18f, 1.0f)
            .build()
        val lyricTop = ((h - layout.height) / 2f).coerceIn(260f, 520f)
        canvas.save()
        canvas.translate(84f, lyricTop)
        layout.draw(canvas)
        canvas.restore()

        // Bottom wordmark: Cine (white) Vault (purple) with Music (green) centered directly below.
        val cinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val vaultPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(148, 101, 247) // Fixed BrandVaultPurple
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val musicPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(48, 200, 120) // Fixed BrandMusicGreen
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val wCine = cinePaint.measureText("Cine")
        val wVault = vaultPaint.measureText("Vault")
        val startX = (w - (wCine + wVault)) / 2f
        val baseY = h - 140f
        canvas.drawText("Cine", startX, baseY, cinePaint)
        canvas.drawText("Vault", startX + wCine, baseY, vaultPaint)
        canvas.drawText("Music", w / 2f, baseY + 46f, musicPaint)

        val dir = File(context.cacheDir, "lyric_shares").apply { mkdirs() }
        // Clean old temporary share PNGs
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
        val file = File(dir, "cinemusic_lyrics_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
            out.flush()
        }
        bmp.recycle()
        file
    }.getOrNull()

    private fun truncateGraphemes(text: String, maxClusters: Int): String {
        val it = java.text.BreakIterator.getCharacterInstance()
        it.setText(text)
        var end = 0
        var count = 0
        while (count < maxClusters) {
            val next = it.next()
            if (next == java.text.BreakIterator.DONE) return text
            end = next
            count++
        }
        return if (end < text.length) text.substring(0, end) + "…" else text
    }

    fun shareLyricImage(
        context: Context,
        pngFile: File,
        title: String,
        artist: String,
        provider: String,
        contentId: String
    ) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", pngFile)
            val msg = CineVaultShare.musicShareMessage(title, artist, provider, contentId, type = "song")
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, msg)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share lyrics"))
        }
    }
}
