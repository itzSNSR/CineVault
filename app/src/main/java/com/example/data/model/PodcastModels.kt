package com.example.data.model

/**
 * Free podcast models.
 *
 * Discovery uses the free Apple Podcasts (iTunes) catalogue. Playback always uses the
 * show's own public RSS feed enclosure URL. No account, subscription or paid API is needed.
 */
data class PodcastShow(
    val id: String,
    val title: String,
    val artist: String = "",
    val artworkUrl: String = "",
    val feedUrl: String = "",
    val genres: String = "",
    val primaryGenre: String = "",
    val trackCount: Int = 0,
    val country: String = "",
    val source: String = "apple"
) {
    val isDirectFeed: Boolean get() = source == "rss"
}

data class PodcastEpisode(
    val id: String,
    val showId: String,
    val showTitle: String,
    val showArtworkUrl: String = "",
    val title: String,
    val description: String = "",
    val audioUrl: String = "",
    val artworkUrl: String = "",
    val publishedAt: Long = 0L,
    val durationSec: Long = 0L,
    val mimeType: String = ""
) {
    val episodeKey: String get() = "$showId|$id"
    val bestArtworkUrl: String get() = artworkUrl.ifBlank { showArtworkUrl }

    /**
     * Builds the [MusicTrack] used by the shared player. Podcast tracks carry `isPodcast`
     * so they never enter Auto Queue, never save as a music session and never show the
     * music Like heart in the notification.
     */
    fun toMusicTrack(localPath: String? = null, localSizeBytes: Long = 0L): MusicTrack = MusicTrack(
        id = "podcast:$episodeKey",
        source = MusicSource.LOCAL,
        title = title,
        artist = showTitle,
        album = showTitle,
        artworkUrl = bestArtworkUrl,
        durationSec = durationSec,
        streamUrl = audioUrl.takeIf { it.isNotBlank() },
        localPath = localPath,
        localFileSize = localSizeBytes,
        isPodcast = true,
        podcastShowId = showId,
        podcastEpisodeKey = episodeKey
    )
}

data class PodcastCategory(val label: String, val query: String)

/**
 * Language / storefront option for podcast discovery. The Apple catalogue does not expose a
 * hard language filter, so each option uses its own storefront plus language-specific search
 * terms. The UI labels this honestly as "Language & region".
 */
data class PodcastBrowseLanguage(
    val code: String,
    val label: String,
    val country: String,
    val query: String
) {
    companion object {
        val OPTIONS = listOf(
            PodcastBrowseLanguage("en_us", "English (US)", "US", "podcast"),
            PodcastBrowseLanguage("en_gb", "English (UK)", "GB", "podcast"),
            PodcastBrowseLanguage("en_in", "English (India)", "IN", "indian podcast"),
            PodcastBrowseLanguage("hi_in", "Hindi", "IN", "hindi podcast"),
            PodcastBrowseLanguage("ml_in", "Malayalam", "IN", "malayalam podcast"),
            PodcastBrowseLanguage("ta_in", "Tamil", "IN", "tamil podcast"),
            PodcastBrowseLanguage("te_in", "Telugu", "IN", "telugu podcast"),
            PodcastBrowseLanguage("es_es", "Español", "ES", "podcast"),
            PodcastBrowseLanguage("fr_fr", "Français", "FR", "podcast"),
            PodcastBrowseLanguage("de_de", "Deutsch", "DE", "podcast"),
            PodcastBrowseLanguage("pt_br", "Português (Brasil)", "BR", "podcast"),
            PodcastBrowseLanguage("ja_jp", "日本語", "JP", "podcast")
        )
        val DEFAULT: PodcastBrowseLanguage = OPTIONS.first()
        fun fromCode(code: String): PodcastBrowseLanguage =
            OPTIONS.firstOrNull { it.code == code } ?: DEFAULT
    }
}

object PodcastCatalog {
    /** Curated category list mapped to search terms for the free Apple Podcasts catalogue. */
    val CATEGORIES = listOf(
        PodcastCategory("Arts", "arts podcast"),
        PodcastCategory("Business", "business podcast"),
        PodcastCategory("Comedy", "comedy podcast"),
        PodcastCategory("Education", "education podcast"),
        PodcastCategory("Fiction", "fiction audio drama"),
        PodcastCategory("Health & Fitness", "health fitness podcast"),
        PodcastCategory("History", "history podcast"),
        PodcastCategory("Kids & Family", "kids family podcast"),
        PodcastCategory("Leisure", "leisure podcast"),
        PodcastCategory("Music", "music podcast"),
        PodcastCategory("News", "news podcast"),
        PodcastCategory("Science", "science podcast"),
        PodcastCategory("Society & Culture", "society culture podcast"),
        PodcastCategory("Sports", "sports podcast"),
        PodcastCategory("Technology", "technology podcast"),
        PodcastCategory("True Crime", "true crime podcast"),
        PodcastCategory("TV & Film", "tv film podcast")
    )

    fun category(label: String): PodcastCategory? = CATEGORIES.firstOrNull { it.label == label }
}
