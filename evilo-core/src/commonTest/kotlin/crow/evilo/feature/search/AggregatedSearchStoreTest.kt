@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.search

import crow.evilo.app.PluginSessionConnector
import crow.evilo.app.TestPluginSession
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.PluginAccessState
import crow.evilo.plugin.api.PluginAccessStatus
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.catalog.PluginCatalogRepositoryTest.RepositoryFixture
import crow.evilo.plugin.catalog.catalogPlugin
import crow.evilo.plugin.catalog.descriptor
import crow.evilo.plugin.catalog.pluginCatalog
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AggregatedSearchStoreTest {
    @Test
    fun searchesInstalledPluginsIsolatesFailuresHandlesNeedsAccessAndClosesSessions() = runTest {
        val alpha = catalogPlugin().copy(id = "alpha.plugin", name = "Alpha")
        val beta = catalogPlugin().copy(id = "beta.plugin", name = "Beta")
        val gamma = catalogPlugin().copy(id = "gamma.plugin", name = "Gamma")
        val fixture = RepositoryFixture(pluginCatalog(listOf(alpha, beta, gamma)))
        val createdSessions = mutableListOf<TestPluginSession>()
        try {
            fixture.initialize()
            fixture.repository.state.value.listings.forEach { listing ->
                val release = listing.plugin.latestRelease
                fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            }

            var gammaAttempts = 0
            val connector = PluginSessionConnector { plugin, release, _, _ ->
                when (plugin.id) {
                    "alpha.plugin" -> TestPluginSession(plugin.descriptor(release)) { op ->
                        assertEquals(PluginOperationKind.SEARCH, op.operation)
                        val page = op.page
                        if (page == 2) kotlinx.coroutines.delay(1000)
                        PluginResult(
                            items = listOf(MediaItem(MediaId(plugin.id, MediaKind.MANGA, "a-$page"), "Alpha Result $page", "https://media.example.com/a-$page")),
                            hasNextPage = page == 1,
                        )
                    }.also { createdSessions += it }
                    "beta.plugin" -> TestPluginSession(plugin.descriptor(release)) {
                        PluginResult(
                            access = listOf(PluginAccessState("login", PluginAccessStatus.MISSING)),
                        )
                    }.also { createdSessions += it }
                    else -> {
                        if (++gammaAttempts != 2) error("Simulated network failure")
                        TestPluginSession(plugin.descriptor(release)) {
                            kotlinx.coroutines.delay(1000)
                            PluginResult(hasNextPage = true)
                        }.also { createdSessions += it }
                    }
                }
            }

            val store = AggregatedSearchStore(fixture.repository, connector, this)
            try {
                store.search(MediaKind.MANGA, "hero")
                store.awaitIdle()

                val state = store.state.value
                assertEquals(3, state.totalPlugins)
                assertEquals(3, state.completedPlugins)
                assertEquals(1, state.totalItems)

                val byId = state.groups.associateBy { it.pluginId }
                assertEquals(AggregatedPluginSearchStatus.READY, byId.getValue("alpha.plugin").status)
                assertTrue(byId.getValue("alpha.plugin").hasNextPage)
                assertEquals(AggregatedPluginSearchStatus.NEEDS_ACCESS, byId.getValue("beta.plugin").status)
                assertEquals(AggregatedPluginSearchStatus.ERROR, byId.getValue("gamma.plugin").status)

                // Beta's session had no kept items, so it was closed immediately.
                assertEquals(1, createdSessions.first { it.source.descriptor.id == "beta.plugin" }.closeCalls)
                // Alpha's session is retained for pagination.
                assertEquals(0, createdSessions.first { it.source.descriptor.id == "alpha.plugin" }.closeCalls)

                store.retryPlugin(byId.getValue("gamma.plugin").installationKey)
                store.loadMore(byId.getValue("alpha.plugin").installationKey)
                testScheduler.runCurrent()
                store.search(MediaKind.MANGA, "different")
                store.awaitIdle()
                testScheduler.advanceUntilIdle()
                assertEquals(3, gammaAttempts)
                assertEquals(1, createdSessions.single { it.source.descriptor.id == "gamma.plugin" }.closeCalls)
                assertEquals(AggregatedPluginSearchStatus.ERROR, store.state.value.groups.single { it.pluginId == "gamma.plugin" }.status)
                assertEquals("different", store.state.value.submittedQuery)
                assertEquals(1, store.state.value.groups.first { it.pluginId == "alpha.plugin" }.page, "old second page must not overwrite new search")
                // Clear closes all remaining sessions.
                store.clear()
                store.awaitIdle()
                assertTrue(store.state.value.groups.isEmpty())
                assertEquals(1, createdSessions.first { it.source.descriptor.id == "alpha.plugin" }.closeCalls)
            } finally {
                store.close()
            }
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun loadMoreFailurePreservesItemsAllowsRetryAndNeedsAccessReleasesSession() = runTest {
        val alpha = catalogPlugin().copy(id = "alpha.plugin", name = "Alpha")
        val beta = catalogPlugin().copy(id = "beta.plugin", name = "Beta")
        val fixture = RepositoryFixture(pluginCatalog(listOf(alpha, beta)))
        val createdSessions = mutableListOf<TestPluginSession>()
        try {
            fixture.initialize()
            fixture.repository.state.value.listings.forEach { listing ->
                val release = listing.plugin.latestRelease
                fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            }

            var alphaPage2Attempts = 0
            val connector = PluginSessionConnector { plugin, release, _, _ ->
                when (plugin.id) {
                    "alpha.plugin" -> TestPluginSession(plugin.descriptor(release)) { op ->
                        when (op.page) {
                            1 -> PluginResult(
                                items = listOf(MediaItem(MediaId(plugin.id, MediaKind.MANGA, "a-1"), "Alpha 1", "https://media.example.com/a-1")),
                                hasNextPage = true,
                            )
                            2 -> {
                                if (++alphaPage2Attempts == 1) error("Temporary page 2 failure")
                                PluginResult(
                                    items = listOf(MediaItem(MediaId(plugin.id, MediaKind.MANGA, "a-2"), "Alpha 2", "https://media.example.com/a-2")),
                                    hasNextPage = false,
                                )
                            }
                            else -> PluginResult()
                        }
                    }.also { createdSessions += it }
                    else -> TestPluginSession(plugin.descriptor(release)) { op ->
                        if (op.page == 1) {
                            PluginResult(
                                items = listOf(MediaItem(MediaId(plugin.id, MediaKind.MANGA, "b-1"), "Beta 1", "https://media.example.com/b-1")),
                                hasNextPage = true,
                            )
                        } else {
                            PluginResult(
                                access = listOf(PluginAccessState("login", PluginAccessStatus.EXPIRED)),
                            )
                        }
                    }.also { createdSessions += it }
                }
            }

            val store = AggregatedSearchStore(fixture.repository, connector, this)
            try {
                store.search(MediaKind.MANGA, "hero")
                store.awaitIdle()

                val alphaGroup = store.state.value.groups.single { it.pluginId == "alpha.plugin" }
                val betaGroup = store.state.value.groups.single { it.pluginId == "beta.plugin" }

                // First page-2 attempt fails: page 1 items and hasNextPage stay intact, error is surfaced.
                store.loadMore(alphaGroup.installationKey)
                testScheduler.advanceUntilIdle()
                val afterFailure = store.state.value.groups.single { it.pluginId == "alpha.plugin" }
                assertEquals(AggregatedPluginSearchStatus.READY, afterFailure.status)
                assertEquals(1, afterFailure.items.size)
                assertTrue(afterFailure.hasNextPage)
                assertEquals("Temporary page 2 failure", afterFailure.error)

                // Retry page-2 succeeds: merges new item and clears error.
                store.loadMore(alphaGroup.installationKey)
                testScheduler.advanceUntilIdle()
                val afterRetry = store.state.value.groups.single { it.pluginId == "alpha.plugin" }
                assertEquals(2, afterRetry.items.size)
                assertEquals(2, afterRetry.page)
                assertEquals(false, afterRetry.hasNextPage)
                assertEquals(null, afterRetry.error)

                // Pagination returning NEEDS_ACCESS releases the retained plugin session immediately.
                val betaSession = createdSessions.single { it.source.descriptor.id == "beta.plugin" }
                assertEquals(0, betaSession.closeCalls)
                store.loadMore(betaGroup.installationKey)
                testScheduler.advanceUntilIdle()
                val betaAfter = store.state.value.groups.single { it.pluginId == "beta.plugin" }
                assertEquals(AggregatedPluginSearchStatus.NEEDS_ACCESS, betaAfter.status)
                assertEquals(null, betaAfter.session)
                assertEquals(1, betaSession.closeCalls)
            } finally {
                store.close()
            }
        } finally {
            fixture.transport.close()
        }
    }
}
