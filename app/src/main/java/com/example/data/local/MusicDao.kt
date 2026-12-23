package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MusicDao {

    // Liked songs
    @Query("SELECT * FROM music_liked_tracks ORDER BY likedAt DESC")
    fun observeLikedTracks(): Flow<List<MusicLikedTrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun likeTrack(entity: MusicLikedTrackEntity)

    @Query("DELETE FROM music_liked_tracks WHERE trackKey = :trackKey")
    suspend fun unlikeTrack(trackKey: String)

    @Query("SELECT COUNT(*) FROM music_liked_tracks WHERE trackKey = :trackKey")
    suspend fun countLikedTrack(trackKey: String): Int

    // Listening history
    @Query("SELECT * FROM music_history ORDER BY playedAt DESC LIMIT 200")
    fun observeHistory(): Flow<List<MusicHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordHistory(entity: MusicHistoryEntity)

    @Query("DELETE FROM music_history WHERE trackKey = :trackKey")
    suspend fun removeFromHistory(trackKey: String)

    @Query("DELETE FROM music_history")
    suspend fun clearHistory()

    // User playlists
    @Query("SELECT * FROM music_playlists ORDER BY updatedAt DESC")
    fun observePlaylists(): Flow<List<MusicPlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(entity: MusicPlaylistEntity): Long

    @Query("UPDATE music_playlists SET name = :name, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE music_playlists SET updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun touchPlaylist(playlistId: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM music_playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("SELECT * FROM music_playlist_tracks WHERE playlistId = :playlistId ORDER BY position ASC, addedAt ASC")
    fun observePlaylistTracks(playlistId: Long): Flow<List<MusicPlaylistTrackEntity>>

    @Query("SELECT * FROM music_playlist_tracks WHERE playlistId = :playlistId ORDER BY position ASC, addedAt ASC")
    suspend fun getPlaylistTracksSync(playlistId: Long): List<MusicPlaylistTrackEntity>

    @Query("SELECT COUNT(*) FROM music_playlist_tracks WHERE playlistId = :playlistId AND trackKey = :trackKey")
    suspend fun countTrackInPlaylist(playlistId: Long, trackKey: String): Int

    @Query("SELECT COALESCE(MAX(position), -1) FROM music_playlist_tracks WHERE playlistId = :playlistId")
    suspend fun maxPositionInPlaylist(playlistId: Long): Int

    @Query("SELECT playlistId, COUNT(*) as count FROM music_playlist_tracks GROUP BY playlistId")
    fun observePlaylistCounts(): Flow<List<PlaylistCountRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrackIntoPlaylist(entity: MusicPlaylistTrackEntity): Long

    @Query("UPDATE music_playlist_tracks SET position = :position WHERE rowId = :rowId")
    suspend fun updatePlaylistTrackPosition(rowId: Long, position: Int)

    @Query("DELETE FROM music_playlist_tracks WHERE rowId = :rowId")
    suspend fun removePlaylistTrackRow(rowId: Long)

    @Query("DELETE FROM music_playlist_tracks WHERE playlistId = :playlistId")
    suspend fun deleteAllTracksFromPlaylist(playlistId: Long)

    // Favorite artists & albums
    @Query("SELECT * FROM music_favorite_artists ORDER BY addedAt DESC")
    fun observeFavoriteArtists(): Flow<List<MusicFavoriteArtistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveFavoriteArtist(entity: MusicFavoriteArtistEntity)

    @Query("DELETE FROM music_favorite_artists WHERE artistKey = :artistKey")
    suspend fun removeFavoriteArtist(artistKey: String)

    @Query("SELECT * FROM music_favorite_albums ORDER BY addedAt DESC")
    fun observeFavoriteAlbums(): Flow<List<MusicFavoriteAlbumEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveFavoriteAlbum(entity: MusicFavoriteAlbumEntity)

    @Query("DELETE FROM music_favorite_albums WHERE albumKey = :albumKey")
    suspend fun removeFavoriteAlbum(albumKey: String)

    // Offline music downloads (durable record persisted BEFORE transfer starts)
    @Query("SELECT * FROM music_downloads ORDER BY CASE WHEN state = 'completed' THEN 1 ELSE 0 END ASC, updatedAt DESC")
    fun observeDownloads(): Flow<List<MusicDownloadEntity>>

    @Query("SELECT * FROM music_downloads WHERE trackKey = :trackKey LIMIT 1")
    suspend fun getDownload(trackKey: String): MusicDownloadEntity?

    @Query("SELECT * FROM music_downloads WHERE state = 'completed'")
    suspend fun getCompletedDownloadsSync(): List<MusicDownloadEntity>

    @Query("SELECT * FROM music_downloads WHERE state IN ('queued','preparing','transferring','validating','waiting_network')")
    suspend fun getActiveDownloadsSync(): List<MusicDownloadEntity>

    @Query("SELECT * FROM music_downloads WHERE state = 'failed'")
    suspend fun getFailedDownloadsSync(): List<MusicDownloadEntity>

    @Query("SELECT * FROM music_downloads")
    suspend fun getAllDownloadsSync(): List<MusicDownloadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownload(entity: MusicDownloadEntity)

    @Query("DELETE FROM music_downloads WHERE trackKey = :trackKey")
    suspend fun deleteDownload(trackKey: String)

    // Radio favorites & history
    @Query("SELECT * FROM radio_favorite_stations ORDER BY addedAt DESC")
    fun observeRadioFavorites(): Flow<List<RadioFavoriteStationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveRadioFavorite(entity: RadioFavoriteStationEntity)

    @Query("DELETE FROM radio_favorite_stations WHERE stationUuid = :stationUuid")
    suspend fun removeRadioFavorite(stationUuid: String)

    @Query("SELECT * FROM radio_history ORDER BY playedAt DESC LIMIT 100")
    fun observeRadioHistory(): Flow<List<RadioHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordRadioHistory(entity: RadioHistoryEntity)

    @Query("DELETE FROM radio_history WHERE stationUuid = :stationUuid")
    suspend fun removeRadioHistory(stationUuid: String)

    @Query("DELETE FROM radio_history")
    suspend fun clearRadioHistory()

    // Hidden tracks / Not Interested (Issue 39)
    @Query("SELECT * FROM music_hidden_tracks ORDER BY hiddenAt DESC")
    fun observeHiddenTracks(): Flow<List<MusicHiddenTrackEntity>>

    @Query("SELECT * FROM music_hidden_tracks ORDER BY hiddenAt DESC")
    suspend fun getHiddenTracksSync(): List<MusicHiddenTrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun hideTrack(entity: MusicHiddenTrackEntity)

    @Query("DELETE FROM music_hidden_tracks WHERE trackKey = :trackKey")
    suspend fun unhideTrack(trackKey: String)

    @Query("DELETE FROM music_hidden_tracks WHERE trackKey IN (:trackKeys)")
    suspend fun unhideTracks(trackKeys: List<String>)
}

data class PlaylistCountRow(
    val playlistId: Long,
    val count: Int
)
