package crow.evilo.feature.reader

import coil3.request.ImageRequest
import coil3.request.maxBitmapSize
import coil3.size.Dimension
import coil3.size.Size
import crow.evilo.app.SessionImages

/** Map a persisted source image index into the mixed text, stream, and image viewport. */
internal fun readerSourceImageUnit(state: MediaBrowserState, imageIndex: Int): Int? {
    val content = state.content ?: return null
    return if (imageIndex in content.images.indices) state.readerTextBlocks.size + content.streams.size + imageIndex else null
}

/** Display groups keep source unit identities; seek, progress and export never use spread indices. */
internal fun readerDisplayGroups(state: MediaBrowserState, settings: ReaderSettings, wideViewport: Boolean): List<List<Int>> {
    val content = state.content ?: return emptyList()
    val prefix = state.readerTextBlocks.size + content.streams.size
    val spread = if (settings.layout == ReaderLayout.PAGED) settings.spread else ReaderSpread.SINGLE
    return List(prefix) { listOf(it) } + readerImageSpreads(content.images.size, spread, wideViewport)
        .map { indices -> indices.map { prefix + it } }
}

// Spreads are non-empty, ordered ranges of source units, even in right-to-left mode.
internal fun readerDisplayIndex(groups: List<List<Int>>, sourceUnit: Int): Int =
    groups.binarySearch { group ->
        when {
            sourceUnit < group.first() -> 1
            sourceUnit > group.last() -> -1
            else -> 0
        }
    }.coerceAtLeast(0)

internal fun readerIntersectsViewport(offset: Int, size: Int, start: Int, end: Int): Boolean =
    size > 0 && end > start && offset < end && offset.toLong() + size > start

internal fun readerImageRequest(images: SessionImages, url: String?, headers: Map<String, String>, attempt: Int,
    widthPx: Int, heightPx: Int, wholePage: Boolean): ImageRequest? {
    val width = widthPx.coerceIn(1, 2048)
    val height = heightPx.coerceIn(1, 2048)
    return images.request(url, headers, attempt)?.newBuilder()?.size(
        if (wholePage) Size(width, height) else Size(Dimension(minOf(width, 1024)), Dimension.Undefined))
        ?.maxBitmapSize(Size(2048, 4096))?.build()
}

internal fun readerWorkKey(installationKey: String, state: MediaBrowserState): ReaderWorkKey {
    val id = state.selectedItem?.id
    return ReaderWorkKey(installationKey.substringBefore(':'), id?.pluginId.orEmpty(),
        id?.let { "${it.kind.name}:${it.value}" }.orEmpty())
}
