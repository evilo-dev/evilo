@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.plugin.catalog

import androidx.datastore.core.DataStore
import crow.evilo.plugin.api.HOST_MEDIA_CAPABILITY
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.plugin.api.PluginJson
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.CatalogRecords
import crow.evilo.storage.CatalogWrite
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryPluginCatalogStore
import crow.evilo.storage.PluginCatalogStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PluginCatalogRepositoryTest {
    @Test
    fun freshInitializationHasNoSourcesCatalogsOrPlugins() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.repository.initialize()
            fixture.repository.initialize()
            val state = fixture.repository.state.value
            assertTrue(state.initialized)
            assertTrue(state.subscriptions.isEmpty())
            assertTrue(state.snapshots.isEmpty())
            assertTrue(state.listings.isEmpty())
            assertTrue(state.installed.isEmpty())
            assertTrue(state.sourceChecks.isEmpty())
            assertTrue(fixture.records.read().subscriptions.isEmpty())
            assertTrue(fixture.records.read().cachedCatalogs.isEmpty())
            assertTrue(fixture.records.read().updateFloors.isEmpty())
            fixture.repository.refresh()
            assertTrue(fixture.requests.isEmpty())

            val reopened = PluginCatalogRepository(fixture.records, fixture.preferences, fixture.transport, fixture.host)
            reopened.initialize()
            assertTrue(reopened.state.value.subscriptions.isEmpty())
            assertTrue(reopened.state.value.listings.isEmpty())
            assertTrue(reopened.state.value.installed.isEmpty())
        } finally { fixture.transport.close() }
    }

    @Test
    fun removingTheLegacyBundledSourceStaysEmptyAfterRestartAndRetainsPluginData() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            val listing = fixture.repository.state.value.listings.single()
            val release = listing.plugin.latestRelease
            fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            fixture.writePluginValue(listing.plugin.id, "retained")
            fixture.repository.removeSource(BUNDLED_SOURCE_ID)
            val stored = fixture.records.read()
            assertTrue(stored.subscriptions.isEmpty())
            assertTrue(stored.cachedCatalogs.isEmpty())
            assertTrue(stored.installed.isEmpty())
            assertTrue(stored.updateFloors.isEmpty())
            assertEquals("retained", fixture.readPluginValue(listing.plugin.id))

            val reopened = PluginCatalogRepository(fixture.records, fixture.preferences, fixture.transport, fixture.host)
            reopened.initialize()
            reopened.refresh()
            assertTrue(reopened.state.value.subscriptions.isEmpty())
            assertTrue(reopened.state.value.snapshots.isEmpty())
            assertTrue(reopened.state.value.listings.isEmpty())
            assertTrue(reopened.state.value.installed.isEmpty())
            assertTrue(fixture.requests.isEmpty())
            assertEquals("retained", fixture.readPluginValue(listing.plugin.id))
        } finally { fixture.transport.close() }
    }

    @Test
    fun initializationRestoresStoredSourcesAndInstallationsWithoutASeed() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        val cachedSource = CatalogSubscription("custom.saved", CUSTOM_URL, enabled = false)
        val uncachedSource = CatalogSubscription("custom.uncached", "https://catalog.example.com/uncached.json")
        val plugin = fixture.bundled.plugins.single()
        val installation = InstalledPlugin(cachedSource.id, cachedSource.url, plugin, plugin.latestRelease,
            "2026-11-09T00:00:00Z", false, "d".repeat(64))
        val cachedJson = PluginJson.encodeToString(fixture.bundled)
        try {
            fixture.records.write(CatalogWrite(subscriptions = listOf(cachedSource, uncachedSource),
                cachedCatalogs = mapOf(cachedSource.id to cachedJson), installed = listOf(installation)))
            fixture.repository.initialize()
            val state = fixture.repository.state.value
            assertEquals(listOf(cachedSource, uncachedSource), state.subscriptions)
            assertEquals(listOf(CatalogSnapshot(cachedSource, fixture.bundled, fromCache = true)), state.snapshots)
            assertEquals(listOf(installation), state.installed)
            assertEquals(state.subscriptions, fixture.records.read().subscriptions)
            assertEquals(mapOf(cachedSource.id to cachedJson), fixture.records.read().cachedCatalogs)
            assertEquals(listOf(installation), fixture.records.read().installed)
            assertTrue(fixture.requests.isEmpty())
        } finally { fixture.transport.close() }
    }

    @Test
    fun aLegacyCacheWithoutASubscriptionDoesNotRestoreASource() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.records.write(CatalogWrite(cachedCatalogs = mapOf("official" to PluginJson.encodeToString(fixture.bundled))))
            fixture.repository.initialize()
            assertTrue(fixture.repository.state.value.subscriptions.isEmpty())
            assertTrue(fixture.repository.state.value.snapshots.isEmpty())
            assertTrue(fixture.repository.state.value.listings.isEmpty())
            assertTrue(fixture.requests.isEmpty())
        } finally { fixture.transport.close() }
    }

    @Test
    fun defaultSourceCleanupDoesNotRemoveManuallyAddedGithubSources() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        val autoUrl = "https://raw.githubusercontent.com/evilo-dev/evilo/main/plugin-repository/plugin.json"
        val manual = CatalogSubscription("source.manual", autoUrl)
        try {
            fixture.records.write(CatalogWrite(subscriptions = listOf(manual),
                cachedCatalogs = mapOf(manual.id to PluginJson.encodeToString(fixture.bundled))))
            fixture.repository.initialize()
            assertEquals(listOf(manual), fixture.repository.state.value.subscriptions)
            assertEquals(1, fixture.repository.state.value.snapshots.size)
        } finally { fixture.transport.close() }
    }

    @Test
    fun cancellationDuringCatalogCommitStillPublishesDurableState() = runTest {
        val records = ControlledCatalogStore()
        val fixture = RepositoryFixture(pluginCatalog(), records)
        try {
            fixture.initialize()
            val gate = CompletableDeferred<Unit>().also { records.writeGate = it }
            val operation = launch { fixture.repository.setSourceEnabled(BUNDLED_SOURCE_ID, false) }
            runCurrent()
            operation.cancel()
            assertTrue(fixture.repository.state.value.subscriptions.single().enabled)
            gate.complete(Unit)
            operation.join()
            assertFalse(fixture.repository.state.value.subscriptions.single().enabled)
            assertEquals(fixture.repository.state.value.subscriptions, records.read().subscriptions)
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun failedCatalogWritesDoNotPublishAnInstallation() = runTest {
        val records = ControlledCatalogStore()
        val fixture = RepositoryFixture(pluginCatalog(), records)
        try {
            fixture.initialize()
            val listing = fixture.repository.state.value.listings.single()
            val release = listing.plugin.latestRelease
            records.failWrites = true
            assertFailsWith<IllegalStateException> {
                fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            }
            assertTrue(fixture.repository.state.value.installed.isEmpty())
            assertTrue(records.read().installed.isEmpty())
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun recordingTheSameReleaseTwiceKeepsTheOriginalInstallation() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            val listing = fixture.repository.state.value.listings.single()
            val release = listing.plugin.latestRelease
            fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            val original = fixture.repository.state.value.installed.single()
            fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            assertEquals(original, fixture.repository.state.value.installed.single())
            assertEquals(listOf(original), fixture.records.read().installed)
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun reinstallingAnUnchangedLegacyReleasePinsItsManifestWithoutChangingItsTimestamp() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        val plugin = fixture.bundled.plugins.single()
        val legacy = InstalledPlugin(BUNDLED_SOURCE_ID, DEFAULT_BUNDLED_CATALOG_URL, plugin, plugin.latestRelease,
            "2026-11-09T00:00:00Z", false)
        try {
            fixture.records.write(CatalogWrite(installed = listOf(legacy)))
            fixture.initialize()
            assertEquals(PluginBlockCode.METADATA_CHANGED, fixture.repository.installationBlock(legacy)?.code)
            assertTrue(fixture.repository.installationBlockReason(legacy).orEmpty().contains("reinstall"))
            val listing = fixture.repository.state.value.listings.single()
            val release = listing.plugin.latestRelease
            assertNull(fixture.repository.releaseBlockReason(listing, release))

            fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            val approved = legacy.copy(approvedManifestSha256 = "d".repeat(64))
            assertEquals(listOf(approved), fixture.repository.state.value.installed)
            assertEquals(listOf(approved), fixture.records.read().installed)
            assertNull(fixture.repository.installationBlock(approved))

            val reopened = PluginCatalogRepository(fixture.records, fixture.preferences, fixture.transport, fixture.host)
            reopened.initialize()
            assertEquals(listOf(approved), reopened.state.value.installed)
            assertNull(reopened.installationBlock(approved))
        } finally { fixture.transport.close() }
    }

    @Test
    fun theSameVersionCannotReplaceItsPinnedManifestEvenForLegacyOfficialMetadata() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            val listing = fixture.repository.state.value.listings.single()
            val release = listing.plugin.latestRelease
            fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            val original = fixture.repository.state.value.installed.single()
            assertFailsWith<IllegalArgumentException> {
                fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "e".repeat(64))
            }
            assertEquals(listOf(original), fixture.repository.state.value.installed)
            assertEquals(listOf(original), fixture.records.read().installed)
        } finally { fixture.transport.close() }
    }

    @Test
    fun independentSourcesCanInstallAndUpdateTheSameIdFromDifferentPublishers() = runTest {
        val publisher = PluginSigningIdentity("publisher-test", "02".repeat(32))
        val otherPublisher = publisher.copy(publicKeyHex = "03".repeat(32))
        for ((firstSigning, secondSigning) in listOf(null to publisher, publisher to null, publisher to otherPublisher)) {
            val first = catalogRelease().copy(signing = firstSigning, manifestSha256 = "d".repeat(64))
            val second = first.copy(signing = secondSigning, manifestSha256 = "e".repeat(64))
            val fixture = RepositoryFixture(pluginCatalog(listOf(catalogPlugin(listOf(first)))))
            fixture.custom = pluginCatalog(listOf(catalogPlugin(listOf(second))))
            try {
                fixture.initialize()
                fixture.repository.addSource(CUSTOM_URL, false)
                for (listing in fixture.repository.state.value.listings) {
                    val release = listing.plugin.latestRelease
                    assertNull(fixture.repository.releaseBlock(listing, release))
                    fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), release.manifestSha256)
                }
                val originals = fixture.repository.state.value.installed
                assertEquals(2, originals.size)
                originals.forEach { assertNull(fixture.repository.installationBlock(it)) }
                val chosen = originals.first()
                fixture.repository.selectPreferredInstallation(chosen.key)
                fixture.repository.setSourceEnabled(chosen.sourceId, false)
                val custom = fixture.repository.state.value.listings.single()
                assertNull(fixture.repository.installationBlock(originals.last()))
                assertNull(fixture.repository.releaseBlock(custom, second))

                val update = catalogRelease(2).copy(signing = secondSigning, manifestSha256 = "f".repeat(64))
                fixture.custom = pluginCatalog(listOf(catalogPlugin(listOf(second, update)).copy(forceUpdate = true)))
                fixture.repository.refresh(custom.snapshot.subscription.id)
                val current = fixture.repository.state.value.listings.single()
                assertEquals(PluginBlockCode.MANDATORY_UPDATE, fixture.repository.installationBlock(originals.last())?.code)
                assertNull(fixture.repository.releaseBlock(current, update))
                assertFailsWith<IllegalArgumentException> {
                    fixture.repository.recordInstallation(current, update, current.plugin.descriptor(update).copy(id = "other.plugin"), update.manifestSha256)
                }
                assertFailsWith<IllegalArgumentException> {
                    fixture.repository.recordInstallation(current, update, current.plugin.descriptor(update), "a".repeat(64))
                }
                fixture.repository.recordInstallation(current, update, current.plugin.descriptor(update), update.manifestSha256)
                assertEquals(chosen.key, fixture.repository.state.value.preferredInstallations[chosen.plugin.id])
                fixture.repository.setSourceEnabled(chosen.sourceId, true)
                assertNull(fixture.repository.installationBlock(chosen)) // The other publisher's floor is source-scoped.
                val changed = update.copy(manifestSha256 = "a".repeat(64))
                fixture.custom = pluginCatalog(listOf(catalogPlugin(listOf(second, changed))))
                fixture.repository.refresh(current.snapshot.subscription.id)
                val changedListing = fixture.repository.state.value.listings.first { it.key == current.key }
                assertEquals(PluginBlockCode.METADATA_CHANGED, fixture.repository.releaseBlock(changedListing, changed)?.code)

                val reopened = PluginCatalogRepository(fixture.records, fixture.preferences, fixture.transport, fixture.host)
                reopened.initialize()
                assertEquals(fixture.repository.state.value.installed, reopened.state.value.installed)
                assertEquals(chosen.key, reopened.state.value.preferredInstallations[chosen.plugin.id])
                assertNull(reopened.installationBlock(chosen))
            } finally { fixture.transport.close() }
        }
    }

    @Test
    fun changingPublisherWithinOneSourceRequiresUninstallingOnlyThatSourcesCopy() = runTest {
        val publisher = PluginSigningIdentity("publisher-test", "02".repeat(32))
        for (signing in listOf(null, publisher)) {
            val first = catalogRelease().copy(signing = signing, manifestSha256 = "d".repeat(64))
            val second = first.copy(signing = publisher.copy(publicKeyHex = "03".repeat(32)), manifestSha256 = "e".repeat(64))
            val fixture = RepositoryFixture(pluginCatalog(listOf(catalogPlugin(listOf(first)))))
            try {
                fixture.initialize()
                fixture.repository.addSource(CUSTOM_URL, false)
                installAll(fixture)
                val originals = fixture.repository.state.value.installed
                val update = catalogRelease(2).copy(signing = second.signing, manifestSha256 = "f".repeat(64))
                fixture.custom = pluginCatalog(listOf(catalogPlugin(listOf(second, update))))
                fixture.repository.refresh(originals.last().sourceId)
                val target = fixture.repository.state.value.listings.first { it.key == originals.last().key }
                assertEquals(PluginBlockCode.PUBLISHER_CHANGED, fixture.repository.releaseBlock(target, update)?.code)
                assertEquals(PluginBlockCode.PUBLISHER_CHANGED, fixture.repository.releaseBlock(target, second)?.code)
                assertEquals(PluginBlockCode.PUBLISHER_CHANGED, fixture.repository.installationBlock(originals.last())?.code)
                assertNull(fixture.repository.recommendedRelease(target))
                assertFailsWith<IllegalArgumentException> {
                    fixture.repository.recordInstallation(target, second, target.plugin.descriptor(second), second.manifestSha256)
                }
                assertEquals(originals, fixture.records.read().installed)
                fixture.repository.setSourceEnabled(originals.first().sourceId, false)
                assertEquals(PluginBlockCode.PUBLISHER_CHANGED, fixture.repository.releaseBlock(target, second)?.code)
                fixture.repository.uninstall(originals.last().key, eraseData = false)
                assertNull(fixture.repository.releaseBlock(target, second))
                fixture.repository.recordInstallation(target, second, target.plugin.descriptor(second), second.manifestSha256)
                assertEquals(2, fixture.repository.state.value.installed.size)
                assertEquals(originals.first(), fixture.repository.state.value.installed.first())
                assertNull(fixture.repository.installationBlock(fixture.repository.state.value.installed.last()))
            } finally { fixture.transport.close() }
        }
    }

    @Test
    fun aSlowSourceFetchDoesNotBlockOtherRepositoryOperations() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        val release = CompletableDeferred<Unit>()
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            // The next fetch blocks until this test releases it, standing in for a slow server.
            fixture.beforeRequest = { url -> if (url.contains("catalog.example.com")) release.await() }
            val refreshing = launch { fixture.repository.refresh() }
            // Let the parked fetch start, then prove an unrelated write still lands.
            runCurrent()
            fixture.repository.removeSource(fixture.repository.state.value.subscriptions.last().id)
            release.complete(Unit)
            refreshing.join()
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun compatibleInstallationFromACustomSourceIsNotBlocked() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            val listing = fixture.repository.state.value.listings.first { it.snapshot.subscription.id != BUNDLED_SOURCE_ID }
            val release = assertNotNull(fixture.repository.recommendedRelease(listing))
            fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            assertNull(fixture.repository.installationBlockReason(fixture.repository.state.value.installed.single()))
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun catalogSubscriptionsDoNotRequireASpecificFilenameOrJsonSuffix() = runTest {
        val fixture = RepositoryFixture(pluginCatalog(emptyList()))
        fixture.custom = pluginCatalog()
        val urls = listOf("https://catalog.example.com/plugin.json", "https://catalog.example.com/reader-list.json",
            "https://catalog.example.com/catalog")
        try {
            fixture.initialize()
            urls.forEach { fixture.repository.addSource(it, false) }
            assertEquals(urls.toSet(), fixture.repository.state.value.listings.map { it.snapshot.subscription.url }.toSet())
            assertTrue(fixture.repository.state.value.listings.all { fixture.repository.recommendedRelease(it) != null })
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun duplicateSourceUrlsAreRejectedBeforeFetchingButDistinctAddressesRemainSeparate() = runTest {
        val fixture = RepositoryFixture(pluginCatalog(emptyList()))
        try {
            fixture.initialize()
            fixture.repository.addSource("https://catalog.example.com/plugins.json", false)
            fixture.requests.clear()
            for (duplicate in listOf(CUSTOM_URL, "  $CUSTOM_URL  ", "https://CATALOG.EXAMPLE.COM:443/plugins.json")) {
                assertFailsWith<IllegalArgumentException> { fixture.repository.addSource(duplicate, false) }
            }
            assertTrue(fixture.requests.isEmpty())
            fixture.repository.addSource("https://catalog.example.com", false)
            fixture.requests.clear()
            assertFailsWith<IllegalArgumentException> { fixture.repository.addSource("https://catalog.example.com:443/", false) }
            assertTrue(fixture.requests.isEmpty())
            fixture.repository.addSource("https://catalog.example.com/collection.json", false)
            fixture.repository.addSource("https://catalog.example.com/plugins.json?channel=other", false)
            assertEquals(5, fixture.repository.state.value.subscriptions.size)
            assertEquals(5, fixture.repository.state.value.subscriptions.map { it.id }.distinct().size)
        } finally { fixture.transport.close() }
    }

    @Test
    fun concurrentAddsOfTheSameUrlRecheckIdentityBeforePublishing() = runTest {
        val fixture = RepositoryFixture(pluginCatalog(emptyList()))
        val fetching = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        var requests = 0
        var firstResult: Result<Unit>? = null
        var secondResult: Result<Unit>? = null
        try {
            fixture.initialize()
            fixture.beforeRequest = {
                requests++
                if (requests == 2) fetching.complete(Unit)
                resume.await()
            }
            val first = launch { firstResult = runCatching { fixture.repository.addSource(CUSTOM_URL, false) } }
            val second = launch { secondResult = runCatching { fixture.repository.addSource(CUSTOM_URL, false) } }
            fetching.await()
            resume.complete(Unit)
            first.join()
            second.join()
            val results = listOf(assertNotNull(firstResult), assertNotNull(secondResult))
            assertEquals(1, results.count { it.isSuccess })
            assertEquals(1, results.count { it.exceptionOrNull() is IllegalArgumentException })
            assertEquals(1, fixture.repository.state.value.subscriptions.count { it.url == CUSTOM_URL })
            assertEquals(fixture.repository.state.value.subscriptions, fixture.records.read().subscriptions)
        } finally { fixture.transport.close() }
    }

    @Test
    fun compactCustomSourcesKeepSeparateSubscriptionsAndStableMetadataAfterRestart() = runTest {
        val fixture = RepositoryFixture(pluginCatalog(emptyList()))
        fixture.customJson = compactCatalogJson().toString()
        val urls = listOf("https://catalog.example.com/my-plugins.json", "https://catalog.example.com/another-source")
        try {
            fixture.initialize()
            urls.forEach { fixture.repository.addSource(it, false) }
            val listings = fixture.repository.state.value.listings
            assertEquals(2, listings.map { it.key }.distinct().size)
            assertEquals(setOf("catalog"), listings.map { it.snapshot.catalog.id }.toSet())
            assertEquals(urls.toSet(), listings.map { it.snapshot.subscription.url }.toSet())
            val listing = listings.first()
            val release = assertNotNull(fixture.repository.recommendedRelease(listing))
            fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            val installation = fixture.repository.state.value.installed.single()
            val cached = fixture.records.read().cachedCatalogs
            listings.forEach {
                assertEquals(it.snapshot.catalog, PluginJson.decodeFromString<PluginCatalog>(cached.getValue(it.snapshot.subscription.id)))
            }

            val reopened = PluginCatalogRepository(fixture.records, fixture.preferences, fixture.transport, fixture.host)
            reopened.initialize()
            reopened.refresh()
            assertEquals(listOf(installation), reopened.state.value.installed)
            assertNull(reopened.installationBlockReason(installation))
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun changingTheManifestDoesNotSilentlyChangeAnApprovedInstallation() = runTest {
        val first = catalogRelease()
        val fixture = RepositoryFixture(pluginCatalog(emptyList()))
        fixture.customJson = compactCatalogJson(catalogPlugin(listOf(first))).toString()
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            val listing = fixture.repository.state.value.listings.single()
            val release = assertNotNull(fixture.repository.recommendedRelease(listing))
            fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            val changed = first.copy(manifestSha256 = "a".repeat(64))
            fixture.customJson = compactCatalogJson(catalogPlugin(listOf(changed))).toString()
            fixture.repository.refresh()
            val installation = fixture.repository.state.value.installed.single()
            assertEquals(release.manifestSha256, installation.release.manifestSha256)
            assertTrue(fixture.repository.installationBlockReason(installation).orEmpty().contains("metadata changed"))
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun historicalAutomaticSourceIsRemovedWithoutLosingInstallationsOrPluginData() = runTest {
        val legacyCatalog = pluginCatalog().copy(id = "evilo.official", name = "evilo Official")
        val plugin = legacyCatalog.plugins.single()
        val installation = InstalledPlugin("official", LEGACY_BUNDLED_URL, plugin, plugin.latestRelease,
            "2026-11-09T00:00:00Z", false, "d".repeat(64))
        val fixture = RepositoryFixture(pluginCatalog(emptyList()))
        try {
            fixture.records.write(CatalogWrite(
                subscriptions = listOf(CatalogSubscription("official", LEGACY_BUNDLED_URL, enabled = false)),
                cachedCatalogs = mapOf("official" to PluginJson.encodeToString(legacyCatalog)),
                installed = listOf(installation), updateFloors = mapOf("official:${plugin.id}" to 2L),
            ))
            fixture.writePluginValue(plugin.id, "retained")
            fixture.initialize(seedBundledCatalog = false)
            val state = fixture.repository.state.value
            val records = fixture.records.read()
            assertTrue(state.subscriptions.isEmpty())
            assertTrue(state.snapshots.isEmpty())
            assertEquals(listOf(installation), state.installed)
            assertEquals(state.installed, records.installed)
            assertTrue(records.updateFloors.isEmpty())
            assertTrue(records.cachedCatalogs.isEmpty())
            assertEquals("retained", fixture.readPluginValue(plugin.id))
            assertEquals(PluginBlockCode.SOURCE_MISSING, fixture.repository.installationBlock(installation)?.code)

            val reopened = PluginCatalogRepository(fixture.records, fixture.preferences, fixture.transport, fixture.host)
            reopened.initialize()
            reopened.refresh()
            assertEquals(listOf(installation), reopened.state.value.installed)
            assertTrue(reopened.state.value.subscriptions.isEmpty())
            assertTrue(fixture.requests.isEmpty())
            assertEquals("retained", fixture.readPluginValue(plugin.id))
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun updatedNsfwMetadataAppliesToExistingInstallationsUntilConsentIsEnabled() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            val listing = fixture.repository.state.value.listings.single()
            val release = listing.plugin.latestRelease
            fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            fixture.bundled = pluginCatalog(listOf(listing.plugin.copy(nsfw = true)))
            fixture.repository.refresh()
            val installation = fixture.repository.state.value.installed.single()
            assertTrue(fixture.repository.state.value.catalogPluginByKey.getValue(installation.key).nsfw)
            assertTrue(fixture.repository.installationBlockReason(installation).orEmpty().contains("NSFW"))
            fixture.repository.setShowNsfw(true)
            assertNull(fixture.repository.installationBlockReason(installation))
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun mandatoryFloorSurvivesRefreshAndRestartEvenWhenLatestNeedsANewerHost() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            val initial = fixture.repository.state.value.listings.single()
            val first = initial.plugin.latestRelease
            fixture.repository.recordInstallation(initial, first, initial.plugin.descriptor(first), "d".repeat(64))
            val second = catalogRelease(2).copy(minimumHostVersionCode = 2)
            fixture.bundled = pluginCatalog(listOf(catalogPlugin(listOf(first, second)).copy(forceUpdate = true)))
            fixture.repository.refresh()
            assertTrue(fixture.repository.installationBlockReason(fixture.repository.state.value.installed.single()).orEmpty().contains("mandatory"))
            assertNull(fixture.repository.recommendedRelease(fixture.repository.state.value.listings.single()))

            fixture.bundled = fixture.bundled.copy(plugins = fixture.bundled.plugins.map { it.copy(forceUpdate = false) })
            fixture.repository.refresh()
            val reopened = PluginCatalogRepository(fixture.records, fixture.preferences, fixture.transport, fixture.host)
            reopened.initialize()
            assertTrue(reopened.installationBlockReason(reopened.state.value.installed.single()).orEmpty().contains("mandatory"))
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun aBundledMandatoryFloorDoesNotBlockOtherSubscriptions() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            val custom = fixture.repository.state.value.listings.first { it.snapshot.subscription.id != BUNDLED_SOURCE_ID }
            val release = custom.plugin.latestRelease
            fixture.repository.recordInstallation(custom, release, custom.plugin.descriptor(release), "d".repeat(64))
            fixture.bundled = pluginCatalog(listOf(catalogPlugin(listOf(catalogRelease(), catalogRelease(2))).copy(forceUpdate = true)))
            fixture.repository.refresh()
            val bundled = fixture.repository.state.value.listings.first { it.snapshot.subscription.id == BUNDLED_SOURCE_ID }
            assertTrue(fixture.repository.releaseBlockReason(bundled, release).orEmpty().contains("mandatory"))
            assertNull(fixture.repository.installationBlockReason(fixture.repository.state.value.installed.single()))
            assertNotNull(fixture.repository.recommendedRelease(custom))
            fixture.repository.setSourceEnabled(BUNDLED_SOURCE_ID, false)
            assertNull(fixture.repository.installationBlockReason(fixture.repository.state.value.installed.single()))
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun aCustomMandatoryFloorDoesNotBlockTheBundledSource() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        fixture.custom = pluginCatalog(listOf(catalogPlugin(listOf(catalogRelease(), catalogRelease(2))).copy(forceUpdate = true)))
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            val bundled = fixture.repository.state.value.listings.first { it.snapshot.subscription.id == BUNDLED_SOURCE_ID }
            assertNull(fixture.repository.releaseBlockReason(bundled, bundled.plugin.latestRelease))
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun failedRefreshRetainsCachedCatalogAndReportsTheHttpFailure() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            fixture.repository.refresh()
            fixture.status = HttpStatusCode.ServiceUnavailable
            fixture.repository.refresh()
            val snapshot = fixture.repository.state.value.snapshots.single()
            assertEquals(fixture.bundled, snapshot.catalog)
            assertTrue(snapshot.fromCache)
            assertTrue(snapshot.error.orEmpty().contains("503"))
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun changedReleaseMetadataCannotBeInstalledUsingAStaleListing() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            val stale = fixture.repository.state.value.listings.single()
            val release = stale.plugin.latestRelease
            fixture.bundled = pluginCatalog(listOf(catalogPlugin(listOf(release.copy(sourceArchiveSha256 = "c".repeat(64))))))
            fixture.repository.refresh()
            assertFailsWith<IllegalArgumentException> {
                fixture.repository.recordInstallation(stale, release, stale.plugin.descriptor(release), "d".repeat(64))
            }
            assertTrue(fixture.repository.state.value.installed.isEmpty())
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun removingASubscriptionRemovesItsInstallationsButRetainsPluginData() = runTest {
        val fixture = RepositoryFixture(pluginCatalog(emptyList()))
        fixture.custom = pluginCatalog()
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            val listing = fixture.repository.state.value.listings.single()
            val release = listing.plugin.latestRelease
            fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            fixture.writePluginValue(listing.plugin.id, "retained")
            fixture.repository.removeSource(listing.snapshot.subscription.id)
            assertTrue(fixture.repository.state.value.installed.isEmpty())
            assertEquals("retained", fixture.readPluginValue(listing.plugin.id))
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun uninstallErasesSharedDataOnlyAfterTheLastInstallationOfThePublisherStorageKeyIsRemoved() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            fixture.repository.state.value.listings.forEach { listing ->
                val release = listing.plugin.latestRelease
                fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            }
            fixture.writePluginValue("test.plugin", "shared")
            val installed = fixture.repository.state.value.installed
            fixture.repository.uninstall(installed.first().key, eraseData = true)
            assertEquals("shared", fixture.readPluginValue("test.plugin"))
            fixture.repository.uninstall(installed.last().key, eraseData = true)
            assertNull(fixture.readPluginValue("test.plugin"))
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun uninstallErasesOnlyTheLastOwnerOfEachPublisherStorageKey() = runTest {
        val publisher = PluginSigningIdentity("publisher-test", "02".repeat(32))
        for (signing in listOf(null, publisher)) {
            val first = catalogRelease().copy(signing = signing, manifestSha256 = "d".repeat(64))
            val other = first.copy(signing = publisher.copy(publicKeyHex = "03".repeat(32)), manifestSha256 = "e".repeat(64))
            val fixture = RepositoryFixture(pluginCatalog(listOf(catalogPlugin(listOf(first)))))
            try {
                fixture.initialize()
                fixture.repository.addSource("https://catalog.example.com/mirror.json", false)
                fixture.custom = pluginCatalog(listOf(catalogPlugin(listOf(other))))
                fixture.repository.addSource(CUSTOM_URL, false)
                fixture.repository.state.value.listings.forEach { listing ->
                    val release = listing.plugin.latestRelease
                    fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), release.manifestSha256)
                }
                val originals = fixture.repository.state.value.installed
                val firstKey = storageKeyForTest(originals.first())
                val otherKey = storageKeyForTest(originals.last())
                fixture.writePluginValue("test.plugin", "shared", firstKey)
                fixture.writePluginValue("test.plugin", "independent", otherKey)
                fixture.repository.uninstall(originals.first().key, eraseData = true)
                assertEquals("shared", fixture.readPluginValue("test.plugin", firstKey))
                fixture.repository.uninstall(originals[1].key, eraseData = true)
                assertNull(fixture.readPluginValue("test.plugin", firstKey))
                assertEquals("independent", fixture.readPluginValue("test.plugin", otherKey))
                assertNull(fixture.repository.installationBlock(originals.last()))
                fixture.repository.uninstall(originals.last().key, eraseData = true)
                assertNull(fixture.readPluginValue("test.plugin", otherKey))
                assertTrue(fixture.records.read().pendingDataDeletes.isEmpty())
            } finally { fixture.transport.close() }
        }
    }

    @Test
    fun pendingPublisherDeletionBlocksOnlyThatStorageKeyAndRetriesWithoutErasingOtherPublishers() = runTest {
        val data = MemoryDataStore(EviloPreferences())
        var blockedKey: String? = null
        val preferences = EviloPreferencesRepository(object : DataStore<EviloPreferences> by data {
            override suspend fun updateData(transform: suspend (EviloPreferences) -> EviloPreferences): EviloPreferences {
                return data.updateData { current ->
                    val next = transform(current)
                    blockedKey?.let { key ->
                        check(next.pluginValues[key] == current.pluginValues[key]) { "Publisher data cannot be erased." }
                    }
                    next
                }
            }
        })
        val first = catalogRelease().copy(signing = PluginSigningIdentity("publisher-test", "02".repeat(32)), manifestSha256 = "d".repeat(64))
        val other = first.copy(signing = first.signing!!.copy(publicKeyHex = "03".repeat(32)), manifestSha256 = "e".repeat(64))
        val fixture = RepositoryFixture(pluginCatalog(listOf(catalogPlugin(listOf(first)))), preferences = preferences)
        fixture.custom = pluginCatalog(listOf(catalogPlugin(listOf(other))))
        try {
            fixture.initialize()
            val listing = fixture.repository.state.value.listings.single()
            fixture.repository.recordInstallation(listing, first, listing.plugin.descriptor(first), first.manifestSha256)
            val original = fixture.repository.state.value.installed.single()
            val firstKey = storageKeyForTest(original)
            fixture.writePluginValue("test.plugin", "removed", firstKey)
            blockedKey = firstKey
            assertFailsWith<IllegalStateException> { fixture.repository.uninstall(original.key, eraseData = true) }
            assertEquals(setOf(firstKey), fixture.records.read().pendingDataDeletes)
            assertFailsWith<IllegalStateException> { fixture.repository.prepareInstallation(listing.plugin.id, first) }
            assertFailsWith<IllegalArgumentException> {
                fixture.repository.recordInstallation(listing, first, listing.plugin.descriptor(first), first.manifestSha256)
            }
            fixture.repository.addSource(CUSTOM_URL, false)
            val independent = fixture.repository.state.value.listings.last()
            fixture.repository.prepareInstallation(independent.plugin.id, other)
            assertEquals(setOf(firstKey), fixture.records.read().pendingDataDeletes)
            fixture.repository.recordInstallation(independent, other, independent.plugin.descriptor(other), other.manifestSha256)
            val retained = fixture.repository.state.value.installed.single()
            val otherKey = storageKeyForTest(retained)
            fixture.writePluginValue("test.plugin", "retained", otherKey)
            blockedKey = null
            val reopened = PluginCatalogRepository(fixture.records, preferences, fixture.transport, fixture.host)
            reopened.initialize()
            assertEquals(listOf(retained), reopened.state.value.installed)
            assertTrue(fixture.records.read().pendingDataDeletes.isEmpty())
            assertNull(fixture.readPluginValue("test.plugin", firstKey))
            assertEquals("retained", fixture.readPluginValue("test.plugin", otherKey))
            assertNull(reopened.installationBlock(retained))
        } finally { fixture.transport.close() }
    }

    @Test
    fun failedPluginDataDeletionIsRetriedOnTheNextStartup() = runTest {
        val data = MemoryDataStore(EviloPreferences())
        var failWrites = false
        val preferences = EviloPreferencesRepository(object : DataStore<EviloPreferences> by data {
            override suspend fun updateData(transform: suspend (EviloPreferences) -> EviloPreferences): EviloPreferences {
                check(!failWrites) { "Preferences cannot be written." }
                return data.updateData(transform)
            }
        })
        val fixture = RepositoryFixture(pluginCatalog(), preferences = preferences)
        try {
            fixture.initialize()
            val listing = fixture.repository.state.value.listings.single()
            val release = listing.plugin.latestRelease
            fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
            fixture.writePluginValue(listing.plugin.id, "removed")
            failWrites = true
            assertFailsWith<IllegalStateException> { fixture.repository.uninstall(listing.key, eraseData = true) }
            assertTrue(fixture.repository.state.value.installed.isEmpty())
            assertEquals(setOf(listing.plugin.id), fixture.records.read().pendingDataDeletes)
            assertEquals("removed", fixture.readPluginValue(listing.plugin.id))
            failWrites = false
            val reopened = PluginCatalogRepository(fixture.records, preferences, fixture.transport, fixture.host)
            reopened.initialize()
            assertTrue(fixture.records.read().pendingDataDeletes.isEmpty())
            assertTrue(reopened.state.value.installed.isEmpty())
            assertNull(fixture.readPluginValue(listing.plugin.id))
        } finally {
            fixture.transport.close()
        }
    }

    @Test
    fun completedChecksRetainDistinctRequestIdsForSuccessAndFailure() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            val source = fixture.repository.state.value.subscriptions.last()
            val initial = fixture.repository.state.value.sourceChecks[source.id]?.requestId ?: 0
            fixture.repository.refresh(source.id)
            val success = assertNotNull(fixture.repository.state.value.sourceChecks[source.id])
            assertEquals(initial + 1, success.requestId)
            assertFalse(success.running)
            fixture.statusByUrl = mapOf(CUSTOM_URL to HttpStatusCode.ServiceUnavailable)
            fixture.repository.refresh(source.id)
            val failure = assertNotNull(fixture.repository.state.value.sourceChecks[source.id])
            assertEquals(initial + 2, failure.requestId)
            assertFalse(failure.running)
            assertTrue(failure.error.orEmpty().contains("503"))
            assertEquals(success.lastSuccessAt, failure.lastSuccessAt)
        } finally { fixture.transport.close() }
    }

    @Test
    fun singleSourceChecksLeaveOtherSourcesAndTheirCheckTimesUnchanged() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            val source = fixture.repository.state.value.subscriptions.last()
            val bundledCheck = fixture.repository.state.value.sourceChecks[BUNDLED_SOURCE_ID]
            val bundledSnapshot = fixture.repository.state.value.snapshots.first { it.subscription.id == BUNDLED_SOURCE_ID }
            fixture.requests.clear()
            fixture.repository.refresh(source.id)
            assertEquals(listOf(CUSTOM_URL), fixture.requests)
            assertEquals(bundledCheck, fixture.repository.state.value.sourceChecks[BUNDLED_SOURCE_ID])
            assertEquals(bundledSnapshot, fixture.repository.state.value.snapshots.first { it.subscription.id == BUNDLED_SOURCE_ID })
            assertNotNull(fixture.repository.state.value.sourceChecks[source.id]?.lastSuccessAt)
        } finally { fixture.transport.close() }
    }

    @Test
    fun aFailedSourceKeepsItsCacheWithoutMarkingOtherChecksAsFailed() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            val customId = fixture.repository.state.value.subscriptions.last().id
            val lastSuccess = fixture.repository.state.value.sourceChecks[customId]?.lastSuccessAt
            fixture.statusByUrl = mapOf(CUSTOM_URL to HttpStatusCode.ServiceUnavailable)
            fixture.repository.refresh()
            assertNull(fixture.repository.state.value.sourceChecks[BUNDLED_SOURCE_ID]?.error)
            assertNotNull(fixture.repository.state.value.sourceChecks[BUNDLED_SOURCE_ID]?.lastSuccessAt)
            val failed = assertNotNull(fixture.repository.state.value.sourceChecks[customId])
            assertTrue(failed.error.orEmpty().contains("503"))
            assertTrue(failed.usingCache)
            assertEquals(lastSuccess, failed.lastSuccessAt)
            assertEquals(fixture.custom, fixture.repository.state.value.snapshots.first { it.subscription.id == customId }.catalog)
        } finally { fixture.transport.close() }
    }

    @Test
    fun aSourceWithoutCachedMetadataStillHasAnIndependentFailureResult() = runTest {
        val fixture = RepositoryFixture(pluginCatalog(emptyList()))
        try {
            fixture.records.write(CatalogWrite(subscriptions = listOf(CatalogSubscription("custom.empty", CUSTOM_URL))))
            fixture.initialize()
            fixture.statusByUrl = mapOf(CUSTOM_URL to HttpStatusCode.ServiceUnavailable)
            fixture.repository.refresh("custom.empty")
            assertTrue(fixture.repository.state.value.snapshots.none { it.subscription.id == "custom.empty" })
            assertTrue(fixture.repository.state.value.sourceChecks["custom.empty"]?.error.orEmpty().contains("503"))
            assertFalse(fixture.repository.state.value.sourceChecks["custom.empty"]?.usingCache == true)
            assertNull(fixture.repository.state.value.sourceChecks["custom.empty"]?.lastSuccessAt)
        } finally { fixture.transport.close() }
    }

    @Test
    fun disablingADuplicateDefaultPinsItsKeyAndRetainsRecordsAndData() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            installAll(fixture)
            fixture.writePluginValue("test.plugin", "retained")
            val original = fixture.repository.state.value.installed
            val bundled = original.first { it.sourceId == BUNDLED_SOURCE_ID }
            fixture.repository.setSourceEnabled(BUNDLED_SOURCE_ID, false)
            assertEquals(original, fixture.records.read().installed)
            assertEquals(bundled.key, fixture.repository.state.value.preferredInstallations["test.plugin"])
            assertEquals(PluginBlockCode.SOURCE_DISABLED, fixture.repository.installationBlock(bundled)?.code)
            assertEquals("retained", fixture.readPluginValue("test.plugin"))
            fixture.requests.clear()
            fixture.repository.refresh()
            assertEquals(listOf(CUSTOM_URL), fixture.requests)
            fixture.repository.setSourceEnabled(BUNDLED_SOURCE_ID, true)
            assertEquals(original, fixture.repository.state.value.installed)
        } finally { fixture.transport.close() }
    }

    @Test
    fun removingTheChosenSourceRetainsItsPreferenceUntilTheLastCopyIsUninstalled() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            installAll(fixture)
            val chosen = fixture.repository.state.value.installed.last()
            fixture.repository.selectPreferredInstallation(chosen.key)
            fixture.writePluginValue(chosen.plugin.id, "retained")
            fixture.repository.removeSource(chosen.sourceId)
            assertEquals(chosen.key, fixture.repository.state.value.preferredInstallations[chosen.plugin.id])
            assertEquals("retained", fixture.readPluginValue(chosen.plugin.id))
            val remaining = fixture.repository.state.value.installed.single()
            fixture.repository.uninstall(remaining.key, eraseData = true)
            assertTrue(fixture.repository.state.value.preferredInstallations.isEmpty())
            assertNull(fixture.readPluginValue(chosen.plugin.id))
        } finally { fixture.transport.close() }
    }

    @Test
    fun updatingAnImplicitDefaultCannotMoveItToAnotherSourcesOlderRecord() = runTest {
        val plugin = catalogPlugin(listOf(catalogRelease(), catalogRelease(2)))
        val fixture = RepositoryFixture(pluginCatalog(listOf(plugin)))
        val custom = CatalogSubscription("custom.test", CUSTOM_URL)
        val first = InstalledPlugin(BUNDLED_SOURCE_ID, DEFAULT_BUNDLED_CATALOG_URL, plugin, plugin.availableVersions.first(),
            "2026-11-09T00:00:00Z", false, "d".repeat(64))
        val second = first.copy(sourceId = custom.id, sourceUrl = CUSTOM_URL, installedAt = "2026-11-10T00:00:00Z")
        try {
            fixture.records.write(CatalogWrite(subscriptions = listOf(custom),
                cachedCatalogs = mapOf(custom.id to PluginJson.encodeToString(fixture.bundled)), installed = listOf(first, second)))
            fixture.initialize()
            assertTrue(fixture.repository.state.value.preferredInstallations.isEmpty())
            val listing = fixture.repository.state.value.listings.first { it.key == first.key }
            fixture.repository.recordInstallation(listing, plugin.latestRelease, plugin.descriptor(plugin.latestRelease), "d".repeat(64))
            assertEquals(first.key, fixture.repository.state.value.preferredInstallations[plugin.id])
            assertEquals(first.key, fixture.preferences.currentSettings().preferredInstallations[plugin.id])
            assertEquals(second, fixture.repository.state.value.installed.first { it.key == second.key })
            assertEquals(plugin.latestRelease, fixture.repository.state.value.installed.first { it.key == first.key }.release)
        } finally { fixture.transport.close() }
    }

    @Test
    fun aDisabledInstalledNsfwCopyDoesNotLowerAnotherSourcesClassification() = runTest {
        val fixture = RepositoryFixture(pluginCatalog())
        try {
            fixture.initialize()
            fixture.repository.addSource(CUSTOM_URL, false)
            installAll(fixture)
            val custom = fixture.repository.state.value.subscriptions.last()
            fixture.custom = fixture.custom.copy(plugins = fixture.custom.plugins.map { it.copy(nsfw = true) })
            fixture.repository.refresh(custom.id)
            fixture.repository.setSourceEnabled(custom.id, false)
            val bundled = fixture.repository.state.value.installed.first { it.sourceId == BUNDLED_SOURCE_ID }
            assertEquals(PluginBlockCode.NSFW_HIDDEN, fixture.repository.installationBlock(bundled)?.code)
            fixture.repository.setShowNsfw(true)
            assertNull(fixture.repository.installationBlock(bundled))
        } finally { fixture.transport.close() }
    }

    private fun storageKeyForTest(installation: InstalledPlugin): String = installation.release.signing?.let {
        "publisher:${it.fingerprint()}:${installation.plugin.id}"
    } ?: installation.plugin.id

    private suspend fun installAll(fixture: RepositoryFixture) {
        fixture.repository.state.value.listings.forEach { listing ->
            val release = listing.plugin.latestRelease
            fixture.repository.recordInstallation(listing, release, listing.plugin.descriptor(release), "d".repeat(64))
        }
    }

    internal class RepositoryFixture(
        var bundled: PluginCatalog,
        val records: PluginCatalogStore = MemoryPluginCatalogStore(),
        val preferences: EviloPreferencesRepository = EviloPreferencesRepository(MemoryDataStore(EviloPreferences())),
        val host: HostDescriptor = HostDescriptor("1.0.0", 1, capabilities = setOf(HOST_MEDIA_CAPABILITY)),
    ) {
        var custom: PluginCatalog = bundled
        var customJson: String? = null
        var status = HttpStatusCode.OK
        var statusByUrl: Map<String, HttpStatusCode> = emptyMap()
        var beforeRequest: suspend (String) -> Unit = {}
        val requests = mutableListOf<String>()
        val transport = BoundedHttpTransport(HttpClient(MockEngine { request ->
            val url = request.url.toString()
            requests += url
            beforeRequest(url)
            val json = when {
                request.url.toString() == DEFAULT_BUNDLED_CATALOG_URL -> PluginJson.encodeToString(bundled)
                request.url.host == "catalog.example.com" -> customJson ?: PluginJson.encodeToString(custom)
                else -> error("Unexpected test request: ${request.url}")
            }
            respond(json, statusByUrl[url] ?: status)
        }) { followRedirects = false },
            // `runTest` drives a virtual clock, so the watchdog would fire before the engine resumes.
            requestTimeoutMillis = 0)
        val repository = PluginCatalogRepository(records, preferences, transport, host)
        suspend fun initialize(seedBundledCatalog: Boolean = true) {
            // An explicit fixture URL cannot be mistaken for the historical default.
            val stored = records.read()
            if (seedBundledCatalog && stored.subscriptions.none { it.id == BUNDLED_SOURCE_ID || it.id == "official" }) {
                records.write(CatalogWrite(
                    subscriptions = listOf(CatalogSubscription(BUNDLED_SOURCE_ID, DEFAULT_BUNDLED_CATALOG_URL)) + stored.subscriptions,
                    cachedCatalogs = mapOf(BUNDLED_SOURCE_ID to PluginJson.encodeToString(bundled)),
                ))
            }
            repository.initialize()
        }
        suspend fun writePluginValue(pluginId: String, value: String, storageKey: String = pluginId) {
            val session = preferences.pluginSession(pluginId, storageKey)
            session.transaction { session.write("plugin.$pluginId", "setting", value) }
        }
        suspend fun readPluginValue(pluginId: String, storageKey: String = pluginId): String? {
            val session = preferences.pluginSession(pluginId, storageKey)
            return session.transaction { session.read("plugin.$pluginId", "setting") }
        }
    }

    private class ControlledCatalogStore : PluginCatalogStore {
        private val delegate = MemoryPluginCatalogStore()
        var failWrites = false
        var writeGate: CompletableDeferred<Unit>? = null
        override suspend fun read(): CatalogRecords = delegate.read()
        override suspend fun write(change: CatalogWrite) {
            check(!failWrites) { "Catalog records cannot be written." }
            writeGate?.await()
            delegate.write(change)
        }
    }

    private companion object {
        const val DEFAULT_BUNDLED_CATALOG_URL = "https://catalog.example.com/test-fixture.json"
        const val CUSTOM_URL = "https://catalog.example.com/plugins.json"
        const val LEGACY_BUNDLED_URL =
            "https://raw.githubusercontent.com/evilo-dev/evilo/main/plugin-repository/official.json"
    }
}
