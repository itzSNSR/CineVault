package com.example.util

import com.example.data.model.MovieSubject
import com.example.data.repository.MovieRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

enum class LatestAvailability(val label: String?) {
    RELEASED("Released"),
    COMING_SOON("Coming soon"),
    UNKNOWN(null)
}

private data class CachedAvailability(
    val status: LatestAvailability,
    val checkedAtMs: Long
)

/**
 * Lightweight cached availability resolver used strictly inside the "Latest"
 * (original "Coming Soon") Home section.
 *
 * Uses existing authorized provider metadata calls with bounded concurrency.
 * Never streams or downloads media bytes and never blocks initial Home rendering.
 * Audio labels alone are never treated as proof that playback is available.
 */
object LatestAvailabilityChecker {
    private const val TTL_MS = 30L * 60L * 1000L // 30 minutes
    private val cache = ConcurrentHashMap<String, CachedAvailability>()
    private val semaphore = Semaphore(2)

    fun getCached(provider: String, subjectId: String): LatestAvailability? {
        val entry = cache["$provider:$subjectId"] ?: return null
        if (System.currentTimeMillis() - entry.checkedAtMs > TTL_MS) return null
        return entry.status
    }

    suspend fun check(
        provider: String,
        movie: MovieSubject,
        repository: MovieRepository
    ): LatestAvailability = withContext(Dispatchers.IO) {
        getCached(provider, movie.id)?.let { return@withContext it }
        semaphore.withPermit {
            getCached(provider, movie.id)?.let { return@withPermit it }
            val result = runCatching { resolveInternal(provider, movie, repository) }
                .getOrDefault(LatestAvailability.UNKNOWN)
            cache["$provider:${movie.id}"] = CachedAvailability(result, System.currentTimeMillis())
            result
        }
    }

    private suspend fun resolveInternal(
        provider: String,
        movie: MovieSubject,
        repository: MovieRepository
    ): LatestAvailability {
        val detail = repository.getDetail(movie.id) ?: return LatestAvailability.UNKNOWN
        val yearInt = detail.year?.filter(Char::isDigit)?.take(4)?.toIntOrNull()
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)

        if (detail.isTvShow) {
            val firstSeason = detail.seasonList.firstOrNull { it.episodeList.isNotEmpty() }?.season ?: 1
            val episodes = runCatching { repository.getEpisodes(detail.id, firstSeason) }.getOrDefault(emptyList())
            if (episodes.isEmpty()) {
                return if (yearInt != null && yearInt > currentYear) LatestAvailability.COMING_SOON
                else LatestAvailability.UNKNOWN
            }
            val firstEp = episodes.first()
            val playInfo = runCatching {
                repository.getPlayInfo(
                    subjectId = detail.id,
                    season = firstEp.seasonNumber,
                    episode = firstEp.episodeNumber,
                    quality = "720p",
                    resourceId = null,
                    aniFam = provider == "anifam"
                )
            }.getOrNull()
            return when {
                playInfo != null && playInfo.streamList.any { it.url.isNotBlank() } -> LatestAvailability.RELEASED
                yearInt != null && yearInt > currentYear -> LatestAvailability.COMING_SOON
                else -> LatestAvailability.UNKNOWN
            }
        } else {
            val playInfo = runCatching {
                repository.getPlayInfo(
                    subjectId = detail.id,
                    season = 0,
                    episode = 0,
                    quality = "720p",
                    resourceId = null,
                    aniFam = provider == "anifam"
                )
            }.getOrNull()
            return when {
                playInfo != null && playInfo.streamList.any { it.url.isNotBlank() } -> LatestAvailability.RELEASED
                yearInt != null && yearInt > currentYear -> LatestAvailability.COMING_SOON
                else -> LatestAvailability.UNKNOWN
            }
        }
    }

    /** Pure helper useful for unit tests without network calls. */
    fun interpret(hasValidStream: Boolean?, isFutureReleaseYear: Boolean): LatestAvailability = when {
        hasValidStream == true -> LatestAvailability.RELEASED
        hasValidStream == false && isFutureReleaseYear -> LatestAvailability.COMING_SOON
        else -> LatestAvailability.UNKNOWN
    }

    fun clearCache() {
        cache.clear()
    }
}
