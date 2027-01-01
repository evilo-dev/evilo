package crow.evilo.feature.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class LibraryTypographySceneTest {
    @Test
    fun historyUsesSectionHeaderCountBadgeAndFriendlyDateLabels() = runTest {
        val library = MemoryMediaLibraryStore()
        val key = MediaLibraryWorkKey("src", MediaId("p1", MediaKind.MANGA, "w1"), "a".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Starlight Odyssey", listOf("Hana Sato"), pluginName = "Local reader")
        val readAt = kotlin.time.Instant.parse("2000-01-02T12:00:00Z").toEpochMilliseconds()
        library.writeReading(work, MediaLibraryPosition("ch-1", updatedAtEpochMillis = readAt), readAtEpochMillis = readAt)
        val day = readAt.libraryDay()
        val date = LocalDate.parse(day)
        val expectedDateLabel = "${MONTHS[date.month.ordinal]} ${date.day}, ${date.year}"
        val scene = ImageComposeScene(420, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    MyLibraryScreen(MyLibrarySection.HISTORY, MediaKind.MANGA, library, { _, _ -> })
                }
            }
        }
        try {
            settle(scene)
            assertTrue(scene.hasText("Reading history"), "History uses a section head title instead of a bare row.")
            assertTrue(scene.hasText("1"), "The entry count is shown as a compact badge.")
            assertTrue(scene.hasText("Clear history"))
            assertTrue(scene.hasText(expectedDateLabel), "Date groups should use a localized friendly date.")
            assertFalse(scene.hasText(day), "Raw ISO dates must not be used as section headings.")
            assertFalse(scene.hasText("Total: 1"))
            assertTrue(scene.hasText("Starlight Odyssey"))
            assertTrue(scene.hasText("Hana Sato"))
            assertTrue(scene.hasText("Local reader"))
        } finally {
            scene.close()
        }
    }

    private fun TestScope.settle(scene: ImageComposeScene, frames: Int = 12) {
        repeat(frames) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
            runCurrent()
        }
        runCurrent()
    }

    private fun ImageComposeScene.hasText(text: String): Boolean = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }.any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private companion object {
        val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    }
}
