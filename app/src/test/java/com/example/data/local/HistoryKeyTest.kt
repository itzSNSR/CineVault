package com.example.data.local

import org.junit.Assert.*
import org.junit.Test

class HistoryKeyTest {
    @Test fun keysRespectProviderAndEpisode() {
        assertEquals("moviebox_42", historyKey(false, "42", 0, 0))
        assertEquals("anifam_42_S2_E3", historyKey(true, "anifam_42", 2, 3))
        assertNotEquals(historyKey(true, "42", 2, 3), historyKey(false, "42", 2, 3))
    }

    @Test fun castleHistoryIsIsolatedFromOtherProviders() {
        assertEquals("castle_c1", historyKey("castle", "castle_c1", 0, 0))
        assertEquals("castle_c6_S1_E2", historyKey("castle", "castle_c6", 1, 2))
        assertNotEquals(historyKey("castle", "c1", 0, 0), historyKey("moviebox", "c1", 0, 0))
        val castleRow = HistoryEntity("castle_c6_S1_E2", "castle_c6", "Show", "", true, 1, 2, 50, 100)
        assertEquals("castle", castleRow.historyProvider)
        assertTrue(castleRow.castleHistory)
        assertFalse(castleRow.aniFamHistory)
        assertEquals("castle_c6", castleRow.titleKey)
        val movieRow = HistoryEntity("moviebox_c6_S1_E2", "c6", "Show", "", true, 1, 2, 50, 100)
        assertNotEquals(castleRow.titleKey, movieRow.titleKey)
    }

    @Test fun resumeAtEighteenFortyAndRestartCompletedTitle() {
        val item = HistoryEntity("moviebox_42", "42", "Movie", "", false, 0, 0, 1_120_000L, 6_000_000L)
        assertEquals(1_120_000L, item.resumePosition)
        assertEquals(0L, item.copy(seeTime = item.totalTime - 3_000).resumePosition)
    }
}
