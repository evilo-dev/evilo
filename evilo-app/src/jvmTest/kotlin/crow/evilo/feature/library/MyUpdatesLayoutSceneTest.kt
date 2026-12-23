package crow.evilo.feature.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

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
