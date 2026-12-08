package com.example.data.model

import org.junit.Assert.*
import org.junit.Test

class LiveChannelMergeTest {
    @Test fun duplicateNamesKeepEachSourcesOwnConfigurationAndStablePrimaryId() {
        val primary = UnifiedChannel(id = "catalogue-id", name = "Example HD", isJioTv = true)
        val other = UnifiedChannel(id = "playlist-id", name = "Example-HD", streamUrl = "https://example.org/live.m3u8",
            headers = mapOf("Accept-Language" to "en"), logo = "logo")
        val independent = UnifiedChannel(id = "other", name = "Another station")
        val result = mergeIndianChannels(listOf(listOf(primary, independent), listOf(other, other)))
        assertEquals(listOf(primary.id, independent.id), result.map { it.id })
        assertEquals(listOf(other), result.first().alternateSources)
        assertTrue(result.first().headers.isEmpty())
        assertEquals("", result.first().streamUrl)
        assertEquals("logo", result.first().logo)
    }
}
