package crow.evilo.feature.reader

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.model.MediaStream
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.plugin.api.MediaSource
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginDescriptor
import crow.evilo.plugin.api.PluginOperation
import crow.evilo.plugin.api.PluginResult
import crow.evilo.plugin.api.SourceRequest
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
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
class MediaDetailsEmptyActionsSceneTest {
    @Test
    fun emptyStateActionsShareCompactPillsAndActOnce() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.MANGA, "empty-actions")
        val item = MediaItem(itemId, "Empty Actions", "https://example.invalid/work")
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val sessionImages = images.sessionImages(FakeSession("e".repeat(64)))
        val toasts = EviloToastState()
        var retries = 0
        val state = MediaBrowserState(
            kind = MediaKind.MANGA,
            page = MediaBrowserPage.DETAILS,
            selectedItem = item,
            chapters = emptyList(),
            detailsLoaded = true,
        )
        val current = androidx.compose.runtime.mutableStateOf(state.copy(busy = true, detailsLoaded = false))
        val scene = ImageComposeScene(360, 900, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaDetails(
                                state = current.value,
                                images = sessionImages,
                                onChapter = {},
                                pagePadding = 16.dp,
                                onPluginDetails = null,
                                onRetry = { retries++ },
                                coverTransitions = this,
                                shareCovers = false,
                                configuration = PluginConfiguration(),
                                onAccess = {},
                                onAccessInteraction = { _, _ -> },
                                onInteraction = {},
                                onResume = {},
                                library = MemoryMediaLibraryStore(),
                                work = null,
                                sourceName = "Demo source",
                            )
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            val progress = nodes(scene).single {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Loading content…") == true
            }
            val progressBounds = progress.boundsInRoot
            assertTrue(progressBounds.height in 120f..300f, "Only the pending chapter rows should shimmer.")
            assertEquals(16f, progressBounds.left, .5f)
            assertTrue(nodes(scene).any { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null },
                "The placeholders expose one progress announcement to accessibility services.")
            val titleTop = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == item.title } == true
            }.boundsInRoot.top
            val details = state.copy(selectedItem = item.copy(tags = listOf("Adventure"),
                description = "An unusually long description. ".repeat(20)))
            current.value = details.copy(busy = true)
            settle(scene)
            val chapterArea = nodes(scene).single {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Loading content…") == true
            }.boundsInRoot
            assertEquals(progressBounds.width, chapterArea.width)
            assertEquals(progressBounds.height, chapterArea.height)
            assertTrue(chapterArea.top > progressBounds.top, "Late metadata belongs before the pending chapters.")
            assertEquals(titleTop, nodes(scene).first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == item.title } == true
            }.boundsInRoot.top, "The title must not shift while chapters are pending.")
            current.value = details
            settle(scene)
            assertEquals(titleTop, nodes(scene).first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == item.title } == true
            }.boundsInRoot.top)
            val reload = scene.action("Reload")
            assertCompact(reload, "Reload")
            capture(scene, "media-details-empty-reload-360")
            reload.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, retries, "Reload must trigger its callback once.")
        } finally {
            scene.close()
        }

        val chapters = (0 until DETAIL_CHAPTER_FILTER_THRESHOLD + 1).map { index ->
            MediaChapter(itemId, "ch-$index", "Chapter ${index + 1}", "https://example.invalid/$index")
        }
        val filterScene = ImageComposeScene(360, 1000, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaDetails(
                                state = state.copy(chapters = chapters, chapterListComplete = true),
                                images = sessionImages,
                                onChapter = {},
                                pagePadding = 16.dp,
                                onPluginDetails = null,
                                onRetry = {},
                                coverTransitions = this,
                                shareCovers = false,
                                configuration = PluginConfiguration(),
                                onAccess = {},
                                onAccessInteraction = { _, _ -> },
                                onInteraction = {},
                                onResume = {},
                                library = MemoryMediaLibraryStore(),
                                work = null,
                                sourceName = "Demo source",
                            )
                        }
                    }
                }
            }
        }
        try {
            settle(filterScene)
            val field = nodes(filterScene).first { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertTrue(field.config.getOrNull(SemanticsActions.SetText)?.action
                ?.invoke(AnnotatedString("zzz")) == true, "Chapter filter must accept input.")
            settle(filterScene)
            val clear = filterScene.action("Clear filters")
            assertCompact(clear, "Clear filters")
            capture(filterScene, "media-details-filter-empty-clear-360")
            clear.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(filterScene)
            assertTrue(nodes(filterScene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Chapter 1" } == true
            }, "Clearing the chapter filter must restore the chapter list once.")
            assertTrue(nodes(filterScene).none { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Clear filters" } == true
            })
        } finally {
            filterScene.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    @Test
    fun chapterFailureShowsTheSharedRetryActionAndCauseAndRetriesOnce() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.MANGA, "failure-actions")
        val item = MediaItem(itemId, "Failure Actions", "https://example.invalid/work")
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val sessionImages = images.sessionImages(FakeSession("f".repeat(64)))
        val toasts = EviloToastState()
        var retries = 0
        val scene = ImageComposeScene(360, 900, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaDetails(
                                state = MediaBrowserState(
                                    kind = MediaKind.MANGA,
                                    page = MediaBrowserPage.DETAILS,
                                    selectedItem = item,
                                    chapters = emptyList(),
                                    detailsLoaded = true,
                                    error = "Fixture chapter failure",
                                ),
                                images = sessionImages,
                                onChapter = {},
                                pagePadding = 16.dp,
                                onPluginDetails = null,
                                onRetry = { retries++ },
                                coverTransitions = this,
                                shareCovers = false,
                                configuration = PluginConfiguration(),
                                onAccess = {},
                                onAccessInteraction = { _, _ -> },
                                onInteraction = {},
                                onResume = {},
                                library = MemoryMediaLibraryStore(),
                                work = null,
                                sourceName = "Demo source",
                            )
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            val retry = scene.action("Retry")
            assertTrue(retry.boundsInRoot.height >= 47.5f, "Page failure Retry needs a 48dp target.")
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Fixture chapter failure" } == true
            })
            capture(scene, "media-details-chapter-failure-retry-360")
            retry.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, retries, "Chapter failure Retry must trigger its callback once.")
        } finally {
            scene.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    @Test
    fun resumePositionFailureRetrySharesCompactPillAndRetriesOnce() = runTest {
        val itemId = MediaId("demo.plugin", MediaKind.MANGA, "resume-failure-actions")
        val item = MediaItem(itemId, "Resume Failure Actions", "https://example.invalid/work")
        val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val sessionImages = images.sessionImages(FakeSession("e".repeat(64)))
        val toasts = EviloToastState()
        var retries = 0
        val scene = ImageComposeScene(360, 900, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaDetails(
                                state = MediaBrowserState(
                                    kind = MediaKind.MANGA,
                                    page = MediaBrowserPage.DETAILS,
                                    selectedItem = item,
                                    chapters = emptyList(),
                                    detailsLoaded = true,
                                    resumePositionFailure = ResumePositionFailure(
                                        MediaLibraryWorkKey("src", itemId, "e".repeat(64)), false),
                                ),
                                images = sessionImages,
                                onChapter = {},
                                pagePadding = 16.dp,
                                onPluginDetails = null,
                                onRetry = { retries++ },
                                coverTransitions = this,
                                shareCovers = false,
                                configuration = PluginConfiguration(),
                                onAccess = {},
                                onAccessInteraction = { _, _ -> },
                                onInteraction = {},
                                onResume = {},
                                library = MemoryMediaLibraryStore(),
                                work = null,
                                sourceName = "Demo source",
                            )
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any {
                    it.text == "Could not load the saved reading position. Try again."
                } == true
            }, "The resume failure message must remain visible.")
            val retry = scene.action("Retry")
            assertCompact(retry, "Retry")
            capture(scene, "media-details-resume-failure-retry-360")
            retry.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, retries, "Resume failure Retry must trigger its callback once.")
        } finally {
            scene.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    private fun assertCompact(node: SemanticsNode, label: String) {
        val bounds = node.boundsInRoot
        assertTrue(bounds.height >= 39.5f, "$label must share the compact 40dp action height: $bounds")
        assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
    }

    private fun ImageComposeScene.action(label: String): SemanticsNode =
        nodes(this).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(24) {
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
