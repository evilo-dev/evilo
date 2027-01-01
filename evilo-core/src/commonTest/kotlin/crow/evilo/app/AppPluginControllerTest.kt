@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.app

import androidx.datastore.core.DataStore
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.plugin.catalog.CatalogPlugin
import crow.evilo.plugin.catalog.PluginRelease
import crow.evilo.plugin.catalog.PluginCatalogRepositoryTest.RepositoryFixture
import crow.evilo.plugin.catalog.catalogPlugin
import crow.evilo.plugin.catalog.descriptor
import crow.evilo.plugin.catalog.pluginCatalog
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AppPluginControllerTest {
    @Test
    fun manifestCacheIsCommittedOnlyAfterInstallationIsRecorded() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val release = listing.plugin.latestRelease
        val acquired = mutableListOf<TestPluginSession>()
        var commits = 0
        val connector = object : PluginSessionConnector {
            override suspend fun connect(plugin: CatalogPlugin,
                release: PluginRelease, allowHttp: Boolean,
                onPhase: PluginLoadObserver): MediaSourceSession =
                TestPluginSession(plugin.descriptor(release)).also { acquired += it }
            override suspend fun cacheVerifiedManifest(session: MediaSourceSession) {
                assertSame(acquired.last(), session)
                assertEquals(session.verifiedManifestSha256, fixture.repository.state.value.installed.single().approvedManifestSha256)
                assertEquals(0, acquired.last().closeCalls)
                commits++
            }
        }
        val controller = AppPluginController(fixture.repository, connector, this)
        try {
            controller.install(listing, release)
            controller.awaitIdle()
            assertEquals(1, commits)
            assertEquals(1, acquired.single().closeCalls)
            assertNull(controller.state.value.error)
            controller.open(fixture.repository.state.value.installed.single())
            controller.awaitIdle()
            assertEquals(2, commits)
            assertNull(controller.state.value.error)
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun failedSignedLoadingNeverCommitsAManifestCacheEntry() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        var commits = 0
        val connector = object : PluginSessionConnector {
            override suspend fun connect(plugin: CatalogPlugin,
                release: PluginRelease, allowHttp: Boolean,
                onPhase: PluginLoadObserver): MediaSourceSession =
                error("Signed loading failed.")
            override suspend fun cacheVerifiedManifest(session: MediaSourceSession) { commits++ }
        }
        val controller = AppPluginController(fixture.repository, connector, this)
        try {
            controller.install(listing, listing.plugin.latestRelease)
            controller.awaitIdle()
            assertEquals(0, commits)
            assertTrue(fixture.repository.state.value.installed.isEmpty())
            assertTrue(controller.state.value.error.orEmpty().contains("Signed loading failed"))
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun aSessionRejectedByTheInstallationApprovalIsNotCached() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val release = listing.plugin.latestRelease
        fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
        val session = TestPluginSession(listing.plugin.descriptor(release), verifiedManifestSha256 = "e".repeat(64))
        var commits = 0
        val connector = object : PluginSessionConnector {
            override suspend fun connect(plugin: CatalogPlugin,
                release: PluginRelease, allowHttp: Boolean,
                onPhase: PluginLoadObserver): MediaSourceSession = session
            override suspend fun cacheVerifiedManifest(session: MediaSourceSession) { commits++ }
        }
        val controller = AppPluginController(fixture.repository, connector, this)
        try {
            controller.open(fixture.repository.state.value.installed.single())
            controller.awaitIdle()
            assertEquals(0, commits)
            assertEquals(1, session.closeCalls)
            assertNull(controller.state.value.active)
            assertTrue(controller.state.value.error.orEmpty().contains("installed approval"))
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun installedOpenRejectsADifferentVerifiedManifestAndClosesTheSession() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val release = listing.plugin.latestRelease
        fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
        val installed = fixture.repository.state.value.installed.single()
        val session = TestPluginSession(listing.plugin.descriptor(release), verifiedManifestSha256 = "e".repeat(64))
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { _, _, _, _ -> session }, this)
        try {
            controller.open(installed)
            controller.awaitIdle()
            assertNull(controller.state.value.active)
            assertTrue(controller.state.value.error.orEmpty().contains("installed approval"))
            assertEquals(1, session.closeCalls)
            assertEquals(installed, fixture.repository.state.value.installed.single())
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun thirdPartyInstallWithoutPublisherApprovalNeverConnects() = runTest {
        val original = catalogPlugin()
        val release = original.latestRelease.copy(
            signing = crow.evilo.plugin.catalog.PluginSigningIdentity("publisher-test", "02".repeat(32)),
            manifestSha256 = "d".repeat(64))
        val fixture = RepositoryFixture(pluginCatalog().copy(plugins = listOf(original.copy(availableVersions = listOf(release)))))
        fixture.initialize()
        var connections = 0
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { plugin, selected, _, _ ->
            connections++
            TestPluginSession(plugin.descriptor(selected))
        }, this)
        try {
            controller.install(fixture.repository.state.value.listings.single(), release)
            controller.awaitIdle()
            assertEquals(0, connections)
            assertTrue(fixture.repository.state.value.installed.isEmpty())
            assertTrue(controller.state.value.error.orEmpty().contains("publisher approval"))
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun installOnlyRecordsThePluginReportsRealPhasesAndClosesTheVerificationSession() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val release = listing.plugin.latestRelease
        val session = TestPluginSession(listing.plugin.descriptor(release))
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { _, _, _, phase ->
            phase(PluginLoadPhase.LOADING_PACKAGE)
            phase(PluginLoadPhase.NEGOTIATING)
            session
        }, this)
        val phases = mutableListOf<PluginLoadPhase?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { controller.state.collect { phases += it.phase } }
        try {
            controller.install(listing, release)
            controller.awaitIdle()
            assertEquals(listing.key, fixture.repository.state.value.installed.single().key)
            assertEquals(1, session.closeCalls)
            assertNull(controller.state.value.active)
            assertEquals(listing.key, controller.state.value.completedInstallation?.key)
            assertNull(controller.state.value.error)
            assertTrue(phases.containsAll(listOf(PluginLoadPhase.PRECHECK, PluginLoadPhase.LOADING_PACKAGE,
                PluginLoadPhase.NEGOTIATING, PluginLoadPhase.RECORDING_INSTALLATION)))
            assertTrue(controller.state.value.loadTimings.isEmpty())
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun installPublishesArtifactBytesOnlyDuringTheMatchingTransfer() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val release = listing.plugin.latestRelease
        val progress = PluginTransferProgress(1024, 4096, 512)
        lateinit var observer: PluginLoadObserver
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { _, _, _, phase ->
            observer = phase
            phase(PluginLoadPhase.DOWNLOADING_ARTIFACT)
            phase.onTransfer(progress)
            phase(PluginLoadPhase.INITIALIZING_RUNTIME)
            phase.onTransfer(progress.copy(receivedBytes = 2048))
            TestPluginSession(listing.plugin.descriptor(release))
        }, this)
        val events = mutableListOf<PluginConnectionState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { controller.state.collect { events += it } }
        try {
            controller.install(listing, release)
            controller.awaitIdle()
            observer.onTransfer(progress)
            assertEquals(listOf(progress), events.mapNotNull { it.transfer })
            assertEquals(.25f, progress.fraction)
            assertNull(controller.state.value.transfer)
            assertNull(controller.state.value.error)
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun debugTimingsRetainObservedPhasesAfterTheSessionOpens() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val session = TestPluginSession(listing.plugin.descriptor(listing.plugin.latestRelease))
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { _, _, _, phase ->
            phase(PluginLoadPhase.FETCHING_MANIFEST)
            phase(PluginLoadPhase.FETCHING_MANIFEST)
            phase(PluginLoadPhase.VERIFYING_PACKAGE)
            phase(PluginLoadPhase.NEGOTIATING)
            session
        }, this, debugDiagnostics = true)
        try {
            controller.install(listing, listing.plugin.latestRelease, openAfterInstall = true)
            controller.awaitIdle()
            val timings = controller.state.value.loadTimings
            assertEquals(listOf(PluginLoadPhase.PRECHECK, PluginLoadPhase.FETCHING_MANIFEST,
                PluginLoadPhase.VERIFYING_PACKAGE, PluginLoadPhase.NEGOTIATING, PluginLoadPhase.RECORDING_INSTALLATION),
                timings.map { it.phase })
            timings.forEach { assertTrue(assertNotNull(it.finishedAtMs) >= it.startedAtMs) }
            assertTrue(timings.zipWithNext().all { (before, after) -> before.finishedAtMs == after.startedAtMs })
            assertNull(controller.state.value.phase)
            assertSame(session, controller.state.value.active?.session)
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun installAndBrowseUsesOneVerifiedSessionAndSavesTheExplicitSourceChoice() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val session = TestPluginSession(listing.plugin.descriptor(listing.plugin.latestRelease))
        var connections = 0
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { _, _, _, _ -> connections++; session }, this)
        try {
            controller.install(listing, listing.plugin.latestRelease, openAfterInstall = true)
            controller.awaitIdle()
            assertEquals(1, connections)
            assertSame(session, controller.state.value.active?.session)
            assertEquals(listing.key, fixture.repository.state.value.preferredInstallations[listing.plugin.id])
            assertEquals(0, session.closeCalls)
            controller.closeActive()
            controller.awaitIdle()
            controller.closeActive()
            controller.awaitIdle()
            assertEquals(1, session.closeCalls)
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun mountedSessionLeasesDelayNavigationCloseUntilTheLastPageDisposes() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val session = TestPluginSession(listing.plugin.descriptor(listing.plugin.latestRelease))
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { _, _, _, _ -> session }, this)
        try {
            controller.install(listing, listing.plugin.latestRelease, openAfterInstall = true)
            controller.awaitIdle()
            val first = controller.retainSession(session)
            val second = controller.retainSession(session)
            assertSame(session, controller.state.value.active?.session)
            controller.closeActive()
            controller.awaitIdle()
            assertNull(controller.state.value.active)
            assertEquals(0, session.closeCalls)
            assertEquals("https://images.example/page", first.approveImageRequest("https://images.example/page", emptyMap()).url)
            first.close()
            first.close()
            assertEquals(0, session.closeCalls)
            second.close()
            assertEquals(1, session.closeCalls)
            controller.close()
            assertEquals(1, session.closeCalls)
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun closingAMountedLeaseDoesNotCloseTheStillActiveOwner() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val session = TestPluginSession(listing.plugin.descriptor(listing.plugin.latestRelease))
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { _, _, _, _ -> session }, this)
        try {
            controller.install(listing, listing.plugin.latestRelease, openAfterInstall = true)
            controller.awaitIdle()
            controller.retainSession(session).close()
            assertEquals(0, session.closeCalls)
            val replacementMount = controller.retainSession(session)
            controller.closeActive()
            controller.awaitIdle()
            assertEquals(0, session.closeCalls)
            replacementMount.close()
            assertEquals(1, session.closeCalls)
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun shutdownForcesDetachedAndActiveSessionsDespiteOutstandingLeases() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val acquired = mutableListOf<TestPluginSession>()
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { plugin, release, _, _ ->
            TestPluginSession(plugin.descriptor(release)).also { acquired += it }
        }, this)
        try {
            controller.install(listing, listing.plugin.latestRelease, openAfterInstall = true)
            controller.awaitIdle()
            val old = controller.retainSession(acquired.single())
            controller.open(fixture.repository.state.value.installed.single())
            controller.awaitIdle()
            val current = controller.retainSession(acquired.last())
            assertEquals(0, acquired.first().closeCalls)
            controller.close()
            assertEquals(listOf(1, 1), acquired.map { it.closeCalls })
            old.close(); current.close()
            assertEquals(listOf(1, 1), acquired.map { it.closeCalls })
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun mountedLeasePreservesConfigurationAndCredentialTraits() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val original = TestPluginSession(listing.plugin.descriptor(listing.plugin.latestRelease))
        val reference = crow.evilo.plugin.api.PluginCredentialReference("session-only")
        var revoked = false
        val configurable = object : crow.evilo.feature.reader.ConfigurableMediaSourceSession, MediaSourceSession by original {
            override val configuration = crow.evilo.plugin.api.PluginConfiguration()
            override fun grantCredential(actionId: String, accountId: String, secret: String) = reference
            override fun revokeCredential(reference: crow.evilo.plugin.api.PluginCredentialReference) { revoked = true }
        }
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { _, _, _, _ -> configurable }, this)
        try {
            controller.install(listing, listing.plugin.latestRelease, openAfterInstall = true)
            controller.awaitIdle()
            val lease = kotlin.test.assertIs<crow.evilo.feature.reader.ConfigurableMediaSourceSession>(controller.retainSession(configurable))
            assertSame(configurable.configuration, lease.configuration)
            assertSame(reference, lease.grantCredential("action", "account", "fixture"))
            controller.closeActive()
            controller.awaitIdle()
            lease.revokeCredential(reference)
            assertTrue(revoked)
            assertEquals(0, original.closeCalls)
            lease.close()
            assertEquals(1, original.closeCalls)
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun destructiveInstallationChangesCloseDetachedLeasesImmediately() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val session = TestPluginSession(listing.plugin.descriptor(listing.plugin.latestRelease))
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { _, _, _, _ -> session }, this)
        try {
            controller.install(listing, listing.plugin.latestRelease, openAfterInstall = true)
            controller.awaitIdle()
            val lease = controller.retainSession(session)
            controller.closeActive()
            controller.awaitIdle()
            controller.closeSessions(setOf(listing.key))
            assertEquals(1, session.closeCalls)
            kotlin.test.assertFailsWith<crow.evilo.feature.reader.PluginSessionClosedException> {
                lease.approveImageRequest("https://images.example/page", emptyMap())
            }
            lease.close()
            assertEquals(1, session.closeCalls)
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun shutdownAttemptsOtherSessionsAfterADetachedCloseFails() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val acquired = mutableListOf<TestPluginSession>()
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { plugin, release, _, _ ->
            TestPluginSession(plugin.descriptor(release), if (acquired.isEmpty()) IllegalStateException("Close failed.") else null)
                .also { acquired += it }
        }, this)
        try {
            controller.install(listing, listing.plugin.latestRelease, openAfterInstall = true)
            controller.awaitIdle()
            controller.retainSession(acquired.single())
            controller.open(fixture.repository.state.value.installed.single())
            controller.awaitIdle()
            try { controller.close(); kotlin.test.fail("The close failure must be reported.") }
            catch (failure: IllegalStateException) { assertEquals("Close failed.", failure.message) }
            assertEquals(listOf(1, 1), acquired.map { it.closeCalls })
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun cancellationClosesALateAcquiredSessionWithoutRecordingOrPublishingIt() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val session = TestPluginSession(listing.plugin.descriptor(listing.plugin.latestRelease))
        val gate = CompletableDeferred<Unit>()
        var started = false
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { _, _, _, phase ->
            started = true
            withContext(NonCancellable) { gate.await() }
            phase(PluginLoadPhase.NEGOTIATING)
            session
        }, this)
        try {
            controller.install(listing, listing.plugin.latestRelease, openAfterInstall = true)
            runCurrent()
            assertTrue(started)
            controller.closeActive()
            gate.complete(Unit)
            controller.awaitIdle()
            assertEquals(1, session.closeCalls)
            assertTrue(fixture.repository.state.value.installed.isEmpty())
            assertNull(controller.state.value.active)
            assertNull(controller.state.value.completedInstallation)
            assertNull(controller.state.value.error)
            assertNull(controller.state.value.phase)
        } finally { gate.complete(Unit); controller.close(); fixture.transport.close() }
    }

    @Test
    fun descriptorMismatchClosesTheSessionAndPreservesTheOriginalFailureWhenCloseAlsoFails() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val release = listing.plugin.latestRelease
        val session = TestPluginSession(listing.plugin.descriptor(release.copy(versionCode = 2)), IllegalStateException("Close failed."))
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { _, _, _, _ -> session }, this)
        try {
            controller.install(listing, release)
            controller.awaitIdle()
            assertTrue(controller.state.value.error.orEmpty().contains("descriptor"))
            assertEquals(1, session.closeCalls)
            assertTrue(fixture.repository.state.value.installed.isEmpty())
            assertNull(controller.state.value.active)
            assertNull(controller.state.value.completedInstallation)
        } finally { controller.close(); fixture.transport.close() }
    }

    @Test
    fun reopeningStillAcquiresASignedSessionAndDoesNotReplaceTheInstallationTimestamp() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val release = listing.plugin.latestRelease
        fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
        val installation = fixture.repository.state.value.installed.single()
        val sessions = mutableListOf<TestPluginSession>()
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { plugin, selected, _, _ ->
            TestPluginSession(plugin.descriptor(selected)).also { sessions += it }
        }, this)
        try {
            controller.open(installation)
            controller.awaitIdle()
            controller.closeActive()
            controller.awaitIdle()
            controller.open(installation)
            controller.awaitIdle()
            assertEquals(2, sessions.size)
            assertEquals(1, sessions.first().closeCalls)
            assertSame(sessions.last(), controller.state.value.active?.session)
            assertEquals(installation, fixture.repository.state.value.installed.single())
        } finally { controller.close(); fixture.transport.close() }
        assertEquals(1, sessions.last().closeCalls)
    }

    @Test
    fun cancellingASourcePreferenceCommitCannotStartPackageLoadingAfterBack() = runTest {
        val data = MemoryDataStore(EviloPreferences())
        var writeGate: CompletableDeferred<Unit>? = null
        val preferences = EviloPreferencesRepository(object : DataStore<EviloPreferences> by data {
            override suspend fun updateData(transform: suspend (EviloPreferences) -> EviloPreferences): EviloPreferences {
                writeGate?.await()
                return data.updateData(transform)
            }
        })
        val fixture = RepositoryFixture(pluginCatalog(), preferences = preferences)
        fixture.initialize()
        val listing = fixture.repository.state.value.listings.single()
        val release = listing.plugin.latestRelease
        fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
        val installation = fixture.repository.state.value.installed.single()
        var connections = 0
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { plugin, selected, _, _ ->
            connections++; TestPluginSession(plugin.descriptor(selected))
        }, this)
        val gate = CompletableDeferred<Unit>().also { writeGate = it }
        try {
            controller.open(installation, rememberSource = true)
            runCurrent()
            controller.closeActive()
            gate.complete(Unit)
            controller.awaitIdle()
            assertEquals(0, connections)
            assertNull(controller.state.value.active)
            assertNull(controller.state.value.error)
            assertEquals(installation.key, preferences.currentSettings().preferredInstallations[installation.plugin.id])
        } finally { gate.complete(Unit); controller.close(); fixture.transport.close() }
    }

    @Test
    fun replacementDoesNotAcceptAnOldPhaseOrOverwriteTheNewLoadFailure() = runTest {
        val old = catalogPlugin()
        val next = catalogPlugin().copy(id = "next.plugin")
        val fixture = RepositoryFixture(pluginCatalog(listOf(old, next)))
        fixture.initialize()
        fixture.repository.state.value.listings.forEach { fixture.repository.recordInstallation(it, it.plugin.latestRelease, it.plugin.descriptor(it.plugin.latestRelease), "d".repeat(64)) }
        val oldSession = TestPluginSession(old.descriptor(old.latestRelease))
        val gate = CompletableDeferred<Unit>()
        val controller = AppPluginController(fixture.repository, PluginSessionConnector { plugin, _, _, phase ->
            if (plugin.id == old.id) {
                withContext(NonCancellable) { gate.await() }
                phase(PluginLoadPhase.NEGOTIATING)
                oldSession
            } else error("New load failed.")
        }, this)
        try {
            controller.open(fixture.repository.state.value.installed.first { it.plugin.id == old.id })
            runCurrent()
            controller.open(fixture.repository.state.value.installed.first { it.plugin.id == next.id })
            assertEquals(PluginLoadPhase.PRECHECK, controller.state.value.phase)
            gate.complete(Unit)
            controller.awaitIdle()
            assertEquals(1, oldSession.closeCalls)
            assertEquals("New load failed.", controller.state.value.error)
            assertNull(controller.state.value.phase)
            assertNull(controller.state.value.active)
            assertNotNull(controller.state.value.installationKey)
        } finally { gate.complete(Unit); controller.close(); fixture.transport.close() }
    }
}
