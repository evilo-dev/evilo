package crow.evilo.feature.reader

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginFilterControl
import crow.evilo.plugin.api.PluginFilterField
import crow.evilo.plugin.api.PluginFilterGroup
import crow.evilo.plugin.api.PluginFilterValue
import crow.evilo.plugin.api.PluginLabel
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest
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

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class, ExperimentalSharedTransitionApi::class)
class MediaCatalogRecoveryActionsSceneTest {
    @Test
    fun errorEmptyAndLoadMoreActionsMeet48dpAndFireOnce() = runTest {
        val pub = "e".repeat(64)
        val transport = BoundedHttpTransport(
            HttpClient(MockEngine { error("This scene must not request images or network.") }) { followRedirects = false },
            requestTimeoutMillis = 0,
        )
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val sessionImages = images.sessionImages(FakeSession(pub))
        var searchOpens = 0
        var refreshes = 0
        var loadMores = 0
        var retries = 0
        var submittedFilters: Map<String, PluginFilterValue>? = null
        val configuration = PluginConfiguration(groups = listOf(
            PluginFilterGroup("provider", PluginLabel("Provider"), listOf(
                PluginFilterField("available", PluginLabel("Available"), control = PluginFilterControl.TOGGLE),
            )),
        ))
        var state by mutableStateOf(MediaBrowserState(
            kind = MediaKind.MANGA,
            page = MediaBrowserPage.CATALOG,
            items = emptyList(),
            error = "Offline catalog fixture",
        ))
        val scene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SharedTransitionLayout {
                        val searchFocus = remember { FocusRequester() }
                        MediaCatalog(
                            state = state,
                            images = sessionImages,
                            historyScope = null,
                            configuration = configuration,
                            onFilters = { submittedFilters = it },
                            displaySettings = CatalogDisplaySettings(),
                            searchOpen = state.page == MediaBrowserPage.SEARCH,
                            searchFocus = searchFocus,
                            onSearchOpen = { searchOpens++ },
                            onSearchClose = {},
                            onSearch = {},
                            onMore = { loadMores++ },
                            onItem = {},
                            pagePadding = 16.dp,
                            onPluginDetails = null,
                            onRetry = { retries++ },
                            onRefresh = { refreshes++ },
                            coverTransitions = this,
                            shareCovers = false,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val retry = action(scene, "Retry")
            val errorSearch = action(scene, "Search")
            assertTouch(retry, "Retry")
            assertTouch(errorSearch, "Search")
            assertDisjoint(retry, errorSearch, "Retry / Search")
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Offline catalog fixture" } == true
            })
            assertNoSourceFilters(scene)
            capture(scene, "media-catalog-error-retry-360")
            errorSearch.config[SemanticsActions.OnClick].action!!.invoke()
            assertEquals(1, searchOpens, "The recovery group must allow opening Search independently.")
            retry.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, retries, "Retry must fire once.")

            state = state.copy(busy = true, error = null)
            settle(scene)
            assertTrue(nodes(scene).any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Loading content…") == true })
            assertTrue(nodes(scene).none { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open work" })
            assertNoSourceFilters(scene)

            // The outgoing grid is much taller than the error message. The incoming retry
            // target must already be in its final position before the placeholders disappear.
            state = state.copy(busy = false, error = "Offline catalog fixture")
            settle(scene, frames = 5)
            val enteringRetry = action(scene, "Retry").boundsInRoot
            settle(scene)
            assertEquals(action(scene, "Retry").boundsInRoot.top, enteringRetry.top, 1f,
                "Retry must not jump when the loading grid finishes fading out")
            state = MediaBrowserState(
                kind = MediaKind.MANGA,
                page = MediaBrowserPage.CATALOG,
                items = emptyList(),
            )
            settle(scene)
            val filters = action(scene, "Filter works")
            assertTouch(filters, "Filter works")
            assertTrue(filters.boundsInRoot.right <= 344.5f && filters.boundsInRoot.top >= 700f,
                "Empty result recovery belongs at the bottom, not above search: ${filters.boundsInRoot}")
            val search = action(scene, "Search")
            val reload = action(scene, "Reload")
            assertTouch(search, "Search")
            assertTouch(reload, "Reload")
            assertDisjoint(search, reload, "Search / Reload")
            capture(scene, "media-catalog-empty-actions-360")
            search.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(2, searchOpens, "Each recovery state must open Search exactly once.")
            action(scene, "Reload").config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, refreshes, "Reload must fire once.")

            val identity = MediaListIdentity("query")
            state = MediaBrowserState(
                kind = MediaKind.MANGA,
                page = MediaBrowserPage.CATALOG,
                items = emptyList(),
                hasNextPage = true,
                searchPage = 1,
                itemsIdentity = identity,
                listRequest = MediaListRequest(identity, page = 1),
            )
            settle(scene)
            val loadNext = action(scene, "Load Next Page")
            val searchAgain = action(scene, "Search")
            val reloadAgain = action(scene, "Reload")
            assertTouch(loadNext, "Load Next Page")
            assertTouch(searchAgain, "Search")
            assertTouch(reloadAgain, "Reload")
            assertDisjoint(loadNext, searchAgain, "Load Next Page / Search")
            assertDisjoint(searchAgain, reloadAgain, "Search / Reload")
            capture(scene, "media-catalog-load-more-actions-360")
            loadNext.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, loadMores, "Load Next Page must fire once.")
            assertEquals(1, refreshes, "Earlier Reload counter must stay unchanged.")

            // An append failure retains the grid but must hide its floating filter as well.
            val work = crow.evilo.model.MediaItem(crow.evilo.model.MediaId("demo.plugin", MediaKind.MANGA, "one"),
                "Retained", "https://example.invalid/one")
            state = state.copy(items = listOf(work), hasNextPage = false)
            settle(scene)
            assertTrue(nodes(scene).any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Filter works") == true })
            state = state.copy(error = "Next page failed")
            settle(scene)
            assertNoSourceFilters(scene)
            assertTrue(nodes(scene).any { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open work" })

            state = MediaBrowserState(MediaKind.MANGA, error = "Unavailable category",
                filters = mapOf("available" to PluginFilterValue(toggle = true)))
            settle(scene)
            assertNoSourceFilters(scene)
            action(scene, "Clear filters").config[SemanticsActions.OnClick].action!!.invoke()
            assertEquals(emptyMap(), submittedFilters, "A rejected filter must not leave the user stuck on Retry.")

            state = MediaBrowserState(MediaKind.MANGA, page = MediaBrowserPage.SEARCH)
            settle(scene)
            assertNoSourceFilters(scene)
            assertTrue(nodes(scene).any { it.config.getOrNull(SemanticsActions.SetText) != null },
                "Search must open directly on the editor without a filter row.")
        } finally {
            scene.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    private fun assertNoSourceFilters(scene: ImageComposeScene) {
        assertTrue(nodes(scene).none { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Filter works" } == true ||
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Filter works") == true
        }, "Loading failures and a fresh search must not expose filtering.")
    }

    private fun action(scene: ImageComposeScene, label: String): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    }

    private fun assertTouch(node: SemanticsNode, label: String) {
        val bounds = node.boundsInRoot
        assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
        assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
    }

    private fun assertDisjoint(first: SemanticsNode, second: SemanticsNode, labels: String) {
        val a = first.boundsInRoot
        val b = second.boundsInRoot
        assertTrue(
            a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
            "$labels must not overlap: $a / $b",
        )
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

    private fun TestScope.settle(scene: ImageComposeScene, frames: Int = 30) {
        repeat(frames) {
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

    private class FakeSession(private val pub: String) : MediaSourceSession {
        override val verifiedPublisherId: String = pub
        override val source: MediaSource = object : MediaSource {
            override val descriptor = PluginDescriptor("demo.plugin", "Demo", "1.0", 1L,
                setOf(MediaKind.MANGA), listOf("en"))
            override suspend fun execute(operation: PluginOperation): PluginResult = PluginResult()
            override suspend fun close() = Unit
        }
        override fun approveImageRequest(url: String, headers: Map<String, String>) = SourceRequest(url, headers = headers)
        override suspend fun imageBytes(url: String, headers: Map<String, String>) = ByteArray(0)
        override fun externalStreamUrl(stream: MediaStream) = stream.url
        override suspend fun close() = Unit
    }
}
