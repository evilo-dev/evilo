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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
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
import crow.evilo.search.SearchHistory
import crow.evilo.search.SearchHistoryScope
import crow.evilo.search.SearchHistoryStore
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.ui.LocalEviloSearchHistory
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import java.io.File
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
import org.jetbrains.skia.EncodedImageFormat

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
            val title = scene.nodes().first { it.hasText("Installed plugins") }.boundsInRoot
            val heading = scene.nodes().first { it.config.getOrNull(SemanticsProperties.Heading) != null &&
                it.boundsInRoot.contains(title.center) }.boundsInRoot
            assertTrue(title.left - heading.left >= 24f, "The soft heading needs room for its leading icon")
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
    fun loadedHistorySitsBelowTheFieldAndSourceControlEvenWithOneLongLine() = runTest {
        for ((width, scale) in listOf(360 to 1f, 320 to 1.5f)) {
            val fixture = Fixture(this)
            val term = "https://example.invalid/" + "catalog".repeat(17)
            val history = SearchHistoryStore(EviloPreferencesRepository(MemoryDataStore(EviloPreferences(
                searchHistories = listOf(SearchHistory(SearchHistoryScope.Browse, listOf(term, "mountain"))),
            ))), backgroundScope)
            val intents = mutableListOf<PluginHomeIntent>()
            val scene = fixture.scene(width = width, height = 900) {
                CompositionLocalProvider(LocalEviloSearchHistory provides history, LocalDensity provides Density(1f, scale)) {
                    PluginHomeScreen(fixture.browseState, fixture.images, HOST) { intents += it }
                }
            }
            try {
                fixture.settle(scene)
                history.initialize()
                fixture.settle(scene, frames = 40)
                val input = scene.nodes().single { it.config.getOrNull(SemanticsActions.SetText) != null }
                val sources = if (width == 360) scene.nodes().single {
                    it.hasText("All sources") && it.config.getOrNull(SemanticsActions.OnClick) != null
                } else control(scene, "Filter by source").also {
                    assertEquals("All sources", it.config.getOrNull(SemanticsProperties.StateDescription))
                }
                val heading = scene.nodes().first { it.hasText("Search history") }
                val clear = control(scene, "Clear history")
                val pick = scene.nodes().first { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Search for $term" }
                val remove = control(scene, "Remove $term from history")
                val toolsBottom = maxOf(input.boundsInRoot.bottom, sources.boundsInRoot.bottom)
                val headingBottom = maxOf(heading.boundsInRoot.bottom, clear.boundsInRoot.bottom)
                assertTrue(input.boundsInRoot.right <= sources.boundsInRoot.left)
                assertTrue(minOf(heading.boundsInRoot.top, clear.boundsInRoot.top) >= toolsBottom, "History overlaps the input at $width")
                assertTrue(minOf(pick.boundsInRoot.top, remove.boundsInRoot.top) >= headingBottom)
                assertTrue(pick.boundsInRoot.right <= remove.boundsInRoot.left && remove.boundsInRoot.right <= width - 15.5f)
                assertTouch(clear, "Clear history")
                fixture.tap(scene, clear)
                fixture.settle(scene, frames = 40)
                assertTrue(history.queries(SearchHistoryScope.Browse).isEmpty())
                assertFalse(scene.hasText("Search history"))
                assertTrue(intents.none { it == PluginHomeIntent.ShowBrowseSources || it is PluginHomeIntent.Search })
            } finally {
                scene.close()
                history.close()
                fixture.close()
            }
        }
    }

    @Test
    fun installedSummaryAndInfoHaveIndependentTouchTargets() = runTest {
        val fixture = Fixture(this)
        val intents = mutableListOf<PluginHomeIntent>()
        val scene = fixture.scene(width = 360, height = 900) {
            PluginHomeScreen(fixture.browseState, fixture.images, HOST) { intents += it }
        }
        try {
            fixture.settle(scene, frames = 35)
            val info = control(scene, "About CopyManga")
            assertTouch(info, "About CopyManga")
            val row = scene.nodes().first { it.hasText("CopyManga") && it.config.getOrNull(SemanticsActions.OnClick) != null }
            assertFalse(row.hasText("CopyManga plugins"), "A unique installation does not need a second name.")
            val version = fixture.browseState.entries.getValue("copymanga:p1").installation!!.release.version
            assertTrue(row.hasText("v$version"), "Browse identifies the installed version next to the name.")
            assertTrue(row.boundsInRoot.height > info.boundsInRoot.height && info.boundsInRoot.right <= 344.5f)
            assertEquals(row.boundsInRoot.center.y, info.boundsInRoot.center.y, 1f,
                "Info and the avatar must center on the complete summary, not its first line")
            capture(scene, "browse-centered-summary-360")
            fixture.tap(scene, info)
            fixture.settle(scene)
            fixture.tap(scene, row)
            fixture.settle(scene)
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.ManagePlugin("copymanga:p1"),
                PluginHomeIntent.OpenPlugin("copymanga:p1", targetKind = MediaKind.MANGA)),
                intents.filter { it !is PluginHomeIntent.SetSearchLabels })
        } finally {
            scene.close()
            fixture.close()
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
    fun capsuleTriggersIgnoreRapidTapsUntilOpenSwapAndExitFinish() = runTest {
        val fixture = Fixture(this)
        var state by mutableStateOf(fixture.browseState)
        val changes = mutableListOf<HomeOverlay?>()
        val scene = fixture.scene(width = 360) {
            PluginHomeScreen(state, fixture.images, HOST) { intent ->
                when (intent) {
                    PluginHomeIntent.ShowMore -> state = state.copy(overlay = HomeOverlay.More)
                    PluginHomeIntent.ShowContentKinds -> state = state.copy(overlay = HomeOverlay.ContentKinds)
                    is PluginHomeIntent.DismissExpectedOverlay -> state = state.copy(overlay = null)
                    else -> return@PluginHomeScreen
                }
                changes += state.overlay
            }
        }
        try {
            fixture.settle(scene)
            fun hit(label: String) {
                fixture.tap(scene, control(scene, label))
                fixture.advance(scene, 24)
            }
            val moreAction = control(scene, "More").config[SemanticsActions.OnClick].action!!
            val typeAction = control(scene, "Choose Content Type").config[SemanticsActions.OnClick].action!!
            moreAction.invoke(); typeAction.invoke(); moreAction.invoke()
            fixture.advance(scene, 24)
            hit("Choose Content Type")
            hit("More")
            assertEquals(listOf<HomeOverlay?>(HomeOverlay.More), changes)
            fixture.advance(scene, 500)
            hit("Choose Content Type")
            hit("More")
            fixture.advance(scene, 500)
            assertEquals(HomeOverlay.ContentKinds, state.overlay)
            fixture.capture(scene, "capsule-menu-settled-360")
            hit("Choose Content Type")
            hit("More")
            fixture.advance(scene, 500)
            assertEquals(listOf(HomeOverlay.More, HomeOverlay.ContentKinds, null), changes)
            hit("More")
            assertEquals(HomeOverlay.More, state.overlay)
        } finally {
            scene.close()
            fixture.close()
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

    @Test
    fun homeTopBarIconActionsMeet48dpAcrossRoutes() = runTest {
        val fixture = Fixture(this)
        val sourcesBusy = fixture.sourcesState.copy(connection = fixture.sourcesState.connection.copy(busy = true))
        val cases = listOf(
            Triple(
                "browse",
                fixture.browseState,
                listOf("Search all plugins") to mapOf<String, PluginHomeIntent>(
                    "Search all plugins" to PluginHomeIntent.ShowGlobalSearch(MediaKind.MANGA),
                ),
            ),
            Triple(
                "sources",
                fixture.sourcesState,
                listOf("Back", "Add plugin source", "Check all enabled sources") to mapOf<String, PluginHomeIntent>(
                    "Back" to PluginHomeIntent.Back,
                    "Add plugin source" to PluginHomeIntent.ShowAddSource,
                ),
            ),
            Triple(
                "sources-busy",
                sourcesBusy,
                listOf("Back", "Cancel", "Add plugin source", "Check all enabled sources") to mapOf<String, PluginHomeIntent>(
                    "Back" to PluginHomeIntent.Back,
                    "Cancel" to PluginHomeIntent.ClosePlugin,
                    "Add plugin source" to PluginHomeIntent.ShowAddSource,
                ),
            ),
            Triple(
                "source-catalog",
                fixture.browseState.copy(pages = listOf(HomePage.SourceCatalog("copymanga"))),
                listOf("Back", "Source settings") to mapOf<String, PluginHomeIntent>(
                    "Back" to PluginHomeIntent.Back,
                    "Source settings" to PluginHomeIntent.ShowSourceSettings("copymanga"),
                ),
            ),
        )
        try {
            for ((name, state, labelsAndIntents) in cases) {
                val (labels, expectedIntents) = labelsAndIntents
                val intents = mutableListOf<PluginHomeIntent>()
                val scene = fixture.scene(width = 360, height = 640) {
                    PluginHomeScreen(state, fixture.images, HOST) { intent ->
                        if (intent !is PluginHomeIntent.SetSearchLabels) intents += intent
                    }
                }
                try {
                    fixture.settle(scene)
                    val controls = labels.map { it to control(scene, it) }
                    controls.forEach { (label, node) ->
                        val bounds = node.boundsInRoot
                        assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                            "$name/$label needs a 48dp touch target: $bounds")
                        assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                            "$name/$label must stay inside 360dp: $bounds")
                    }
                    for (first in controls.indices) for (second in first + 1 until controls.size) {
                        val a = controls[first].second.boundsInRoot
                        val b = controls[second].second.boundsInRoot
                        assertTrue(
                            a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                                a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                            "$name: ${controls[first].first} and ${controls[second].first} must not overlap: $a / $b",
                        )
                    }
                    capture(scene, "home-topbar-$name-360")
                    expectedIntents.forEach { (label, expected) ->
                        val node = controls.single { it.first == label }.second
                        fixture.tap(scene, node)
                        fixture.settle(scene, frames = 4)
                        assertEquals(expected, intents.last(), "$name/$label should dispatch unchanged intent.")
                    }
                    if ("Check all enabled sources" in labels && "Check all enabled sources" !in expectedIntents) {
                        val more = controls.single { it.first == "Check all enabled sources" }.second
                        fixture.tap(scene, more)
                        fixture.settle(scene, frames = 8)
                        assertTrue(scene.hasText("Check all enabled sources"),
                            "$name: More should open its menu without changing top bar dispatch.")
                    }
                } finally {
                    scene.close()
                }
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun browseEmptyClearFiltersMeets48dpAndDispatchesOnce() = runTest {
        val fixture = Fixture(this)
        val filters = mapOf(MediaKind.MANGA to BrowseFilters(query = "zzz-no-match"))
        val state = fixture.browseState.copy(
            browse = projectBrowse(fixture.browseState.catalog, fixture.browseState.entries, query = "zzz-no-match"),
            browseFilters = filters,
        )
        val intents = mutableListOf<PluginHomeIntent>()
        val scene = fixture.scene(width = 360) { PluginHomeScreen(state, fixture.images, HOST, { intents += it }) }
        try {
            fixture.settle(scene)
            val clear = scene.nodes().single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Clear search and filters" } == true
            }
            assertTouch(clear, "Clear search and filters")
            fixture.capture(scene, "browse-empty-clear-filters-360")
            fixture.tap(scene, clear)
            fixture.settle(scene)
            assertEquals(
                listOf<PluginHomeIntent>(PluginHomeIntent.Search(""), PluginHomeIntent.SelectBrowseSource(null)),
                intents.filter { it is PluginHomeIntent.Search || it is PluginHomeIntent.SelectBrowseSource },
                "Clear filters must clear query and source filter once.",
            )
        } finally {
            scene.close()
            fixture.close()
        }
    }

    @Test
    fun installedClearSearchMeets48dpInCountRowAndEmptyState() = runTest {
        val fixture = Fixture(this)
        val rowScene = fixture.scene(width = 360) {
            InstalledPluginsScreen(fixture.installedState.copy(installedQuery = "Manga"), fixture.images, {})
        }
        try {
            fixture.settle(rowScene)
            val clear = rowScene.nodes().single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Clear search" } == true
            }
            assertTouch(clear, "Clear search")
            fixture.capture(rowScene, "installed-clear-search-row-360")
        } finally {
            rowScene.close()
        }
        val intents = mutableListOf<PluginHomeIntent>()
        val emptyScene = fixture.scene(width = 360) {
            InstalledPluginsScreen(fixture.installedState.copy(installedQuery = "zzz-no-match"), fixture.images, { intents += it })
        }
        try {
            fixture.settle(emptyScene)
            val clear = emptyScene.nodes().single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Clear search" } == true
            }
            assertTouch(clear, "Clear search")
            fixture.capture(emptyScene, "installed-clear-search-empty-360")
            fixture.tap(emptyScene, clear)
            fixture.settle(emptyScene)
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.SearchInstalled("")), intents,
                "Empty-state Clear search must dispatch SearchInstalled once.")
        } finally {
            emptyScene.close()
            fixture.close()
        }
    }

    private fun assertTouch(node: SemanticsNode, label: String) {
        val bounds = node.boundsInRoot
        assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
        assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
    }

    private fun Fixture.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(scope.testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data ->
                File(directory, "$name.png").writeBytes(data.bytes)
            }
        }
    }

    @Test
    fun browseHiddenNsfwHasSingle48dpAdjustAndDispatchesOnce() = runTest {
        val fixture = Fixture(this)
        val intents = mutableListOf<PluginHomeIntent>()
        val state = fixture.browseState.copy(
            browse = BrowseProjection(hiddenNsfw = 2, emptyReason = BrowseEmptyReason.NSFW_HIDDEN),
        )
        val scene = fixture.scene(width = 360) {
            PluginHomeScreen(state, fixture.images, HOST) { intents += it }
        }
        try {
            fixture.settle(scene)
            val adjusts = scene.nodes().filter { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Adjust" } == true
            }
            assertEquals(1, adjusts.size, "Fully hidden Browse must expose one Adjust action.")
            val adjust = adjusts.single()
            assertTouch(adjust, "Adjust")
            fixture.capture(scene, "browse-hidden-nsfw-adjust-360")
            fixture.tap(scene, adjust)
            fixture.settle(scene)
            assertEquals(
                listOf<PluginHomeIntent>(PluginHomeIntent.ShowSettings(SettingsSection.BROWSE)),
                intents.filter { it !is PluginHomeIntent.SetSearchLabels },
                "Adjust must open Browse settings once.",
            )
        } finally {
            scene.close()
            fixture.close()
        }
    }

    @Test
    fun installedHiddenNsfwAdjustMeets48dpAndDispatchesOnce() = runTest {
        val fixture = Fixture(this)
        val intents = mutableListOf<PluginHomeIntent>()
        val hiddenCatalog = fixture.installedState.catalog.copy(
            installed = fixture.installedState.catalog.installed.map { installed ->
                installed.copy(plugin = installed.plugin.copy(nsfw = true))
            },
        )
        val hiddenState = fixture.installedState.copy(catalog = hiddenCatalog)
        val scene = fixture.scene(width = 360) {
            InstalledPluginsScreen(hiddenState, fixture.images) { intents += it }
        }
        try {
            fixture.settle(scene)
            val adjust = scene.nodes().single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Adjust" } == true
            }
            assertTouch(adjust, "Adjust")
            fixture.capture(scene, "installed-hidden-nsfw-adjust-360")
            fixture.tap(scene, adjust)
            fixture.settle(scene)
            assertEquals(
                listOf<PluginHomeIntent>(PluginHomeIntent.ShowSettings(SettingsSection.BROWSE)),
                intents,
                "Adjust must open Browse settings once.",
            )
        } finally {
            scene.close()
            fixture.close()
        }
    }

    @Test
    fun installedUpdatesBannerMeets48dpAndDispatchesOnce() = runTest {
        val fixture = Fixture(this)
        val dispatches = mutableListOf<PluginHomeIntent>()
        val upgrades = fixture.installedState.entries.mapValues { (_, entry) ->
            val release = checkNotNull(entry.installation).release
            val next = release.copy(version = "2.0.0", versionCode = 2)
            entry.copy(
                recommended = next,
                releases = listOf(PluginReleaseChoice(next, null)),
            )
        }
        val scene = fixture.scene { InstalledPluginsScreen(fixture.installedState.copy(entries = upgrades), fixture.images, { dispatches += it }) }
        try {
            fixture.settle(scene)
            val banner = scene.nodes().single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "2 updates available" } == true
            }
            val bounds = banner.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Updates banner needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 420.5f, "Updates banner outside viewport: $bounds")
            capture(scene, "installed-updates-banner-360")
            banner.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            fixture.settle(scene)
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.ShowPluginUpdates), dispatches)
        } finally {
            scene.close()
            fixture.close()
        }
    }

    @Test
    fun browseEmptyManageSourcesMeets48dpAndDispatchesOnce() = runTest {
        val fixture = Fixture(this)
        val intents = mutableListOf<PluginHomeIntent>()
        val scene = fixture.scene {
            PluginHomeScreen(PluginHomeState(), fixture.images, HOST) { intents += it }
        }
        try {
            fixture.settle(scene)
            val manage = scene.nodes().single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Sources" } == true
            }
            val bounds = manage.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Sources needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 420.5f, "Sources outside viewport: $bounds")
            capture(scene, "browse-empty-manage-sources-360")
            fixture.tap(scene, manage)
            fixture.settle(scene)
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.ShowSources),
                intents.filter { it !is PluginHomeIntent.SetSearchLabels })
        } finally {
            scene.close()
            fixture.close()
        }
    }

    @Test
    fun installedPluginsEmptySourcesMeets48dpAndDispatchesOnce() = runTest {
        val fixture = Fixture(this)
        val intents = mutableListOf<PluginHomeIntent>()
        val scene = fixture.scene {
            InstalledPluginsScreen(PluginHomeState(), fixture.images) { intents += it }
        }
        try {
            fixture.settle(scene)
            val sources = scene.nodes().single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Sources" } == true
            }
            val bounds = sources.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Sources needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 420.5f, "Sources outside viewport: $bounds")
            capture(scene, "installed-empty-sources-360")
            capture(scene, "installed-empty-sources-360")
            fixture.tap(scene, sources)
            fixture.settle(scene)
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.ShowSources), intents)
        } finally {
            scene.close()
            fixture.close()
        }
    }

    private class Fixture(val scope: TestScope) {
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

        fun scene(width: Int = 420, height: Int = 800, content: @androidx.compose.runtime.Composable () -> Unit): ImageComposeScene =
            ImageComposeScene(width, height, coroutineContext = scope.backgroundScope.coroutineContext) {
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

    private fun control(scene: ImageComposeScene, description: String): SemanticsNode =
        scene.nodes().first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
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
