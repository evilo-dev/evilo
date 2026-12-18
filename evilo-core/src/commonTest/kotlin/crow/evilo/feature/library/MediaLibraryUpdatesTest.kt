@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.library

import crow.evilo.app.AppPluginController
import crow.evilo.app.PluginLoadPhase
import crow.evilo.app.PluginSessionConnector
import crow.evilo.app.TestPluginSession
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.HOST_MEDIA_CAPABILITY
import crow.evilo.plugin.api.CONFIGURATION_MINIMUM_HOST_VERSION_CODE
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.ProtocolRequirement
import crow.evilo.plugin.catalog.CatalogPlugin
import crow.evilo.plugin.catalog.InstalledPlugin
import crow.evilo.plugin.catalog.PluginBlockCode
import crow.evilo.plugin.catalog.PluginCatalogRepositoryTest.RepositoryFixture
import crow.evilo.plugin.catalog.PluginRelease
import crow.evilo.plugin.catalog.PluginSigningIdentity
import crow.evilo.plugin.catalog.catalogPlugin
import crow.evilo.plugin.catalog.catalogRelease
import crow.evilo.plugin.catalog.descriptor
import crow.evilo.plugin.catalog.fingerprint
import crow.evilo.plugin.catalog.pluginCatalog
import crow.evilo.storage.MemoryMediaLibraryStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MediaLibraryUpdatesTest {
    @Test
    fun availableWorkerContinuesWhileTheFirstInstallationIsSlow() = runTest {
        val starts = mutableListOf<Int>()
        var active = 0
        var peak = 0
        val task = launch {
            checkLibraryGroups(listOf(1, 2, 3, 4), 2) { group ->
                starts += group
                peak = maxOf(peak, ++active)
                delay(if (group == 1) 60_000L else 2_000L)
                active--
            }
        }
        task.join()
        assertEquals(listOf(1, 2, 3, 4), starts)
        assertEquals(2, peak)
        assertEquals(60_000L, testScheduler.currentTime)
    }

    @Test
    fun cancellationStopsWorkersBeforeTheyClaimAnotherInstallation() = runTest {
        for (workers in 1..2) {
            val starts = mutableListOf<Int>()
            val task = launch {
                checkLibraryGroups((1..1000).toList(), workers) { group ->
                    starts += group
                    delay(1_000L)
                }
            }
            runCurrent()
            task.cancelAndJoin()
            assertEquals((1..workers).toList(), starts)
        }
    }

    @Test
    fun manualChecksLeaveTheForegroundSessionOpenAndIgnorePartialLists() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.initialize()
            fixture.foregroundController.open(fixture.installation)
            fixture.foregroundController.awaitIdle()
            assertSame(fixture.foreground, fixture.foregroundController.state.value.active?.session)
            fixture.library.savePosition(fixture.work.copy(key = fixture.work.key.copy(mediaId = item.id.copy(value = "not-favorite"))),
                MediaLibraryPosition("old", imageIndex = 0, updatedAtEpochMillis = 1))

            fixture.refresh()
            assertEquals(1, fixture.updates.state.value.total)
            assertEquals(0, fixture.updates.state.value.newChapters)
            assertTrue(fixture.library.updates().first().isEmpty())

            fixture.chapters = PluginResult(chapters = listOf(old, new), hasNextPage = true)
            fixture.refresh()
            assertEquals(LibraryFailure.INCOMPLETE_CHAPTERS, fixture.updates.state.value.failures.single().issue.reason)
            assertTrue(fixture.library.updates().first().isEmpty())

            fixture.chapters = PluginResult(chapters = listOf(new, old.copy(title = "Renamed")))
            fixture.refresh()
            assertEquals(1, fixture.updates.state.value.newChapters)
            assertEquals(listOf("new"), fixture.library.updates().first().map { it.chapter.id })
            fixture.refresh()
            assertEquals(0, fixture.updates.state.value.newChapters)
            assertEquals(listOf("new"), fixture.library.updates().first().map { it.chapter.id })
            assertEquals(3, fixture.commits.size)

            assertEquals(1, fixture.foregroundConnections)
            assertSame(fixture.foreground, fixture.foregroundController.state.value.active?.session)
            assertEquals(0, fixture.foreground.closeCalls)
            assertEquals(List(4) { 1 }, fixture.checkSessions.map { it.closeCalls })
            assertEquals(List(4) { listOf(PluginOperationKind.DETAILS, PluginOperationKind.CHAPTERS) }.flatten(),
                fixture.requests.map { it.operation })
            assertTrue(fixture.requests.all { it.credentialRefs.isEmpty() && it.item?.id == item.id })
            assertTrue(fixture.catalogs.requests.isEmpty())
        } finally { fixture.close() }
    }

    @Test
    fun aKindCheckOnlyUsesFavoritesOfThatKind() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.initialize()
            val novel = fixture.work.copy(key = fixture.work.key.copy(mediaId = item.id.copy(kind = MediaKind.NOVEL)))
            fixture.library.setFavorite(novel, true)
            fixture.updates.refresh(MediaKind.MANGA)
            runCurrent()

            val result = fixture.updates.state.value
            assertEquals(MediaKind.MANGA, result.kind)
            assertEquals(1, result.total)
            assertEquals(1, result.completed)
            assertTrue(result.checked)
            assertTrue(result.failures.isEmpty())
            assertEquals(listOf(PluginOperationKind.DETAILS, PluginOperationKind.CHAPTERS), fixture.requests.map { it.operation })
            assertTrue(fixture.requests.all { it.item?.id == item.id })
            assertTrue(fixture.library.updates(MediaKind.NOVEL).first().isEmpty())
        } finally { fixture.close() }
    }

    @Test
    fun disablingOrUninstallingThePinnedCopyCancelsTheCheckAndRejectsItsLateReply() = runTest {
        for (disable in listOf(true, false)) {
            val fixture = Fixture(this)
            val late = CompletableDeferred<PluginResult>()
            try {
                fixture.initialize()
                fixture.reply = { withContext(NonCancellable) { late.await() } }
                fixture.updates.refresh()
                runCurrent()
                assertEquals(listOf(PluginOperationKind.DETAILS, PluginOperationKind.CHAPTERS), fixture.requests.map { it.operation })
                assertTrue(fixture.updates.state.value.running)

                if (disable) fixture.catalog.setSourceEnabled(fixture.installation.sourceId, false)
                else fixture.catalog.uninstall(fixture.installation.key, eraseData = false)
                runCurrent()
                late.complete(PluginResult(chapters = listOf(old, new)))
                runCurrent()

                val result = fixture.updates.state.value
                assertFalse(result.running)
                assertEquals(1, result.completed)
                assertEquals(0, result.newChapters)
                val issue = result.failures.single().issue
                if (disable) assertEquals(PluginBlockCode.SOURCE_DISABLED, issue.block?.code)
                else assertEquals(LibraryFailure.NO_INSTALLATION, issue.reason)
                assertTrue(fixture.commits.isEmpty())
                assertEquals(1, fixture.checkSessions.single().closeCalls)
                assertNotNull(fixture.library.favorite(fixture.work.key).first())
                assertEquals(0, fixture.foregroundConnections)
            } finally { late.complete(PluginResult()); fixture.close() }
        }
    }

    @Test
    fun responseCapturedBeforeUnfavoritingCannotCreateTheNewFavoritesBaseline() = runTest {
        val fixture = Fixture(this)
        val late = CompletableDeferred<PluginResult>()
        try {
            fixture.initialize()
            val oldGeneration = assertNotNull(fixture.library.favorite(fixture.work.key).first()).generation
            fixture.reply = { late.await() }
            fixture.updates.refresh()
            runCurrent()
            assertEquals(PluginOperationKind.CHAPTERS, fixture.requests.last().operation)
            fixture.library.removeFavorite(fixture.work.key)
            fixture.library.setFavorite(fixture.work, true)
            val newGeneration = assertNotNull(fixture.library.favorite(fixture.work.key).first()).generation
            assertNotEquals(oldGeneration, newGeneration)
            late.complete(PluginResult(chapters = listOf(old)))
            runCurrent()
            assertEquals(1, fixture.updates.state.value.completed)
            assertEquals(0, fixture.updates.state.value.newChapters)
            assertEquals(listOf(oldGeneration), fixture.commits)

            fixture.chapters = PluginResult(chapters = listOf(old, new))
            fixture.reply = { fixture.chapters }
            fixture.refresh()
            assertEquals(listOf(oldGeneration, newGeneration), fixture.commits)
            assertEquals(0, fixture.updates.state.value.newChapters)
            assertTrue(fixture.library.updates().first().isEmpty())
        } finally { late.complete(PluginResult()); fixture.close() }
    }

    private class Fixture(private val scope: TestScope) {
        val catalogs = RepositoryFixture(pluginCatalog(listOf(plugin)), host = HostDescriptor("1.0.0", CONFIGURATION_MINIMUM_HOST_VERSION_CODE,
            capabilities = setOf(HOST_MEDIA_CAPABILITY, HOST_MEDIA_LIBRARY_CAPABILITY)))
        val catalog = catalogs.repository
        private val storage = MemoryMediaLibraryStore()
        val commits = mutableListOf<Long>()
        val library: MediaLibraryStore = object : MediaLibraryStore by storage {
            override suspend fun applyChapterList(key: MediaLibraryWorkKey, generation: Long, chapters: List<MediaLibraryChapter>): Int? {
                commits += generation
                return storage.applyChapterList(key, generation, chapters)
            }
        }
        lateinit var installation: InstalledPlugin
        lateinit var work: MediaLibraryWorkSnapshot
        val foreground = TestPluginSession(plugin.descriptor(release), verifiedPublisherId = signing.fingerprint())
        val checkSessions = mutableListOf<TestPluginSession>()
        val requests = mutableListOf<PluginOperation>()
        var foregroundConnections = 0
        var chapters = PluginResult(chapters = listOf(old))
        var reply: suspend () -> PluginResult = { chapters }
        private val connector = object : PluginSessionConnector {
            override suspend fun connect(plugin: CatalogPlugin, release: PluginRelease, allowHttp: Boolean,
                onPhase: (PluginLoadPhase) -> Unit): MediaSourceSession {
                foregroundConnections++
                return foreground
            }

            override suspend fun connectForChapterCheck(plugin: CatalogPlugin, release: PluginRelease, allowHttp: Boolean,
                approvedManifestSha256: String): MediaSourceSession {
                assertEquals(installation.plugin, plugin)
                assertEquals(installation.release, release)
                assertEquals(installation.allowHttp, allowHttp)
                assertEquals(installation.approvedManifestSha256, approvedManifestSha256)
                return TestPluginSession(plugin.descriptor(release), verifiedManifestSha256 = approvedManifestSha256,
                    verifiedPublisherId = work.key.publisherId, libraryReferencesEnabled = true) { request ->
                    requests += request
                    when (request.operation) {
                        PluginOperationKind.DETAILS -> PluginResult(details = item)
                        PluginOperationKind.CHAPTERS -> reply()
                        else -> error("Chapter checks must not request content or scan the catalog.")
                    }
                }.also { checkSessions += it }
            }
        }
        val foregroundController = AppPluginController(catalog, connector, scope)
        val updates = MediaLibraryUpdates(library, catalog, connector, scope)

        suspend fun initialize() {
            catalogs.initialize()
            val listing = catalog.state.value.listings.single()
            catalog.recordInstallation(listing, release, listing.plugin.descriptor(release), release.manifestSha256)
            installation = catalog.state.value.installed.single()
            work = MediaLibraryWorkSnapshot(MediaLibraryWorkKey(installation.sourceId, item.id, signing.fingerprint()), item.title,
                reopenReference = MediaLibraryReopenReference.parse(item.url))
            library.setFavorite(work, true)
        }

        fun refresh() {
            updates.refresh()
            scope.runCurrent()
            val result = updates.state.value
            assertTrue(result.checked)
            assertFalse(result.running)
            assertFalse(result.storageFailure)
            assertEquals(result.total, result.completed)
        }

        suspend fun close() {
            try { updates.close(); foregroundController.close() } finally { catalogs.transport.close() }
        }
    }

    private companion object {
        val signing = PluginSigningIdentity("publisher-test", "02".repeat(32))
        val release = catalogRelease().copy(signing = signing, manifestSha256 = "d".repeat(64),
            minimumHostVersionCode = CONFIGURATION_MINIMUM_HOST_VERSION_CODE,
            protocol = ProtocolRequirement(requiredCapabilities = setOf(HOST_MEDIA_CAPABILITY, HOST_MEDIA_LIBRARY_CAPABILITY)))
        val plugin = catalogPlugin(listOf(release))
        val item = MediaItem(MediaId(plugin.id, MediaKind.MANGA, "work"), "Work", "https://media.example.com/work")
        val old = MediaChapter(item.id, "old", "Old", "https://media.example.com/old")
        val new = MediaChapter(item.id, "new", "New", "https://media.example.com/new")
    }
}
