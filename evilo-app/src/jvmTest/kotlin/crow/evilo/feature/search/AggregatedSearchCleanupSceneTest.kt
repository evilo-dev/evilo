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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.app.PluginSessionConnector
import crow.evilo.app.resources.*
import crow.evilo.feature.reader.CatalogDisplaySettingsStore
import crow.evilo.feature.reader.MediaSourceSession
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
import kotlinx.coroutines.CompletableDeferred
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class AggregatedSearchCleanupSceneTest {
    @Test
    fun actualSearchPageShowsCleanupErrorsAndPointerRetryLoadsTheCurrentQuery() = runTest {
        for ((width, dark) in listOf(360 to false, 960 to true)) {
            val fixture = Fixture(this, width, dark)
            try {
                enterFailedSearch(fixture)
                capture(fixture.scene, "search-cleanup-error-$width-$dark")
                assertTrue(fixture.hasText(CLOSE_FAILURE), "The actual page must show the failed cleanup instead of a stranded spinner.")
                assertTrue(fixture.hasText(fixture.summaryLabel), "The summary reports plugin/result counts, not searches that never ran.")
                val retries = fixture.retryButtons()
                assertEquals(2, retries.size)
                assertTrue(retries.all { it.config.getOrNull(SemanticsProperties.Disabled) == null })
                assertTrue(retries.all { it.boundsInRoot.height >= 47.5f },
                    "Retry actions need 48dp touch targets: ${retries.map { it.boundsInRoot }}")
                tap(fixture.scene, retries.first())
                settle(fixture.scene)
                assertTrue(fixture.retryStarted.isCompleted)
                assertEquals("second", fixture.lastRetryQuery)
                assertEquals(AggregatedPluginSearchStatus.LOADING, fixture.store.state.value.groups.first().status)
                fixture.retryRelease.complete(Unit)
                settle(fixture.scene)
                val retried = fixture.store.state.value.groups.first()
                assertEquals(AggregatedPluginSearchStatus.READY, retried.status)
                assertEquals(null, retried.error)
                assertEquals(1, fixture.retryButtons().size)
                assertEquals(mapOf("alpha.plugin" to 2, "beta.plugin" to 1), fixture.attempts)
                assertEquals(1, fixture.sessions.first { it.source.descriptor.id == "alpha.plugin" }.closeCalls)
                assertEquals(1, fixture.sessions.first { it.source.descriptor.id == "beta.plugin" }.closeCalls)
                assertEquals(0, fixture.httpRequests)
                capture(fixture.scene, "search-cleanup-retried-$width-$dark")
            } finally { fixture.close() }
        }
    }

    @Test
    fun disabledSearchPageKeepsTheLocalizedFallbackButDoesNotRetryOnPointerInput() = runTest {
        val fixture = Fixture(this, 360, false, failureMessage = "")
        try {
            enterFailedSearch(fixture)
            assertTrue(fixture.hasText(fixture.genericFailureLabel))
            assertTrue(fixture.store.state.value.groups.all { it.status == AggregatedPluginSearchStatus.ERROR && it.error == null })
            fixture.enabled = false
            settle(fixture.scene)
            val retries = fixture.retryButtons()
            assertEquals(2, retries.size)
            assertTrue(retries.all { it.config.getOrNull(SemanticsProperties.Disabled) != null })
            tap(fixture.scene, retries.first())
            settle(fixture.scene)
            assertFalse(fixture.retryStarted.isCompleted)
            assertEquals(mapOf("alpha.plugin" to 1, "beta.plugin" to 1), fixture.attempts)
            assertTrue(fixture.hasText(fixture.genericFailureLabel))
            capture(fixture.scene, "search-cleanup-disabled-fallback")
        } finally { fixture.close() }
    }

    private suspend fun TestScope.enterFailedSearch(fixture: Fixture) {
        fixture.initialize()
        fixture.store.search(MediaKind.MANGA, "first")
        fixture.store.awaitIdle()
        settle(fixture.scene)
        fixture.store.search(MediaKind.MANGA, "second")
        fixture.store.awaitIdle()
        settle(fixture.scene)
    }

    private class FakeSession(override val source: MediaSource, private val closeFailure: Exception?) : MediaSourceSession {
        override val verifiedManifestSha256 = "d".repeat(64)
        var closeCalls = 0
        override fun approveImageRequest(url: String, headers: Map<String, String>): SourceRequest = error("This scene must not request images.")
        override suspend fun imageBytes(url: String, headers: Map<String, String>): ByteArray = error("This scene must not request images.")
        override fun externalStreamUrl(stream: MediaStream) = stream.url
        override suspend fun close() { closeCalls++; closeFailure?.let { throw it } }
    }

    private class Fixture(scope: TestScope, width: Int, dark: Boolean, failureMessage: String = CLOSE_FAILURE) {
        val retryStarted = CompletableDeferred<Unit>()
        val retryRelease = CompletableDeferred<Unit>()
        val attempts = mutableMapOf<String, Int>()
        val sessions = mutableListOf<FakeSession>()
        var lastRetryQuery = ""
        var httpRequests = 0
        var enabled by mutableStateOf(true)
        var retryLabel = ""
        var genericFailureLabel = ""
        var summaryLabel = ""
        private val toasts = EviloToastState()
        private val transport = BoundedHttpTransport(HttpClient(MockEngine {
            httpRequests++
            error("This scene uses cached catalog metadata and must not send HTTP requests.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        private val records = MemoryPluginCatalogStore()
        private val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        private val catalog = PluginCatalogRepository(records, preferences, transport,
            HostDescriptor("1.0.0", 1, capabilities = setOf(HOST_MEDIA_CAPABILITY)))
        private val connector = PluginSessionConnector { plugin, release, _, _ ->
            val attempt = attempts.getOrElse(plugin.id) { 0 } + 1
            attempts[plugin.id] = attempt
            val source = object : MediaSource {
                override val descriptor = PluginDescriptor(plugin.id, plugin.name, release.version, release.versionCode,
                    release.kinds, release.languages, protocol = release.protocol)
                override suspend fun execute(operation: PluginOperation): PluginResult {
                    check(operation.operation == PluginOperationKind.SEARCH)
                    if (attempt > 1) {
                        lastRetryQuery = operation.query
                        retryStarted.complete(Unit)
                        retryRelease.await()
                    }
                    return PluginResult(hasNextPage = attempt == 1)
                }
                override suspend fun close() = Unit
            }
            FakeSession(source, if (attempt == 1) IllegalStateException(failureMessage) else null).also { sessions += it }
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
            val retry = stringResource(Res.string.source_retry)
            val genericFailure = stringResource(Res.string.source_load_failed_hint)
            val summary = stringResource(Res.string.global_search_summary, 2, 0)
            SideEffect { retryLabel = retry; genericFailureLabel = genericFailure; summaryLabel = summary }
            KoinIsolatedContext(container) {
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    EviloTheme(darkTheme = dark) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            GlobalSearchScreen(MediaKind.MANGA, dispatch = {}, enabled = enabled)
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
            catalog.state.value.listings.forEach { listing ->
                val release = listing.plugin.latestRelease
                catalog.recordInstallation(listing, release,
                    PluginDescriptor(listing.plugin.id, listing.plugin.name, release.version, release.versionCode,
                        release.kinds, release.languages, protocol = release.protocol), "d".repeat(64))
            }
        }
        fun retryButtons(): List<SemanticsNode> = allNodes(scene).filter { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == retryLabel } == true
        }.sortedBy { it.boundsInRoot.top }
        fun hasText(text: String): Boolean = allNodes(scene).any { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
        }
        suspend fun close() {
            retryRelease.complete(Unit)
            scene.close()
            store.close()
            displayStore.close()
            images.close()
            transport.close()
            container.close()
        }
    }

    private companion object {
        const val CLOSE_FAILURE = "Previous search session could not be closed."
        fun catalogDocument(): PluginCatalog {
            val release = PluginRelease(version = "1.0.0", versionCode = 1, kinds = setOf(MediaKind.MANGA), languages = listOf("en"),
                manifestUrl = "https://plugins.example.invalid/1/manifest.wlm", sourceUrl = "https://code.example.invalid/tree/${"a".repeat(40)}",
                sourceRevision = "a".repeat(40), sourceArchiveUrl = "https://plugins.example.invalid/1/sources.zip",
                sourceArchiveSha256 = "b".repeat(64), publishedAt = "2026-11-09T00:00:00Z")
            val plugins = listOf("alpha.plugin" to "Alpha", "beta.plugin" to "Beta").map { (id, name) ->
                CatalogPlugin(id = id, name = name, authors = listOf(PluginAuthor("Fixture author")), overseas = false,
                    languages = listOf("en"), kinds = setOf(MediaKind.MANGA), nsfw = false, description = "Scene fixture.",
                    sourceUrl = "https://code.example.invalid/plugin", iconUrl = "", version = "1.0.0",
                    createdAt = "2026-11-08T00:00:00Z", updatedAt = "2026-11-09T00:00:00Z", availableVersions = listOf(release))
            }
            return PluginCatalog(schemaVersion = PLUGIN_CATALOG_SCHEMA_VERSION, id = "scene.catalog", name = "Search source",
                description = "Cached scene fixture; no remote plugin is loaded.", updatedAt = "2026-11-09T00:00:00Z", plugins = plugins)
        }
        fun allNodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
            fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
            scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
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
        repeat(18) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(32)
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
