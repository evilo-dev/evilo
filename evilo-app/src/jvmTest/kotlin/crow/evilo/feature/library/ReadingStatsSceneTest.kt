package crow.evilo.feature.library

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReadingStatsSceneTest {
    @Test
    fun readingStatsChartSupportsSelectingSwitchingAndDeselectingBars() = runTest {
        val store = MemoryMediaLibraryStore()
        val toasts = EviloToastState()
        val scene = ImageComposeScene(480, 960, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    ReadingStatsScreen(
                        library = store,
                        todayProvider = { "2026-12-25" },
                    )
                }
            }
        }
        try {
            val emptySignature = renderSignature(scene)
            assertTrue(emptySignature != 0L)

            store.recordReadingActivity(
                day = "2026-12-25",
                kind = MediaKind.MANGA,
                durationDeltaMillis = 25 * 60_000L,
                chaptersDelta = 3,
                sessionsDelta = 2,
                updatedAtEpochMillis = 1_700_000_000_000L,
            )
            store.recordReadingActivity(
                day = "2026-12-23",
                kind = MediaKind.NOVEL,
                durationDeltaMillis = 45 * 60_000L,
                chaptersDelta = 2,
                sessionsDelta = 1,
                updatedAtEpochMillis = 1_700_000_000_000L,
            )

            val populatedSignature = renderSignature(scene)
            assertNotEquals(emptySignature, populatedSignature, "Populated reading stats should replace the empty state.")

            // Tap the rightmost (today) bar in the 14-day chart to select it.
            val todayBarTap = Offset(432f, 540f)
            tap(scene, todayBarTap)
            val todaySelected = renderSignature(scene)
            assertNotEquals(populatedSignature, todaySelected, "Tapping today's bar should highlight it and reveal daily details.")

            // Tap an earlier day bar (2026-12-23) to switch selection.
            val earlierBarTap = Offset(372f, 540f)
            tap(scene, earlierBarTap)
            val earlierSelected = renderSignature(scene)
            assertNotEquals(todaySelected, earlierSelected, "Tapping another day bar should switch the highlighted bar and daily detail text.")

            // Tap the currently selected bar again to clear selection.
            tap(scene, earlierBarTap)
            val deselected = renderSignature(scene)
            assertNotEquals(earlierSelected, deselected, "Tapping the selected bar again should clear selection.")
        } finally {
            scene.close()
        }
    }

    private fun TestScope.tap(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        renderSignature(scene)
        scene.sendPointerEvent(PointerEventType.Release, point)
        scene.sendPointerEvent(PointerEventType.Move, Offset(2f, 2f))
    }

    private fun TestScope.renderSignature(scene: ImageComposeScene): Long {
        repeat(16) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(48)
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
