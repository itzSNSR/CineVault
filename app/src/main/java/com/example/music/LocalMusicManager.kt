package com.example.music

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Device / SD card audio indexer & picker helper.
 *
 * - Indexes audio files in place via [MediaStore.Audio.Media] (never moves/copies/deletes originals).
 * - Deduplicates against existing Downloads & repeated scans.
 * - Filters out ringtones/notifications/alarms and short clips/voice notes when enabled.
 */
object LocalMusicManager {
    private val excludedKeywords = listOf("whatsapp audio", "callrec", "recordings", "ringtone", "alarms", "notifications")

    suspend fun scanDeviceAudio(context: Context): List<MusicTrack> = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                add(MediaStore.Audio.Media.DATA)
            }
            add(MediaStore.Audio.Media.IS_MUSIC)
        }.toTypedArray()

        val tracks = mutableListOf<MusicTrack>()
        val excluded = MusicPreferences.excludedFolders.map { it.lowercase() }
        val skipShort = MusicPreferences.excludeShortClips

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val folderIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else {
                    cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                }
                val isMusicIdx = cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC)

                while (cursor.moveToNext()) {
                    val isMusic = if (isMusicIdx >= 0) cursor.getInt(isMusicIdx) != 0 else true
                    if (!isMusic) continue
                    val durMs = cursor.getLong(durIdx)
                    if (skipShort && durMs in 1..29_999L) continue
                    val folderRaw = if (folderIdx >= 0) cursor.getString(folderIdx).orEmpty() else ""
                    val folderLower = folderRaw.lowercase()
                    if (skipShort && excludedKeywords.any { folderLower.contains(it) }) continue
                    if (excluded.any { it.isNotBlank() && folderLower.contains(it) }) continue

                    val id = cursor.getLong(idIdx)
                    val contentUri = ContentUris.withAppendedId(collection, id)
                    val albumId = cursor.getLong(albumIdIdx)
                    val albumArtUri = ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        albumId
                    ).toString()
                    val cleanTitle = cursor.getString(titleIdx).orEmpty().ifBlank { "Untitled track" }
                    val cleanArtist = cursor.getString(artistIdx).orEmpty()
                        .takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown artist"
                    val cleanAlbum = cursor.getString(albumIdx).orEmpty()
                        .takeIf { it.isNotBlank() && it != "<unknown>" } ?: ""
                    val folderLabel = folderRaw.trimEnd('/').substringAfterLast('/').ifBlank { "Device" }

                    tracks.add(
                        MusicTrack(
                            id = "ms_$id",
                            source = MusicSource.LOCAL,
                            title = cleanTitle,
                            artist = cleanArtist,
                            album = cleanAlbum,
                            artworkUrl = albumArtUri,
                            durationSec = (durMs / 1000L).coerceAtLeast(0L),
                            localPath = contentUri.toString(),
                            localFolder = folderLabel,
                            localFileSize = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                        )
                    )
                }
            }
        }
        tracks.distinctBy { "${it.title.lowercase()}|${it.artist.lowercase()}|${it.durationSec}" }
    }

    /** Builds a [MusicTrack] from a user-selected document picker URI without copying the file. */
    fun trackFromPickedUri(context: Context, uri: Uri): MusicTrack? {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        var displayName = ""
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    displayName = c.getString(0).orEmpty()
                    size = if (!c.isNull(1)) c.getLong(1) else 0L
                }
            }
        }
        val title = displayName.substringBeforeLast('.').ifBlank { "Audio file" }
        return MusicTrack(
            id = "uri_${uri.toString().hashCode().toUInt()}",
            source = MusicSource.LOCAL,
            title = title,
            artist = "On this device",
            localPath = uri.toString(),
            localFolder = "Selected files",
            localFileSize = size
        )
    }

    /** Parses CSV playlist exports (`Title,Artist` or `Track Name,Artist Name(s)`) safely on-device. */
    fun parsePlaylistCsv(csvText: String): List<Pair<String, String>> {
        val lines = csvText.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        if (lines.isEmpty()) return emptyList()
        val headerCols = splitCsvLine(lines.first()).map { it.lowercase() }
        val titleIdx = headerCols.indexOfFirst { "track" in it || "title" in it || "song" in it || it == "name" }
        val artistIdx = headerCols.indexOfFirst { "artist" in it || "singer" in it }
        val hasHeader = titleIdx >= 0
        val start = if (hasHeader) 1 else 0
        val tCol = if (hasHeader) titleIdx else 0
        val aCol = if (hasHeader && artistIdx >= 0) artistIdx else 1
        return buildList {
            for (i in start until lines.size) {
                val cols = splitCsvLine(lines[i])
                val t = cols.getOrNull(tCol)?.trim().orEmpty()
                val a = cols.getOrNull(aCol)?.trim().orEmpty()
                if (t.isNotBlank()) add(t to a)
            }
        }
    }

    private fun splitCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    out.add(cur.toString())
                    cur.clear()
                }
                else -> cur.append(ch)
            }
        }
        out.add(cur.toString())
        return out
    }

    /** Lists private Karaoke recordings stored under `filesDir/CineMusic/karaoke`. */
    fun listKaraokeRecordings(context: Context): List<com.example.data.model.KaraokeRecording> {
        val dir = File(context.applicationContext.filesDir, "CineMusic/karaoke")
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.isFile && f.extension.lowercase() in setOf("m4a", "mp4", "aac") }
            .orEmpty()
            .sortedByDescending { it.lastModified() }
            .map { file ->
                val rawName = file.nameWithoutExtension
                val parts = rawName.split("__", limit = 2)
                val label = if (parts.size == 2) parts[1].replace("_", " ") else rawName.replace("_", " ")
                val durMs = runCatching {
                    val mmr = android.media.MediaMetadataRetriever()
                    mmr.setDataSource(file.absolutePath)
                    val d = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    mmr.release()
                    d
                }.getOrDefault(0L)
                com.example.data.model.KaraokeRecording(
                    filePath = file.absolutePath,
                    name = label,
                    modeLabel = "Voice only",
                    durationMs = durMs,
                    sizeBytes = file.length(),
                    createdAtMs = file.lastModified()
                )
            }
    }
}
