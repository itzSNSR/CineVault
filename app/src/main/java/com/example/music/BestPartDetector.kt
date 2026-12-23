package com.example.music

import com.example.data.model.LrcLine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/** YouTube "Most replayed" curve: one normalized 0..1 intensity per equal segment. */
data class BestPartHeatmap(
    val segmentMs: Long,
    val intensity: List<Float>
) {
    val durationMs: Long get() = segmentMs * intensity.size
}

/** A genuine Best Part start derived from either YouTube replay heat or synced lyrics. */
data class BestPartResult(
    val startMs: Long,
    val source: Source
) {
    enum class Source { HEATMAP, LYRICS }
}

/**
 * Clean-room Best Part detection.
 *
 * Implemented clean-room with Android's org.json:
 * - Trust a real bump in YouTube's "Most replayed" curve first.
 * - Otherwise use the first repeated chorus block in synced lyrics.
 * - Otherwise return null so the UI hides the pill; no fabricated timestamps.
 */
object BestPartDetector {
    const val SKIP_HEAD_MS = 5_000L
    const val SKIP_TAIL_MS = 30_000L
    const val MIN_SONG_MS = 60_000L

    private const val MIN_MARKERS = 10
    private const val MIN_RISE = 0.08f
    private const val MIN_LIFT = 0.03f
    private const val SMOOTH_HALF_MS = 4_500.0
    private const val TREND_HALF_MS = 45_000.0
    private const val TREND_FLOOR = 0.05f

    private fun collectObjectsForKey(node: Any?, key: String, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject(key)?.let { out.add(it) }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k == key) continue
                    collectObjectsForKey(node.opt(k), key, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) collectObjectsForKey(node.opt(i), key, out)
            }
        }
    }

    private fun optStringValue(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.opt(key)
        return when (value) {
            is Number -> value.toString()
            is String -> value
            else -> null
        }
    }

    /** Parses the heat markers from a youtube.com `/next` response anywhere in framework updates. */
    fun parseHeatmap(answer: JSONObject): BestPartHeatmap? {
        val entities = mutableListOf<JSONObject>()
        collectObjectsForKey(answer, "macroMarkersListEntity", entities)
        val entity = entities.firstOrNull { entity ->
            entity.optJSONObject("markersList")?.optString("markerType") == "MARKER_TYPE_HEATMAP"
        } ?: return null
        val markers = entity.optJSONObject("markersList")?.optJSONArray("markers") ?: return null
        data class Marker(val startMs: Long, val segmentMs: Long, val heat: Float)
        val parsed = mutableListOf<Marker>()
        for (i in 0 until markers.length()) {
            val marker = markers.optJSONObject(i) ?: continue
            val start = optStringValue(marker, "startMillis")?.toLongOrNull() ?: continue
            val duration = optStringValue(marker, "durationMillis")?.toLongOrNull() ?: continue
            val heat = optStringValue(marker, "intensityScoreNormalized")?.toFloatOrNull() ?: continue
            parsed.add(Marker(start, duration, heat.coerceIn(0f, 1f)))
        }
        if (parsed.size < MIN_MARKERS) return null
        val sorted = parsed.sortedBy { it.startMs }
        val segment = sorted.map { it.segmentMs }.sorted()[sorted.size / 2]
        if (segment <= 0L) return null
        return BestPartHeatmap(segment, sorted.map { it.heat })
    }

    /**
     * Finds the strongest bump above the falling replay trend, then walks back to
     * where that bump starts climbing. Returns null when nothing genuinely stands out.
     */
    fun peakMs(heat: BestPartHeatmap, durationMs: Long = 0L): Long? {
        val duration = durationMs.takeIf { it > 0L } ?: heat.durationMs
        val n = heat.intensity.size
        if (duration < MIN_SONG_MS || n < MIN_MARKERS || heat.segmentMs <= 0L) return null
        val seg = heat.segmentMs
        val half = (SMOOTH_HALF_MS / seg).roundToInt().coerceAtLeast(1)
        val smooth = FloatArray(n) { i ->
            var sum = 0f
            var count = 0
            for (j in (i - half).coerceAtLeast(0)..(i + half).coerceAtMost(n - 1)) {
                sum += heat.intensity[j]
                count++
            }
            if (count == 0) 0f else sum / count
        }
        val wide = (TREND_HALF_MS / seg).roundToInt().coerceAtLeast(3)
        val trend = FloatArray(n) { i ->
            val from = (i - wide).coerceAtLeast(1)
            val to = (i + wide).coerceAtMost(n - 1)
            if (from > to) {
                TREND_FLOOR
            } else {
                val window = (from..to).map { smooth[it] }.sorted()
                window[window.size / 2]
            }
        }
        fun rise(i: Int): Float = smooth[i] / trend[i].coerceAtLeast(TREND_FLOOR) - 1f

        val head = maxOf(SKIP_HEAD_MS, 2 * seg)
        val candidates = (0 until n).filter { i ->
            i * seg >= head && i * seg <= duration - SKIP_TAIL_MS
        }
        if (candidates.isEmpty()) return null
        val peak = candidates.maxByOrNull { rise(it) } ?: return null
        if (rise(peak) < MIN_RISE || smooth[peak] - trend[peak] < MIN_LIFT) return null

        val floor = rise(peak) * 0.5f
        var start = peak
        while (start - 1 in candidates && rise(start - 1) >= floor) start--
        var jump = start
        for (i in start..peak) {
            if (heat.intensity[i] / trend[i].coerceAtLeast(TREND_FLOOR) - 1f >= floor) {
                jump = i
                break
            }
        }
        return jump * seg
    }

    private fun normalizeLyricText(text: String): String =
        text.lowercase().filter { it.isLetterOrDigit() }

    /** Earliest line of the most repeated lyric block; null when no chorus repeats. */
    fun chorusMs(lines: List<LrcLine>, durationMs: Long): Long? {
        if (durationMs in 1 until MIN_SONG_MS) return null
        val timed = lines.filter { it.timeMs >= 0L && it.text.isNotBlank() }
        if (timed.size < 4) return null
        val keys = timed.map { normalizeLyricText(it.text) }
        val counts = keys.filter { it.length >= 4 }.groupingBy { it }.eachCount()
        val most = counts.values.maxOrNull() ?: return null
        if (most < 2) return null
        val limit = if (durationMs > 0L) durationMs - SKIP_TAIL_MS else Long.MAX_VALUE
        val first = keys.indices.firstOrNull { i ->
            counts[keys[i]] == most && timed[i].timeMs >= SKIP_HEAD_MS && timed[i].timeMs <= limit
        } ?: return null
        var start = first
        while (start - 1 >= 0) {
            val count = counts[keys[start - 1]] ?: 0
            if (count < 2 || count < most - 1) break
            if (timed[start - 1].timeMs < SKIP_HEAD_MS || first - start >= 4) break
            start--
        }
        return timed[start].timeMs
    }

    /** Pulls a target back to a nearby lyric line start, or one second earlier. */
    fun snap(targetMs: Long, lineStarts: List<Long>): Long {
        lineStarts
            .filter { it in (targetMs - 4_000L)..(targetMs + 1_500L) }
            .minByOrNull { abs(it - targetMs) + if (it > targetMs) 1_500L else 0L }
            ?.let { return (it - 250L).coerceAtLeast(0L) }
        return (targetMs - 1_000L).coerceAtLeast(0L)
    }

    /**
     * Picks a genuine best part or returns null. Heatmap wins over synced lyrics;
     * there is deliberately no fabricated fallback time.
     */
    fun detect(
        heatmap: BestPartHeatmap?,
        lines: List<LrcLine>,
        durationMs: Long
    ): BestPartResult? {
        val effectiveDuration = durationMs.takeIf { it > 0L } ?: heatmap?.durationMs ?: 0L
        val lineStarts = lines.filter { it.timeMs >= 0L && it.text.isNotBlank() }.map { it.timeMs }
        heatmap?.let { heat ->
            peakMs(heat, effectiveDuration)?.let { peak ->
                return BestPartResult(snap(peak, lineStarts), BestPartResult.Source.HEATMAP)
            }
        }
        chorusMs(lines, effectiveDuration)?.let { chorus ->
            return BestPartResult(snap(chorus, lineStarts), BestPartResult.Source.LYRICS)
        }
        return null
    }
}
