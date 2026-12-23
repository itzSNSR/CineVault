package com.example.music

import com.example.data.model.LrcLine
import com.example.data.model.MusicCatalogChoice
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.data.network.LrcLibClient
import com.example.data.network.RadioBrowserClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicV6FeatureTest {

    private fun track(id: String) = MusicTrack(
        id = id,
        source = MusicSource.JIOSAAVN,
        title = "Song $id",
        artist = "Artist"
    )

    // ---------- Best Part (addendum C06) ----------

    private fun heatmapAnswer(heats: List<Float>, segmentMs: Long = 5_000L): JSONObject {
        val markers = JSONArray()
        heats.forEachIndexed { idx, heat ->
            markers.put(
                JSONObject()
                    .put("startMillis", (idx * segmentMs).toString())
                    .put("durationMillis", segmentMs.toString())
                    .put("intensityScoreNormalized", heat.toDouble())
            )
        }
        val markersList = JSONObject()
            .put("markerType", "MARKER_TYPE_HEATMAP")
            .put("markers", markers)
        val entity = JSONObject().put("markersList", markersList)
        val mutation = JSONObject().put(
            "payload",
            JSONObject().put("macroMarkersListEntity", entity)
        )
        return JSONObject().put(
            "frameworkUpdates",
            JSONObject().put(
                "entityBatchUpdate",
                JSONObject().put("mutations", JSONArray().put(mutation))
            )
        )
    }

    @Test fun bestPartParsesRealHeatmapAndFindsBump() {
        // 40 five-second segments = 200 s. Steady low replay with a distinctive bump near 120 s.
        val heats = MutableList(40) { 0.22f }
        for (i in 23..27) heats[i] = 0.92f
        val answer = heatmapAnswer(heats)
        val heat = BestPartDetector.parseHeatmap(answer)
        assertNotNull(heat)
        assertEquals(5_000L, heat!!.segmentMs)
        assertEquals(40, heat.intensity.size)
        assertEquals(200_000L, heat.durationMs)

        val peak = BestPartDetector.peakMs(heat, 200_000L)
        assertNotNull(peak)
        assertTrue("peak=$peak", peak!! in 95_000L..145_000L)

        // Heat-based start snaps back before the detected line when lyrics are available.
        val lines = listOf(
            LrcLine(10_000L, "Intro"),
            LrcLine(peak, "Hook line")
        )
        val result = BestPartDetector.detect(heat, lines, 200_000L)
        assertNotNull(result)
        assertEquals(BestPartResult.Source.HEATMAP, result!!.source)
        assertTrue(result.startMs <= peak)
    }

    @Test fun bestPartFlatHeatmapAndShortSongsNeverFabricateStart() {
        val flat = BestPartHeatmap(5_000L, List(40) { 0.25f })
        assertNull(BestPartDetector.peakMs(flat, 200_000L))
        assertNull(BestPartDetector.detect(flat, emptyList(), 200_000L))
        assertNull(BestPartDetector.detect(null, emptyList(), 200_000L))
        // A song shorter than the minimum is never assigned a Best Part.
        assertNull(BestPartDetector.detect(flat, emptyList(), 45_000L))
        assertNull(BestPartDetector.peakMs(flat, 45_000L))
    }

    @Test fun bestPartFallsBackToFirstRepeatedChorusOnly() {
        val lines = listOf(
            LrcLine(10_000L, "A single opening verse"),
            LrcLine(60_000L, "Chorus line alpha"),
            LrcLine(65_000L, "Chorus line beta"),
            LrcLine(100_000L, "Chorus line alpha"),
            LrcLine(105_000L, "Chorus line beta")
        )
        val result = BestPartDetector.detect(null, lines, 200_000L)
        assertNotNull(result)
        assertEquals(BestPartResult.Source.LYRICS, result!!.source)
        assertEquals(59_750L, result.startMs)

        // Non-repeating synced lyrics produce no invented Best Part.
        val unique = listOf(
            LrcLine(10_000L, "Line one"),
            LrcLine(20_000L, "Line two"),
            LrcLine(30_000L, "Line three"),
            LrcLine(40_000L, "Line four")
        )
        assertNull(BestPartDetector.detect(null, unique, 200_000L))
    }

    @Test fun bestPartHeatmapParserRejectsMalformedOrSparsePayloads() {
        assertNull(BestPartDetector.parseHeatmap(JSONObject()))
        val sparse = heatmapAnswer(listOf(0.1f, 0.9f), segmentMs = 5_000L)
        assertNull(BestPartDetector.parseHeatmap(sparse))
        // Snap without nearby lyric line pulls back one second, never negative.
        assertEquals(99_000L, BestPartDetector.snap(100_000L, emptyList()))
        assertEquals(0L, BestPartDetector.snap(500L, emptyList()))
        assertEquals(98_250L, BestPartDetector.snap(100_000L, listOf(98_500L, 105_000L)))
    }

    // ---------- Enhanced LRC word timing ----------

    @Test fun enhancedLrcParsesRealWordTagsAndKeepsPlainLinesUntimed() {
        val parsed = LrcLibClient.parseLrc(
            "[00:10.00]<00:10.00>Hello <00:10.40>world\n[00:20.00]Plain line"
        )
        assertEquals(2, parsed.size)

        val enhanced = parsed[0]
        assertEquals(10_000L, enhanced.timeMs)
        assertEquals("Hello world", enhanced.text)
        assertEquals(2, enhanced.words.size)
        assertEquals(10_000L, enhanced.words[0].startMs)
        assertEquals(10_400L, enhanced.words[0].endMs)
        assertEquals("Hello ", enhanced.words[0].text)
        assertEquals(10_400L, enhanced.words[1].startMs)
        assertEquals("world", enhanced.words[1].text)

        val plain = parsed[1]
        assertEquals("Plain line", plain.text)
        assertTrue(plain.words.isEmpty())
    }

    @Test fun enhancedLrcPreservesMalayalamUnicodeSpacing() {
        val parsed = LrcLibClient.parseLrc(
            "[00:12.00]<00:12.00>ആദ്യം <00:12.50>മലയാളം <00:13.00>പാട്ട്\n" +
                "[00:15.00]സാധാരണ വരി"
        )
        assertEquals(2, parsed.size)
        val line = parsed[0]
        assertEquals("ആദ്യം മലയാളം പാട്ട്", line.text)
        assertEquals(3, line.words.size)
        assertEquals("ആദ്യം ", line.words[0].text)
        assertEquals("മലയാളം ", line.words[1].text)
        assertEquals("പാട്ട്", line.words[2].text)
        assertEquals(12_000L, line.words[0].startMs)
        assertEquals(12_500L, line.words[1].startMs)
        assertEquals(13_000L, line.words[2].startMs)
        assertTrue(parsed[1].words.isEmpty())
        assertEquals(0, LrcLibClient.findActiveLineIndex(parsed, 12_200L))
        assertEquals(1, LrcLibClient.findActiveLineIndex(parsed, 16_000L))
    }

    @Test fun malformedWordTagsDoNotFabricateTimings() {
        // Word tag without closing '>' must leave the line as plain text.
        val parsed = LrcLibClient.parseLrc("[00:05.00]<00:05.00 Broken tag line")
        assertEquals(1, parsed.size)
        assertTrue(parsed[0].words.isEmpty())
        assertEquals("<00:05.00 Broken tag line", parsed[0].text)
    }

    // ---------- Queue reorder guards ----------

    @Test fun queueMoveOnlyReordersUpcomingItems() {
        val mgr = MusicQueueManager()
        val initial = mgr.wrapAll(listOf(track("a"), track("b"), track("c"), track("d")))
        val currentIdx = 1

        // Moving the current row or an already played row is rejected unchanged.
        val (sameCurrent, idxCurrent) = mgr.move(initial, currentIdx, from = 1, to = 3)
        assertEquals(initial, sameCurrent)
        assertEquals(currentIdx, idxCurrent)
        val (samePlayed, idxPlayed) = mgr.move(initial, currentIdx, from = 0, to = 2)
        assertEquals(initial, samePlayed)
        assertEquals(currentIdx, idxPlayed)
        val (intoCurrent, idxInto) = mgr.move(initial, currentIdx, from = 3, to = 1)
        assertEquals(initial, intoCurrent)
        assertEquals(currentIdx, idxInto)

        // Reordering upcoming occurrences keeps unique occurrence ids and current index.
        val (moved, idxMoved) = mgr.move(initial, currentIdx, from = 3, to = 2)
        assertEquals(currentIdx, idxMoved)
        assertEquals(listOf("a", "b", "d", "c"), moved.map { it.track.id })
        assertEquals(
            listOf(
                initial[0].occurrenceId,
                initial[1].occurrenceId,
                initial[3].occurrenceId,
                initial[2].occurrenceId
            ),
            moved.map { it.occurrenceId }
        )
        assertEquals(initial[2].occurrenceId, moved[3].occurrenceId)
    }

    // ---------- Radio Browser reference helpers & provider policy ----------

    @Test fun radioLanguageCatalogueNormalizesCountsAndSortsByPopularity() {
        val raw = """[
            {"name":"malayalam","stationcount":50},
            {"name":"english","stationcount":120},
            {"name":"tam","stationcount":10},
            {"name":"unknown","stationcount":5},
            {"name":"hindi","stationcount":0}
        ]"""
        val langs = RadioBrowserClient.parseLanguages(raw)
        assertEquals(listOf("English", "Malayalam", "Tamil"), langs)
        assertTrue(RadioBrowserClient.parseLanguages("not json").isEmpty())
    }

    @Test fun radioTagCatalogueFiltersJunkAndCapsResults() {
        val raw = """[
            {"name":"news","stationcount":100},
            {"name":"undefined","stationcount":80},
            {"name":"pop","stationcount":50},
            {"name":"Pop","stationcount":20},
            {"name":"rock","stationcount":10}
        ]"""
        assertEquals(listOf("News", "Pop"), RadioBrowserClient.parseTags(raw, limit = 2))
        assertEquals(listOf("News", "Pop", "Rock"), RadioBrowserClient.parseTags(raw, limit = 10))
        assertTrue(RadioBrowserClient.parseTags("[]").isEmpty())
    }

    @Test fun retiredGaanaProviderMigratesSafelyWithoutListingAsSupported() {
        assertTrue(MusicSource.isRetiredId("gaana"))
        assertEquals(MusicSource.LOCAL, MusicSource.fromId("gaana"))
        assertEquals(MusicCatalogChoice.AUTO, MusicCatalogChoice.fromId("gaana"))
        assertFalse(MusicSource.entries.any { it.id == "gaana" })
        assertFalse(MusicCatalogChoice.entries.any { it.id == "gaana" })
        assertTrue(MusicSource.isRetiredId("karaoke_mugen"))
        assertTrue(MusicSource.isRetiredId("karamoe"))
    }
}
