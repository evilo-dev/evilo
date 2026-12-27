package crow.evilo.feature.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class HistoryVideoSceneTest {
    @Test
    fun historyVideoCaptionFormatsProgressWithoutChapterId() {
        fun position(
            positionMs: Long?,
            durationMs: Long? = null,
            completed: Boolean = false,
        ) = MediaLibraryPosition(
            chapterId = "opaque-episode-internal-42",
            videoPositionMs = positionMs,
            videoDurationMs = durationMs,
            videoCompleted = completed,
            updatedAtEpochMillis = 1_700_000_000_000L,
        )

        val completed = historyVideoCaption(position(120_000, 120_000, completed = true), "Watched")
        assertEquals("Watched", completed)
        assertFalse(completed.orEmpty().contains("opaque-episode"))
        assertEquals("00:30 / 02:00", historyVideoCaption(position(30_000, 120_000), "Watched"))
        assertEquals("00:30", historyVideoCaption(position(30_000), "Watched"))
        assertEquals("1:02:03 / 2:00:00", historyVideoCaption(position(3_723_000, 7_200_000), "Watched"))
        assertNull(historyVideoCaption(position(null), "Watched"))
    }

    @Test
    fun historyShowsReadableVideoProgressAndKeepsResumeTarget() = runTest {
        val store = MemoryMediaLibraryStore()
        val pub = "b".repeat(64)
        val progressId = MediaId("demo.plugin", MediaKind.ANIME, "video-progress")
        val watchedId = MediaId("demo.plugin", MediaKind.ANIME, "video-watched")
        val progressKey = MediaLibraryWorkKey("src", progressId, pub)
        val watchedKey = MediaLibraryWorkKey("src", watchedId, pub)
        val progressWork = MediaLibraryWorkSnapshot(progressKey, "In Progress Episode", listOf("Hana Sato"))
        val watchedWork = MediaLibraryWorkSnapshot(watchedKey, "Completed Episode", listOf("Hana Sato"))
        val chapterId = "opaque-episode-internal-42"
        store.savePosition(
            work = progressWork,
            position = MediaLibraryPosition(
                chapterId = chapterId,
                videoPositionMs = 30_000L,
                videoDurationMs = 120_000L,
                updatedAtEpochMillis = 1_700_000_100_000L,
            ),
            readAtEpochMillis = 1_700_000_100_000L,
        )
        store.savePosition(
            work = watchedWork,
            position = MediaLibraryPosition(
                chapterId = chapterId,
                videoPositionMs = 120_000L,
                videoDurationMs = 120_000L,
                videoCompleted = true,
                updatedAtEpochMillis = 1_700_000_000_000L,
            ),
            readAtEpochMillis = 1_700_000_000_000L,
        )
        val opened = mutableListOf<Pair<MediaLibraryWorkSnapshot, MediaLibraryOpenTarget>>()
        val scene = ImageComposeScene(360, 900, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    MyLibraryScreen(
                        section = MyLibrarySection.HISTORY,
                        kind = MediaKind.ANIME,
                        library = store,
                        onOpen = { work, target -> opened += work to target },
                    )
                }
            }
        }
        try {
            settle(scene)
            assertTrue(hasText(scene, "In Progress Episode"))
            assertTrue(hasText(scene, "Completed Episode"))
            assertTrue(hasText(scene, "00:30 / 02:00"))
            assertTrue(hasText(scene, "Watched"))
            assertTrue(nodes(scene).none { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(chapterId) } == true ||
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.contains(chapterId) } == true
            }, "Opaque chapter IDs must not appear in history rows.")
            capture(scene, "history-video-captions-360")

            val resume = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)
                        ?.any { it == "Resume In Progress Episode" } == true
            }
            val remove = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)
                        ?.any { it == "Remove In Progress Episode from history" } == true
            }
            val resumeBounds = resume.boundsInRoot
            assertTrue(resumeBounds.height >= 47.5f, "Resume needs a 48dp touch target: $resumeBounds")
            assertTrue(resumeBounds.left >= -0.5f && resumeBounds.right <= 360.5f, "Resume outside 360dp: $resumeBounds")
            val removeBounds = remove.boundsInRoot
            assertTrue(
                resumeBounds.right <= removeBounds.left + 0.5f || removeBounds.right <= resumeBounds.left + 0.5f ||
                    resumeBounds.bottom <= removeBounds.top + 0.5f || removeBounds.bottom <= resumeBounds.top + 0.5f,
                "Resume and Remove targets must not overlap: $resumeBounds vs $removeBounds",
            )
            capture(scene, "history-resume-actions-360")
            tap(scene, resume)
            settle(scene)
            assertEquals(1, opened.size)
            assertEquals(MediaLibraryOpenTarget.Resume, opened.single().second)
            assertEquals(progressWork.key, opened.single().first.key)
        } finally {
            scene.close()
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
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
