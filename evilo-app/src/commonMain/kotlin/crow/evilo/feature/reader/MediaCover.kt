package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import crow.evilo.app.SessionImages
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.media_cover_preview
import crow.evilo.model.MediaItem
import crow.evilo.ui.EviloAsyncImage
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.eviloStringResource as stringResource

/** A media page, not a child loading/search visibility transition, owns both endpoints. */
internal data class MediaCoverTransitionContext(val visibility: AnimatedVisibilityScope?,
    val sourceKey: String, val origin: MediaBrowserPage)
internal val LocalMediaCoverTransitionContext = compositionLocalOf<MediaCoverTransitionContext?> { null }

internal data class MediaCoverHeaderContext(val mode: DetailHeaderMode, val retained: Boolean,
    val visibility: AnimatedVisibilityScope)
internal val LocalMediaCoverHeader = compositionLocalOf<MediaCoverHeaderContext?> { null }

internal enum class DetailHeaderPart { TITLE, AUTHORS, SOURCE, BACK, SETTINGS }
internal data class MediaCoverHeaderKey(val cover: MediaCoverKey)
/** Never share between sessions, source copies, list origins, works or changed artwork. */
internal data class MediaCoverKey(val scope: Any, val mediaId: Any, val url: String,
    val sourceKey: String = "", val origin: MediaBrowserPage = MediaBrowserPage.CATALOG)

internal fun mediaCoverKey(item: MediaItem, scope: Any, sourceKey: String, origin: MediaBrowserPage): MediaCoverKey? =
    item.coverUrl?.takeIf(String::isNotBlank)?.let { MediaCoverKey(scope, item.id, it, sourceKey, origin) }

@Composable
internal fun MediaCover(item: MediaItem, images: SessionImages, transitions: SharedTransitionScope,
    enabled: Boolean, modifier: Modifier, onPluginDetails: (() -> Unit)?,
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.medium, onPreview: ((MediaCoverPreviewTarget) -> Unit)? = null,
    toolbarHeight: Dp = 0.dp, coverPlaceholder: CatalogCoverArt? = null, titleWithCover: Boolean = true,
    onTitleReady: ((State<Float>) -> Unit)? = null,
    fallbackCaption: (@Composable (androidx.compose.ui.text.TextStyle) -> Unit)? = null,
    caption: (@Composable BoxScope.(height: Dp) -> Unit)? = null) {
    val context = LocalMediaCoverTransitionContext.current
    val header = LocalMediaCoverHeader.current
    val coverKey = context?.let { mediaCoverKey(item, images, it.sourceKey, it.origin) }
    var decoded by remember(coverKey) { mutableStateOf<coil3.Image?>(null) }
    val previewEligible = onPreview != null && header != null && coverKey != null
    val shared = mediaCoverSharedModifier(coverKey, transitions, enabled, shape, previewEligible)
    val previewLabel = stringResource(Res.string.media_cover_preview)
    val previewModifier = mediaCoverPreviewModifier(
        previewAvailable = previewEligible,
        active = LocalEviloPageActive.current && header?.retained != true,
        label = previewLabel,
    ) {
        val target = header ?: return@mediaCoverPreviewModifier
        val key = coverKey ?: return@mediaCoverPreviewModifier
        onPreview?.invoke(MediaCoverPreviewTarget(item, key, target.mode, decoded))
    }
    // Size the endpoint first; the image then draws inside the animated bounds.
    MediaImage(item.coverUrl, emptyMap(), images, crow.evilo.ui.displayText(item.title),
        modifier.then(shared).clip(shape).then(previewModifier),
        onPluginDetails = onPluginDetails, onDecodedImage = if (previewEligible) ({ decoded = it }) else null,
        toolbarHeight = toolbarHeight, coverPlaceholder = coverPlaceholder, titleWithCover = titleWithCover,
        onTitleReady = onTitleReady, fallbackCaption = fallbackCaption, caption = caption)
}

internal fun mediaCoverPreviewModifier(
    previewAvailable: Boolean,
    active: Boolean,
    label: String,
    onClick: () -> Unit,
): Modifier = if (previewAvailable && active) {
    Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
} else Modifier

/** Page, header-layout and preview transitions keep separate, stable registrations. */
@Composable
internal fun mediaCoverSharedModifier(coverKey: MediaCoverKey?, transitions: SharedTransitionScope,
    enabled: Boolean, shape: androidx.compose.ui.graphics.Shape, previewEligible: Boolean): Modifier {
    val visibility = LocalMediaCoverTransitionContext.current?.visibility
    val preview = LocalMediaCoverPreview.current
    val header = LocalMediaCoverHeader.current
    val sharingEnabled = rememberUpdatedState(enabled && preview?.retained != true && header?.retained != true)
    val config = remember {
        object : SharedTransitionScope.SharedContentConfig {
            override val SharedTransitionScope.SharedContentState.isEnabled: Boolean
                get() = sharingEnabled.value
            override val shouldKeepEnabledForOngoingAnimation: Boolean get() = false
        }
    }
    val headerShared = with(transitions) {
        if (header != null && coverKey != null) Modifier.sharedBounds(
            rememberSharedContentState(MediaCoverHeaderKey(coverKey)), header.visibility,
            enter = fadeIn(EviloMotion.spatialSpec()), exit = fadeOut(EviloMotion.spatialSpec()),
            boundsTransform = { _, _ -> EviloMotion.spatialSpec() },
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(shape), zIndexInOverlay = 1f)
        else Modifier
    }
    val previewShared = if (previewEligible && coverKey != null && preview != null && header != null) {
        mediaCoverPreviewModifier(transitions, MediaCoverPreviewKey(coverKey, header.mode),
            visible = !preview.open, shape = shape, zIndexInOverlay = 2f)
    } else Modifier
    val shared = with(transitions) {
        if (visibility != null && coverKey != null) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(coverKey, config),
                animatedVisibilityScope = visibility,
                boundsTransform = { _, _ -> EviloMotion.spatialSpec() },
                enter = fadeIn(EviloMotion.componentSpec()),
                exit = fadeOut(EviloMotion.componentSpec()),
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
                clipInOverlayDuringTransition = OverlayClip(shape),
                zIndexInOverlay = 1f,
            )
        } else Modifier
    }
    return previewShared.then(headerShared).then(shared)
}

@Composable
internal fun MediaImage(url: String?, headers: Map<String, String>, loader: SessionImages, description: String,
    modifier: Modifier = Modifier, naturalSize: Boolean = false, pageNumber: Int? = null, onPluginDetails: (() -> Unit)? = null,
    onDecodedImage: ((coil3.Image?) -> Unit)? = null, toolbarHeight: Dp = 0.dp,
    coverPlaceholder: CatalogCoverArt? = null, titleWithCover: Boolean = true, onTitleReady: ((State<Float>) -> Unit)? = null,
    fallbackCaption: (@Composable (androidx.compose.ui.text.TextStyle) -> Unit)? = null,
    caption: (@Composable BoxScope.(height: Dp) -> Unit)? = null) {
    var attempt by remember(url, headers, loader) { mutableStateOf(0) }
    val request = remember(url, headers, loader, attempt, naturalSize) { loader.request(url, headers, attempt, naturalSize) }
    EviloAsyncImage(request, loader.loader, description, modifier, naturalSize, onRetry = { attempt++ },
        address = url, pageNumber = pageNumber, onPluginDetails = onPluginDetails, onDecodedImage = onDecodedImage,
        coverToolbarHeight = toolbarHeight, coverPlaceholder = coverPlaceholder, titleWithCover = titleWithCover,
        onTitleReady = onTitleReady, fallbackCaption = fallbackCaption, coverCaption = caption)
}
