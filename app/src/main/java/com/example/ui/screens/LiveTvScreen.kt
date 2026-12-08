package com.example.ui.screens

import android.content.Context
import androidx.annotation.OptIn
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.zIndex
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.model.*
import com.example.data.network.ClearKeyHelper
import com.example.ui.components.LiquidDots
import com.example.ui.components.LiquidFilterChip
import com.example.ui.components.liquidGlass
import com.example.ui.theme.*
import com.example.util.SurroundAudioProcessor
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.concurrent.TimeUnit

private val liveHttpClient = OkHttpClient.Builder()
    .connectionPool(okhttp3.ConnectionPool(32, 5, TimeUnit.MINUTES))
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(18, TimeUnit.SECONDS)
    .addInterceptor { chain ->
        val original = chain.request()
        val builder = original.newBuilder()
        if (original.header("User-Agent").isNullOrBlank()) {
            builder.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
        }
        chain.proceed(builder.build())
    }
    .build()

private val moshi = Moshi.Builder()
    .add(KotlinJsonAdapterFactory())
    .build()

private var cachedCountries: List<CountryItem>? = null

private data class ResolvedLiveSource(
    val url: String, val keys: Map<String, String> = emptyMap(), val protection: LiveDrmInfo? = null,
    val headers: Map<String, String> = emptyMap(),
    /**
     * Raw `__hdnea__` session token for the Jio CDN. The edge rejects it as a query parameter
     * (HTTP 403) and only accepts it in the `Cookie` request header, so it is carried separately
     * and attached by the resolving data source to every manifest/segment request.
     */
    val sessionToken: String? = null
)

private class ChannelAccessDenied(status: Int) : java.io.IOException("Channel catalogue denied access (HTTP $status)")

private data class ZioChannelInfo(
    val id: String,
    val name: String,
    val url: String,
    val keysMap: Map<String, String>,
    val token: String?
)

private var cachedZioChannels: Map<String, ZioChannelInfo>? = null
private var cachedZioChannelsByName: Map<String, ZioChannelInfo>? = null
private var zioCacheFetchTime: Long = 0L

private fun fetchZioChannels(forceRefresh: Boolean = false): Pair<Map<String, ZioChannelInfo>, Map<String, ZioChannelInfo>> {
    val now = System.currentTimeMillis()
    val existingById = cachedZioChannels
    val existingByName = cachedZioChannelsByName
    if (!forceRefresh && existingById != null && existingByName != null && (now - zioCacheFetchTime < 10 * 60 * 1000L)) {
        return Pair(existingById, existingByName)
    }

    val byId = mutableMapOf<String, ZioChannelInfo>()
    val byName = mutableMapOf<String, ZioChannelInfo>()

    try {
        val req = Request.Builder()
            .url("https://raw.githubusercontent.com/sportlive18/sportlink-update/main/zio.m3u?t=$now")
            .header("Cache-Control", "no-cache")
            .build()
        val resp = liveHttpClient.newCall(req).execute()
        if (resp.isSuccessful) {
            val content = resp.body?.string() ?: ""
            var currentId = ""
            var currentName = ""
            var currentKeys = mutableMapOf<String, String>()
            var currentToken: String? = null

            for (line in content.lines()) {
                val trimmed = line.trim()
                if (trimmed.startsWith("#EXTINF:")) {
                    currentId = Regex("""tvg-id="([^"]*)"""").find(trimmed)?.groupValues?.getOrNull(1)?.trim() ?: ""
                    currentName = Regex("""tvg-name="([^"]*)"""").find(trimmed)?.groupValues?.getOrNull(1)?.trim()
                        ?: trimmed.substringAfterLast(",").trim()
                    currentKeys = mutableMapOf()
                    currentToken = null
                } else if (trimmed.startsWith("#KODIPROP:inputstream.adaptive.license_key=")) {
                    val keyVal = trimmed.substringAfter("=").trim()
                    keyVal.split(",").forEach { pair ->
                        val parts = pair.split(":")
                        if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                            currentKeys[parts[0].trim()] = parts[1].trim()
                        }
                    }
                } else if (trimmed.contains("__hdnea__=")) {
                    if (currentToken == null) {
                        currentToken = trimmed.substringAfter("__hdnea__=").substringBefore("\"").substringBefore("&").substringBefore(" ").trim()
                    }
                } else if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    if (currentId.isNotBlank() || currentName.isNotBlank()) {
                        val tokenInUrl = if (trimmed.contains("__hdnea__=")) {
                            trimmed.substringAfter("__hdnea__=").substringBefore("&").trim()
                        } else currentToken

                        val info = ZioChannelInfo(
                            id = currentId,
                            name = currentName,
                            url = trimmed,
                            keysMap = currentKeys,
                            token = tokenInUrl
                        )
                        if (currentId.isNotBlank()) byId[currentId] = info
                        if (currentName.isNotBlank()) {
                            val normName = currentName.lowercase().replace(Regex("[^a-z0-9]"), "")
                            byName[normName] = info
                        }
                    }
                    currentId = ""
                    currentName = ""
                    currentKeys = mutableMapOf()
                    currentToken = null
                }
            }
            cachedZioChannels = byId
            cachedZioChannelsByName = byName
            zioCacheFetchTime = now
        }
    } catch (_: Exception) {}

    return Pair(cachedZioChannels ?: emptyMap(), cachedZioChannelsByName ?: emptyMap())
}

private data class PlaylistChannelInfo(
    val id: String,
    val name: String,
    val url: String,
    val keysMap: Map<String, String>,
    val cookie: String?,
    val userAgent: String?
)

private var cachedPlaylistChannelsById: Map<String, PlaylistChannelInfo>? = null
private var cachedPlaylistChannelsByName: Map<String, PlaylistChannelInfo>? = null
private var playlistCacheFetchTime: Long = 0L

/**
 * The provider publishes channel ids in two disjoint namespaces. The visible catalogue uses
 * prefixed ids ("jo-1142", "sd-Shalom.in", "sl-sony-ten-3"), while the stream endpoint is keyed
 * by the bare remainder ("1142", "Shalom.in"). Neither namespace covers the whole catalogue -
 * the prefixed form answers with an empty `sources` list for most encrypted channels, and the
 * bare form returns 404 for the rest - so a resolver has to try both forms of the same channel
 * instead of assuming the catalogue id is the stream id.
 */
private fun bareChannelId(id: String): String =
    Regex("^(jo|sd|sl|fc|ls)-", RegexOption.IGNORE_CASE).replace(id, "").trim()

/** Every id form a channel may be published under, most specific first, without duplicates. */
private fun channelIdCandidates(id: String): List<String> {
    val bare = bareChannelId(id)
    return if (bare.isNotBlank() && bare != id) listOf(id, bare) else listOf(id)
}

/** Name key used to match catalogue channels against the auxiliary playlists. */
private fun normalizeChannelName(name: String): String =
    name.lowercase().replace(Regex("[^a-z0-9]"), "")

/**
 * Checks whether a resolved stream URL is actually served by its CDN before it is handed to
 * the player. The details endpoint and the public playlist disagree for part of the catalogue:
 * one of them can publish a path the edge answers with 404/403 even though the same channel
 * plays fine through the other, and a name-based playlist match can point at a completely
 * different channel. A dead manifest URL is terminal in the player (HTTP 404 is treated as
 * "channel gone", so no retry happens), which is why the candidates are probed here instead.
 *
 * Only the manifest is requested, with the same Cookie token and player identity the player
 * will use, so a 2xx answer is a reliable signal. Any network error is reported as unknown
 * (null) so that a probe failure never blocks a channel - the player still gets its chance.
 */
private fun probeStreamUrl(url: String, token: String?, userAgent: String): Boolean? {
    return try {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "*/*")
            .apply { if (!token.isNullOrBlank()) header("Cookie", "__hdnea__=$token") }
            .build()
        liveHttpClient.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> true
                response.code in listOf(401, 403) -> false
                response.code in listOf(404, 410) -> false
                // A 5xx or a redirect chain that exhausted may be transient; do not rule the
                // URL out, let the player try it.
                else -> null
            }
        }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        null
    }
}

/**
 * Picks the first candidate URL whose manifest is actually served, keeping [primary] when no
 * candidate could be verified. Used to arbitrate between the details-endpoint URL and the
 * playlist URL for the same channel.
 */
private fun choosePlayableUrl(
    primary: String,
    alternatives: List<String?>,
    token: String?,
    userAgent: String
): String {
    val distinct = (listOf(primary) + alternatives.filterNotNull())
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
    if (distinct.size <= 1) return distinct.firstOrNull() ?: primary
    // Candidates that differ only by their signing query point at the same media, so there is
    // nothing to arbitrate and no request is spent on them.
    val resourceKey = { raw: String ->
        val parsed = raw.toHttpUrlOrNull()
        if (parsed != null) "${parsed.scheme}://${parsed.host}${parsed.encodedPath}"
        else raw.substringBefore('?')
    }
    if (distinct.map(resourceKey).distinct().size <= 1) return distinct.first()
    for (candidate in distinct) {
        if (probeStreamUrl(candidate, token, userAgent) == true) return candidate
    }
    // Nothing verifiably plays; keep the primary so the player reports the real error.
    return primary
}

/**
 * The public channel playlist is the only catalogue that publishes the ClearKey pairs
 * (`#KODIPROP:inputstream.adaptive.license_key`) and the per-channel `__hdnea__` cookie
 * for encrypted Jio channels. The channel-details endpoint returns `drm = null` for those
 * channels, so without this source the player resolves a ClearKey MPD with an empty
 * key set and the DASH session has nothing to license the manifest KIDs with.
 *
 * This only supplies key/token/UA material for channels CineVault already shows; it does
 * not add any channel list, category or screen of its own.
 */
private fun fetchPlaylistChannels(
    forceRefresh: Boolean = false
): Pair<Map<String, PlaylistChannelInfo>, Map<String, PlaylistChannelInfo>> {
    val now = System.currentTimeMillis()
    val existingById = cachedPlaylistChannelsById
    val existingByName = cachedPlaylistChannelsByName
    if (!forceRefresh && existingById != null && existingByName != null && (now - playlistCacheFetchTime < 10 * 60 * 1000L)) {
        return Pair(existingById, existingByName)
    }

    val byId = mutableMapOf<String, PlaylistChannelInfo>()
    val byName = mutableMapOf<String, PlaylistChannelInfo>()

    try {
        val req = Request.Builder()
            .url("https://livetgtv.lovable.app/api/public/playlist.m3u?t=$now")
            .header("Cache-Control", "no-cache, no-store, must-revalidate")
            .header("Pragma", "no-cache")
            .build()
        val resp = liveHttpClient.newCall(req).execute()
        if (resp.isSuccessful) {
            val content = resp.body?.string() ?: ""
            if (content.isNotBlank()) {
                val idRegex = Regex("""tvg-id="([^"]*)"""")
                val nameRegex = Regex("""tvg-name="([^"]*)"""")
                var currentId = ""
                var currentName = ""
                var currentKeys = mutableMapOf<String, String>()
                var currentCookie: String? = null
                var currentUserAgent: String? = null

                fun flush(currentUrl: String) {
                    if (currentId.isBlank() && currentName.isBlank()) return
                    val info = PlaylistChannelInfo(
                        id = currentId,
                        name = currentName,
                        url = currentUrl,
                        keysMap = currentKeys.toMap(),
                        cookie = currentCookie,
                        userAgent = currentUserAgent
                    )
                    if (currentId.isNotBlank()) byId[currentId] = info
                    if (currentName.isNotBlank()) {
                        val norm = currentName.lowercase().replace(Regex("[^a-z0-9]"), "")
                        if (norm.isNotBlank()) byName[norm] = info
                    }
                }

                for (line in content.lines()) {
                    val trimmed = line.trim()
                    when {
                        trimmed.startsWith("#EXTINF:") -> {
                            currentId = idRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim() ?: ""
                            currentName = nameRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
                                ?.takeIf { it.isNotBlank() }
                                ?: trimmed.substringAfterLast(',').trim()
                            currentKeys = mutableMapOf()
                            currentCookie = null
                            currentUserAgent = null
                        }
                        trimmed.startsWith("#KODIPROP:inputstream.adaptive.license_key=") -> {
                            trimmed.substringAfter("license_key=").trim().split(",").forEach { pair ->
                                val parts = pair.split(":")
                                if (parts.size >= 2) {
                                    val kid = parts[0].trim()
                                    val key = parts[1].trim()
                                    if (kid.isNotBlank() && key.isNotBlank()) currentKeys[kid] = key
                                }
                            }
                        }
                        trimmed.startsWith("#EXTVLCOPT:http-user-agent=") -> {
                            currentUserAgent = trimmed.substringAfter("http-user-agent=").trim()
                                .takeIf { it.isNotBlank() }
                        }
                        trimmed.startsWith("http://") || trimmed.startsWith("https://") -> {
                            flush(trimmed)
                            currentId = ""
                            currentName = ""
                            currentKeys = mutableMapOf()
                            currentCookie = null
                            currentUserAgent = null
                        }
                        trimmed.contains("__hdnea__=") -> {
                            if (currentCookie == null) {
                                currentCookie = trimmed.substringAfter("__hdnea__=")
                                    .substringBefore('"').substringBefore('}').substringBefore(';')
                                    .substringBefore(' ').trim().takeIf { it.isNotBlank() }
                            }
                        }
                    }
                }

                if (byId.isNotEmpty() || byName.isNotEmpty()) {
                    cachedPlaylistChannelsById = byId
                    cachedPlaylistChannelsByName = byName
                    playlistCacheFetchTime = now
                }
            }
        }
    } catch (_: Exception) {}

    return Pair(cachedPlaylistChannelsById ?: emptyMap(), cachedPlaylistChannelsByName ?: emptyMap())
}

private var cachedManishChannels: List<ManishWorkerChannelItem>? = null
private var cachedManishById: Map<String, ManishWorkerChannelItem>? = null
private var cachedManishByName: Map<String, ManishWorkerChannelItem>? = null
private var manishCacheFetchTime: Long = 0L

private fun fetchManishWorkerChannels(forceRefresh: Boolean = false): Triple<List<ManishWorkerChannelItem>, Map<String, ManishWorkerChannelItem>, Map<String, ManishWorkerChannelItem>> {
    val now = System.currentTimeMillis()
    val existingList = cachedManishChannels
    val existingById = cachedManishById
    val existingByName = cachedManishByName
    if (!forceRefresh && existingList != null && existingById != null && existingByName != null && (now - manishCacheFetchTime < 10 * 60 * 1000L)) {
        return Triple(existingList, existingById, existingByName)
    }

    try {
        val req = Request.Builder()
            .url("https://jiotv-api.manishjaiswal.workers.dev/?t=$now")
            .header("Cache-Control", "no-cache")
            .build()
        val resp = liveHttpClient.newCall(req).execute()
        if (resp.isSuccessful) {
            val body = resp.body?.string() ?: ""
            val listType = Types.newParameterizedType(List::class.java, ManishWorkerChannelItem::class.java)
            val adapter = moshi.adapter<List<ManishWorkerChannelItem>>(listType)
            val list = adapter.fromJson(body) ?: emptyList()
            val byId = mutableMapOf<String, ManishWorkerChannelItem>()
            val byName = mutableMapOf<String, ManishWorkerChannelItem>()
            for (item in list) {
                val itemId = item.id?.trim()
                if (!itemId.isNullOrBlank()) {
                    byId[itemId] = item
                }
                val itemName = item.name?.trim()
                if (!itemName.isNullOrBlank()) {
                    val norm = itemName.lowercase().replace(Regex("[^a-z0-9]"), "")
                    byName[norm] = item
                }
            }
            cachedManishChannels = list
            cachedManishById = byId
            cachedManishByName = byName
            manishCacheFetchTime = now
            return Triple(list, byId, byName)
        }
    } catch (_: Exception) {}

    return Triple(cachedManishChannels ?: emptyList(), cachedManishById ?: emptyMap(), cachedManishByName ?: emptyMap())
}

@OptIn(UnstableApi::class)
@Composable
fun LiveTvScreen(viewModel: com.example.ui.viewmodel.MovieViewModel, initialQuery: String = "") {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("livetv_prefs", Context.MODE_PRIVATE) }

    DisposableEffect(Unit) {
        onDispose {
            viewModel?.isLiveTvPlaying = false
        }
    }

    // Persistent country selection (Default on fresh install is India)
    // "India Geo-Locked" was folded into the single "India" entry, so a stored IN_GEO
    // selection is migrated on read instead of dropping the user back to a default.
    var selectedCountryCode by remember {
        val stored = prefs.getString("selected_country_code", "IN") ?: "IN"
        mutableStateOf(if (stored == "IN_GEO") "IN" else stored)
    }
    var selectedCountryName by remember {
        val storedName = prefs.getString("selected_country_name", "India") ?: "India"
        mutableStateOf(if (storedName == "India Geo-Locked") "India" else storedName)
    }
    var selectedCountryFlag by remember {
        mutableStateOf(prefs.getString("selected_country_flag", "🇮🇳") ?: "🇮🇳")
    }

    var channels by remember { mutableStateOf<List<UnifiedChannel>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lastCountry by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(selectedCountryCode) }
    var selectedCategory by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("All") }
    var searchQuery by androidx.compose.runtime.saveable.rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }
    var showCountryDialog by remember { mutableStateOf(false) }

    // Active streaming channel state
    var activePlayingChannel by remember { mutableStateOf<UnifiedChannel?>(null) }

    // One-time favourites migration for users who had bookmarked channels under the old
    // "India Geo-Locked" country entry.
    LaunchedEffect(Unit) {
        viewModel.mergeLegacyLiveTvCountryFavorites()
    }

    // Load channels whenever selected country changes
    LaunchedEffect(selectedCountryCode) {
        isLoading = true
        errorMessage = null
        if (lastCountry != selectedCountryCode) {
            selectedCategory = "All"
            lastCountry = selectedCountryCode
        }
        try {
            val fetchedChannels = withContext(Dispatchers.IO) {
                if (selectedCountryCode == "IN") {
                    // Fetch Jio catalog, FanCode playlist, and Sony LIV playlist concurrently
                    val jioDeferred = async {
                        try {
                            val req = Request.Builder().url("https://livetgtv.lovable.app/api/public/channels").build()
                            val resp = liveHttpClient.newCall(req).execute()
                            val body = resp.body?.string() ?: ""
                            val adapter = moshi.adapter(LiveChannelListResponse::class.java)
                            val jioList = adapter.fromJson(body)?.channels ?: emptyList()
                            val channels = jioList
                                .filter { !it.category.equals("fancode", ignoreCase = true) && !it.id.startsWith("fc-") }
                                .distinctBy { it.id }
                                .map {
                                    val fullLogo = if (it.logo?.startsWith("/") == true) {
                                        "https://livetgtv.lovable.app${it.logo}"
                                    } else {
                                        it.logo
                                    }
                                    UnifiedChannel(
                                        id = it.id,
                                        name = it.name,
                                        logo = fullLogo,
                                        category = it.category?.ifBlank { "Indian TV" } ?: "Indian TV",
                                        isJioTv = true
                                    )
                                }
                            Pair(channels, jioList)
                        } catch (_: Exception) {
                            Pair(emptyList<UnifiedChannel>(), emptyList<LiveChannelItem>())
                        }
                    }

                    val fancodeDeferred = async {
                        try {
                            val timestamp = System.currentTimeMillis()
                            val fcUrl = "https://raw.githubusercontent.com/sayanpal514-hue/FANCODE-AUTO-UPDATED-PLAYLIST/main/fancode.m3u?t=$timestamp"
                            val fcReq = Request.Builder()
                                .url(fcUrl)
                                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                                .header("Pragma", "no-cache")
                                .build()
                            val fcResp = liveHttpClient.newCall(fcReq).execute()
                            if (fcResp.isSuccessful) {
                                val fcBody = fcResp.body?.string() ?: ""
                                parseM3uChannels(fcBody).map {
                                    it.copy(
                                        category = "Fancode",
                                        isJioTv = false
                                    )
                                }
                            } else {
                                emptyList()
                            }
                        } catch (_: Exception) {
                            emptyList()
                        }
                    }

                    val sonyDeferred = async {
                        try {
                            val timestamp = System.currentTimeMillis()
                            val sonyUrl = "https://raw.githubusercontent.com/sportlive18/Sonyliv-Playlist-Autoupdate/main/sony.m3u?t=$timestamp"
                            val sonyReq = Request.Builder()
                                .url(sonyUrl)
                                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                                .header("Pragma", "no-cache")
                                .build()
                            val sonyResp = liveHttpClient.newCall(sonyReq).execute()
                            if (sonyResp.isSuccessful) {
                                val sonyBody = sonyResp.body?.string() ?: ""
                                parseM3uChannels(sonyBody)
                            } else {
                                emptyList()
                            }
                        } catch (_: Exception) {
                            emptyList()
                        }
                    }

                    val manishDeferred = async {
                        try {
                            val (manishList, _, _) = fetchManishWorkerChannels()
                            manishList.mapNotNull { item ->
                                val name = item.name?.trim() ?: return@mapNotNull null
                                val id = item.id?.trim()?.ifBlank { null }
                                    ?: "mw-${name.lowercase().replace(Regex("[^a-z0-9]"), "-")}"
                                val url = item.url?.trim() ?: ""
                                if (url.isBlank()) return@mapNotNull null
                                val rawCategory = item.category?.trim()?.ifBlank { null }
                                    ?: item.cat?.trim()?.ifBlank { null }
                                    ?: "General"
                                val cleanCategory = when {
                                    rawCategory.contains("sports", ignoreCase = true) -> "Sports"
                                    rawCategory.contains("sunnxt", ignoreCase = true) -> "Entertainment"
                                    rawCategory.contains("streamx", ignoreCase = true) -> "Entertainment"
                                    rawCategory.equals("none", ignoreCase = true) || rawCategory.equals("unknown", ignoreCase = true) -> "General"
                                    else -> rawCategory
                                }
                                UnifiedChannel(
                                    id = id,
                                    name = name,
                                    logo = item.logo?.trim(),
                                    category = cleanCategory,
                                    streamUrl = url,
                                    isJioTv = true,
                                    directKeyId = item.keyId?.trim(),
                                    directKey = item.key?.trim(),
                                    directCookie = item.cookie?.trim(),
                                    headers = item.headers.orEmpty(),
                                    isDirectWorker = true
                                )
                            }
                        } catch (_: Exception) {
                            emptyList()
                        }
                    }

                    // Open iptv-org India list. It used to be the separate "India" entry; it now
                    // feeds the same unified India collection and never blocks the other sources.
                    val iptvDeferred = async {
                        try {
                            val iptvReq = Request.Builder()
                                .url("https://iptv-org.github.io/iptv/countries/in.m3u")
                                .build()
                            val iptvResp = liveHttpClient.newCall(iptvReq).execute()
                            if (iptvResp.isSuccessful) {
                                val iptvBody = iptvResp.body?.string() ?: ""
                                parseM3uChannels(iptvBody)
                            } else {
                                emptyList()
                            }
                        } catch (_: Exception) {
                            emptyList()
                        }
                    }

                    val (jioChannels, jioList) = jioDeferred.await()
                    val fancodeChannels = fancodeDeferred.await()
                    val rawSony = sonyDeferred.await()
                    val manishChannels = manishDeferred.await()
                    val iptvChannels = iptvDeferred.await()

                    // India must never become unusable: only report failure when every source
                    // failed to yield at least one channel.
                    if (jioChannels.isEmpty() && manishChannels.isEmpty() && rawSony.isEmpty() &&
                        fancodeChannels.isEmpty() && iptvChannels.isEmpty()
                    ) {
                        throw Exception("Indian channel sources are unreachable right now")
                    }

                    val mappedSonyChannels = rawSony.map { ch ->
                        val mappedLogo = resolveSonyLogoFromJio(ch.name, jioList)
                            ?: ch.logo?.takeIf { it.isNotBlank() }
                            ?: getSonyChannelLogo(ch.name)
                        ch.copy(
                            category = "Sony",
                            logo = mappedLogo,
                            isJioTv = false
                        )
                    }

                    mergeIndianChannels(listOf(jioChannels, manishChannels, mappedSonyChannels, fancodeChannels, iptvChannels))
                } else {
                    // M3U stream catalog from iptv-org
                    val countryParam = selectedCountryCode.lowercase()
                    val url = "https://iptv-org.github.io/iptv/countries/$countryParam.m3u"
                    val req = Request.Builder().url(url).build()
                    val resp = liveHttpClient.newCall(req).execute()
                    if (!resp.isSuccessful) {
                        throw Exception("No playlist available for $selectedCountryName")
                    }
                    val m3uContent = resp.body?.string() ?: ""
                    parseM3uChannels(m3uContent).distinctBy { it.id to it.name }
                }
            }
            channels = fetchedChannels
        } catch (e: Exception) {
            errorMessage = e.localizedMessage ?: "Failed to load channels"
        } finally {
            isLoading = false
        }
    }

    val favorites by viewModel.favoriteChannels.collectAsState()
    val saved = remember(favorites, selectedCountryCode) { favorites.filter { it.country == selectedCountryCode }.associateBy { it.channelKey } }
    fun key(ch: UnifiedChannel): String {
        val source = when {
            ch.isDirectWorker -> "worker"
            ch.isJioTv -> "jio"
            selectedCountryCode == "IN" -> ch.category
            else -> "iptv"
        }
        return "$selectedCountryCode|$source|${ch.favoriteId ?: ch.id}"
    }
    val missing = remember(saved, channels) { saved - channels.map { key(it) }.toSet() }

    // Dynamic Categories extracted from the current channel list
    val categories = remember(channels) {
        val list = mutableListOf("All", "Favorites")
        val parsedCategories = channels.map { it.category }
            .filter { it.isNotBlank() && !it.equals("general", ignoreCase = true) }
            .distinct()
            .sorted()
        list.addAll(parsedCategories)
        list
    }

    // Filter channels by Category and Search query
    val filteredChannels = remember(channels, selectedCategory, searchQuery, saved) {
        channels.filter { ch ->
            val matchesCategory = (selectedCategory == "Favorites" && key(ch) in saved) || selectedCategory == "All" || ch.category.equals(selectedCategory, ignoreCase = true)
            val matchesSearch = searchQuery.isBlank() || ch.name.contains(searchQuery, ignoreCase = true)
            matchesCategory && matchesSearch
        }
    }

    // Group filtered channels by category for "All" view
    val groupedChannels = remember(filteredChannels, selectedCategory) {
        if (selectedCategory == "All") {
            filteredChannels.groupBy { it.category }
        } else {
            emptyMap()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 10.dp)
        ) {
            // Header: Live TV + Channel Count + Country Selector Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(20.dp)
                            .background(CinematicRed, RoundedCornerShape(2.dp))
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Live TV",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${channels.size} channels",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                }

                // Country Selector Pill (Flag + ISO Code)
                Row(
                    modifier = Modifier
                        .liquidGlass(20.dp, alpha = 0.34f)
                        .clickable { showCountryDialog = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Public,
                        contentDescription = "Country",
                        tint = TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = selectedCountryFlag, fontSize = 14.sp)
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = selectedCountryCode,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Search Box
            OutlinedTextField(
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                    viewModel.rememberSearch("Live TV", searchQuery)
                    defaultKeyboardAction(androidx.compose.ui.text.input.ImeAction.Done)
                }),
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .liquidGlass(24.dp, alpha = 0.30f),
                placeholder = { Text("Search channel...", color = TextSecondary, fontSize = 13.sp) },
                leadingIcon = {
                    Icon(Icons.Filled.Search, contentDescription = "Search", tint = TextSecondary, modifier = Modifier.size(20.dp))
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear", tint = TextSecondary)
                        }
                    }
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(24.dp)
            )

            if (searchQuery.isBlank()) RecentSearches(viewModel, "Live TV") { searchQuery = it }
            if (selectedCategory == "Favorites" && !isLoading && errorMessage == null && missing.isNotEmpty()) {
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                    items(missing.values.toList()) { favorite ->
                        InputChip(selected = true,
                            onClick = { viewModel.toggleChannel(favorite.channelKey, favorite.country, favorite.name, true) },
                            label = { Text("${favorite.name} · Unavailable") },
                            trailingIcon = { Icon(Icons.Filled.Close, "Remove favorite") })
                    }
                }
            }
            // Category Tabs Bar
            if (categories.size > 1) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(categories) { cat ->
                        LiquidFilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = cat
                        )
                    }
                }
            }

            // Main Channel List / Grid
            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LiquidDots(dotSize = 8.dp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Loading $selectedCountryName channels...", color = TextSecondary, fontSize = 14.sp)
                    }
                }
            } else if (errorMessage != null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = CinematicRed, modifier = Modifier.size(46.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Could Not Load Channels", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(errorMessage ?: "", color = TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = {
                                selectedCountryCode = selectedCountryCode // Re-trigger LaunchedEffect
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CinematicRed),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Retry")
                        }
                    }
                }
            } else if (filteredChannels.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.TvOff, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(46.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("No channels found", color = TextSecondary, fontSize = 15.sp)
                    }
                }
            } else if (selectedCategory == "All" && searchQuery.isBlank()) {
                // Grouped by Category View (Matching Screenshot 1)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 80.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    groupedChannels.forEach { (catName, catChannels) ->
                        item(key = catName) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = catName,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                                )

                                // 3-column channel cards grid
                                val rows = catChannels.chunked(3)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    rows.forEach { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            rowItems.forEach { channel ->
                                                Box(modifier = Modifier.weight(1f)) {
                                                    ChannelItemCard(
                                                        favorite = key(channel) in saved,
                                                        onStar = { viewModel.toggleChannel(key(channel), selectedCountryCode, channel.name, key(channel) in saved) },
                                                        channel = channel,
                                                        onClick = {
                                                            viewModel.rememberSearch("Live TV", searchQuery)
                                                            viewModel.isLiveTvPlaying = true
                                                            activePlayingChannel = channel
                                                        }
                                                    )
                                                }
                                            }
                                            // Fill remaining slots in row if less than 3
                                            for (i in 0 until (3 - rowItems.size)) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Flat Grid when filtered by specific category or search query
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 80.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(filteredChannels, key = { index, channel -> "${channel.id}_${channel.name}_$index" }) { _, channel ->
                        ChannelItemCard(
                            favorite = key(channel) in saved,
                            onStar = { viewModel.toggleChannel(key(channel), selectedCountryCode, channel.name, key(channel) in saved) },
                            channel = channel,
                            onClick = {
                                viewModel.rememberSearch("Live TV", searchQuery)
                                viewModel.isLiveTvPlaying = true
                                activePlayingChannel = channel
                            }
                        )
                    }
                }
            }
        }

        // Select Country Dialog (Matching Screenshot 2)
        if (showCountryDialog) {
            SelectCountryDialog(
                currentSelectedCode = selectedCountryCode,
                onDismiss = { showCountryDialog = false },
                onSelectCountry = { country ->
                    selectedCountryCode = country.code
                    selectedCountryName = country.name
                    selectedCountryFlag = country.flag ?: "🌐"
                    prefs.edit()
                        .putString("selected_country_code", country.code)
                        .putString("selected_country_name", country.name)
                        .putString("selected_country_flag", country.flag ?: "🌐")
                        .apply()
                    showCountryDialog = false
                }
            )
        }

        // Live Stream Player Dialog (Zero Timing / Scrub Bars)
        AnimatedVisibility(
            visible = activePlayingChannel != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val channel = activePlayingChannel
            if (channel != null) {
                UnifiedLiveTvPlayerDialog(
                    channel = channel,
                    channels = filteredChannels,
                    onSelectChannel = { activePlayingChannel = it },
                    onDismiss = {
                        activePlayingChannel = null
                        viewModel?.isLiveTvPlaying = false
                    }
                )
            }
        }
    }
}

/**
 * Fast M3U Parser for IPTV-org playlists
 */
private fun parseM3uChannels(content: String): List<UnifiedChannel> {
    val channels = mutableListOf<UnifiedChannel>()
    val lines = content.lines()
    val tvgId = Regex("""tvg-id="([^"]+)"""")
    var channelId: String? = null
    var currentName = ""
    var currentLogo: String? = null
    var currentGroup = "General"
    val headers = mutableMapOf<String, String>()

    val logoRegex = Regex("""tvg-logo="([^"]*)"""")
    val groupRegex = Regex("""group-title="([^"]*)"""")

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("#EXTINF:")) {
            headers.clear()
            channelId = tvgId.find(trimmed)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
            currentLogo = logoRegex.find(trimmed)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
            val rawGroup = groupRegex.find(trimmed)?.groupValues?.get(1)?.trim() ?: ""
            // Clean multi-group titles (take the first if separated by semicolon)
            currentGroup = rawGroup.split(";").firstOrNull()?.trim()?.ifBlank { "General" } ?: "General"
            val commaIdx = trimmed.lastIndexOf(',')
            currentName = if (commaIdx != -1) trimmed.substring(commaIdx + 1).trim() else "Live Channel"
        } else if (trimmed.startsWith("#EXTVLCOPT:http-referrer=")) {
            headers["Referer"] = trimmed.substringAfter('=')
        } else if (trimmed.startsWith("#EXTVLCOPT:http-user-agent=")) {
            headers["User-Agent"] = trimmed.substringAfter('=')
        } else if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            if (currentName.isNotEmpty()) {
                channels.add(
                    UnifiedChannel(
                        id = trimmed,
                        favoriteId = channelId,
                        name = currentName,
                        logo = currentLogo,
                        category = currentGroup,
                        streamUrl = trimmed,
                        headers = headers.toMap(),
                        isJioTv = false
                    )
                )
            }
            currentName = ""
            currentLogo = null
            currentGroup = "General"
        }
    }
    return channels.distinctBy { it.id to it.name }
}

private fun resolveSonyLogoFromJio(name: String, jioList: List<LiveChannelItem>): String? {
    val clean = name.lowercase().filter { it.isLetterOrDigit() }
    
    // 1. Direct exact clean match from Jio TV channel list
    for (ch in jioList) {
        val jClean = ch.name.lowercase().filter { it.isLetterOrDigit() }
        if (jClean == clean && !ch.logo.isNullOrBlank()) {
            return ch.logo
        }
    }

    // 2. Filter Sony/SET channels in Jio catalog
    val sonyJio = jioList.filter { 
        (it.name.contains("Sony", ignoreCase = true) || it.name.contains("SET", ignoreCase = true)) && !it.logo.isNullOrBlank() 
    }

    // Numbered sports channels ("Ten 1", "Ten 2", "Ten 3", "Ten 4", "Ten 5")
    for (d in listOf("1", "2", "3", "4", "5")) {
        if ("ten$d" in clean || "ten $d" in name.lowercase()) {
            for (ch in sonyJio) {
                val jn = ch.name.lowercase()
                if ("ten $d" in jn || "ten$d" in jn || "sports $d" in jn || "sports$d" in jn) {
                    return ch.logo
                }
            }
        }
    }

    // Keywords among Sony Jio channels
    val keywords = listOf("marathi", "pal", "aath", "yay", "max2", "max", "wah", "pix", "sab", "set", "earth", "bbc")
    for (kw in keywords) {
        if (kw in clean) {
            for (ch in sonyJio) {
                val jClean = ch.name.lowercase().filter { it.isLetterOrDigit() }
                if (kw in jClean) {
                    return ch.logo
                }
            }
        }
    }
    return null
}

private fun getSonyChannelLogo(name: String): String {
    val n = name.lowercase()
    return when {
        "set hd" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/Sony_HD.png"
        "sab" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonySAB.png"
        "marathi" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyMarathi.png"
        "pal" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyPAL.png"
        "aath" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyAATH.png"
        "yay" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyYAYHin.png"
        "max 2" in n || "max2" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyMAX2.png"
        "max" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyMAX.png"
        "wah" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyWAH.png"
        "pix" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyPIX.png"
        "ten 1" in n -> "https://jiotvimages.cdn.jio.com/dare_images/images/Ten_HD.png"
        "ten 2" in n -> "https://jiotvimages.cdn.jio.com/dare_images/images/Ten2_HD.png"
        "ten 3" in n -> "https://jiotvimages.cdn.jio.com/dare_images/images/Ten3_HD.png"
        "ten 4" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyLivSports4Kan.png"
        "ten 5" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyLIV_Sports_5.png"
        "bbc" in n || "earth" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyBBCEarthEng.png"
        else -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/Sony_HD.png"
    }
}

@Composable
fun ChannelItemCard(
    favorite: Boolean,
    onStar: () -> Unit,
    channel: UnifiedChannel,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(125.dp)
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Channel Logo Area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                if (!channel.logo.isNullOrBlank()) {
                    AsyncImage(
                        model = channel.logo,
                        contentDescription = channel.name,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp),
                        contentScale = ContentScale.Fit,
                        placeholder = androidx.compose.ui.graphics.painter.ColorPainter(Color(0xFF1E1E22)),
                        error = androidx.compose.ui.graphics.painter.ColorPainter(Color(0xFF1E1E22))
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Tv,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(28.dp)
                    )
                }
                IconButton(onClick = onStar, modifier = Modifier.align(Alignment.TopEnd).size(36.dp)
                    .background(ObsidianCard.copy(alpha = .9f), androidx.compose.foundation.shape.CircleShape)) {
                    Icon(if (favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                        if (favorite) "Remove favorite" else "Favorite channel", tint = if (favorite) com.example.ui.theme.GlassHighlight else TextSecondary)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Channel Name
            Text(
                text = channel.name,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Select Country Dialog (alphabetical list with the single unified India entry)
 */
@Composable
fun SelectCountryDialog(
    currentSelectedCode: String,
    onDismiss: () -> Unit,
    onSelectCountry: (CountryItem) -> Unit
) {
    var countries by remember { mutableStateOf<List<CountryItem>>(cachedCountries ?: emptyList()) }
    var isLoading by remember { mutableStateOf(countries.isEmpty()) }
    var countrySearch by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        if (countries.isEmpty()) {
            try {
                val list = withContext(Dispatchers.IO) {
                    val req = Request.Builder().url("https://iptv-org.github.io/api/countries.json").build()
                    val resp = liveHttpClient.newCall(req).execute()
                    val body = resp.body?.string() ?: ""
                    val listType = Types.newParameterizedType(List::class.java, CountryItem::class.java)
                    val adapter = moshi.adapter<List<CountryItem>>(listType)
                    val rawList = adapter.fromJson(body) ?: emptyList()

                    // Build list with the unified India entry: it loads the Jio/FanCode/Sony/worker
                    // collections and the iptv-org India list together into one channel set.
                    val result = mutableListOf<CountryItem>()
                    rawList.forEach { c ->
                        if (c.code.equals("IN", ignoreCase = true)) {
                            result.add(CountryItem(name = "India", code = "IN", flag = "🇮🇳"))
                        } else {
                            result.add(c)
                        }
                    }
                    // Sort alphabetically by country name
                    result.sortedBy { it.name }
                }
                cachedCountries = list
                countries = list
            } catch (_: Exception) {}
            isLoading = false
        }
    }

    val filtered = remember(countries, countrySearch) {
        if (countrySearch.isBlank()) countries else {
            countries.filter {
                it.name.contains(countrySearch, ignoreCase = true) || it.code.contains(countrySearch, ignoreCase = true)
            }
        }
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .fillMaxHeight(0.85f),
            colors = CardDefaults.cardColors(containerColor = ObsidianCard),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Text(
                    text = "Select Country",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = countrySearch,
                    onValueChange = { countrySearch = it },
                    placeholder = { Text("Search country...", color = TextSecondary, fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CinematicRed,
                        unfocusedBorderColor = Color.DarkGray,
                        focusedContainerColor = Color.Black.copy(alpha = 0.3f),
                        unfocusedContainerColor = Color.Black.copy(alpha = 0.3f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = CinematicRed, modifier = Modifier.size(32.dp))
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(filtered, key = { index, country -> "${country.code}_${country.name}_$index" }) { _, country ->
                            val isSelected = currentSelectedCode == country.code
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) CinematicRed.copy(alpha = 0.15f) else Color.Transparent)
                                    .clickable { onSelectCountry(country) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = country.flag ?: "🌐",
                                        fontSize = 20.sp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = country.name,
                                        fontSize = 15.sp,
                                        color = if (isSelected) CinematicRed else TextPrimary,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = country.code,
                                    fontSize = 13.sp,
                                    color = TextSecondary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = "Close",
                            color = CinematicRed,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        }
    }
}

data class LiveAudioTrackItem(
    val language: String,
    val displayName: String,
    val isSelected: Boolean
)

/**
 * Advanced Live TV Player:
 * - PiP (Picture in Picture)
 * - Channel Surfing (Next / Previous buttons & Double-Tap gestures)
 * - Touch Lock mode (locks controls against accidental touches)
 * - Stream Reload / Reconnect button
 * - Audio Track Selector (Hindi, English, Regional languages)
 * - Video Stream Resolution badge (1080p FHD, 720p HD, etc.)
 * - Aspect Ratio toggle (Fit / Zoom / Stretch)
 * - Immersive Landscape Fullscreen (hides Android system bars)
 * - In-Player Searchable Quick Channel Drawer
 * - Keep Screen Awake
 * - Zero timing & zero scrub bars
 */
@OptIn(UnstableApi::class)
@Composable
fun UnifiedLiveTvPlayerDialog(
    channel: UnifiedChannel,
    channels: List<UnifiedChannel> = emptyList(),
    onSelectChannel: (UnifiedChannel) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember { context as? android.app.Activity }
    val dialogView = LocalView.current
    val playerCoroutineScope = rememberCoroutineScope()

    var attemptCount by remember(channel.id) { mutableStateOf(1) }
    // Rotates through the alternate playable URLs collected for this channel from the other
    // Indian collections; kept separate from attemptCount so switching source does not consume
    // the retry budget meant for one source.
    var alternateAttempt by remember(channel.id) { mutableStateOf(0) }
    var streamResolutionKey by remember { mutableStateOf(0L) }

    LaunchedEffect(channel.id) {
        attemptCount = 1
        alternateAttempt = 0
    }

    var isResolving by remember { mutableStateOf(true) }
    var resolveError by remember { mutableStateOf<String?>(null) }
    var areControlsVisible by remember { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var isPlayingStream by remember { mutableStateOf(true) }
    var showChannelDrawer by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    val display = rememberDisplayPreferences()
    var captionsOff by remember { mutableStateOf(false) }

    // Stream info & audio tracks
    var videoResolution by remember { mutableStateOf<String?>(null) }
    var showAudioDialog by remember { mutableStateOf(false) }


    // Channel surfing calculation
    val currentIndex = remember(channel.id, channels) {
        channels.indexOfFirst { it.id == channel.id }
    }
    val prevChannel = remember(currentIndex, channels) {
        if (channels.isNotEmpty() && currentIndex != -1) {
            val pIdx = if (currentIndex > 0) currentIndex - 1 else channels.size - 1
            channels[pIdx]
        } else null
    }
    val nextChannel = remember(currentIndex, channels) {
        if (channels.isNotEmpty() && currentIndex != -1) {
            val nIdx = if (currentIndex < channels.size - 1) currentIndex + 1 else 0
            channels[nIdx]
        } else null
    }

    // Double tap feedback state
    var doubleTapActionText by remember { mutableStateOf<String?>(null) }
    var doubleTapActionSide by remember { mutableStateOf<String?>(null) }
    var gestureAnimTrigger by remember { mutableStateOf(0L) }

    // Surfaces surround up-mixing and playback settings for Live TV too, using the same audio
    // processor instance the renderers already own so the sheet's controls act on the live sink.
    val surroundProcessor = remember { SurroundAudioProcessor() }

    // Live TV uses the same decoder selection / fallback renderers as the on-demand player so
    // channels that only decode with a software (or a specific hardware) codec still start.
    val exoPlayer = remember(display.decoder) {
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            // Live TV must start quickly. A 20 s minimum buffer made a healthy but slow
            // Indian CDN edge look like a dead channel for half a minute, and the old
            // 22 s watchdog could fire while that buffer was still filling. A short
            // start threshold plus a modest forward buffer starts playback in seconds
            // while still absorbing normal jitter.
            .setBufferDurationsMs(
                /* minBufferMs = */ 6000,
                /* maxBufferMs = */ 30000,
                /* bufferForPlaybackMs = */ 1200,
                /* bufferForPlaybackAfterRebufferMs = */ 2000
            )
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .setRenderersFactory(renderers(context, display.decoder, surroundProcessor))
            .setSeekBackIncrementMs(10_000L)
            .setSeekForwardIncrementMs(10_000L)
            .build().apply {
                playWhenReady = true
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setPreferredAudioLanguages("hi", "hin", "en", "eng")
                    .build()
            }
    }

    // Keep screen awake flag on dialog window
    DisposableEffect(dialogView) {
        val window = activity?.window
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // System bars immersive mode handling
    fun updateSystemBars(immersive: Boolean) {
        activity?.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, !immersive)
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (immersive) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Handle orientation and immersive mode changes
    LaunchedEffect(isFullscreen) {
        if (isFullscreen) {
            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            updateSystemBars(true)
        } else {
            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            updateSystemBars(false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            updateSystemBars(false)
        }
    }

    // Release exactly the player instance this composition owns. Keying on the player (instead of
    // Unit) also releases the previous instance if the decoder preference rebuilds it mid-session,
    // which keeps codec/tuner resources from leaking between channels.
    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            exoPlayer.release()
        }
    }

    // Feedback badge dismiss timer
    LaunchedEffect(gestureAnimTrigger) {
        if (gestureAnimTrigger > 0L) {
            kotlinx.coroutines.delay(850)
            doubleTapActionSide = null
            doubleTapActionText = null
        }
    }

    // Auto-hide controls after 4.5s
    LaunchedEffect(areControlsVisible, isPlayingStream, showChannelDrawer, showAudioDialog, isLocked) {
        if (areControlsVisible && isPlayingStream && !showChannelDrawer && !showAudioDialog && !isLocked) {
            kotlinx.coroutines.delay(4500)
            areControlsVisible = false
        }
    }

    // Retry budget: 4 attempts with a growing pause. Live channel tokens (__hdnea__) are short
    // lived, so a retry must re-resolve the stream instead of replaying the failed manifest.
    val maxAttempts = 4
    var stallJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    // Single registered player listener to avoid memory leaks & duplicate callbacks
    DisposableEffect(exoPlayer, channel.id) {
        val analytics = object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onLoadError(
                eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
                error: java.io.IOException,
                wasCanceled: Boolean
            ) {
                val status = generateSequence<Throwable>(error) { it.cause }
                    .filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>()
                    .firstOrNull()?.responseCode
                android.util.Log.w("CineVaultLive", "Load type=${mediaLoadData.dataType} http=$status error=${error.javaClass.simpleName} cancelled=$wasCanceled")
            }
        }
        exoPlayer.addAnalyticsListener(analytics)
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                android.util.Log.w("CineVaultLive", "First frame rendered")
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    stallJob?.cancel()
                    isResolving = false
                    isPlayingStream = true
                    attemptCount = 1
                    resolveError = null
                } else if (state == Player.STATE_BUFFERING) {
                    isResolving = true
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                stallJob?.cancel()
                // Decoder and DRM failures are deterministic: retrying the same stream produces the
                // same failure, so report an honest reason instead of burning the retry budget.
                val cryptoError = generateSequence<Throwable>(error) { it.cause }.filterIsInstance<android.media.MediaCodec.CryptoException>().firstOrNull()
                val drmFailure = cryptoError != null || error.errorCode in 6000..6999
                val isDeterministic = drmFailure || error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR
                // An HTTP 404 means the channel is gone; a 403 usually means the token expired, so
                // only the 403 case is worth re-resolving.
                val httpCode = generateSequence<Throwable>(error) { it.cause }
                    .filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>()
                    .firstOrNull()?.responseCode
                val denied = httpCode in listOf(401, 403, 451)
                val isGone = httpCode == 404 || httpCode == 410
                if (!isDeterministic && !isGone) {
                    // Try the other Indian collection's stream for this channel before spending a
                    // retry on the same source that just failed.
                    val alternateCount = if (denied) 0 else channel.alternateSources.size
                    if (alternateAttempt < alternateCount) {
                        alternateAttempt++
                        isResolving = true
                        playerCoroutineScope.launch {
                            kotlinx.coroutines.delay(900L)
                            streamResolutionKey = System.currentTimeMillis()
                        }
                        return
                    }
                }
                if (!denied && !isDeterministic && !isGone && attemptCount < maxAttempts) {
                    attemptCount++
                    alternateAttempt = 0
                    isResolving = true
                    playerCoroutineScope.launch {
                        // Back off a little longer after each failure so a recovering token
                        // endpoint or CDN edge has time to settle.
                        val pause = when (attemptCount) {
                            2 -> 1200L
                            3 -> 2600L
                            else -> 4200L
                        }
                        kotlinx.coroutines.delay(pause)
                        streamResolutionKey = System.currentTimeMillis()
                    }
                } else {
                    val reason = when {
                        cryptoError?.errorCode == android.media.MediaCodec.CryptoException.ERROR_NO_KEY ->
                            "The broadcaster license for this stream is unavailable"
                        error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR ->
                            "The channel's protected stream could not be authorised"
                        error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED ->
                            "This device does not support the channel's protection"
                        drmFailure -> "The protected stream could not be authorised (${error.errorCodeName})"
                        isDeterministic -> "This device cannot decode the channel's video format"
                        httpCode == 404 || httpCode == 410 -> "This channel is currently offline"
                        httpCode == 403 || httpCode == 401 -> "The channel server denied access (HTTP $httpCode)"
                        httpCode == 451 -> "The broadcaster reports a legal restriction (HTTP 451)"
                        error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                            "The channel server refused the request (HTTP error)"
                        error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                            "Network connection to the channel failed"
                        error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
                            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                            "The channel stream is malformed or offline"
                        else -> error.message ?: "Unknown playback error"
                    }
                    resolveError = "Unable to play this channel. $reason. Try another channel or retry shortly."
                    isResolving = false
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.height > 0) {
                    videoResolution = when {
                        videoSize.height >= 1080 -> "1080p FHD"
                        videoSize.height >= 720 -> "720p HD"
                        videoSize.height >= 480 -> "480p"
                        else -> "${videoSize.height}p"
                    }
                }
            }

        }

        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.removeAnalyticsListener(analytics)
            stallJob?.cancel()
        }
    }

    // Stall watchdog: a live stream that stays buffering without reaching READY is dead even
    // though ExoPlayer has not raised an error yet. Buffering that is still making progress is
    // given more time, so a genuinely slow channel is not killed mid-startup.
    LaunchedEffect(isResolving, channel.id, streamResolutionKey) {
        stallJob?.cancel()
        if (isResolving && resolveError == null) {
            stallJob = playerCoroutineScope.launch {
                var lastBuffered = -1L
                var idleFor = 0L
                while (isActive) {
                    kotlinx.coroutines.delay(2_500L)
                    if (exoPlayer.playbackState == Player.STATE_READY) break
                    // Resolution has its own HTTP deadlines. There can only be player
                    // buffer progress after a media source has been prepared.
                    if (exoPlayer.playbackState != Player.STATE_BUFFERING) continue
                    val buffered = exoPlayer.bufferedPosition
                    idleFor = if (buffered > lastBuffered) 0L else idleFor + 2_500L
                    lastBuffered = buffered
                    if (idleFor < 15_000L) continue

                    if (alternateAttempt < channel.alternateSources.size) {
                        alternateAttempt++
                        streamResolutionKey = System.currentTimeMillis()
                    } else if (attemptCount < maxAttempts) {
                        attemptCount++
                        alternateAttempt = 0
                        streamResolutionKey = System.currentTimeMillis()
                    } else {
                        resolveError = "Unable to play this channel. The stream stopped responding. Try another channel or retry shortly."
                        isResolving = false
                    }
                    break
                }
            }
        }
    }

    // Reconnect / Reload stream function
    fun reloadCurrentStream() {
        attemptCount = 1
        alternateAttempt = 0
        streamResolutionKey = System.currentTimeMillis()
    }

    // Resolve stream and initiate playback whenever channel changes or retry/reload triggered
    LaunchedEffect(channel.id, streamResolutionKey, exoPlayer) {
        isResolving = true
        resolveError = null
        videoResolution = null
        exoPlayer.stop()
        exoPlayer.clearMediaItems()

        val source = channel.alternateSources.getOrNull(alternateAttempt - 1) ?: channel
        var resolvedData: ResolvedLiveSource? = null
        var lastException: Exception? = null

        try {
            resolvedData = withContext(Dispatchers.IO) {
                if (source.isJioTv) {
                    var url: String? = null
                    // Second-best URL for this channel, tried on the retry attempts when the
                    // preferred one keeps failing on the device. Sources disagree for part of the
                    // catalogue: the details endpoint and the playlist can publish different CDN
                    // paths for the same id, and only one of them may be among the signed edges.
                    var alternateUrl: String? = null
                    val keysMap = mutableMapOf<String, String>()
                    var drm: LiveDrmInfo? = null
                    var sourceHeaders = source.headers
                    var primaryApiSucceeded = false
                    var primaryApiError: Exception? = null
                    // The signed Jio CDN token travels as a Cookie header, never as query
                    // parameter; see ResolvedLiveSource.sessionToken.
                    var sessionToken: String? = null

                    // Attempts alternate between the primary resolution path and the cached
                    // backup playlists. From the 3rd attempt on the local catalogs are refreshed,
                    // because their __hdnea__ tokens expire after a few minutes and a stale token
                    // is the single most common reason a channel "fails after several attempts".
                    val tryPrimary = source.isDirectWorker || alternateAttempt > 0 || attemptCount != 2
                    val forceRefreshCatalogs = attemptCount >= 3

                    // Branch A: Direct Worker channel (e.g. Sun TV network, ETV, TNT Sports from Manish Worker)
                    if (source.isDirectWorker && source.streamUrl.isNotBlank() && tryPrimary) {
                        url = source.streamUrl

                        // Parse DRM ClearKey(s)
                        val dKeyId = source.directKeyId
                        val dKey = source.directKey
                        if (!dKeyId.isNullOrBlank() && dKeyId.contains(":")) {
                            dKeyId.split(",").forEach { pair ->
                                val parts = pair.split(":")
                                if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                                    keysMap[parts[0].trim()] = parts[1].trim()
                                }
                            }
                        } else if (!dKeyId.isNullOrBlank() && !dKey.isNullOrBlank()) {
                            keysMap[dKeyId] = dKey
                        }

                        // Only use session data supplied with this source. The CDN only honours
                        // the token in the Cookie header, so it is carried out of band instead of
                        // being appended to the signed URL.
                        val token = if (url.contains("__hdnea__")) {
                            url.substringAfter("__hdnea__=").substringBefore("&")
                        } else if (!source.directCookie.isNullOrBlank() && source.directCookie.contains("__hdnea__=") && !source.directCookie.contains("error code")) {
                            source.directCookie.substringAfter("__hdnea__=").substringBefore(";").trim()
                        } else ""
                        if (token.isNotBlank()) sessionToken = token

                        primaryApiSucceeded = true
                    }

                    // Branch B: Standard Jio channel
                    // 1st PRIORITY: Lovable API (if attemptCount == 1 and not already resolved)
                    if (!primaryApiSucceeded && tryPrimary) {
                        // The stream endpoint is keyed by the bare id while the visible catalogue
                        // publishes prefixed ids, so both forms are tried before giving up. Most
                        // encrypted channels answer the prefixed form with an empty source list
                        // but return a full source + ClearKey set for the bare form.
                        val detailIds = channelIdCandidates(source.id)
                        for (apiAttempt in 1..2) {
                            for (detailId in detailIds) {
                                try {
                                    val req = Request.Builder()
                                        .url("https://livetgtv.lovable.app/api/public/channels/$detailId")
                                        .build()
                                    val body = liveHttpClient.newCall(req).execute().use { response ->
                                        if (response.code in listOf(401, 403, 451)) throw ChannelAccessDenied(response.code)
                                        if (!response.isSuccessful) throw java.io.IOException("Channel catalogue returned HTTP ${response.code}")
                                        response.body?.string() ?: throw java.io.IOException("Empty channel response")
                                    }
                                    val adapter = moshi.adapter(LiveChannelDetailsResponse::class.java)
                                    val details = adapter.fromJson(body) ?: throw Exception("Failed to parse channel info")

                                    // The two id namespaces overlap imperfectly: a bare id usually
                                    // names the same property but the provider records it with a
                                    // different label spelling ("Sony Entertainment Television" vs
                                    // "SET HD", "Raj Musix Malayalam" vs "Raj Music Malayalam") and
                                    // sometimes a different category ("JUS Hindi HD" is filed as
                                    // Punjabi on one form and News on the other). Those are aliases
                                    // and must still play, so a bare-id hit is rejected only when it
                                    // is neither name-related nor in the same category - i.e. when it
                                    // genuinely points at an unrelated channel.
                                    if (detailId != source.id) {
                                        val requested = normalizeChannelName(source.name)
                                        val returned = normalizeChannelName(details.name.orEmpty())
                                        val nameRelated = requested.isEmpty() || returned.isEmpty() ||
                                            requested == returned || requested.contains(returned) || returned.contains(requested)
                                        val sameCategory = !source.category.isNullOrBlank() &&
                                            source.category.equals(details.category, ignoreCase = true)
                                        if (!nameRelated && !sameCategory) {
                                            throw Exception("Channel id $detailId resolves to a different channel")
                                        }
                                    }

                                    val sourceUrl = details.sources?.firstOrNull()
                                    if (sourceUrl.isNullOrBlank()) throw Exception("No stream source available")
                                    url = sourceUrl
                                    drm = details.drm
                                    sourceHeaders = details.headers.orEmpty()

                                    // 1. Primary API clearKeys map (format: {"keyId": "key"})
                                    details.drm?.clearKeys?.forEach { (kid, k) ->
                                        if (kid.isNotBlank() && k.isNotBlank()) {
                                            keysMap[kid] = k
                                        }
                                    }

                                    // 2. Primary API keyId & key fields
                                    if (keysMap.isEmpty()) {
                                        val kId = details.drm?.keyId
                                        val k = details.drm?.key
                                        if (!kId.isNullOrBlank() && !k.isNullOrBlank()) {
                                            keysMap[kId] = k
                                        }
                                    }

                                    primaryApiSucceeded = true
                                    break
                                } catch (e: Exception) {
                                    if (e is ChannelAccessDenied || e is kotlinx.coroutines.CancellationException) throw e
                                    primaryApiError = e
                                }
                            }
                            if (primaryApiSucceeded) break
                            if (apiAttempt == 1) {
                                kotlinx.coroutines.delay(1200)
                            }
                        }
                    }

                    // 1.5 PRIORITY: public playlist ClearKey keys and signed session cookie.
                    // This playlist is the authoritative credential source for the encrypted Jio
                    // properties: it publishes the ClearKey pairs, the per-channel `__hdnea__`
                    // token and the required player identity. It is consulted unconditionally -
                    // not only when the details endpoint already produced a URL - because the
                    // details endpoint returns no source at all for a large part of the catalogue
                    // while the playlist entry is complete and directly playable.
                    if (tryPrimary) {
                        try {
                            val (pById, pByName) = fetchPlaylistChannels(forceRefresh = forceRefreshCatalogs)
                            val normName = normalizeChannelName(source.name)
                            // Catalogue ids are prefixed ("jo-1142") while playlist tvg-ids are
                            // bare ("1142"), so every id form is tried before falling back to the
                            // normalised channel name.
                            val idCandidates = channelIdCandidates(source.id)
                            val playlistById = idCandidates.firstNotNullOfOrNull { pById[it] }
                            val matchedPlaylist = playlistById ?: pByName[normName]
                            if (matchedPlaylist != null) {
                                // A name match is only a guess: popular and generic names (news
                                // channels, local broadcasters) repeat across the playlist. It is
                                // still worth using when the details endpoint had nothing, but it
                                // must not silently replace a URL the channel details endpoint
                                // published for THIS id; that URL is kept as the retry candidate.
                                val matchedById = playlistById != null
                                matchedPlaylist.keysMap.forEach { (kid, key) ->
                                    if (kid.isNotBlank() && key.isNotBlank()) keysMap[kid] = key
                                }
                                val playlistToken = matchedPlaylist.cookie
                                    ?.substringAfter("__hdnea__=")?.trim()
                                    ?.substringBefore('&')?.takeIf { it.isNotBlank() }
                                val playlistUrl = matchedPlaylist.url.trim()
                                // WDVLive / bpk-tv entries are the encrypted ones and their path is
                                // exactly what the CDN signed the token for, so prefer that URL over
                                // a details URL that may belong to a different CDN edge. A name-only
                                // match is not proof of identity, so it takes precedence only when
                                // the details endpoint published nothing for this id.
                                val preferPlaylistUrl = url == null ||
                                    (matchedById && playlistUrl.contains("bpk-tv"))
                                if (playlistUrl.isNotBlank() && preferPlaylistUrl) {
                                    // The playlist URL becomes the preferred one; keep whatever the
                                    // details endpoint had as the retry candidate.
                                    if (url != null && url != playlistUrl) alternateUrl = url
                                    url = playlistUrl
                                    primaryApiSucceeded = true
                                } else if (playlistUrl.isNotBlank() && url != null &&
                                    playlistUrl != url
                                ) {
                                    // The details URL stays primary because the playlist entry was
                                    // only a name match; it is still a valid second candidate.
                                    if (alternateUrl == null) alternateUrl = playlistUrl
                                }
                                if (playlistToken != null) sessionToken = playlistToken
                                if (matchedPlaylist.userAgent != null) {
                                    val merged = sourceHeaders.toMutableMap()
                                    merged["User-Agent"] = matchedPlaylist.userAgent
                                    sourceHeaders = merged
                                }
                            }
                        } catch (e: Exception) {
                            // Key material is best-effort here: an unreachable playlist must
                            // not abort a channel that otherwise resolved fine.
                            if (primaryApiError == null) primaryApiError = e
                        }
                    }

                    // 2nd PRIORITY (Fallback): Manish Worker API. Refreshed on later attempts so an
                    // expired cached token never blocks the fallback path.
                    if (!primaryApiSucceeded || url == null) {
                        try {
                            val (_, mById, mByName) = fetchManishWorkerChannels(forceRefresh = forceRefreshCatalogs)
                            val normName = source.name.lowercase().replace(Regex("[^a-z0-9]"), "")
                            val matchedManish = mById[source.id] ?: mByName[normName]

                            if (matchedManish != null && !matchedManish.url.isNullOrBlank()) {
                                var mUrl = matchedManish.url.trim()
                                val mKeyId = matchedManish.keyId?.trim()
                                val mKey = matchedManish.key?.trim()

                                if (!mKeyId.isNullOrBlank() && mKeyId.contains(":")) {
                                    mKeyId.split(",").forEach { pair ->
                                        val parts = pair.split(":")
                                        if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                                            keysMap[parts[0].trim()] = parts[1].trim()
                                        }
                                    }
                                } else if (!mKeyId.isNullOrBlank() && !mKey.isNullOrBlank()) {
                                    keysMap[mKeyId] = mKey
                                }

                                val token = if (mUrl.contains("__hdnea__")) {
                                    mUrl.substringAfter("__hdnea__=").substringBefore("&")
                                } else if (!matchedManish.cookie.isNullOrBlank() && matchedManish.cookie.contains("__hdnea__=") && !matchedManish.cookie.contains("error code")) {
                                    matchedManish.cookie.substringAfter("__hdnea__=").substringBefore(";").trim()
                                } else ""

                                if (token.isNotBlank()) sessionToken = token

                                url = mUrl
                                sourceHeaders = matchedManish.headers.orEmpty()
                                primaryApiSucceeded = true
                            }
                        } catch (e: Exception) {
                            // Keep the failure so the final error message can name the last real
                            // cause instead of a generic "failed to resolve".
                            if (primaryApiError == null) primaryApiError = e
                        }
                    }

                    // 3rd PRIORITY (Final Fallback): zio.m3u
                    if (!primaryApiSucceeded || url == null) {
                        val (zioById, zioByName) = fetchZioChannels(forceRefresh = forceRefreshCatalogs)
                        val normName = source.name.lowercase().replace(Regex("[^a-z0-9]"), "")
                        val matchedZio = zioById[source.id] ?: zioByName[normName]

                        if (matchedZio != null && matchedZio.url.isNotBlank()) {
                            val zioUrl = matchedZio.url
                            val token = matchedZio.token ?: ""
                            if (token.isNotBlank()) sessionToken = token
                            url = zioUrl
                            sourceHeaders = emptyMap()
                            keysMap.clear()
                            keysMap.putAll(matchedZio.keysMap)
                        } else {
                            throw primaryApiError ?: Exception("Failed to resolve channel from primary API, backup worker, and zio.m3u")
                        }
                    }

                    // The details endpoint and the playlist can disagree about the CDN path for
                    // the same channel, and a name-based playlist match may not be this channel at
                    // all. A dead manifest URL is terminal in the player (HTTP 404 means "channel
                    // gone", so no retry ever happens), so when two sources published different
                    // URLs for one channel the one the edge actually serves is chosen here.
                    val chosenUrl = if (url == null) null
                        else if (alternateUrl != null && alternateUrl != url) {
                            // Probe with the same player identity the player will use, since the
                            // CDN only serves the signed edges to the PlayTV client.
                            val probeUserAgent = sourceHeaders.entries
                                .firstOrNull { it.key.equals("User-Agent", true) }?.value
                                ?.trim()?.takeIf { it.isNotBlank() }
                                ?: "PlayTV/7.1.5 (Linux;Android 8.1.0) ExoPlayerLib/2.11.7"
                            choosePlayableUrl(url!!, listOf(alternateUrl), sessionToken, probeUserAgent)
                        } else url
                    ResolvedLiveSource(chosenUrl!!, keysMap, drm, sourceHeaders, sessionToken)
                } else {
                    ResolvedLiveSource(source.streamUrl, headers = source.headers)
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            lastException = e
        }

        if (resolvedData == null) {
            if (lastException !is ChannelAccessDenied && attemptCount < maxAttempts) {
                attemptCount++
                kotlinx.coroutines.delay(if (attemptCount >= 3) 3200L else 1800L)
                streamResolutionKey = System.currentTimeMillis()
                return@LaunchedEffect
            } else {
                resolveError = lastException?.localizedMessage ?: "Failed to connect to stream"
                isResolving = false
                return@LaunchedEffect
            }
        }

        val (resolvedUrl, resolvedKeysMap, protection, sourceHeaders, resolvedSessionToken) = resolvedData
        if (resolvedUrl.isBlank()) {
            if (attemptCount < maxAttempts) {
                attemptCount++
                kotlinx.coroutines.delay(1800L)
                streamResolutionKey = System.currentTimeMillis()
                return@LaunchedEffect
            }
            resolveError = "Unable to play this channel. No playable stream was found. Try another channel or retry shortly."
            isResolving = false
            return@LaunchedEffect
        }

        try {

            // Clean HTTP DataSource with standard User-Agent.
            // The Jio CDN edges only hand out the encrypted (WDV / bpk-tv) DASH manifests and
            // their media segments to the PlayTV player identity; a generic Android Chrome UA
            // gets refused once the manifest is encrypted. Plain unencrypted channels keep the
            // mobile Chrome UA they have always worked with.
            val isJioCdn = resolvedUrl.contains("jio.com") || resolvedUrl.contains("bpk-tv")
            val isEncryptedJio = isJioCdn && (resolvedKeysMap.isNotEmpty() || resolvedUrl.contains("bpk-tv", ignoreCase = true))
            // A per-channel UA from the catalogue/playlist always wins over the default.
            val declaredUserAgent = sourceHeaders.entries
                .firstOrNull { it.key.equals("User-Agent", true) }?.value?.trim()?.takeIf { it.isNotBlank() }
            val mobileUserAgent = declaredUserAgent ?: if (isEncryptedJio) {
                "PlayTV/7.1.5 (Linux;Android 8.1.0) ExoPlayerLib/2.11.7"
            } else {
                "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            }
            val httpDataSourceFactory = DefaultHttpDataSource.Factory()
                .setUserAgent(mobileUserAgent)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(25000)
                .setReadTimeoutMs(25000)

            val effectiveUrl = resolvedUrl
            // The Jio CDN signs each manifest/segment request with an `__hdnea__` token. It is
            // only honoured in the Cookie request header - presenting it as a query parameter is
            // rejected with HTTP 403 - and it must be attached to EVERY child request (manifest,
            // DASH media segments, HLS parts), not just the first one. The token therefore comes
            // from the resolver when known, with a signed query field as the secondary source.
            val manifest = android.net.Uri.parse(resolvedUrl)
            val sessionField = manifest.encodedQuery?.split('&')?.firstOrNull {
                it.substringBefore('=') in setOf("__hdnea__", "hdnea") && it.substringAfter('=', "").isNotEmpty()
            }
            val querySessionToken = sessionField?.substringBefore('=')?.let { manifest.getQueryParameter(it) }
            // Decoded once for the Cookie header, where URI escapes would change the value the
            // server compares against its HMAC.
            val sessionCookieValue = (resolvedSessionToken ?: querySessionToken)
                ?.trim()
                ?.takeIf { value -> value.isNotEmpty() && value.all { it.code in 33..126 && it != ';' } }
            val isSonyStream = manifest.host?.endsWith(".slivcdn.com") == true || source.category.equals("Sony", true)
            val headers = mutableMapOf("Accept" to "*/*")
            if (isSonyStream) {
                headers["Referer"] = "https://www.sonyliv.com/"
                headers["Origin"] = "https://www.sonyliv.com"
            } else if (manifest.host?.contains("fancode", ignoreCase = true) == true) {
                headers["Referer"] = "https://www.fancode.com/"
                headers["Origin"] = "https://www.fancode.com"
            }
            httpDataSourceFactory.setDefaultRequestProperties(headers)
            val declaredHeaders = sourceHeaders.filter { (name, value) ->
                name.lowercase(java.util.Locale.ROOT) in setOf("accept", "accept-language", "referer", "origin", "user-agent") &&
                    value.isNotBlank() && value.all { it.code in 32..126 }
            }
            val dataSourceFactory: androidx.media3.datasource.DataSource.Factory =
                if (declaredHeaders.isNotEmpty() || sessionCookieValue != null) {
                    ResolvingDataSource.Factory(httpDataSourceFactory) { spec ->
                        val uri = spec.uri
                        if (uri.scheme != manifest.scheme || !uri.encodedAuthority.equals(manifest.encodedAuthority, true)) {
                            spec
                        } else {
                            val builder = spec.buildUpon()
                            val requestHeaders = (spec.httpRequestHeaders + declaredHeaders).toMutableMap()
                            // The token is attached as a Cookie header on every request to the
                            // signed edge. It is deliberately NOT added as a query parameter:
                            // the CDN rejects query-string tokens with HTTP 403 regardless of
                            // validity, so appending one only corrupts an otherwise good URL.
                            if (sessionCookieValue != null) {
                                requestHeaders["Cookie"] = "__hdnea__=$sessionCookieValue"
                            }
                            builder.setHttpRequestHeaders(requestHeaders).build()
                        }
                    }
                } else httpDataSourceFactory


            // Retries get a higher error budget; a live stream may drop individual segments
            // without the channel actually being unavailable. The encrypted Jio properties
            // rotate segment edges aggressively, so they need a wider budget than the rest.
            val loadErrorHandlingPolicy = DefaultLoadErrorHandlingPolicy(if (isJioCdn) 8 else 3)

            // Only force a container type when the URL actually says which one it is. Forcing HLS
            // on an extensionless or progressive URL makes Media3 skip content sniffing and the
            // channel then fails deterministically on every retry instead of recovering.
            val urlPath = effectiveUrl.substringBefore('?').lowercase()
            val isDash = urlPath.contains(".mpd")
            val isHls = urlPath.contains(".m3u8") || urlPath.contains(".m3u")
            val liveConfiguration = MediaItem.LiveConfiguration.Builder()
                .setTargetOffsetMs(5000L) // 5 seconds safe buffer behind live edge to prevent stutter and voice repeating
                .setMinOffsetMs(2000L)
                .setMaxOffsetMs(12000L)
                .build()

            android.util.Log.w("CineVaultLive", "Preparing ${if (isDash) "DASH" else if (isHls) "HLS" else "auto"} attempt=$attemptCount")

            val mediaItemBuilder = MediaItem.Builder()
                .setUri(effectiveUrl)
                .setLiveConfiguration(liveConfiguration)
            val widevine = protection?.type.equals("widevine", true) || protection?.type.equals("com.widevine.alpha", true)
            if (widevine) {
                val config = MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID).setMultiSession(true)
                protection?.licenseUrl?.takeIf { android.net.Uri.parse(it).scheme == "https" }?.let { config.setLicenseUri(it) }
                mediaItemBuilder.setDrmConfiguration(config.build())
            }
            if (isDash) mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
            else if (isHls) mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            val mediaItem = mediaItemBuilder.build()

            val mediaSource = if (isDash) {
                val dashFactory = DashMediaSource.Factory(dataSourceFactory)
                    .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                if (!widevine && resolvedKeysMap.isNotEmpty()) {
                    val clearKeyBytes = ClearKeyHelper.createClearKeyJson(resolvedKeysMap)
                    val drmCallback = LocalMediaDrmCallback(clearKeyBytes)
                    val drmSessionManager = DefaultDrmSessionManager.Builder()
                        .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, androidx.media3.exoplayer.drm.FrameworkMediaDrm.DEFAULT_PROVIDER)
                        .setMultiSession(true)
                        .build(drmCallback)
                    dashFactory.setDrmSessionManagerProvider { drmSessionManager }
                }
                dashFactory.createMediaSource(mediaItem)
            } else if (isHls) {
                val hlsFactory = HlsMediaSource.Factory(dataSourceFactory)
                    .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                    // Some Indian broadcaster playlists only expose their audio/video renditions
                    // through the multivariant playlist, so wait for the media playlist before the
                    // tracks are built instead of preparing from a partially parsed chunkless list.
                    .setAllowChunklessPreparation(false)
                // A few HLS channels are ClearKey encrypted too; reuse the same key map.
                if (!widevine && resolvedKeysMap.isNotEmpty()) {
                    val clearKeyBytes = ClearKeyHelper.createClearKeyJson(resolvedKeysMap)
                    val drmCallback = LocalMediaDrmCallback(clearKeyBytes)
                    val drmSessionManager = DefaultDrmSessionManager.Builder()
                        .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, androidx.media3.exoplayer.drm.FrameworkMediaDrm.DEFAULT_PROVIDER)
                        .setMultiSession(true)
                        .build(drmCallback)
                    hlsFactory.setDrmSessionManagerProvider { drmSessionManager }
                }
                hlsFactory.createMediaSource(mediaItem)
            } else {
                // The URL does not advertise a container (extensionless CDN edges, signed
                // redirect URLs, uppercase extensions). Let Media3 sniff the content instead of
                // forcing HLS, otherwise those channels fail on every single retry.
                val defaultFactory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataSourceFactory)
                    .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                if (!widevine && resolvedKeysMap.isNotEmpty()) {
                    val clearKeyBytes = ClearKeyHelper.createClearKeyJson(resolvedKeysMap)
                    val drmCallback = LocalMediaDrmCallback(clearKeyBytes)
                    val drmSessionManager = DefaultDrmSessionManager.Builder()
                        .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, androidx.media3.exoplayer.drm.FrameworkMediaDrm.DEFAULT_PROVIDER)
                        .setMultiSession(true)
                        .build(drmCallback)
                    defaultFactory.setDrmSessionManagerProvider { drmSessionManager }
                }
                defaultFactory.createMediaSource(mediaItem)
            }

            // Prioritize Hindi then English audio tracks
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                .setPreferredAudioLanguages("hi", "hin", "en", "eng")
                .build()

            exoPlayer.setMediaSource(mediaSource)
            exoPlayer.prepare()
            exoPlayer.play()

        } catch (e: Exception) {
            resolveError = e.localizedMessage ?: "Failed to load stream"
            isResolving = false
        }
    }

    BackHandler {
        if (isLocked) { isLocked = false; areControlsVisible = true } else onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .zIndex(100f)
    ) {
            // Player View with keepScreenOn & dynamic aspect ratio
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                        // Buffering must be visible: a channel that loads a manifest and then
                        // waits on its first segment otherwise looks like a silent failure.
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        this.keepScreenOn = true
                        this.resizeMode = display.resize
                        layoutParams = android.widget.FrameLayout.LayoutParams(
                            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                            android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    view.resizeMode = display.resize
                    applySubtitleStyle(view, display)
                    view.keepScreenOn = true
                },
                modifier = Modifier.fillMaxSize()
            )

            // Touch Gestures Layer (Single-tap toggles UI, Double-tap left/right for channel switch, Center for play/pause)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isLocked, prevChannel, nextChannel, isPlayingStream) {
                        detectTapGestures(
                            onTap = {
                                if (isLocked) {
                                    areControlsVisible = !areControlsVisible
                                } else {
                                    areControlsVisible = !areControlsVisible
                                }
                            },
                            onDoubleTap = { tapOffset ->
                                if (!isLocked) {
                                    val width = size.width.toFloat()
                                    val x = tapOffset.x
                                    val leftBoundary = width * 0.32f
                                    val rightBoundary = width * 0.68f

                                    when {
                                        x < leftBoundary -> {
                                            if (prevChannel != null) {
                                                onSelectChannel(prevChannel)
                                                doubleTapActionSide = "left"
                                                doubleTapActionText = "⏮ ${prevChannel.name}"
                                                gestureAnimTrigger = System.currentTimeMillis()
                                            }
                                        }
                                        x > rightBoundary -> {
                                            if (nextChannel != null) {
                                                onSelectChannel(nextChannel)
                                                doubleTapActionSide = "right"
                                                doubleTapActionText = "⏭ ${nextChannel.name}"
                                                gestureAnimTrigger = System.currentTimeMillis()
                                            }
                                        }
                                        else -> {
                                            if (isPlayingStream) {
                                                exoPlayer.pause()
                                                isPlayingStream = false
                                                doubleTapActionSide = "center"
                                                doubleTapActionText = "PAUSE"
                                            } else {
                                                exoPlayer.play()
                                                isPlayingStream = true
                                                doubleTapActionSide = "center"
                                                doubleTapActionText = "PLAY"
                                            }
                                            gestureAnimTrigger = System.currentTimeMillis()
                                        }
                                    }
                                }
                            }
                        )
                    }
            )

            // Double-Tap Animated Feedback Badges
            AnimatedVisibility(
                visible = doubleTapActionSide != null,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.85f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = doubleTapActionText ?: "",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            // Locked Screen Floating Unlock Button
            if (isLocked) {
                AnimatedVisibility(
                    visible = areControlsVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopStart)
                ) {
                    Box(
                        modifier = Modifier
                            .padding(20.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.Black.copy(alpha = 0.75f))
                            .clickable { isLocked = false }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = CinematicRed, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Screen Locked (Tap to Unlock)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Normal Animated Live Controls Overlay (When not locked)
            if (!isLocked) {
                AnimatedVisibility(
                    visible = areControlsVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Top Bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Black.copy(alpha = 0.92f), Color.Transparent)
                                    )
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Left: Back button + Logo + Channel Name & Category
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                ) {
                                    Icon(Icons.Filled.ArrowBack, contentDescription = "Close", tint = Color.White)
                                }
                                Spacer(modifier = Modifier.width(10.dp))

                                if (!channel.logo.isNullOrBlank()) {
                                    AsyncImage(
                                        model = channel.logo,
                                        contentDescription = channel.name,
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.White.copy(alpha = 0.1f)),
                                        contentScale = ContentScale.Fit
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }

                                Column {
                                    Text(
                                        text = channel.name,
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "LIVE • ${channel.category}",
                                            color = CinematicRed,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (videoResolution != null) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Box(
                                                modifier = Modifier
                                                    .background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(3.dp))
                                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = videoResolution ?: "",
                                                    color = Color.White,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Top Action Controls: Audio Tracks, Reload, Aspect Ratio, PiP, Screen Lock, Fullscreen
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // Audio Track Picker Button (if multiple tracks exist)
                                run {
                                    IconButton(
                                        onClick = { showAudioDialog = true },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                    ) {
                                        Icon(
                                            Icons.Filled.Settings,
                                            contentDescription = "Playback settings",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                // Quick Reload / Reconnect Stream Button
                                IconButton(
                                    onClick = { reloadCurrentStream() },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                ) {
                                    Icon(
                                        Icons.Filled.Refresh,
                                        contentDescription = "Reload",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                // Picture in Picture Button
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                    IconButton(
                                        onClick = {
                                            try {
                                                val pipParams = android.app.PictureInPictureParams.Builder()
                                                    .setAspectRatio(android.util.Rational(16, 9))
                                                    .build()
                                                activity?.enterPictureInPictureMode(pipParams)
                                            } catch (_: Exception) {}
                                        },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                    ) {
                                        Icon(Icons.Filled.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White, modifier = Modifier.size(18.dp))
                                    }
                                }

                                // Lock Screen Controls Button
                                IconButton(
                                    onClick = {
                                        isLocked = true
                                        showChannelDrawer = false
                                        showAudioDialog = false
                                    },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                ) {
                                    Icon(Icons.Filled.LockOpen, contentDescription = "Lock Controls", tint = Color.White, modifier = Modifier.size(18.dp))
                                }

                                // Fullscreen / Landscape Rotation Button
                                IconButton(
                                    onClick = {
                                        isFullscreen = !isFullscreen
                                    },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                ) {
                                    Icon(
                                        imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                        contentDescription = "Fullscreen",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        // Center Channel Surfing Controls: [⏮ Prev Channel] [▶ Play/Pause] [⏭ Next Channel]
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(28.dp)
                        ) {
                            // Previous Channel Button
                            IconButton(
                                onClick = {
                                    if (prevChannel != null) {
                                        onSelectChannel(prevChannel)
                                        doubleTapActionSide = "left"
                                        doubleTapActionText = "⏮ ${prevChannel.name}"
                                        gestureAnimTrigger = System.currentTimeMillis()
                                    }
                                },
                                enabled = prevChannel != null,
                                modifier = Modifier
                                    .size(46.dp)
                                    .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SkipPrevious,
                                    contentDescription = "Previous Channel",
                                    tint = if (prevChannel != null) Color.White else Color.Gray,
                                    modifier = Modifier.size(28.dp)
                                )
                            }

                            // Center Play / Pause Action Button
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                                    .clickable {
                                        if (isPlayingStream) {
                                            exoPlayer.pause()
                                            isPlayingStream = false
                                        } else {
                                            exoPlayer.play()
                                            isPlayingStream = true
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlayingStream) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (isPlayingStream) "Pause" else "Play",
                                    tint = CinematicRed,
                                    modifier = Modifier.size(38.dp)
                                )
                            }

                            // Next Channel Button
                            IconButton(
                                onClick = {
                                    if (nextChannel != null) {
                                        onSelectChannel(nextChannel)
                                        doubleTapActionSide = "right"
                                        doubleTapActionText = "⏭ ${nextChannel.name}"
                                        gestureAnimTrigger = System.currentTimeMillis()
                                    }
                                },
                                enabled = nextChannel != null,
                                modifier = Modifier
                                    .size(46.dp)
                                    .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SkipNext,
                                    contentDescription = "Next Channel",
                                    tint = if (nextChannel != null) Color.White else Color.Gray,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        // Bottom Section: Channel Switcher Drawer + Status Bar
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.94f))
                                    )
                                )
                        ) {
                            // In-Player Quick Channel Switcher Drawer
                            AnimatedVisibility(
                                visible = showChannelDrawer && channels.isNotEmpty(),
                                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color.Black.copy(alpha = 0.88f))
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "Quick Channels (${channels.size})",
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(bottom = 8.dp)
                                    )

                                    // Channels Horizontal Row
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        contentPadding = PaddingValues(horizontal = 2.dp)
                                    ) {
                                        itemsIndexed(channels, key = { index, ch -> "${ch.id}_${ch.name}_$index" }) { _, ch ->
                                            val isCurrent = ch.id == channel.id
                                            Card(
                                                modifier = Modifier
                                                    .width(115.dp)
                                                    .height(72.dp)
                                                    .clickable {
                                                        attemptCount = 1
                                                        onSelectChannel(ch)
                                                        showChannelDrawer = false
                                                    },
                                                colors = CardDefaults.cardColors(
                                                    containerColor = if (isCurrent) CinematicRed.copy(alpha = 0.35f) else ObsidianCard
                                                ),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(6.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Center
                                                ) {
                                                    if (!ch.logo.isNullOrBlank()) {
                                                        AsyncImage(
                                                            model = ch.logo,
                                                            contentDescription = ch.name,
                                                            modifier = Modifier.size(26.dp),
                                                            contentScale = ContentScale.Fit
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(
                                                        text = ch.name,
                                                        fontSize = 10.sp,
                                                        color = if (isCurrent) CinematicRed else TextPrimary,
                                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Bottom Status Bar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .background(CinematicRed, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "LIVE BROADCAST",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    // Channel Drawer Toggle Button
                                    if (channels.isNotEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (showChannelDrawer) CinematicRed else Color.Black.copy(alpha = 0.6f))
                                                .clickable { showChannelDrawer = !showChannelDrawer }
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        ) {
                                            Text(
                                                text = "CHANNELS (${channels.size})",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }

                                    // Mute / Unmute Button
                                    IconButton(
                                        onClick = {
                                            isMuted = !isMuted
                                            exoPlayer.volume = if (isMuted) 0f else 1f
                                        },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                    ) {
                                        Icon(
                                            imageVector = if (isMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                                            contentDescription = if (isMuted) "Unmute" else "Mute",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showAudioDialog) {
                UniversalPlayerSheet(
                    player = exoPlayer, speed = 1f, onSpeed = {}, showSpeed = false,
                    resizeMode = display.resize, onResizeMode = { display.resize = it },
                    subtitleLanguages = emptyList(), selectedSubtitleLanguage = null, subtitlesOff = captionsOff,
                    onSelectSubtitle = {
                        captionsOff = true
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                    },
                    onEmbedded = { captionsOff = false }, onRetrySubtitles = {}, online = false,
                    subtitleScale = display.scale, onSubtitleScale = { display.scale = it },
                    subtitleColor = display.color, onSubtitleColor = { display.color = it },
                    subtitleBackground = display.background, onSubtitleBackground = { display.background = it },
                    subtitlePosition = display.position, onSubtitlePosition = { display.position = it },
                    subtitleDelayMs = 0, onSubtitleDelay = {}, onDismiss = { showAudioDialog = false },
                    display = display, surround = surroundProcessor
                )
            }

            // Buffering Indicator
            if (isResolving && resolveError == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.75f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(color = CinematicRed, modifier = Modifier.size(36.dp))
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (attemptCount > 1) "Connecting to Live Stream (Attempt $attemptCount/$maxAttempts)..." else "Connecting to Live Stream...",
                                color = Color.White,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            // Error Message Overlay
            if (resolveError != null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = CinematicRed, modifier = Modifier.size(40.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Stream Unavailable", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(resolveError ?: "", color = TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = onDismiss) {
                                    Text("Back", color = TextSecondary)
                                }
                                if (nextChannel != null) {
                                    OutlinedButton(onClick = { onSelectChannel(nextChannel) }) {
                                        Text("Next Channel", color = TextPrimary)
                                    }
                                }
                                Button(
                                    onClick = { reloadCurrentStream() },
                                    colors = ButtonDefaults.buttonColors(containerColor = CinematicRed)
                                ) {
                                    Text("Retry")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
