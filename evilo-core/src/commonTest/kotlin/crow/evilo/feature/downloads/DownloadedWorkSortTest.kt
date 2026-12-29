package crow.evilo.feature.downloads

import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals

class DownloadedWorkSortTest {
    private fun work(title: String, updated: Long, bytes: Long, chapters: Int, source: String = "source"): OfflineDownloadedWork {
        val id = MediaId("plugin", MediaKind.MANGA, title)
        return OfflineDownloadedWork(MediaLibraryWorkKey(source, id, "a".repeat(64)), MediaKind.MANGA, "plugin", "Test",
            title, emptyList(), MediaItem(id, title, "https://example.invalid/work"), chapters, bytes, updated)
    }

    @Test
    fun sortUsesTheRequestedFieldWithoutMutatingWorksOrTheirIdentities() {
        val works = listOf(work("Cedar", 2, 30, 5), work("Amber", 3, 10, 1), work("Birch", 1, 90, 3))
        val before = works.toList()
        val orders = mapOf(DownloadedWorkSort.UPDATED to listOf("Amber", "Cedar", "Birch"),
            DownloadedWorkSort.TITLE to listOf("Amber", "Birch", "Cedar"), DownloadedWorkSort.SIZE to listOf("Birch", "Cedar", "Amber"),
            DownloadedWorkSort.CHAPTERS to listOf("Cedar", "Birch", "Amber"))
        for ((sort, expected) in orders) {
            val sorted = sortDownloadedWorks(works, sort)
            assertEquals(expected, sorted.map { it.title })
            assertEquals(works.map { it.workKey }.toSet(), sorted.map { it.workKey }.toSet())
            assertEquals(before, works)
        }
    }

    @Test
    fun equalValuesUseStableSourceQualifiedKeysAndTitleOrderIgnoresCase() {
        val same = listOf(work("Same", 4, 9, 2, "z"), work("Same", 4, 9, 2, "archive"), work("Same", 5, 9, 2, "new"))
        for (sort in DownloadedWorkSort.entries) {
            assertEquals(listOf("new", "archive", "z"), sortDownloadedWorks(same, sort).map { it.workKey.sourceId })
            assertEquals(sortDownloadedWorks(same, sort), sortDownloadedWorks(same.reversed(), sort))
        }
        assertEquals(listOf("alpha", "Beta", "zebra"), sortDownloadedWorks(
            listOf(work("zebra", 0, 0, 0), work("alpha", 0, 0, 0), work("Beta", 0, 0, 0)), DownloadedWorkSort.TITLE).map { it.title })
        assertEquals(emptyList(), sortDownloadedWorks(emptyList(), DownloadedWorkSort.SIZE))
    }
}
