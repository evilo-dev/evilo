package crow.evilo.feature.search

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.app.PluginSessionConnector
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.reader.CatalogCardTitleLayout
import crow.evilo.feature.reader.CatalogDisplaySettings
import crow.evilo.feature.reader.CatalogDisplaySettingsIntent
import crow.evilo.feature.reader.CatalogDisplaySettingsStore
import crow.evilo.feature.reader.MediaSourceSession
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.plugin.api.HOST_MEDIA_CAPABILITY
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginJson
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginOperationKind
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.plugin.catalog.CatalogPlugin
import crow.evilo.plugin.catalog.CatalogSubscription
import crow.evilo.plugin.catalog.PLUGIN_CATALOG_SCHEMA_VERSION
import crow.evilo.plugin.catalog.PluginAuthor
import crow.evilo.plugin.catalog.PluginCatalog
import crow.evilo.plugin.catalog.PluginCatalogRepository
import crow.evilo.plugin.catalog.PluginRelease
import crow.evilo.storage.CatalogWrite
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryPluginCatalogStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.EncodedImageFormat
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class GlobalSearchControlsSceneTest {
    @Test
    fun mediaTypeSelectorAndMatchesOnlyFilterKeepSearchBehavior() = runTest {
        for ((width, dark) in listOf(360 to false, 820 to true)) {
            val fixture = Fixture(this, width, dark)
            try {
                fixture.initialize()
                fixture.store.search(MediaKind.MANGA, "first")
                fixture.store.awaitIdle()
                settle(fixture.scene)

                val segments = fixture.segments()
                assertEquals(setOf("Manga", "Novels", "Anime"), segments.map { fixture.label(it) }.toSet())
                assertTrue(segments.all { it.boundsInRoot.height >= 48f })
                assertTrue(segments.map { it.boundsInRoot.top }.let { it.max() - it.min() <= 1f },
                    "Equal-width segments must share one row.")
                assertTrue(segments.map { it.boundsInRoot.left }.let { it.max() - it.min() > 1f },
                    "Media type choices must be a segmented control, not a single stacked list.")
                assertTrue(fixture.segment("Manga").config.getOrNull(SemanticsProperties.Selected) == true)
                assertTrue(fixture.segment("Novels").config.getOrNull(SemanticsProperties.Selected) != true)

                val toggle = fixture.matchesOnlySwitch()
                assertEquals(ToggleableState.Off, toggle.config.getOrNull(SemanticsProperties.ToggleableState))
                assertTrue(fixture.hasText("Alpha"))
                assertTrue(fixture.hasText("Beta"))
                capture(fixture.scene, "global-search-default-$width-$dark")

                tap(fixture.scene, toggle)
                settle(fixture.scene)
                assertEquals(ToggleableState.On, fixture.matchesOnlySwitch().config.getOrNull(SemanticsProperties.ToggleableState))
                assertTrue(fixture.hasText("Alpha"))
                assertFalse(fixture.hasText("Beta"), "Matches only must hide plugins without results.")
                capture(fixture.scene, "global-search-matches-only-$width-$dark")

                tap(fixture.scene, fixture.matchesOnlySwitch())
                settle(fixture.scene)
                assertTrue(fixture.hasText("Beta"))

                val searchesBeforeKind = fixture.searches.size
                tap(fixture.scene, fixture.segment("Novels"))
                settle(fixture.scene)
                fixture.store.awaitIdle()
                settle(fixture.scene)
                assertEquals(MediaKind.NOVEL, fixture.store.state.value.kind)
                assertTrue(fixture.segment("Novels").config.getOrNull(SemanticsProperties.Selected) == true)
                assertTrue(fixture.segment("Manga").config.getOrNull(SemanticsProperties.Selected) != true)
                assertTrue(fixture.searches.drop(searchesBeforeKind).isNotEmpty() &&
                    fixture.searches.drop(searchesBeforeKind).all { it.kind == MediaKind.NOVEL },
                    "Changing the media type must re-run the active query for the new type.")
                assertTrue(fixture.hasText("Alpha"))
                capture(fixture.scene, "global-search-novels-$width-$dark")
            } finally { fixture.close() }
        }
    }

    @Test
    fun resultCardsFollowCatalogTitleLayoutSetting() = runTest {
        val fixture = Fixture(this, 360, dark = false)
        try {
            fixture.initialize()
            fixture.store.search(MediaKind.MANGA, "first")
            fixture.store.awaitIdle()
            settle(fixture.scene)
            assertTrue(fixture.hasText("Alpha Result"), "The search must render a result card.")
            assertFalse(fixture.hasText("Hana Sato"),
                "The default on-cover card title layout must hide authors in global search.")
            capture(fixture.scene, "global-search-card-title-overlay-360")

            fixture.displayStore.dispatch(CatalogDisplaySettingsIntent.Update(
                "", CatalogDisplaySettings(cardTitleLayout = CatalogCardTitleLayout.BELOW)
            ))
            settle(fixture.scene)
            assertTrue(fixture.hasText("Alpha Result"), "The below-cover layout must keep the title.")
            assertTrue(fixture.hasText("Hana Sato"),
                "Switching the catalog title layout must show authors in global search.")
            capture(fixture.scene, "global-search-card-title-below-360")
        } finally {
            fixture.close()
        }
    }

    @Test
    fun resultLongPressAndFullTextActionsRespectCoverAvailabilityAndPageActivation() = runTest {
        for (coverless in listOf(false, true)) {
            val fixture = Fixture(this, 360, dark = false, coverlessItems = coverless)
            try {
                fixture.initialize()
                fixture.store.search(MediaKind.MANGA, "first")
                fixture.store.awaitIdle(); settle(fixture.scene)
                fun card() = fixture.nodes().single { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open work" }
                val menu = card().config.getOrNull(SemanticsActions.OnLongClick)
                assertEquals(!coverless, menu != null)
                if (menu != null) {
                    assertEquals("Cover actions", menu.label)
                    assertTrue(menu.action!!.invoke()); settle(fixture.scene)
                    assertTrue(fixture.hasText("Preview cover"))
                    fixture.enabled = false; settle(fixture.scene)
                    assertFalse(fixture.hasText("Preview cover"))
                    fixture.enabled = true; settle(fixture.scene)
                    assertFalse(fixture.hasText("Preview cover"))
                }
                val title = card().config[SemanticsActions.CustomActions].first { it.label == "Full title" }
                assertTrue(title.action()); settle(fixture.scene)
                assertTrue(fixture.hasText("Full title") && fixture.hasText("Copy"))
                assertTrue(fixture.intents.none { it is PluginHomeIntent.OpenPluginItem })
            } finally { fixture.close() }
        }
    }

    @Test
    fun coverlessSearchResultsFollowCatalogTitleLayoutSetting() = runTest {
        val fixture = Fixture(this, 360, dark = false, coverlessItems = true)
        try {
            fixture.initialize()
            fixture.store.search(MediaKind.MANGA, "first")
            fixture.store.awaitIdle()
            settle(fixture.scene)
            assertTrue(fixture.hasText("Alpha Result"), "The coverless result must render.")
            assertFalse(fixture.hasText("Hana Sato"),
                "On-cover layout must hide authors on coverless search results.")
            capture(fixture.scene, "global-search-coverless-overlay-360")

            fixture.displayStore.dispatch(CatalogDisplaySettingsIntent.Update(
                "", CatalogDisplaySettings(cardTitleLayout = CatalogCardTitleLayout.BELOW)
            ))
            settle(fixture.scene)
            assertTrue(fixture.hasText("Hana Sato"),
                "Below-cover layout must show authors on coverless search results.")
            capture(fixture.scene, "global-search-coverless-below-360")
        } finally { fixture.close() }
    }

    @Test
    fun matchesOnlyRecoversThroughShowAllAndDisabledControlsIgnorePointerInput() = runTest {
        val fixture = Fixture(this, 360, false)
        try {
            fixture.initialize()
            fixture.store.search(MediaKind.MANGA, "none")
            fixture.store.awaitIdle()
            settle(fixture.scene)
            assertTrue(fixture.hasText("Alpha"))
            assertTrue(fixture.hasText("Beta"))

            tap(fixture.scene, fixture.matchesOnlySwitch())
            settle(fixture.scene)
            assertEquals(ToggleableState.On, fixture.matchesOnlySwitch().config.getOrNull(SemanticsProperties.ToggleableState))
            assertFalse(fixture.hasText("Alpha"))
            assertFalse(fixture.hasText("Beta"))
            val showAll = fixture.button(fixture.showAllLabel)
            assertTrue(showAll.boundsInRoot.height >= 47.5f,
                "Show all plugins needs a 48dp touch target: ${showAll.boundsInRoot}")
            capture(fixture.scene, "global-search-filtered-empty")
            tap(fixture.scene, showAll)
            settle(fixture.scene)
            assertEquals(ToggleableState.Off, fixture.matchesOnlySwitch().config.getOrNull(SemanticsProperties.ToggleableState))
            assertTrue(fixture.hasText("Alpha"))
            assertTrue(fixture.hasText("Beta"))

            val searchesBeforeDisable = fixture.searches.size
            fixture.enabled = false
            settle(fixture.scene)
            assertTrue(fixture.segments().all { it.config.getOrNull(SemanticsProperties.Disabled) != null })
            assertTrue(fixture.matchesOnlySwitch().config.getOrNull(SemanticsProperties.Disabled) != null)
            tap(fixture.scene, fixture.segment("Novels"))
            tap(fixture.scene, fixture.matchesOnlySwitch())
            settle(fixture.scene)
            assertEquals(MediaKind.MANGA, fixture.store.state.value.kind)
            assertEquals(ToggleableState.Off, fixture.matchesOnlySwitch().config.getOrNull(SemanticsProperties.ToggleableState))
            assertEquals(searchesBeforeDisable, fixture.searches.size)
            capture(fixture.scene, "global-search-disabled")
        } finally { fixture.close() }
    }

    @Test
    fun largeTextFallsBackToFullWidthRadioRowsWithoutClipping() = runTest {
        val fixture = Fixture(this, 320, dark = false, fontScale = 2f)
        try {
            fixture.initialize()
            settle(fixture.scene)
            assertTrue(fixture.sourceTabs().isEmpty(), "Source filter must wait for a submitted query.")
            val segments = fixture.segments()
            assertEquals(setOf("Manga", "Novels", "Anime"), segments.map { fixture.label(it) }.toSet())
            assertTrue(segments.all { it.boundsInRoot.height >= 48f })
            val rows = segments.map { it.boundsInRoot }.sortedBy { it.top }
            assertTrue(rows.zipWithNext().all { (upper, lower) -> lower.top >= upper.bottom - 1f },
                "Large labels must stack as readable full-width rows instead of squeezing segments.")
            assertTrue(segments.all { it.boundsInRoot.left >= 0f && it.boundsInRoot.right <= 320f })
            assertTrue(fixture.segment("Manga").config.getOrNull(SemanticsProperties.Selected) == true)
            val labelLayouts = fixture.nodes().flatMap { node ->
                val layouts = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                layouts.filter { layout -> layout.layoutInput.text.text in setOf("Manga", "Novels", "Anime") }
            }.toSet()
            assertTrue(labelLayouts.isNotEmpty())
            assertTrue(labelLayouts.none { layout ->
                layout.multiParagraph.didExceedMaxLines || layout.isLineEllipsized(0)
            }, "Media type labels must stay fully readable at large text.")
            capture(fixture.scene, "global-search-large-text-320")
        } finally { fixture.close() }
    }

    @Test
    fun clearActionMeets48dpWithoutOverlappingSummaryAndClearsOnce() = runTest {
        val fixture = Fixture(this, 360, false)
        try {
            fixture.initialize()
            fixture.store.search(MediaKind.MANGA, "first")
            fixture.store.awaitIdle()
            settle(fixture.scene)
            val clear = fixture.button("Clear")
            val bounds = clear.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Clear needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Clear outside 360dp: $bounds")
            assertTrue(bounds.top >= -0.5f && bounds.bottom <= 960.5f, "Clear clipped: $bounds")
            val summary = fixture.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains("plugins ·") } == true
            }
            assertTrue(summary.boundsInRoot.right <= bounds.left + 0.5f,
                "Summary must not overlap Clear: ${summary.boundsInRoot} vs $bounds")
            val matchesSwitch = fixture.matchesOnlySwitch()
            assertTrue(
                bounds.bottom <= matchesSwitch.boundsInRoot.top + 0.5f ||
                    matchesSwitch.boundsInRoot.bottom <= bounds.top + 0.5f ||
                    bounds.right <= matchesSwitch.boundsInRoot.left + 0.5f ||
                    matchesSwitch.boundsInRoot.right <= bounds.left + 0.5f,
                "Clear must not overlap Matches only: $bounds vs ${matchesSwitch.boundsInRoot}",
            )
            capture(fixture.scene, "global-search-clear-360")
            clear.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(fixture.scene)
            assertEquals("", fixture.store.state.value.submittedQuery, "Clear must reset the submitted query once.")
        } finally { fixture.close() }
    }

    @Test
    fun openPluginActionMeets48dpWithoutOverlappingPluginNameAndOpensOnce() = runTest {
        val fixture = Fixture(this, 360, false)
        try {
            fixture.initialize()
            fixture.store.search(MediaKind.MANGA, "first")
            fixture.store.awaitIdle()
            settle(fixture.scene)
            val opens = fixture.nodes().filter { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Open plugin" } == true
            }.sortedBy { it.boundsInRoot.top }
            assertEquals(2, opens.size, "Both ready plugin groups should expose Open plugin.")
            val alphaName = fixture.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Alpha" } == true
            }
            opens.forEach { node ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.height >= 47.5f, "Open plugin needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Open plugin outside 360dp: $bounds")
            }
            val alphaOpen = opens.first()
            val nameBounds = alphaName.boundsInRoot
            val openBounds = alphaOpen.boundsInRoot
            assertTrue(
                nameBounds.right <= openBounds.left + 0.5f || openBounds.right <= nameBounds.left + 0.5f ||
                    nameBounds.bottom <= openBounds.top + 0.5f || openBounds.bottom <= nameBounds.top + 0.5f,
                "Plugin name must not overlap Open plugin: $nameBounds vs $openBounds",
            )
            capture(fixture.scene, "global-search-open-plugin-360")
            alphaOpen.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(fixture.scene)
            assertEquals(1, fixture.intents.size, "Open plugin must dispatch once.")
            val intent = fixture.intents.single()
            assertTrue(intent is PluginHomeIntent.OpenPlugin, "Open plugin must dispatch OpenPlugin: $intent")
        } finally { fixture.close() }
    }

    @Test
    fun noPluginsSourcesActionMeets48dpAndDispatchesOnce() = runTest {
        val fixture = Fixture(this, 360, dark = false, installPlugins = false)
        try {
            fixture.initialize()
            fixture.store.search(MediaKind.MANGA, "first")
            fixture.store.awaitIdle()
            settle(fixture.scene)
            val sources = fixture.button("Sources")
            val bounds = sources.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Sources needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Sources outside 360dp: $bounds")
            capture(fixture.scene, "global-search-no-plugins-sources-360")
            sources.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(fixture.scene)
            assertEquals(listOf<PluginHomeIntent>(PluginHomeIntent.ShowSources), fixture.intents, "Sources must dispatch once.")
        } finally { fixture.close() }
    }

    @Test
    fun sourceFilterFiltersGroupsLocallyAndCombinesWithMatchesOnly() = runTest {
        val fixture = Fixture(this, 360, false)
        try {
            fixture.initialize()
            fixture.store.search(MediaKind.MANGA, "first")
            fixture.store.awaitIdle()
            settle(fixture.scene)
            val tabs = fixture.sourceTabs()
            assertEquals(listOf("All sources", "Alpha", "Beta"), tabs.map { fixture.label(it) })
            tabs.forEach { node ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                    "Source chip needs a 48dp touch target: ${fixture.label(node)} $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                    "Source chip must stay inside 360dp: ${fixture.label(node)} $bounds")
            }
            assertTrue(fixture.sourceTab("All sources").config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(fixture.sourceTab("Alpha").config.getOrNull(SemanticsProperties.Selected) != true)
            val searchesBefore = fixture.searches.size
            capture(fixture.scene, "global-search-source-filter-360")

            tap(fixture.scene, fixture.sourceTab("Alpha"))
            settle(fixture.scene)
            assertTrue(fixture.sourceTab("Alpha").config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(fixture.hasText("Alpha Result"))
            assertFalse(fixture.hasText("Beta"))
            assertEquals(searchesBefore, fixture.searches.size,
                "Local source filtering must not restart plugin searches.")
            assertEquals("first", fixture.store.state.value.query)
            assertEquals("first", fixture.store.state.value.submittedQuery)

            tap(fixture.scene, fixture.matchesOnlySwitch())
            settle(fixture.scene)
            assertEquals(ToggleableState.On, fixture.matchesOnlySwitch().config.getOrNull(SemanticsProperties.ToggleableState))
            assertTrue(fixture.hasText("Alpha Result"))

            tap(fixture.scene, fixture.sourceTab("Beta"))
            settle(fixture.scene)
            assertFalse(fixture.hasText("Beta"))
            assertTrue(fixture.hasText("No matches"))
            assertTrue(fixture.hasText("No matching items from the selected source."))
            val showAll = fixture.button(fixture.showAllLabel)
            assertTrue(showAll.boundsInRoot.height >= 47.5f,
                "Source-filter empty recovery needs a 48dp touch target: ${showAll.boundsInRoot}")
            capture(fixture.scene, "global-search-source-filter-empty-360")
            tap(fixture.scene, showAll)
            settle(fixture.scene)
            assertEquals(ToggleableState.Off, fixture.matchesOnlySwitch().config.getOrNull(SemanticsProperties.ToggleableState))
            assertTrue(fixture.sourceTab("All sources").config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(fixture.hasText("Alpha Result"))
            assertTrue(fixture.hasText("Beta"))
            assertEquals(searchesBefore, fixture.searches.size,
                "Clearing local filters must not restart plugin searches.")

            tap(fixture.scene, fixture.sourceTab("Beta"))
            settle(fixture.scene)
            assertFalse(fixture.hasText("Alpha Result"))
            assertTrue(fixture.hasText("No matches"),
                "A source without matches remains visible when Matches only is off.")
        } finally { fixture.close() }
    }

    @Test
    fun sourceFilterKeepsLoadMoreAndRetryWorkingOnVisibleGroups() = runTest {
        val fixture = Fixture(this, 360, false, alphaHasNextPage = true, betaFailsOnce = true)
        try {
            fixture.initialize()
            fixture.store.search(MediaKind.MANGA, "first")
            fixture.store.awaitIdle()
            settle(fixture.scene)
            assertTrue(fixture.hasText("Temporary beta failure."))
            assertEquals(1, fixture.searches.count { it.pluginId == "alpha.plugin" && it.page == 1 })

            tap(fixture.scene, fixture.sourceTab("Beta"))
            settle(fixture.scene)
            assertFalse(fixture.hasText("Alpha Result 1"))
            val retry = fixture.button("Retry")
            assertTrue(retry.boundsInRoot.height >= 47.5f,
                "Retry on a filtered error group needs a 48dp touch target: ${retry.boundsInRoot}")
            tap(fixture.scene, retry)
            settle(fixture.scene)
            fixture.store.awaitIdle()
            settle(fixture.scene)
            assertTrue(fixture.hasText("No matches"))
            assertFalse(fixture.hasText("Temporary beta failure."))
            assertEquals(2, fixture.searches.count { it.pluginId == "beta.plugin" })

            tap(fixture.scene, fixture.sourceTab("Alpha"))
            settle(fixture.scene)
            assertTrue(fixture.hasText("Alpha Result 1"))
            val loadMore = fixture.button("Load more")
            assertTrue(loadMore.boundsInRoot.height >= 47.5f,
                "Load more on a filtered group needs a 48dp touch target: ${loadMore.boundsInRoot}")
            tap(fixture.scene, loadMore)
            settle(fixture.scene)
            fixture.store.awaitIdle()
            settle(fixture.scene)
            assertTrue(fixture.searches.any { it.pluginId == "alpha.plugin" && it.page == 2 })
            assertTrue(fixture.hasText("Alpha Result 2"))
            assertFalse(fixture.hasText("Beta"))
            assertEquals("first", fixture.store.state.value.query)
            assertEquals(MediaKind.MANGA, fixture.store.state.value.kind)
            assertEquals(1, fixture.searches.count { it.pluginId == "alpha.plugin" && it.page == 1 })
            assertEquals(2, fixture.searches.count { it.pluginId == "beta.plugin" })

            tap(fixture.scene, fixture.sourceTab("All sources"))
            settle(fixture.scene)
            assertTrue(fixture.hasText("Alpha Result 2"))
            assertTrue(fixture.hasText("Beta"))
            assertEquals(1, fixture.searches.count { it.pluginId == "alpha.plugin" && it.page == 1 },
                "Filtering must not restart completed plugin searches.")
        } finally { fixture.close() }
    }

    @Test
    fun sourceFilterFits360WithLargeTextAndKeeps48dpTargets() = runTest {
        val fixture = Fixture(this, 360, false, fontScale = 1.6f)
        try {
            fixture.initialize()
            fixture.store.search(MediaKind.MANGA, "first")
            fixture.store.awaitIdle()
            settle(fixture.scene)
            val tabs = fixture.sourceTabs()
            assertEquals(listOf("All sources", "Alpha", "Beta"), tabs.map { fixture.label(it) })
            tabs.forEach { node ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                    "Source chip needs a 48dp touch target at large text: ${fixture.label(node)} $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                    "Source chip must fit inside 360dp: ${fixture.label(node)} $bounds")
            }
            for (i in tabs.indices) for (j in i + 1 until tabs.size) {
                val a = tabs[i].boundsInRoot
                val b = tabs[j].boundsInRoot
                assertTrue(
                    a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                        a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                    "Source chips must not overlap: ${fixture.label(tabs[i])} $a / ${fixture.label(tabs[j])} $b",
                )
            }
            val segments = fixture.segments()
            val sourceTop = tabs.minOf { it.boundsInRoot.top }
            val segmentsBottom = segments.maxOf { it.boundsInRoot.bottom }
            assertTrue(sourceTop >= segmentsBottom - 0.5f,
                "Source filter must stay below the type selector: $sourceTop vs $segmentsBottom")
            val matchesSwitch = fixture.matchesOnlySwitch()
            assertTrue(tabs.maxOf { it.boundsInRoot.bottom } <= matchesSwitch.boundsInRoot.top + 0.5f,
                "Source filter must stay above the Matches only row.")
            capture(fixture.scene, "global-search-source-filter-360-large")
        } finally { fixture.close() }
    }

    private data class SearchCall(val pluginId: String, val kind: MediaKind, val query: String, val page: Int = 1)

    private class FakeSession(override val source: MediaSource) : MediaSourceSession {
        override val verifiedManifestSha256 = "d".repeat(64)
        override fun approveImageRequest(url: String, headers: Map<String, String>): SourceRequest = error("This scene must not request images.")
        override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray = error("This scene must not request images.")
        override fun externalStreamUrl(stream: MediaStream) = stream.url
        override suspend fun close() = Unit
    }

    private class Fixture(
        scope: TestScope,
        width: Int,
        dark: Boolean,
        fontScale: Float = 1f,
        private val installPlugins: Boolean = true,
        private val coverlessItems: Boolean = false,
        private val alphaHasNextPage: Boolean = false,
        private val betaFailsOnce: Boolean = false,
    ) {
        val searches = mutableListOf<SearchCall>()
        val intents = mutableListOf<PluginHomeIntent>()
        var enabled by mutableStateOf(true)
        var showAllLabel = ""
        private var betaFailures = if (betaFailsOnce) 1 else 0
        private val toasts = EviloToastState()
        private val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene uses cached catalog metadata and must not send HTTP requests.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        private val records = MemoryPluginCatalogStore()
        private val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        private val catalog = PluginCatalogRepository(records, preferences, transport,
            HostDescriptor("1.0.0", 1, capabilities = setOf(HOST_MEDIA_CAPABILITY)))
        private val connector = PluginSessionConnector { plugin, release, _, _ ->
            val source = object : MediaSource {
                override val descriptor = PluginDescriptor(plugin.id, plugin.name, release.version, release.versionCode,
                    release.kinds, release.languages, protocol = release.protocol)
                override suspend fun execute(operation: PluginOperation): PluginResult {
                    check(operation.operation == PluginOperationKind.SEARCH)
                    searches += SearchCall(plugin.id, operation.kind, operation.query, operation.page)
                    if (plugin.id == "beta.plugin" && betaFailures > 0) {
                        betaFailures--
                        error("Temporary beta failure.")
                    }
                    val page = operation.page
                    val items = if (plugin.id == "alpha.plugin" && operation.query != "none") {
                        if (alphaHasNextPage) {
                            listOf(MediaItem(MediaId(plugin.id, operation.kind, "work-$page"), "Alpha Result $page",
                                "https://example.invalid/alpha-$page",
                                coverUrl = if (coverlessItems) null else "https://example.invalid/alpha-cover.png",
                                authors = listOf("Hana Sato")))
                        } else {
                            listOf(MediaItem(MediaId(plugin.id, operation.kind, "work-1"), "Alpha Result",
                                "https://example.invalid/alpha",
                                coverUrl = if (coverlessItems) null else "https://example.invalid/alpha-cover.png",
                                authors = listOf("Hana Sato")))
                        }
                    } else emptyList()
                    val hasNext = alphaHasNextPage && plugin.id == "alpha.plugin" && operation.query != "none" && page == 1
                    return PluginResult(items = items, hasNextPage = hasNext)
                }
                override suspend fun close() = Unit
            }
            FakeSession(source)
        }
        val store = AggregatedSearchStore(catalog, connector, scope)
        val displayStore = CatalogDisplaySettingsStore(preferences, scope)
        private val images = EviloImages(PlatformContext.INSTANCE, transport)
        private val container = koinApplication { modules(module {
            single { store }
            single { images }
            single { displayStore }
        }) }
        val scene = ImageComposeScene(width, 960, coroutineContext = scope.backgroundScope.coroutineContext) {
            val showAll = stringResource(Res.string.global_search_show_all_plugins)
            SideEffect { showAllLabel = showAll }
            KoinIsolatedContext(container) {
                CompositionLocalProvider(LocalEviloToastState provides toasts,
                    LocalDensity provides Density(1f, fontScale)) {
                    EviloTheme(darkTheme = dark) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            GlobalSearchScreen(MediaKind.MANGA, dispatch = { intents += it }, enabled = enabled)
                        }
                    }
                }
            }
        }

        suspend fun initialize() {
            records.write(CatalogWrite(
                subscriptions = listOf(CatalogSubscription("fixture", "https://catalog.example.invalid/search")),
                cachedCatalogs = mapOf("fixture" to PluginJson.encodeToString(catalogDocument())),
            ))
            catalog.initialize()
            displayStore.initialize()
            if (installPlugins) catalog.state.value.listings.forEach { listing ->
                val release = listing.plugin.latestRelease
                catalog.recordInstallation(listing, release,
                    PluginDescriptor(listing.plugin.id, listing.plugin.name, release.version, release.versionCode,
                        release.kinds, release.languages, protocol = release.protocol), "d".repeat(64))
            }
        }

        fun nodes(): List<SemanticsNode> = buildList {
            fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
            scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
        }

        fun segments(): List<SemanticsNode> = nodes()
            .filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }
            .sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))

        fun segment(label: String): SemanticsNode = segments().first { label(it) == label }

        fun sourceTabs(): List<SemanticsNode> = nodes()
            .filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
            .sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))

        fun sourceTab(label: String): SemanticsNode = sourceTabs().first { label(it) == label }

        fun label(node: SemanticsNode): String = node.config.getOrNull(SemanticsProperties.Text)
            ?.joinToString("") { it.text }.orEmpty()

        fun matchesOnlySwitch(): SemanticsNode = nodes().first { node ->
            node.config.getOrNull(SemanticsProperties.Role) == Role.Switch &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Matches only" } == true
        }

        fun button(label: String): SemanticsNode = nodes().first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

        fun hasText(text: String): Boolean = nodes().any { node ->
            node.config.getOrNull(SemanticsProperties.Role) != Role.Tab &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
        }

        suspend fun close() {
            scene.close()
            store.close()
            displayStore.close()
            images.close()
            transport.close()
            container.close()
        }
    }

    private companion object {
        fun catalogDocument(): PluginCatalog {
            val release = PluginRelease(version = "1.0.0", versionCode = 1,
                kinds = setOf(MediaKind.MANGA, MediaKind.NOVEL, MediaKind.ANIME), languages = listOf("en"),
                manifestUrl = "https://plugins.example.invalid/1/manifest.wlm",
                sourceUrl = "https://code.example.invalid/tree/${"a".repeat(40)}",
                sourceRevision = "a".repeat(40), sourceArchiveUrl = "https://plugins.example.invalid/1/sources.zip",
                sourceArchiveSha256 = "b".repeat(64), publishedAt = "2026-11-09T00:00:00Z")
            val plugins = listOf("alpha.plugin" to "Alpha", "beta.plugin" to "Beta").map { (id, name) ->
                CatalogPlugin(id = id, name = name, authors = listOf(PluginAuthor("Fixture author")), overseas = false,
                    languages = listOf("en"), kinds = setOf(MediaKind.MANGA, MediaKind.NOVEL, MediaKind.ANIME),
                    nsfw = false, description = "Scene fixture.",
                    sourceUrl = "https://code.example.invalid/plugin", iconUrl = "", version = "1.0.0",
                    createdAt = "2026-11-08T00:00:00Z", updatedAt = "2026-11-09T00:00:00Z", availableVersions = listOf(release))
            }
            return PluginCatalog(schemaVersion = PLUGIN_CATALOG_SCHEMA_VERSION, id = "scene.catalog", name = "Search source",
                description = "Cached scene fixture; no remote plugin is loaded.", updatedAt = "2026-11-09T00:00:00Z", plugins = plugins)
        }
    }

    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        assertTrue(node.boundsInRoot.height > 0f)
        scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center)
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(24) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }

    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
