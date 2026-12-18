package crow.evilo.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import coil3.request.ImageRequest
import crow.evilo.app.SessionImages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun readerLookaheadIndices(requestCount: Int, currentPage: Int, lookahead: Int): List<Int> {
    if (lookahead !in listOf(2, 4) || currentPage < 0 || requestCount <= 0) return emptyList()
    val start = currentPage.toLong() + 1
    if (start >= requestCount) return emptyList()
    return (start.toInt() until minOf(requestCount.toLong(), start + lookahead).toInt()).toList()
}

/** Compose owns window/session cancellation; only one bounded speculative page is active at once. */
@Composable
internal fun ReaderPageLookahead(images: SessionImages, chapterKey: String, requests: List<ImageRequest?>,
    currentPage: Int, lookahead: Int) {
    ReaderPageLookahead(images, chapterKey, requests.size, { requests[it] }, currentPage, lookahead)
}

@Composable
internal fun ReaderPageLookahead(images: SessionImages, chapterKey: String, requestCount: Int,
    requestAt: @Composable (Int) -> ImageRequest?, currentPage: Int, lookahead: Int) {
    val window = readerLookaheadIndices(requestCount, currentPage, lookahead).map { requestAt(it) }
    LaunchedEffect(images, chapterKey, currentPage, window, lookahead) {
        for (request in window) {
            currentCoroutineContext().ensureActive()
            if (request != null) try { images.loader.execute(images.lookaheadRequest(request)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* Visible demand keeps an explicit individual retry. */ }
        }
    }
}
