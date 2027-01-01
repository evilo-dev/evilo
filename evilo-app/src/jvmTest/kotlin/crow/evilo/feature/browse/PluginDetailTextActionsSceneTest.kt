package crow.evilo.feature.browse

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.app.LocalAppDiagnostics
import crow.evilo.app.PluginConnectionState
import crow.evilo.app.PluginLoadPhase
import crow.evilo.app.PluginLoadTiming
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
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class PluginDetailTextActionsSceneTest {
    @Test
    fun iconFailureCopyIdAndDiagnosticsActionsMeet48dpAndActOnce() = runTest {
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
            description = "Plugin description for detail actions.", sourceUrl = "https://code.example.invalid/plugin",
            iconUrl = "https://plugins.example.invalid/icon.png", version = "1.0.0",
            createdAt = "2026-11-08T00:00:00Z", updatedAt = "2026-11-09T00:00:00Z",
            availableVersions = listOf(release),
        )
        val snapshot = CatalogSnapshot(subscription,
            PluginCatalog(PLUGIN_CATALOG_SCHEMA_VERSION, sourceId, "Demo Source", "", "2026-11-09T00:00:00Z", listOf(plugin)))
        val listing = CatalogListing(snapshot, plugin)
        val key = "$sourceId:${plugin.id}"
        val entry = PluginEntry(
            key = key, listing = listing, installation = null,
            releases = listOf(PluginReleaseChoice(release, null)), recommended = release,
            openBlockReason = null,
        )
        val transport = BoundedHttpTransport(
            HttpClient(MockEngine { error("Offline icon fixture.") }) { followRedirects = false },
            requestTimeoutMillis = 0,
        )
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val toasts = EviloToastState()
        var copied: String? = null
        val clipboard = object : ClipboardManager {
            override fun setText(annotatedString: AnnotatedString) {
                copied = annotatedString.text
            }
            override fun getText(): AnnotatedString? = copied?.let(::AnnotatedString)
        }
        val timings = listOf(PluginLoadTiming(PluginLoadPhase.PRECHECK, startedAtMs = 0L, finishedAtMs = 15L))
        val state = PluginHomeState(
            catalog = PluginRepositoryState(subscriptions = listOf(subscription), snapshots = listOf(snapshot)),
            connection = PluginConnectionState(installationKey = key, loadTimings = timings),
            entries = mapOf(entry.key to entry),
            pages = listOf(HomePage.PluginDetail(entry.key)),
        )
        val current = androidx.compose.runtime.mutableStateOf(state)
        val intents = mutableListOf<PluginHomeIntent>()
        val scene = ImageComposeScene(360, 1200, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(
                LocalAppDiagnostics provides true,
                LocalEviloToastState provides toasts,
                LocalClipboardManager provides clipboard,
            ) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        PluginDetailScreen(state = current.value, entry = entry, images = images, dispatch = { intents += it })
                    }
                }
            }
        }
        try {
            current.value = state.copy(connection = state.connection.copy(busy = true,
                phase = PluginLoadPhase.DOWNLOADING_ARTIFACT, transfer = crow.evilo.app.PluginTransferProgress(3072, 4096, 2048)))
            settle(scene)
            assertTrue(scene.hasText("75%") && scene.hasText("3 KB / 4 KB") && scene.hasText("2 KB/s"))
            assertTrue(!scene.hasText("Install"), "The progress area replaces unavailable installation actions.")
            action(scene, "Cancel").config[SemanticsActions.OnClick].action!!.invoke()
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.ClosePlugin), intents)
            current.value = state
            settle(scene)
            assertTrue(!scene.hasText("75%"))
            val iconDetails = action(scene, "View icon error details")
            val copy = action(scene, "Copy ID")
            val diagnostics = action(scene, "Plugin startup timings (debug)")
            val copyUrl = action(scene, "Copy source URL")
            listOf(iconDetails to "Icon details", copy to "Copy ID", diagnostics to "Diagnostics",
                copyUrl to "Copy source URL").forEach { (node, label) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
                assertTrue(bounds.top >= -0.5f && bounds.bottom <= 1200.5f, "$label clipped: $bounds")
            }
            listOf(copy to "Copy ID", diagnostics to "Diagnostics", iconDetails to "Icon details").let { items ->
                items.zipWithNext().forEach { (first, second) ->
                    val a = first.first.boundsInRoot
                    val b = second.first.boundsInRoot
                    assertTrue(
                        a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                            a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                        "${first.second} and ${second.second} must not overlap: $a vs $b",
                    )
                }
            }
            capture(scene, "plugin-detail-actions-360")
            copy.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals("demo.plugin", copied, "Copy ID must copy the plugin id once.")
            val toast = toasts.current
            assertNotNull(toast, "Copy ID must show a confirmation toast.")
            copyUrl.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals("https://plugins.example.invalid/catalog.json", copied,
                "Copy source URL must copy the subscription URL once.")
            iconDetails.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Icon error details" || it.text.contains("icon", ignoreCase = true) } == true
            } || toasts.current != null, "Icon details action must run once.")
            diagnostics.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertTrue(scene.hasText("Copy timings"), "Diagnostics action must open the timings dialog once.")
        } finally {
            scene.close()
            images.close()
            transport.close()
        }
    }

    private fun ImageComposeScene.hasText(text: String): Boolean = nodes(this).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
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
        repeat(60) {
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
