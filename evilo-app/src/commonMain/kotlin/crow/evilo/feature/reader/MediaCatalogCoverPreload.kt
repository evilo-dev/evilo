package crow.evilo.feature.reader

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import coil3.request.maxBitmapSize
import coil3.size.Size
import crow.evilo.app.SessionImages
import crow.evilo.model.MediaItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/** Null cancels an in-flight window while the grid is scrolling or has no visible items. */
internal suspend fun <T> Flow<Int?>.preloadCoverWindows(items: List<T>, count: Int, load: suspend (T) -> Unit) {
    if (count <= 0 || items.isEmpty()) return
    val limit = count.coerceAtMost(4)
    collectLatest { last ->
        if (last == null || last !in 0 until items.lastIndex) return@collectLatest
        repeat(minOf(limit, items.lastIndex - last)) { offset ->
            load(items[last + 1 + offset])
        }
    }
}

/** Only explicitly enabled, bounded cover lookahead; never paginate or fetch work details. */
@Composable
internal fun MediaCatalogCoverPreload(images: SessionImages, items: List<MediaItem>, grid: LazyGridState,
    count: Int, active: Boolean) {
    LaunchedEffect(images, items, grid, count, active) {
        if (!active) return@LaunchedEffect
        snapshotFlow {
            if (grid.isScrollInProgress) null else grid.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index }
        }.preloadCoverWindows(items, count) { item ->
            val request = images.request(item.coverUrl, emptyMap())?.newBuilder()
                ?.size(Size(512, 768))?.maxBitmapSize(Size(512, 768))?.build() ?: return@preloadCoverWindows
            images.loader.execute(images.lookaheadRequest(request))
        }
    }
}
