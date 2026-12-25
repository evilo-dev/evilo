package crow.evilo.feature.library

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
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

    @Test
    fun shouldShowStatsDayLabelThins30DayAxisWhileKeepingEndpointsTodayAndSelection() {
        assertTrue(shouldShowStatsDayLabel(index = 3, totalDays = 7, isToday = false, isSelected = false))
        assertTrue(shouldShowStatsDayLabel(index = 3, totalDays = 14, isToday = false, isSelected = false))
        assertTrue(shouldShowStatsDayLabel(index = 0, totalDays = 30, isToday = false, isSelected = false))
        assertTrue(shouldShowStatsDayLabel(index = 5, totalDays = 30, isToday = false, isSelected = false))
        assertFalse(shouldShowStatsDayLabel(index = 4, totalDays = 30, isToday = false, isSelected = false))
        assertTrue(shouldShowStatsDayLabel(index = 4, totalDays = 30, isToday = false, isSelected = true))
        assertTrue(shouldShowStatsDayLabel(index = 29, totalDays = 30, isToday = true, isSelected = false))
    }

    @Test
    fun switchingRangeChipsUpdatesChartWindowAndClearsOutOfRangeSelection() = runTest {
        val store = MemoryMediaLibraryStore()
        val toasts = EviloToastState()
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
            durationDeltaMillis = 30 * 60_000L,
            chaptersDelta = 3,
            sessionsDelta = 1,
            updatedAtEpochMillis = 1_700_000_000_000L,
        )
        val scene = ImageComposeScene(480, 960, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    ReadingStatsScreen(library = store, todayProvider = { "2026-12-25" })
                }
            }
        }
        try {
            renderSignature(scene)
            val olderBar = findDayBar(scene, "2026-12-15")
            assertNotNull(olderBar, "Default 14-day window should include 2026-12-15.")
            olderBar.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            renderSignature(scene)
            assertEquals(true, findDayBar(scene, "2026-12-15")?.config?.getOrNull(SemanticsProperties.Selected))

            val sevenDayChip = findRangeChip(scene, 7)
            assertNotNull(sevenDayChip, "7-day range chip should be present.")
            sevenDayChip.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            renderSignature(scene)
            assertEquals(7, countDayBars(scene), "Selecting 7d chip should render 7 daily bars.")
            assertEquals(null, findDayBar(scene, "2026-12-15"), "2026-12-15 should be outside the 7-day window.")

            val thirtyDayChip = findRangeChip(scene, 30)
            assertNotNull(thirtyDayChip, "30-day range chip should be present.")
            thirtyDayChip.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            renderSignature(scene)
            assertEquals(30, countDayBars(scene), "Selecting 30d chip should render 30 daily bars.")
            assertEquals(
                false,
                findDayBar(scene, "2026-12-15")?.config?.getOrNull(SemanticsProperties.Selected),
                "Out-of-range selection cleared on 7d switch should remain cleared when switching to 30d.",
            )
        } finally {
            scene.close()
        }
    }

    private fun findRangeChip(scene: ImageComposeScene, days: Int): SemanticsNode? =
        allNodes(scene).firstOrNull { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any {
                    it.text == "${days}d" || it.text == "$days 天"
                } == true
        }

    private fun findDayBar(scene: ImageComposeScene, day: String): SemanticsNode? =
        allNodes(scene).firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.contains(day) } == true
        }

    private fun countDayBars(scene: ImageComposeScene): Int =
        allNodes(scene).count { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any {
                it.startsWith("2026-")
            } == true
        }

    private fun allNodes(scene: ImageComposeScene): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            result += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return result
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
