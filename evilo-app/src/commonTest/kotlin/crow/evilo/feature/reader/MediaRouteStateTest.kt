package crow.evilo.feature.reader

import crow.evilo.model.MediaKind
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaDetailEntry
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaMetadataLimits
import crow.evilo.ui.EviloTransitionPayloadCache
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class MediaRouteStateTest {
    @Test
    fun readerBackgroundOverridesOnlyTheResolvedReaderMode() {
        for (appDark in listOf(false, true)) {
            assertEquals(appDark, readerDarkTheme(ReaderBackground.THEME, appDark))
            assertFalse(readerDarkTheme(ReaderBackground.LIGHT, appDark))
            assertTrue(readerDarkTheme(ReaderBackground.DARK, appDark))
        }
    }

    @Test
    fun absentDisconnectedAndNonreaderPagesDoNotClaimReaderSystemBars() {
        assertFalse(readerHasPage(null, connected = true))
        for (page in MediaBrowserPage.entries) {
            val state = MediaBrowserState(MediaKind.MANGA, page = page)
            assertFalse(readerHasPage(state, connected = false))
            assertFalse(readerHasPage(state, connected = true))
        }
    }

    @Test
    fun readerClaimEndsOnBackOrDisconnectEvenWithRetainedChapterData() {
        val chapter = MediaChapter(MediaId("test.plugin", MediaKind.MANGA, "work"), "chapter", "Chapter", "https://media.example/chapter")
        val state = MediaBrowserState(MediaKind.MANGA, page = MediaBrowserPage.READER,
            chapters = listOf(chapter), chapterIndex = 0)
        assertTrue(readerHasPage(state, connected = true))
        assertFalse(readerHasPage(state, connected = false))
        assertFalse(readerHasPage(state.copy(chapterIndex = 1), connected = true))
        assertFalse(readerHasPage(state.copy(page = MediaBrowserPage.DETAILS), connected = true))
        assertFalse(readerHasPage(state.backDestination(), connected = true))
    }

    @Test
    fun previewRetainsItsCoverOnTheFirstDismissalFrame() {
        assertFalse(mediaCoverPreviewRetained(current = false, target = false, running = false))
        assertTrue(mediaCoverPreviewRetained(current = false, target = true, running = false))
        assertTrue(mediaCoverPreviewRetained(current = true, target = false, running = false))
        assertTrue(mediaCoverPreviewRetained(current = false, target = false, running = true))
    }

    @Test
    fun headerAndPreviewKeysNeverCompeteWithPageBounds() {
        val cover = MediaCoverKey(Any(), "work", "https://images.invalid/cover")
        assertEquals(MediaCoverHeaderKey(cover), MediaCoverHeaderKey(cover))
        val fullWidthPreview = MediaCoverPreviewKey(cover, DetailHeaderMode.FULL_WIDTH)
        assertEquals(fullWidthPreview, MediaCoverPreviewKey(cover, DetailHeaderMode.FULL_WIDTH))
        assertNotEquals(fullWidthPreview, MediaCoverPreviewKey(cover, DetailHeaderMode.COMPACT))
        assertNotEquals<Any>(cover, MediaCoverHeaderKey(cover))
        assertNotEquals<Any>(MediaCoverHeaderKey(cover), fullWidthPreview)
    }

    @Test
    fun packagePreparationAndSessionArrivalKeepTheCatalogTarget() {
        val initial = MediaBrowserState(MediaKind.MANGA)
        val pending = mediaRouteState(initial, initial.kind, sessionReady = false, connecting = true, connectionError = null)
        val firstRequest = mediaRouteState(initial, initial.kind, sessionReady = true, connecting = false, connectionError = null)
        val results = mediaRouteState(initial.copy(searchPage = 1), initial.kind, sessionReady = true, connecting = false, connectionError = null)
        val payloads = EviloTransitionPayloadCache(pending, ::mediaPageKey)
        val target = payloads.target(pending)
        assertSame(target, payloads.target(firstRequest))
        assertSame(target, payloads.target(results))
        assertTrue(pending.busy)
        assertTrue(firstRequest.busy)
        assertFalse(results.busy)
    }

    @Test
    fun packageFailureStaysOnTheCatalogAndRetainsTheFailure() {
        val pending = mediaRouteState(MediaBrowserState(MediaKind.NOVEL), MediaKind.NOVEL,
            sessionReady = false, connecting = false, connectionError = "Signature verification failed.")
        assertEquals(MediaBrowserPage.CATALOG, pending.page)
        assertEquals("Signature verification failed.", pending.error)
        assertFalse(pending.busy)
    }

    @Test
    fun failedFirstRequestIsNotConvertedToAnInfiniteLoadingState() {
        val failed = MediaBrowserState(MediaKind.MANGA, error = "Request failed.")
        assertSame(failed, mediaRouteState(failed, failed.kind, sessionReady = true, connecting = false, connectionError = null))
    }

    @Test
    fun invalidatedCatalogueKeepsTheAccessNoticeWithoutPretendingToLoad() {
        val state = MediaBrowserState(MediaKind.MANGA, listNeedsReload = true,
            access = listOf(crow.evilo.plugin.api.PluginAccessState("account", crow.evilo.plugin.api.PluginAccessStatus.EXPIRED)))
        assertSame(state, mediaRouteState(state, state.kind, sessionReady = true, connecting = false, connectionError = null))
    }

    @Test
    fun catalogOperationsSelectExactlyOneLoadingLocation() {
        assertEquals(CatalogLoadingPlacement.CENTER, catalogLoadingPlacement(busy = true, hasItems = false, refreshing = false))
        assertEquals(CatalogLoadingPlacement.FOOTER, catalogLoadingPlacement(busy = true, hasItems = true, refreshing = false))
        for (hasItems in listOf(false, true)) {
            assertEquals(CatalogLoadingPlacement.PULL, catalogLoadingPlacement(busy = true, hasItems = hasItems, refreshing = true))
            for (refreshing in listOf(false, true)) {
                assertEquals(CatalogLoadingPlacement.NONE, catalogLoadingPlacement(busy = false, hasItems = hasItems, refreshing = refreshing))
                // Failure publishes before onFinish clears busy; hide the loader immediately.
                assertEquals(CatalogLoadingPlacement.NONE, catalogLoadingPlacement(busy = true, hasItems = hasItems,
                    refreshing = refreshing, error = "Request failed."))
            }
        }
    }

    @Test
    fun loadingPresentationKeepsFourHundredMillisecondsWithoutExtendingSlowLoads() {
        assertEquals(400L, mediaMinimumLoadingRemaining(0))
        assertEquals(250L, mediaMinimumLoadingRemaining(150))
        assertEquals(1L, mediaMinimumLoadingRemaining(399))
        assertEquals(0L, mediaMinimumLoadingRemaining(400))
        assertEquals(0L, mediaMinimumLoadingRemaining(900))
    }

    @Test
    fun loadingErrorAndContentUseDifferentTransitionKeys() {
        assertEquals(MediaLoadPhase.LOADING, mediaLoadPhase(true, null, false))
        assertEquals(MediaLoadPhase.ERROR, mediaLoadPhase(false, "Request failed", false))
        assertEquals(MediaLoadPhase.EMPTY, mediaLoadPhase(false, null, false))
        assertEquals(MediaLoadPhase.CONTENT, mediaLoadPhase(false, null, true))
    }

    @Test
    fun sharedCoverMatchesOnlyTheSameScopeMediaAndArtwork() {
        val scope = Any()
        val cover = MediaCoverKey(scope, "plugin:manga:123", "https://images.example/123.jpg")
        assertEquals(cover, MediaCoverKey(scope, cover.mediaId, cover.url))
        assertNotEquals(cover, cover.copy(scope = Any()))
        assertNotEquals(cover, cover.copy(mediaId = "plugin:manga:456"))
        assertNotEquals(cover, cover.copy(url = "https://images.example/123-new.jpg"))
    }

    @Test
    fun realListAndDetailsCoverKeysMatchOnlyTheirSourceOriginAndSession() {
        val scope = Any()
        val listed = MediaItem(MediaId("provider", MediaKind.MANGA, "work"), "List title",
            "https://provider.invalid/work", coverUrl = "https://images.invalid/work.jpg")
        val details = listed.copy(title = "Details title", description = "Loaded description")
        val endpoint = mediaCoverKey(listed, scope, "source:provider", MediaBrowserPage.SEARCH)
        assertEquals(endpoint, mediaCoverKey(details, scope, "source:provider", MediaBrowserPage.SEARCH))
        assertNotEquals(endpoint, mediaCoverKey(details, scope, "source:provider", MediaBrowserPage.CATALOG))
        assertNotEquals(endpoint, mediaCoverKey(details, scope, "mirror:provider", MediaBrowserPage.SEARCH))
        assertNotEquals(endpoint, mediaCoverKey(details, Any(), "source:provider", MediaBrowserPage.SEARCH))
        assertNotEquals(endpoint, mediaCoverKey(details.copy(coverUrl = "https://images.invalid/replaced.jpg"),
            scope, "source:provider", MediaBrowserPage.SEARCH))
        assertEquals(null, mediaCoverKey(details.copy(coverUrl = " "), scope, "source:provider", MediaBrowserPage.SEARCH))
    }

    @Test
    fun aFullProviderPageKeepsSelectedAndLocallyMatchedLabelsWithoutRevivingInvalidIds() {
        fun option(id: String) = crow.evilo.plugin.api.PluginFilterOption(id, crow.evilo.plugin.api.PluginLabel(id))
        val remote = List(64) { option("tag-$it") }
        val response = crow.evilo.plugin.api.PluginFilterOptions("topic", remote, setOf("old"))
        val local = listOf(option("old"), option("tag-0"), option("love"))
        val result = mergeOptionMatches(response, local, false, listOf("tag-63", "old")).map { it.id }
        assertEquals(64, result.distinct().size)
        assertTrue("love" in result && "tag-63" in result && "old" !in result)
        assertEquals(listOf("tag-0", "tag-63"), mergeOptionMatches(response, local, true, listOf("tag-63")).map { it.id })
    }

    @Test
    fun latestChapterNeedsComparableNumbersAndNeverDependsOnVisibleOrder() {
        val id = MediaId("provider", MediaKind.MANGA, "book")
        fun chapter(index: Int) = MediaChapter(id, "c$index", "Chapter $index", "https://example.invalid/$index", number = index.toDouble())
        val ordered = listOf(chapter(4), chapter(7), chapter(12))
        assertEquals("Chapter 12", chapterGroups(ordered).latestNumberedTitle())
        assertEquals("Chapter 12", chapterGroups(ordered.reversed()).latestNumberedTitle())
        assertEquals(null, chapterGroups(ordered + chapter(15).copy(number = null)).latestNumberedTitle())
        assertEquals(null, chapterGroups(ordered + chapter(15).copy(number = 12.0)).latestNumberedTitle())
        assertEquals(null, chapterGroups(ordered + chapter(15).copy(group = crow.evilo.model.MediaChapterGroup("extra", "Extra"))).latestNumberedTitle())
    }

    @Test
    fun latestTitleUsesAUniqueOriginalIndexAcrossGroupsWithoutSubstringGuesses() {
        val id = MediaId("provider", MediaKind.MANGA, "book")
        fun chapter(index: Int, title: String) = MediaChapter(id, "c$index", title, "https://example.invalid/$index",
            group = crow.evilo.model.MediaChapterGroup("g$index", "Series $index"))
        val list = listOf(chapter(1, "Chapter 11"), chapter(2, "2027年新年賀圖"), chapter(3, "Chapter 1"))
        assertEquals(1, chapterGroups(list).latestChapterIndex("2027年新年贺图"))
        assertEquals(2, chapterGroups(list).latestChapterIndex(" Chapter   1 "))
        assertEquals(null, chapterGroups(list).latestChapterIndex("Chapter"))
        assertEquals(null, chapterGroups(list + chapter(4, "CHAPTER 1")).latestChapterIndex("Chapter 1"))
        val legacy = list.first().copy(group = null, title = "Main: Episode 9", extensions = mapOf(
            "old.group_path_word" to "main", "old.group_name" to "Main", "old.name" to "Episode 9"))
        assertEquals(0, chapterGroups(listOf(legacy)).latestChapterIndex("Episode 9"))
    }

    @Test
    fun workDetailsDisplayNamedProviderMetadataInsteadOfOperationExtensions() {
        val work = MediaItem(MediaId("provider", MediaKind.MANGA, "work"), "Title", "https://provider.invalid/work",
            extensions = mapOf(
                "copymanga.status" to "{\"name\":\"Ongoing\",\"value\":0}",
                "copymanga.alias" to "Other title",
                "copymanga.datetime_updated" to "2026-11-25T12:34:56Z",
                "copymanga.popular" to "12345",
                "copymanga.region" to "{\"name\":\"Japan\"}",
                "copymanga.reclass" to "{\"name\":\"Manga\"}",
                "copymanga.free_type" to "{\"name\":\"Free\"}",
                "copymanga.last_chapter" to "{\"name\":\"Chapter 12\",\"uuid\":\"private-id\"}",
                "copymanga.origin" to "https://provider.invalid/?token=private",
                "copymanga.is_login" to "true",
                "copymanga.groups" to "{\"origin\":\"private\"}",
                "secret" to "private"))
        assertEquals(listOf(
            MediaDetailMetadata(MediaDetailField.STATUS, "Ongoing"),
            MediaDetailMetadata(MediaDetailField.ALIAS, "Other title"),
            MediaDetailMetadata(MediaDetailField.UPDATED, "2026-11-25T12:34:56Z"),
            MediaDetailMetadata(MediaDetailField.POPULARITY, "12345"),
            MediaDetailMetadata(MediaDetailField.REGION, "Japan"),
            MediaDetailMetadata(MediaDetailField.CATEGORY, "Manga"),
            MediaDetailMetadata(MediaDetailField.ACCESS, "Free"),
            MediaDetailMetadata(MediaDetailField.LATEST_CHAPTER, "Chapter 12")), mediaDetailMetadata(work))
    }

    @Test
    fun missingNamesUnknownKeysUrlsAndNumericStatusCodesAreNotInventedAsMetadata() {
        val work = MediaItem(MediaId("provider", MediaKind.MANGA, "work"), "Title", "https://provider.invalid/work",
            extensions = mapOf(
                "hotmanga.status" to "1",
                "hotmanga.region" to "{\"value\":2}",
                "hotmanga.free_type" to "true",
                "hotmanga.alias" to "https://provider.invalid/?token=private",
                "hotmanga.last_chapter" to "{\"uuid\":\"private\"}",
                "hotmanga.popular" to "-1",
                "hotmanga.datetime_updated" to "unknown",
                "unknown.status" to "Complete",
                "unknown.total_chapters" to "1000"))
        assertEquals(emptyList(), mediaDetailMetadata(work))
        assertEquals(listOf(MediaDetailMetadata(MediaDetailField.STATUS, "Complete")),
            mediaDetailMetadata(work.copy(extensions = mapOf("hotmanga.status" to "{\"name\":\"Complete\"}"))))
    }

    @Test
    fun actualAliasArraysKeepTitlePunctuationButRemoveDuplicatesAndMainTitle() {
        val work = MediaItem(MediaId("provider", MediaKind.MANGA, "work"), "Main title", "https://provider.invalid/work",
            extensions = mapOf("copymanga.alias" to "[\"Main title\",\"Other, Part One\",\" other,  part one \",\"Second\"]"))
        assertEquals(listOf(MediaDetailMetadata(MediaDetailField.ALIAS, "Other, Part One"),
            MediaDetailMetadata(MediaDetailField.ALIAS, "Second")), mediaDetailMetadata(work))
    }

    @Test
    fun aliasesFoldScriptCaseAndWhitespaceWithoutChangingProviderSpelling() {
        val work = MediaItem(MediaId("provider", MediaKind.MANGA, "aliases"), "風與雲", "https://provider.invalid/work",
            aliases = listOf(" 风与云 ", "一擊男", "一击男", "Another, Part Two", "  another,  part two  ", "新篇"))
        val expected = listOf("一擊男", "Another, Part Two", "新篇")
        assertEquals(expected, mediaDetailMetadata(work).map { it.value })
        assertEquals(expected, mediaDetailMetadata(work.copy(aliases = emptyList(), extensions = mapOf(
            "copymanga.alias" to "[\"风与云\",\"一擊男\",\"Another, Part Two\"]",
            "hotmanga.alias" to "[\"一击男\",\"another, PART TWO\",\"新篇\"]"))).map { it.value })
    }

    @Test
    fun typedWorkDetailsWinPerFieldAndKeepLegacyValuesForMissingFields() {
        val work = MediaItem(MediaId("provider", MediaKind.MANGA, "work"), "Main title", "https://provider.invalid/work",
            extensions = mapOf("copymanga.status" to "Legacy status", "hotmanga.alias" to "Legacy alias",
                "hotmanga.region" to "Japan", "hotmanga.datetime_updated" to "2026-11-25",
                "unrelated.publisher" to "Not metadata"),
            status = "Ongoing", aliases = listOf("Main title", "Alternate, Part One", " alternate,  part one "),
            updatedAt = Instant.parse("2026-11-25T12:34:56Z"), popularity = 0, category = "Manga", accessLabel = "Free",
            latestChapterTitle = "Chapter 12", customMetadata = listOf(MediaDetailEntry("Edition", "Print")))
        assertEquals(listOf(
            MediaDetailMetadata(MediaDetailField.STATUS, "Ongoing"),
            MediaDetailMetadata(MediaDetailField.ALIAS, "Alternate, Part One"),
            MediaDetailMetadata(MediaDetailField.UPDATED, "2026-11-25T12:34:56Z"),
            MediaDetailMetadata(MediaDetailField.POPULARITY, "0"),
            MediaDetailMetadata(MediaDetailField.CATEGORY, "Manga"),
            MediaDetailMetadata(MediaDetailField.ACCESS, "Free"),
            MediaDetailMetadata(MediaDetailField.LATEST_CHAPTER, "Chapter 12"),
            MediaDetailMetadata(MediaDetailField.REGION, "Japan"),
            MediaDetailMetadata(field = null, value = "Print", customLabel = "Edition"),
        ), mediaDetailMetadata(work))
    }

    @Test
    fun customMetadataDropsInvalidRowsAndDoesNotRenderBeyondTheEntryLimit() {
        val work = MediaItem(MediaId("provider", MediaKind.MANGA, "work"), "Title", "https://provider.invalid/work")
        val entries = listOf(
            MediaDetailEntry(" Imprint ", " Blue & Green "),
            MediaDetailEntry("Imprint", "Blue & Green"),
            MediaDetailEntry("Site", "https://provider.invalid/work"),
            MediaDetailEntry("Password", "example"),
            MediaDetailEntry("", "Value"),
            MediaDetailEntry("Oversized", "x".repeat(MediaMetadataLimits.CUSTOM_VALUE_LENGTH + 1)),
        )
        assertEquals(listOf(MediaDetailMetadata(field = null, value = "Blue & Green", customLabel = "Imprint")),
            mediaDetailMetadata(work.copy(customMetadata = entries)))
        val overflow = List(MediaMetadataLimits.CUSTOM_ENTRY_COUNT + 1) { MediaDetailEntry("Edition ${it + 1}", "Print") }
        assertEquals(overflow.take(MediaMetadataLimits.CUSTOM_ENTRY_COUNT).map { it.label },
            mediaDetailMetadata(work.copy(customMetadata = overflow)).map { it.customLabel })
    }

    @Test
    fun sameChapterIdInDifferentWorksNeverSharesReaderSaveState() {
        fun state(work: String): MediaBrowserState {
            val id = MediaId("provider", MediaKind.MANGA, work)
            return MediaBrowserState(MediaKind.MANGA, page = MediaBrowserPage.READER,
                selectedItem = MediaItem(id, work, "https://provider.invalid/work"),
                chapters = listOf(MediaChapter(id, "chapter-1", "Chapter", "https://provider.invalid/chapter")), chapterIndex = 0)
        }
        assertNotEquals(mediaPageKey(state("a")), mediaPageKey(state("b")))
        val current = state("a")
        assertEquals(mediaPageKey(current), mediaPageKey(current.copy(busy = true, requestedChapterIndex = 1)))
        assertNotEquals(mediaPageKey(current), mediaPageKey(current.copy(listOrigin = MediaBrowserPage.SEARCH)))
    }

    @Test
    fun separateSearchTargetDoesNotChangeOnQueryOrLoadingUpdates() {
        val state = MediaBrowserState(MediaKind.MANGA, page = MediaBrowserPage.SEARCH)
        assertEquals(mediaPageKey(state), mediaPageKey(state.copy(query = "next", searchDraft = "draft", busy = true)))
        assertNotEquals(mediaPageKey(state), mediaPageKey(state.copy(page = MediaBrowserPage.CATALOG)))
    }

    @Test
    fun readyDetailsAndReaderStatesAreNotReplacedByCatalogLoading() {
        for (page in listOf(MediaBrowserPage.DETAILS, MediaBrowserPage.READER)) {
            val state = MediaBrowserState(MediaKind.MANGA, page = page)
            assertSame(state, mediaRouteState(state, state.kind, sessionReady = true, connecting = false, connectionError = null))
        }
    }
}
