package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.MusicDownloadState
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.data.model.RadioStation

@Entity(tableName = "music_playlists")
data class MusicPlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "music_playlist_tracks",
    indices = [Index(value = ["playlistId"]), Index(value = ["playlistId", "trackKey"])]
)
data class MusicPlaylistTrackEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0L,
    val playlistId: Long,
    val trackKey: String,
    val source: String,
    val rawId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val albumId: String = "",
    val artistId: String = "",
    val artworkUrl: String = "",
    val durationSec: Long = 0L,
    val position: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
) {
    fun toMusicTrack(): MusicTrack = MusicTrack(
        id = rawId,
        source = MusicSource.fromId(source),
        title = title,
        artist = artist,
        album = album,
        albumId = albumId,
        artistId = artistId,
        artworkUrl = artworkUrl,
        durationSec = durationSec
    )
}

@Entity(tableName = "music_liked_tracks")
data class MusicLikedTrackEntity(
    @PrimaryKey val trackKey: String,
    val source: String,
    val rawId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val albumId: String = "",
    val artistId: String = "",
    val artworkUrl: String = "",
    val durationSec: Long = 0L,
    val likedAt: Long = System.currentTimeMillis()
) {
    fun toMusicTrack(): MusicTrack = MusicTrack(
        id = rawId,
        source = MusicSource.fromId(source),
        title = title,
        artist = artist,
        album = album,
        albumId = albumId,
        artistId = artistId,
        artworkUrl = artworkUrl,
        durationSec = durationSec
    )
}

@Entity(tableName = "music_history")
data class MusicHistoryEntity(
    @PrimaryKey val trackKey: String,
    val source: String,
    val rawId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val albumId: String = "",
    val artistId: String = "",
    val artworkUrl: String = "",
    val durationSec: Long = 0L,
    val playedAt: Long = System.currentTimeMillis()
) {
    fun toMusicTrack(): MusicTrack = MusicTrack(
        id = rawId,
        source = MusicSource.fromId(source),
        title = title,
        artist = artist,
        album = album,
        albumId = albumId,
        artistId = artistId,
        artworkUrl = artworkUrl,
        durationSec = durationSec
    )
}

@Entity(tableName = "music_downloads")
data class MusicDownloadEntity(
    @PrimaryKey val trackKey: String,
    val source: String,
    val rawId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val albumId: String = "",
    val artistId: String = "",
    val artworkUrl: String = "",
    val durationSec: Long = 0L,
    val qualityLabel: String = "",
    val bitrateKbps: Int = 0,
    val format: String = "m4a",
    val localPath: String = "",
    val artworkLocalPath: String = "",
    val tempPartPath: String = "",
    val expectedBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val validator: String = "",
    val supportsRange: Boolean = false,
    val state: String = MusicDownloadState.QUEUED.dbValue,
    val retryCount: Int = 0,
    val errorMessage: String = "",
    val groupLabel: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long = 0L
) {
    val downloadState: MusicDownloadState get() = MusicDownloadState.fromDb(state)

    fun validArtworkLocalFile(): java.io.File? =
        artworkLocalPath.takeIf { it.isNotBlank() }?.let { path ->
            java.io.File(path).takeIf { it.isFile && it.length() > 128L }
        }

    // A YouTube discovery may have a verified JioSaavn offline rendition. Preserve
    // the discovery key for library, queue and removal while retaining the file source.
    fun toMusicTrack(): MusicTrack = MusicTrack(
        id = trackKey.substringAfter(':', rawId),
        source = MusicSource.fromId(trackKey.substringBefore(':', source)),
        playbackProvider = MusicSource.fromId(source),
        playbackId = rawId,
        supports320 = source == MusicSource.JIOSAAVN.id && bitrateKbps == 320,
        title = title,
        artist = artist,
        album = album,
        albumId = albumId,
        artistId = artistId,
        artworkUrl = validArtworkLocalFile()?.let { "file://${it.absolutePath}" } ?: artworkUrl,
        durationSec = durationSec,
        localPath = localPath.takeIf { it.isNotBlank() }
    )
}

@Entity(tableName = "music_favorite_artists")
data class MusicFavoriteArtistEntity(
    @PrimaryKey val artistKey: String,
    val source: String,
    val rawId: String,
    val name: String,
    val artworkUrl: String = "",
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "music_favorite_albums")
data class MusicFavoriteAlbumEntity(
    @PrimaryKey val albumKey: String,
    val source: String,
    val rawId: String,
    val title: String,
    val artist: String = "",
    val artworkUrl: String = "",
    val year: String = "",
    val trackCount: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "radio_favorite_stations")
data class RadioFavoriteStationEntity(
    @PrimaryKey val stationUuid: String,
    val name: String,
    val streamUrl: String,
    val urlResolved: String = "",
    val favicon: String = "",
    val country: String = "",
    val countryCode: String = "",
    val state: String = "",
    val language: String = "",
    val tags: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
) {
    fun toStation(): RadioStation = RadioStation(
        stationUuid = stationUuid,
        name = name,
        streamUrl = streamUrl,
        urlResolved = urlResolved,
        favicon = favicon,
        country = country,
        countryCode = countryCode,
        language = language,
        tags = tags,
        codec = codec,
        bitrate = bitrate
    )
}

@Entity(tableName = "radio_history")
data class RadioHistoryEntity(
    @PrimaryKey val stationUuid: String,
    val name: String,
    val streamUrl: String,
    val urlResolved: String = "",
    val favicon: String = "",
    val country: String = "",
    val countryCode: String = "",
    val state: String = "",
    val language: String = "",
    val tags: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val playedAt: Long = System.currentTimeMillis()
) {
    fun toStation(): RadioStation = RadioStation(
        stationUuid = stationUuid,
        name = name,
        streamUrl = streamUrl,
        urlResolved = urlResolved,
        favicon = favicon,
        country = country,
        countryCode = countryCode,
        language = language,
        tags = tags,
        codec = codec,
        bitrate = bitrate
    )
}

/**
 * Songs permanently excluded via "Not Interested" / Hidden Songs (Issue 39).
 * Persists across restarts and upgrades; never deletes downloaded audio files.
 */
@Entity(tableName = "music_hidden_tracks")
data class MusicHiddenTrackEntity(
    @PrimaryKey val trackKey: String,
    val source: String,
    val rawId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String = "",
    val durationSec: Long = 0L,
    val recordingKey: String = "",
    val hiddenAt: Long = System.currentTimeMillis()
) {
    fun toMusicTrack(): MusicTrack = MusicTrack(
        id = rawId,
        source = MusicSource.fromId(source),
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        durationSec = durationSec
    )
}
