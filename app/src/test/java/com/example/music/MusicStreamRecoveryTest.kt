package com.example.music

import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicStreamRecoveryTest {
    private fun song(id: String) = MusicTrack(id, MusicSource.JIOSAAVN, id, "Artist")

    @Test fun failedRecordingSkipsDuplicatesHiddenAndUnavailableEvenOnRepeatOne() {
        val failed = song("failed")
        val queue = MusicQueueManager().wrapAll(listOf(
            failed, failed, song("hidden"), song("missing").copy(isUnavailable = true), song("next")
        ))
        for (shuffle in listOf(false, true)) {
            val index = MusicQueueManager.nextAfterFailure(
                queue, 0, setOf(failed.stableKey), shuffle, MusicRepeatMode.ONE
            ) { it.id == "hidden" }
            assertEquals(4, index)
        }
    }

    @Test fun failedQueueStopsUnlessThereIsAnUntriedSongToWrapTo() {
        val songs = listOf(song("a"), song("b"))
        val queue = MusicQueueManager().wrapAll(songs)
        val failed = setOf(songs.last().stableKey)
        fun next(mode: MusicRepeatMode, keys: Set<String>) =
            MusicQueueManager.nextAfterFailure(queue, 1, keys, false, mode) { false }
        assertEquals(null, next(MusicRepeatMode.OFF, failed))
        assertEquals(0, next(MusicRepeatMode.ALL, failed))
        assertEquals(null, next(MusicRepeatMode.ALL, songs.map { it.stableKey }.toSet()))
    }

    @Test fun logicalPlaybackLengthIsIndependentOfHttpWindowSize() {
        val size = 1_048_576L + 176_159L
        assertEquals(size, MusicStreamWindow.remaining(size, 0L, -1L))
        assertEquals(176_159L, MusicStreamWindow.remaining(size, 1_048_576L, -1L))
        assertEquals(0L, MusicStreamWindow.remaining(size, size, -1L))
    }

    @Test fun playbackAndDownloadsCoverTheSameBytesPastTheOldFailurePoint() {
        val size = 2_399_810L
        var offset = 0L
        var windows = 0
        while (offset < size) {
            val length = MusicStreamWindow.requestSize(size - offset)
            assertTrue(length in 1L..262_144L)
            assertEquals("bytes=$offset-${offset + length - 1}", YouTubeDownloadRange.header(offset, size))
            offset += length
            windows++
        }
        assertEquals(10, windows)
        assertEquals(size, offset)
        assertEquals(262_144L, MusicStreamWindow.requestSize(-1L))
    }

    @Test fun aShortResponseContinuesAtTheFirstUnreadByte() {
        val size = 3_200_000L
        val start = 970_718L
        val received = 524_288L
        val next = start + received
        assertEquals(0L, MusicStreamWindow.bytesToSkip(206, "bytes $next-3199999/$size", next))
        assertEquals(size - next, MusicStreamWindow.remaining(size, next, -1L))
        assertEquals(32_768L, MusicStreamWindow.remaining(size, next, 32_768L))
        assertEquals(size - next, MusicStreamWindow.remaining(size, next, Long.MAX_VALUE))
    }

    @Test fun seekingDoesNotAppendTheIntroWhenTheServerIgnoresRange() {
        assertEquals(970_718L, MusicStreamWindow.bytesToSkip(200, null, 970_718L))
        assertEquals(0L, MusicStreamWindow.bytesToSkip(200, null, 0L))
    }

    @Test(expected = IOException::class)
    fun mismatchedPartialResponseIsRejected() {
        MusicStreamWindow.bytesToSkip(206, "bytes 0-1023/3200000", 970_718L)
    }

    @Test fun oneRefreshPerRecordingWithinTheProviderBudget() {
        val first = ResolveAttemptBudget(jioAttemptsUsed = 1, ytAttemptsUsed = 1)
        assertTrue(first.takeYouTubeRefresh())
        assertFalse(first.takeYouTubeRefresh())
        assertEquals(2, first.ytAttemptsUsed)
        assertEquals(1, first.jioAttemptsUsed)
        assertFalse(ResolveAttemptBudget(ytAttemptsUsed = 3).takeYouTubeRefresh())
        val next = ResolveAttemptBudget(ytAttemptsUsed = 1)
        assertTrue(next.takeYouTubeRefresh())
    }
}
