package com.example.data.download

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalAudioTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun onlyCompletedAudioForThisFileIsConsidered() {
        val video = folder.newFile("Show_S1E1.ts")
        fun saved(name: String) = folder.newFile(name).apply { writeText("local") }
        val ml = saved("Show_S1E1.ml.m4a")
        val ta = saved("Show_S1E1.audio.Tamil.aac")
        saved("Show_S1E10.hi.m4a")
        saved("Show_S1E1.en.m4a.part")
        saved("Show_S1E1.m3u8")
        saved("Show_S1E1.en.srt")
        saved("other.mp3")
        folder.newFile("Show_S1E1.te.m4a")
        assertEquals(setOf(ml, ta), audioSiblings(video).toSet())
    }

    @Test fun catalogueAndSubtitleFilesCannotAddAudio() {
        val video = folder.newFile("Movie.mp4")
        folder.newFile("subtitles.json").writeText("Hindi")
        folder.newFile("Movie.audio.json").writeText("https://example.test/hi.aac")
        assertTrue(audioSiblings(video).isEmpty())
    }
}
