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

            tap(scene, button(scene, "Read offline"))
            settle(scene)
            assertEquals(2, dispatched.size, "The Read offline action must still open the work once.")

            val delete = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Delete downloads" } == true
            }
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
