package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FavoriteEntity::class,
        HeartFavoriteEntity::class,
        HistoryEntity::class,
        RecentSearch::class,
        FavoriteChannel::class,
        MusicPlaylistEntity::class,
        MusicPlaylistTrackEntity::class,
        MusicLikedTrackEntity::class,
        MusicHistoryEntity::class,
        MusicDownloadEntity::class,
        MusicFavoriteArtistEntity::class,
        MusicFavoriteAlbumEntity::class,
        RadioFavoriteStationEntity::class,
        RadioHistoryEntity::class,
        PodcastFollowEntity::class,
        PodcastEpisodeProgressEntity::class,
        PodcastDownloadEntity::class,
        MusicHiddenTrackEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class MovieDatabase : RoomDatabase() {
    abstract fun movieDao(): MovieDao
    abstract fun musicDao(): MusicDao
    abstract fun podcastDao(): PodcastDao

    companion object {
        @Volatile
        private var INSTANCE: MovieDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE recent_search (source TEXT NOT NULL, normalized TEXT NOT NULL, term TEXT NOT NULL, searchedAt INTEGER NOT NULL, PRIMARY KEY(source, normalized))")
                db.execSQL("CREATE TABLE favorite_channel (channelKey TEXT NOT NULL PRIMARY KEY, country TEXT NOT NULL, name TEXT NOT NULL)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS user_favorites (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "provider TEXT NOT NULL, " +
                        "rawId TEXT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "poster TEXT NOT NULL, " +
                        "isTvShow INTEGER NOT NULL, " +
                        "rating TEXT, " +
                        "year TEXT, " +
                        "addedAt INTEGER NOT NULL)"
                )
            }
        }

        /** Non-destructive v3 -> v4 migration adding CineMusic and Radio tables. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS music_playlists (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS music_playlist_tracks (" +
                        "rowId INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "playlistId INTEGER NOT NULL, " +
                        "trackKey TEXT NOT NULL, " +
                        "source TEXT NOT NULL, " +
                        "rawId TEXT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "artist TEXT NOT NULL, " +
                        "album TEXT NOT NULL, " +
                        "albumId TEXT NOT NULL, " +
                        "artistId TEXT NOT NULL, " +
                        "artworkUrl TEXT NOT NULL, " +
                        "durationSec INTEGER NOT NULL, " +
                        "position INTEGER NOT NULL, " +
                        "addedAt INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_music_playlist_tracks_playlistId ON music_playlist_tracks (playlistId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_music_playlist_tracks_playlistId_trackKey ON music_playlist_tracks (playlistId, trackKey)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS music_liked_tracks (" +
                        "trackKey TEXT NOT NULL PRIMARY KEY, " +
                        "source TEXT NOT NULL, " +
                        "rawId TEXT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "artist TEXT NOT NULL, " +
                        "album TEXT NOT NULL, " +
                        "albumId TEXT NOT NULL, " +
                        "artistId TEXT NOT NULL, " +
                        "artworkUrl TEXT NOT NULL, " +
                        "durationSec INTEGER NOT NULL, " +
                        "likedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS music_history (" +
                        "trackKey TEXT NOT NULL PRIMARY KEY, " +
                        "source TEXT NOT NULL, " +
                        "rawId TEXT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "artist TEXT NOT NULL, " +
                        "album TEXT NOT NULL, " +
                        "albumId TEXT NOT NULL, " +
                        "artistId TEXT NOT NULL, " +
                        "artworkUrl TEXT NOT NULL, " +
                        "durationSec INTEGER NOT NULL, " +
                        "playedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS music_downloads (" +
                        "trackKey TEXT NOT NULL PRIMARY KEY, " +
                        "source TEXT NOT NULL, " +
                        "rawId TEXT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "artist TEXT NOT NULL, " +
                        "album TEXT NOT NULL, " +
                        "albumId TEXT NOT NULL, " +
                        "artistId TEXT NOT NULL, " +
                        "artworkUrl TEXT NOT NULL, " +
                        "durationSec INTEGER NOT NULL, " +
                        "qualityLabel TEXT NOT NULL, " +
                        "bitrateKbps INTEGER NOT NULL, " +
                        "format TEXT NOT NULL, " +
                        "localPath TEXT NOT NULL, " +
                        "artworkLocalPath TEXT NOT NULL, " +
                        "tempPartPath TEXT NOT NULL, " +
                        "expectedBytes INTEGER NOT NULL, " +
                        "downloadedBytes INTEGER NOT NULL, " +
                        "validator TEXT NOT NULL, " +
                        "supportsRange INTEGER NOT NULL, " +
                        "state TEXT NOT NULL, " +
                        "retryCount INTEGER NOT NULL, " +
                        "errorMessage TEXT NOT NULL, " +
                        "groupLabel TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "completedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS music_favorite_artists (" +
                        "artistKey TEXT NOT NULL PRIMARY KEY, " +
                        "source TEXT NOT NULL, " +
                        "rawId TEXT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "artworkUrl TEXT NOT NULL, " +
                        "addedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS music_favorite_albums (" +
                        "albumKey TEXT NOT NULL PRIMARY KEY, " +
                        "source TEXT NOT NULL, " +
                        "rawId TEXT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "artist TEXT NOT NULL, " +
                        "artworkUrl TEXT NOT NULL, " +
                        "year TEXT NOT NULL, " +
                        "trackCount INTEGER NOT NULL, " +
                        "addedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS radio_favorite_stations (" +
                        "stationUuid TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "streamUrl TEXT NOT NULL, " +
                        "urlResolved TEXT NOT NULL, " +
                        "favicon TEXT NOT NULL, " +
                        "country TEXT NOT NULL, " +
                        "countryCode TEXT NOT NULL, " +
                        "state TEXT NOT NULL, " +
                        "language TEXT NOT NULL, " +
                        "tags TEXT NOT NULL, " +
                        "codec TEXT NOT NULL, " +
                        "bitrate INTEGER NOT NULL, " +
                        "addedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS radio_history (" +
                        "stationUuid TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "streamUrl TEXT NOT NULL, " +
                        "urlResolved TEXT NOT NULL, " +
                        "favicon TEXT NOT NULL, " +
                        "country TEXT NOT NULL, " +
                        "countryCode TEXT NOT NULL, " +
                        "state TEXT NOT NULL, " +
                        "language TEXT NOT NULL, " +
                        "tags TEXT NOT NULL, " +
                        "codec TEXT NOT NULL, " +
                        "bitrate INTEGER NOT NULL, " +
                        "playedAt INTEGER NOT NULL)"
                )
            }
        }

        /** Non-destructive v4 -> v5 migration adding local podcast tables. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS podcast_follows (" +
                        "showId TEXT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "artist TEXT NOT NULL, " +
                        "artworkUrl TEXT NOT NULL, " +
                        "feedUrl TEXT NOT NULL, " +
                        "genres TEXT NOT NULL, " +
                        "primaryGenre TEXT NOT NULL, " +
                        "trackCount INTEGER NOT NULL, " +
                        "country TEXT NOT NULL, " +
                        "source TEXT NOT NULL, " +
                        "addedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(showId))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS podcast_progress (" +
                        "episodeKey TEXT NOT NULL, " +
                        "showId TEXT NOT NULL, " +
                        "showTitle TEXT NOT NULL, " +
                        "showArtworkUrl TEXT NOT NULL, " +
                        "episodeId TEXT NOT NULL, " +
                        "episodeTitle TEXT NOT NULL, " +
                        "audioUrl TEXT NOT NULL, " +
                        "artworkUrl TEXT NOT NULL, " +
                        "durationSec INTEGER NOT NULL, " +
                        "positionMs INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "isFinished INTEGER NOT NULL, " +
                        "PRIMARY KEY(episodeKey))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS podcast_downloads (" +
                        "episodeKey TEXT NOT NULL, " +
                        "showId TEXT NOT NULL, " +
                        "showTitle TEXT NOT NULL, " +
                        "showArtworkUrl TEXT NOT NULL, " +
                        "episodeId TEXT NOT NULL, " +
                        "episodeTitle TEXT NOT NULL, " +
                        "audioUrl TEXT NOT NULL, " +
                        "artworkUrl TEXT NOT NULL, " +
                        "durationSec INTEGER NOT NULL, " +
                        "localPath TEXT NOT NULL, " +
                        "sizeBytes INTEGER NOT NULL, " +
                        "downloadedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(episodeKey))"
                )
            }
        }

        /** Non-destructive v5 -> v6 migration adding Not Interested / Hidden Songs (Issue 39). */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS music_hidden_tracks (" +
                        "trackKey TEXT NOT NULL PRIMARY KEY, " +
                        "source TEXT NOT NULL, " +
                        "rawId TEXT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "artist TEXT NOT NULL, " +
                        "album TEXT NOT NULL, " +
                        "artworkUrl TEXT NOT NULL, " +
                        "durationSec INTEGER NOT NULL, " +
                        "recordingKey TEXT NOT NULL, " +
                        "hiddenAt INTEGER NOT NULL)"
                )
            }
        }

        fun getDatabase(context: Context): MovieDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE?.let { return@synchronized it }
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    MovieDatabase::class.java,
                    "moviebox_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
