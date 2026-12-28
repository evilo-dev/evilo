package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import crow.evilo.ui.EviloTheme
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

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderPageJumpPositionSceneTest {
    @Test
    fun requestedPageJumpsPagedAndContinuousTextAndReportsConsistentPositionAndVisibleText() = runTest {
        val paragraph = "The reader can jump directly to any measured page without dragging the progress slider. ".repeat(6) + "\n\n"
        val text = buildString { repeat(55) { append("Paragraph $it: ").append(paragraph) } }
        for (layout in listOf(ReaderLayout.PAGED, ReaderLayout.CONTINUOUS)) {
            val settings = ReaderSettings(layout = layout, direction = ReaderDirection.VERTICAL,
                textSizeSp = 18, textMarginDp = 16, paragraphSpacingDp = 8)
            var requestedPage by mutableStateOf<Int?>(null)
            val positions = mutableListOf<NovelReaderPosition>()
            val visibleText = mutableListOf<Int>()
            val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        NovelReaderContent(
                            text = text,
                            contentRevision = "chapter",
                            settings = settings,
                            fontRevision = "system",
                            requestedPage = requestedPage,
                            active = true,
                            onPosition = { positions += it },
                            onTap = {},
                            onVisibleText = { visibleText += it },
                        )
                    }
                }
            }
            try {
                settle(scene)
                val initial = positions.lastOrNull() ?: error("$layout must report its initial position")
                assertTrue(initial.pageCount >= 4, "$layout needs several pages to jump; got ${initial.pageCount}")
                val target = (initial.pageCount / 2).coerceAtLeast(2)
                requestedPage = target
                settle(scene)
                val jumped = positions.last()
                assertEquals(target, jumped.pageIndex, "$layout jump must land on the requested page.")
                assertEquals(initial.pageCount, jumped.pageCount)
                assertTrue(visibleText.isNotEmpty(), "$layout jump must keep reporting visible text.")
                val character = visibleText.last()
                assertTrue(character in jumped.pageStart until jumped.pageEnd,
                    "$layout visible text character $character must be inside page ${jumped.pageStart}..${jumped.pageEnd}.")
                assertTrue(jumped.anchor.textCharacter in jumped.pageStart until jumped.pageEnd)
                capture(scene, "reader-page-jump-${layout.name.lowercase()}-360")

                requestedPage = null
                settle(scene)
                val other = if (target != 0) target - 1 else 1
                requestedPage = other
                settle(scene)
                assertEquals(other, positions.last().pageIndex, "$layout must follow a second requested page.")

                requestedPage = null
                settle(scene)
                requestedPage = target
                settle(scene)
                assertEquals(target, positions.last().pageIndex,
                    "$layout must allow jumping back to a previously consumed target page.")
            } finally {
                scene.close()
            }
        }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(40) {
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
            image.encodeToData(EncodedImageFormat.PNG)?.use { data ->
                File(directory, "$name.png").writeBytes(data.bytes)
            }
        }
    }
}
