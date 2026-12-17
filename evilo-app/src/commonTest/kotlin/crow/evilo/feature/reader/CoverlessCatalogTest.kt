package crow.evilo.feature.reader

import crow.evilo.model.MediaDetailEntry
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoverlessCatalogTest {
    private fun sampleItem(
        id: String = "work-1",
        coverUrl: String? = null,
        authors: List<String> = emptyList(),
        tags: List<String> = emptyList(),
        status: String? = null,
        category: String? = null,
        region: String? = null,
        latestChapterTitle: String? = null,
        customMetadata: List<MediaDetailEntry> = emptyList(),
        extensions: Map<String, String> = emptyMap(),
    ) = MediaItem(
        id = MediaId("crow.evilo.source.ao3", MediaKind.NOVEL, id),
        title = "Sample Work $id",
        url = "https://archive.invalid/works/$id",
        coverUrl = coverUrl,
        authors = authors,
        tags = tags,
        status = status,
        category = category,
        region = region,
        latestChapterTitle = latestChapterTitle,
        customMetadata = customMetadata,
        extensions = extensions,
    )

    @Test
    fun explicitExtensionTrueForcesCoverlessEvenWhenEmptyOrCoversPresent() {
        assertTrue(isCoverlessCatalog(mapOf("evilo.catalog.coverless" to "true"), emptyList()))
        assertTrue(
            isCoverlessCatalog(
                mapOf("evilo.catalog.coverless" to " TRUE "),
                listOf(sampleItem(coverUrl = "https://images.invalid/cover.jpg")),
            ),
        )
    }

    @Test
    fun explicitExtensionFalseDisablesCoverlessEvenWhenItemsLackCovers() {
        assertFalse(
            isCoverlessCatalog(
                mapOf("evilo.catalog.coverless" to "false"),
                listOf(sampleItem(coverUrl = null), sampleItem(id = "work-2", coverUrl = "  ")),
            ),
        )
        assertFalse(
            isCoverlessCatalog(
                mapOf("evilo.catalog.coverless" to "FALSE"),
                listOf(sampleItem(coverUrl = null)),
            ),
        )
    }

    @Test
    fun fallbackDetectsCoverlessOnlyWhenLoadedItemsAllHaveBlankCovers() {
        assertFalse(isCoverlessCatalog(emptyMap(), emptyList()))
        assertTrue(
            isCoverlessCatalog(
                emptyMap(),
                listOf(sampleItem(coverUrl = null), sampleItem(id = "work-2", coverUrl = "   ")),
            ),
        )
        assertFalse(
            isCoverlessCatalog(
                emptyMap(),
                listOf(
                    sampleItem(coverUrl = null),
                    sampleItem(id = "work-2", coverUrl = "https://images.invalid/cover.jpg"),
                ),
            ),
        )
    }

    @Test
    fun coverlessCatalogPillsExtractAuthorsMetadataExtensionsAndCappedTags() {
        val item = sampleItem(
            authors = listOf(" Alice ", "Bob", "Alice", "", "Carol", "Dave"),
            status = "Completed",
            category = "F/F",
            region = "Global",
            latestChapterTitle = "Chapter 10",
            customMetadata = listOf(
                MediaDetailEntry("Fandom", "Original Work"),
                MediaDetailEntry("", "Standalone"),
                MediaDetailEntry("Ignored", "   "),
            ),
            extensions = mapOf(
                "ao3.rating" to "Teen And Up Audiences",
                "ao3.language" to "English",
                "ao3.words" to "42,100",
                "ao3.chapters" to "10/10",
                "ao3.kudos" to "1,234",
                "ao3.updated" to "2026-12-01",
            ),
            tags = listOf(
                "Slow Burn",
                "slow burn",
                " ",
                "Fluff",
                "Angst",
                "Found Family",
                "Time Loop",
                "Hurt/Comfort",
                "Alternate Universe",
                "Humor",
                "Extra Ninth Tag",
            ),
        )

        val pills = coverlessCatalogPills(item)
        assertEquals(
            listOf(
                CoverlessCatalogPill("Alice, Bob, Carol", CoverlessTagTone.AUTHOR),
                CoverlessCatalogPill("Completed", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("F/F", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("Global", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("Chapter 10", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("Fandom: Original Work", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("Standalone", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("Teen And Up Audiences", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("English", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("42,100 words", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("10/10 ch", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("1,234 kudos", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("2026-12-01", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("Slow Burn", CoverlessTagTone.TAG),
                CoverlessCatalogPill("Fluff", CoverlessTagTone.TAG),
                CoverlessCatalogPill("Angst", CoverlessTagTone.TAG),
                CoverlessCatalogPill("Found Family", CoverlessTagTone.TAG),
                CoverlessCatalogPill("Time Loop", CoverlessTagTone.TAG),
                CoverlessCatalogPill("Hurt/Comfort", CoverlessTagTone.TAG),
                CoverlessCatalogPill("Alternate Universe", CoverlessTagTone.TAG),
                CoverlessCatalogPill("Humor", CoverlessTagTone.TAG),
            ),
            pills,
        )
    }

    @Test
    fun coverlessCatalogPillsAvoidDuplicateSuffixesAndDuplicateMetadata() {
        val item = sampleItem(
            status = "English",
            extensions = mapOf(
                "ao3.language" to "english",
                "ao3.words" to "1,500 words",
                "ao3.chapters" to "3 ch",
                "ao3.kudos" to "99 kudos",
            ),
        )

        assertEquals(
            listOf(
                CoverlessCatalogPill("English", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("1,500 words", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("3 ch", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("99 kudos", CoverlessTagTone.METADATA),
            ),
            coverlessCatalogPills(item),
        )
    }

    @Test
    fun coverlessDetailsAlwaysUseOrdinaryAppBar() {
        val coverlessDetails = MediaBrowserState(
            MediaKind.NOVEL,
            page = MediaBrowserPage.DETAILS,
            selectedItem = sampleItem(coverUrl = null),
        )
        val blankCoverDetails = coverlessDetails.copy(selectedItem = sampleItem(coverUrl = "  "))
        val coveredDetails = coverlessDetails.copy(selectedItem = sampleItem(coverUrl = "https://images.invalid/cover.jpg"))

        assertTrue(mediaUsesOrdinaryBar(coverlessDetails, connected = true, DetailHeaderMode.FULL_WIDTH, previewRetained = false))
        assertTrue(mediaUsesOrdinaryBar(blankCoverDetails, connected = true, DetailHeaderMode.FULL_WIDTH, previewRetained = false))
        assertFalse(mediaUsesOrdinaryBar(coveredDetails, connected = true, DetailHeaderMode.FULL_WIDTH, previewRetained = false))
        assertTrue(mediaUsesOrdinaryBar(coveredDetails, connected = true, DetailHeaderMode.COMPACT, previewRetained = false))
    }

    @Test
    fun listRowCatalogPillsShowAuthorsAndConciseTagsWithoutDuplicates() {
        val item = sampleItem(
            coverUrl = "https://images.invalid/cover.jpg",
            authors = listOf("Author A", "Author B", "Author C"),
            status = "Ongoing",
            category = "Fantasy",
            latestChapterTitle = "Ch. 12",
            tags = listOf("fantasy", "Action", "Adventure", "Drama", "Extra"),
        )
        assertEquals(
            listOf(
                CoverlessCatalogPill("Author A", CoverlessTagTone.AUTHOR),
                CoverlessCatalogPill("Author B", CoverlessTagTone.AUTHOR),
                CoverlessCatalogPill("Ongoing", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("Fantasy", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("Ch. 12", CoverlessTagTone.METADATA),
                CoverlessCatalogPill("Action", CoverlessTagTone.TAG),
                CoverlessCatalogPill("Adventure", CoverlessTagTone.TAG),
                CoverlessCatalogPill("Drama", CoverlessTagTone.TAG),
            ),
            listRowCatalogPills(item),
        )
    }
}
