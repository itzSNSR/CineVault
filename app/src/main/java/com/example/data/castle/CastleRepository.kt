package com.example.data.castle

import android.content.Context
import com.example.data.model.CastMember
import com.example.data.model.CategorySection
import com.example.data.model.Episode
import com.example.data.model.EpisodeInfo
import com.example.data.model.MovieSearchResult
import com.example.data.model.MovieSubject
import com.example.data.model.PlayInfo
import com.example.data.model.ResourceDetector
import com.example.data.model.SeasonInfo
import com.example.data.model.StreamItem
import com.example.data.model.SubtitleItem
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Independent CASTLE provider repository.
 *
 * Live metadata and playback come from [CastleLiveProvider] (the working
 * CASTLE service carried over from the owner's previous app). The bundled
 * fixture catalog stays as an offline fallback so the provider always has
 * content, and so the provider can be tested without network access.
 *
 * All ids are namespaced with the `castle_` prefix, caches live in memory and
 * in a dedicated `castle_cache` folder, and every failure is contained here so
 * other providers are never affected.
 */
class CastleRepository(
    context: Context? = null,
    dataSource: CastleDataSource? = null,
    liveProvider: CastleLiveProvider? = null,
    liveEnabled: Boolean = CastleProviderConfig.LIVE_ENABLED
) {
    private val appContext: Context? = context?.applicationContext
    private val fixtureSource: CastleDataSource? =
        dataSource ?: appContext?.let { CastleFixtureDataSource(it) }
    private val live: CastleLiveProvider? =
        if (liveEnabled) (liveProvider ?: CastleNetworkLiveProvider) else null

    private val detailCache = ConcurrentHashMap<String, MovieSubject>()
    private val episodeCache = ConcurrentHashMap<String, List<Episode>>()
    private val playCache = ConcurrentHashMap<String, PlayInfo>()
    private val searchCache = ConcurrentHashMap<String, MovieSearchResult>()

    @Volatile private var catalog: CastleCatalog? = null

    /** Last provider error, shown only inside the CASTLE provider UI. */
    @Volatile var lastError: String? = null
        private set

    fun clearCache() {
        detailCache.clear()
        episodeCache.clear()
        playCache.clear()
        searchCache.clear()
        catalog = null
        lastError = null
        CastleNetworkClient.clearCache()
    }

    // ------------------------------------------------------------------
    // Catalog loading and provider-specific disk cache (fixtures)
    // ------------------------------------------------------------------

    @Synchronized
    private fun ensureCatalog(): CastleCatalog? {
        catalog?.let { return it }
        val source = fixtureSource
        if (source == null) {
            if (lastError == null) lastError = "CASTLE data source is not configured"
            return null
        }
        val raw = try {
            source.loadCatalog()
        } catch (e: Exception) {
            if (lastError == null) lastError = e.message ?: "CASTLE is unavailable right now"
            readDiskCache()
        }
        if (raw == null) {
            if (lastError == null) lastError = "CASTLE is unavailable right now"
            return null
        }
        return try {
            val parsed = CastleCatalogParser.parse(raw)
            catalog = parsed
            writeDiskCache(raw)
            parsed
        } catch (e: Exception) {
            if (lastError == null) lastError = e.message ?: "CASTLE catalog could not be read"
            val cached = readDiskCache()
            if (cached != null && cached != raw) {
                val parsed = runCatching { CastleCatalogParser.parse(cached) }.getOrNull()
                if (parsed != null) {
                    catalog = parsed
                    return parsed
                }
            }
            null
        }
    }

    private fun cacheDir(): File? {
        val ctx = appContext ?: return null
        return File(ctx.cacheDir, "castle_cache").apply { if (!exists()) mkdirs() }
    }

    private fun writeDiskCache(raw: String) {
        val dir = cacheDir() ?: return
        try {
            File(dir, "catalog.json").writeText(raw)
        } catch (_: Exception) {
        }
    }

    private fun readDiskCache(): String? {
        val dir = cacheDir() ?: return null
        try {
            val file = File(dir, "catalog.json")
            if (file.isFile && file.length() > 0) return file.readText()
        } catch (_: Exception) {
        }
        return null
    }

    // ------------------------------------------------------------------
    // Mapping helpers (fixtures)
    // ------------------------------------------------------------------

    private fun rawId(subjectId: String): String = subjectId.removePrefix(PREFIX)

    private fun namespacedId(subjectId: String): String =
        if (subjectId.startsWith(PREFIX)) subjectId else "$PREFIX$subjectId"

    private fun mapSubject(subject: CastleSubject): MovieSubject {
        val seasons = subject.seasons.map { season ->
            SeasonInfo(
                season = season.number,
                episodeList = season.episodes.map { ep ->
                    EpisodeInfo(
                        episode = ep.number,
                        title = ep.title.ifBlank { "Episode ${ep.number}" },
                        duration = ep.duration,
                        stillPath = ep.still
                    )
                }
            )
        }
        return MovieSubject(
            id = "$PREFIX${subject.id}",
            name = subject.title,
            poster = "",
            backdrop = null,
            description = subject.description,
            rating = subject.rating,
            year = subject.year,
            genres = subject.genres,
            isTvShow = subject.isSeries,
            totalSeasons = if (seasons.isNotEmpty()) seasons.size else 1,
            duration = subject.duration,
            cast = subject.cast.map { CastMember(name = it.name, role = it.role) },
            dubs = subject.audio,
            seasonList = seasons,
            resourceDetectors = subject.audio.map { ResourceDetector(resourceId = it.lowercase(Locale.ROOT), name = it) },
            averageHue = subject.tint
        )
    }

    private fun mapSection(title: String, subjects: List<CastleSubject>): CategorySection {
        return CategorySection(
            title = title,
            type = "CASTLE_SECTION",
            items = subjects.map { mapSubject(it) },
            deepLink = "castle://section"
        )
    }

    private fun bannerSection(subjects: List<CastleSubject>): CategorySection? {
        if (subjects.isEmpty()) return null
        return CategorySection(
            title = "Banner",
            type = "BANNER",
            items = subjects.take(5).map { mapSubject(it) }
        )
    }

    private fun orderedSubjects(cat: CastleCatalog): List<CastleSubject> {
        val seen = LinkedHashSet<String>()
        cat.sections.forEach { sec -> sec.itemIds.forEach { seen.add(it) } }
        seen.addAll(cat.subjects.keys)
        return seen.mapNotNull { cat.subjects[it] }
    }

    // ---- fixture queries (synchronous) ----

    private fun fixtureTrending(): List<MovieSubject> {
        val cat = ensureCatalog() ?: return emptyList()
        if (cat.sections.isNotEmpty()) {
            val first = cat.sections.first()
            val items = first.itemIds.mapNotNull { cat.subjects[it] }
            if (items.isNotEmpty()) return items.map { mapSubject(it) }
        }
        return orderedSubjects(cat).take(12).map { mapSubject(it) }
    }

    private fun fixtureHomeSections(): List<CategorySection> {
        val cat = ensureCatalog() ?: return emptyList()
        val sections = mutableListOf<CategorySection>()
        val all = orderedSubjects(cat)
        val banner = bannerSection(all.filter { !it.tint.isNullOrBlank() }.ifEmpty { all })
        if (banner != null) sections.add(banner)
        cat.sections.forEach { sec ->
            val items = sec.itemIds.mapNotNull { cat.subjects[it] }
            if (items.isNotEmpty()) sections.add(mapSection(sec.title, items))
        }
        return sections
    }

    private fun fixtureCategoryList(categoryId: Int): List<MovieSubject> {
        val cat = ensureCatalog() ?: return emptyList()
        val all = orderedSubjects(cat)
        return when {
            categoryId == CATEGORY_HOME -> all.take(20).map { mapSubject(it) }
            categoryId == CATEGORY_MOVIES -> all.filter { !it.isSeries }.map { mapSubject(it) }
            categoryId == CATEGORY_SERIES -> all.filter { it.isSeries }.map { mapSubject(it) }
            else -> {
                val genre = genreForCategory(categoryId) ?: return emptyList()
                all.filter { subject -> subject.genres.any { it.equals(genre, ignoreCase = true) } }
                    .map { mapSubject(it) }
            }
        }
    }

    private fun fixtureCategorySections(categoryId: Int): List<CategorySection> {
        val cat = ensureCatalog() ?: return emptyList()
        val all = orderedSubjects(cat)
        if (categoryId == CATEGORY_HOME) return fixtureHomeSections()
        if (categoryId == CATEGORY_MOVIES || categoryId == CATEGORY_SERIES) {
            val wantSeries = categoryId == CATEGORY_SERIES
            val filtered = all.filter { it.isSeries == wantSeries }
            if (filtered.isEmpty()) return emptyList()
            val sections = mutableListOf<CategorySection>()
            bannerSection(filtered)?.let { sections.add(it) }
            val label = if (wantSeries) "Series" else "Movies"
            sections.add(mapSection("Popular $label on CASTLE", filtered))
            cat.sections.forEach { sec ->
                val items = sec.itemIds.mapNotNull { cat.subjects[it] }.filter { it.isSeries == wantSeries }
                if (items.isNotEmpty()) sections.add(mapSection(sec.title, items))
            }
            return sections.distinctBy { it.title }
        }
        val genre = genreForCategory(categoryId) ?: return emptyList()
        val filtered = all.filter { subject -> subject.genres.any { it.equals(genre, ignoreCase = true) } }
        if (filtered.isEmpty()) return emptyList()
        val sections = mutableListOf<CategorySection>()
        bannerSection(filtered)?.let { sections.add(it) }
        sections.add(mapSection(genre, filtered))
        return sections
    }

    private fun fixtureDetail(subjectId: String): MovieSubject? {
        val key = rawId(subjectId)
        detailCache[subjectId]?.let { return it }
        detailCache[key]?.let { return it }
        val cat = ensureCatalog() ?: return null
        val subject = cat.subjects[key] ?: return null
        val mapped = mapSubject(subject)
        detailCache[subjectId] = mapped
        detailCache[key] = mapped
        detailCache[mapped.id] = mapped
        return mapped
    }

    private fun fixtureEpisodes(subjectId: String, season: Int): List<Episode> {
        val key = rawId(subjectId)
        val cacheKey = "fx:$key:$season"
        episodeCache[cacheKey]?.let { return it }
        val cat = ensureCatalog() ?: return emptyList()
        val subject = cat.subjects[key] ?: return emptyList()
        val seasonData = subject.seasons.firstOrNull { it.number == season } ?: return emptyList()
        val episodes = seasonData.episodes.map { ep ->
            Episode(
                episodeId = "${PREFIX}${subject.id}_S${season}_E${ep.number}",
                title = ep.title.ifBlank { "Episode ${ep.number}" },
                episodeNumber = ep.number,
                seasonNumber = season,
                duration = ep.duration.ifBlank { subject.duration ?: "" },
                stillPath = ep.still
            )
        }
        episodeCache[cacheKey] = episodes
        return episodes
    }

    private fun fixturePlayInfo(subjectId: String, season: Int, episode: Int, resourceId: String?): PlayInfo {
        val key = rawId(subjectId)
        val cacheKey = "fx:$key:$season:$episode:${resourceId.orEmpty()}"
        playCache[cacheKey]?.let { return it }
        val cat = ensureCatalog() ?: return PlayInfo()
        val subject = cat.subjects[key] ?: return PlayInfo()
        val playback: CastlePlayback? = if (subject.isSeries) {
            val seasonData = subject.seasons.firstOrNull { it.number == season }
                ?: subject.seasons.firstOrNull()
            val ep = seasonData?.episodes?.firstOrNull { it.number == episode }
                ?: seasonData?.episodes?.firstOrNull()
            ep?.playback ?: subject.playback
        } else {
            subject.playback
        }
        if (playback == null || playback.streams.isEmpty()) return PlayInfo()
        val streams = playback.streams.map { stream ->
            StreamItem(quality = stream.quality, url = stream.url, size = stream.size)
        }
        val subtitles = playback.subtitles.map { sub ->
            SubtitleItem(language = sub.language, url = sub.url, format = sub.format)
        }
        val info = PlayInfo(streamList = streams, subTitleList = subtitles)
        playCache[cacheKey] = info
        return info
    }

    private fun fixtureSearch(query: String): List<MovieSubject> {
        val cat = ensureCatalog() ?: return emptyList()
        val needle = query.trim().lowercase(Locale.ROOT)
        val tokens = needle.split(Regex("\\s+")).filter { it.isNotBlank() }
        return orderedSubjects(cat).filter { subject ->
            val haystack = buildString {
                append(subject.title.lowercase(Locale.ROOT))
                append(' ')
                append(subject.genres.joinToString(" ").lowercase(Locale.ROOT))
                append(' ')
                append((subject.year ?: "").lowercase(Locale.ROOT))
            }
            haystack.contains(needle) || tokens.all { haystack.contains(it) }
        }.map { mapSubject(it) }
    }

    // ------------------------------------------------------------------
    // Public provider API (live first, fixtures as offline fallback)
    // ------------------------------------------------------------------

    suspend fun getTrending(page: Int = 1): List<MovieSubject> {
        val liveClient = live
        if (liveClient != null) {
            try {
                val result = liveClient.getTrending(page)
                if (result.isNotEmpty()) {
                    lastError = null
                    return result
                }
            } catch (e: Exception) {
                lastError = e.message ?: "CASTLE is unavailable right now"
            }
        }
        if (page != 1) return emptyList()
        val fallback = fixtureTrending()
        if (fallback.isNotEmpty()) return fallback
        if (lastError == null) lastError = "CASTLE has no content available"
        return emptyList()
    }

    suspend fun getHomeSections(page: Int = 1): List<CategorySection> {
        val liveClient = live
        if (liveClient != null) {
            try {
                val result = liveClient.getHomeSections(page)
                if (result.isNotEmpty()) {
                    lastError = null
                    return result
                }
            } catch (e: Exception) {
                lastError = e.message ?: "CASTLE is unavailable right now"
            }
        }
        if (page != 1) return emptyList()
        return fixtureHomeSections()
    }

    suspend fun getCategorySections(categoryId: Int, page: Int = 1): List<CategorySection> {
        val liveClient = live
        if (liveClient != null) {
            try {
                val result: List<CategorySection> = when {
                    categoryId == CATEGORY_HOME || categoryId == CATEGORY_MOVIES || categoryId == CATEGORY_SERIES ->
                        liveClient.getCategorySections(categoryId, page)
                    else -> liveGenreSections(liveClient, categoryId, page)
                }
                if (result.isNotEmpty()) {
                    lastError = null
                    return result
                }
                // Healthy empty response for a genre means no titles in that genre.
                if (categoryId >= 10) return emptyList()
            } catch (e: Exception) {
                lastError = e.message ?: "CASTLE is unavailable right now"
            }
        }
        if (page != 1) return emptyList()
        return fixtureCategorySections(categoryId)
    }

    suspend fun getCategoryList(categoryId: Int, page: Int = 1): List<MovieSubject> {
        val liveClient = live
        if (liveClient != null) {
            try {
                val result: List<MovieSubject> = if (categoryId == CATEGORY_HOME || categoryId == CATEGORY_MOVIES || categoryId == CATEGORY_SERIES) {
                    liveClient.getCategoryList(categoryId, page, 50)
                } else {
                    liveGenreList(liveClient, categoryId, page)
                }
                if (result.isNotEmpty()) {
                    lastError = null
                    return result
                }
                if (categoryId >= 10) return emptyList()
            } catch (e: Exception) {
                lastError = e.message ?: "CASTLE is unavailable right now"
            }
        }
        if (page != 1) return emptyList()
        return fixtureCategoryList(categoryId)
    }

    private suspend fun liveGenreList(liveClient: CastleLiveProvider, categoryId: Int, page: Int): List<MovieSubject> {
        val genre = genreForCategory(categoryId) ?: return emptyList()
        val pool = liveClient.getCategoryList(0, 1, 100)
        val filtered = pool.filter { subject -> subject.genres.any { it.equals(genre, ignoreCase = true) } }
        return if (page == 1) filtered else emptyList()
    }

    private suspend fun liveGenreSections(liveClient: CastleLiveProvider, categoryId: Int, page: Int): List<CategorySection> {
        val genre = genreForCategory(categoryId) ?: return emptyList()
        val filtered = liveGenreList(liveClient, categoryId, page)
        if (filtered.isEmpty()) return emptyList()
        val sections = mutableListOf<CategorySection>()
        sections.add(CategorySection(title = "Banner", type = "BANNER", items = filtered.take(6)))
        sections.add(CategorySection(title = genre, type = "CASTLE_SECTION", items = filtered))
        return sections
    }

    suspend fun search(query: String, page: Int = 1): MovieSearchResult {
        val clean = query.trim()
        if (clean.isBlank()) return MovieSearchResult(emptyList(), page, hasMore = false, failed = false)
        val cacheKey = "$clean|$page".lowercase(Locale.ROOT)
        searchCache[cacheKey]?.let { return it }
        val liveClient = live
        var liveFailed = false
        if (liveClient != null) {
            try {
                val matches = liveClient.search(clean, page)
                lastError = null
                val result = MovieSearchResult(
                    items = matches,
                    page = page,
                    hasMore = matches.size >= SEARCH_PAGE_SIZE,
                    failed = false
                )
                if (matches.isNotEmpty()) searchCache[cacheKey] = result
                return result
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                liveFailed = true
                lastError = e.message ?: "CASTLE is unavailable right now"
            }
        }
        if (page > 1) return MovieSearchResult(emptyList(), page, hasMore = false, failed = liveFailed)
        val matches = fixtureSearch(clean)
        if (matches.isNotEmpty()) lastError = null
        val result = MovieSearchResult(
            items = matches,
            page = page,
            hasMore = false,
            failed = matches.isEmpty() && (liveFailed || lastError != null)
        )
        if (matches.isNotEmpty()) searchCache[cacheKey] = result
        return result
    }

    suspend fun getSearchSuggestions(query: String?): List<String> {
        val clean = query?.trim().orEmpty()
        val liveClient = live
        if (liveClient != null) {
            try {
                val titles = if (clean.isBlank()) {
                    liveClient.getTrending(1).map { it.name }.distinct().take(10)
                } else {
                    val key = "$clean|1".lowercase(Locale.ROOT)
                    val cachedItems = searchCache[key]?.items
                    val source = cachedItems ?: liveClient.search(clean, 1)
                    source.map { it.name }.distinct().take(8)
                }
                lastError = null
                return titles
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e.message ?: "CASTLE is unavailable right now"
            }
        }
        val cat = ensureCatalog() ?: return emptyList()
        val all = orderedSubjects(cat)
        if (clean.isBlank()) return all.map { it.title }.take(10)
        val needle = clean.lowercase(Locale.ROOT)
        return all.filter { it.title.lowercase(Locale.ROOT).contains(needle) }
            .map { it.title }
            .take(8)
    }

    suspend fun getDetail(subjectId: String): MovieSubject? {
        val liveClient = live
        if (liveClient != null) {
            try {
                val liveDetail = liveClient.getDetail(subjectId)
                if (liveDetail != null) {
                    lastError = null
                    val id = namespacedId(liveDetail.id)
                    val namespaced = if (liveDetail.id == id) liveDetail else liveDetail.copy(id = id)
                    detailCache[subjectId] = namespaced
                    detailCache[id] = namespaced
                    return namespaced
                }
            } catch (e: Exception) {
                lastError = e.message ?: "CASTLE is unavailable right now"
            }
        }
        val fixture = fixtureDetail(subjectId)
        if (fixture != null) return fixture
        if (lastError == null) lastError = "CASTLE title is not available"
        return null
    }

    suspend fun getEpisodes(subjectId: String, season: Int): List<Episode> {
        val liveClient = live
        if (liveClient != null) {
            try {
                val episodes = liveClient.getEpisodes(subjectId, season)
                if (episodes.isNotEmpty()) {
                    lastError = null
                    return episodes
                }
            } catch (e: Exception) {
                lastError = e.message ?: "CASTLE is unavailable right now"
            }
        }
        return fixtureEpisodes(subjectId, season)
    }

    suspend fun getRecommendations(subjectId: String): List<MovieSubject> {
        val liveClient = live
        if (liveClient != null) {
            try {
                val result = liveClient.getRecommendations(subjectId)
                if (result.isNotEmpty()) {
                    lastError = null
                    return result
                }
            } catch (e: Exception) {
                lastError = e.message ?: "CASTLE is unavailable right now"
            }
        }
        val cat = ensureCatalog() ?: return emptyList()
        val key = rawId(subjectId)
        val current = cat.subjects[key] ?: return emptyList()
        val genres = current.genres.map { it.lowercase(Locale.ROOT) }.toSet()
        return orderedSubjects(cat)
            .filter { it.id != key }
            .sortedByDescending { other ->
                other.genres.count { it.lowercase(Locale.ROOT) in genres }
            }
            .take(10)
            .map { mapSubject(it) }
    }

    suspend fun getPlayInfo(subjectId: String, season: Int, episode: Int, resourceId: String? = null): PlayInfo {
        val liveClient = live
        if (liveClient != null) {
            try {
                val info = liveClient.getPlayInfo(subjectId, season, episode, resourceId)
                if (info.streamList.isNotEmpty()) {
                    lastError = null
                    return info
                }
            } catch (e: Exception) {
                lastError = e.message ?: "CASTLE is unavailable right now"
            }
        }
        // Fixtures have no per-language source. Never substitute one for a failed live dub.
        if (liveClient != null && !resourceId.isNullOrBlank()) return PlayInfo()
        val fallback = fixturePlayInfo(subjectId, season, episode, resourceId)
        if (fallback.streamList.isNotEmpty()) return fallback
        if (lastError == null) lastError = "CASTLE has no playable stream for this selection"
        return PlayInfo()
    }

    companion object {
        const val PREFIX = "castle_"
        const val CATEGORY_HOME = 0
        const val CATEGORY_SERIES = 1
        const val CATEGORY_MOVIES = 2
        private const val SEARCH_PAGE_SIZE = 30

        /** Extra CASTLE category ids backed by fixture genres. */
        val genreCategories: List<Pair<Int, String>> = listOf(
            10 to "Action",
            11 to "Sci-Fi",
            12 to "Drama",
            13 to "Comedy",
            14 to "Thriller",
            15 to "Fantasy",
            16 to "Adventure",
            17 to "Animation"
        )

        fun genreForCategory(categoryId: Int): String? =
            genreCategories.firstOrNull { it.first == categoryId }?.second

        fun isCastleSubject(subjectId: String): Boolean = subjectId.startsWith(PREFIX)
    }
}
