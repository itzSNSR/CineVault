package com.example.music

import com.example.data.local.MusicDownloadEntity
import com.example.data.model.MusicAudioQuality
import com.example.data.model.MusicSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicDownloadValidatorTest {

    @Test fun youtubeRequestsUseAFiniteEndForFreshAndResumedTransfers() {
        assertEquals("bytes=0-262143", YouTubeDownloadRange.header(0L, 3_200_000L))
        assertEquals("bytes=970718-1232861", YouTubeDownloadRange.header(970_718L, 3_200_000L))
        assertEquals("bytes=0-262143", YouTubeDownloadRange.header(0L, -1L))
        assertEquals("bytes=2359296-2399809", YouTubeDownloadRange.header(2_359_296L, 2_399_810L))
    }

    @Test fun matchedDownloadKeepsDiscoveryIdentityAndActualJioQuality() {
        val row = MusicDownloadEntity(trackKey = "ytmusic:video123456", rawId = "song1234",
            source = MusicSource.JIOSAAVN.id, title = "Title", artist = "Artist", bitrateKbps = 320)
        val track = row.toMusicTrack()
        assertEquals(row.trackKey, track.stableKey)
        assertEquals(MusicSource.JIOSAAVN, track.playbackProvider)
        assertEquals(row.rawId, track.playbackId)
        assertTrue(track.supports320)
        assertFalse(row.copy(bitrateKbps = 160).toMusicTrack().supports320)
    }

    @Test fun shortPartialResponsesContinueFromTheNextByteUntilComplete() {
        val first = requireNotNull(YouTubeDownloadRange.parse("bytes 0-1023/5000", 0L, -1L, 1024L))
        assertEquals(5000L, first.totalBytes)
        assertEquals("bytes=1024-4999", YouTubeDownloadRange.header(first.endExclusive, first.totalBytes))
        val last = requireNotNull(YouTubeDownloadRange.parse("bytes 1024-4999/*", first.endExclusive, first.totalBytes, -1L))
        assertEquals(last.totalBytes, last.endExclusive)
    }

    @Test fun rejectsInvalidRangesBeforeAppendingToAPartialFile() {
        assertNull(YouTubeDownloadRange.parse(null, 1024L, 5000L, 3976L))
        assertNull(YouTubeDownloadRange.parse("bytes 0-1023/5000", 1024L, 5000L, 1024L))
        assertNull(YouTubeDownloadRange.parse("bytes 1024-4999/6000", 1024L, 5000L, 3976L))
        assertNull(YouTubeDownloadRange.parse("bytes 1024-5000/5000", 1024L, 5000L, 3977L))
        assertNull(YouTubeDownloadRange.parse("bytes 1024-4999/5000", 1024L, 5000L, 1000L))
        assertNull(YouTubeDownloadRange.parse("bytes 0-1023/*", 0L, -1L, 1024L))
    }

    @Test fun onlyTheFirstYoutubeRefusalGetsAFreshUrl() {
        for (code in listOf(403, 410)) {
            assertTrue(MusicDownloadValidator.canRefreshDownloadUrl(MusicSource.YTMUSIC, code, 0))
            assertFalse(MusicDownloadValidator.canRefreshDownloadUrl(MusicSource.YTMUSIC, code, 1))
            assertFalse(MusicDownloadValidator.canRefreshDownloadUrl(MusicSource.JIOSAAVN, code, 0))
            assertFalse(MusicDownloadValidator.isRetryableError(code, ""))
        }
        assertFalse(MusicDownloadValidator.canRefreshDownloadUrl(MusicSource.YTMUSIC, 401, 0))
    }

    @Test fun rejectsHtmlJsonAndEmptyErrorPayloads() {
        val html = "<!DOCTYPE html><html>error</html>".toByteArray()
        assertTrue(MusicDownloadValidator.looksLikeErrorPayload(html, html.size))

        val json = """{"error":"forbidden"}""".toByteArray()
        assertTrue(MusicDownloadValidator.looksLikeErrorPayload(json, json.size))

        assertTrue(MusicDownloadValidator.looksLikeErrorPayload(ByteArray(0), 0))
    }

    @Test fun acceptsValidAudioHeaderAndMatchingSize() {
        val mp4Header = byteArrayOf(0, 0, 0, 0x20, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())
        assertFalse(MusicDownloadValidator.looksLikeErrorPayload(mp4Header, mp4Header.size))
        assertNull(
            MusicDownloadValidator.validateBasicIntegrity(
                actualBytes = 5_000_000L,
                expectedBytes = 5_000_000L,
                header = mp4Header,
                headerLength = mp4Header.size
            )
        )
    }

    @Test fun rejectsTruncatedAndTinyDownloads() {
        val mp4Header = byteArrayOf(0, 0, 0, 0x20, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())
        assertNotNull(MusicDownloadValidator.validateBasicIntegrity(1024L, 1024L, mp4Header, mp4Header.size))
        assertNotNull(MusicDownloadValidator.validateBasicIntegrity(400_000L, 500_000L, mp4Header, mp4Header.size))
    }

    @Test fun chooseNearestQualityPrefersExactAndBreaksTiesLower() {
        val exact = MusicDownloadValidator.chooseNearestQuality(MusicAudioQuality.HIGH, listOf(96, 160, 320))
        assertFalse(exact.fellBack)
        assertEquals(320, exact.actualKbps)

        val fallback = MusicDownloadValidator.chooseNearestQuality(MusicAudioQuality.HIGH, listOf(96, 160), "JioSaavn")
        assertTrue(fallback.fellBack)
        assertEquals(160, fallback.actualKbps)
        assertTrue(fallback.message?.contains("Medium") == true)

        val tieLower = MusicDownloadValidator.chooseNearestQuality(MusicAudioQuality.STANDARD, listOf(96, 224), "JioSaavn")
        assertTrue(tieLower.fellBack)
        assertEquals(96, tieLower.actualKbps)
    }

    @Test fun retryAndPartResetPoliciesMatchRootCauseFixes() {
        assertFalse(MusicDownloadValidator.isRetryableError(401, "Unauthorized"))
        assertFalse(MusicDownloadValidator.isRetryableError(403, "Forbidden"))
        assertFalse(MusicDownloadValidator.isRetryableError(404, "Not found"))
        assertFalse(MusicDownloadValidator.isRetryableError(null, "Not enough storage left"))
        assertTrue(MusicDownloadValidator.isRetryableError(416, "Range Not Satisfiable"))
        assertTrue(MusicDownloadValidator.isRetryableError(503, "Service unavailable"))

        assertTrue(MusicDownloadValidator.shouldResetPartOnError("Audio track contains no readable samples"))
        assertTrue(MusicDownloadValidator.shouldResetPartOnError("HTTP 416", httpCode = 416))
        assertFalse(MusicDownloadValidator.shouldResetPartOnError("Connection timed out"))
    }

    @Test fun retiredLegacySourceIsDetectedAndModeTogglesCleanly() {
        assertTrue(MusicSource.isRetiredId("karamoe"))
        assertTrue(MusicSource.isRetiredId("KARAOKE_MUGEN"))
        assertFalse(MusicSource.isRetiredId("jiosaavn"))
        assertEquals(EntertainmentMode.CINEMA, EntertainmentMode.fromId(null))
        assertEquals(EntertainmentMode.MUSIC, EntertainmentMode.CINEMA.toggled())
        assertEquals(EntertainmentMode.CINEMA, EntertainmentMode.MUSIC.toggled())
    }
}
