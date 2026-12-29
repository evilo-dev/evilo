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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.feature.downloads.OfflineDownloadManager
import crow.evilo.feature.library.MediaLibraryFavorite
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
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
import crow.evilo.storage.MemoryOfflineDownloadStore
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class, ExperimentalSharedTransitionApi::class)
class MediaDetailsFavoriteActionsSceneTest {
    private class Env(scope: TestScope, val library: MediaLibraryStore, fontScale: Float = 1f) {
        val itemId = MediaId("demo.plugin", MediaKind.MANGA, "favorite-actions")
        val item = MediaItem(itemId, "Favorite Manga", "https://example.invalid/favorite-actions")
        val chapters = listOf(MediaChapter(itemId, "ch-1", "First", "https://example.invalid/1"))
        val pub = "f".repeat(64)
        val workKey = MediaLibraryWorkKey("src", itemId, pub)
        val work = MediaLibraryWorkSnapshot(workKey, "Favorite Manga", listOf("Hana Sato"))
        private val transport = BoundedHttpTransport(HttpClient(MockEngine {
            error("This scene must not request images or network.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        private val images = EviloImages(PlatformContext.INSTANCE, transport)
        private val session = FakeSession(pub)
        private val sessionImages = images.sessionImages(session)
        private val downloadManager = OfflineDownloadManager(MemoryOfflineDownloadStore(), scope.backgroundScope)
        private val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 1000, coroutineContext = scope.backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts,
                LocalDensity provides Density(1f, fontScale)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SharedTransitionLayout {
                            MediaDetails(
                                state = MediaBrowserState(
                                    kind = MediaKind.MANGA,
                                    page = MediaBrowserPage.DETAILS,
                                    selectedItem = item,
                                    chapters = chapters,
                                    chapterIndex = 0,
                                    detailsLoaded = true,
                                ),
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
                                library = library,
                                work = work,
                                sourceName = "Demo source",
                                downloadSession = session,
                                downloadManager = downloadManager,
                            )
                        }
                    }
                }
            }
        }

        suspend fun close() {
            scene.close()
            downloadManager.close()
            sessionImages.close()
            images.close()
            transport.close()
        }
    }

    @Test
    fun favoriteAndCategoryActionsShareCompactPillsWithoutOverlapAndActOnce() = runTest {
        val store = MemoryMediaLibraryStore()
        val env = Env(this, store)
        store.setFavorite(env.work, true)
        try {
            settle(env.scene)
            val favorite = textAction(env.scene, "Remove from favorites")
            val categories = textAction(env.scene, "Categories")
            listOf("Remove from favorites" to favorite, "Categories" to categories).forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.height >= 39.5f, "$label must share the compact 40dp action height: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
            }
            assertDisjoint(favorite, categories, "Favorite / Categories")
            capture(env.scene, "media-details-favorite-actions-360")

            categories.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(env.scene)
            assertTrue(nodes(env.scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Assign categories" } == true
            }, "Categories must open the assignment dialog once.")
            val cancel = textAction(env.scene, "Cancel")
            cancel.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(env.scene)

            val currentFavorite = textAction(env.scene, "Remove from favorites")
            currentFavorite.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(env.scene)
            assertEquals(null, store.favorite(env.workKey).first(), "Favorite toggle must remove the favorite once.")
        } finally {
            env.close()
        }
    }

    @Test
    fun favoriteReadFailureButtonSharesCompactPillAndRetriesOnce() = runTest {
        val base = MemoryMediaLibraryStore()
        var attempts = 0
        val failing = object : MediaLibraryStore by base {
            override fun favorite(key: MediaLibraryWorkKey): Flow<MediaLibraryFavorite?> = flow {
                attempts++
                if (attempts == 1) error("Offline favorite fixture.")
                emit(null)
            }
        }
        val env = Env(this, failing, fontScale = 1.6f)
        try {
            settle(env.scene)
            val retry = textAction(env.scene, "Saved works could not be accessed. Try again.")
            val bounds = retry.boundsInRoot
            assertTrue(bounds.height >= 39.5f, "Favorite retry must keep at least the compact action height: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Favorite retry outside 360dp: $bounds")
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            nodes(env.scene).forEach { node ->
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            }
            val label = layouts.single { it.layoutInput.text.text == "Saved works could not be accessed. Try again." }
            assertTrue(!label.multiParagraph.didExceedMaxLines && !label.isLineEllipsized(label.lineCount - 1),
                "Favorite failure action must show its full label at 360dp and 1.6x font scale.")
            capture(env.scene, "media-details-favorite-retry-360")
            retry.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(env.scene)
            assertEquals(1, attempts - 1, "Favorite retry must retry the read once.")
            assertNotNull(textActionOrNull(env.scene, "Add to favorites"),
                "Successful retry must recover the favorite toggle.")
        } finally {
            env.close()
        }
    }

    private fun textAction(scene: ImageComposeScene, label: String): SemanticsNode =
        textActionOrNull(scene, label) ?: error("Missing action $label")

    private fun textActionOrNull(scene: ImageComposeScene, label: String): SemanticsNode? =
        nodes(scene).firstOrNull { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true)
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
