package com.example.util

import com.example.data.model.CategorySection
import java.util.Locale

data class HomeSectionEntry(
    val stableId: String,
    val rawTitle: String,
    val displayTitle: String,
    val isLatest: Boolean,
    val section: CategorySection
)

data class HomeLayoutConfig(
    val orderedIds: List<String> = emptyList(),
    val hiddenIds: Set<String> = emptySet()
)

/**
 * Display-only renaming, emoji cleanup, filtering, deduplication, and ordering
 * for Home sections. Original provider IDs, deepLinks, pagination and ranking IDs
 * remain untouched inside [CategorySection].
 */
object HomeSectionOrganizer {

    private val decorativeEmojiRegex = Regex(
        "[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{FE0E}\\x{FE0F}\\x{200D}\\x{2B50}\\x{2B55}]+"
    )

    private val removedKeywords = listOf(
        "free now",
        "nursery",
        "rhyme",
        "preschool",
        "pre-school",
        "toddler",
        "baby song",
        "kids song",
        "number learning",
        "learn number",
        "learn numbers",
        "counting song",
        "alphabet song",
        "abc song",
        "phonics",
        "cocomelon",
        "little baby bum",
        "lullaby",
        "lullabies",
        "123 learning",
        "hindi, english and numbers",
        "hindi english and numbers"
    )

    private val invalidSectionTitles = listOf(
        "banner",
        "join us",
        "watch on tv",
        "get free premium",
        "diwali",
        "offer",
        "star",
        "actor",
        "short"
    )

    private val invalidSectionTypes = listOf(
        "BANNER",
        "SINGLE_IMAGE",
        "FILTER",
        "ACTOR",
        "STAR"
    )

    /** Pure display-name cleanup. Preserves original provider identifiers separately. */
    fun stripDecorativeEmojis(input: String): String =
        input.replace(decorativeEmojiRegex, "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()

    fun displayTitle(rawTitle: String): String {
        val clean = stripDecorativeEmojis(rawTitle)
        val lower = clean.lowercase(Locale.ROOT)
        return when {
            lower == "coming soon" || lower == "comingsoon" -> "Latest"
            lower == "family movies in hindi" -> "Family Movies"
            lower == "original western tv" -> "Western Series"
            lower == "original k-dramas" || lower == "original k dramas" -> "Korean Dramas"
            lower == "original c-dramas" || lower == "original c dramas" -> "Chinese Dramas"
            else -> clean
        }
    }

    /** Stable ID independent of display renaming so Customize Home survives label tweaks. */
    fun stableSectionId(rawTitle: String, deepLink: String = "", rankingListId: String = ""): String {
        val seed = when {
            rankingListId.isNotBlank() -> "rank_$rankingListId"
            else -> stripDecorativeEmojis(rawTitle)
        }
        val slug = seed.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
        return slug.ifEmpty {
            "section_${deepLink.hashCode().toUInt()}"
        }
    }

    fun isLatestSection(rawTitle: String): Boolean {
        val lower = stripDecorativeEmojis(rawTitle).lowercase(Locale.ROOT)
        return lower == "coming soon" || lower == "latest"
    }

    fun isRemovedFromHome(rawTitle: String): Boolean {
        val lower = stripDecorativeEmojis(rawTitle).lowercase(Locale.ROOT)
        if (lower == "kids" || lower == "kids songs" || lower == "kids learning") return true
        return removedKeywords.any { lower.contains(it) }
    }

    fun isValidContentSection(section: CategorySection): Boolean {
        if (section.items.isEmpty()) return false
        val title = section.title.trim()
        val lowerTitle = title.lowercase(Locale.ROOT)
        if (lowerTitle == "categories") return false
        if (isRemovedFromHome(title)) return false
        if (invalidSectionTitles.any { lowerTitle.contains(it) }) return false
        val upperType = section.type.uppercase(Locale.ROOT)
        if (invalidSectionTypes.any { upperType.contains(it) }) return false
        return true
    }

    /**
     * Default display priority for CineVault Home:
     * 1. Trending Now
     * 2. South Indian
     * 3. Latest (from Coming Soon)
     * 4. Hollywood
     * 5. Cinema
     * 6. Western Series (from Original Western TV)
     * 7. Family Movies (from Family Movies in Hindi)
     * 8. Animated Movies
     * 9. Cartoon Series
     * 10. Everything else
     */
    fun defaultPriority(displayTitle: String): Int {
        val lower = displayTitle.lowercase(Locale.ROOT)
        return when {
            lower == "trending now" || lower == "trending" || lower == "trending anime" -> 10
            lower.contains("south indian") -> 20
            lower == "latest" || lower == "coming soon" || lower == "latest episodes" -> 30
            lower.contains("hollywood") -> 40
            lower == "cinema" || lower.contains("popular movies") -> 50
            lower == "western series" || lower.contains("western tv") -> 60
            lower == "family movies" || lower.contains("family movie") -> 70
            lower == "animated movies" || lower.contains("animation movie") -> 80
            lower == "cartoon series" || lower.contains("cartoon") -> 90
            else -> 200
        }
    }

    /**
     * Filters, renames, deduplicates, and orders Home sections.
     * Returns ALL eligible sections (for Customize Home) when [includeHidden] is true,
     * or only visible sections (for rendering Home) when [includeHidden] is false.
     */
    fun organize(
        rawSections: List<CategorySection>,
        layout: HomeLayoutConfig? = null,
        includeHidden: Boolean = false
    ): List<HomeSectionEntry> {
        val seenIds = mutableSetOf<String>()
        val seenDisplayTitles = mutableSetOf<String>()
        val entries = mutableListOf<HomeSectionEntry>()

        for (sec in rawSections) {
            if (!isValidContentSection(sec)) continue
            val renamed = displayTitle(sec.title)
            if (renamed.isBlank()) continue
            val normDisplay = renamed.lowercase(Locale.ROOT)
            val id = stableSectionId(sec.title, sec.deepLink, sec.rankingListId)
            // Prevent duplicates (e.g. duplicate South Indian rows).
            if (!seenIds.add(id) || !seenDisplayTitles.add(normDisplay)) continue
            entries.add(
                HomeSectionEntry(
                    stableId = id,
                    rawTitle = sec.title,
                    displayTitle = renamed,
                    isLatest = isLatestSection(sec.title),
                    section = sec.copy(title = renamed)
                )
            )
        }

        val defaultSorted = entries.withIndex().sortedWith(
            compareBy<IndexedValue<HomeSectionEntry>> { defaultPriority(it.value.displayTitle) }
                .thenBy { it.index }
        ).map { it.value }

        val finalList = if (layout != null && layout.orderedIds.isNotEmpty()) {
            val rankMap = layout.orderedIds.withIndex().associate { it.value to it.index }
            val known = defaultSorted.filter { it.stableId in rankMap }
                .sortedBy { rankMap[it.stableId] ?: Int.MAX_VALUE }
            val newlyDiscovered = defaultSorted.filter { it.stableId !in rankMap }
            known + newlyDiscovered
        } else {
            defaultSorted
        }

        if (includeHidden) return finalList
        val hidden = layout?.hiddenIds ?: emptySet()
        return finalList.filter { it.stableId !in hidden }
    }
}
