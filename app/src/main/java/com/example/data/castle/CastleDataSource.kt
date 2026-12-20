package com.example.data.castle

import android.content.Context
import com.example.data.model.CategorySection
import com.example.data.model.Episode
import com.example.data.model.MovieSearchResult
import com.example.data.model.MovieSubject
import com.example.data.model.PlayInfo

/**
 * Source of local CASTLE catalog fixtures. Bundled data is used by unit tests
 * and as an offline fallback when the live service cannot be reached.
 */
interface CastleDataSource {
    val name: String
    /** Returns the raw catalog JSON or throws [CastleUnavailableException]. */
    fun loadCatalog(): String
}

/** Bundled local fixtures used as an offline fallback. */
class CastleFixtureDataSource(private val context: Context) : CastleDataSource {
    override val name: String = "bundled-fixtures"

    override fun loadCatalog(): String {
        return try {
            context.assets.open(CATALOG_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            throw CastleUnavailableException("CASTLE fixture catalog is missing")
        }
    }

    companion object {
        const val CATALOG_ASSET = "castle/catalog.json"
    }
}

/**
 * Provider configuration for the CASTLE module.
 *
 * The live metadata and playback endpoints carried over from the owner's
 * previous CASTLE integration are enabled. If the service cannot be reached,
 * the repository falls back to the bundled fixture catalog so the provider
 * still shows content while offline.
 */
object CastleProviderConfig {
    const val LIVE_ENABLED: Boolean = true
    const val FIXTURE_FALLBACK_ENABLED: Boolean = true
}

/**
 * Abstraction over the live CASTLE service so the repository can be wired to
 * the real network client in production and to a fake in unit tests.
 */
interface CastleLiveProvider {
    suspend fun getTrending(page: Int): List<MovieSubject>
    suspend fun getHomeSections(page: Int): List<CategorySection>
    suspend fun getCategorySections(categoryId: Int, page: Int): List<CategorySection>
    suspend fun getCategoryList(categoryId: Int, page: Int, size: Int): List<MovieSubject>
    suspend fun getRecommendations(subjectId: String): List<MovieSubject>
    suspend fun search(query: String, page: Int): List<MovieSubject>
    suspend fun getDetail(subjectId: String): MovieSubject?
    suspend fun getEpisodes(subjectId: String, season: Int): List<Episode>
    suspend fun getPlayInfo(subjectId: String, season: Int, episode: Int, resourceId: String?): PlayInfo
}

/** Live provider backed by [CastleNetworkClient]. */
object CastleNetworkLiveProvider : CastleLiveProvider {
    override suspend fun getTrending(page: Int): List<MovieSubject> =
        CastleNetworkClient.getTrending(page)

    override suspend fun getHomeSections(page: Int): List<CategorySection> =
        CastleNetworkClient.getHomeSections(page)

    override suspend fun getCategorySections(categoryId: Int, page: Int): List<CategorySection> =
        CastleNetworkClient.getCategorySections(categoryId, page)

    override suspend fun getCategoryList(categoryId: Int, page: Int, size: Int): List<MovieSubject> =
        CastleNetworkClient.getCategoryList(categoryId, page, size)

    override suspend fun getRecommendations(subjectId: String): List<MovieSubject> =
        CastleNetworkClient.getRecommendations(subjectId)

    override suspend fun search(query: String, page: Int): List<MovieSubject> =
        CastleNetworkClient.search(query, page)

    override suspend fun getDetail(subjectId: String): MovieSubject? =
        CastleNetworkClient.getDetail(subjectId)

    override suspend fun getEpisodes(subjectId: String, season: Int): List<Episode> =
        CastleNetworkClient.getEpisodes(subjectId, season)

    override suspend fun getPlayInfo(
        subjectId: String,
        season: Int,
        episode: Int,
        resourceId: String?
    ): PlayInfo = CastleNetworkClient.getPlayInfo(
        movieId = subjectId,
        episodeNumber = episode,
        seasonNumber = season,
        resourceId = resourceId
    )
}
