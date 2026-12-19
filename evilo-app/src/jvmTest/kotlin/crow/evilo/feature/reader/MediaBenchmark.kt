package crow.evilo.feature.reader

import coil3.PlatformContext
import crow.evilo.app.EviloImageData
import crow.evilo.app.EviloImages
import crow.evilo.model.MediaChapter
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.network.ktor.HttpTransferProgress
import crow.evilo.ui.WindowPage
import crow.evilo.ui.pagingWindowSize
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.runBlocking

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
    val transport = BoundedHttpTransport(HttpClient(MockEngine { error("Unexpected network access") }))
    val images = EviloImages(PlatformContext.INSTANCE, transport)
    try {
        val requests = List(128) { i ->
            checkNotNull(images.iconRequest("https://example.org/icons/$i.png", allowHttp = false))
        }
        println(benchmark("image-state-lookup", iterations = 10_000) { i ->
            val request = requests[i % requests.size]
            val state = checkNotNull(images.loadState(request)).value
            (request.data as EviloImageData).transferKey().hashCode() + state.phase.ordinal
        })
        // Isolate callback processing from the cost of network I/O and pixel decoding.
        val header = byteArrayOf(0x89.toByte(), 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13,
            73, 72, 68, 82, 0, 0, 4, 0, 0, 0, 8, 0)
        val body = header.copyOf(16 * 1024 * 1024)
        val chunks = List(2049) { HttpTransferProgress(it * 8192L, body.size.toLong()) }
        val url = "https://example.org/page.png"
        val state = images.transfers.observe("benchmark", url)
        println(benchmark("image-progress-2048", iterations = 50) {
            runBlocking {
                images.transfers.obtain("benchmark", url, background = false) { report ->
                    chunks.forEach(report)
                    body
                }
                state.value.progress.receivedBytes.toInt()
            }
        })
    } finally {
        images.close()
        transport.close()
    }
}
