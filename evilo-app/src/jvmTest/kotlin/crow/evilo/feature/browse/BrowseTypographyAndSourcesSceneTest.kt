package crow.evilo.feature.browse

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.model.MediaKind
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.plugin.catalog.CatalogListing
import crow.evilo.plugin.catalog.CatalogPlugin
import crow.evilo.plugin.catalog.CatalogSnapshot
import crow.evilo.plugin.catalog.CatalogSubscription
import crow.evilo.plugin.catalog.InstalledPlugin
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class BrowseTypographyAndSourcesSceneTest {
    @Test
    fun browseSectionHeadShowsScopeCountAndManageSourcesAction() = runTest {
        val fixture = Fixture(this)
        val intents = mutableListOf<PluginHomeIntent>()
        var state by mutableStateOf(fixture.browseState)
        val scene = fixture.scene {
            PluginHomeScreen(state, fixture.images, HOST) { intent ->
                intents += intent
                when (intent) {
                    PluginHomeIntent.ShowBrowseSources -> state = state.copy(overlay = HomeOverlay.BrowseSources)
                    is PluginHomeIntent.DismissExpectedOverlay ->
                        if (state.overlay == intent.expected) state = state.copy(overlay = null)
                    else -> Unit
                }
            }
        }
        try {
            fixture.settle(scene)
            assertTrue(scene.hasText("Installed plugins"))
            assertTrue(scene.hasText("2"), "The installed count is presented as a badge.")
            assertTrue(scene.hasText("Current type: Manga"))
            assertTrue(scene.hasText("All sources"), "The source filter is a labeled pill beside search.")
            assertTrue(scene.nodes().none { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Manage sources" } == true
            }, "The section head stays clean; source management lives in the filter dialog and More menu.")
            val filter = scene.nodes().first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "All sources" } == true
            }
            fixture.tap(scene, filter)
            fixture.settle(scene, frames = 8)
            val manage = scene.nodes().first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Manage sources" } == true
            }
            fixture.tap(scene, manage)
            assertEquals(
                listOf(PluginHomeIntent.ShowBrowseSources,
                    PluginHomeIntent.DismissExpectedOverlay(HomeOverlay.BrowseSources), PluginHomeIntent.ShowSources),
                intents.filter { it !is PluginHomeIntent.SetSearchLabels },
            )
            fixture.close()
        } finally {
            scene.close()
        }
    }

    @Test
    fun installedGroupsShowSourceNameAndSeparateInstalledSubtitle() = runTest {
        val fixture = Fixture(this)
        val scene = fixture.scene { InstalledPluginsScreen(fixture.installedState, fixture.images, {}) }
        try {
            fixture.settle(scene)
            assertTrue(scene.hasText("CopyManga plugins"))
            assertTrue(scene.hasText("2 installed"))
            assertFalse(scene.hasText("CopyManga plugins · 已安装 2 个"))
            assertFalse(scene.hasText("CopyManga plugins | 2 installed"))
            assertTrue(scene.hasText("Another Manga Plugin"))
            fixture.close()
        } finally {
            scene.close()
        }
    }

    @Test
    fun installedPageTitleSubtitleAndRemovedCrossLinkMakePageIdentityClear() = runTest {
        val fixture = Fixture(this)
        val installed = fixture.scene { PluginHomeScreen(fixture.installedState, fixture.images, HOST, {}) }
        val sources = fixture.scene { PluginHomeScreen(fixture.sourcesState, fixture.images, HOST, {}) }
        try {
            fixture.settle(installed)
            assertTrue(installed.hasText("Installed Plugins"))
            assertTrue(installed.hasText("All types"))
            assertTrue(installed.nodes().none { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Plugin Sources" } == true
            }, "The installed page must not hide a cross-link to sources in the app bar.")

            fixture.settle(sources)
            assertTrue(sources.hasText("Plugin Sources"))
            assertTrue(sources.hasText("Subscriptions and sources"))
            fixture.close()
        } finally {
            installed.close()
            sources.close()
        }
    }

    @Test
    fun capsuleMenuScrimFadesInWithoutGrayingPageControls() = runTest {
        val fixture = Fixture(this)
        var state by mutableStateOf(fixture.browseState)
        val scene = fixture.scene { PluginHomeScreen(state, fixture.images, HOST, {}) }
        try {
            fixture.settle(scene)
            val search = scene.nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null }.boundsInRoot
            val points = buildList {
                var y = (search.top + 10f).toInt()
                while (y <= (search.bottom - 10f).toInt()) {
                    var x = (search.left + 12f).toInt()
                    while (x <= (search.right - 12f).toInt()) { add(IntOffset(x, y)); x += 10 }
                    y += 8
                }
            }
            val before = fixture.sample(scene, points)
            state = state.copy(overlay = HomeOverlay.More)
            val first = fixture.sample(scene, points)
            assertEquals(before, first, "Opening the menu must not gray page controls before the scrim fades in.")
            fixture.advance(scene, 112)
            val mid = fixture.sample(scene, points)
            assertNotEquals(before, mid, "The page scrim fades in instead of snapping.")
            fixture.advance(scene, 600)
            val settled = fixture.sample(scene, points)
            assertNotEquals(mid, settled, "The scrim finishes easing over the component duration.")
            assertTrue(settled.sumOf { it.luminance().toDouble() } < before.sumOf { it.luminance().toDouble() },
                "The dim scrim darkens the page behind the popup.")
        } finally {
            scene.close()
            fixture.close()
        }
    }

    @Test
    fun rootBrowseMovesGlobalSearchToAppBarAndHidesFilmKind() = runTest {
        val fixture = Fixture(this)
        val intents = mutableListOf<PluginHomeIntent>()
        val scene = fixture.scene { PluginHomeScreen(fixture.browseState, fixture.images, HOST) { intents += it } }
        val kinds = fixture.scene { PluginHomeScreen(fixture.browseState.copy(overlay = HomeOverlay.ContentKinds), fixture.images, HOST, {}) }
        try {
            fixture.settle(scene)
            val globalSearch = scene.nodes().first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Search all plugins" } == true
            }
            assertEquals(1, scene.nodes().count { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Search all plugins" } == true
            }, "Global search is an app-bar action, not a duplicate icon beside the search field.")
            fixture.tap(scene, globalSearch)
            assertTrue(PluginHomeIntent.ShowGlobalSearch(MediaKind.MANGA) in intents)

            fixture.settle(kinds, frames = 18)
            assertTrue(kinds.hasText("Manga"))
            assertTrue(kinds.hasText("Novels"))
            assertTrue(kinds.hasText("Anime"))
            assertFalse(kinds.hasText("Film & TV"), "Film/TV is no longer selectable.")
            fixture.close()
        } finally {
            scene.close()
            kinds.close()
        }
    }

    @Test
    fun moreMenuProvidesAnExplicitPluginSourcesEntry() = runTest {
        val fixture = Fixture(this)
        val intents = mutableListOf<PluginHomeIntent>()
        val state = fixture.browseState.copy(overlay = HomeOverlay.More)
        val scene = fixture.scene { PluginHomeScreen(state, fixture.images, HOST) { intents += it } }
        try {
            fixture.settle(scene, frames = 18)
            val nodes = scene.nodes()
            assertTrue(nodes.any { it.hasText("Installed Plugins") })
            val sources = nodes.first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Plugin Sources" } == true
            }
            fixture.tap(scene, sources)
            assertTrue(PluginHomeIntent.SelectMore(HomeMoreDestination.SOURCES) in intents)
            fixture.close()
        } finally {
            scene.close()
        }
    }

    private class Fixture(private val scope: TestScope) {
        private val transport = BoundedHttpTransport(
            HttpClient(MockEngine { error("No HTTP in this scene.") }) { followRedirects = false }, requestTimeoutMillis = 0,
        )
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        private val toasts = EviloToastState()
        val browseState: PluginHomeState
        val installedState: PluginHomeState
        val sourcesState: PluginHomeState

        init {
            val sourceId = "copymanga"
            val subscription = CatalogSubscription(sourceId, "https://catalog.copymanga.example/plugins.json")
            val release = PluginRelease(
                version = "1.0.0", versionCode = 1, kinds = setOf(MediaKind.MANGA), languages = listOf("zh"),
                manifestUrl = "https://plugins.example.com/1/manifest.wlm",
                sourceUrl = "https://code.example.com/tree/1", sourceRevision = "a".repeat(40),
                sourceArchiveUrl = "https://plugins.example.com/1/sources.zip", sourceArchiveSha256 = "b".repeat(64),
                publishedAt = "2026-11-09T00:00:00Z",
            )
            fun plugin(id: String, name: String) = CatalogPlugin(
                id, name, listOf(PluginAuthor("Fixture Author")), false, listOf("zh"), setOf(MediaKind.MANGA), false,
                "Fixture description.", "https://code.example.com/plugin", "", "1.0.0",
                "2026-11-08T00:00:00Z", "2026-11-09T00:00:00Z", availableVersions = listOf(release),
            )
            val catalog = PluginCatalog(PLUGIN_CATALOG_SCHEMA_VERSION, sourceId, "CopyManga plugins", "",
                "2026-11-09T00:00:00Z", emptyList())
            val snapshot = CatalogSnapshot(subscription, catalog)
            fun entry(id: String, name: String): PluginEntry {
                val p = plugin(id, name)
                val installation = InstalledPlugin(sourceId, subscription.url, p, release, "2026-11-09T00:00:00Z", false)
                return PluginEntry("$sourceId:$id", CatalogListing(snapshot, p), installation,
                    listOf(PluginReleaseChoice(release, null)), release, null)
            }
            val entries = listOf(entry("p1", "CopyManga"), entry("p2", "Another Manga Plugin")).associateBy { it.key }
            val catalogState = PluginRepositoryState(
                subscriptions = listOf(subscription), snapshots = listOf(snapshot),
                installed = entries.values.map { checkNotNull(it.installation) },
            )
            browseState = PluginHomeState(catalog = catalogState, entries = entries,
                browse = projectBrowse(catalogState, entries))
            installedState = browseState.copy(pages = listOf(HomePage.InstalledPlugins))
            sourcesState = browseState.copy(pages = listOf(HomePage.Sources))
        }

        fun scene(content: @androidx.compose.runtime.Composable () -> Unit): ImageComposeScene =
            ImageComposeScene(420, 800, coroutineContext = scope.backgroundScope.coroutineContext) {
                EviloTheme(darkTheme = false) {
                    CompositionLocalProvider(LocalEviloToastState provides toasts) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
                    }
                }
            }

        fun settle(scene: ImageComposeScene, frames: Int = 14) {
            repeat(frames) {
                scope.runCurrent()
                scene.render(scope.testScheduler.currentTime * 1_000_000L).close()
                scope.advanceTimeBy(24)
                scope.runCurrent()
            }
        }

        fun tap(scene: ImageComposeScene, node: SemanticsNode) {
            val center = node.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, center)
            scope.advanceTimeBy(16)
            scope.runCurrent()
            scene.render(scope.testScheduler.currentTime * 1_000_000L).close()
            scene.sendPointerEvent(PointerEventType.Release, center)
            scope.runCurrent()
        }

        fun sample(scene: ImageComposeScene, points: List<IntOffset>): List<Color> {
            scope.runCurrent()
            return scene.render(scope.testScheduler.currentTime * 1_000_000L).use { image ->
                val pixels = image.toComposeImageBitmap().toPixelMap()
                points.map { pixels[it.x, it.y] }
            }
        }

        fun advance(scene: ImageComposeScene, elapsedMs: Long) {
            var remaining = elapsedMs
            while (remaining > 0L) {
                val chunk = minOf(16L, remaining)
                scope.advanceTimeBy(chunk)
                scope.runCurrent()
                scene.render(scope.testScheduler.currentTime * 1_000_000L).close()
                scope.runCurrent()
                remaining -= chunk
            }
        }

        fun close() {
            transport.close()
            images.close()
        }
    }

    private fun ImageComposeScene.nodes(): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun SemanticsNode.hasText(text: String): Boolean =
        config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true

    private fun ImageComposeScene.hasText(text: String): Boolean = nodes().any { it.hasText(text) }

    private companion object {
        val HOST = HostDescriptor("1.0.0", 1, capabilities = emptySet())
    }
}
