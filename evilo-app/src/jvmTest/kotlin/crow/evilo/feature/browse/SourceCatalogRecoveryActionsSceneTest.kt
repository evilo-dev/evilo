package crow.evilo.feature.browse

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.model.MediaKind
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.plugin.catalog.CatalogListing
import crow.evilo.plugin.catalog.CatalogPlugin
import crow.evilo.plugin.catalog.CatalogSnapshot
import crow.evilo.plugin.catalog.CatalogSubscription
import crow.evilo.plugin.catalog.PLUGIN_CATALOG_SCHEMA_VERSION
import crow.evilo.plugin.catalog.PluginAuthor
import crow.evilo.plugin.catalog.PluginCatalog
import crow.evilo.plugin.catalog.PluginRelease
import crow.evilo.plugin.catalog.PluginRepositoryState
import crow.evilo.plugin.catalog.SourceCheckState
import crow.evilo.ui.EviloTheme
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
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
class SourceCatalogRecoveryActionsSceneTest {
    @Test
    fun retryRefreshAndEnableActionsMeet48dpAndDispatchOnce() = runTest {
        val sourceId = "demo"
        val release = PluginRelease(
            version = "1.0.0", versionCode = 1, kinds = setOf(MediaKind.MANGA), languages = listOf("en"),
            manifestUrl = "https://plugins.example.invalid/1/manifest.wlm",
            sourceUrl = "https://code.example.invalid/tree/1", sourceRevision = "a".repeat(40),
            sourceArchiveUrl = "https://plugins.example.invalid/1/sources.zip", sourceArchiveSha256 = "b".repeat(64),
            publishedAt = "2026-11-09T00:00:00Z",
        )
        val subscription = CatalogSubscription(sourceId, "https://plugins.example.invalid/catalog.json")
        val plugin = CatalogPlugin(
            id = "demo.plugin", name = "Demo Plugin", authors = listOf(PluginAuthor("Fixture Author")),
            overseas = false, languages = listOf("en"), kinds = setOf(MediaKind.MANGA), nsfw = false,
            description = "Source catalog fixture.", sourceUrl = "https://code.example.invalid/plugin",
            iconUrl = "", version = "1.0.0", createdAt = "2026-11-08T00:00:00Z",
            updatedAt = "2026-11-09T00:00:00Z", availableVersions = listOf(release),
        )
        val snapshot = CatalogSnapshot(subscription,
            PluginCatalog(PLUGIN_CATALOG_SCHEMA_VERSION, sourceId, "Demo Source", "", "2026-11-09T00:00:00Z", listOf(plugin)))
        val entry = PluginEntry(
            key = "$sourceId:${plugin.id}",
            listing = CatalogListing(snapshot, plugin),
            installation = null,
            releases = listOf(PluginReleaseChoice(release, null)),
            recommended = release,
            openBlockReason = null,
        )
        val errorState = PluginHomeState(
            catalog = PluginRepositoryState(
                subscriptions = listOf(subscription),
                snapshots = listOf(snapshot),
                sourceChecks = mapOf(sourceId to SourceCheckState(error = "Offline catalog fixture")),
            ),
            entries = mapOf(entry.key to entry),
        )
        val emptyState = PluginHomeState(
            catalog = PluginRepositoryState(subscriptions = listOf(subscription)),
            entries = emptyMap(),
        )
        val disabledState = PluginHomeState(
            catalog = PluginRepositoryState(subscriptions = listOf(subscription.copy(enabled = false))),
            entries = emptyMap(),
        )
        val transport = BoundedHttpTransport(
            HttpClient(MockEngine { error("Offline source catalog fixture.") }) { followRedirects = false },
            requestTimeoutMillis = 0,
        )
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        var state by mutableStateOf(errorState)
        val intents = mutableListOf<PluginHomeIntent>()
        val scene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SourceCatalogScreen(state = state, id = sourceId, images = images, dispatch = { intents += it })
                }
            }
        }
        try {
            settle(scene)
            val retry = action(scene, "Retry")
            val retryBounds = retry.boundsInRoot
            assertTrue(retryBounds.height >= 47.5f, "Retry needs a 48dp touch target: $retryBounds")
            assertTrue(retryBounds.left >= -0.5f && retryBounds.right <= 360.5f, "Retry outside 360dp: $retryBounds")
            assertTrue(retryBounds.top >= -0.5f && retryBounds.bottom <= 800.5f, "Retry clipped: $retryBounds")
            capture(scene, "source-catalog-retry-360")
            retry.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.RefreshSource(sourceId)), intents, "Retry must dispatch RefreshSource once.")

            state = emptyState
            settle(scene)
            val refresh = action(scene, "Refresh")
            val refreshBounds = refresh.boundsInRoot
            assertTrue(refreshBounds.height >= 47.5f, "Refresh needs a 48dp touch target: $refreshBounds")
            assertTrue(refreshBounds.left >= -0.5f && refreshBounds.right <= 360.5f, "Refresh outside 360dp: $refreshBounds")
            assertTrue(refreshBounds.top >= -0.5f && refreshBounds.bottom <= 800.5f, "Refresh clipped: $refreshBounds")
            capture(scene, "source-catalog-refresh-360")
            refresh.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(2, intents.size, "Refresh must dispatch RefreshSource once.")
            assertEquals(PluginHomeIntent.RefreshSource(sourceId), intents.last())

            state = disabledState
            settle(scene)
            val enable = action(scene, "Enable source")
            val enableBounds = enable.boundsInRoot
            assertTrue(enableBounds.height >= 47.5f, "Enable source needs a 48dp touch target: $enableBounds")
            assertTrue(enableBounds.left >= -0.5f && enableBounds.right <= 360.5f, "Enable source outside 360dp: $enableBounds")
            assertTrue(enableBounds.top >= -0.5f && enableBounds.bottom <= 800.5f, "Enable source clipped: $enableBounds")
            capture(scene, "source-catalog-enable-360")
            enable.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(3, intents.size, "Enable source must dispatch once.")
            assertEquals(PluginHomeIntent.EnableSource(sourceId, true), intents.last())
        } finally {
            scene.close()
            images.close()
            transport.close()
        }
    }

    private fun action(scene: ImageComposeScene, label: String): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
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
        repeat(30) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(24)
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
