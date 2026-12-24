package crow.evilo.feature.library

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class LibraryFilterSceneTest {
    @Test
    fun matchesLibraryFilterMatchesTitleAndAuthorsCaseInsensitively() {
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "w1"), "a".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Starlight Odyssey", listOf("Hana Sato", "Kenji Mori"))
        assertTrue(matchesLibraryFilter(work, ""))
        assertTrue(matchesLibraryFilter(work, "   "))
        assertTrue(matchesLibraryFilter(work, "starlight"))
        assertTrue(matchesLibraryFilter(work, "  ODYSSEY "))
        assertTrue(matchesLibraryFilter(work, "sato"))
        assertTrue(matchesLibraryFilter(work, "KENJI"))
        assertFalse(matchesLibraryFilter(work, "unmatched"))
    }

    @Test
    fun favoritesCategoryEmptyStateDiffersFromPopulatedShelfAndRendersFilter() = runTest {
        val store = MemoryMediaLibraryStore()
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "w1"), "a".repeat(64))
        store.setFavorite(MediaLibraryWorkSnapshot(key, "Starlight Odyssey", listOf("Hana Sato")), true)
        store.createCategory("Sci-Fi")

        val scene = ImageComposeScene(480, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                MyLibraryScreen(
                    section = MyLibrarySection.FAVORITES,
                    kind = MediaKind.MANGA,
                    library = store,
                    onOpen = { _, _ -> },
                )
            }
        }
        try {
            val allSignature = renderSignature(scene)
            assertTrue(allSignature != 0L)

            // Tap the "Sci-Fi" category chip (second chip on the category row, right after "All").
            val chipTap = Offset(130f, 72f)
            scene.sendPointerEvent(PointerEventType.Press, chipTap)
            renderSignature(scene)
            scene.sendPointerEvent(PointerEventType.Release, chipTap)
            val emptyCategorySignature = renderSignature(scene)
            assertNotEquals(allSignature, emptyCategorySignature, "Selecting an empty category should show its dedicated empty state.")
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
