@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.browse

import crow.evilo.app.AppPluginController
import crow.evilo.app.PluginSessionConnector
import crow.evilo.app.TestPluginSession
import crow.evilo.plugin.api.PluginJson
import crow.evilo.plugin.catalog.CatalogParser
import crow.evilo.plugin.catalog.PluginCatalog
import crow.evilo.plugin.catalog.PluginCatalogRepositoryTest.RepositoryFixture
import crow.evilo.plugin.catalog.PluginSigningIdentity
import crow.evilo.plugin.catalog.catalogPlugin
import crow.evilo.plugin.catalog.descriptor
import crow.evilo.plugin.catalog.pluginCatalog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PluginUpdatesStoreTest {
    @Test
    fun catalogParserExtractsReleaseNotesWithoutChangingPluginReleaseEquality() {
        val base = catalogPlugin()
        val v1 = base.latestRelease.copy(version = "1.0.0", versionCode = 1L)
        val v2 = base.latestRelease.copy(version = "1.1.0", versionCode = 2L)
        val rawCatalog = pluginCatalog(listOf(base.copy(version = v2.version, availableVersions = listOf(v1, v2))))
        val root = PluginJson.encodeToJsonElement(PluginCatalog.serializer(), rawCatalog).jsonObject
        val pluginJson = root.getValue("plugins").jsonArray.single().jsonObject
        val versions = pluginJson.getValue("availableVersions").jsonArray.mapIndexed { idx, elem ->
            val obj = elem.jsonObject
            if (idx == 0) JsonObject(obj + ("notes" to JsonPrimitive("Initial release.")))
            else JsonObject(obj + ("changelog" to JsonPrimitive("Fixed chapter pagination.")))
        }
        val editedPlugin = JsonObject(pluginJson + ("availableVersions" to JsonArray(versions)))
        val editedRoot = JsonObject(root + ("plugins" to JsonArray(listOf(editedPlugin))))

        val parsed = CatalogParser().parse(editedRoot.toString(), allowHttp = false)
        val plugin = parsed.plugins.single()
        assertEquals("Initial release.", plugin.notesFor(1L))
        assertEquals("Fixed chapter pagination.", plugin.notesFor(2L))
        // PluginRelease itself remains equal to the original release (no metadata-changed false positive).
        assertEquals(v1, plugin.availableVersions[0])
        assertEquals(v2, plugin.availableVersions[1])
    }

    @Test
    fun batchUpdatesRequireThirdPartyApprovalBlockPublisherChangesAndUpdateApprovedReleases() = runTest {
        val base = catalogPlugin()
        val v1Official = base.latestRelease.copy(version = "1.0.0", versionCode = 1L, manifestSha256 = "1".repeat(64))
        val v2Official = base.latestRelease.copy(version = "1.1.0", versionCode = 2L, manifestSha256 = "2".repeat(64))

        val thirdPartySigner = PluginSigningIdentity("publisher-third-party", "02".repeat(32))
        val rotatedSigner = PluginSigningIdentity("publisher-rotated", "03".repeat(32))
        val v1Third = base.latestRelease.copy(version = "1.0.0", versionCode = 1L, signing = thirdPartySigner, manifestSha256 = "3".repeat(64))
        val v2Third = base.latestRelease.copy(version = "2.0.0", versionCode = 2L, signing = thirdPartySigner, manifestSha256 = "4".repeat(64))

        val v1Rotated = base.latestRelease.copy(version = "1.0.0", versionCode = 1L, signing = thirdPartySigner, manifestSha256 = "5".repeat(64))
        val v2Rotated = base.latestRelease.copy(version = "2.0.0", versionCode = 2L, signing = rotatedSigner, manifestSha256 = "6".repeat(64))

        val officialPlugin = base.copy(id = "official.plugin", name = "Official", version = v1Official.version, availableVersions = listOf(v1Official))
        val thirdPlugin = base.copy(id = "third.plugin", name = "ThirdParty", version = v1Third.version, availableVersions = listOf(v1Third))
        val rotatedPlugin = base.copy(id = "rotated.plugin", name = "Rotated", version = v1Rotated.version, availableVersions = listOf(v1Rotated))

        val fixture = RepositoryFixture(pluginCatalog(listOf(officialPlugin, thirdPlugin, rotatedPlugin)))
        try {
            fixture.initialize()
            fixture.repository.state.value.listings.forEach { listing ->
                val rel = listing.plugin.latestRelease
                fixture.repository.recordInstallation(listing, rel, listing.plugin.descriptor(rel), rel.manifestSha256 ?: "d".repeat(64))
            }

            // Publish v2 releases in the catalog.
            fixture.bundled = pluginCatalog(
                listOf(
                    officialPlugin.copy(
                        version = v2Official.version,
                        availableVersions = listOf(v1Official, v2Official),
                        releaseNotes = mapOf(2L to "Official v2 changelog"),
                    ),
                    thirdPlugin.copy(version = v2Third.version, availableVersions = listOf(v1Third, v2Third)),
                    rotatedPlugin.copy(version = v2Rotated.version, availableVersions = listOf(v1Rotated, v2Rotated)),
                ),
            )
            fixture.repository.refresh()

            val controller = AppPluginController(
                fixture.repository,
                PluginSessionConnector { plugin, release, _, _ ->
                    TestPluginSession(plugin.descriptor(release), verifiedManifestSha256 = release.manifestSha256 ?: "d".repeat(64))
                },
                this,
            )
            val updatesStore = PluginUpdatesStore(fixture.repository, controller, this)
            try {
                val state = updatesStore.state.first { it.candidates.size == 3 }
                val byId = state.candidates.associateBy { it.installation.plugin.id }

                val off = byId.getValue("official.plugin")
                val third = byId.getValue("third.plugin")
                val rot = byId.getValue("rotated.plugin")

                assertEquals("Official v2 changelog", off.releaseNotes)
                assertTrue(state.isApprovable(off))
                assertFalse(state.isApprovable(third))
                assertTrue(rot.publisherChanged)
                assertFalse(state.isApprovable(rot))

                // Trying to approve a publisher-changed release is ignored.
                updatesStore.setThirdPartyApproval(rot.installationKey, rot.recommended.versionCode, true)
                assertFalse(updatesStore.state.value.isApprovable(rot))

                // Explicitly approve the third-party v2 release.
                updatesStore.setThirdPartyApproval(third.installationKey, third.recommended.versionCode, true)
                assertTrue(updatesStore.state.value.isApprovable(third))

                // Run batch update: official + approved third-party succeed; rotated stays excluded.
                updatesStore.updateAllApproved()
                updatesStore.awaitIdle()

                val progress = updatesStore.state.value.progress
                assertFalse(progress.running)
                assertEquals(2, progress.succeeded)
                assertTrue(progress.failed.isEmpty())

                val installedVersions = fixture.repository.state.value.installed.associate { it.plugin.id to it.release.versionCode }
                assertEquals(2L, installedVersions["official.plugin"])
                assertEquals(2L, installedVersions["third.plugin"])
                assertEquals(1L, installedVersions["rotated.plugin"])

                // Dismissing completed progress clears the summary banner cleanly.
                updatesStore.dismissProgress()
                assertEquals(PluginBatchUpdateProgress(), updatesStore.state.value.progress)
            } finally {
                updatesStore.close()
                controller.close()
            }
        } finally {
            fixture.transport.close()
        }
    }
}
