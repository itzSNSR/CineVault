package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareUtilsTest {

    @Test fun providerComesFromSelectedContentFirst() {
        assertEquals("AniFam", CineVaultShare.providerLabel(
            CineVaultShare.providerForSubject("anifam_42", "moviebox")
        ))
        assertEquals("CASTLE", CineVaultShare.providerLabel(
            CineVaultShare.providerForSubject("castle_7", "moviebox")
        ))
        assertEquals("MovieBox", CineVaultShare.providerLabel(
            CineVaultShare.providerForSubject("mb_99", "anifam")
        ))
        assertEquals("AniFam", CineVaultShare.providerLabel(
            CineVaultShare.providerForSubject("1234", "anifam")
        ))
    }

    @Test fun watchUrlEncodesProviderTypeAndContentId() {
        assertEquals(
            "https://itzsnsr.github.io/CineVaultDownload/#watch?provider=moviebox&type=movie&id=6026412232",
            CineVaultShare.watchUrl("moviebox", "moviebox_6026412232", type = "movie")
        )
        assertEquals(
            "https://itzsnsr.github.io/CineVaultDownload/#watch?provider=anifam&type=series&id=42&ep=12",
            CineVaultShare.watchUrl("anifam", "anifam_42", type = "series", episodeId = "12")
        )
        assertEquals(
            "https://itzsnsr.github.io/CineVaultDownload/#watch?provider=castle&type=movie&id=abc%20%26%20123",
            CineVaultShare.watchUrl("castle", "castle_abc & 123", type = "movie")
        )
        // Same numeric ID across different providers produces distinct URLs.
        assertFalse(
            CineVaultShare.watchUrl("moviebox", "42") == CineVaultShare.watchUrl("anifam", "42")
        )
    }

    @Test fun unsafeOrMissingIdsFallBackToWebsite() {
        assertEquals(CineVaultShare.WEBSITE, CineVaultShare.watchUrl("moviebox", ""))
        assertEquals(CineVaultShare.WEBSITE, CineVaultShare.watchUrl("moviebox", "https://cdn.example/video.mp4"))
        assertEquals(CineVaultShare.WEBSITE, CineVaultShare.musicUrl("local", "song", "123"))
        assertEquals(CineVaultShare.WEBSITE, CineVaultShare.musicUrl("jiosaavn", "content://media/1", "song"))
        assertEquals(CineVaultShare.WEBSITE, CineVaultShare.radioUrl(""))
    }

    @Test fun musicAndRadioUrlsEncodeProperly() {
        assertEquals(
            "https://itzsnsr.github.io/CineVaultDownload/#music?provider=jiosaavn&type=song&id=abc%20def",
            CineVaultShare.musicUrl("jiosaavn", "abc def", "song")
        )
        assertEquals(
            "https://itzsnsr.github.io/CineVaultDownload/#radio?provider=radiobrowser&type=station&id=960e57c5-0601-11e8-ae97-52543be04c81",
            CineVaultShare.radioUrl("960e57c5-0601-11e8-ae97-52543be04c81")
        )
        val unicodeMsg = CineVaultShare.musicShareMessage("മഴ & നിലാവ്", "Sithara", "jiosaavn", "s123")
        assertTrue(unicodeMsg.contains("മഴ & നിലാവ്"))
        assertTrue(unicodeMsg.contains("#music?provider=jiosaavn&type=song&id=s123"))
    }

    @Test fun titleMessageContainsTitleYearProviderAndWatchUrl() {
        val message = CineVaultShare.titleShareMessage("Tantara", "2024", "moviebox", "moviebox_987", type = "series")
        assertTrue(message.contains("Watch Tantara (2024) on CineVault."))
        assertTrue(message.contains("Source: MovieBox"))
        assertTrue(message.contains("#watch?provider=moviebox&type=series&id=987"))
        assertFalse(message.contains("http://127.0.0.1"))

        val noYear = CineVaultShare.titleShareMessage("Tantara", "Not available", "anifam", "anifam_42", type = "movie")
        assertTrue(noYear.contains("Watch Tantara on CineVault."))
        assertTrue(noYear.contains("Source: AniFam"))
        assertTrue(noYear.contains("#watch?provider=anifam&type=movie&id=42"))
    }

    @Test fun appMessageMatchesSixPointZeroSpec() {
        assertEquals(
            "Discover movies, series, anime, Live TV, music and radio on CineVault.\nhttps://itzsnsr.github.io/CineVaultDownload/",
            CineVaultShare.appShareMessage()
        )
    }
}
