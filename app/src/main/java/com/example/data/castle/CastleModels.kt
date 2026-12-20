package com.example.data.castle

/** Raw CASTLE catalog model. Produced from bundled fixtures or an authorized endpoint. */
data class CastleCatalog(
    val version: Int,
    val sections: List<CastleSection>,
    val subjects: Map<String, CastleSubject>
)

data class CastleSection(
    val id: String,
    val title: String,
    val itemIds: List<String>
)

data class CastleSubject(
    val id: String,
    val title: String,
    val type: String,
    val description: String = "",
    val rating: String? = null,
    val year: String? = null,
    val genres: List<String> = emptyList(),
    val tint: String? = null,
    val duration: String? = null,
    val cast: List<CastleCast> = emptyList(),
    val audio: List<String> = emptyList(),
    val playback: CastlePlayback? = null,
    val seasons: List<CastleSeason> = emptyList()
) {
    val isSeries: Boolean get() = type.equals("series", ignoreCase = true) || type.equals("tv", ignoreCase = true)
}

data class CastleCast(val name: String, val role: String = "")

data class CastleSeason(
    val number: Int,
    val episodes: List<CastleEpisode> = emptyList()
)

data class CastleEpisode(
    val number: Int,
    val title: String = "",
    val duration: String = "",
    val still: String = "",
    val playback: CastlePlayback? = null
)

data class CastlePlayback(
    val streams: List<CastleStream> = emptyList(),
    val subtitles: List<CastleSubtitle> = emptyList()
)

data class CastleStream(
    val quality: String,
    val url: String,
    val size: String = ""
)

data class CastleSubtitle(
    val language: String,
    val url: String,
    val format: String = "vtt"
)

class CastleCatalogException(message: String) : Exception(message)

class CastleUnavailableException(message: String) : Exception(message)
