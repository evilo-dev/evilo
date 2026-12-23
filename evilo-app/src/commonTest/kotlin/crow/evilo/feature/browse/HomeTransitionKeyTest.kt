package crow.evilo.feature.browse

import crow.evilo.feature.library.LibraryFailure
import crow.evilo.feature.library.LibraryIssue
import crow.evilo.feature.library.MediaLibraryLaunch
import crow.evilo.feature.library.MediaLibraryOpenTarget
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloTransitionPayloadCache
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class HomeTransitionKeyTest {
    @Test
    fun destinationAndKindChangesReplaceOnlyTheRootContent() {
        val browse = PluginHomeState(destination = HomeDestination.BROWSE)
        val history = browse.copy(destination = HomeDestination.HISTORY)
        val novels = history.copy(pendingKind = MediaKind.NOVEL)
        val pages = EviloTransitionPayloadCache(browse, ::homeTransitionKey)
        val contents = EviloTransitionPayloadCache(browse, ::homeRootKey)
        val originalRoot = pages.target(browse)
        val outgoingContent = contents.target(browse)

        assertEquals(homeTransitionKey(browse), homeTransitionKey(history))
        assertSame(originalRoot, pages.target(history))
        assertNotSame(outgoingContent, contents.target(history))
        assertEquals(HomeDestination.BROWSE, outgoingContent.value.destination)
        assertEquals(HomeDestination.HISTORY, originalRoot.value.destination)
        val updates = browse.copy(destination = HomeDestination.UPDATES)
        val favorites = browse.copy(destination = HomeDestination.FAVORITES)
        listOf(browse, history, updates, favorites).zipWithNext().forEach { (from, to) ->
            assertEquals(1, homeRootDirection(from, to))
            assertEquals(-1, homeRootDirection(to, from))
        }
        assertEquals(0, homeRootDirection(history, novels))
        assertSame(originalRoot, pages.target(novels))
        assertNotEquals(homeRootKey(history), homeRootKey(novels))
    }

    @Test
    fun settingsSearchQueryChangesDoNotReplaceItsMountedRoute() {
        val search = PluginHomeState(pages = listOf(HomePage.Settings(), HomePage.SettingsSearch))
        val edited = search.copy(settingsSearchQuery = "theme", settingsSearchSubmittedQuery = "theme")
        val payloads = EviloTransitionPayloadCache(search, ::homeTransitionKey)
        val mounted = payloads.target(search)
        assertSame(mounted, payloads.target(edited))
        assertEquals("theme", mounted.value.settingsSearchSubmittedQuery)
        assertNotEquals(homeTransitionKey(search), homeTransitionKey(search.copy(pages = listOf(HomePage.Libraries))))
    }

    @Test
    fun indexedCategoryHasItsOwnSavedKeyWithoutChangingTheOriginalKeyOnReturn() {
        val category = HomePage.Settings(SettingsSection.THEMING)
        val origin = PluginHomeState(pages = listOf(HomePage.Settings(), category))
        val indexed = origin.copy(pages = origin.pages + HomePage.SettingsSearch + category)
        assertNotEquals(homeTransitionKey(origin), homeTransitionKey(indexed))
        assertEquals(homeTransitionKey(origin), homeTransitionKey(indexed.copy(pages = origin.pages)))
    }

    @Test
    fun pluginRouteKeysIgnoreSourceRememberingFlags() {
        val first = PluginHomeState(pages = listOf(HomePage.PluginDetail("source:plugin", true)))
        val changed = first.copy(pages = listOf(HomePage.PluginDetail("source:plugin", false)))
        assertEquals(homeTransitionKey(first), homeTransitionKey(changed))
    }

    @Test
    fun everyKindAndDestinationHaveSeparateSavedContentKeys() {
        val roots = MediaKind.entries.flatMap { kind ->
            kind.homeNavigation.destinations.map { destination -> PluginHomeState(destination = destination, pendingKind = kind) }
        }
        assertEquals(1, roots.map(::homeTransitionKey).toSet().size)
        assertEquals(roots.size, roots.map(::homeRootKey).toSet().size)
        assertEquals(homeRootKey(roots.first()), homeRootKey(roots.first().copy(overlay = HomeOverlay.More)))
    }

    @Test
    fun browserKeyTracksWorkPublisherAndKindButNotRetryPresentation() {
        val page = HomePage.PluginBrowser("source:plugin")
        val ordinary = PluginHomeState(pages = listOf(page))
        val work = MediaLibraryWorkSnapshot(
            MediaLibraryWorkKey("source", MediaId("plugin", MediaKind.MANGA, "work:1"), "a".repeat(64)), "Work")
        fun savedState(work: MediaLibraryWorkSnapshot, target: MediaLibraryOpenTarget = MediaLibraryOpenTarget.Details) =
            ordinary.copy(pages = listOf(page.copy(saved = MediaLibraryLaunch(work, target))))

        val novel = ordinary.copy(pages = listOf(page.copy(targetKind = MediaKind.NOVEL)))
        val otherPublisher = work.copy(key = work.key.copy(publisherId = "b".repeat(64)))
        val otherWork = work.copy(key = work.key.copy(mediaId = MediaId("plugin", MediaKind.MANGA, "work:2")))
        val saved = savedState(work)
        val key = homeTransitionKey(saved)

        assertNotEquals(homeTransitionKey(ordinary), key)
        assertNotEquals(homeTransitionKey(ordinary), homeTransitionKey(novel))
        assertNotEquals(key, homeTransitionKey(savedState(otherPublisher)))
        assertNotEquals(key, homeTransitionKey(savedState(otherWork)))
        assertEquals(key, homeTransitionKey(saved.copy(libraryIssue = LibraryIssue(LibraryFailure.REQUEST_FAILED))))
        assertEquals(key, homeTransitionKey(savedState(work.copy(title = "New title"), MediaLibraryOpenTarget.Resume)))
    }

    @Test
    fun enteringAPageChangesTheTransitionTarget() {
        val root = PluginHomeState()
        val page = root.copy(pages = listOf(HomePage.Sources))
        assertNotEquals(homeTransitionKey(root), homeTransitionKey(page))
        val pages = EviloTransitionPayloadCache(root, ::homeTransitionKey)
        assertNotSame(pages.target(root), pages.target(page))
    }

    @Test
    fun homeDestinationIconsAssignDedicatedUpdatesBellDistinctFromRefresh() {
        val icons = HomeDestination.entries.map(::homeDestinationIcon)
        assertEquals(HomeDestination.entries.size, icons.distinct().size)
        assertEquals(crow.evilo.ui.EviloIcons.Updates, homeDestinationIcon(HomeDestination.UPDATES))
        assertNotEquals(crow.evilo.ui.EviloIcons.Refresh, homeDestinationIcon(HomeDestination.UPDATES))
    }
}
