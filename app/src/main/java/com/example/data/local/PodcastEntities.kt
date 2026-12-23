package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.data.model.MusicTrack
import com.example.data.model.PodcastEpisode
import com.example.data.model.PodcastShow
import kotlinx.coroutines.flow.Flow

/** Locally followed podcast. */
@Entity(tableName = "podcast_follows")
data class PodcastFollowEntity(
    @PrimaryKey val showId: String,
    val title: String,
    val artist: String = "",
    val artworkUrl: String = "",
    val feedUrl: String = "",
    val genres: String = "",
    val primaryGenre: String = "",
    val trackCount: Int = 0,
    val country: String = "",
    val source: String = "apple",
    val addedAt: Long = System.currentTimeMillis()
) {
    fun toShow(): PodcastShow = PodcastShow(
        id = showId,
        title = title,
        artist = artist,
        artworkUrl = artworkUrl,
        feedUrl = feedUrl,
        genres = genres,
        primaryGenre = primaryGenre,
        trackCount = trackCount,
        country = country,
        source = source
    )
}

/** Saved listening position for one podcast episode ("Continue listening" + resume). */
@Entity(tableName = "podcast_progress")
data class PodcastEpisodeProgressEntity(
    @PrimaryKey val episodeKey: String,
    val showId: String,
    val showTitle: String,
    val showArtworkUrl: String = "",
    val episodeId: String,
    val episodeTitle: String,
    val audioUrl: String,
    val artworkUrl: String = "",
    val durationSec: Long = 0L,
    val positionMs: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis(),
    val isFinished: Boolean = false
) {
    fun toEpisode(): PodcastEpisode = PodcastEpisode(
        id = episodeId,
        showId = showId,
        showTitle = showTitle,
        showArtworkUrl = showArtworkUrl,
        title = episodeTitle,
        audioUrl = audioUrl,
        artworkUrl = artworkUrl,
        durationSec = durationSec
    )
}

/** One episode saved for offline listening in app-private storage. */
@Entity(tableName = "podcast_downloads")
data class PodcastDownloadEntity(
    @PrimaryKey val episodeKey: String,
    val showId: String,
    val showTitle: String,
    val showArtworkUrl: String = "",
    val episodeId: String,
    val episodeTitle: String,
    val audioUrl: String,
    val artworkUrl: String = "",
    val durationSec: Long = 0L,
    val localPath: String,
    val sizeBytes: Long = 0L,
    val downloadedAt: Long = System.currentTimeMillis()
) {
    fun toEpisode(): PodcastEpisode = PodcastEpisode(
        id = episodeId,
        showId = showId,
        showTitle = showTitle,
        showArtworkUrl = showArtworkUrl,
        title = episodeTitle,
        audioUrl = audioUrl,
        artworkUrl = artworkUrl,
        durationSec = durationSec
    )

    fun toMusicTrack(): MusicTrack = toEpisode().toMusicTrack(localPath = localPath, localSizeBytes = sizeBytes)
}

@Dao
interface PodcastDao {
    @Query("SELECT * FROM podcast_follows ORDER BY addedAt DESC")
    fun observeFollows(): Flow<List<PodcastFollowEntity>>

    @Query("SELECT * FROM podcast_follows WHERE showId = :showId LIMIT 1")
    suspend fun followFor(showId: String): PodcastFollowEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun follow(entity: PodcastFollowEntity)

    @Query("DELETE FROM podcast_follows WHERE showId = :showId")
    suspend fun unfollow(showId: String)

    @Query("SELECT * FROM podcast_progress ORDER BY updatedAt DESC")
    fun observeProgress(): Flow<List<PodcastEpisodeProgressEntity>>

    @Query("SELECT * FROM podcast_progress WHERE episodeKey = :episodeKey LIMIT 1")
    suspend fun progressFor(episodeKey: String): PodcastEpisodeProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProgress(entity: PodcastEpisodeProgressEntity)

    @Query("DELETE FROM podcast_progress WHERE episodeKey = :episodeKey")
    suspend fun clearProgress(episodeKey: String)

    @Query("SELECT * FROM podcast_downloads ORDER BY downloadedAt DESC")
    fun observeDownloads(): Flow<List<PodcastDownloadEntity>>

    @Query("SELECT * FROM podcast_downloads WHERE episodeKey = :episodeKey LIMIT 1")
    suspend fun downloadFor(episodeKey: String): PodcastDownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDownload(entity: PodcastDownloadEntity)

    @Query("DELETE FROM podcast_downloads WHERE episodeKey = :episodeKey")
    suspend fun deleteDownload(episodeKey: String)
}
