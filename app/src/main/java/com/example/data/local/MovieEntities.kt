package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Watch Later table (existing table name preserved for zero-loss migration). */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val id: String,
    val name: String,
    val poster: String,
    val isTvShow: Boolean,
    val rating: String? = null,
    val year: String? = null,
    val addedAt: Long = System.currentTimeMillis()
)

/** Independent heart Favorites table (added in Room v3). */
@Entity(tableName = "user_favorites")
data class HeartFavoriteEntity(
    @PrimaryKey val id: String, // namespaced: moviebox_<raw>, anifam_<raw>, castle_<raw>
    val provider: String,       // "moviebox", "anifam", "castle"
    val rawId: String,
    val name: String,
    val poster: String,
    val isTvShow: Boolean,
    val rating: String? = null,
    val year: String? = null,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "watch_history")
data class HistoryEntity(
    @PrimaryKey val id: String, // format: subjectId or subjectId_S{season}_E{episode}
    val subjectId: String,
    val name: String,
    val poster: String,
    val isTvShow: Boolean,
    val season: Int,
    val episode: Int,
    val seeTime: Long,      // Playback progress position in ms
    val totalTime: Long,    // Total media duration in ms
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "recent_search", primaryKeys = ["source", "normalized"])
data class RecentSearch(val source: String, val normalized: String, val term: String, val searchedAt: Long)

@Entity(tableName = "favorite_channel")
data class FavoriteChannel(@PrimaryKey val channelKey: String, val country: String, val name: String)

fun normalizeHistoryProvider(provider: String): String = when (provider.lowercase()) {
    "anifam" -> "anifam"
    "castle" -> "castle"
    "moviebox" -> "moviebox"
    else -> "moviebox"
}

fun stripProviderPrefix(subjectId: String): String =
    subjectId.removePrefix("moviebox_").removePrefix("mb_").removePrefix("anifam_").removePrefix("castle_")

fun providerFromSubjectId(id: String, fallback: String = "moviebox"): String = when {
    id.startsWith("castle_") -> "castle"
    id.startsWith("anifam_") -> "anifam"
    id.startsWith("moviebox_") || id.startsWith("mb_") -> "moviebox"
    else -> normalizeHistoryProvider(fallback)
}

fun namespacedSubjectId(provider: String, rawOrPrefixedId: String): String {
    val norm = normalizeHistoryProvider(provider)
    val raw = stripProviderPrefix(rawOrPrefixedId)
    return "${norm}_$raw"
}

/** Provider-scoped ID suitable for passing into MovieRepository (MovieBox uses raw or mb_ when cross-provider). */
fun subjectIdForProvider(provider: String, rawOrPrefixedId: String, activeProvider: String): String {
    val norm = normalizeHistoryProvider(provider)
    val raw = stripProviderPrefix(rawOrPrefixedId)
    return when (norm) {
        "anifam" -> "anifam_$raw"
        "castle" -> "castle_$raw"
        else -> if (activeProvider != "moviebox") "mb_$raw" else raw
    }
}

/** Provider-scoped history key. Existing MovieBox and AniFam keys stay byte-identical. */
fun historyKey(provider: String, subjectId: String, season: Int, episode: Int): String {
    val prefix = normalizeHistoryProvider(provider)
    val raw = stripProviderPrefix(subjectId)
    val suffix = if (episode > 0) "_S${season}_E${episode}" else ""
    return "${prefix}_$raw$suffix"
}

fun historyKey(aniFam: Boolean, subjectId: String, season: Int, episode: Int): String {
    return historyKey(if (aniFam) "anifam" else "moviebox", subjectId, season, episode)
}

val FavoriteEntity.savedProvider: String get() = providerFromSubjectId(id, "moviebox")
val FavoriteEntity.rawContentId: String get() = stripProviderPrefix(id)

val HistoryEntity.resumePosition: Long
    get() = seeTime.takeIf { it > 0 && (totalTime <= 0 || totalTime - it > minOf(10_000L, totalTime / 20)) } ?: 0L

/** Provider that owns a history row. Namespaced keys are authoritative. */
val HistoryEntity.historyProvider: String get() = when {
    id.startsWith("castle_") -> "castle"
    id.startsWith("anifam_") -> "anifam"
    id.startsWith("moviebox_") -> "moviebox"
    subjectId.startsWith("castle_") -> "castle"
    subjectId.startsWith("anifam_") -> "anifam"
    subjectId.startsWith("mb_") -> "moviebox"
    else -> "moviebox"
}

/** Namespaced history keys are authoritative. Older unprefixed movie rows remain readable. */
val HistoryEntity.aniFamHistory: Boolean get() = historyProvider == "anifam"
val HistoryEntity.castleHistory: Boolean get() = historyProvider == "castle"
val HistoryEntity.titleKey: String get() = historyKey(historyProvider, subjectId, 0, 0)
