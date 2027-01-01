package crow.evilo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import crow.evilo.app.EviloImages
import crow.evilo.feature.library.MediaLibraryStore
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.model.MediaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A library row can only resolve local, publisher-qualified bytes, never a network URL. */
internal class SavedArtwork(val images: EviloImages, val library: MediaLibraryStore)
internal val LocalSavedArtwork = staticCompositionLocalOf<SavedArtwork?> { null }

@Composable
internal fun EviloWorkCover(
    work: MediaLibraryWorkKey,
    revision: Any? = null,
    small: Boolean = false,
    local: (suspend () -> ByteArray?)? = null,
) {
    val source = LocalSavedArtwork.current
    val kind = work.mediaId.kind
    val colors = MaterialTheme.colorScheme
    val ratio = if (kind == MediaKind.FILM) 16f / 9f else 4f / 5f
    val width = when {
        small -> 48.dp
        kind == MediaKind.FILM -> 96.dp
        else -> 72.dp
    }
    Box(Modifier.width(width).aspectRatio(ratio).clip(MaterialTheme.shapes.small)
        .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.surfaceContainerHigh))),
        contentAlignment = Alignment.Center) {
        Icon(EviloIcons.kind(kind), null, Modifier.size(if (small) EviloLayout.InlineIconSize else EviloLayout.IconSize),
            tint = colors.onPrimaryContainer)
        if (source != null) key(work, revision, source) {
            val request by produceState<ImageRequest?>(null) {
                try {
                    val bytes = local?.invoke() ?: source.library.workCover(work)
                    if (bytes != null) value = withContext(Dispatchers.Default) { source.images.savedCoverRequest(work, bytes) }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { /* A missing thumbnail never hides the work or its actions. */ }
            }
            request?.let {
                AsyncImage(model = it, imageLoader = source.images.loader, contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
    }
}
