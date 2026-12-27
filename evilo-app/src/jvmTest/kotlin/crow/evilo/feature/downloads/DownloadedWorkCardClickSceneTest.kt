package crow.evilo.feature.downloads

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.unit.Density
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryOfflineDownloadStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class DownloadedWorkCardClickSceneTest {
    @Test
    fun stackedCardHeaderOpensOfflineWithoutSnatchingActionButtons() = runTest {
        val store = MemoryOfflineDownloadStore()
        val manager = OfflineDownloadManager(store, backgroundScope)
        val pub = "a".repeat(64)
        for (index in 0 until 2) {
            val id = MediaId("demo.plugin", MediaKind.MANGA, "work-$index")
            val key = MediaLibraryWorkKey("src", id, pub)
            store.saveChapter(
                workKey = key,
                pluginName = "Shared",
                item = MediaItem(id, "Offline Work $index", "https://example.invalid/$index"),
                chapter = MediaChapter(id, "ch-1", "Chapter 1", "https://example.invalid/$index/1"),
                chapterIndex = 0,
                textContent = "Offline text $index",
                pages = emptyList(),
            )
        }
        val dispatched = mutableListOf<PluginHomeIntent>()
        val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 1000, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f),
                LocalEviloToastState provides toasts) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        DownloadsScreen(dispatch = { dispatched += it }, manager = manager)
                    }
                }
            }
        }
        try {
            settle(scene)
            val heads = nodes(scene).filter { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.startsWith("Manga · Shared") } == true
            }
            assertEquals(2, heads.size, "Each stacked card header must be a labeled button target.")
            capture(scene, "downloaded-card-stacked")

            tap(scene, heads.first())
            settle(scene)
            assertEquals(1, dispatched.size)
            assertTrue(dispatched.single() is PluginHomeIntent.OpenOfflineWork)

            val readOffline = button(scene, "Read offline")
            assertTrue(readOffline.boundsInRoot.height >= 47.5f,
                "Read offline needs a 48dp touch target: ${readOffline.boundsInRoot}")
            tap(scene, readOffline)
            settle(scene)
            assertEquals(2, dispatched.size, "The Read offline action must still open the work once.")

            val delete = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Delete downloads" } == true
            }
            assertTrue(delete.boundsInRoot.width >= 47.5f && delete.boundsInRoot.height >= 47.5f,
                "Delete downloads needs a 48dp touch target: ${delete.boundsInRoot}")
            tap(scene, delete)
            settle(scene)
            assertEquals(2, dispatched.size, "Deleting downloads must not open the work.")
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains("Delete all downloaded chapters") } == true
            })
            assertEquals(2, store.works().first().size)
        } finally {
            scene.close()
            manager.close()
        }
    }

    @Test
    fun wideCardOpenAreaAndActionsAreIndependent() = runTest {
        val store = singleWorkStore()
        val manager = OfflineDownloadManager(store, backgroundScope)
        val dispatched = mutableListOf<PluginHomeIntent>()
        val scene = ImageComposeScene(640, 900, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        DownloadsScreen(dispatch = { dispatched += it }, manager = manager)
                    }
                }
            }
        }
        try {
            settle(scene)
            capture(scene, "downloaded-card-wide")
            val open = wideOpenArea(scene)
            assertEquals("Read offline", open.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertNoClickableAncestor(open, "Wide card open area")
            val read = button(scene, "Read offline")
            assertTrue(read.boundsInRoot.height >= 47.5f,
                "Read offline needs a 48dp touch target: ${read.boundsInRoot}")
            assertNoClickableAncestor(read, "Read offline")
            val delete = deleteButton(scene)
            assertTrue(delete.boundsInRoot.width >= 47.5f && delete.boundsInRoot.height >= 47.5f,
                "Delete downloads needs a 48dp touch target: ${delete.boundsInRoot}")
            assertNoClickableAncestor(delete, "Delete downloads")

            tap(scene, open)
            settle(scene)
            assertEquals(1, dispatched.size)
            assertTrue(dispatched.single() is PluginHomeIntent.OpenOfflineWork)

            tap(scene, read)
            settle(scene)
            assertEquals(2, dispatched.size)
            assertTrue(dispatched.last() is PluginHomeIntent.OpenOfflineWork)

            tap(scene, delete)
            settle(scene)
            assertEquals(2, dispatched.size, "Deleting a work must not open it.")
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains("Delete all downloaded chapters") } == true
            })
            assertEquals(1, store.works().first().size)
        } finally {
            scene.close()
            manager.close()
        }
    }

    @Test
    fun wideCardDisabledStateBlocksOpenAndActions() = runTest {
        val store = singleWorkStore()
        val manager = OfflineDownloadManager(store, backgroundScope)
        val dispatched = mutableListOf<PluginHomeIntent>()
        val scene = ImageComposeScene(640, 900, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        DownloadsScreen(dispatch = { dispatched += it }, enabled = false, manager = manager)
                    }
                }
            }
        }
        try {
            settle(scene)
            val open = wideOpenArea(scene)
            val read = button(scene, "Read offline")
            val delete = deleteButton(scene)
            for (node in listOf(open, read, delete)) {
                assertTrue(node.config.getOrNull(SemanticsProperties.Disabled) != null)
                tap(scene, node)
                settle(scene)
            }
            assertTrue(dispatched.isEmpty(), "Disabled downloads must not dispatch open or delete actions.")
            assertTrue(nodes(scene).none { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains("Delete all downloaded chapters") } == true
            })
        } finally {
            scene.close()
            manager.close()
        }
    }

    private fun singleWorkStore(): MemoryOfflineDownloadStore {
        val store = MemoryOfflineDownloadStore()
        val id = MediaId("demo.plugin", MediaKind.MANGA, "work-0")
        val key = MediaLibraryWorkKey("src", id, "a".repeat(64))
        kotlinx.coroutines.runBlocking {
            store.saveChapter(
                workKey = key,
                pluginName = "Shared",
                item = MediaItem(id, "Offline Work 0", "https://example.invalid/0"),
                chapter = MediaChapter(id, "ch-1", "Chapter 1", "https://example.invalid/0/1"),
                chapterIndex = 0,
                textContent = "Offline text 0",
                pages = emptyList(),
            )
        }
        return store
    }

    private fun wideOpenArea(scene: ImageComposeScene): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.startsWith("Manga · Shared") } == true
    }

    private fun deleteButton(scene: ImageComposeScene): SemanticsNode = nodes(scene).first { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Delete downloads" } == true
    }

    private fun assertNoClickableAncestor(node: SemanticsNode, label: String) {
        var parent = node.parent
        while (parent != null) {
            assertTrue(parent.config.getOrNull(SemanticsActions.OnClick) == null, "$label must not be nested in a clickable node.")
            parent = parent.parent
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun button(scene: ImageComposeScene, label: String): SemanticsNode = nodes(scene).first { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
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
