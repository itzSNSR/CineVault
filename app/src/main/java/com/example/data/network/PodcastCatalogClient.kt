package com.example.data.network

import android.content.Context
import android.util.Xml
import com.example.data.model.PodcastBrowseLanguage
import com.example.data.model.PodcastCatalog
import com.example.data.model.PodcastEpisode
import com.example.data.model.PodcastShow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.StringReader
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Free podcast discovery and episode loading.
 *
 * - Discovery: Apple Podcasts (iTunes) Search API and the public Apple top-charts feed.
 * - Episodes: the show's own public RSS/Atom feed, with the iTunes lookup API as a fallback
 *   for catalogue shows that do not return a feed URL.
 * - No login, no paid API, no API key. Only public, authorized endpoints are used.
 * - Download helper saves an episode's public enclosure URL for personal offline listening.
 */
object PodcastCatalogClient {
    private const val UA = MusicHttpClient.USER_AGENT
    private const val MAX_FEED_EPISODES = 400

    private val apiClient: OkHttpClient by lazy {
        MusicHttpClient.client.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private val audioClient: OkHttpClient by lazy {
        MusicHttpClient.client.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private val tagRegex = Regex("<[^>]*>")
    private val spaceRegex = Regex("\\s+")
    private val numericEntityRegex = Regex("&#(x?)([0-9a-fA-F]+);")

    // ---------------------------------------------------------------- discovery

    /** Searches the free Apple Podcasts catalogue by term. */
    suspend fun searchShows(term: String, country: String = "US", limit: Int = 40): List<PodcastShow> =
        withContext(Dispatchers.IO) {
            val q = term.trim()
            if (q.isEmpty()) return@withContext emptyList()
            val url = "https://itunes.apple.com/search?media=podcast&entity=podcast" +
                "&limit=${limit.coerceIn(1, 200)}" +
                "&country=${country.lowercase(Locale.ROOT)}" +
                "&term=${URLEncoder.encode(q, "UTF-8")}"
            val raw = httpGet(url) ?: return@withContext emptyList()
            parseItunesShows(raw, country.uppercase(Locale.ROOT))
        }

    /** Apple top podcasts chart for a storefront country (public Apple Marketing Tools RSS). */
    suspend fun topShows(country: String = "US", limit: Int = 50): List<PodcastShow> =
        withContext(Dispatchers.IO) {
            val cc = country.lowercase(Locale.ROOT)
            val url = "https://rss.applemarketingtools.com/api/v2/$cc/podcasts/top/" +
                "${limit.coerceIn(1, 100)}/podcasts.json"
            val raw = httpGet(url) ?: return@withContext emptyList()
            parseTopChart(raw, country.uppercase(Locale.ROOT))
        }

    fun parseItunesShows(raw: String, country: String = "US"): List<PodcastShow> = runCatching {
        val arr = JSONObject(raw).optJSONArray("results") ?: JSONArray()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("collectionId", "").trim().ifBlank { obj.optString("trackId", "").trim() }
                val title = clean(obj.optString("collectionName", "")).ifBlank { clean(obj.optString("trackName", "")) }
                if (id.isBlank() || title.isBlank()) continue
                val art = bestArt(obj)
                val feed = obj.optString("feedUrl", "").trim()
                val genresArr = obj.optJSONArray("genres")
                val genres = buildList {
                    if (genresArr != null) {
                        for (j in 0 until genresArr.length()) {
                            // Apple iTunes Search API returns genres as Strings (not {name: ...} objects).
                            val asObj = genresArr.optJSONObject(j)?.optString("name", "").orEmpty().trim()
                            val g = asObj.ifEmpty { genresArr.optString(j, "").trim() }
                            if (g.isNotEmpty()) add(g)
                        }
                    }
                }.distinct().joinToString(", ")
                add(
                    PodcastShow(
                        id = id,
                        title = title,
                        artist = clean(obj.optString("artistName", "")),
                        artworkUrl = art,
                        feedUrl = feed,
                        genres = genres,
                        primaryGenre = obj.optString("primaryGenreName", "").trim(),
                        trackCount = obj.optInt("trackCount", 0),
                        country = obj.optString("country", country).uppercase(Locale.ROOT),
                        source = "apple"
                    )
                )
            }
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    fun parseTopChart(raw: String, country: String = "US"): List<PodcastShow> = runCatching {
        val results = JSONObject(raw).optJSONObject("feed")?.optJSONArray("results") ?: JSONArray()
        buildList {
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val title = clean(obj.optString("name", ""))
                if (id.isBlank() || title.isBlank()) continue
                val genresArr = obj.optJSONArray("genres")
                val genres = buildList {
                    if (genresArr != null) {
                        for (j in 0 until genresArr.length()) {
                            // Apple iTunes Search API returns genres as Strings (not {name: ...} objects).
                            val asObj = genresArr.optJSONObject(j)?.optString("name", "").orEmpty().trim()
                            val g = asObj.ifEmpty { genresArr.optString(j, "").trim() }
                            if (g.isNotEmpty()) add(g)
                        }
                    }
                }.distinct().joinToString(", ")
                add(
                    PodcastShow(
                        id = id,
                        title = title,
                        artist = clean(obj.optString("artistName", "")),
                        artworkUrl = obj.optString("artworkUrl100", "").trim(),
                        feedUrl = "",
                        genres = genres,
                        primaryGenre = genres.substringBefore(",").trim(),
                        trackCount = 0,
                        country = country.uppercase(Locale.ROOT),
                        source = "apple"
                    )
                )
            }
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    // ---------------------------------------------------------------- episodes

    /**
     * Loads episodes for a show. Uses the public RSS feed first (also works for shows added
     * by feed URL), then the iTunes lookup API for catalogue shows without a usable feed.
     */
    suspend fun loadEpisodes(show: PodcastShow): List<PodcastEpisode> = withContext(Dispatchers.IO) {
        if (show.feedUrl.isNotBlank()) {
            val fromFeed = fetchFeedEpisodes(show.feedUrl, show)
            if (fromFeed.isNotEmpty()) return@withContext fromFeed
        }
        val numericId = show.id.toLongOrNull()
        if (numericId != null) {
            val cc = show.country.ifBlank { "US" }.lowercase(Locale.ROOT)
            val url = "https://itunes.apple.com/lookup?id=$numericId&entity=podcastEpisode&limit=100&country=$cc"
            val raw = httpGet(url)
            if (raw != null) {
                val fromApi = parseItunesEpisodes(raw, show)
                if (fromApi.isNotEmpty()) return@withContext fromApi
            }
        }
        emptyList()
    }

    /** Reads a public RSS/Atom feed and returns a show plus its episodes (used for "Add by RSS"). */
    suspend fun probeFeed(feedUrl: String): Pair<PodcastShow, List<PodcastEpisode>>? = withContext(Dispatchers.IO) {
        val url = feedUrl.trim()
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return@withContext null
        val xml = httpGet(url) ?: return@withContext null
        val meta = readFeedHeader(xml)
        val title = meta.title.ifBlank { url.substringAfterLast('/').ifBlank { "Podcast feed" } }
        val show = PodcastShow(
            id = "rss_" + sha1(url).take(16),
            title = title,
            artist = meta.author,
            artworkUrl = meta.artworkUrl,
            feedUrl = url,
            country = meta.language.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT) ?: "",
            source = "rss"
        )
        show to parseFeed(xml, show)
    }

    /** Optional free fyyd discovery fallback (no login, no key, public RSS feeds). */
    suspend fun searchFyydShows(term: String, limit: Int = 25): List<PodcastShow> =
        withContext(Dispatchers.IO) {
            val q = term.trim()
            if (q.isEmpty()) return@withContext emptyList()
            val url = "https://api.fyyd.de/0.2/search/podcast" +
                "?term=${URLEncoder.encode(q, "UTF-8")}&count=${limit.coerceIn(1, 50)}"
            val raw = httpGet(url) ?: return@withContext emptyList()
            runCatching {
                val arr = JSONObject(raw).optJSONArray("data") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val feed = obj.optString("xmlURL", "").trim()
                        val title = clean(obj.optString("title", ""))
                        if (title.isBlank() || (!feed.startsWith("http://", true) && !feed.startsWith("https://", true))) continue
                        val id = obj.optString("id", "").trim().ifBlank { "fyyd_" + sha1(feed).take(12) }
                        val art = obj.optString("imgURL", "").trim().ifBlank { obj.optString("layoutImageURL", "").trim() }
                        val lang = obj.optString("language", "").trim().uppercase(Locale.ROOT)
                        add(
                            PodcastShow(
                                id = "fyyd_$id",
                                title = title,
                                artist = clean(obj.optString("author", "")),
                                artworkUrl = art,
                                feedUrl = feed,
                                genres = "",
                                primaryGenre = "",
                                trackCount = obj.optInt("count_episodes", 0),
                                country = lang,
                                source = "fyyd"
                            )
                        )
                    }
                }.distinctBy { it.feedUrl.lowercase(Locale.ROOT) }
            }.getOrDefault(emptyList())
        }

    fun parseItunesEpisodes(raw: String, show: PodcastShow): List<PodcastEpisode> = runCatching {
        val arr = JSONObject(raw).optJSONArray("results") ?: JSONArray()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val kind = obj.optString("kind", "")
                val wrapper = obj.optString("wrapperType", "")
                if (wrapper == "track" && kind != "podcast-episode") continue
                val audio = obj.optString("episodeUrl", "").trim()
                if (!audio.startsWith("http")) continue
                val id = obj.optString("trackId", "").trim().ifBlank { audio }.take(300)
                add(
                    PodcastEpisode(
                        id = id,
                        showId = show.id,
                        showTitle = show.title,
                        showArtworkUrl = show.artworkUrl,
                        title = clean(obj.optString("trackName", "")).ifBlank { "Episode" },
                        description = stripHtml(clean(obj.optString("description", ""))).take(4000),
                        audioUrl = audio,
                        artworkUrl = bestArt(obj),
                        publishedAt = parseIsoDate(obj.optString("releaseDate", "").trim()),
                        durationSec = obj.optLong("trackTimeMillis", 0L).let { if (it > 0L) it / 1000L else 0L },
                        mimeType = obj.optString("episodeFileExtension", "").let { ext ->
                            when (ext.lowercase(Locale.ROOT)) {
                                "mp3" -> "audio/mpeg"
                                "m4a" -> "audio/mp4"
                                else -> ""
                            }
                        }
                    )
                )
            }
        }.distinctBy { it.id }.take(MAX_FEED_EPISODES)
    }.getOrDefault(emptyList())

    private fun fetchFeedEpisodes(feedUrl: String, show: PodcastShow): List<PodcastEpisode> {
        val xml = httpGet(feedUrl) ?: return emptyList()
        val meta = readFeedHeader(xml)
        val effectiveShow = show.copy(
            title = show.title.ifBlank { meta.title },
            artworkUrl = show.artworkUrl.ifBlank { meta.artworkUrl },
            artist = show.artist.ifBlank { meta.author }
        )
        return parseFeed(xml, effectiveShow)
    }

    private data class FeedHeader(
        val title: String,
        val artworkUrl: String,
        val author: String,
        val language: String
    )

    private fun newSafePullParser(): XmlPullParser {
        val parser = Xml.newPullParser()
        runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false) }
        runCatching { parser.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { parser.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { parser.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        return parser
    }

    /** Returns feed header metadata including `<language>` (safe against XXE/DTD). */
    private fun readFeedHeader(xml: String): FeedHeader {
        var title = ""
        var art = ""
        var author = ""
        var language = ""
        runCatching {
            val parser = newSafePullParser()
            parser.setInput(StringReader(xml))
            var tag = ""
            var event = parser.eventType
            var depth = 0
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        depth++
                        tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                        if (tag == "image") {
                            val href = parser.getAttributeValue(null, "href")
                            if (art.isBlank() && !href.isNullOrBlank() && depth <= 4) art = href
                        }
                        if (tag == "item" || tag == "entry") return@runCatching
                    }
                    XmlPullParser.TEXT -> {
                        val text = parser.text ?: ""
                        if (depth <= 3) {
                            when (tag) {
                                "title" -> if (title.isBlank()) title += text
                                "author", "itunes:author" -> if (author.isBlank()) author += text
                                "language" -> if (language.isBlank()) language += text
                            }
                        } else if (depth == 4 && tag == "author" && author.isBlank()) {
                            author += text
                        }
                    }
                    XmlPullParser.END_TAG -> depth--
                }
                event = parser.next()
            }
        }
        return FeedHeader(clean(title), art.trim(), clean(author), clean(language))
    }

    /**
     * Parses an RSS 2.0 or Atom podcast feed. Each item/entry with an http(s) audio enclosure
     * becomes a [PodcastEpisode]. Items without audio are skipped.
     */
    fun parseFeed(xml: String, show: PodcastShow): List<PodcastEpisode> {
        if (xml.isBlank()) return emptyList()
        return runCatching {
            val parser = newSafePullParser()
            parser.setInput(StringReader(xml))
            var channelTitle = ""
            var channelArt = ""
            var inChannel = false
            var inItem = false
            var tag = ""
            var title = ""
            var desc = ""
            var guid = ""
            var pubDate = ""
            var duration = ""
            var audioUrl = ""
            var mime = ""
            var itemArt = ""
            val items = mutableListOf<PodcastEpisode>()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                        if (!inItem) {
                            if (tag == "channel") inChannel = true
                            if (tag == "entry" && !inChannel) {
                                // Atom feed without <channel>
                                inItem = true
                                title = ""; desc = ""; guid = ""; pubDate = ""; duration = ""
                                audioUrl = ""; mime = ""; itemArt = ""
                            } else if (tag == "item") {
                                inItem = true
                                title = ""; desc = ""; guid = ""; pubDate = ""; duration = ""
                                audioUrl = ""; mime = ""; itemArt = ""
                            } else if (tag == "image" && inChannel) {
                                val href = parser.getAttributeValue(null, "href")
                                if (href != null && channelArt.isBlank()) channelArt = href
                            }
                        } else {
                            when (tag) {
                                "enclosure" -> {
                                    val u = parser.getAttributeValue(null, "url")
                                    val t = parser.getAttributeValue(null, "type")
                                    if (!u.isNullOrBlank()) {
                                        audioUrl = u
                                        mime = t.orEmpty()
                                    }
                                }
                                "link" -> {
                                    val href = parser.getAttributeValue(null, "href")
                                    val rel = parser.getAttributeValue(null, "rel")
                                    val type = parser.getAttributeValue(null, "type")
                                    if (!href.isNullOrBlank() &&
                                        (rel.equals("enclosure", true) || type?.startsWith("audio", true) == true)
                                    ) {
                                        audioUrl = href
                                        mime = type.orEmpty()
                                    }
                                }
                                "content" -> {
                                    val u = parser.getAttributeValue(null, "url")
                                    val t = parser.getAttributeValue(null, "type")
                                    if (!u.isNullOrBlank() && t?.startsWith("audio", true) == true) {
                                        audioUrl = u
                                        mime = t
                                    }
                                }
                                "image" -> {
                                    val href = parser.getAttributeValue(null, "href")
                                    val url = parser.getAttributeValue(null, "url")
                                    if (!href.isNullOrBlank()) itemArt = href
                                    else if (!url.isNullOrBlank()) itemArt = url
                                }
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        val text = parser.text ?: ""
                        if (inItem) {
                            when (tag) {
                                "title" -> if (title.length < 400) title += text
                                "description", "summary" -> if (desc.length < 4000) desc += text
                                "encoded" -> if (desc.isBlank() && text.isNotBlank()) desc += text.take(4000)
                                "guid" -> if (guid.length < 300) guid += text
                                "pubdate", "published", "updated" -> if (pubDate.length < 80) pubDate += text
                                "duration" -> if (duration.length < 24) duration += text
                            }
                        } else if (tag == "title" && channelTitle.length < 300 && text.isNotBlank()) {
                            channelTitle += text
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val end = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                        if (inItem && (end == "item" || end == "entry")) {
                            val audio = audioUrl.trim()
                            if (audio.startsWith("http://", true) || audio.startsWith("https://", true)) {
                                val id = guid.trim().ifBlank { audio }.take(300)
                                val cleanTitle = decodeEntities(title.trim()).ifBlank { "Episode" }
                                items += PodcastEpisode(
                                    id = id,
                                    showId = show.id,
                                    showTitle = show.title.ifBlank { clean(channelTitle) },
                                    showArtworkUrl = show.artworkUrl.ifBlank { channelArt.trim() },
                                    title = cleanTitle,
                                    description = stripHtml(decodeEntities(desc)).take(4000),
                                    audioUrl = audio,
                                    artworkUrl = itemArt.trim(),
                                    publishedAt = parseDate(pubDate.trim()),
                                    durationSec = parseDuration(duration.trim()),
                                    mimeType = mime
                                )
                            }
                            inItem = false
                            tag = ""
                        } else if (end == "channel") {
                            inChannel = false
                            tag = ""
                        } else if (inItem && end == tag) {
                            tag = ""
                        }
                    }
                }
                event = parser.next()
            }
            items.distinctBy { it.id }.take(MAX_FEED_EPISODES)
        }.getOrDefault(emptyList())
    }

    // ---------------------------------------------------------------- downloads

    /**
     * Downloads an episode's public audio enclosure into app-private storage for offline
     * listening. Returns the saved file, or null on any network / storage failure.
     */
    suspend fun downloadEpisodeAudio(
        context: Context,
        episode: PodcastEpisode,
        onProgress: (Float) -> Unit = {}
    ): File? = withContext(Dispatchers.IO) {
        val url = episode.audioUrl.trim()
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return@withContext null
        val dir = File(context.applicationContext.filesDir, "podcast_downloads").apply { mkdirs() }
        val ext = extensionFor(url, episode.mimeType)
        val target = File(dir, "ep_${sha1(episode.episodeKey).take(24)}.$ext")
        if (target.isFile && target.length() > 2048L) {
            onProgress(1f)
            return@withContext target
        }
        val ok = runCatching {
            val req = Request.Builder().url(url).header("User-Agent", UA).build()
            audioClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val body = resp.body ?: return@use false
                val total = body.contentLength()
                val tmp = File(dir, "${target.name}.part")
                try {
                    body.byteStream().use { input ->
                        tmp.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var sum = 0L
                            var lastPct = -1
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                sum += n
                                if (total > 0L) {
                                    val pct = ((sum * 100L) / total).toInt()
                                    if (pct != lastPct && pct % 5 == 0) {
                                        lastPct = pct
                                        onProgress(pct / 100f)
                                    }
                                }
                            }
                        }
                    }
                    if (tmp.length() <= 2048L) {
                        tmp.delete()
                        return@use false
                    }
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                    true
                } finally {
                    if (tmp.exists() && !target.exists()) tmp.delete()
                }
            }
        }.getOrDefault(false)
        if (ok && target.isFile && target.length() > 2048L) {
            onProgress(1f)
            target
        } else null
    }

    private fun extensionFor(url: String, mime: String): String {
        val fromUrl = url.substringBefore('?').substringBefore('#').substringAfterLast('/', "")
            .substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (fromUrl in setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "mp4")) return fromUrl
        val m = mime.lowercase(Locale.ROOT)
        return when {
            m.contains("mpeg") || m.contains("mp3") -> "mp3"
            m.contains("mp4") || m.contains("m4a") || m.contains("aac") -> "m4a"
            m.contains("ogg") -> "ogg"
            else -> "mp3"
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun httpGet(url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "application/json, application/rss+xml, application/xml, text/xml, */*")
            .build()
        apiClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            resp.body?.string()
        }
    }.getOrNull()

    private fun clean(raw: String): String = raw.trim().replace(spaceRegex, " ")

    private fun bestArt(obj: JSONObject): String =
        listOf("artworkUrl600", "artworkUrl100", "artworkUrl60", "artworkUrl30")
            .map { obj.optString(it, "").trim() }
            .firstOrNull { it.startsWith("http") }
            .orEmpty()

    fun stripHtml(raw: String): String =
        raw.replace(tagRegex, " ").replace(spaceRegex, " ").trim()

    fun decodeEntities(raw: String): String {
        var out = raw
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
        out = runCatching {
            numericEntityRegex.replace(out) { m ->
                val hex = m.groupValues[1].isNotEmpty()
                val code = m.groupValues[2].toIntOrNull(if (hex) 16 else 10)
                if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
            }
        }.getOrDefault(out)
        return out
    }

    /** Parses `HH:MM:SS`, `MM:SS` or plain seconds (iTunes duration formats). */
    fun parseDuration(raw: String): Long {
        val t = raw.trim()
        if (t.isEmpty()) return 0L
        val parts = t.split(":").map { it.trim().toDoubleOrNull() }
        if (parts.any { it == null }) return 0L
        val nums = parts.map { it ?: 0.0 }
        val seconds = when (nums.size) {
            1 -> nums[0]
            2 -> nums[0] * 60.0 + nums[1]
            3 -> nums[0] * 3600.0 + nums[1] * 60.0 + nums[2]
            else -> 0.0
        }
        return seconds.toLong().coerceAtLeast(0L)
    }

    private val feedDateFormats = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "EEE, d MMM yyyy HH:mm:ss Z",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd HH:mm:ss"
    )

    fun parseDate(raw: String): Long {
        if (raw.isBlank()) return 0L
        for (pattern in feedDateFormats) {
            val parsed = runCatching {
                val fmt = SimpleDateFormat(pattern, Locale.US)
                fmt.timeZone = TimeZone.getTimeZone("UTC")
                fmt.parse(raw)?.time ?: 0L
            }.getOrDefault(0L)
            if (parsed > 0L) return parsed
        }
        return 0L
    }

    fun parseIsoDate(raw: String): Long = parseDate(raw)

    private fun sha1(value: String): String = runCatching {
        val digest = MessageDigest.getInstance("SHA-1").digest(value.toByteArray(Charsets.UTF_8))
        digest.joinToString("") { "%02x".format(it) }
    }.getOrDefault(value.hashCode().toUInt().toString(16))
}
