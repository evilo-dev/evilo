package crow.evilo.ui

import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.VectorPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EviloVisualComponentsTest {
    @Test
    fun catalogGapsDoNotChangePluginAndSettingsSpacing() {
        assertEquals(4.dp, EviloLayout.CatalogCoverTitleGap)
        assertEquals(4.dp, EviloLayout.CatalogTitleAuthorGap)
        assertEquals(12.dp, EviloLayout.CatalogGridGap)
        assertEquals(16.dp, EviloSpacing.Large)
        assertEquals(48.dp, EviloLayout.MinimumTouchTarget)
    }

    @Test
    fun removedHistoryTermsKeepTheirPositionsUntilExitFinishes() {
        assertEquals(listOf("first", "removed", "last"),
            historyWithExitingTerms(listOf("first", "last"), listOf("first", "removed", "last")))
        assertEquals(listOf("first", "last"),
            historyWithExitingTerms(listOf("first", "last"), listOf("first", "last")))
    }

    @Test
    fun clearingHistoryRetainsAllExitingTermsAndRestoringDoesNotDuplicateThem() {
        assertEquals(listOf("one", "two"), historyWithExitingTerms(emptyList(), listOf("one", "two")))
        assertEquals(listOf("one", "two"),
            historyWithExitingTerms(listOf("one", "two", "one"), listOf("one", "two")))
    }

    @Test
    fun newlyInsertedHistoryTermsFollowLiveOrderWhileExitsRemainMounted() {
        assertEquals(listOf("new", "middle", "first", "last"),
            historyWithExitingTerms(listOf("new", "first", "last"), listOf("first", "middle", "last")))
    }

    @Test
    fun historyColorRoleBelongsToTheTermNotItsListPosition() {
        val terms = listOf("alpha", "beta", "gamma", "中文", "")
        val roles = terms.associateWith(::historyContainerRole)
        assertTrue(roles.values.all { it in 0..5 })
        terms.reversed().drop(1).forEach { assertEquals(roles[it], historyContainerRole(it)) }
        assertEquals((0..5).toSet(), listOf("a", "b", "c", "d", "e", "f").map(::historyContainerRole).toSet())
    }

    @Test
    fun historyCapsulesHaveDistinctReadableLightAndDarkAccents() {
        val terms = listOf("a", "b", "c", "d", "e", "f")
        listOf(false, true).forEach { dark ->
            val palette = terms.map { historyCapsuleColors(it, dark) }
            assertEquals(6, palette.map { it.container }.distinct().size)
            palette.forEach { colors ->
                val lighter = maxOf(colors.container.luminance(), colors.content.luminance())
                val darker = minOf(colors.container.luminance(), colors.content.luminance())
                assertTrue((lighter + 0.05f) / (darker + 0.05f) >= 4.5f)
            }
        }
        terms.forEach { term ->
            assertFalse(historyCapsuleColors(term, false) == historyCapsuleColors(term, true))
            assertEquals(historyCapsuleColors(term, false), historyCapsuleColors(term, false))
        }
    }

    @Test
    fun settingsGearIsHollowWithUniformRoundedStroke() {
        val path = EviloIcons.Settings.root[0] as VectorPath
        assertEquals(null, path.fill)
        assertTrue(path.stroke != null)
        assertEquals(2.1f, path.strokeLineWidth)
        assertEquals(StrokeCap.Round, path.strokeLineCap)
        assertEquals(StrokeJoin.Round, path.strokeLineJoin)
        assertEquals(24.dp, EviloIcons.Settings.defaultWidth)
    }

    @Test
    fun actionIconsKeepSharedViewportAndExplicitChapterDirection() {
        listOf(EviloIcons.Back, EviloIcons.Forward, EviloIcons.PreviousChapter, EviloIcons.NextChapter,
            EviloIcons.Search, EviloIcons.Close, EviloIcons.Save, EviloIcons.Share, EviloIcons.Zoom,
            EviloIcons.Font, EviloIcons.Fullscreen, EviloIcons.Updates, EviloIcons.Refresh).forEach { icon ->
            assertEquals(24.dp, icon.defaultWidth)
            assertEquals(24.dp, icon.defaultHeight)
            assertEquals(24f, icon.viewportWidth)
            assertEquals(24f, icon.viewportHeight)
        }
        assertTrue(EviloIcons.Back.autoMirror)
        assertTrue(EviloIcons.Forward.autoMirror)
        assertFalse(EviloIcons.PreviousChapter.autoMirror)
        assertFalse(EviloIcons.NextChapter.autoMirror)
    }

    @Test
    fun updatesAndRefreshAreDistinctRoundedOutlineIcons() {
        val updatesPath = EviloIcons.Updates.root[0] as VectorPath
        val refreshPath = EviloIcons.Refresh.root[0] as VectorPath
        assertFalse(EviloIcons.Updates == EviloIcons.Refresh)
        assertEquals("Updates", EviloIcons.Updates.name)
        assertEquals("Refresh", EviloIcons.Refresh.name)
        listOf(updatesPath, refreshPath).forEach { path ->
            assertEquals(null, path.fill)
            assertTrue(path.stroke != null)
            assertEquals(2.2f, path.strokeLineWidth)
            assertEquals(StrokeCap.Round, path.strokeLineCap)
            assertEquals(StrokeJoin.Round, path.strokeLineJoin)
            assertTrue(path.pathData.isNotEmpty())
        }
    }
}
