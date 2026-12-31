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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntOffset
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.model.MediaKind
import crow.evilo.network.ktor.BoundedHttpTransport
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
import crow.evilo.search.SearchHistory
import crow.evilo.search.SearchHistoryScope
import crow.evilo.search.SearchHistoryStore
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloSearchHistory
import crow.evilo.ui.LocalEviloToastState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class SourceCatalogMotionSceneTest {
    @Test
    fun filterSwitchKeepsHeaderMountedAndAnimatesControlAndCatalog() = runTest {
        for (width in listOf(390, 820)) {
            val fixture = Fixture(this, width = width, installedCount = 2)
            try {
                fixture.settle()
                val allPlugins = fixture.scene.node(Role.RadioButton, "All plugins").boundsInRoot
                val installed = fixture.scene.node(Role.RadioButton, "Installed").boundsInRoot
                val delta = fixture.scene.nodeText("Delta Novel").boundsInRoot
                val search = fixture.scene.nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null }.boundsInRoot
                assertTrue(allPlugins.width > 48f && installed.width > 48f, "Radio nodes must cover whole segments.")
                assertTrue(allPlugins.right <= installed.left + 1f)

                val segmentY = installed.center.y.roundToInt()
                val leftPoint = IntOffset((allPlugins.left + 8f).roundToInt(), segmentY)
                val rightPoint = IntOffset((installed.left + 8f).roundToInt(), segmentY)
                val deltaPoint = IntOffset(delta.center.x.roundToInt(), delta.center.y.roundToInt())
                val headerPoints = gridPoints(search)

                val before = fixture.capture(headerPoints, listOf(leftPoint, rightPoint, deltaPoint))

                fixture.tap(fixture.scene.node(Role.RadioButton, "Installed"))
                val mid = fixture.stepAndCapture(112, headerPoints, listOf(leftPoint, rightPoint, deltaPoint))
                assertEquals(before.header, mid.header,
                    "Switching the filter must not crossfade or recreate the search field at width=$width.")
                assertNotEquals(before.points[0], mid.points[0], "Left segment color must interpolate.")
                assertNotEquals(before.points[1], mid.points[1], "Right segment color must interpolate.")
                assertNotEquals(before.points[2], mid.points[2], "Removed entries must fade rather than vanish on the next frame.")

                val settled = fixture.stepAndCapture(600, headerPoints, listOf(leftPoint, rightPoint, deltaPoint))
                assertEquals(before.header, settled.header,
                    "The search header must stay stable once the filter settles at width=$width.")
                assertNotEquals(mid.points[0], settled.points[0], "Left segment color must finish animating.")
                assertNotEquals(mid.points[1], settled.points[1], "Right segment color must finish animating.")
                assertNotEquals(mid.points[2], settled.points[2], "Removed entries must finish fading.")
                assertEquals(settled.background, settled.points[2], "Removed entries must leave no residue.")

                fixture.settle()
                assertTrue(fixture.scene.hasText("Filtered results"), "The result section head must reveal after filtering.")
                assertTrue(fixture.scene.hasText("2"), "The result section head must show the matching count.")
                assertTrue(fixture.scene.hasText("Clear filters"))
                assertTrue(fixture.scene.hasText("Alpha Reader"))
                assertFalse(fixture.scene.hasText("Delta Novel"), "Non-installed entries must unmount after the filter settles.")
            } finally {
                fixture.close()
            }
        }
    }

    @Test
    fun emptyFilterRevealsTheEmptyStateAndClearFiltersRestoresTheCatalog() = runTest {
        val fixture = Fixture(this, width = 820, installedCount = 0)
        try {
            fixture.settle()
            assertTrue(fixture.scene.hasText("Delta Novel"))
            val search = fixture.scene.nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null }.boundsInRoot
            val headerPoints = gridPoints(search)
            val before = fixture.capture(headerPoints, emptyList())

            fixture.tap(fixture.scene.node(Role.RadioButton, "Installed"))
            val mid = fixture.stepAndCapture(112, headerPoints, emptyList())
            assertEquals(before.header, mid.header, "The empty-state swap must not crossfade the search field.")
            fixture.settle()
            assertTrue(fixture.scene.hasText("No plugins in this source for the current filters"))
            assertFalse(fixture.scene.hasText("Delta Novel"))

            val clear = fixture.scene.nodes().first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Clear filters" } == true
            }
            fixture.tap(clear)
            fixture.settle()
            assertTrue(fixture.scene.hasText("Delta Novel"), "Clearing filters must restore the catalog.")
            assertTrue(fixture.scene.hasText("Hidden NSFW plugins: 1"))
            assertFalse(fixture.scene.hasText("No plugins in this source for the current filters"))
        } finally {
            fixture.close()
        }
    }

    @Test
    fun searchHistoryStaysBelowFiltersHidesForQueriesAndClearingAnimatesLayout() = runTest {
        val fixture = Fixture(this, width = 390, installedCount = 2)
        try {
            fixture.settle()
            assertTrue(fixture.scene.hasText("Search history"), "Empty queries show recent searches below the filter.")
            val filterBefore = fixture.scene.node(Role.RadioButton, "All plugins").boundsInRoot
            val historyTitle = fixture.scene.nodeText("Search history").boundsInRoot
            val noticeBefore = fixture.scene.nodeText("Hidden NSFW plugins: 1").boundsInRoot
            assertTrue(filterBefore.bottom <= historyTitle.top, "Search history sits below the All/Installed filter.")
            assertTrue(historyTitle.bottom <= noticeBefore.top)

            fixture.tap(fixture.scene.nodeText("Alpha"))
            fixture.settle()
            assertFalse(fixture.scene.hasText("Search history"), "Typing or picking a query hides search history.")
            assertTrue(fixture.scene.hasText("Search results"))
            assertTrue(fixture.scene.hasText("1"))
            assertTrue(fixture.scene.hasText("Clear filters"))
            assertTrue(fixture.scene.hasText("Alpha Reader"))
            assertTrue(fixture.scene.hasText("v1.0.0"), "The version belongs beneath the plugin name.")
            assertTrue(fixture.scene.hasText("Scene fixture description."))
            assertFalse(fixture.scene.hasText("Installed version: 1.0.0"))
            assertFalse(fixture.scene.hasText("Delta Novel"))
            val filter = fixture.scene.node(Role.RadioButton, "All plugins").boundsInRoot
            val notice = fixture.scene.nodeText("Hidden NSFW plugins: 1").boundsInRoot
            val resultTitle = fixture.scene.nodeText("Search results").boundsInRoot
            val card = fixture.scene.nodeText("Alpha Reader").boundsInRoot
            assertEquals(filterBefore.top, filter.top, 0.5f)
            assertTrue(notice.top < noticeBefore.top, "Collapsed history pulls the notice up smoothly.")
            assertTrue(filter.top < notice.top && notice.top < resultTitle.top && resultTitle.top < card.top,
                "Controls, notice, result section head, and cards keep a clear top-to-bottom order.")

            val clear = fixture.scene.nodes().first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Clear search" } == true
            }
            fixture.tap(clear)
            fixture.advance(112)
            val midNoticeTop = fixture.scene.nodeText("Hidden NSFW plugins: 1").boundsInRoot.top
            fixture.settle()
            assertTrue(fixture.scene.hasText("Search history"), "Clearing restores recent searches below the filter.")
            assertTrue(fixture.scene.hasText("Alpha Reader"))
            assertTrue(fixture.scene.hasText("Delta Novel"))
            assertFalse(fixture.scene.hasText("Search results"))
            assertEquals(filterBefore.top, fixture.scene.node(Role.RadioButton, "All plugins").boundsInRoot.top, 0.5f)
            val settledNoticeTop = fixture.scene.nodeText("Hidden NSFW plugins: 1").boundsInRoot.top
            assertEquals(noticeBefore.top, settledNoticeTop, 0.5f)
            assertTrue(midNoticeTop > notice.top && midNoticeTop < settledNoticeTop,
                "Clearing reaches the previous layout through an intermediate animated position instead of jumping.")
        } finally {
            fixture.close()
        }
    }

    private data class Samples(val header: List<Color>, val points: List<Color>, val background: Color)

    private class Fixture(
        private val scope: TestScope,
        width: Int,
        installedCount: Int,
    ) {
        private val sourceId = "demo"
        private val historyRepository = EviloPreferencesRepository(MemoryDataStore(EviloPreferences(
            searchHistories = listOf(SearchHistory(SearchHistoryScope.SourceCatalog(sourceId),
                listOf("Alpha", "Beta", "Gamma", "Delta", "Epsilon", "Zeta", "Eta", "Theta"))))))
        private val history = SearchHistoryStore(historyRepository, scope.backgroundScope).also { store ->
            scope.backgroundScope.launch { store.initialize() }
        }
        private val subscription = CatalogSubscription(sourceId, "https://plugins.example.com/catalog.json")
        private val release = PluginRelease(
            version = "1.0.0", versionCode = 1, kinds = setOf(MediaKind.MANGA), languages = listOf("en"),
            manifestUrl = "https://plugins.example.com/1/manifest.wlm",
            sourceUrl = "https://code.example.com/tree/1", sourceRevision = "a".repeat(40),
            sourceArchiveUrl = "https://plugins.example.com/1/sources.zip", sourceArchiveSha256 = "b".repeat(64),
            publishedAt = "2026-11-09T00:00:00Z",
        )
        private val snapshot = CatalogSnapshot(
            subscription,
            PluginCatalog(PLUGIN_CATALOG_SCHEMA_VERSION, sourceId, "Demo Source", "", "2026-11-09T00:00:00Z", emptyList()),
        )
        private val transport = BoundedHttpTransport(
            HttpClient(MockEngine { error("The catalog scene must not use HTTP.") }) { followRedirects = false },
            requestTimeoutMillis = 0,
        )
        private val images = EviloImages(PlatformContext.INSTANCE, transport)
        private val toasts = EviloToastState()
        private val backgroundPoint = IntOffset(width - 8, 740)
        private var state by mutableStateOf(
            PluginHomeState(
                catalog = PluginRepositoryState(
                    subscriptions = listOf(subscription), snapshots = listOf(snapshot), showNsfw = false,
                ),
                entries = entries(installedCount),
            ),
        )
        val scene = ImageComposeScene(width, 760, coroutineContext = scope.backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CompositionLocalProvider(LocalEviloToastState provides toasts, LocalEviloSearchHistory provides history) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SourceCatalogScreen(state, sourceId, images) { intent ->
                            when (intent) {
                                is PluginHomeIntent.FilterSource ->
                                    state = state.copy(sourceFilters = state.sourceFilters + (intent.id to intent.filter))
                                is PluginHomeIntent.SearchSource ->
                                    state = state.copy(sourceQueries = state.sourceQueries + (intent.id to intent.query))
                                else -> Unit
                            }
                        }
                    }
                }
            }
        }

        private fun entries(installedCount: Int): Map<String, PluginEntry> {
            val installedIds = when {
                installedCount >= 2 -> setOf("p1", "p2")
                installedCount == 1 -> setOf("p1")
                else -> emptySet()
            }
            val definitions = listOf(
                Triple("p1", "Alpha Reader", "p1" in installedIds),
                Triple("p2", "Beta Manga", "p2" in installedIds),
                Triple("p3", "Gamma Video", false),
                Triple("p4", "Delta Novel", false),
                Triple("p5", "Hidden Title", false),
            )
            return definitions.associate { (id, name, installed) ->
                val plugin = CatalogPlugin(
                    id = id, name = name, authors = listOf(PluginAuthor("Fixture Author")), overseas = false,
                    languages = listOf("en"), kinds = setOf(MediaKind.MANGA), nsfw = id == "p5",
                    description = "Scene fixture description.", sourceUrl = "https://code.example.com/plugin",
                    iconUrl = "", version = "1.0.0", createdAt = "2026-11-08T00:00:00Z",
                    updatedAt = "2026-11-09T00:00:00Z", availableVersions = listOf(release),
                )
                val listing = CatalogListing(snapshot, plugin)
                val installation = if (installed) InstalledPlugin(
                    sourceId, subscription.url, plugin, release, "2026-11-09T00:00:00Z", allowHttp = false,
                ) else null
                val entry = PluginEntry(
                    key = "$sourceId:$id", listing = listing, installation = installation,
                    releases = listOf(PluginReleaseChoice(release, null)), recommended = release,
                    openBlockReason = null,
                )
                entry.key to entry
            }
        }

        fun tap(node: SemanticsNode) {
            val center = node.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, center)
            scope.advanceTimeBy(16)
            scope.runCurrent()
            scene.render(scope.testScheduler.currentTime * 1_000_000L).close()
            scene.sendPointerEvent(PointerEventType.Release, center)
            scope.runCurrent()
        }

        fun advance(elapsedMs: Long) {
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

        fun settle(frames: Int = 30) {
            repeat(frames) {
                scope.runCurrent()
                scene.render(scope.testScheduler.currentTime * 1_000_000L).close()
                scope.advanceTimeBy(16)
                scope.runCurrent()
            }
        }

        /** Advances after the release frame and renders every 16ms up to the requested elapsed time. */
        fun stepAndCapture(elapsedMs: Long, headerPoints: List<IntOffset>, points: List<IntOffset>): Samples {
            var remaining = elapsedMs
            while (remaining > 0L) {
                val chunk = minOf(16L, remaining)
                scope.advanceTimeBy(chunk)
                scope.runCurrent()
                scene.render(scope.testScheduler.currentTime * 1_000_000L).close()
                scope.runCurrent()
                remaining -= chunk
            }
            return capture(headerPoints, points)
        }

        fun capture(headerPoints: List<IntOffset>, points: List<IntOffset>): Samples {
            scope.runCurrent()
            return scene.render(scope.testScheduler.currentTime * 1_000_000L).use { image ->
                val pixels = image.toComposeImageBitmap().toPixelMap()
                Samples(
                    header = headerPoints.map { pixels[it.x, it.y] },
                    points = points.map { pixels[it.x, it.y] },
                    background = pixels[backgroundPoint.x, backgroundPoint.y],
                )
            }
        }

        fun close() {
            scene.close()
            images.close()
            transport.close()
        }
    }

    private fun gridPoints(searchField: Rect): List<IntOffset> = buildList {
        var y = (searchField.top + 8f).roundToInt()
        val bottom = (searchField.bottom - 8f).roundToInt()
        while (y <= bottom) {
            var x = (searchField.left + 14f).roundToInt()
            val right = (searchField.right - 14f).roundToInt()
            while (x <= right) {
                add(IntOffset(x, y))
                x += 6
            }
            y += 6
        }
    }

    private fun ImageComposeScene.nodes(): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun ImageComposeScene.node(role: Role, label: String): SemanticsNode = nodes().first { node ->
        node.config.getOrNull(SemanticsProperties.Role) == role &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    }

    private fun ImageComposeScene.nodeText(text: String): SemanticsNode = nodes().first { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun ImageComposeScene.hasText(text: String): Boolean = nodes().any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }
}
