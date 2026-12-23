package com.example.util

import com.example.data.model.CategorySection
import com.example.data.model.MovieSubject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSectionOrganizerTest {

    private fun dummy(id: String) = MovieSubject(id = id, name = "Title $id", poster = "https://example.com/$id.jpg")

    @Test fun displayNamesAndEmojiCleanupMatchSpec() {
        assertEquals("Latest", HomeSectionOrganizer.displayTitle("Coming Soon"))
        assertEquals("Family Movies", HomeSectionOrganizer.displayTitle("Family Movies in Hindi"))
        assertEquals("Western Series", HomeSectionOrganizer.displayTitle("Original Western TV"))
        assertEquals("Korean Dramas", HomeSectionOrganizer.displayTitle("Original K-Dramas"))
        assertEquals("Chinese Dramas", HomeSectionOrganizer.displayTitle("Original C-Dramas"))
        assertEquals("Trending Now", HomeSectionOrganizer.displayTitle("\uD83D\uDD25 Trending Now"))
        assertEquals("Cinema", HomeSectionOrganizer.displayTitle("\uD83C\uDFAC Cinema"))
    }

    @Test fun removesFreeNowAndPreschoolSectionsAndOrdersDefaultShelves() {
        val sections = listOf(
            CategorySection(title = "Original C-Dramas", items = listOf(dummy("1"))),
            CategorySection(title = "Original K-Dramas", items = listOf(dummy("1k"))),
            CategorySection(title = "Free Now", items = listOf(dummy("2"))),
            CategorySection(title = "Kids", items = listOf(dummy("2k"))),
            CategorySection(title = "Hindi, English and Numbers", items = listOf(dummy("2n"))),
            CategorySection(title = "Nursery Rhymes & Baby Songs", items = listOf(dummy("3"))),
            CategorySection(title = "Toddler Number Learning", items = listOf(dummy("4"))),
            CategorySection(title = "Family Movies in Hindi", items = listOf(dummy("5"))),
            CategorySection(title = "Coming Soon", items = listOf(dummy("6"))),
            CategorySection(title = "\uD83C\uDFAC Cinema", items = listOf(dummy("7"))),
            CategorySection(title = "South Indian", items = listOf(dummy("8"))),
            CategorySection(title = "South Indian", items = listOf(dummy("9"))),
            CategorySection(title = "\uD83D\uDD25 Trending Now", items = listOf(dummy("10"))),
            CategorySection(title = "Hollywood", items = listOf(dummy("11"))),
            CategorySection(title = "Original Western TV", items = listOf(dummy("12")))
        )
        val organized = HomeSectionOrganizer.organize(sections)
        val titles = organized.map { it.displayTitle }
        assertEquals(
            listOf(
                "Trending Now",
                "South Indian",
                "Latest",
                "Hollywood",
                "Cinema",
                "Western Series",
                "Family Movies",
                "Chinese Dramas",
                "Korean Dramas"
            ),
            titles
        )
        assertTrue(organized.first { it.displayTitle == "Latest" }.isLatest)
        assertFalse(organized.first { it.displayTitle == "Trending Now" }.isLatest)
    }

    @Test fun userLayoutReordersHidesAndAppendsNewSections() {
        val sections = listOf(
            CategorySection(title = "Trending Now", items = listOf(dummy("1"))),
            CategorySection(title = "Hollywood", items = listOf(dummy("2"))),
            CategorySection(title = "New Genre", items = listOf(dummy("3")))
        )
        val config = HomeLayoutConfig(
            orderedIds = listOf("hollywood", "trending_now"),
            hiddenIds = setOf("trending_now")
        )
        val visible = HomeSectionOrganizer.organize(sections, layout = config, includeHidden = false)
        assertEquals(listOf("Hollywood", "New Genre"), visible.map { it.displayTitle })
    }

    @Test fun availabilityInterpretationMatchesSpec() {
        assertEquals(LatestAvailability.RELEASED, LatestAvailabilityChecker.interpret(true, isFutureReleaseYear = false))
        assertEquals(LatestAvailability.COMING_SOON, LatestAvailabilityChecker.interpret(false, isFutureReleaseYear = true))
        assertEquals(LatestAvailability.UNKNOWN, LatestAvailabilityChecker.interpret(null, isFutureReleaseYear = false))
    }
}
