package crow.evilo.feature.reader

import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.ui.WindowPage
import crow.evilo.ui.pagingWindowSize

/** In-memory workloads only. Construct fixtures outside the timed sections. */
fun main() {
    val rows = List(10_000) { i ->
        MediaItem(MediaId("bench.plugin", MediaKind.MANGA, i.toString()),
            "Volume ${(i * 7919) % 10000}", "https://example.org/$i",
            authors = listOf(if (i % 3 == 0) "Author" else "Other"))
    }
    val chapters = List(2000) { i ->
        val group = "volume-${i / 100}"
        MediaChapter(rows.first().id, "$i", "Chapter $i", "https://example.org/c/$i",
            extensions = mapOf("chapter.group.id" to group, "chapter.group.name" to group))
    }
    println("JVM ${System.getProperty("java.version")} / ${System.getProperty("os.arch")}")
    println(benchmark("catalog-filter-sort-10000", iterations = 5) { i ->
        val result = mediaCatalogProjection(rows, MediaCatalogSort.TITLE_ASCENDING, "author", "")
        result[i % result.size].title.hashCode() + result.size
    })
    println(benchmark("chapter-groups-2000", iterations = 5) { i ->
        val groups = chapterGroups(chapters)
        groups.entries[i % chapters.size].displayTitle.hashCode() + groups.groups.size
    })
    println(benchmark("reader-spreads-5000", iterations = 100) { i ->
        val groups = readerImageSpreads(5000, ReaderSpread.FIRST_PAGE_ALONE, true)
        val page = groups[(i * 991) % groups.size]
        page.last() + groups.size
    })
    println(benchmark("library-window", iterations = 10000) { i ->
        val limit = (i % 300 + 1) * 30
        val page = WindowPage(rows.subList(0, pagingWindowSize(limit, 30)), limit)
        page.rows.last().title.hashCode()
    })
}
