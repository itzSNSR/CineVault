package com.example.music

import com.example.data.model.MusicQueueItem
import com.example.data.model.MusicTrack

/**
 * Pure Auto Queue planner rules.
 *
 * Generated suggestions are always appended AFTER the user's manual entries
 * and remaining context; deduplicated by provider identity AND recording
 * identity against the queue, recent listening and previous generated batches.
 */
object AutoQueuePlanner {
    const val MAX_BATCH = 10
    const val MAX_GENERATED_AHEAD = 10
    const val REFILL_THRESHOLD = 2

    fun upcomingCount(queueSize: Int, currentIndex: Int): Int =
        (queueSize - currentIndex - 1).coerceAtLeast(0)

    fun generatedUpcomingCount(queue: List<MusicQueueItem>, currentIndex: Int, generatedKeys: Set<String>): Int {
        if (queue.isEmpty()) return 0
        val from = (currentIndex + 1).coerceIn(0, queue.size)
        return queue.subList(from, queue.size).count { item ->
            val rec = MusicMatching.recordingKey(item.track.title, item.track.artist)
            item.track.stableKey in generatedKeys || "rec:$rec" in generatedKeys || rec in generatedKeys
        }
    }

    fun shouldRefill(
        autoplayEnabled: Boolean,
        repeatMode: MusicRepeatMode,
        queueSize: Int,
        currentIndex: Int,
        isRadio: Boolean,
        inFlight: Boolean,
        generatedAhead: Int,
        hasEnabledDiscoverySource: Boolean,
        online: Boolean,
        force: Boolean = false,
        offlineSession: Boolean = false
    ): Boolean {
        if (!autoplayEnabled || !online || isRadio || !hasEnabledDiscoverySource) return false
        if (repeatMode != MusicRepeatMode.OFF) return false
        if (inFlight) return false
        if (generatedAhead >= MAX_GENERATED_AHEAD) return false
        val upcoming = upcomingCount(queueSize, currentIndex)
        // Issue 19: In an offline/Downloads session with ∞ toggled ON, finish the ENTIRE
        // local queue before requesting online recommendations (only refill at the end).
        if (offlineSession) return force || upcoming == 0
        return force || upcoming <= REFILL_THRESHOLD
    }

    fun recordingIdentity(track: MusicTrack): String =
        "rec:" + MusicMatching.recordingKey(track.title, track.artist)

    /**
     * Selects up to [limit] genuinely new candidate tracks.
     * [exclusionKeys] holds every currently queued track key plus recent listening keys;
     * [generatedHistory] holds previously generated stable keys and recording identities.
     */
    fun selectNewTracks(
        candidates: List<MusicTrack>,
        exclusionKeys: Set<String>,
        generatedHistory: Set<String>,
        limit: Int = MAX_BATCH
    ): List<MusicTrack> {
        if (candidates.isEmpty() || limit <= 0) return emptyList()
        val blocked = mutableSetOf<String>()
        blocked.addAll(exclusionKeys)
        blocked.addAll(generatedHistory)
        val chosen = mutableListOf<MusicTrack>()
        for (c in candidates) {
            if (c.isRadioStream || c.isUnavailable) continue
            if (c.stableKey.isBlank()) continue
            val rec = recordingIdentity(c)
            if (c.stableKey in blocked || rec in blocked) continue
            blocked.add(c.stableKey)
            blocked.add(rec)
            chosen.add(c)
            if (chosen.size >= limit) break
        }
        return chosen
    }

    fun mergeGenerated(existing: List<MusicQueueItem>, generated: List<MusicQueueItem>): List<MusicQueueItem> =
        existing + generated.map { if (it.fromAutoQueue) it else it.copy(fromAutoQueue = true) }
}
