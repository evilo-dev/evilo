package crow.evilo.feature.reader

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield

/** Logical source offsets survive font, viewport, and paragraph-spacing changes. */
internal data class NovelReaderAnchor(val textCharacter: Int = 0, val trailingUnitIndex: Int? = null)
internal data class NovelReaderPosition(
    val pageIndex: Int,
    val pageCount: Int,
    val anchor: NovelReaderAnchor,
    val pageStart: Int = 0,
    val pageEnd: Int = 0,
)
internal data class NovelMeasuredLine(val endExclusive: Int, val bottomPx: Float)
internal data class NovelPageFragment(val start: Int, val endExclusive: Int, val displayEnd: Int,
    val topPx: Int, val heightPx: Int)
internal data class NovelTextPage(val fragments: List<NovelPageFragment>) {
    val start: Int get() = fragments.first().start
    val endExclusive: Int get() = fragments.last().endExclusive
}
internal data class NovelPagination(val pages: List<NovelTextPage>, val error: Boolean = false) {
    fun pageFor(character: Int): Int {
        if (pages.isEmpty()) return 0
        var low = 0
        var high = pages.lastIndex
        while (low < high) {
            val mid = (low + high) / 2
            if (pages[mid].endExclusive <= character) low = mid + 1 else high = mid
        }
        return low
    }
}

/**
 * Measures bounded windows, but only measured complete lines become pages. A window's
 * final wrapped line is excluded when more paragraph text follows, so arbitrary input
 * boundaries do not create extra short lines. No page contains an internal scroller.
 */
internal suspend fun paginateNovelText(text: String, viewportHeightPx: Int, paragraphGapPx: Int,
    measure: (String) -> List<NovelMeasuredLine>): NovelPagination {
    if (text.isEmpty()) return NovelPagination(emptyList())
    if (viewportHeightPx <= 0) return NovelPagination(emptyList(), error = true)
    val pages = ArrayList<NovelTextPage>()
    var fragments = ArrayList<NovelPageFragment>()
    var used = 0
    var start = 0
    fun finishPage() {
        if (fragments.isNotEmpty()) { pages += NovelTextPage(fragments); fragments = ArrayList(); used = 0 }
    }
    while (start < text.length) {
        currentCoroutineContext().ensureActive()
        if (pages.size >= MAX_NOVEL_PAGES || text.length > MAX_NOVEL_CHARACTERS) return NovelPagination(emptyList(), true)
        val newline = text.indexOf('\n', start).let { if (it < 0) text.length else it }
        val displayEnd = if (newline > start && text[newline - 1] == '\r') newline - 1 else newline
        val paragraphEnd = if (newline < text.length) newline + 1 else newline
        var cursor = start
        // Empty paragraphs still consume a measured line and preserve every source newline.
        if (cursor == displayEnd) {
            val height = kotlin.math.ceil(measure(" ").lastOrNull()?.bottomPx?.toDouble() ?: 0.0).toInt()
            if (height <= 0 || height > viewportHeightPx) return NovelPagination(emptyList(), true)
            if (used + height > viewportHeightPx) finishPage()
            fragments += NovelPageFragment(cursor, paragraphEnd, displayEnd, used, height)
            used += height
        }
        while (cursor < displayEnd) {
            var windowEnd = minOf(cursor + MEASUREMENT_WINDOW, displayEnd)
            windowEnd = readerTextAnchor(text, windowEnd)
            val window = text.substring(cursor, windowEnd)
            val lines = measure(window)
            if (lines.isEmpty() || (windowEnd < displayEnd && lines.size == 1)) return NovelPagination(emptyList(), true)
            val complete = if (windowEnd < displayEnd) lines.dropLast(1) else lines
            val remaining = viewportHeightPx - used
            val fitting = complete.takeWhile { it.bottomPx <= remaining }
            if (fitting.isEmpty()) {
                if (fragments.isNotEmpty()) { finishPage(); continue }
                return NovelPagination(emptyList(), true) // A single line cannot fit the actual viewport.
            }
            val last = fitting.last()
            val end = readerTextAnchor(text, cursor + last.endExclusive)
            if (end <= cursor || end > windowEnd) return NovelPagination(emptyList(), true)
            val height = kotlin.math.ceil(last.bottomPx.toDouble()).toInt()
            val sourceEnd = if (end == displayEnd) paragraphEnd else end
            fragments += NovelPageFragment(cursor, sourceEnd, end, used, height)
            used += height
            cursor = end
            if (cursor < displayEnd && fitting.size < complete.size) finishPage()
            yield() // A replacement layout can cancel this chapter between measurement windows.
        }
        start = paragraphEnd
        if (start < text.length) {
            if (used + paragraphGapPx >= viewportHeightPx) finishPage()
            else used += paragraphGapPx.coerceAtLeast(0)
        }
        yield()
    }
    finishPage()
    return NovelPagination(pages)
}

private const val MEASUREMENT_WINDOW = 8192
internal const val MAX_NOVEL_CHARACTERS = 2_000_000
private const val MAX_NOVEL_PAGES = 20_000
