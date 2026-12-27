package crow.evilo.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.maxBitmapSize
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import crow.evilo.app.SessionImages
import crow.evilo.ui.EviloAsyncImage
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.ImagePresentation

/** Only visible cells request bounded thumbnails; the strip does not preload a chapter. */
@Composable
internal fun ReaderPageThumbnails(state: MediaBrowserState, currentUnit: Int, count: Int, images: SessionImages,
    reverse: Boolean, enabled: Boolean, onPage: (Int) -> Unit, attemptFor: (Int) -> Int = { 0 },
    onReload: (Int) -> Unit = {}) {
    val list = rememberLazyListState()
    val labelHeight = readerThumbnailLabelHeight()
    val extraHeight = labelHeight - 32.dp
    LaunchedEffect(currentUnit, count, enabled) {
        if (enabled && count > 0 && list.layoutInfo.visibleItemsInfo.none { it.index == currentUnit }) {
            val target = currentUnit.coerceIn(0, count - 1)
            if (EviloMotion.durationScale <= 0f) list.scrollToItem(target) else list.animateScrollToItem(target)
        }
    }
    LazyRow(state = list, reverseLayout = reverse, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        modifier = Modifier.height(100.dp + extraHeight), userScrollEnabled = enabled) {
        items(count, key = { it }) { unit ->
            val address = readerUnitPosition(state, unit)
            val page = if (address?.kind == ReaderUnitKind.IMAGE) state.content?.images?.getOrNull(address.index) else null
            val attempt = attemptFor(address?.index ?: -1)
            val request = remember(images, page, attempt) {
                readerThumbnailRequest(images, page?.imageUrl, page?.headers.orEmpty(), attempt)
            }
            val current = unit == currentUnit
            val label = readerUnitLabel(state, unit, count)
            Box(Modifier.width(64.dp).height(96.dp + extraHeight).clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(if (current) 2.dp else 1.dp,
                    if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    MaterialTheme.shapes.medium)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
                    enabled = enabled, onClickLabel = label, role = Role.Button) { onPage(unit) }
                .semantics { selected = current }, contentAlignment = Alignment.Center) {
                if (page != null) EviloAsyncImage(request, images.loader, label,
                    Modifier.fillMaxSize(), contentScale = ContentScale.Crop, presentation = ImagePresentation.COVER,
                    onRetry = { address?.index?.let(onReload) }, address = page.imageUrl)
                else Icon(if (address?.kind == ReaderUnitKind.TEXT) EviloIcons.Novel else EviloIcons.Image, null)
                ReaderThumbnailLabel((unit + 1).toString(), current, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

/** The strip and scrubber share one bounded bitmap variant, separate from full-page cache entries. */
internal fun readerThumbnailRequest(images: SessionImages, url: String?, headers: Map<String, String>, attempt: Int): ImageRequest? =
    images.request(url, headers, attempt)?.newBuilder()
        ?.size(Size(240, 360))
        // Fit decoding keeps extreme-ratio strips within bounds; display still center-crops the bitmap.
        ?.scale(Scale.FIT)
        ?.precision(Precision.INEXACT)
        ?.maxBitmapSize(Size(384, 576))
        // The approval interceptor keeps these extras when installing its session/URL/header key.
        // A new retry revision misses once; later previews of that revision can read its cached bitmap.
        ?.memoryCacheKeyExtra("reader-preview", "240x360:v1:$attempt")
        ?.memoryCachePolicy(CachePolicy.ENABLED)
        ?.build()

@Composable
private fun readerThumbnailLabelHeight(): Dp {
    val lineHeight = with(LocalDensity.current) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
    return maxOf(32.dp, lineHeight + EviloSpacing.Small)
}

/** The number keeps its own contrast over the lower image edge. */
@Composable
internal fun ReaderThumbnailLabel(label: String, current: Boolean = false, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(readerThumbnailLabelHeight())
        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)))),
        contentAlignment = Alignment.BottomCenter) {
        Text(label, Modifier.padding(bottom = 3.dp).clip(MaterialTheme.shapes.extraSmall)
            .background(if (current) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)
                else Color.Black.copy(alpha = 0.18f))
            .padding(horizontal = EviloSpacing.ExtraSmall, vertical = 1.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = if (current) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
            maxLines = 1)
    }
}
