package com.example.music

import com.example.data.model.MusicQueueItem
import com.example.data.model.MusicTrack
import java.util.concurrent.atomic.AtomicLong

enum class MusicRepeatMode { OFF, ALL, ONE }

/**
 * Pure queue operations using unique per-occurrence IDs so the same track can
 * appear multiple times without colliding on removal or reordering.
 */
class MusicQueueManager(private val seed: AtomicLong = AtomicLong(1L)) {
    fun wrap(track: MusicTrack): MusicQueueItem =
        MusicQueueItem(occurrenceId = seed.getAndIncrement(), track = track)

    fun wrapAll(tracks: List<MusicTrack>): List<MusicQueueItem> =
        tracks.map { wrap(it) }

    fun insertPlayNext(
        queue: List<MusicQueueItem>,
        currentIndex: Int,
        track: MusicTrack
    ): List<MusicQueueItem> {
        val next = queue.toMutableList()
        val insertAt = if (queue.isEmpty()) 0 else (currentIndex + 1).coerceIn(0, next.size)
        next.add(insertAt, wrap(track))
        return next
    }

    fun append(queue: List<MusicQueueItem>, track: MusicTrack): List<MusicQueueItem> =
        queue + wrap(track)

    fun removeOccurrence(
        queue: List<MusicQueueItem>,
        currentIndex: Int,
        occurrenceId: Long
    ): Pair<List<MusicQueueItem>, Int> {
        val removeIdx = queue.indexOfFirst { it.occurrenceId == occurrenceId }
        if (removeIdx == -1) return queue to currentIndex
        val next = queue.toMutableList().apply { removeAt(removeIdx) }
        val nextIdx = when {
            next.isEmpty() -> 0
            removeIdx < currentIndex -> currentIndex - 1
            removeIdx == currentIndex -> currentIndex.coerceAtMost(next.lastIndex)
            else -> currentIndex
        }
        return next to nextIdx
    }

    fun move(
        queue: List<MusicQueueItem>,
        currentIndex: Int,
        from: Int,
        to: Int
    ): Pair<List<MusicQueueItem>, Int> {
        if (from == to || from !in queue.indices || to !in queue.indices) return queue to currentIndex
        // Only upcoming items may be reordered among upcoming slots; the current row
        // and anything already played stay fixed.
        if (currentIndex in queue.indices && (from <= currentIndex || to <= currentIndex)) {
            return queue to currentIndex
        }
        val currentOccId = queue.getOrNull(currentIndex)?.occurrenceId
        val next = queue.toMutableList()
        val item = next.removeAt(from)
        next.add(to, item)
        val newCurrentIdx = if (currentOccId != null) {
            next.indexOfFirst { it.occurrenceId == currentOccId }.coerceAtLeast(0)
        } else {
            currentIndex.coerceIn(0, next.lastIndex)
        }
        return next to newCurrentIdx
    }

    companion object {
        /** Ignore repeat-one for a failed song. Never pick another copy of a failed recording. */
        internal fun nextAfterFailure(
            queue: List<MusicQueueItem>,
            currentIndex: Int,
            failed: Set<String>,
            shuffle: Boolean,
            repeatMode: MusicRepeatMode,
            hidden: (MusicTrack) -> Boolean
        ): Int? {
            if (currentIndex !in queue.indices) return null
            fun eligible(index: Int): Boolean {
                val track = queue[index].track
                return index != currentIndex && track.stableKey !in failed && !track.isRadioStream &&
                    !track.isPodcast && !track.isUnavailable && !hidden(track)
            }
            if (shuffle) return queue.indices.filter(::eligible).randomOrNull()
            for (step in 1 until queue.size) {
                val index = currentIndex + step
                if (index >= queue.size && repeatMode != MusicRepeatMode.ALL) break
                if (eligible(index % queue.size)) return index % queue.size
            }
            return null
        }

        fun nextIndex(
            currentIndex: Int,
            size: Int,
            shuffleEnabled: Boolean,
            repeatMode: MusicRepeatMode,
            randomPick: ((List<Int>) -> Int)? = null
        ): Int? {
            if (size <= 0) return null
            if (shuffleEnabled && size > 1) {
                val choices = (0 until size).filter { it != currentIndex }
                return randomPick?.invoke(choices) ?: choices.random()
            }
            val candidate = currentIndex + 1
            return when {
                candidate < size -> candidate
                repeatMode == MusicRepeatMode.ALL -> 0
                else -> null
            }
        }

        fun previousIndex(
            currentIndex: Int,
            size: Int,
            repeatMode: MusicRepeatMode
        ): Int? {
            if (size <= 0) return null
            val candidate = currentIndex - 1
            return when {
                candidate >= 0 -> candidate
                repeatMode == MusicRepeatMode.ALL -> size - 1
                else -> 0
            }
        }
    }
}
