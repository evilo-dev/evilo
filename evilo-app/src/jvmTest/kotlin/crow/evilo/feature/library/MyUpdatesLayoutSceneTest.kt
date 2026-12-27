package crow.evilo.feature.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class MyUpdatesLayoutSceneTest {
    @Test
    fun updatesScreenRendersCleanlyAcrossEmptyPopulatedAndCheckingPhases() = runTest {
        val store = MemoryMediaLibraryStore()
        var refreshState by mutableStateOf(MyUpdatesPresentation())
        val scene = ImageComposeScene(480, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                MyLibraryScreen(
                    section = MyLibrarySection.UPDATES,
                    kind = MediaKind.MANGA,
                    library = store,
                    onOpen = { _, _ -> },
                    refresh = refreshState,
                    onRefresh = {},
                )
            }
        }
        try {
            val emptySignature = renderSignature(scene)
            assertTrue(emptySignature != 0L, "Empty Updates screen should render visible empty-state artwork.")

            val key = MediaLibraryWorkKey("official", MediaId("manga-plugin", MediaKind.MANGA, "work-1"), "a".repeat(64))
            val work = MediaLibraryWorkSnapshot(key, "Starlight Chronicles", listOf("Author A"))
            store.setFavorite(work, true)
            val fav = store.favoritesForRefresh().single()
            store.applyChapterList(key, fav.generation, listOf(MediaLibraryChapter("ch-1", "Chapter 1")))
            store.applyChapterList(
                key,
                fav.generation,
                listOf(MediaLibraryChapter("ch-1", "Chapter 1"), MediaLibraryChapter("ch-2", "Chapter 2")),
            )

            val populatedSignature = renderSignature(scene)
            assertNotEquals(emptySignature, populatedSignature, "Populated date-grouped updates feed should visually replace the empty state.")

            refreshState = MyUpdatesPresentation(running = true, completed = 1, total = 3)
            val checkingSignature = renderSignature(scene)
            assertNotEquals(populatedSignature, checkingSignature, "Active check should expand the animated status banner.")

            refreshState = MyUpdatesPresentation(
                running = false,
                newChapterCount = 1,
                failureCount = 3,
                failures = List(3) { idx -> MyUpdateFailure("Work $idx", "Failed $idx") },
            )
            val summarySignature = renderSignature(scene)
            assertNotEquals(checkingSignature, summarySignature, "Completed check summary and failures should render smoothly.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun failuresToggleMeets48dpAndTogglesLabelOnce() = runTest {
        val store = MemoryMediaLibraryStore()
        val refresh = MyUpdatesPresentation(
            running = false,
            newChapterCount = 0,
            failureCount = 4,
            failures = List(4) { idx -> MyUpdateFailure("Work $idx", "Failed $idx") },
        )
        val scene = ImageComposeScene(360, 900, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                MyLibraryScreen(
                    section = MyLibrarySection.UPDATES,
                    kind = MediaKind.MANGA,
                    library = store,
                    onOpen = { _, _ -> },
                    refresh = refresh,
                    onRefresh = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        try {
            settle(scene)
            val show = toggleNode(scene, "Show all check failures")
            val bounds = show.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Failures toggle needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Toggle outside 360dp: $bounds")
            assertTrue(bounds.top >= -0.5f && bounds.bottom <= 900.5f, "Toggle clipped: $bounds")
            capture(scene, "updates-failures-toggle-360")
            show.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            val hide = toggleNode(scene, "Show fewer check failures")
            assertTrue(hide.boundsInRoot.height >= 47.5f, "Hide toggle needs a 48dp touch target: ${hide.boundsInRoot}")
            assertEquals(1, toggleCount(scene), "Exactly one failures toggle should remain visible.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun failureRowRetryMeets48dpAndFiresOnce() = runTest {
        val store = MemoryMediaLibraryStore()
        var retries = 0
        val refresh = MyUpdatesPresentation(
            running = false,
            newChapterCount = 0,
            failureCount = 3,
            failures = listOf(
                MyUpdateFailure(
                    label = "Work 0",
                    message = "Failed 0",
                    actionLabel = "Retry Work 0",
                    onAction = { retries++ },
                ),
                MyUpdateFailure("Work 1", "Failed 1"),
                MyUpdateFailure("Work 2", "Failed 2"),
            ),
        )
        val scene = ImageComposeScene(360, 900, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                MyLibraryScreen(
                    section = MyLibrarySection.UPDATES,
                    kind = MediaKind.MANGA,
                    library = store,
                    onOpen = { _, _ -> },
                    refresh = refresh,
                    onRefresh = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        try {
            settle(scene)
            val retry = toggleNode(scene, "Retry Work 0")
            val bounds = retry.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Failure retry needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Failure retry outside 360dp: $bounds")
            assertTrue(bounds.top >= -0.5f && bounds.bottom <= 900.5f, "Failure retry clipped: $bounds")
            capture(scene, "updates-failure-retry-360")
            retry.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, retries)
        } finally {
            scene.close()
        }
    }

    private fun toggleNode(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun toggleCount(scene: ImageComposeScene): Int = nodes(scene).count { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Text)?.any {
                it.text == "Show all check failures" || it.text == "Show fewer check failures"
            } == true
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
            advanceTimeBy(32)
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

    private fun TestScope.renderSignature(scene: ImageComposeScene): Long {
        repeat(8) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(32)
        }
        runCurrent()
        return scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            val pixels = image.toComposeImageBitmap().toPixelMap()
            var hash = 1125899906842597L
            for (y in 0 until pixels.height step 16) {
                for (x in 0 until pixels.width step 16) {
                    val p = pixels[x, y]
                    hash = hash * 31L + (p.red * 255).toInt() + (p.green * 255).toInt() * 3 + (p.blue * 255).toInt() * 7
                }
            }
            hash
        }
    }
}
