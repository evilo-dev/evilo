@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.browse

import androidx.datastore.core.DataStore
import crow.evilo.app.AppPluginController
import crow.evilo.app.PluginSessionConnector
import crow.evilo.app.TestPluginSession
import crow.evilo.feature.library.MediaLibraryLaunch
import crow.evilo.feature.library.MediaLibraryOpenTarget
import crow.evilo.feature.library.MediaLibraryReopenReference
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.plugin.catalog.BUNDLED_SOURCE_ID
import crow.evilo.plugin.catalog.CatalogPlugin
import crow.evilo.plugin.catalog.PluginCatalog
import crow.evilo.plugin.catalog.PluginCatalogRepositoryTest.RepositoryFixture
import crow.evilo.plugin.catalog.PluginRelease
import crow.evilo.plugin.catalog.PluginSigningIdentity
import crow.evilo.plugin.catalog.catalogPlugin
import crow.evilo.plugin.catalog.descriptor
import crow.evilo.plugin.catalog.pluginCatalog
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PluginHomeStoreTest {
    @Test
    fun anEmptyRepositoryCanOpenTheAddSourcePage() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize(seedBundledCatalog = false)
            assertTrue(fixture.store.state.value.catalog.subscriptions.isEmpty())
            assertTrue(fixture.store.state.value.entries.isEmpty())
            assertEquals(BrowseEmptyReason.NO_INSTALLATIONS, fixture.store.state.value.browse.emptyReason)
            fixture.store.dispatch(PluginHomeIntent.ShowAddSource)
            assertEquals(HomePage.AddSource, fixture.store.state.value.page)
            assertTrue(fixture.sessions.isEmpty())
        } finally { fixture.close() }
    }

    @Test
    fun legacyBundledSourceRemovalRequiresConfirmationAndClosesItsSession() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize()
            fixture.installAll()
            val installed = fixture.repository.state.value.installed.single()
            fixture.store.dispatch(PluginHomeIntent.OpenPlugin(installed.key))
            fixture.awaitIdle()
            fixture.store.dispatch(PluginHomeIntent.RequestSourceRemoval(BUNDLED_SOURCE_ID))
            assertEquals(HomeOverlay.RemoveSource(BUNDLED_SOURCE_ID), fixture.store.state.value.overlay)
            assertEquals(1, fixture.repository.state.value.subscriptions.size)
            assertEquals(0, fixture.sessions.single().closeCalls)
            fixture.store.dispatch(PluginHomeIntent.ConfirmSourceRemoval(BUNDLED_SOURCE_ID))
            fixture.awaitIdle()
            assertTrue(fixture.store.state.value.catalog.subscriptions.isEmpty())
            assertTrue(fixture.store.state.value.catalog.installed.isEmpty())
            assertTrue(fixture.store.state.value.entries.isEmpty())
            assertNull(fixture.store.state.value.overlay)
            assertNull(fixture.store.state.value.page)
            assertNull(fixture.store.state.value.connection.active)
            assertNull(fixture.store.state.value.error)
            assertEquals(1, fixture.sessions.single().closeCalls)
        } finally { fixture.close() }
    }

    @Test
    fun navigationAndConnectionErrorsReuseCatalogueEntriesAndBrowseProjections() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize()
            fixture.installAll()
            val initial = fixture.store.state.value
            fixture.store.dispatch(PluginHomeIntent.ShowContentKinds)
            assertEquals(HomeOverlay.ContentKinds, fixture.store.state.value.overlay)
            fixture.store.dispatch(PluginHomeIntent.ShowAbout)
            val navigated = fixture.store.state.value
            assertSame(initial.entries, navigated.entries)
            assertSame(initial.browse, navigated.browse)
            assertSame(initial.kindCounts, navigated.kindCounts)
            assertSame(initial.browseByKind, navigated.browseByKind)
            assertSame(initial.browse, initial.browseByKind[initial.catalog.selectedKind])
            fixture.repository.dismissError()
            fixture.awaitIdle()
            assertSame(initial.entries, fixture.store.state.value.entries)
            assertSame(initial.browseByKind, fixture.store.state.value.browseByKind)

            fixture.connections.invalidate("Connection failed.")
            fixture.awaitIdle()
            val failed = fixture.store.state.value
            assertSame(initial.entries, failed.entries)
            assertSame(initial.browse, failed.browse)
            assertSame(initial.kindCounts, failed.kindCounts)
            assertSame(initial.browseByKind, failed.browseByKind)
            assertEquals("Connection failed.", failed.connection.error)

            fixture.store.dispatch(PluginHomeIntent.Search("no matching plugin"))
            assertEquals(0, fixture.store.state.value.browse.count)
            assertSame(initial.kindCounts, fixture.store.state.value.kindCounts)
        } finally { fixture.close() }
    }

    @Test
    fun fontsConfigurationReturnsToAppearance() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize(seedBundledCatalog = false)
            fixture.store.dispatch(PluginHomeIntent.ShowSettings(SettingsSection.APPEARANCE))
            fixture.store.dispatch(PluginHomeIntent.ShowSettings(SettingsSection.FONTS))
            assertEquals(HomePage.Settings(SettingsSection.FONTS), fixture.store.state.value.page)
            fixture.store.dispatch(PluginHomeIntent.Back)
            assertEquals(HomePage.Settings(SettingsSection.APPEARANCE), fixture.store.state.value.page)
        } finally { fixture.close() }
    }

    @Test
    fun settingsSearchRetainsItsOriginEvenWhenOpeningTheSameCategory() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize(seedBundledCatalog = false)
            fixture.store.dispatch(PluginHomeIntent.ShowSettings())
            fixture.store.dispatch(PluginHomeIntent.ShowSettings(SettingsSection.THEMING))
            val origin = fixture.store.state.value.pages
            fixture.store.dispatch(PluginHomeIntent.ShowSettingsSearch)
            fixture.store.dispatch(PluginHomeIntent.SearchSettings(" dark "))
            assertEquals("", fixture.store.state.value.settingsSearchSubmittedQuery)
            fixture.store.dispatch(PluginHomeIntent.SubmitSettingsSearch(" dark "))
            assertEquals("dark", fixture.store.state.value.settingsSearchQuery)
            fixture.store.dispatch(PluginHomeIntent.NavigateSettingsSearch(SettingsSection.THEMING, "appearance.mode", "dark"))
            assertEquals(origin + HomePage.SettingsSearch + HomePage.Settings(SettingsSection.THEMING), fixture.store.state.value.pages)
            assertEquals("appearance.mode", fixture.store.state.value.settingsSearchTarget?.itemId)
            fixture.store.dispatch(PluginHomeIntent.Back)
            assertEquals(HomePage.SettingsSearch, fixture.store.state.value.page)
            assertNull(fixture.store.state.value.settingsSearchTarget)
            assertEquals("dark", fixture.store.state.value.settingsSearchSubmittedQuery)
            fixture.store.dispatch(PluginHomeIntent.SubmitSettingsSearch("dark"))
            assertEquals(origin + HomePage.SettingsSearch, fixture.store.state.value.pages)
            fixture.store.dispatch(PluginHomeIntent.Back)
            assertEquals(origin, fixture.store.state.value.pages)
            fixture.store.dispatch(PluginHomeIntent.SearchSettings("inactive edit"))
            assertEquals("dark", fixture.store.state.value.settingsSearchQuery)
            assertTrue(fixture.sessions.isEmpty())
        } finally { fixture.close() }
    }

    @Test
    fun librariesReturnToAboutOrTheirIndexedSearchOrigin() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize(seedBundledCatalog = false)
            fixture.store.dispatch(PluginHomeIntent.ShowAbout)
            fixture.store.dispatch(PluginHomeIntent.ShowLibraries)
            assertEquals(listOf(HomePage.About, HomePage.Libraries), fixture.store.state.value.pages)
            fixture.store.dispatch(PluginHomeIntent.Back)
            assertEquals(HomePage.About, fixture.store.state.value.page)
            fixture.store.dispatch(PluginHomeIntent.ShowSettingsSearch)
            fixture.store.dispatch(PluginHomeIntent.NavigateSettingsSearch(SettingsSection.ABOUT, "about.licenses", "license", HomePage.Libraries))
            assertEquals(HomePage.Libraries, fixture.store.state.value.page)
            assertEquals(HomePage.Libraries, fixture.store.state.value.settingsSearchTarget?.destination)
            fixture.store.dispatch(PluginHomeIntent.Back)
            assertEquals(HomePage.SettingsSearch, fixture.store.state.value.page)
        } finally { fixture.close() }
    }

    @Test
    fun themingReturnsToTheAppearanceLanding() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize(seedBundledCatalog = false)
            fixture.store.dispatch(PluginHomeIntent.ShowSettings(SettingsSection.APPEARANCE))
            fixture.store.dispatch(PluginHomeIntent.ShowSettings(SettingsSection.THEMING))
            fixture.store.dispatch(PluginHomeIntent.Back)
            assertEquals(HomePage.Settings(SettingsSection.APPEARANCE), fixture.store.state.value.page)
        } finally { fixture.close() }
    }

    @Test
    fun aFreshHomeDefaultsToMangaAndAReopenedHomeRestoresTheCommittedKind() = runTest {
        val data = MemoryDataStore(EviloPreferences())
        val first = HomeFixture(this, preferences = EviloPreferencesRepository(data))
        try {
            first.initialize(seedBundledCatalog = false)
            assertEquals(crow.evilo.model.MediaKind.MANGA, first.store.state.value.displayedKind)
            first.store.dispatch(PluginHomeIntent.ShowContentKinds)
            first.store.dispatch(PluginHomeIntent.SelectKind(crow.evilo.model.MediaKind.NOVEL))
            first.awaitIdle()
            assertEquals(crow.evilo.model.MediaKind.NOVEL, first.store.state.value.displayedKind)
        } finally { first.close() }
        val reopened = HomeFixture(this, preferences = EviloPreferencesRepository(data))
        try {
            reopened.initialize(seedBundledCatalog = false)
            assertEquals(crow.evilo.model.MediaKind.NOVEL, reopened.store.state.value.catalog.selectedKind)
            assertEquals(crow.evilo.model.MediaKind.NOVEL, reopened.store.state.value.displayedKind)
            assertNull(reopened.store.state.value.pendingKind)
        } finally { reopened.close() }
    }

    @Test
    fun capsuleKindAndMoreMenusKeepTheRootDestination() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize(seedBundledCatalog = false)
            val store = fixture.store
            store.dispatch(PluginHomeIntent.Navigate(HomeDestination.FAVORITES))
            store.dispatch(PluginHomeIntent.ShowContentKinds)
            assertEquals(HomeOverlay.ContentKinds, store.state.value.overlay)
            store.dispatch(PluginHomeIntent.SelectKind(crow.evilo.model.MediaKind.NOVEL))
            fixture.awaitIdle()
            assertEquals(crow.evilo.model.MediaKind.NOVEL, store.state.value.displayedKind)
            assertEquals(HomeDestination.FAVORITES, store.state.value.rootDestination)
            assertNull(store.state.value.overlay)
            assertNull(store.state.value.page)
            assertTrue(fixture.sessions.isEmpty())

            store.dispatch(PluginHomeIntent.ShowMore)
            assertEquals(HomeOverlay.More, store.state.value.overlay)
            store.dispatch(PluginHomeIntent.ShowContentKinds)
            assertEquals(HomeOverlay.ContentKinds, store.state.value.overlay)
            store.dispatch(PluginHomeIntent.ShowMore)
            assertEquals(HomeOverlay.More, store.state.value.overlay)
            store.dispatch(PluginHomeIntent.DismissExpectedOverlay(HomeOverlay.ContentKinds))
            store.dispatch(PluginHomeIntent.SelectKind(crow.evilo.model.MediaKind.FILM))
            store.dispatch(PluginHomeIntent.Navigate(HomeDestination.HISTORY))
            assertEquals(HomeOverlay.More, store.state.value.overlay)
            assertEquals(crow.evilo.model.MediaKind.NOVEL, store.state.value.displayedKind)
            assertEquals(HomeDestination.FAVORITES, store.state.value.rootDestination)
            store.dispatch(PluginHomeIntent.Back)
            assertNull(store.state.value.overlay)
            store.dispatch(PluginHomeIntent.SelectMore(HomeMoreDestination.SETTINGS))
            assertNull(store.state.value.page)
            store.dispatch(PluginHomeIntent.ShowMore)
            store.dispatch(PluginHomeIntent.SelectMore(HomeMoreDestination.SETTINGS))
            assertEquals(HomePage.Settings(), store.state.value.page)
            assertNull(store.state.value.overlay)
            store.dispatch(PluginHomeIntent.Back)
            assertEquals(HomeDestination.FAVORITES, store.state.value.rootDestination)
            store.dispatch(PluginHomeIntent.ShowMore)
            store.dispatch(PluginHomeIntent.SelectMore(HomeMoreDestination.SOURCES))
            assertEquals(HomePage.Sources, store.state.value.page)
            assertNull(store.state.value.overlay)
            store.dispatch(PluginHomeIntent.Back)
            assertEquals(HomeDestination.FAVORITES, store.state.value.rootDestination)
            store.dispatch(PluginHomeIntent.ShowMore)
            store.dispatch(PluginHomeIntent.SelectMore(HomeMoreDestination.PLUGINS))
            assertEquals(HomePage.InstalledPlugins, store.state.value.page)
            assertNull(store.state.value.overlay)
            store.dispatch(PluginHomeIntent.ShowContentKinds)
            store.dispatch(PluginHomeIntent.Navigate(HomeDestination.HISTORY))
            assertNull(store.state.value.overlay)
            assertEquals(HomePage.InstalledPlugins, store.state.value.page)
            store.dispatch(PluginHomeIntent.Back)
            assertNull(store.state.value.page)
            assertEquals(HomeDestination.FAVORITES, store.state.value.rootDestination)
        } finally { fixture.close() }
    }

    @Test
    fun directLibraryDestinationsStaySelectedWhenChangingKind() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize(seedBundledCatalog = false)
            val store = fixture.store
            for ((destination, kind) in listOf(HomeDestination.HISTORY to MediaKind.NOVEL, HomeDestination.UPDATES to MediaKind.FILM)) {
                store.dispatch(PluginHomeIntent.Navigate(destination))
                assertEquals(destination, store.state.value.rootDestination)
                assertNull(store.state.value.overlay)
                assertNull(store.state.value.page)

                store.dispatch(PluginHomeIntent.ShowContentKinds)
                store.dispatch(PluginHomeIntent.SelectKind(kind))
                fixture.awaitIdle()
                assertEquals(kind, store.state.value.displayedKind)
                assertEquals(destination, store.state.value.rootDestination)
                assertNull(store.state.value.overlay)
                assertNull(store.state.value.page)
            }
            assertTrue(fixture.sessions.isEmpty())
        } finally { fixture.close() }
    }

    @Test
    fun openingAnExactSavedChapterReturnsToTheSameFavoritesRoot() = runTest {
        val plugin = catalogPlugin()
        val release = plugin.latestRelease.copy(signing = PluginSigningIdentity("publisher-test", "02".repeat(32)),
            manifestSha256 = "d".repeat(64))
        val fixture = HomeFixture(this, pluginCatalog(listOf(plugin.copy(availableVersions = listOf(release)))))
        try {
            fixture.initialize()
            fixture.installAll()
            val installation = fixture.repository.state.value.installed.single()
            val publisher = assertNotNull(fixture.repository.expectedPublisherId(installation))
            fixture.connect = { installed, version -> TestPluginSession(installed.descriptor(version), verifiedPublisherId = publisher) }
            val work = MediaLibraryWorkSnapshot(
                MediaLibraryWorkKey(installation.sourceId, MediaId(plugin.id, MediaKind.MANGA, "work"), publisher), "Work",
                reopenReference = assertNotNull(MediaLibraryReopenReference.parse("https://media.example.com/work")),
            )
            val launch = MediaLibraryLaunch(work, MediaLibraryOpenTarget.Chapter("saved-chapter"))
            val store = fixture.store
            store.dispatch(PluginHomeIntent.Navigate(HomeDestination.FAVORITES))
            store.dispatch(PluginHomeIntent.OpenSavedWork(launch))
            fixture.awaitIdle()
            assertEquals(HomePage.PluginBrowser(installation.key, rememberSourceOnOpen = false,
                targetKind = MediaKind.MANGA, saved = launch), store.state.value.page)
            assertSame(fixture.sessions.single(), store.state.value.connection.active?.session)
            assertNull(store.state.value.libraryIssue)
            store.dispatch(PluginHomeIntent.Back)
            fixture.awaitIdle()
            assertNull(store.state.value.page)
            assertEquals(MediaKind.MANGA, store.state.value.displayedKind)
            assertEquals(HomeDestination.FAVORITES, store.state.value.rootDestination)
            assertEquals(1, fixture.sessions.single().closeCalls)
        } finally { fixture.close() }
    }

    @Test
    fun destinationResolutionKeepsSupportedDestinationsAndUsesTheDeclaredDefaultOtherwise() {
        val navigation = HomeNavigation(
            listOf(HomeDestination.HISTORY, HomeDestination.FAVORITES), default = HomeDestination.FAVORITES,
        )
        assertEquals(HomeDestination.HISTORY, navigation.resolve(HomeDestination.HISTORY))
        assertEquals(HomeDestination.FAVORITES, navigation.resolve(HomeDestination.UPDATES))
    }

    @Test
    fun thirdPartyReleaseRequiresExplicitPublisherApprovalBeforeConnecting() = runTest {
        val original = catalogPlugin()
        val release = original.latestRelease.copy(
            signing = crow.evilo.plugin.catalog.PluginSigningIdentity("publisher-test", "02".repeat(32)),
            manifestSha256 = "d".repeat(64))
        val plugin = original.copy(availableVersions = listOf(release))
        val fixture = HomeFixture(this, pluginCatalog().copy(plugins = listOf(plugin)))
        try {
            fixture.initialize()
            val listing = fixture.repository.state.value.listings.single()
            fixture.openSourceDetail(listing.key)
            fixture.store.dispatch(PluginHomeIntent.ReviewRelease(listing.key, release.versionCode))
            val review = assertIs<HomeOverlay.ReleaseReview>(fixture.store.state.value.overlay)
            fixture.store.dispatch(PluginHomeIntent.ApproveInstall(review))
            fixture.awaitIdle()
            assertTrue(fixture.sessions.isEmpty())
            assertTrue(fixture.repository.state.value.installed.isEmpty())
            assertEquals(review, fixture.store.state.value.overlay)
            assertTrue(fixture.store.state.value.actionError.orEmpty().contains("publisher approval"))
            fixture.store.dispatch(PluginHomeIntent.ApproveInstall(review, publisherApproved = true))
            fixture.awaitIdle()
            assertEquals(1, fixture.sessions.size)
            assertEquals("d".repeat(64), fixture.repository.state.value.installed.single().approvedManifestSha256)
        } finally { fixture.close() }
    }

    @Test
    fun sameIdFromAnotherPublisherRequiresItsOwnApprovalAndDoesNotClaimSharedData() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize()
            fixture.installAll()
            val original = fixture.repository.state.value.installed.single()
            val release = original.release.copy(signing = crow.evilo.plugin.catalog.PluginSigningIdentity("publisher-test", "02".repeat(32)),
                manifestSha256 = "d".repeat(64))
            fixture.catalogs.custom = pluginCatalog(listOf(catalogPlugin(listOf(release))))
            fixture.repository.addSource(CUSTOM_URL, false)
            fixture.awaitIdle()
            val target = fixture.repository.state.value.listings.last()
            assertFalse(fixture.store.state.value.entries.getValue(target.key).releases.single().sharedPluginData)
            fixture.store.dispatch(PluginHomeIntent.ShowSources)
            fixture.store.dispatch(PluginHomeIntent.ShowSourceCatalog(target.snapshot.subscription.id))
            fixture.store.dispatch(PluginHomeIntent.ManagePlugin(target.key))
            fixture.store.dispatch(PluginHomeIntent.ReviewRelease(target.key, release.versionCode))
            val review = assertIs<HomeOverlay.ReleaseReview>(fixture.store.state.value.overlay)
            fixture.store.dispatch(PluginHomeIntent.ApproveInstall(review))
            fixture.awaitIdle()
            assertTrue(fixture.sessions.isEmpty())
            assertEquals(listOf(original), fixture.repository.state.value.installed)
            fixture.store.dispatch(PluginHomeIntent.ApproveInstall(review, publisherApproved = true))
            fixture.awaitIdle()
            assertEquals(2, fixture.repository.state.value.installed.size)
            assertTrue(fixture.store.state.value.entries.getValue(target.key).releases.single().sharedPluginData)
            fixture.repository.addSource("https://catalog.example.com/mirror.json", false)
            fixture.awaitIdle()
            val mirror = fixture.repository.state.value.listings.last()
            assertTrue(fixture.store.state.value.entries.getValue(mirror.key).releases.single().sharedPluginData)
            assertEquals(original, fixture.repository.state.value.installed.first())
        } finally { fixture.close() }
    }

    @Test
    fun transientDismissalKeepsThePluginBrowsersPersistentConnectionFailure() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize()
            fixture.installAll()
            val key = fixture.repository.state.value.installed.single().key
            fixture.store.dispatch(PluginHomeIntent.OpenPlugin(key))
            fixture.awaitIdle()
            fixture.connections.invalidate("This browser connection failed.")
            fixture.awaitIdle()
            val failure = assertNotNull(fixture.store.state.value.connection.error)
            assertEquals(HomePage.PluginBrowser(key), fixture.store.state.value.page)
            fixture.store.dispatch(PluginHomeIntent.DismissTransientError(expectedConnectionError = failure))
            fixture.awaitIdle()
            assertEquals(failure, fixture.store.state.value.connection.error)
        } finally { fixture.close() }
    }

    @Test
    fun transientConnectionDismissalDoesNotEraseAnUnrelatedActionFailure() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize()
            fixture.store.dispatch(PluginHomeIntent.OpenPlugin("missing:plugin"))
            val actionFailure = assertNotNull(fixture.store.state.value.actionError)
            fixture.connections.invalidate("This connection failed.")
            fixture.awaitIdle()
            val connectionFailure = assertNotNull(fixture.store.state.value.connection.error)
            fixture.store.dispatch(PluginHomeIntent.DismissTransientError(expectedConnectionError = "An older failure."))
            fixture.awaitIdle()
            assertEquals(connectionFailure, fixture.store.state.value.connection.error)
            fixture.store.dispatch(PluginHomeIntent.DismissTransientError(expectedConnectionError = connectionFailure))
            fixture.awaitIdle()
            assertNull(fixture.store.state.value.connection.error)
            assertEquals(actionFailure, fixture.store.state.value.actionError)
        } finally { fixture.close() }
    }

    @Test
    fun transientDismissalClearsOnlyTheMatchingActionFailureAndKeepsTheQuery() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize()
            fixture.store.dispatch(PluginHomeIntent.Search("kept query"))
            fixture.store.dispatch(PluginHomeIntent.OpenPlugin("missing:plugin"))
            val failure = assertNotNull(fixture.store.state.value.actionError)
            fixture.store.dispatch(PluginHomeIntent.DismissTransientError(expectedActionError = "An older failure."))
            assertEquals(failure, fixture.store.state.value.actionError)
            fixture.store.dispatch(PluginHomeIntent.DismissTransientError(expectedActionError = failure))
            assertNull(fixture.store.state.value.actionError)
            assertEquals("kept query", fixture.store.state.value.query)
            assertNull(fixture.store.state.value.page)
        } finally { fixture.close() }
    }

    @Test
    fun aboutDoesNotConnectAndTheMainActionOpensTheInstalledPluginDirectly() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize()
            fixture.installAll()
            val key = fixture.repository.state.value.installed.single().key
            fixture.store.dispatch(PluginHomeIntent.Search("Test"))
            fixture.store.dispatch(PluginHomeIntent.ManagePlugin(key))
            assertEquals(HomePage.PluginDetail(key), fixture.store.state.value.page)
            assertTrue(fixture.sessions.isEmpty())
            fixture.store.dispatch(PluginHomeIntent.Back)
            fixture.store.dispatch(PluginHomeIntent.OpenPlugin(key))
            fixture.awaitIdle()
            assertEquals(listOf(HomePage.PluginBrowser(key)), fixture.store.state.value.pages)
            assertSame(fixture.sessions.single(), fixture.store.state.value.connection.active?.session)
            assertEquals(key, fixture.repository.state.value.preferredInstallations["test.plugin"])
            fixture.store.dispatch(PluginHomeIntent.Back)
            fixture.awaitIdle()
            assertNull(fixture.store.state.value.page)
            assertEquals("Test", fixture.store.state.value.query)
            assertNull(fixture.store.state.value.connection.active)
            assertEquals(1, fixture.sessions.single().closeCalls)
        } finally { fixture.close() }
    }

    @Test
    fun permissionBackReturnsToTheInitiatingDetailWithoutChangingItsSourceCatalog() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize()
            val listing = fixture.repository.state.value.listings.single()
            fixture.openSourceDetail(listing.key)
            fixture.store.dispatch(PluginHomeIntent.SearchSource(BUNDLED_SOURCE_ID, "Test"))
            fixture.store.dispatch(PluginHomeIntent.ReviewRelease(listing.key, listing.plugin.latestRelease.versionCode))
            assertIs<HomeOverlay.ReleaseReview>(fixture.store.state.value.overlay)
            fixture.store.dispatch(PluginHomeIntent.Back)
            assertNull(fixture.store.state.value.overlay)
            assertEquals(HomePage.PluginDetail(listing.key), fixture.store.state.value.page)
            fixture.store.dispatch(PluginHomeIntent.Back)
            assertEquals(HomePage.SourceCatalog(BUNDLED_SOURCE_ID), fixture.store.state.value.page)
            assertEquals("Test", fixture.store.state.value.sourceQueries[BUNDLED_SOURCE_ID])
            assertTrue(fixture.sessions.isEmpty())
            assertTrue(fixture.repository.state.value.installed.isEmpty())
        } finally { fixture.close() }
    }

    @Test
    fun installOnlyKeepsTheDetailAndClosesItsVerificationSession() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize()
            val listing = fixture.repository.state.value.listings.single()
            fixture.openSourceDetail(listing.key)
            val pages = fixture.store.state.value.pages
            fixture.store.dispatch(PluginHomeIntent.ReviewRelease(listing.key, listing.plugin.latestRelease.versionCode))
            val review = assertIs<HomeOverlay.ReleaseReview>(fixture.store.state.value.overlay)
            fixture.store.dispatch(PluginHomeIntent.ApproveInstall(review))
            fixture.awaitIdle()
            assertEquals(pages, fixture.store.state.value.pages)
            assertNull(fixture.store.state.value.connection.active)
            assertEquals(1, fixture.sessions.single().closeCalls)
            assertEquals(listing.key, fixture.store.state.value.notice?.installationKey)
            assertEquals(1, fixture.store.state.value.browse.count)
            assertNull(fixture.store.state.value.error)
        } finally { fixture.close() }
    }

    @Test
    fun installAndBrowseRetainsOneSessionAndBackReturnsToTheReviewedDetail() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize()
            val listing = fixture.repository.state.value.listings.single()
            fixture.openSourceDetail(listing.key)
            fixture.store.dispatch(PluginHomeIntent.ReviewRelease(listing.key, listing.plugin.latestRelease.versionCode, openAfterInstall = true))
            fixture.store.dispatch(PluginHomeIntent.ApproveInstall(assertIs<HomeOverlay.ReleaseReview>(fixture.store.state.value.overlay)))
            fixture.awaitIdle()
            assertEquals(HomePage.PluginBrowser(listing.key), fixture.store.state.value.page)
            assertSame(fixture.sessions.single(), fixture.store.state.value.connection.active?.session)
            assertEquals(0, fixture.sessions.single().closeCalls)
            assertNull(fixture.store.state.value.notice)
            fixture.store.dispatch(PluginHomeIntent.Back)
            fixture.awaitIdle()
            assertEquals(HomePage.PluginDetail(listing.key), fixture.store.state.value.page)
            assertEquals(1, fixture.sessions.single().closeCalls)
        } finally { fixture.close() }
    }

    @Test
    fun approvalRejectsTheExactReviewedReleaseAfterItsMetadataChanges() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize()
            val listing = fixture.repository.state.value.listings.single()
            val release = listing.plugin.latestRelease
            fixture.openSourceDetail(listing.key)
            fixture.store.dispatch(PluginHomeIntent.ReviewRelease(listing.key, release.versionCode))
            val review = assertIs<HomeOverlay.ReleaseReview>(fixture.store.state.value.overlay)
            val changed = release.copy(manifestSha256 = "0".repeat(64))
            fixture.catalogs.bundled = pluginCatalog(listOf(listing.plugin.copy(availableVersions = listOf(changed))))
            fixture.repository.refresh()
            fixture.awaitIdle()
            fixture.store.dispatch(PluginHomeIntent.ApproveInstall(review))
            fixture.awaitIdle()
            assertTrue(fixture.store.state.value.actionError.orEmpty().contains("metadata changed"))
            assertEquals(review, fixture.store.state.value.overlay)
            assertTrue(fixture.sessions.isEmpty())
            assertTrue(fixture.repository.state.value.installed.isEmpty())
        } finally { fixture.close() }
    }

    @Test
    fun openingFromASourceFilterOrItsDetailDoesNotChangeTheAllSourcesDefault() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            fixture.installAll()
            val installed = fixture.repository.state.value.installed
            val bundled = installed.first { it.sourceId == BUNDLED_SOURCE_ID }
            val custom = installed.first { it.sourceId != BUNDLED_SOURCE_ID }
            fixture.repository.selectPreferredInstallation(bundled.key)
            fixture.awaitIdle()
            fixture.store.dispatch(PluginHomeIntent.Search("Test"))
            fixture.store.dispatch(PluginHomeIntent.SelectBrowseSource(custom.sourceId))
            fixture.store.dispatch(PluginHomeIntent.OpenPlugin(custom.key, rememberSource = false))
            fixture.awaitIdle()
            assertEquals(bundled.key, fixture.repository.state.value.preferredInstallations[custom.plugin.id])
            fixture.store.dispatch(PluginHomeIntent.Back)
            fixture.awaitIdle()
            assertEquals(custom.sourceId, fixture.store.state.value.browseSourceId)
            assertEquals("Test", fixture.store.state.value.query)
            fixture.store.dispatch(PluginHomeIntent.ManagePlugin(custom.key, rememberSourceOnOpen = false))
            val detail = assertIs<HomePage.PluginDetail>(fixture.store.state.value.page)
            fixture.store.dispatch(PluginHomeIntent.OpenPlugin(detail.key, rememberSource = detail.rememberSourceOnOpen))
            fixture.awaitIdle()
            assertEquals(bundled.key, fixture.repository.state.value.preferredInstallations[custom.plugin.id])
            assertEquals(custom.key, fixture.store.state.value.connection.active?.installationKey)
        } finally { fixture.close() }
    }

    @Test
    fun managingAFailedBrowserReusesItsExistingDetailAndPreservesTheOpenOrigin() = runTest {
        val fixture = HomeFixture(this)
        fixture.connect = { _, _ -> error("Package load failed.") }
        try {
            fixture.initialize()
            fixture.installAll()
            val key = fixture.repository.state.value.installed.single().key
            fixture.store.dispatch(PluginHomeIntent.ManagePlugin(key, rememberSourceOnOpen = false))
            fixture.store.dispatch(PluginHomeIntent.OpenPlugin(key, rememberSource = false))
            fixture.awaitIdle()
            assertEquals("Package load failed.", fixture.store.state.value.connection.error)
            fixture.store.dispatch(PluginHomeIntent.ManagePlugin(key))
            assertEquals(listOf(HomePage.PluginDetail(key, rememberSourceOnOpen = false)), fixture.store.state.value.pages)
            fixture.store.dispatch(PluginHomeIntent.Back)
            assertTrue(fixture.store.state.value.pages.isEmpty())
        } finally { fixture.close() }
    }

    @Test
    fun backCancelsALoadAndCannotPublishALateSessionIntoTheReturnedPage() = runTest {
        val fixture = HomeFixture(this)
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        fixture.connect = { plugin, release ->
            started.complete(Unit)
            withContext(NonCancellable) { gate.await() }
            TestPluginSession(plugin.descriptor(release))
        }
        try {
            fixture.initialize()
            fixture.installAll()
            val key = fixture.repository.state.value.installed.single().key
            fixture.store.dispatch(PluginHomeIntent.Search("Test"))
            fixture.store.dispatch(PluginHomeIntent.OpenPlugin(key))
            started.await()
            fixture.store.dispatch(PluginHomeIntent.Back)
            gate.complete(Unit)
            fixture.awaitIdle()
            assertNull(fixture.store.state.value.page)
            assertNull(fixture.store.state.value.connection.active)
            assertNull(fixture.store.state.value.error)
            assertEquals("Test", fixture.store.state.value.query)
            assertEquals(1, fixture.sessions.single().closeCalls)
        } finally { gate.complete(Unit); fixture.close() }
    }

    @Test
    fun aNewNsfwClassificationRemovesTheBrowserRouteAndClosesTheActiveSession() = runTest {
        val fixture = HomeFixture(this)
        try {
            fixture.initialize()
            fixture.installAll()
            val installed = fixture.repository.state.value.installed.single()
            fixture.store.dispatch(PluginHomeIntent.OpenPlugin(installed.key))
            fixture.awaitIdle()
            fixture.catalogs.bundled = pluginCatalog(listOf(installed.plugin.copy(nsfw = true)))
            fixture.repository.refresh()
            fixture.awaitIdle()
            assertTrue(fixture.store.state.value.pages.isEmpty())
            assertNull(fixture.store.state.value.connection.active)
            assertEquals(1, fixture.sessions.single().closeCalls)
            assertEquals(listOf(installed), fixture.repository.state.value.installed)
            assertEquals(0, fixture.store.state.value.browse.count)
            assertEquals(1, fixture.store.state.value.browse.hiddenNsfw)
        } finally { fixture.close() }
    }

    @Test
    fun hidingNsfwAlsoDismissesItsDetailAndReleaseReview() = runTest {
        val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences(showNsfw = true)))
        val fixture = HomeFixture(this, pluginCatalog(listOf(catalogPlugin().copy(nsfw = true))), preferences)
        try {
            fixture.initialize()
            val listing = fixture.repository.state.value.listings.single()
            fixture.openSourceDetail(listing.key)
            fixture.store.dispatch(PluginHomeIntent.ReviewRelease(listing.key, listing.plugin.latestRelease.versionCode))
            assertNotNull(fixture.store.state.value.overlay)
            fixture.store.dispatch(PluginHomeIntent.ShowNsfw(false))
            fixture.awaitIdle()
            assertEquals(HomePage.SourceCatalog(BUNDLED_SOURCE_ID), fixture.store.state.value.page)
            assertNull(fixture.store.state.value.overlay)
            assertFalse(fixture.store.state.value.catalog.showNsfw)
            assertTrue(fixture.sessions.isEmpty())
        } finally { fixture.close() }
    }

    @Test
    fun localSearchFiltersAndNavigationRemainAvailableDuringACatalogRefresh() = runTest {
        val fixture = HomeFixture(this)
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        fixture.catalogs.beforeRequest = { started.complete(Unit); gate.await() }
        try {
            fixture.initialize()
            fixture.installAll()
            fixture.store.dispatch(PluginHomeIntent.Refresh)
            started.await()
            fixture.store.state.first { it.catalog.refreshing }
            fixture.store.dispatch(PluginHomeIntent.Search("Test"))
            fixture.store.dispatch(PluginHomeIntent.SelectBrowseSource(BUNDLED_SOURCE_ID))
            fixture.store.dispatch(PluginHomeIntent.ShowAbout)
            assertEquals(HomePage.About, fixture.store.state.value.page)
            assertEquals("Test", fixture.store.state.value.query)
            assertEquals(BUNDLED_SOURCE_ID, fixture.store.state.value.browseSourceId)
            assertFalse(fixture.store.state.value.changing)
            assertTrue(fixture.store.state.value.canMutate)
            assertTrue(fixture.sessions.isEmpty())
            gate.complete(Unit)
            fixture.awaitIdle()
            assertEquals(HomePage.About, fixture.store.state.value.page)
            assertNull(fixture.store.state.value.error)
        } finally { gate.complete(Unit); fixture.close() }
    }

    @Test
    fun leavingAddSourceCancelsTheDownloadAndDoesNotRedirectAReopenedForm() = runTest {
        val fixture = HomeFixture(this, pluginCatalog(emptyList()))
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        fixture.catalogs.beforeRequest = { started.complete(Unit); withContext(NonCancellable) { gate.await() } }
        try {
            fixture.initialize()
            fixture.store.dispatch(PluginHomeIntent.ShowSources)
            fixture.store.dispatch(PluginHomeIntent.ShowAddSource)
            fixture.store.dispatch(PluginHomeIntent.AddSource(CUSTOM_URL, false))
            started.await()
            fixture.store.dispatch(PluginHomeIntent.Back)
            assertEquals(HomePage.Sources, fixture.store.state.value.page)
            assertFalse(fixture.store.state.value.changing)
            fixture.store.dispatch(PluginHomeIntent.ShowAddSource)
            gate.complete(Unit)
            fixture.awaitIdle()
            assertEquals(HomePage.AddSource, fixture.store.state.value.page)
            assertNull(fixture.store.state.value.error)
            assertEquals(listOf(BUNDLED_SOURCE_ID), fixture.repository.state.value.subscriptions.map { it.id })
            assertTrue(fixture.repository.state.value.installed.isEmpty())
        } finally { gate.complete(Unit); fixture.close() }
    }

    @Test
    fun kindAnimationStartsBeforePersistenceAndRevertsOnAWriteFailure() = runTest {
        val data = MemoryDataStore(EviloPreferences())
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var gateWrites = false
        val preferences = EviloPreferencesRepository(object : DataStore<EviloPreferences> by data {
            override suspend fun updateData(transform: suspend (EviloPreferences) -> EviloPreferences): EviloPreferences {
                if (gateWrites) {
                    started.complete(Unit)
                    release.await()
                    error("Preferences cannot be written.")
                }
                return data.updateData(transform)
            }
        })
        val fixture = HomeFixture(this, preferences = preferences)
        try {
            fixture.initialize()
            val previous = fixture.store.state.value.catalog.selectedKind
            val target = crow.evilo.model.MediaKind.entries.first { it != previous }
            val cached = fixture.store.state.value.browseByKind.getValue(target)
            gateWrites = true
            fixture.store.dispatch(PluginHomeIntent.ShowContentKinds)
            fixture.store.dispatch(PluginHomeIntent.SelectKind(target))
            assertEquals(target, fixture.store.state.value.displayedKind)
            assertEquals(previous, fixture.store.state.value.catalog.selectedKind)
            assertSame(cached, fixture.store.state.value.browse)
            started.await()
            release.complete(Unit)
            fixture.awaitIdle()
            assertNull(fixture.store.state.value.pendingKind)
            assertEquals(previous, fixture.store.state.value.displayedKind)
            assertEquals(previous, preferences.currentSettings().selectedKind)
            assertEquals("Preferences cannot be written.", fixture.store.state.value.actionError)
        } finally { release.complete(Unit); fixture.close() }
    }

    @Test
    fun aFailedPreferenceWriteKeepsTheOldSwitchValueAndReportsTheFailure() = runTest {
        val data = MemoryDataStore(EviloPreferences())
        var failWrites = false
        val preferences = EviloPreferencesRepository(object : DataStore<EviloPreferences> by data {
            override suspend fun updateData(transform: suspend (EviloPreferences) -> EviloPreferences): EviloPreferences {
                check(!failWrites) { "Preferences cannot be written." }
                return data.updateData(transform)
            }
        })
        val fixture = HomeFixture(this, preferences = preferences)
        try {
            fixture.initialize()
            fixture.store.dispatch(PluginHomeIntent.ShowSettings(SettingsSection.BROWSE))
            failWrites = true
            fixture.store.dispatch(PluginHomeIntent.MergeDuplicatePlugins(false))
            fixture.awaitIdle()
            assertTrue(fixture.store.state.value.catalog.mergeDuplicatePlugins)
            assertTrue(preferences.currentSettings().mergeDuplicatePlugins)
            assertEquals("Preferences cannot be written.", fixture.store.state.value.actionError)
            assertEquals(HomePage.Settings(SettingsSection.BROWSE), fixture.store.state.value.page)
        } finally { fixture.close() }
    }

    private class HomeFixture(scope: CoroutineScope, catalog: PluginCatalog = pluginCatalog(),
        preferences: EviloPreferencesRepository = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))) {
        val catalogs = RepositoryFixture(catalog, preferences = preferences)
        val repository = catalogs.repository
        val sessions = mutableListOf<TestPluginSession>()
        var connect: suspend (CatalogPlugin, PluginRelease) -> TestPluginSession = { plugin, release -> TestPluginSession(plugin.descriptor(release)) }
        val connections = AppPluginController(repository, PluginSessionConnector { plugin, release, _, _ ->
            connect(plugin, release).also { sessions += it }
        }, scope)
        val store = PluginHomeStore(repository, connections, scope)

        suspend fun initialize(seedBundledCatalog: Boolean = true) { catalogs.initialize(seedBundledCatalog); sync() }
        suspend fun installAll() {
            repository.state.value.listings.forEach { repository.recordInstallation(it, it.plugin.latestRelease, it.plugin.descriptor(it.plugin.latestRelease), "d".repeat(64)) }
            sync()
        }
        fun openSourceDetail(key: String) {
            store.dispatch(PluginHomeIntent.ShowSources)
            store.dispatch(PluginHomeIntent.ShowSourceCatalog(BUNDLED_SOURCE_ID))
            store.dispatch(PluginHomeIntent.ManagePlugin(key))
        }
        suspend fun awaitIdle() {
            store.awaitIdle()
            sync()
            store.awaitIdle()
            sync()
        }
        private suspend fun sync() { store.state.first { it.catalog == repository.state.value && it.connection == connections.state.value } }
        suspend fun close() { try { store.close(); connections.close() } finally { catalogs.transport.close() } }
    }

    private companion object { const val CUSTOM_URL = "https://catalog.example.com/plugins.json" }
}
