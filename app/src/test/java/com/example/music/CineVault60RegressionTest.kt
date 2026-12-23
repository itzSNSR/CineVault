package com.example.music

import com.example.data.download.DownloadFolderMigrator
import com.example.data.download.MovieDownloadCleanup
import com.example.data.local.MovieDatabase
import com.example.data.local.MusicHiddenTrackEntity
import com.example.ui.music.SmartArtworkCrop
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.lang.reflect.Proxy
import com.example.data.model.BassMode
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.data.model.RadioStation
import com.example.data.network.LrcLibClient
import com.example.data.network.RadioBrowserClient
import com.example.util.LatestAvailability
import com.example.util.LatestAvailabilityChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM regression tests covering the CineVault 6.0 44-issue fixes.
 * Execution happens in the authorized cloud build (`:app:testDebugUnitTest`).
 */
class CineVault60RegressionTest {

    @Test
    fun eqAtomicBandUpdatePreservesAllOtherFiveBands() {
        // Reproduce exact Issue 30 sequence without Android Context:
        // flat -> 1 kHz (band 2) = +6 dB -> 4 kHz (band 3) = -6 dB -> [0, 0, 6, -6, 0, 0]
        MusicPreferences.resetEqToFlat()
        MusicPreferences.updateEqBand(2, 6f, persistNow = false)
        assertEquals(listOf(0f, 0f, 6f, 0f, 0f, 0f), MusicPreferences.eqGainsDb)

        // Touching band 3 without changing value must keep band 2 at +6.
        MusicPreferences.updateEqBand(3, 0f, persistNow = false)
        assertEquals(listOf(0f, 0f, 6f, 0f, 0f, 0f), MusicPreferences.eqGainsDb)

        // Dragging band 3 to -6 must keep band 2 at +6.
        val after = MusicPreferences.updateEqBand(3, -6f, persistNow = false)
        assertEquals(listOf(0f, 0f, 6f, -6f, 0f, 0f), after)

        // Edit all six bands in arbitrary order -> [2, -3, 6, -6, 1, 4].
        MusicPreferences.updateEqBand(5, 4f, persistNow = false)
        MusicPreferences.updateEqBand(0, 2f, persistNow = false)
        MusicPreferences.updateEqBand(4, 1f, persistNow = false)
        MusicPreferences.updateEqBand(1, -3f, persistNow = false)
        assertEquals(listOf(2f, -3f, 6f, -6f, 1f, 4f), MusicPreferences.eqGainsDb)

        // Reset leaves gains flat.
        MusicPreferences.resetEqToFlat()
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f, 0f), MusicPreferences.eqGainsDb)
    }

    @Test
    fun eqLayoutBuildsIndependentBassAndEnhancementSlots() {
        val (gains, preamp) = MusicEqLayout.buildTargetGains(
            eqEnabled = true,
            userGainsDb = listOf(0f, 0f, 6f, -6f, 0f, 0f),
            bassMode = BassMode.BASS_BOOST,
            bassStrength = 1.0f,
            enhanceActive = true
        )
        assertEquals(6f, gains[2], 0.001f)
        assertEquals(-6f, gains[3], 0.001f)
        assertEquals(5f, gains[MusicEqLayout.SLOT_BASS_LOW], 0.001f)
        assertEquals(1.6f, gains[MusicEqLayout.SLOT_ENHANCE_HIGH], 0.001f)
        assertTrue("Preamp must attenuate boosts to guard against overs", preamp < 0f)

        // EQ Off preserves Extra Bass / Enhancement slots while flattening user 0..5 bands.
        val (bypassed, _) = MusicEqLayout.buildTargetGains(
            eqEnabled = false,
            userGainsDb = listOf(0f, 0f, 6f, -6f, 0f, 0f),
            bassMode = BassMode.BASS_BOOST,
            bassStrength = 1.0f,
            enhanceActive = false
        )
        assertEquals(0f, bypassed[2], 0.001f)
        assertEquals(5f, bypassed[MusicEqLayout.SLOT_BASS_LOW], 0.001f)
    }

    @Test
    fun logarithmicInterpolationAtOctaveMidpoint() {
        val gains = listOf(0f, 0f, 6f, 0f, 0f, 0f) // 250=0, 1000=6
        val mid500 = MusicAudioEffects.interpolateGainDb(500, gains)
        assertEquals(3f, mid500, 0.1f)
    }

    @Test
    fun hiddenSongsMatchAcrossProvidersButKeepDifferentVersionsVisible() {
        val jioOriginal = MusicTrack("j1", MusicSource.JIOSAAVN, "Vayyado", "Arjun", durationSec = 210)
        val ytOriginal = MusicTrack("abcdefghijk", MusicSource.YTMUSIC, "Vayyado", "Arjun", durationSec = 212)
        val remix = MusicTrack("j2", MusicSource.JIOSAAVN, "Vayyado (Remix)", "Arjun", durationSec = 230)
        val unrelated = MusicTrack("j3", MusicSource.JIOSAAVN, "Happy", "Pharrell", durationSec = 232)

        val entity = MusicHiddenTrackEntity(
            trackKey = jioOriginal.stableKey,
            source = jioOriginal.source.id,
            rawId = jioOriginal.id,
            title = jioOriginal.title,
            artist = jioOriginal.artist,
            recordingKey = MusicMatching.recordingKey(jioOriginal.title, jioOriginal.artist)
        )
        MusicHiddenTracksStore.setSnapshotForTesting(listOf(entity))
        try {
            assertTrue(MusicHiddenTracksStore.isHidden(jioOriginal))
            assertTrue(MusicHiddenTracksStore.isHidden(ytOriginal))
            assertFalse(MusicHiddenTracksStore.isHidden(remix))
            assertFalse(MusicHiddenTracksStore.isHidden(unrelated))
        } finally {
            MusicHiddenTracksStore.setSnapshotForTesting(emptyList())
        }
    }

    @Test
    fun offlineAutoQueueOnlyRefillsAfterLocalQueueEnds() {
        assertFalse(
            AutoQueuePlanner.shouldRefill(
                autoplayEnabled = true,
                repeatMode = MusicRepeatMode.OFF,
                queueSize = 5,
                currentIndex = 2, // 2 local tracks still ahead
                isRadio = false,
                inFlight = false,
                generatedAhead = 0,
                hasEnabledDiscoverySource = true,
                online = true,
                force = false,
                offlineSession = true
            )
        )
        assertTrue(
            AutoQueuePlanner.shouldRefill(
                autoplayEnabled = true,
                repeatMode = MusicRepeatMode.OFF,
                queueSize = 5,
                currentIndex = 4, // at final local track
                isRadio = false,
                inFlight = false,
                generatedAhead = 0,
                hasEnabledDiscoverySource = true,
                online = true,
                force = false,
                offlineSession = true
            )
        )
    }

    @Test
    fun resolveBudgetTracksProvidersIndependently() {
        val budget = ResolveAttemptBudget()
        assertEquals(3, budget.remainingFor(MusicSource.JIOSAAVN))
        assertEquals(3, budget.remainingFor(MusicSource.YTMUSIC))
        budget.jioAttemptsUsed = 3
        assertEquals(0, budget.remainingFor(MusicSource.JIOSAAVN))
        assertEquals(3, budget.remainingFor(MusicSource.YTMUSIC))
    }

    @Test
    fun youtubeMediaTransportHeadersRangesAndExpiry() {
        val vrUrl = "https://rr1---sn-abcd.googlevideo.com/videoplayback?c=ANDROID_VR&cver=1.65.10&clen=4000000&expire=1900000000"
        val vrHeaders = YouTubeMediaTransport.headersFor(vrUrl)
        assertEquals(YouTubeMediaTransport.ANDROID_VR_1_65_UA, vrHeaders["User-Agent"])
        assertNull(vrHeaders["Origin"])
        assertEquals(YouTubeMediaTransport.RANGE_BYTES_NARROW, YouTubeMediaTransport.rangeBytesFor(vrUrl))
        assertFalse(YouTubeMediaTransport.isNearExpiry(vrUrl, nowEpochMs = 1_700_000_000_000L))
        assertTrue(YouTubeMediaTransport.isNearExpiry(vrUrl, nowEpochMs = 1_899_999_950_000L))

        val webUrl = "https://rr1---sn-abcd.googlevideo.com/videoplayback?c=WEB_REMIX&cver=1.20260707.12.00"
        val webHeaders = YouTubeMediaTransport.headersFor(webUrl)
        assertEquals("https://music.youtube.com", webHeaders["Origin"])
        assertEquals(YouTubeMediaTransport.RANGE_BYTES_DEFAULT, YouTubeMediaTransport.rangeBytesFor(webUrl))
    }

    @Test
    fun radioFrequencyVariantsDeduplicateAndMatchMhz() {
        val variants = RadioBrowserClient.searchQueryVariants("101.9 MHz")
        assertTrue(variants.any { it == "101.9" })
        assertTrue(variants.any { it == "101.9 FM" })
        assertTrue(variants.any { it == "1019" })
        // Case-deduplicated: no separate "101.9 fm" entry wasting a network request.
        assertEquals(variants.size, variants.map { it.lowercase() }.distinct().size)

        val st = RadioStation("uuid1", "Club FM 101.9", "https://example.com/stream", language = "malayalam", country = "India")
        assertTrue(RadioBrowserClient.stationMatchesSearch(st, "101.9 MHz"))
        assertTrue(RadioBrowserClient.stationMatchesSearch(st, "101.9 FM"))
        assertTrue(RadioBrowserClient.stationMatchesSearch(st, "101.9"))
    }

    @Test
    fun lrcLibDecodesEntitiesAndGivesLastWordFiniteEnd() {
        val enhanced = "[00:10.00]<00:10.00>I&#x27;m <00:10.50>here"
        val parsed = LrcLibClient.parseLrc(enhanced)
        assertEquals(1, parsed.size)
        assertTrue(parsed[0].text.contains("I'm"))
        assertEquals(2, parsed[0].words.size)
        assertTrue(parsed[0].words.last().endMs > parsed[0].words.last().startMs)

        // Plain line-timed LRC must NOT fabricate word timings.
        val plain = "[00:12.00]Just a plain line"
        val plainParsed = LrcLibClient.parseLrc(plain)
        assertEquals(1, plainParsed.size)
        assertTrue(plainParsed[0].words.isEmpty())
    }

    @Test
    fun latestAvailabilityDoesNotFalselyMarkPastYearComingSoon() {
        assertEquals(LatestAvailability.RELEASED, LatestAvailabilityChecker.interpret(true, false))
        assertEquals(LatestAvailability.COMING_SOON, LatestAvailabilityChecker.interpret(false, true))
        assertEquals(LatestAvailability.UNKNOWN, LatestAvailabilityChecker.interpret(false, false))
        assertNotNull(LatestAvailabilityChecker.interpret(null, false))
    }

    @Test
    fun earlyPreloadTriggersShortlyAfterStabilizationWellBeforeHalfway() {
        // 3-minute song: triggers at ~3s (1.6%), NOT 45% (81s)!
        assertEquals(3_000L, PreloadPolicy.earlyTriggerPositionMs(180_000L))
        assertFalse(PreloadPolicy.shouldTrigger(positionMs = 3_500L, durationMs = 180_000L, isPlaying = true, isBuffering = true, stablePlayMs = 2_000L))
        assertFalse(PreloadPolicy.shouldTrigger(positionMs = 3_500L, durationMs = 180_000L, isPlaying = true, isBuffering = false, stablePlayMs = 500L))
        assertTrue(PreloadPolicy.shouldTrigger(positionMs = 3_500L, durationMs = 180_000L, isPlaying = true, isBuffering = false, stablePlayMs = 1_600L))
        // Short 10s track triggers at ~1.6s.
        assertTrue(PreloadPolicy.earlyTriggerPositionMs(10_000L) < 5_000L)
    }

    @Test
    fun smartArtworkCropPreservesSquareAndDarkArtWhileCroppingLetterbox() {
        // 1. Genuine square image is always untouched, even with black edges.
        val sqW = 64
        val sqH = 64
        val sqPixels = IntArray(sqW * sqH) { 0xFF000000.toInt() }
        assertNull(SmartArtworkCrop.detectLetterboxRect(sqPixels, sqW, sqH))

        // 2. Non-square 16:9 frame with real black top/bottom bars around bright center gets cropped.
        val w = 160
        val h = 90
        val bar = 16
        val letterboxed = IntArray(w * h) { idx ->
            val y = idx / w
            if (y < bar || y >= h - bar) 0xFF000000.toInt()
            else 0xFFCC8844.toInt()
        }
        val rect = SmartArtworkCrop.detectLetterboxRect(letterboxed, w, h)
        assertNotNull(rect)
        assertEquals(bar, rect!!.top)
        assertEquals(h - 2 * bar, rect.height)
        assertEquals(w, rect.width)

        // 3. Intentionally dark textured non-square artwork is NOT trimmed.
        val darkArt = IntArray(w * h) { idx ->
            val r = 20 + (idx % 17)
            val g = 24 + (idx % 13)
            val b = 30 + (idx % 19)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        assertNull(SmartArtworkCrop.detectLetterboxRect(darkArt, w, h))
    }

    @Test
    fun folderMigratorSanitizesNamesChecksSpaceAndAvoidsCollisions() {
        assertEquals("A_B_Album", DownloadFolderMigrator.sanitizeFolderName("A/B:Album"))
        assertEquals("Music", DownloadFolderMigrator.sanitizeFolderName("   ...  ", "Music"))
        assertTrue(DownloadFolderMigrator.hasEnoughSpace(freeBytes = 100_000_000L, fileBytes = 10_000_000L))
        assertFalse(DownloadFolderMigrator.hasEnoughSpace(freeBytes = 10_000_000L, fileBytes = 10_000_000L))

        val tmpDir = kotlin.io.path.createTempDirectory("cv_mig_test").toFile()
        try {
            val existing = File(tmpDir, "song.m4a").apply { writeText("existing") }
            val resolved = DownloadFolderMigrator.uniqueDestination(tmpDir, "song.m4a", "track_key_abc")
            assertFalse(resolved.absolutePath == existing.absolutePath)
            assertTrue(resolved.name.startsWith("song_") && resolved.name.endsWith(".m4a"))
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun movieCleanupDetectsActivelyPlayingVideoSafely() {
        val tmpDir = kotlin.io.path.createTempDirectory("cv_play_guard").toFile()
        try {
            val playing = File(tmpDir, "movie_a.mp4").apply { writeText("video") }
            val other = File(tmpDir, "movie_b.mp4").apply { writeText("video") }
            assertFalse(MovieDownloadCleanup.isActivelyPlaying(playing, null))
            assertTrue(MovieDownloadCleanup.isActivelyPlaying(playing, playing.absolutePath))
            assertTrue(MovieDownloadCleanup.isActivelyPlaying(playing, File(tmpDir, "./movie_a.mp4").path))
            assertFalse(MovieDownloadCleanup.isActivelyPlaying(other, playing.absolutePath))

            MovieDownloadCleanup.activePlayingVideoPath = playing.absolutePath
            try {
                assertTrue(MovieDownloadCleanup.isActivelyPlaying(playing))
                assertFalse(MovieDownloadCleanup.isActivelyPlaying(other))
            } finally {
                MovieDownloadCleanup.activePlayingVideoPath = null
            }
            assertFalse(MovieDownloadCleanup.isActivelyPlaying(playing))
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun roomMigration5To6MatchesMusicHiddenTrackEntityColumns() {
        val capturedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                capturedSql += args[0] as String
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        MovieDatabase.MIGRATION_5_6.migrate(dbProxy)
        assertEquals(1, capturedSql.size)
        val sql = capturedSql.first()
        assertTrue(sql.startsWith("CREATE TABLE IF NOT EXISTS music_hidden_tracks ("))
        val expectedCols = mapOf(
            "trackKey" to "TEXT NOT NULL PRIMARY KEY",
            "source" to "TEXT NOT NULL",
            "rawId" to "TEXT NOT NULL",
            "title" to "TEXT NOT NULL",
            "artist" to "TEXT NOT NULL",
            "album" to "TEXT NOT NULL",
            "artworkUrl" to "TEXT NOT NULL",
            "durationSec" to "INTEGER NOT NULL",
            "recordingKey" to "TEXT NOT NULL",
            "hiddenAt" to "INTEGER NOT NULL"
        )
        expectedCols.forEach { (col, spec) ->
            assertTrue("Missing column spec '$col $spec' in: $sql", sql.contains("$col $spec"))
        }
        val entityFields = MusicHiddenTrackEntity::class.java.declaredFields
            .map { it.name }
            .filterNot { it.startsWith("$") || it == "Companion" }
            .toSet()
        assertEquals(expectedCols.keys, entityFields)
    }
}
