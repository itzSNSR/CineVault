package com.example.data.network

import android.util.Log
import com.example.data.model.MusicBrowseItem
import com.example.data.model.MusicHomeSection
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.music.YouTubeMediaTransport
import com.example.music.MusicStreamWindow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** A verified YouTube audio stream rendition with its real codec and bitrate. */
data class YouTubeStream(
    val url: String,
    val kbps: Int,
    val codec: String,
    val format: String,
    val itag: Int,
    val contentLength: Long = -1L
)

/**
 * Clean-room YouTube Music discovery and stream client (CineVault 6.0).
 *
 * Uses the public InnerTube JSON endpoints directly:
 * - WEB_REMIX `music.youtube.com/youtubei/v1/search` and `/next` for discovery / radio.
 * - ANDROID_VR `www.youtube.com/youtubei/v1/player` for direct audio stream URLs.
 *
 * Written from observed request/response shapes (no third-party GPL source copied).
 */
object YouTubeMusicClient {
    private const val TAG = "CineMusicYT"
    private const val MUSIC_BASE = "https://music.youtube.com/youtubei/v1"
    private const val WEB_REMIX_VERSION = "1.20260707.12.00"
    private const val WEB_UA = YouTubeMediaTransport.WEB_UA
    private const val VISITOR_TTL_MS = 6 * 60 * 60 * 1000L

    private data class PlayerClientSpec(
        val clientName: String,
        val clientId: String,
        val clientVersion: String,
        val userAgent: String,
        val endpoint: String,
        val origin: String? = null,
        val androidSdkVersion: Int? = null,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val osName: String? = null,
        val osVersion: String? = null
    )

    // Ordered supported direct-URL InnerTube player clients.
    private val PLAYER_CLIENTS = listOf(
        PlayerClientSpec(
            clientName = "ANDROID_VR",
            clientId = "28",
            clientVersion = "1.65.10",
            userAgent = YouTubeMediaTransport.ANDROID_VR_1_65_UA,
            endpoint = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
            androidSdkVersion = 32,
            deviceMake = "Oculus",
            deviceModel = "Quest 3",
            osName = "Android",
            osVersion = "12L"
        ),
        PlayerClientSpec(
            clientName = "ANDROID_VR",
            clientId = "28",
            clientVersion = "1.62.27",
            userAgent = YouTubeMediaTransport.ANDROID_VR_1_62_UA,
            endpoint = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
            androidSdkVersion = 32,
            deviceMake = "Oculus",
            deviceModel = "Quest 3",
            osName = "Android",
            osVersion = "12"
        ),
        PlayerClientSpec(
            clientName = "IOS",
            clientId = "5",
            clientVersion = "21.26.4",
            userAgent = YouTubeMediaTransport.IOS_UA,
            endpoint = "https://music.youtube.com/youtubei/v1/player?prettyPrint=false",
            deviceMake = "Apple",
            deviceModel = "iPhone16,2",
            osName = "iPhone",
            osVersion = "18.3.2.22D82"
        ),
        PlayerClientSpec(
            clientName = "VISIONOS",
            clientId = "101",
            clientVersion = "0.1",
            userAgent = YouTubeMediaTransport.VISIONOS_UA,
            endpoint = "https://music.youtube.com/youtubei/v1/player?prettyPrint=false",
            deviceMake = "Apple",
            deviceModel = "RealityDevice14,1",
            osName = "visionOS",
            osVersion = "2.0"
        )
    )

    @Volatile
    private var cachedVisitorData: String? = null
    @Volatile
    private var visitorFetchedAtMs: Long = 0L

    /** Genuine audio tiers exposed by YouTube player streams (actual kbps is always reported). */
    val AVAILABLE_BITRATES: List<Int> = listOf(48, 130, 160)

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val visitorDataRegex = Regex("\"VISITOR_DATA\"\\s*:\\s*\"([^\"]+)\"")

    private fun remixContext(): JSONObject = JSONObject()
        .put(
            "client",
            JSONObject()
                .put("clientName", "WEB_REMIX")
                .put("clientVersion", WEB_REMIX_VERSION)
                .put("hl", "en")
                .put("gl", "IN")
                .apply { cachedVisitorData?.takeIf { it.isNotBlank() }?.let { put("visitorData", it) } }
        )

    private suspend fun ensureVisitorData(): String? {
        val now = System.currentTimeMillis()
        cachedVisitorData?.takeIf { it.isNotBlank() && now - visitorFetchedAtMs < VISITOR_TTL_MS }?.let {
            return it
        }
        return withContext(Dispatchers.IO) {
            val found = runCatching {
                val req = Request.Builder()
                    .url("https://music.youtube.com/")
                    .header("User-Agent", WEB_UA)
                    .header("Accept", "text/html")
                    .header("Cookie", "SOCS=CAI; CONSENT=YES+1")
                    .build()
                MusicHttpClient.client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val html = resp.body?.string().orEmpty()
                    visitorDataRegex.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.length > 8 }
                }
            }.getOrNull()
            if (found != null) {
                cachedVisitorData = found
                visitorFetchedAtMs = System.currentTimeMillis()
            }
            found ?: cachedVisitorData
        }
    }

    private suspend fun postJson(
        url: String,
        body: JSONObject,
        userAgent: String,
        extraHeaders: Map<String, String> = emptyMap(),
        maxRetries: Int = 1
    ): JSONObject? {
        val attempts = 1 + maxRetries.coerceAtLeast(0)
        for (attempt in 0 until attempts) {
            val client = if (attempt >= 1) MusicHttpClient.dohClient else MusicHttpClient.client
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .post(body.toString().toRequestBody(JSON_MEDIA))
            extraHeaders.forEach { (k, v) -> builder.header(k, v) }
            try {
                client.newCall(builder.build()).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val raw = resp.body?.string()
                        if (!raw.isNullOrBlank()) return JSONObject(raw)
                    } else {
                        Log.w(TAG, "InnerTube HTTP ${resp.code} attempt=${attempt + 1}/$attempts")
                        if (resp.code !in setOf(408, 429, 500, 502, 503, 504)) return null
                    }
                }
            } catch (e: IOException) {
                Log.w(TAG, "InnerTube IO failure attempt=${attempt + 1}/$attempts: ${e.javaClass.simpleName}")
            } catch (e: Exception) {
                Log.w(TAG, "InnerTube parse/error: ${e.javaClass.simpleName}")
                return null
            }
            if (attempt < attempts - 1) delay(250L * (attempt + 1))
        }
        return null
    }

    private fun collect(node: Any?, key: String, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject(key)?.let { out.add(it) }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k == key) continue
                    collect(node.opt(k), key, out)
                }
            }
            is JSONArray -> for (i in 0 until node.length()) collect(node.opt(i), key, out)
        }
    }

    private fun runsText(obj: JSONObject?): String {
        val runs = obj?.optJSONArray("runs") ?: return obj?.optString("simpleText", "").orEmpty()
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text", "").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun columnRuns(column: JSONObject?): List<String> {
        val renderer = column?.optJSONObject("musicResponsiveListItemFlexColumnRenderer") ?: return emptyList()
        val text = renderer.optJSONObject("text") ?: return emptyList()
        val runs = text.optJSONArray("runs") ?: return listOfNotNull(text.optString("simpleText", "").takeIf { it.isNotBlank() })
        val out = mutableListOf<String>()
        for (i in 0 until runs.length()) {
            val t = runs.optJSONObject(i)?.optString("text", "").orEmpty().trim()
            if (t.isNotEmpty()) out.add(t)
        }
        return out
    }

    private fun findVideoId(node: Any?): String? {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.length == 11 }?.let { return it }
                val keys = node.keys()
                while (keys.hasNext()) {
                    findVideoId(node.opt(keys.next()))?.let { return it }
                }
            }
            is JSONArray -> for (i in 0 until node.length()) findVideoId(node.opt(i))?.let { return it }
        }
        return null
    }

    private fun musicVideoType(item: JSONObject): String {
        val out = mutableListOf<JSONObject>()
        collect(item, "watchEndpointMusicConfig", out)
        return out.firstOrNull()?.optString("musicVideoType", "").orEmpty()
    }

    private fun bestThumbnail(videoId: String, thumbnails: MutableList<JSONObject>): String {
        // Prefer real square lh3.googleusercontent.com / YT Music artwork over 4:3 letterboxed
        // i.ytimg.com/vi/<id>/hqdefault.jpg so covers fill square frames without black bars.
        var bestSquareUrl = ""
        var bestSquareWidth = 0
        var bestAnyUrl = ""
        var bestAnyWidth = 0
        for (t in thumbnails) {
            val arr = t.optJSONArray("thumbnails") ?: continue
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val w = o.optInt("width", 0)
                val h = o.optInt("height", 0)
                val u = o.optString("url", "")
                if (u.isBlank()) continue
                val normalized = upgradeYtThumbUrl(u)
                val isSquare = w > 0 && h > 0 && kotlin.math.abs(w - h) <= (maxOf(w, h) * 0.08f)
                if (isSquare && w >= bestSquareWidth) {
                    bestSquareWidth = w
                    bestSquareUrl = normalized
                }
                if (w >= bestAnyWidth) {
                    bestAnyWidth = w
                    bestAnyUrl = normalized
                }
            }
        }
        if (bestSquareUrl.isNotBlank()) return bestSquareUrl
        if (bestAnyUrl.isNotBlank() && !bestAnyUrl.contains("/hqdefault.jpg")) return bestAnyUrl
        if (videoId.length == 11) return "https://i.ytimg.com/vi/$videoId/sddefault.jpg"
        return bestAnyUrl
    }

    private fun upgradeYtThumbUrl(url: String): String {
        // Upscale tiny googleusercontent square thumbnails (e.g. w120-h120) to crisp 544x544.
        val clean = url.trim().let { if (it.startsWith("//")) "https:$it" else it }
        return if (clean.contains("googleusercontent.com", ignoreCase = true)) {
            clean.replace(Regex("=w\\d+-h\\d+"), "=w544-h544")
                .replace(Regex("=s\\d+"), "=s544")
        } else clean
    }

    private fun thumbnailUrlFor(item: JSONObject, videoId: String): String {
        val holders = mutableListOf<JSONObject>()
        collect(item.get("thumbnail"), "musicThumbnailRenderer", holders)
        val thumbs = mutableListOf<JSONObject>()
        for (h in holders) {
            h.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.let { arr ->
                thumbs.add(JSONObject().put("thumbnails", arr))
            }
        }
        return bestThumbnail(videoId, thumbs)
    }

    /** Parses `mm:ss` or `h:mm:ss`. Returns 0 when not a duration. */
    fun parseDurationSeconds(text: String): Long {
        val clean = text.trim()
        if (clean.isEmpty()) return 0L
        val parts = clean.split(":")
        if (parts.size !in 2..3) return 0L
        val nums = parts.map { it.trim().toLongOrNull() ?: return 0L }
        return when (nums.size) {
            2 -> nums[0] * 60 + nums[1]
            3 -> nums[0] * 3600 + nums[1] * 60 + nums[2]
            else -> 0L
        }
    }

    private val durationRegex = Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$")

    private val ytContentTypeLabels = setOf(
        "song", "video", "single", "ep", "album", "playlist", "artist", "profile", "chart",
        "podcast", "episode", "podcast episode", "live", "mix", "radio", "upload",
        "music video", "lyric video", "audio", "deluxe", "compilation", "released"
    )
    private val ytStatsRegex = Regex(
        "^[\\d.,]+\\s*[KMB]?\\s*(views|plays|subscribers|monthly audience)$",
        RegexOption.IGNORE_CASE
    )

    /**
     * Parses YouTube Music metadata runs into artist text + duration seconds.
     * Strips content-type labels ("Song", "Video") and view/play counters so they
     * never become artist or album names.
     */
    fun parseSearchMetaRuns(runs: List<String>): Pair<String, Long> {
        var durationSec = 0L
        val kept = mutableListOf<String>()
        for (raw in runs) {
            val t = raw.trim()
            if (t.isEmpty()) continue
            if (durationRegex.matches(t)) {
                durationSec = parseDurationSeconds(t)
                continue
            }
            if (ytStatsRegex.matches(t)) continue
            if (t.all { it in "•·|" }) continue
            kept.add(raw)
        }
        if (kept.size > 1 && kept.first().trim().lowercase() in ytContentTypeLabels) {
            kept.removeAt(0)
        }
        val artist = kept.joinToString("")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim(',')
            .trim()
        return artist.ifBlank { "Unknown Artist" } to durationSec
    }

    private fun isSongLike(item: JSONObject): Boolean {
        val type = musicVideoType(item)
        return type == "MUSIC_VIDEO_TYPE_ATV" || type == "MUSIC_VIDEO_TYPE_OMV"
    }

    fun parseSearchItems(json: JSONObject, limit: Int = 20): List<MusicTrack> {
        val renderers = mutableListOf<JSONObject>()
        collect(json.opt("contents"), "musicResponsiveListItemRenderer", renderers)
        val parsed = mutableListOf<Pair<Boolean, MusicTrack>>()
        val seen = mutableSetOf<String>()
        for (item in renderers) {
            val videoId = item.optJSONObject("playlistItemData")?.optString("videoId", "")
                ?.takeIf { it.length == 11 }
                ?: findVideoId(item) ?: continue
            if (!seen.add(videoId)) continue
            val columns = item.optJSONArray("flexColumns")
            val cols = buildList {
                if (columns != null) for (i in 0 until columns.length()) {
                    add(columnRuns(columns.optJSONObject(i)))
                }
            }
            val title = cols.firstOrNull()?.joinToString(" ")?.trim().orEmpty()
            if (title.isBlank()) continue
            val (artist, durationSec) = parseSearchMetaRuns(cols.drop(1).flatten())
            val track = MusicTrack(
                id = videoId,
                source = MusicSource.YTMUSIC,
                title = title,
                artist = artist,
                album = "",
                artworkUrl = thumbnailUrlFor(item, videoId),
                durationSec = durationSec,
                availableBitrates = AVAILABLE_BITRATES,
                supports320 = false
            )
            parsed.add(isSongLike(item) to track)
        }
        // Prefer official song/album-track results over user-uploaded videos, keeping original order inside each group.
        val ordered = parsed.filter { it.first }.map { it.second } + parsed.filterNot { it.first }.map { it.second }
        return ordered.take(limit)
    }

    private fun parsePanelItems(json: JSONObject, seedVideoId: String, limit: Int): List<MusicTrack> {
        val panels = mutableListOf<JSONObject>()
        collect(json.opt("contents"), "playlistPanelVideoRenderer", panels)
        val out = mutableListOf<MusicTrack>()
        val seen = mutableSetOf<String>(seedVideoId)
        for (item in panels) {
            val videoId = item.optString("videoId", "").takeIf { it.length == 11 } ?: continue
            if (!seen.add(videoId)) continue
            val title = runsText(item.optJSONObject("title"))
            if (title.isBlank()) continue
            val byline = runsText(item.optJSONObject("longBylineText")).ifBlank { runsText(item.optJSONObject("shortBylineText")) }
            val bylineParts = byline.split(" • ", " · ")
                .map { it.trim() }
                .filter { it.isNotEmpty() && it.lowercase() !in ytContentTypeLabels && !ytStatsRegex.matches(it) }
            val artist = bylineParts.firstOrNull().orEmpty().ifBlank { "Unknown Artist" }
            val durText = item.optJSONObject("lengthText")?.optString("simpleText", "").orEmpty()
            val durationSec = parseDurationSeconds(durText)
            val thumbs = mutableListOf<JSONObject>()
            item.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.let { arr ->
                thumbs.add(JSONObject().put("thumbnails", arr))
            }
            out.add(
                MusicTrack(
                    id = videoId,
                    source = MusicSource.YTMUSIC,
                    title = title,
                    artist = artist,
                    artworkUrl = bestThumbnail(videoId, thumbs),
                    durationSec = durationSec,
                    availableBitrates = AVAILABLE_BITRATES
                )
            )
            if (out.size >= limit) break
        }
        return out
    }

    suspend fun searchSongs(query: String, limit: Int = 20): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val body = JSONObject()
            .put("context", remixContext())
            .put("query", query.trim())
        val json = postJson(
            "$MUSIC_BASE/search?prettyPrint=false",
            body,
            WEB_UA,
            mapOf("X-YouTube-Client-Name" to "67", "X-YouTube-Client-Version" to WEB_REMIX_VERSION, "Origin" to "https://music.youtube.com")
        ) ?: return@withContext emptyList()
        runCatching { parseSearchItems(json, limit) }.getOrDefault(emptyList())
    }

    /**
     * Anonymous public watch-page `/next` response for a video id. Used only to
     * read YouTube's genuine "Most replayed" heat markers; no account or cookies.
     */
    suspend fun webNext(videoId: String): JSONObject? = withContext(Dispatchers.IO) {
        if (!Regex("[A-Za-z0-9_-]{11}").matches(videoId)) return@withContext null
        val clientVersion = "2.20260708.00.00"
        val body = JSONObject()
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "WEB")
                        .put("clientVersion", clientVersion)
                        .put("hl", "en")
                        .put("gl", "IN")
                )
            )
            .put("videoId", videoId)
        postJson(
            "https://www.youtube.com/youtubei/v1/next?prettyPrint=false",
            body,
            WEB_UA,
            mapOf(
                "X-YouTube-Client-Name" to "1",
                "X-YouTube-Client-Version" to clientVersion,
                "Origin" to "https://www.youtube.com",
                "Referer" to "https://www.youtube.com/"
            )
        )
    }

    /** YouTube Music "radio" / up-next queue for a video id, excluding the seed itself. */
    suspend fun getUpNext(videoId: String, limit: Int = 30): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (videoId.length != 11) return@withContext emptyList()
        val body = JSONObject()
            .put("context", remixContext())
            .put("videoId", videoId)
            .put("playlistId", "RD$videoId")
        val json = postJson(
            "$MUSIC_BASE/next?prettyPrint=false",
            body,
            WEB_UA,
            mapOf("X-YouTube-Client-Name" to "67", "X-YouTube-Client-Version" to WEB_REMIX_VERSION, "Origin" to "https://music.youtube.com")
        ) ?: return@withContext emptyList()
        runCatching { parsePanelItems(json, videoId, limit) }.getOrDefault(emptyList())
    }

    /**
     * Finds the YouTube video id for an arbitrary seed song (JioSaavn/local/radio history)
     * using a confidence-checked search. Returns null when nothing matches confidently.
     */
    suspend fun matchVideoId(title: String, artist: String, durationSec: Long = 0L): String? {
        val query = listOf(title, artist.substringBefore(",")).filter { it.isNotBlank() && !it.equals("Unknown Artist", true) }.joinToString(" ")
        if (query.isBlank()) return null
        val hits = searchSongs(query, limit = 8)
        val target = com.example.music.MusicMatching.Target(title, artist, durationSec)
        return com.example.music.MusicMatching.bestMatch(hits, target)?.id
    }

    /** Selects a genuine available audio rendition for the requested tier (never invents one). */
    fun selectAudioFormat(formats: List<YouTubeStream>, preferredKbps: Int): YouTubeStream? {
        if (formats.isEmpty()) return null
        val aac = formats.filter { it.codec.equals("AAC", true) }
        val pool = if (aac.isNotEmpty()) aac else formats
        val byKbps = pool.sortedBy { it.kbps }
        val chosen = when {
            preferredKbps >= 256 -> byKbps.lastOrNull { it.kbps <= 256 } ?: byKbps.first()
            preferredKbps >= 128 -> byKbps.lastOrNull { it.kbps in 96..192 } ?: byKbps.lastOrNull { it.kbps <= 192 } ?: byKbps.first()
            else -> byKbps.lastOrNull { it.kbps <= 96 } ?: byKbps.first()
        }
        return chosen
    }

    private fun codecForMime(mime: String): Pair<String, String> = when {
        mime.contains("opus", true) -> "Opus" to "webm"
        mime.contains("mp4a", true) || mime.contains("audio/mp4", true) -> "AAC" to "m4a"
        mime.contains("mpeg", true) -> "MP3" to "mp3"
        mime.contains("webm", true) -> "Opus" to "webm"
        else -> "Audio" to "m4a"
    }

    // A successful 1 KiB prefix doesn't establish that the recording is playable.
    // Check an actual opening window and the last window before choosing a format.
    private fun probeStream(stream: YouTubeStream): Boolean = runCatching {
        val url = stream.url
        val size = stream.contentLength.takeIf { it > 0L }
            ?: url.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()?.takeIf { it > 0L }
            ?: -1L
        val request = Request.Builder().url(url).header("Accept-Encoding", "identity")
        YouTubeMediaTransport.headersFor(url).forEach { (k, v) -> request.header(k, v) }

        fun checkWindow(start: Long, total: Long): Long? {
            val end = start + MusicStreamWindow.requestSize(total - start) - 1L
            val req = request.header("Range", "bytes=$start-$end").build()
            return MusicHttpClient.client.newCall(req).execute().use { resp ->
                val ct = resp.header("Content-Type").orEmpty().lowercase()
                val okType = ct.isBlank() || ct.startsWith("audio/") || ct.startsWith("video/") ||
                    ct.startsWith("application/octet-stream")
                if ((resp.code != 200 && resp.code != 206) || !okType) {
                    Log.w(TAG, "Audio check failed code=${resp.code} itag=${stream.itag} offset=$start")
                    return@use null
                }
                val body = resp.body ?: return@use null
                val range = resp.header("Content-Range")
                if (resp.code == 206 && range?.startsWith("bytes $start-", ignoreCase = true) != true) return@use null
                val actual = if (resp.code == 200) body.contentLength()
                    else range?.substringAfter('/')?.toLongOrNull() ?: total
                if (actual <= start || (total > 0L && actual != total)) return@use null
                if (body.byteStream().read(ByteArray(256)) <= 0) return@use null
                actual
            }
        }

        val total = checkWindow(0L, size) ?: return@runCatching false
        val lastStart = (total - 1L) / MusicStreamWindow.YOUTUBE_BYTES * MusicStreamWindow.YOUTUBE_BYTES
        lastStart == 0L || checkWindow(lastStart, total) != null
    }.getOrElse { e ->
        Log.w(TAG, "Stream probe IO error: ${e.javaClass.simpleName}")
        false
    }

    /** Resolves a direct playable audio URL with its real codec and bitrate. */
    suspend fun resolveStream(videoId: String, preferredKbps: Int = 160): YouTubeStream? = withContext(Dispatchers.IO) {
        if (videoId.length != 11) return@withContext null
        val visitorData = ensureVisitorData()
        for (spec in PLAYER_CLIENTS) {
            val clientObj = JSONObject()
                .put("clientName", spec.clientName)
                .put("clientVersion", spec.clientVersion)
                .put("hl", "en")
                .put("gl", "IN")
            spec.androidSdkVersion?.let { clientObj.put("androidSdkVersion", it) }
            spec.deviceMake?.let { clientObj.put("deviceMake", it) }
            spec.deviceModel?.let { clientObj.put("deviceModel", it) }
            spec.osName?.let { clientObj.put("osName", it) }
            spec.osVersion?.let { clientObj.put("osVersion", it) }
            if (!visitorData.isNullOrBlank()) clientObj.put("visitorData", visitorData)

            val body = JSONObject()
                .put("context", JSONObject().put("client", clientObj))
                .put("videoId", videoId)
                .put("contentCheckOk", true)
                .put("racyCheckOk", true)

            val extraHeaders = buildMap {
                put("X-YouTube-Client-Name", spec.clientId)
                put("X-YouTube-Client-Version", spec.clientVersion)
                put("X-Goog-Api-Format-Version", "1")
                if (!visitorData.isNullOrBlank()) put("X-Goog-Visitor-Id", visitorData)
                spec.origin?.let {
                    put("Origin", it)
                    put("Referer", "$it/")
                }
            }
            val json = postJson(spec.endpoint, body, spec.userAgent, extraHeaders, maxRetries = 0) ?: continue
            val playability = json.optJSONObject("playabilityStatus")
            val status = playability?.optString("status", "").orEmpty()
            if (!status.equals("OK", ignoreCase = true)) {
                val reason = playability?.optString("reason", "").orEmpty()
                Log.w(TAG, "Client ${spec.clientName}/${spec.clientVersion} status=$status reason=$reason")
                continue
            }
            val adaptive = json.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats") ?: continue
            val formats = mutableListOf<YouTubeStream>()
            for (i in 0 until adaptive.length()) {
                val f = adaptive.optJSONObject(i) ?: continue
                val mime = f.optString("mimeType", "")
                if (!mime.contains("audio", ignoreCase = true)) continue
                val url = f.optString("url", "")
                if (url.isBlank()) continue
                val itag = f.optInt("itag", 0)
                val kbps = ((f.optLong("averageBitrate", 0L).takeIf { it > 0L } ?: f.optLong("bitrate", 0L)) / 1000L).toInt()
                if (kbps <= 0) continue
                val (codec, format) = codecForMime(mime)
                formats.add(YouTubeStream(url = url, kbps = kbps, codec = codec, format = format, itag = itag, contentLength = f.optLong("contentLength", -1L)))
            }
            val picked = selectAudioFormat(formats, preferredKbps) ?: continue
            // Prefer the requested AAC tier. If that recording is only partially
            // available, also consider its supported Opus and lower AAC renditions.
            val other = formats.filter { it.url != picked.url }
            val alternative = selectAudioFormat(other.filter { it.codec != picked.codec }, preferredKbps)
            val sameCodec = selectAudioFormat(other.filter { it.codec == picked.codec }, preferredKbps)
            for (candidate in listOfNotNull(picked, alternative, sameCodec)) {
                currentCoroutineContext().ensureActive()
                if (!probeStream(candidate)) continue
                Log.i(TAG, "Resolved YT via ${spec.clientName}/${spec.clientVersion} itag=${candidate.itag} ${candidate.kbps}kbps ${candidate.codec}")
                return@withContext candidate
            }
        }
        null
    }

    /** Real language-based discovery shelves for Music Home when YouTube Music is enabled. */
    suspend fun getHomeSections(languages: List<String>, limitPerSection: Int = 12): List<MusicHomeSection> {
        val langs = languages.ifEmpty { listOf("Malayalam", "Hindi", "Tamil", "English") }
        val sections = mutableListOf<MusicHomeSection>()
        val seen = mutableSetOf<String>()
        val primary = langs.first()
        val specs = listOf(
            Triple("yt_trending_${primary.lowercase()}", "Trending on YouTube Music", "top $primary songs")
        )
        for ((id, title, query) in specs) {
            val tracks = runCatching { searchSongs(query, limit = limitPerSection + 4) }.getOrDefault(emptyList())
                .filter { seen.add(it.stableKey) }
                .take(limitPerSection)
            if (tracks.isNotEmpty()) {
                sections.add(MusicHomeSection(id = id, title = title, items = tracks.map { MusicBrowseItem.TrackItem(it) }))
            }
        }
        val mixQuery = "new ${primary.lowercase()} hits"
        val mixTracks = runCatching { searchSongs(mixQuery, limit = limitPerSection + 4) }.getOrDefault(emptyList())
            .filter { seen.add(it.stableKey) }
            .take(limitPerSection)
        if (mixTracks.isNotEmpty()) {
            sections.add(MusicHomeSection(id = "yt_mix_${primary.lowercase()}", title = "Fresh on YouTube Music", items = mixTracks.map { MusicBrowseItem.TrackItem(it) }))
        }
        return sections
    }
}
