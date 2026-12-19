package crow.evilo.feature.settings

import crow.evilo.feature.library.MediaLibraryImportResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

class ImportCountsTest {
    @Test
    fun localizedMessagePreservesZeroesAndRepeatedCounts() = runTest {
        for (counts in listOf(listOf(0, 10, 100, 20), listOf(10, 20, 0, 20), listOf(0, 0, 0, 0))) {
            val result = MediaLibraryImportResult(
                favoritesImported = counts[0],
                historyImported = counts[1],
                positionsImported = counts[2],
                bookmarksImported = counts[3],
            )
            val message = result.importDoneMessage()
            assertEquals(counts, Regex("[0-9]+").findAll(message).map { it.value.toInt() }.toList(), message)
        }
    }
}
