package com.example.data.download

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.FileDataSource
import androidx.media3.exoplayer.source.FilteringMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.example.util.SubtitlePreference
import java.io.File

private val audioExtensions = setOf("m4a", "aac", "ac3", "eac3", "mp3", "ogg", "opus", "flac", "wav", "mka")

/** Only exact siblings such as film.m4a, film.ml.m4a or film.audio.Malayalam.aac. */
internal fun audioSiblings(video: File): List<File> {
    val stem = video.nameWithoutExtension
    return video.parentFile?.listFiles().orEmpty().filter { file ->
        val base = file.nameWithoutExtension
        val suffix = base.removePrefix("$stem.").removePrefix("audio.")
        file.extension.lowercase() in audioExtensions &&
            (base == stem || (base.startsWith("$stem.") &&
                (suffix == "audio" || SubtitlePreference.languageTag(suffix) != null))) &&
            file.isFile && file.length() > 0 && file.canRead()
    }.sortedBy { it.name }
}

private fun hasAudio(file: File): Boolean = runCatching {
    val extractor = MediaExtractor()
    try {
        file.inputStream().use { extractor.setDataSource(it.fd) }
        (0 until extractor.trackCount).any {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
    } finally {
        extractor.release()
    }
}.getOrDefault(false)

internal data class LocalPlayback(val source: MediaSource, val audioLabels: Map<Int, String>)

/** FileDataSource and progressive extractors only, even if a file contains playlist URLs. */
internal fun localPlayback(video: File): LocalPlayback {
    val factory = ProgressiveMediaSource.Factory(FileDataSource.Factory())
    fun local(file: File) = factory.createMediaSource(MediaItem.fromUri(Uri.fromFile(file)))
    val main = local(video)
    val siblings = audioSiblings(video).filter(::hasAudio)
    if (siblings.isEmpty()) return LocalPlayback(main, emptyMap())
    val sound = siblings.map { FilteringMediaSource(local(it), C.TRACK_TYPE_AUDIO) }
    val labels = siblings.mapIndexed { index, file ->
        val name = file.nameWithoutExtension.removePrefix(video.nameWithoutExtension).removePrefix(".").removePrefix("audio.")
        (index + 1) to name.takeIf { it.isNotBlank() && it != "audio" }.orEmpty()
    }.toMap()
    return LocalPlayback(MergingMediaSource(true, main, *sound.toTypedArray()), labels)
}
