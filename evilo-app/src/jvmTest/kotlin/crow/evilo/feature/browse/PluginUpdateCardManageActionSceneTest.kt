package crow.evilo.feature.browse

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import crow.evilo.model.MediaKind
import crow.evilo.plugin.catalog.CatalogListing
import crow.evilo.plugin.catalog.CatalogPlugin
import crow.evilo.plugin.catalog.CatalogSnapshot
import crow.evilo.plugin.catalog.CatalogSubscription
import crow.evilo.plugin.catalog.InstalledPlugin
import crow.evilo.plugin.catalog.PLUGIN_CATALOG_SCHEMA_VERSION
import crow.evilo.plugin.catalog.PluginAuthor
import crow.evilo.plugin.catalog.PluginBlock
import crow.evilo.plugin.catalog.PluginBlockCode
import crow.evilo.plugin.catalog.PluginCatalog
import crow.evilo.plugin.catalog.PluginRelease
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class PluginUpdateCardManageActionSceneTest {
    @Test
    fun blockedUpdateManageActionMeets48dpWithoutOverlappingTitleAndFiresOnce() = runTest {
        val sourceId = "demo"
        val installedRelease = PluginRelease(
            version = "1.0.0", versionCode = 1, kinds = setOf(MediaKind.MANGA), languages = listOf("en"),
            manifestUrl = "https://plugins.example.invalid/1/manifest.wlm",
            sourceUrl = "https://code.example.invalid/tree/1", sourceRevision = "a".repeat(40),
            sourceArchiveUrl = "https://plugins.example.invalid/1/sources.zip", sourceArchiveSha256 = "b".repeat(64),
            publishedAt = "2026-11-09T00:00:00Z",
        )
        val nextRelease = installedRelease.copy(version = "2.0.0", versionCode = 2,
            publishedAt = "2026-11-10T00:00:00Z")
        val subscription = CatalogSubscription(sourceId, "https://plugins.example.invalid/catalog.json")
        val longName = "Demo Plugin With A Very Long Name That Must Truncate"
        val plugin = CatalogPlugin(
            id = "demo.plugin", name = longName, authors = listOf(PluginAuthor("Fixture Author")),
            overseas = false, languages = listOf("en"), kinds = setOf(MediaKind.MANGA), nsfw = false,
            description = "Blocked update fixture.", sourceUrl = "https://code.example.invalid/plugin",
            iconUrl = "", version = "1.0.0", createdAt = "2026-11-08T00:00:00Z",
            updatedAt = "2026-11-10T00:00:00Z", availableVersions = listOf(installedRelease, nextRelease),
        )
        val snapshot = CatalogSnapshot(subscription,
            PluginCatalog(PLUGIN_CATALOG_SCHEMA_VERSION, sourceId, "Demo Source", "", "2026-11-10T00:00:00Z", listOf(plugin)))
        val installation = InstalledPlugin(sourceId, subscription.url, plugin, installedRelease,
            "2026-11-09T00:00:00Z", allowHttp = false)
        val candidate = PluginUpdateCandidate(
            installationKey = installation.key,
            pluginName = longName,
            sourceName = "Demo Source",
            installation = installation,
            listing = CatalogListing(snapshot, plugin),
            recommended = nextRelease,
            fromVersion = "1.0.0",
            toVersion = "2.0.0",
            publishedAt = nextRelease.publishedAt,
            releaseNotes = null,
            officialSigner = true,
            signerFingerprint = null,
            block = PluginBlock(PluginBlockCode.PUBLISHER_CHANGED, "Publisher changed."),
        )
        var manages = 0
        val scene = ImageComposeScene(360, 400, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    PluginUpdateCard(
                        candidate = candidate,
                        approvedThirdParty = false,
                        failureMessage = null,
                        enabled = true,
                        modifier = Modifier.padding(16.dp),
                        onToggleThirdPartyApproval = {},
                        onReviewUpdate = {},
                        onManage = { manages++ },
                    )
                }
            }
        }
        try {
            settle(scene)
            val manage = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Installed Plugins" } == true
            }
            val bounds = manage.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Manage needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Manage outside 360dp: $bounds")
            val title = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == longName } == true
            }
            assertTrue(title.boundsInRoot.right <= bounds.left + 0.5f,
                "Plugin title must not overlap Manage: ${title.boundsInRoot} vs $bounds")
            capture(scene, "plugin-update-manage-360")
            manage.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, manages, "Manage must fire once.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun updateActionMeets48dpWithoutOverlappingTitleAndFiresOnce() = runTest {
        val sourceId = "demo"
        val installedRelease = PluginRelease(
            version = "1.0.0", versionCode = 1, kinds = setOf(MediaKind.MANGA), languages = listOf("en"),
            manifestUrl = "https://plugins.example.invalid/1/manifest.wlm",
            sourceUrl = "https://code.example.invalid/tree/1", sourceRevision = "a".repeat(40),
            sourceArchiveUrl = "https://plugins.example.invalid/1/sources.zip", sourceArchiveSha256 = "b".repeat(64),
            publishedAt = "2026-11-09T00:00:00Z",
        )
        val nextRelease = installedRelease.copy(version = "2.0.0", versionCode = 2,
            publishedAt = "2026-11-10T00:00:00Z")
        val subscription = CatalogSubscription(sourceId, "https://plugins.example.invalid/catalog.json")
        val longName = "Demo Plugin With A Very Long Name That Must Truncate"
        val plugin = CatalogPlugin(
            id = "demo.plugin", name = longName, authors = listOf(PluginAuthor("Fixture Author")),
            overseas = false, languages = listOf("en"), kinds = setOf(MediaKind.MANGA), nsfw = false,
            description = "Update fixture.", sourceUrl = "https://code.example.invalid/plugin",
            iconUrl = "", version = "1.0.0", createdAt = "2026-11-08T00:00:00Z",
            updatedAt = "2026-11-10T00:00:00Z", availableVersions = listOf(installedRelease, nextRelease),
        )
        val snapshot = CatalogSnapshot(subscription,
            PluginCatalog(PLUGIN_CATALOG_SCHEMA_VERSION, sourceId, "Demo Source", "", "2026-11-10T00:00:00Z", listOf(plugin)))
        val installation = InstalledPlugin(sourceId, subscription.url, plugin, installedRelease,
            "2026-11-09T00:00:00Z", allowHttp = false)
        val candidate = PluginUpdateCandidate(
            installationKey = installation.key,
            pluginName = longName,
            sourceName = "Demo Source",
            installation = installation,
            listing = CatalogListing(snapshot, plugin),
            recommended = nextRelease,
            fromVersion = "1.0.0",
            toVersion = "2.0.0",
            publishedAt = nextRelease.publishedAt,
            releaseNotes = null,
            officialSigner = true,
            signerFingerprint = null,
            block = null,
        )
        var reviews = 0
        val scene = ImageComposeScene(360, 400, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    PluginUpdateCard(
                        candidate = candidate,
                        approvedThirdParty = false,
                        failureMessage = null,
                        enabled = true,
                        modifier = Modifier.padding(16.dp),
                        onToggleThirdPartyApproval = {},
                        onReviewUpdate = { reviews++ },
                        onManage = {},
                    )
                }
            }
        }
        try {
            settle(scene)
            val update = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Update" } == true
            }
            val bounds = update.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Update needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Update outside 360dp: $bounds")
            val title = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == longName } == true
            }
            assertTrue(title.boundsInRoot.right <= bounds.left + 0.5f,
                "Plugin title must not overlap Update: ${title.boundsInRoot} vs $bounds")
            capture(scene, "plugin-update-update-360")
            update.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, reviews, "Update must fire once.")
        } finally {
            scene.close()
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        val list = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            list += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return list
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(10) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(32)
        }
    }

    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data ->
                File(directory, "$name.png").writeBytes(data.bytes)
            }
        }
    }
}
