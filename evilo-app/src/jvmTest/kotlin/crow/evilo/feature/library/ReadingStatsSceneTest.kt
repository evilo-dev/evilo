package crow.evilo.feature.library

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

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

            val todayBar = assertNotNull(findDayBar(scene, "2026-12-25"))
            tap(scene, todayBar.boundsInRoot.center)
            val todaySelected = renderSignature(scene)
            assertNotEquals(populatedSignature, todaySelected, "Tapping today's bar should highlight it and reveal daily details.")

            val earlierBar = assertNotNull(findDayBar(scene, "2026-12-23"))
            tap(scene, earlierBar.boundsInRoot.center)
            val earlierSelected = renderSignature(scene)
            assertNotEquals(todaySelected, earlierSelected, "Tapping another day bar should switch the highlighted bar and daily detail text.")

            tap(scene, assertNotNull(findDayBar(scene, "2026-12-23")).boundsInRoot.center)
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

    @Test
    fun rangeSelectorUsesSharedSegmentedControlWithTabularLabelsAndHeaderAlignment() = runTest {
        for ((width, dark) in listOf(360 to false, 820 to true)) {
            val store = populatedStatsStore()
            val scene = ImageComposeScene(width, 960, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                    EviloTheme(darkTheme = dark) {
                        ReadingStatsScreen(library = store, todayProvider = { "2026-12-25" })
                    }
                }
            }
            try {
                renderSignature(scene)
                val tabs = rangeTabs(scene)
                assertEquals(listOf("7d", "14d", "30d"), tabs.map { textOf(it) })
                assertTrue(tabs.all { it.boundsInRoot.height >= 47f })
                assertTrue(tabs.map { it.boundsInRoot.top }.let { it.max() - it.min() <= 1f },
                    "Range choices must share one equal-width segmented row.")
                assertTrue(tabs.all { it.boundsInRoot.left >= 0f && it.boundsInRoot.right <= width + 1f })
                assertTrue(rangeTab(scene, "14d").config.getOrNull(SemanticsProperties.Selected) == true)
                assertTrue(rangeTab(scene, "7d").config.getOrNull(SemanticsProperties.Selected) != true)
                val layouts = nodeTextLayouts(scene).filter {
                    it.layoutInput.text.text in setOf("7d", "14d", "30d")
                }
                assertEquals(3, layouts.size)
                assertTrue(layouts.all { it.layoutInput.style.fontFeatureSettings?.contains("tnum") == true },
                    "Range labels must keep tabular numerals.")
                val title = textNode(scene, "Last 14 days")
                val rangeLeft = tabs.minOf { it.boundsInRoot.left }
                assertTrue(title.boundsInRoot.left <= rangeLeft + 2f && title.boundsInRoot.left >= rangeLeft - 2f,
                    "Header text and the range control must share the same start alignment.")
                assertTrue(title.boundsInRoot.bottom <= tabs.minOf { it.boundsInRoot.top })
                val todayBar = assertNotNull(findDayBar(scene, "2026-12-25"))
                assertTrue(todayBar.boundsInRoot.top > tabs.maxOf { it.boundsInRoot.bottom },
                    "The chart must sit below the range control.")
                capture(scene, "stats-range-$width-$dark")

                tap(scene, rangeTab(scene, "7d").boundsInRoot.center)
                renderSignature(scene)
                assertTrue(rangeTab(scene, "7d").config.getOrNull(SemanticsProperties.Selected) == true)
                assertEquals(7, countDayBars(scene))
                assertTrue(hasText(scene, "Last 7 days"))
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun rangeSelectorStaysReadableAtLargeTextAndDisabledStateIgnoresInput() = runTest {
        val store = populatedStatsStore()
        val large = ImageComposeScene(320, 1000, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f),
                LocalEviloToastState provides EviloToastState()) {
                EviloTheme(darkTheme = false) {
                    ReadingStatsScreen(library = store, todayProvider = { "2026-12-25" })
                }
            }
        }
        try {
            renderSignature(large)
            val tabs = rangeTabs(large)
            assertEquals(3, tabs.size)
            assertTrue(tabs.all { it.boundsInRoot.height >= 47f })
            assertTrue(tabs.all { it.boundsInRoot.left >= 0f && it.boundsInRoot.right <= 321f })
            val layouts = nodeTextLayouts(large).filter { it.layoutInput.text.text in setOf("7d", "14d", "30d") }
            assertEquals(3, layouts.size)
            assertTrue(layouts.none { layout ->
                layout.multiParagraph.didExceedMaxLines || layout.isLineEllipsized(0) ||
                    (0 until layout.lineCount).any { line ->
                        layout.getLineLeft(line) < -1f || layout.getLineRight(line) > layout.size.width + 1f
                    }
            }, "Range labels must stay readable at large text.")
            capture(large, "stats-range-320-2x")
        } finally {
            large.close()
        }

        val disabled = ImageComposeScene(360, 960, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                EviloTheme(darkTheme = false) {
                    ReadingStatsScreen(library = store, enabled = false, todayProvider = { "2026-12-25" })
                }
            }
        }
        try {
            renderSignature(disabled)
            assertTrue(rangeTabs(disabled).all { it.config.getOrNull(SemanticsProperties.Disabled) != null })
            assertEquals(true, rangeTab(disabled, "14d").config.getOrNull(SemanticsProperties.Selected))
            tap(disabled, rangeTab(disabled, "7d").boundsInRoot.center)
            renderSignature(disabled)
            assertEquals(true, rangeTab(disabled, "14d").config.getOrNull(SemanticsProperties.Selected))
            assertEquals(14, countDayBars(disabled))
            capture(disabled, "stats-range-disabled")
        } finally {
            disabled.close()
        }
    }

    @Test
    fun clearActionUsesCompactDangerTonalButtonAndKeepsConfirmationFlow() = runTest {
        for ((width, dark) in listOf(360 to false, 640 to true)) {
            val store = MemoryMediaLibraryStore()
            store.recordReadingActivity(
                day = "2026-12-25",
                kind = MediaKind.MANGA,
                durationDeltaMillis = 20 * 60_000L,
                chaptersDelta = 2,
                sessionsDelta = 1,
                updatedAtEpochMillis = 1_700_000_000_000L,
            )
            val toasts = EviloToastState()
            val scene = ImageComposeScene(width, 960, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    EviloTheme(darkTheme = dark) {
                        ReadingStatsScreen(library = store, todayProvider = { "2026-12-25" })
                    }
                }
            }
            try {
                renderSignature(scene)
                val trigger = clearItems(scene).single()
                assertTrue(trigger.boundsInRoot.height >= 47.5f,
                    "Clear statistics needs a 48dp touch target: ${trigger.boundsInRoot}")
                assertTrue(trigger.boundsInRoot.left >= -0.5f && trigger.boundsInRoot.right <= width + 0.5f)
                val copy = allNodes(scene).single { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Copy summary" } == true
                }
                assertTrue(copy.boundsInRoot.height >= 47.5f,
                    "Copy summary needs a 48dp touch target: ${copy.boundsInRoot}")
                assertTrue(copy.boundsInRoot.left >= -0.5f && copy.boundsInRoot.right <= width + 0.5f)
                val copyBounds = copy.boundsInRoot
                assertTrue(
                    copyBounds.right <= trigger.boundsInRoot.left + 0.5f ||
                        trigger.boundsInRoot.right <= copyBounds.left + 0.5f ||
                        copyBounds.bottom <= trigger.boundsInRoot.top + 0.5f ||
                        trigger.boundsInRoot.bottom <= copyBounds.top + 0.5f,
                    "Copy summary and Clear statistics must not overlap: $copyBounds vs ${trigger.boundsInRoot}",
                )
                capture(scene, "stats-clear-action-$width-$dark")
                val triggerBounds = trigger.boundsInRoot
                tap(scene, trigger.boundsInRoot.center)
                renderSignature(scene)
                assertTrue(store.readingStats(90).first().isNotEmpty(), "Opening confirmation must not clear yet.")
                val confirm = clearItems(scene).first { it.boundsInRoot != triggerBounds }
                tap(scene, confirm.boundsInRoot.center)
                renderSignature(scene)
                assertTrue(store.readingStats(90).first().isEmpty())
                assertNotNull(toasts.current)
            } finally {
                scene.close()
            }
        }

        val store = MemoryMediaLibraryStore()
        store.recordReadingActivity(
            day = "2026-12-25",
            kind = MediaKind.MANGA,
            durationDeltaMillis = 20 * 60_000L,
            chaptersDelta = 2,
            sessionsDelta = 1,
            updatedAtEpochMillis = 1_700_000_000_000L,
        )
        val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 960, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides toasts) {
                EviloTheme(darkTheme = false) {
                    ReadingStatsScreen(library = store, enabled = false, todayProvider = { "2026-12-25" })
                }
            }
        }
        try {
            renderSignature(scene)
            val disabled = clearItems(scene).single()
            assertTrue(disabled.config.getOrNull(SemanticsProperties.Disabled) != null)
            tap(scene, disabled.boundsInRoot.center)
            renderSignature(scene)
            assertTrue(clearItems(scene).size == 1, "Disabled clear must not open the confirmation dialog.")
            assertTrue(store.readingStats(90).first().isNotEmpty())
            capture(scene, "stats-clear-action-disabled-360")
        } finally {
            scene.close()
        }
    }

    @Test
    fun dayBarsKeep48dpTouchTargetsActionLabelsAndScrollAcross30Days() = runTest {
        val store = populatedStatsStore()
        val scene = ImageComposeScene(360, 1200, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                EviloTheme(darkTheme = false) {
                    ReadingStatsScreen(library = store, todayProvider = { "2026-12-25" })
                }
            }
        }
        try {
            renderSignature(scene)
            val bars14 = chartBars(scene)
            assertEquals(14, bars14.size)
            assertTrue(bars14.all { it.size.width >= 48 && it.size.height >= 135 },
                "Every day bar needs a 48dp wide touch target: ${bars14.map { it.size }}")
            assertTrue(bars14.count { it.boundsInRoot.width >= 47.5f } >= 5,
                "The visible chart slice should expose full-width day targets.")
            assertTrue(chartBarsDisjoint(bars14), "Day bar touch targets must not overlap.")
            bars14.forEach { node ->
                val label = node.config.getOrNull(SemanticsActions.OnClick)?.label
                assertTrue(label != null && label.startsWith("Show stats for "),
                    "Day bar needs an explicit action label, got $label")
            }
            val today = assertNotNull(findDayBar(scene, "2026-12-25"))
            assertTrue(today.boundsInRoot.left >= 0f && today.boundsInRoot.right <= 360.5f,
                "The chart should initially show its latest day: ${today.boundsInRoot}")
            capture(scene, "stats-day-bars-48-360-14")

            // The painted column is narrower than the 48dp cell; tapping inside the cell
            // edge still selects the day.
            tap(scene, Offset(today.boundsInRoot.left + 2f, today.boundsInRoot.center.y))
            renderSignature(scene)
            assertEquals(true, findDayBar(scene, "2026-12-25")?.config?.getOrNull(SemanticsProperties.Selected))

            val thirtyDayChip = assertNotNull(findRangeChip(scene, 30))
            thirtyDayChip.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            renderSignature(scene)
            val bars30 = chartBars(scene)
            assertEquals(30, bars30.size)
            assertTrue(bars30.all { it.size.width >= 48 && it.size.height >= 135 },
                "30-day bars must stay at least 48dp wide: ${bars30.map { it.size }}")
            assertTrue(bars30.count { it.boundsInRoot.width >= 47.5f } >= 5,
                "The visible 30-day chart slice should expose full-width day targets.")
            assertTrue(chartBarsDisjoint(bars30), "30-day bar touch targets must not overlap.")
            assertTrue(bars30.all { it.config.getOrNull(SemanticsActions.OnClick)?.label?.startsWith("Show stats for ") == true })
            val scrollNode = assertNotNull(allNodes(scene).firstOrNull {
                it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null
            }, "30-day chart should expose horizontal scrolling.")
            val scrollBy = assertNotNull(scrollNode.config.getOrNull(SemanticsActions.ScrollBy),
                "Chart horizontal scroll should be actionable through semantics.")
            scrollBy.action?.invoke(-100000f, 0f)
            renderSignature(scene)
            val oldest = assertNotNull(findDayBar(scene, "2026-11-26"))
            assertTrue(oldest.boundsInRoot.left >= 0f && oldest.boundsInRoot.right <= 360.5f &&
                oldest.boundsInRoot.width >= 47.5f,
                "Scrolling should reveal the oldest day: ${oldest.boundsInRoot}")
            capture(scene, "stats-day-bars-48-360-30")
        } finally {
            scene.close()
        }
    }

    @Test
    fun todayRefreshesAfterMidnightWhileScreenStaysOpen() = runTest {
        val store = populatedStatsStore()
        var currentDay by mutableStateOf("2026-12-25")
        val scene = ImageComposeScene(360, 1200, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloToastState provides EviloToastState()) {
                EviloTheme(darkTheme = false) {
                    ReadingStatsScreen(library = store, todayProvider = { currentDay })
                }
            }
        }
        try {
            renderSignature(scene)
            val before = assertNotNull(findDayBar(scene, "2026-12-25"))
            assertTrue(before.config.getOrNull(SemanticsProperties.ContentDescription)
                ?.any { it.contains("(Today)") } == true, "Initial today bar should be marked today.")

            currentDay = "2026-12-26"
            advanceTimeBy(61_000)
            renderSignature(scene)
            val after = assertNotNull(findDayBar(scene, "2026-12-26"),
                "The chart should advance to the new day after midnight.")
            assertTrue(after.config.getOrNull(SemanticsProperties.ContentDescription)
                ?.any { it.contains("(Today)") } == true, "New day bar should be marked today.")
            assertTrue(findDayBar(scene, "2026-12-25")?.config?.getOrNull(SemanticsProperties.ContentDescription)
                ?.any { it.contains("(Today)") } != true, "Previous day should no longer be marked today.")
        } finally {
            scene.close()
        }
    }

    private fun chartBars(scene: ImageComposeScene): List<SemanticsNode> =
        allNodes(scene).filter { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("2026-") } == true
        }.sortedBy { it.boundsInRoot.left }

    private fun chartBarsDisjoint(bars: List<SemanticsNode>): Boolean =
        bars.indices.all { first ->
            (first + 1 until bars.size).all { second ->
                val a = bars[first].boundsInRoot
                val b = bars[second].boundsInRoot
                a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                    a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f
            }
        }

    private fun clearItems(scene: ImageComposeScene): List<SemanticsNode> =
        allNodes(scene).filter { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Clear statistics" } == true
        }

    private suspend fun populatedStatsStore(): MemoryMediaLibraryStore {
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
            durationDeltaMillis = 30 * 60_000L,
            chaptersDelta = 3,
            sessionsDelta = 1,
            updatedAtEpochMillis = 1_700_000_000_000L,
        )
        return store
    }

    private fun rangeTabs(scene: ImageComposeScene): List<SemanticsNode> =
        allNodes(scene).filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }
            .sortedBy { it.boundsInRoot.left }

    private fun rangeTab(scene: ImageComposeScene, label: String): SemanticsNode =
        rangeTabs(scene).first { textOf(it) == label }

    private fun textOf(node: SemanticsNode): String =
        node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun textNode(scene: ImageComposeScene, text: String): SemanticsNode =
        allNodes(scene).first { textOf(it) == text }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean =
        allNodes(scene).any { textOf(it) == text }

    private fun nodeTextLayouts(scene: ImageComposeScene): List<TextLayoutResult> {
        val layouts = mutableListOf<TextLayoutResult>()
        allNodes(scene).forEach { node ->
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        }
        return layouts
    }

    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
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
