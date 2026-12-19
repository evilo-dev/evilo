package crow.evilo.feature.reader

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import coil3.request.ImageRequest
import crow.evilo.app.SessionImages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun readerLookaheadIndices(
    requestCount: Int,
    currentPage: Int,
    lookahead: Int,
    lastVisible: Int = currentPage,
): List<Int> {
    if ((lookahead != 2 && lookahead != 4) || currentPage !in 0 until requestCount) return emptyList()
    // Layout can lag a jump by one frame. Wait for a coherent viewport before starting work.
    if (lastVisible !in currentPage until requestCount) return emptyList()
    return List(minOf(lookahead, requestCount - lastVisible - 1)) { lastVisible + 1 + it }
}

/** Suppress speculation while moving. Do not subscribe the reader tree to every pixel of scroll. */
@Composable
internal fun lastVisibleReaderImage(list: LazyListState, prefix: Int): Int? =
    remember(list, prefix) {
        derivedStateOf {
            if (list.isScrollInProgress) null
            else list.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.minus(prefix)
        }
    }.value

/** Compose owns window/session cancellation; only one bounded speculative page is active at once. */
@Composable
internal fun ReaderPageLookahead(images: SessionImages, chapterKey: String, requests: List<ImageRequest?>,
    currentPage: Int, lookahead: Int) {
    ReaderPageLookahead(images, chapterKey, requests.size, { requests[it] }, currentPage, lookahead)
}

@Composable
internal fun ReaderPageLookahead(images: SessionImages, chapterKey: String, requestCount: Int,
    requestAt: @Composable (Int) -> ImageRequest?, currentPage: Int, lookahead: Int, lastVisible: Int = currentPage) {
    val indices = remember(requestCount, currentPage, lookahead, lastVisible) {
        readerLookaheadIndices(requestCount, currentPage, lookahead, lastVisible)
    }
    if (indices.isEmpty()) return
    val window = indices.map { requestAt(it) }
    LaunchedEffect(images, chapterKey, currentPage, window, lookahead) {
        for (request in window) {
            currentCoroutineContext().ensureActive()
            if (request != null) try { images.loader.execute(images.lookaheadRequest(request)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* Visible demand keeps an explicit individual retry. */ }
        }
    }
}
