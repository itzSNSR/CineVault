package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class CountryItem(
    @Json(name = "name") val name: String,
    @Json(name = "code") val code: String,
    @Json(name = "flag") val flag: String? = null
)

data class UnifiedChannel(
    val id: String,
    val name: String,
    val logo: String? = null,
    val category: String = "General",
    val streamUrl: String = "",
    val isJioTv: Boolean = false,
    val directKeyId: String? = null,
    val directKey: String? = null,
    val directCookie: String? = null,
    val favoriteId: String? = null,
    val isDirectWorker: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
    /**
     * Extra playable URLs discovered for the same channel in another Indian collection. They are
     * kept internal (never shown in the UI) so a channel whose primary source fails can fall back
     * to an alternative stream instead of appearing dead.
     */
    val alternateSources: List<UnifiedChannel> = emptyList()
)

private val channelNameSeparators = Regex("[^a-z0-9]")

internal fun mergeIndianChannels(collections: List<List<UnifiedChannel>>): List<UnifiedChannel> {
    val result = mutableListOf<UnifiedChannel>()
    val indices = mutableMapOf<String, Int>()
    for (collection in collections) for (channel in collection) {
        val name = channel.name.lowercase(java.util.Locale.ROOT).replace(channelNameSeparators, "")
        val index = indices[name]
        if (index == null) {
            if (name.isNotEmpty()) indices[name] = result.size
            result.add(channel)
        } else {
            val primary = result[index]
            val alternatives = primary.alternateSources
            val distinct = channel.streamUrl.isNotBlank() && channel.streamUrl != primary.streamUrl &&
                alternatives.none { it.streamUrl == channel.streamUrl }
            result[index] = primary.copy(
                logo = primary.logo?.takeIf { it.isNotBlank() } ?: channel.logo,
                alternateSources = if (distinct) alternatives + channel else alternatives
            )
        }
    }
    return result
}

@JsonClass(generateAdapter = true)
data class LiveChannelItem(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "category") val category: String? = null,
    @Json(name = "logo") val logo: String? = null
)

@JsonClass(generateAdapter = true)
data class LiveChannelListResponse(
    @Json(name = "count") val count: Int? = 0,
    @Json(name = "channels") val channels: List<LiveChannelItem>? = emptyList()
)

@JsonClass(generateAdapter = true)
data class LiveChannelDetailsResponse(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String? = null,
    @Json(name = "category") val category: String? = null,
    @Json(name = "sources") val sources: List<String>? = emptyList(),
    @Json(name = "headers") val headers: Map<String, String>? = null,
    @Json(name = "drm") val drm: LiveDrmInfo? = null
)

@JsonClass(generateAdapter = true)
data class LiveDrmInfo(
    @Json(name = "type") val type: String? = null,
    @Json(name = "licenseUrl") val licenseUrl: String? = null,
    @Json(name = "keyId") val keyId: String? = null,
    @Json(name = "key") val key: String? = null,
    @Json(name = "clearKeys") val clearKeys: Map<String, String>? = null
)

@JsonClass(generateAdapter = true)
data class ManishWorkerChannelItem(
    @Json(name = "id") val id: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "logo") val logo: String? = null,
    @Json(name = "category") val category: String? = null,
    @Json(name = "cat") val cat: String? = null,
    @Json(name = "url") val url: String? = null,
    @Json(name = "keyId") val keyId: String? = null,
    @Json(name = "key") val key: String? = null,
    @Json(name = "cookie") val cookie: String? = null,
    @Json(name = "headers") val headers: Map<String, String>? = null
)

@JsonClass(generateAdapter = true)
data class FallbackChannelKey(
    @Json(name = "id") val id: String,
    @Json(name = "keyId") val keyId: String? = null,
    @Json(name = "key") val key: String? = null,
    @Json(name = "keys") val keys: List<FallbackKeyPair>? = null
)

@JsonClass(generateAdapter = true)
data class FallbackKeyPair(
    @Json(name = "keyId") val keyId: String? = null,
    @Json(name = "key") val key: String? = null
)
