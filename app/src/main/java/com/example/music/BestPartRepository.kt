package com.example.music

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.model.MusicCatalogChoice
import com.example.data.model.MusicLyrics
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.data.network.YouTubeMusicClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Looks up Best Part starts using real YouTube replay heat (only when YouTube
 * Music is enabled) and already-fetched synced lyrics. Heat curves, video match
 * results and computed starts are cached by recording identity so reopening the
 * player does not re-request the network. Failures are never cached as answers.
 */
object BestPartRepository {
    private const val FILE_NAME = "cine_music_best_part_cache.json"
    private const val MAX_KEPT = 300
    private const val MONTH_MS = 30L * 24 * 3600 * 1000
    private const val WEEK_MS = 7L * 24 * 3600 * 1000
    private const val MATCH_TTL_MS = 3L * 24 * 3600 * 1000
    private const val HEATMAP_TIMEOUT_MS = 8_000L
    private const val MATCH_TIMEOUT_MS = 6_000L
    private val YT_ID = Regex("[A-Za-z0-9_-]{11}")

    private data class StoredHeat(val segmentMs: Long, val intensity: List<Float>, val fetchedAt: Long) {
        fun heatmap(): BestPartHeatmap? =
            if (segmentMs > 0L && intensity.isNotEmpty()) BestPartHeatmap(segmentMs, intensity) else null
    }

    private data class StoredMatch(val videoId: String, val fetchedAt: Long)

    private data class StoredResult(val startMs: Long, val source: BestPartResult.Source, val fetchedAt: Long)

    private val lock = Mutex()
    private var loadedPath: String? = null
    private val heatmaps = ConcurrentHashMap<String, StoredHeat>()
    private val matches = ConcurrentHashMap<String, StoredMatch>()
    private val results = ConcurrentHashMap<String, StoredResult>()

    private fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun recordingIdentity(track: MusicTrack): String {
        val key = MusicMatching.recordingKey(track.title, track.artist)
        return "$key|${track.durationSec}"
    }

    private fun ytHeatAllowed(): Boolean {
        if (!MusicPreferences.showBestPart) return false
        if (MusicPreferences.catalogChoice == MusicCatalogChoice.OFFLINE) return false
        return MusicPreferences.isSourceEnabled(MusicSource.YTMUSIC)
    }

    private suspend fun ensureLoaded(context: Context) = lock.withLock {
        val target = File(context.applicationContext.filesDir, FILE_NAME)
        if (loadedPath == target.absolutePath) return@withLock
        loadedPath = target.absolutePath
        heatmaps.clear()
        matches.clear()
        results.clear()
        withContext(Dispatchers.IO) {
            if (!target.isFile) return@withContext
            runCatching {
                val root = JSONObject(target.readText())
                root.optJSONObject("heatmaps")?.let { map ->
                    val keys = map.keys()
                    while (keys.hasNext()) {
                        val id = keys.next()
                        val o = map.optJSONObject(id) ?: continue
                        val arr = o.optJSONArray("intensity") ?: JSONArray()
                        val values = buildList {
                            for (i in 0 until arr.length()) add(arr.optDouble(i, 0.0).toFloat())
                        }
                        heatmaps[id] = StoredHeat(
                            segmentMs = o.optLong("segmentMs", 0L),
                            intensity = values,
                            fetchedAt = o.optLong("fetchedAt", 0L)
                        )
                    }
                }
                root.optJSONObject("matches")?.let { map ->
                    val keys = map.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val o = map.optJSONObject(key) ?: continue
                        matches[key] = StoredMatch(o.optString("videoId", ""), o.optLong("fetchedAt", 0L))
                    }
                }
                root.optJSONObject("results")?.let { map ->
                    val keys = map.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val o = map.optJSONObject(key) ?: continue
                        val source = runCatching { BestPartResult.Source.valueOf(o.optString("source")) }.getOrNull()
                            ?: continue
                        results[key] = StoredResult(o.optLong("startMs", -1L), source, o.optLong("fetchedAt", 0L))
                    }
                }
            }.onFailure {
                runCatching { target.delete() }
            }
        }
    }

    private suspend fun save(context: Context) = lock.withLock {
        val target = File(context.applicationContext.filesDir, FILE_NAME)
        withContext(Dispatchers.IO) {
            runCatching {
                val heatObj = JSONObject()
                heatmaps.entries.sortedByDescending { it.value.fetchedAt }.take(MAX_KEPT).forEach { (id, heat) ->
                    val arr = JSONArray()
                    heat.intensity.forEach { arr.put(it.toDouble()) }
                    heatObj.put(
                        id,
                        JSONObject()
                            .put("segmentMs", heat.segmentMs)
                            .put("intensity", arr)
                            .put("fetchedAt", heat.fetchedAt)
                    )
                }
                val matchObj = JSONObject()
                matches.entries.sortedByDescending { it.value.fetchedAt }.take(MAX_KEPT).forEach { (key, m) ->
                    matchObj.put(key, JSONObject().put("videoId", m.videoId).put("fetchedAt", m.fetchedAt))
                }
                val resultObj = JSONObject()
                results.entries.sortedByDescending { it.value.fetchedAt }.take(MAX_KEPT).forEach { (key, r) ->
                    resultObj.put(
                        key,
                        JSONObject()
                            .put("startMs", r.startMs)
                            .put("source", r.source.name)
                            .put("fetchedAt", r.fetchedAt)
                    )
                }
                val body = JSONObject()
                    .put("version", 1)
                    .put("heatmaps", heatObj)
                    .put("matches", matchObj)
                    .put("results", resultObj)
                    .toString()
                val tmp = File(target.parentFile, "${target.name}.tmp")
                tmp.writeText(body)
                if (!tmp.renameTo(target)) tmp.copyTo(target, overwrite = true).also { tmp.delete() }
            }
        }
    }

    private suspend fun resolveVideoId(
        context: Context,
        track: MusicTrack,
        identity: String,
        allowYt: Boolean
    ): String? {
        if (track.source == MusicSource.YTMUSIC && YT_ID.matches(track.id)) return track.id
        val now = System.currentTimeMillis()
        val cached = matches[identity]
        if (cached != null && now - cached.fetchedAt < MATCH_TTL_MS) {
            return cached.videoId.takeIf { it.isNotBlank() }
        }
        if (!allowYt || !isOnline(context)) return cached?.videoId?.takeIf { it.isNotBlank() }
        var lookupCompleted = false
        val found = withTimeoutOrNull(MATCH_TIMEOUT_MS) {
            try {
                val id = YouTubeMusicClient.matchVideoId(track.title, track.artist, track.durationSec)
                lookupCompleted = true
                id
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        // Only cache a completed lookup (including a confirmed "no match"); timeouts never poison cache.
        if (lookupCompleted) {
            val value = found.orEmpty()
            matches[identity] = StoredMatch(value, now)
            return value.takeIf { it.isNotBlank() }
        }
        return null
    }

    private suspend fun heatmapFor(
        context: Context,
        videoId: String,
        allowYt: Boolean
    ): BestPartHeatmap? {
        val now = System.currentTimeMillis()
        val kept = heatmaps[videoId]
        if (kept != null) {
            val heat = kept.heatmap()
            val ttl = if (heat != null) MONTH_MS else WEEK_MS
            if (now - kept.fetchedAt < ttl) return heat
        }
        if (!allowYt || !isOnline(context)) return kept?.heatmap()
        val answer = withTimeoutOrNull(HEATMAP_TIMEOUT_MS) {
            try {
                YouTubeMusicClient.webNext(videoId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        } ?: return kept?.heatmap()
        val heat = runCatching { BestPartDetector.parseHeatmap(answer) }.getOrNull()
        heatmaps[videoId] = StoredHeat(
            segmentMs = heat?.segmentMs ?: 0L,
            intensity = heat?.intensity.orEmpty(),
            fetchedAt = now
        )
        return heat
    }

    /**
     * Resolves a Best Part from cached or freshly fetched real signals. Returns
     * null when neither real heat nor a repeated synced chorus exists.
     */
    suspend fun lookup(
        context: Context,
        track: MusicTrack,
        lyrics: MusicLyrics?,
        durationMs: Long
    ): BestPartResult? {
        if (!MusicPreferences.showBestPart || track.isRadioStream) return null
        ensureLoaded(context)
        val identity = recordingIdentity(track)
        val now = System.currentTimeMillis()
        results[identity]?.takeIf { now - it.fetchedAt < MONTH_MS && it.startMs >= 0L }?.let {
            return BestPartResult(it.startMs, it.source)
        }

        val allowYt = ytHeatAllowed()
        val videoId = resolveVideoId(context, track, identity, allowYt)
        val heat = if (videoId != null) heatmapFor(context, videoId, allowYt) else null
        val lines = lyrics?.syncedLines.orEmpty()
        val result = BestPartDetector.detect(heat, lines, durationMs) ?: return null
        results[identity] = StoredResult(result.startMs, result.source, now)
        save(context)
        return result
    }
}
