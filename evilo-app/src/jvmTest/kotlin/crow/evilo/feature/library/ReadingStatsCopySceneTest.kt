package crow.evilo.feature.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReadingStatsCopySceneTest {
    @Test
    fun copySummaryWritesCurrentRangeAndShowsToast() = runTest {
        val store = MemoryMediaLibraryStore()
        store.recordReadingActivity(
            day = "2026-12-25",
            kind = MediaKind.MANGA,
            durationDeltaMillis = 20 * 60_000L,
            chaptersDelta = 2,
            sessionsDelta = 1,
            updatedAtEpochMillis = 1_700_000_000_000L,
        )
        store.recordReadingActivity(
            day = "2026-12-15",
            kind = MediaKind.NOVEL,
            durationDeltaMillis = 10 * 60_000L,
            chaptersDelta = 1,
            sessionsDelta = 1,
            updatedAtEpochMillis = 1_700_000_000_000L,
        )
        val toasts = EviloToastState()
        var copied: String? = null
        val clipboard = object : ClipboardManager {
            override fun setText(annotatedString: AnnotatedString) {
                copied = annotatedString.text
            }

            override fun getText(): AnnotatedString? = copied?.let(::AnnotatedString)
        }
        val scene = ImageComposeScene(360, 1200, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    CompositionLocalProvider(
                        LocalEviloToastState provides toasts,
                        LocalClipboardManager provides clipboard,
                    ) {
                        ReadingStatsScreen(library = store, todayProvider = { "2026-12-25" })
                    }
                }
            }
        }
        try {
            settle(scene)
            capture(scene, "stats-copy-summary-360")
            val copy = button(scene, "Copy summary")
            val clear = button(scene, "Clear statistics")
            assertTrue(copy.boundsInRoot.right <= 360f && clear.boundsInRoot.right <= 360f)
            assertTrue(copy.boundsInRoot.right <= clear.boundsInRoot.left + 0.5f)
            copy.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            val text = assertNotNull(copied, "Copy summary must write to the clipboard.")
            assertTrue(text.contains("Reading statistics"))
            assertTrue(text.contains("Total time: 30m"))
            assertTrue(text.contains("Chapters / episodes: 3"))
            assertTrue(text.contains("Active days: 2"))
            assertTrue(text.contains("Sessions: 2"))
            assertTrue(text.contains("By media type"))
            assertTrue(text.contains("20m · Manga · 2 chapters · 1 sessions"))
            assertTrue(text.contains("10m · Novels · 1 chapters · 1 sessions"))
            assertTrue(text.contains("Last 14 days: 30m · 2 active days · 3 chapters"))
            assertTrue(!text.contains("2026-12-25 ·"), "Unselected days must not add a day detail line.")
            assertEquals("Reading summary copied.", toasts.current?.message)

            tap(scene, option(scene, "7d").boundsInRoot.center)
            settle(scene)
            button(scene, "Copy summary").config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            val weekly = copied.orEmpty()
            assertTrue(weekly.contains("Last 7 days: 20m · 1 active days · 2 chapters"),
                "Recent summary must follow the selected range: $weekly")
            assertTrue(weekly.contains("Total time: 30m"), "Cumulative total must not change with the chart range.")

            tap(scene, dayBar(scene, "2026-12-25").boundsInRoot.center)
            settle(scene)
            button(scene, "Copy summary").config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertTrue(copied.orEmpty().contains("2026-12-25 · 20m · 2 chapters"),
                "Selected day detail must be appended to the copied summary.")
            tap(scene, dayBar(scene, "2026-12-25").boundsInRoot.center)
            settle(scene)
            button(scene, "Copy summary").config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertTrue(!copied.orEmpty().contains("2026-12-25 ·"),
                "Clearing the selected day must remove the day detail line.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun emptyStatsExposeNoCopyAction() = runTest {
        val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 600, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    ReadingStatsScreen(library = MemoryMediaLibraryStore(), todayProvider = { "2026-12-25" })
                }
            }
        }
        try {
            settle(scene)
            assertTrue(nodes(scene).none { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Copy summary" } == true
            })
        } finally {
            scene.close()
        }
    }

    private fun button(scene: ImageComposeScene, label: String): SemanticsNode = nodes(scene).first { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    }

    private fun dayBar(scene: ImageComposeScene, day: String): SemanticsNode = nodes(scene).first { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("$day (") } == true
    }

    private fun option(scene: ImageComposeScene, label: String): SemanticsNode = nodes(scene).first { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.tap(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(20) {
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
