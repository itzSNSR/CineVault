package com.example.music

import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.data.network.JioSaavnNetworkClient
import com.example.data.network.LrcLibClient
import com.example.data.network.RadioBrowserClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicCoreLogicTest {

    private fun track(id: String) = MusicTrack(id = id, source = MusicSource.JIOSAAVN, title = "Song $id", artist = "Artist")

    @Test fun queueAssignsUniqueOccurrenceIdsForRepeatedSongs() {
        val mgr = MusicQueueManager()
        val initial = mgr.wrapAll(listOf(track("a"), track("b"), track("a")))
        assertEquals(3, initial.size)
        assertNotEquals(initial[0].occurrenceId, initial[2].occurrenceId)

        val (afterRemove, idx) = mgr.removeOccurrence(initial, currentIndex = 0, occurrenceId = initial[2].occurrenceId)
        assertEquals(2, afterRemove.size)
        assertEquals(0, idx)
        assertEquals(initial[0].occurrenceId, afterRemove[0].occurrenceId)
    }

    @Test fun nextAndPrevRespectRepeatAndShuffle() {
        assertNull(MusicQueueManager.nextIndex(2, 3, shuffleEnabled = false, repeatMode = MusicRepeatMode.OFF))
        assertEquals(0, MusicQueueManager.nextIndex(2, 3, shuffleEnabled = false, repeatMode = MusicRepeatMode.ALL))
        assertEquals(1, MusicQueueManager.nextIndex(0, 3, shuffleEnabled = true, repeatMode = MusicRepeatMode.OFF, randomPick = { it.first() }))
        assertEquals(2, MusicQueueManager.previousIndex(0, 3, repeatMode = MusicRepeatMode.ALL))
    }

    @Test fun saavnStreamSelectorVerifies320FlagAndPreservesQueryParams() {
        val raw = "https://aac.saavncdn.com/123/file_96.mp4?expires=999"
        val hi = JioSaavnNetworkClient.selectSaavnStream(raw, supports320 = true, preferredKbps = 320)
        assertEquals("https://aac.saavncdn.com/123/file_320.mp4?expires=999", hi?.url)
        assertEquals(320, hi?.actualKbps)

        val capped = JioSaavnNetworkClient.selectSaavnStream(raw, supports320 = false, preferredKbps = 320)
        assertEquals("https://aac.saavncdn.com/123/file_160.mp4?expires=999", capped?.url)
        assertEquals(160, capped?.actualKbps)

        val unknown = JioSaavnNetworkClient.selectSaavnStream("https://example.com/custom.m4a", supports320 = true, preferredKbps = 320)
        assertNull(unknown?.actualKbps)
    }

    @Test fun lrcParserAndActiveLineLookupWorkAccurately() {
        val lines = LrcLibClient.parseLrc("[00:10.50]First line\n[00:20.00]Second line\n[01:02.250]Third line")
        assertEquals(3, lines.size)
        assertEquals(10_500L, lines[0].timeMs)
        assertEquals(-1, LrcLibClient.findActiveLineIndex(lines, 5_000L))
        assertEquals(0, LrcLibClient.findActiveLineIndex(lines, 15_000L))
        assertEquals(2, LrcLibClient.findActiveLineIndex(lines, 70_000L))
    }

    @Test fun radioLanguageNormalizationHandlesAliasesAndIgnoresUnknown() {
        assertEquals("Malayalam", RadioBrowserClient.normalizeLanguage("mal"))
        assertEquals("Tamil", RadioBrowserClient.normalizeLanguage("tam"))
        assertEquals("Hindi", RadioBrowserClient.normalizeLanguage("HIN"))
        assertEquals("", RadioBrowserClient.normalizeLanguage("unknown"))

        val stations = RadioBrowserClient.parseStations(
            """[
                {"stationuuid":"u1","name":"Club FM","url":"https://stream.example/a","favicon":"http://zeno.fm/favicon.ico","language":"malayalam, english","countrycode":"IN"},
                {"stationuuid":"u2","name":"No Logo FM","url":"https://stream.example/b","favicon":null,"language":"hindi","countrycode":"IN"}
            ]"""
        )
        assertEquals(2, stations.size)
        assertEquals("http://zeno.fm/favicon.ico", stations[0].favicon)
        assertEquals("", stations[1].favicon)
        val langs = RadioBrowserClient.extractLanguages(stations)
        assertTrue(langs.contains("Malayalam"))
        assertTrue(langs.contains("English"))
    }

    @Test fun eqPresetsAndInterpolationUseSixCanonicalBands() {
        assertEquals(6, EqPresets.bandFrequenciesHz.size)
        assertTrue(EqPresets.popular.all { it.gainsDb.size == 6 })
        assertTrue(EqPresets.legacy.all { it.gainsDb.size == 6 })
        assertEquals(listOf("V", "U", "W", "Warm", "Bright", "Balanced"), EqPresets.popular.map { it.name })
        val flat = EqPresets.legacy.first { it.name == "Flat" }
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f, 0f), flat.gainsDb)
        assertEquals(3f, MusicAudioEffects.interpolateGainDb(1000, listOf(0f, 0f, 3f, 0f, 0f, 0f)), 0.01f)
        // Logarithmic (octave) midpoint between 250 Hz and 1000 Hz is 500 Hz.
        assertEquals(1.5f, MusicAudioEffects.interpolateGainDb(500, listOf(0f, 0f, 3f, 0f, 0f, 0f)), 0.01f)
    }

    @Test fun csvPlaylistParserHandlesHeadersAndQuotes() {
        val csv = """
            Track Name,Artist Name(s)
            "Angu Vaana Konilu","K. S. Harisankar"
            Peelings,Devi Sri Prasad
        """.trimIndent()
        val parsed = LocalMusicManager.parsePlaylistCsv(csv)
        assertEquals(2, parsed.size)
        assertEquals("Angu Vaana Konilu" to "K. S. Harisankar", parsed[0])
        assertEquals("Peelings" to "Devi Sri Prasad", parsed[1])
    }
}
