package com.example.ui.viewmodel

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.MovieDatabase
import com.example.data.local.PodcastDownloadEntity
import com.example.data.local.PodcastEpisodeProgressEntity
import com.example.data.local.PodcastFollowEntity
import com.example.data.local.PodcastDao
import com.example.data.model.MusicTrack
import com.example.data.model.PodcastBrowseLanguage
import com.example.data.model.PodcastCatalog
import com.example.data.model.PodcastEpisode
import com.example.data.model.PodcastShow
import com.example.data.network.PodcastCatalogClient
import com.example.music.MusicPlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Free podcasts state holder: discovery, search, category/language browsing,
 * local follows, continue listening, episode playback with speed control, and offline
 * downloads. Playback goes through the shared [MusicPlayerController] in its own podcast
 * context so it never enters the music Auto Queue.
 */
class PodcastViewModel(application: Application) : AndroidViewModel(application) {
    private val appCtx = application.applicationContext
    private val dao: PodcastDao = MovieDatabase.getDatabase(appCtx).podcastDao()

    val follows: StateFlow<List<PodcastFollowEntity>> =
        dao.observeFollows().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val progressList: StateFlow<List<PodcastEpisodeProgressEntity>> =
        dao.observeProgress().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val downloads: StateFlow<List<PodcastDownloadEntity>> =
        dao.observeDownloads().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    var query by mutableStateOf("")
        private set
    var selectedCategory by mutableStateOf("All")
        private set
    var selectedLanguageCode by mutableStateOf(PodcastBrowseLanguage.DEFAULT.code)
        private set
    var shows by mutableStateOf<List<PodcastShow>>(emptyList())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var feedNotice by mutableStateOf<String?>(null)
        private set
    var isProbingFeed by mutableStateOf(false)
        private set

    var selectedShow by mutableStateOf<PodcastShow?>(null)
        private set
    var episodes by mutableStateOf<List<PodcastEpisode>>(emptyList())
        private set
    var isLoadingEpisodes by mutableStateOf(false)
        private set
    var episodeError by mutableStateOf<String?>(null)
        private set

    var downloadingKeys by mutableStateOf<Set<String>>(emptySet())
        private set
    var downloadProgress by mutableStateOf<Map<String, Float>>(emptyMap())
        private set
    var downloadError by mutableStateOf<String?>(null)
        private set

    /** Podcast playback speed (applied to the shared player only while a podcast plays). */
    var playbackSpeed by mutableStateOf(1.0f)
        private set

    private var discoveryJob: Job? = null
    private var searchJob: Job? = null
    private var episodesJob: Job? = null
    private var requestSeq = 0
    private var initialized = false
    private var lastProgressSaveAt = 0L
    private val episodeCache = ConcurrentHashMap<String, List<PodcastEpisode>>()

    init {
        observePlaybackProgress()
    }

    private fun observePlaybackProgress() {
        viewModelScope.launch {
            combine(
                MusicPlayerController.currentTrack,
                MusicPlayerController.positionMs,
                MusicPlayerController.durationMs,
                MusicPlayerController.isPlaying
            ) { track, positionMs, playerDurMs, playing ->
                listOf(track, positionMs, playerDurMs, playing)
            }
                .collect { values ->
                    val track = values[0] as? MusicTrack ?: return@collect
                    val current = track.takeIf { it.isPodcast } ?: return@collect
                    val positionMs = values[1] as Long
                    val playerDurMs = values[2] as Long
                    val playing = values[3] as Boolean
                    val key = current.podcastEpisodeKey ?: return@collect
                    val pos = positionMs.coerceAtLeast(0L)
                    if (pos <= 0L) return@collect
                    val now = System.currentTimeMillis()
                    val durationMs = (current.durationSec * 1000L).takeIf { it > 0L } ?: playerDurMs.coerceAtLeast(0L)
                    val durationSec = if (current.durationSec > 0L) current.durationSec else durationMs / 1000L
                    val finished = durationMs > 0L && pos >= durationMs - 15_000L
                    // Save on pause/finish right away; while playing, save every ~5 seconds.
                    if (playing && !finished && now - lastProgressSaveAt < 5_000L) return@collect
                    lastProgressSaveAt = now
                    val showId = current.podcastShowId.orEmpty()
                    val episodeId = key.substringAfter('|', key)
                    runCatching {
                        dao.saveProgress(
                            PodcastEpisodeProgressEntity(
                                episodeKey = key,
                                showId = showId,
                                showTitle = current.album.ifBlank { current.artist },
                                showArtworkUrl = current.artworkUrl,
                                episodeId = episodeId,
                                episodeTitle = current.title,
                                audioUrl = current.streamUrl.orEmpty(),
                                artworkUrl = current.artworkUrl,
                                durationSec = durationSec,
                                positionMs = if (finished) 0L else pos,
                                updatedAt = now,
                                isFinished = finished
                            )
                        )
                    }
                }
        }
    }

    // ------------------------------------------------------------ discovery

    fun initIfNeeded() {
        if (initialized) return
        initialized = true
        loadDiscovery()
    }

    fun refresh() = loadDiscovery()

    fun updateQuery(value: String) {
        query = value
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (value.isNotBlank()) delay(450L)
            loadDiscovery()
        }
    }

    fun clearQuery() {
        query = ""
        loadDiscovery()
    }

    fun selectCategory(label: String) {
        if (selectedCategory == label) return
        selectedCategory = label
        loadDiscovery()
    }

    fun selectLanguage(code: String) {
        if (selectedLanguageCode == code) return
        selectedLanguageCode = code
        loadDiscovery()
    }

    fun retryDiscovery() = loadDiscovery()

    // Keyed discovery cache: (query, category, languageCode) prevents flashing previous language (Issue 20).
    private val discoveryCache = LinkedHashMap<String, List<PodcastShow>>()

    private fun loadDiscovery() {
        discoveryJob?.cancel()
        val seq = ++requestSeq
        val q = query.trim()
        val categoryLabel = selectedCategory
        val language = PodcastBrowseLanguage.fromCode(selectedLanguageCode)
        val cacheKey = "${q.lowercase()}|$categoryLabel|${language.code}"
        val cached = discoveryCache[cacheKey]
        if (cached != null && q.isBlank()) {
            shows = cached
            isLoading = false
            error = null
            return
        }
        // Clear stale shows immediately when changing language so Hindi shows never flash on Malayalam.
        shows = emptyList()
        isLoading = true
        error = null
        discoveryJob = viewModelScope.launch {
            val result: List<PodcastShow>? = runCatching {
                when {
                    q.isNotBlank() -> {
                        val apple = PodcastCatalogClient.searchShows(q, country = language.country, limit = 40)
                        val fyyd = if (apple.size < 8) PodcastCatalogClient.searchFyydShows(q, limit = 20) else emptyList()
                        (apple + fyyd).distinctBy { it.feedUrl.trim().lowercase().ifBlank { it.id } }
                    }
                    categoryLabel != "All" -> {
                        val cat = PodcastCatalog.category(categoryLabel)
                        val catTerm = cat?.query ?: categoryLabel
                        // Include the active language signal so India storefront doesn't return Hindi for Malayalam.
                        val term = if (language.code != "en_us" && language.code != "en_in") {
                            "${language.label} $catTerm"
                        } else catTerm
                        val apple = PodcastCatalogClient.searchShows(term, country = language.country, limit = 40)
                        val fyyd = if (apple.size < 8) PodcastCatalogClient.searchFyydShows(term, limit = 20) else emptyList()
                        (apple + fyyd).distinctBy { it.feedUrl.trim().lowercase().ifBlank { it.id } }
                    }
                    // Issues 20 & 21: For regional/non-exclusive language codes on shared country stores (e.g. IN),
                    // query language-specific search terms instead of overall top charts dominated by Hindi/English.
                    language.code in setOf("ml_in", "ta_in", "te_in", "hi_in", "kn_in", "bn_in", "mr_in") -> {
                        val primary = PodcastCatalogClient.searchShows(language.query, country = language.country, limit = 40)
                        val regional = if (language.code == "ml_in" && primary.size < 15) {
                            PodcastCatalogClient.searchShows("Kerala Malayalam", country = language.country, limit = 25)
                        } else emptyList()
                        val combined = (primary + regional).distinctBy { it.feedUrl.trim().lowercase().ifBlank { it.id } }
                        val fyyd = if (combined.size < 12) PodcastCatalogClient.searchFyydShows(language.query, limit = 20) else emptyList()
                        (combined + fyyd).distinctBy { it.feedUrl.trim().lowercase().ifBlank { it.id } }
                    }
                    else -> {
                        val top = PodcastCatalogClient.topShows(country = language.country, limit = 50)
                        top.ifEmpty { PodcastCatalogClient.searchShows(language.query, country = language.country, limit = 50) }
                    }
                }
            }.getOrNull()
            if (seq != requestSeq) return@launch
            val list = result.orEmpty()
            if (result != null && q.isBlank() && list.isNotEmpty()) {
                discoveryCache[cacheKey] = list
            }
            shows = list
            isLoading = false
            error = when {
                result == null -> "Unable to reach the podcast catalogue. Check your connection and retry."
                list.isEmpty() && q.isNotBlank() -> "No podcasts found for \"$q\"."
                list.isEmpty() -> "No podcasts available right now. Try another category or language."
                else -> null
            }
        }
    }

    fun dismissFeedNotice() {
        feedNotice = null
    }

    /** Loads a public RSS/Atom feed directly by URL ("Add by RSS"). */
    fun addFeedByUrl(rawUrl: String) {
        val url = rawUrl.trim()
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            feedNotice = "Enter a public RSS feed URL that starts with http:// or https://."
            return
        }
        if (isProbingFeed) return
        isProbingFeed = true
        feedNotice = "Checking feed…"
        viewModelScope.launch {
            val parsed = runCatching { PodcastCatalogClient.probeFeed(url) }.getOrNull()
            isProbingFeed = false
            if (parsed == null || parsed.second.isEmpty()) {
                feedNotice = "This feed could not be read or has no playable episodes. Check the URL and try again."
                return@launch
            }
            val (show, eps) = parsed
            episodeCache[show.id] = eps
            feedNotice = null
            selectedShow = show
            episodes = eps
            episodeError = null
            isLoadingEpisodes = false
        }
    }

    // ------------------------------------------------------------ show detail

    fun openShow(show: PodcastShow) {
        selectedShow = show
        episodeError = null
        episodesJob?.cancel()
        val cached = episodeCache[show.id]
        if (cached != null) {
            episodes = cached
            isLoadingEpisodes = false
            return
        }
        episodes = emptyList()
        isLoadingEpisodes = true
        episodesJob = viewModelScope.launch {
            val list = runCatching { PodcastCatalogClient.loadEpisodes(show) }.getOrNull()
            if (selectedShow?.id != show.id) return@launch
            if (list != null && list.isNotEmpty()) {
                episodeCache[show.id] = list
                episodes = list
                episodeError = null
            } else {
                episodeError = "Episodes could not be loaded from this show's public feed. It may be unavailable or restricted."
            }
            isLoadingEpisodes = false
        }
    }

    fun retryEpisodes() {
        val show = selectedShow ?: return
        episodeCache.remove(show.id)
        openShow(show)
    }

    fun closeShow() {
        episodesJob?.cancel()
        selectedShow = null
        episodes = emptyList()
        episodeError = null
        isLoadingEpisodes = false
    }

    fun toggleFollow(show: PodcastShow) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (dao.followFor(show.id) != null) {
                    dao.unfollow(show.id)
                } else {
                    dao.follow(
                        PodcastFollowEntity(
                            showId = show.id,
                            title = show.title,
                            artist = show.artist,
                            artworkUrl = show.artworkUrl,
                            feedUrl = show.feedUrl,
                            genres = show.genres,
                            primaryGenre = show.primaryGenre,
                            trackCount = show.trackCount,
                            country = show.country,
                            source = show.source
                        )
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------ playback

    fun cycleSpeed() {
        val next = when (playbackSpeed) {
            1.0f -> 1.25f
            1.25f -> 1.5f
            1.5f -> 1.75f
            1.75f -> 2.0f
            2.0f -> 0.75f
            else -> 1.0f
        }
        setSpeed(next)
    }

    fun setSpeed(speed: Float) {
        playbackSpeed = speed
        if (MusicPlayerController.currentTrack.value?.isPodcast == true) {
            MusicPlayerController.setPlaybackSpeed(speed)
        }
    }

    fun isCurrentEpisode(episodeKey: String): Boolean =
        MusicPlayerController.currentTrack.value?.podcastEpisodeKey == episodeKey

    fun isPlayingEpisode(episodeKey: String): Boolean =
        MusicPlayerController.currentTrack.value?.podcastEpisodeKey == episodeKey &&
            MusicPlayerController.isPlaying.value

    /**
     * Plays an episode from the given list (defaults to the open show). Downloaded episodes
     * play from local storage. A saved position resumes unless [startPositionMs] is given.
     */
    fun playEpisode(
        episode: PodcastEpisode,
        queue: List<PodcastEpisode> = episodes,
        startPositionMs: Long? = null
    ) {
        if (episode.audioUrl.isBlank()) {
            episodeError = "This episode has no playable audio URL."
            return
        }
        val downloadedNow = downloads.value
        val orderedQueue = if (queue.any { it.episodeKey == episode.episodeKey }) queue else listOf(episode) + queue
        val tracks: List<MusicTrack> = orderedQueue
            .filter { it.audioUrl.isNotBlank() || downloadedNow.any { d -> d.episodeKey == it.episodeKey } }
            .map { ep ->
                val dl = downloadedNow.firstOrNull { it.episodeKey == ep.episodeKey }
                ep.toMusicTrack(localPath = dl?.localPath, localSizeBytes = dl?.sizeBytes ?: 0L)
            }
            .ifEmpty { listOf(episode.toMusicTrack()) }
        val target = tracks.firstOrNull { it.podcastEpisodeKey == episode.episodeKey } ?: tracks.first()
        val saved = progressList.value.firstOrNull { it.episodeKey == episode.episodeKey && !it.isFinished }?.positionMs ?: 0L
        val resume = startPositionMs ?: saved
        val durationMs = episode.durationSec * 1000L
        val safeResume = if (resume > 0L && (durationMs <= 0L || resume < durationMs - 10_000L)) resume else 0L
        MusicPlayerController.setPlaybackSpeed(playbackSpeed)
        MusicPlayerController.playPodcast(
            context = appCtx,
            track = target,
            queueList = tracks,
            fromLabel = "Podcasts · ${episode.showTitle}",
            startPositionMs = safeResume
        )
    }

    fun resumeFromProgress(entity: PodcastEpisodeProgressEntity) {
        val ep = entity.toEpisode()
        val cached = episodeCache[entity.showId]
        val queue = cached?.takeIf { list -> list.any { it.episodeKey == ep.episodeKey } } ?: listOf(ep)
        playEpisode(ep, queue, startPositionMs = entity.positionMs)
    }

    fun removeProgress(episodeKey: String) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { dao.clearProgress(episodeKey) } }
    }

    // ------------------------------------------------------------ downloads

    fun downloadEpisode(episode: PodcastEpisode) {
        val key = episode.episodeKey
        if (key in downloadingKeys || downloads.value.any { it.episodeKey == key }) return
        downloadError = null
        downloadingKeys = downloadingKeys + key
        downloadProgress = downloadProgress + (key to 0f)
        viewModelScope.launch {
            val file = PodcastCatalogClient.downloadEpisodeAudio(appCtx, episode) { p ->
                viewModelScope.launch(Dispatchers.Main.immediate) {
                    downloadProgress = downloadProgress + (key to p)
                }
            }
            if (file != null) {
                runCatching {
                    dao.saveDownload(
                        PodcastDownloadEntity(
                            episodeKey = key,
                            showId = episode.showId,
                            showTitle = episode.showTitle,
                            showArtworkUrl = episode.showArtworkUrl,
                            episodeId = episode.id,
                            episodeTitle = episode.title,
                            audioUrl = episode.audioUrl,
                            artworkUrl = episode.artworkUrl,
                            durationSec = episode.durationSec,
                            localPath = file.absolutePath,
                            sizeBytes = file.length()
                        )
                    )
                }
            } else {
                downloadError = "Download failed. Check your connection or try another episode."
            }
            downloadingKeys = downloadingKeys - key
            downloadProgress = downloadProgress - key
        }
    }

    fun deleteDownload(episodeKey: String) {
        val entity = downloads.value.firstOrNull { it.episodeKey == episodeKey } ?: return
        runCatching { java.io.File(entity.localPath).delete() }
        viewModelScope.launch(Dispatchers.IO) { runCatching { dao.deleteDownload(episodeKey) } }
    }

    fun dismissDownloadError() {
        downloadError = null
    }
}
