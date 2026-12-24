package crow.evilo.feature.library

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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class LibraryCategoryDialogsSceneTest {
    @Test
    fun workCategoriesDialogSyncsDelayedFavoriteCategoryEmissionsInsteadOfStickingToInitialEmpty() = runTest {
        val base = MemoryMediaLibraryStore()
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "w1"), "a".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Delayed Work", listOf("Author"))
        val cat1 = base.createCategory("Sci-Fi")
        base.createCategory("Fantasy")
        base.setFavorite(work, true)
        base.setFavoriteCategories(key, setOf(cat1.id))

        // Simulate Room's async DB emission arriving after the first Compose frame.
        val delayedStore = object : MediaLibraryStore by base {
            override fun favoriteCategoryIds(key: MediaLibraryWorkKey): Flow<Set<Long>> = flow {
                delay(150)
                emit(setOf(cat1.id))
            }
        }

        val scene = ImageComposeScene(480, 640, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                WorkCategoriesDialog(
                    library = delayedStore,
                    work = work,
                    onManageCategories = {},
                    onDismiss = {},
                )
            }
        }
        try {
            // Frame before async emission arrives (checkboxes & Save waiting for sync).
            val beforeEmission = renderSignature(scene, steps = 2, stepMs = 30)
            assertTrue(beforeEmission != 0L)

            // Advance past 150ms emission: previously synced was already true on emptySet() so the
            // delayed emission was ignored and the checkbox stayed unchecked!
            val afterEmission = renderSignature(scene, steps = 10, stepMs = 30)
            assertNotEquals(
                beforeEmission,
                afterEmission,
                "Delayed favoriteCategoryIds emission must check the pre-assigned category checkbox and enable Save.",
            )
        } finally {
            scene.close()
        }
    }

    private fun TestScope.renderSignature(scene: ImageComposeScene, steps: Int, stepMs: Long): Long {
        repeat(steps) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(stepMs)
        }
        runCurrent()
        return scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            val pixels = image.toComposeImageBitmap().toPixelMap()
            var hash = 1125899906842597L
            for (y in 0 until pixels.height step 12) {
                for (x in 0 until pixels.width step 12) {
                    val p = pixels[x, y]
                    hash = hash * 31L + (p.red * 255).toInt() + (p.green * 255).toInt() * 3 + (p.blue * 255).toInt() * 7
                }
            }
            hash
        }
    }
}
