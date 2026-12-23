package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MovieDao {
    // Watch Later ("favorites" table kept intact for zero data loss)
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun getAllFavorites(): Flow<List<FavoriteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE id = :id")
    suspend fun deleteFavoriteById(id: String)

    @Query("DELETE FROM favorites")
    suspend fun deleteAllFavorites()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorites(favorites: List<FavoriteEntity>)

    @androidx.room.Transaction
    suspend fun syncFavorites(favorites: List<FavoriteEntity>) {
        deleteAllFavorites()
        insertFavorites(favorites)
    }

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE id = :id LIMIT 1)")
    fun isFavorite(id: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE id = :id LIMIT 1)")
    suspend fun isFavoriteDirect(id: String): Boolean

    // Independent Heart Favorites (Room v3)
    @Query("SELECT * FROM user_favorites ORDER BY addedAt DESC")
    fun getAllHeartFavorites(): Flow<List<HeartFavoriteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHeartFavorite(favorite: HeartFavoriteEntity)

    @Query("DELETE FROM user_favorites WHERE id = :id")
    suspend fun deleteHeartFavoriteById(id: String)

    @Query("SELECT EXISTS(SELECT 1 FROM user_favorites WHERE id = :id LIMIT 1)")
    fun isHeartFavorite(id: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM user_favorites WHERE id = :id LIMIT 1)")
    suspend fun isHeartFavoriteDirect(id: String): Boolean

    @Query("SELECT * FROM watch_history ORDER BY timestamp DESC")
    fun getAllHistory(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM watch_history ORDER BY timestamp DESC")
    suspend fun getAllHistoryDirect(): List<HistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(history: HistoryEntity)

    @Query("DELETE FROM watch_history WHERE id = :id")
    suspend fun deleteHistoryById(id: String)

    @Query("SELECT * FROM watch_history WHERE id = :id LIMIT 1")
    suspend fun getHistoryById(id: String): HistoryEntity?

    @Query("SELECT * FROM recent_search ORDER BY searchedAt DESC")
    fun recentSearches(): Flow<List<RecentSearch>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSearch(search: RecentSearch)

    @Query("DELETE FROM recent_search WHERE source = :source AND normalized = :term")
    suspend fun deleteSearch(source: String, term: String)

    @Query("DELETE FROM recent_search")
    suspend fun clearSearches()

    @Query("SELECT * FROM favorite_channel ORDER BY name")
    fun favoriteChannels(): Flow<List<FavoriteChannel>>

    @Query("SELECT * FROM favorite_channel WHERE country = :country")
    suspend fun favoriteChannelsForCountry(country: String): List<FavoriteChannel>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveChannel(channel: FavoriteChannel)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveChannels(channels: List<FavoriteChannel>)

    @Query("DELETE FROM favorite_channel WHERE channelKey = :key")
    suspend fun removeChannel(key: String)

    @Query("DELETE FROM favorite_channel WHERE channelKey IN (:keys)")
    suspend fun removeChannels(keys: List<String>)
}
