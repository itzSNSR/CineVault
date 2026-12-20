package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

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

private fun normalizeHistoryProvider(provider: String): String = when (provider.lowercase()) {
    "anifam" -> "anifam"
    "castle" -> "castle"
    "moviebox" -> "moviebox"
    else -> "moviebox"
}

private fun stripProviderPrefix(subjectId: String): String =
    subjectId.removePrefix("moviebox_").removePrefix("anifam_").removePrefix("castle_")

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

val HistoryEntity.resumePosition: Long
    get() = seeTime.takeIf { it > 0 && (totalTime <= 0 || totalTime - it > minOf(10_000L, totalTime / 20)) } ?: 0L

/** Provider that owns a history row. Namespaced keys are authoritative. */
val HistoryEntity.historyProvider: String get() = when {
    id.startsWith("castle_") -> "castle"
    id.startsWith("anifam_") -> "anifam"
    id.startsWith("moviebox_") -> "moviebox"
    subjectId.startsWith("castle_") -> "castle"
    subjectId.startsWith("anifam_") -> "anifam"
    else -> "moviebox"
}

/** Namespaced history keys are authoritative. Older unprefixed movie rows remain readable. */
val HistoryEntity.aniFamHistory: Boolean get() = historyProvider == "anifam"
val HistoryEntity.castleHistory: Boolean get() = historyProvider == "castle"
val HistoryEntity.titleKey: String get() = historyKey(historyProvider, subjectId, 0, 0)
