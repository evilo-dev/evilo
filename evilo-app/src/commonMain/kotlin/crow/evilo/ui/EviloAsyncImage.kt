package crow.evilo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.animation.core.Animatable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import crow.evilo.feature.reader.CatalogCoverArt
import crow.evilo.feature.reader.CatalogCoverPlaceholder
import crow.evilo.feature.reader.CatalogDisplaySettings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.painter.Painter
import crow.evilo.network.ktor.HttpTransferProgress
import kotlin.time.TimeSource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import crow.evilo.app.EviloImageData
import kotlinx.coroutines.delay
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.CrossfadePainter
import coil3.compose.asPainter
import coil3.decode.DataSource
import coil3.request.ImageRequest
import crow.evilo.app.resources.*
import crow.evilo.feature.reader.ImageFailure
import crow.evilo.feature.reader.ImageFailureKind
import crow.evilo.feature.reader.imageFailure
import crow.evilo.ui.eviloStringResource as stringResource
import kotlin.time.Duration.Companion.milliseconds

internal enum class ImagePresentation { ICON, COVER, PAGE }

@Composable
internal fun EviloAsyncImage(
    request: ImageRequest?,
    loader: ImageLoader,
    description: String,
    modifier: Modifier = Modifier,
    naturalSize: Boolean = false,
    contentScale: ContentScale = if (naturalSize) ContentScale.Fit else ContentScale.Crop,
    onRetry: (() -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    presentation: ImagePresentation = if (naturalSize) ImagePresentation.PAGE else ImagePresentation.COVER,
    address: String? = null,
    pageNumber: Int? = null,
    onPluginDetails: (() -> Unit)? = null,
    onFailure: ((ImageFailure?) -> Unit)? = null,
    pageFade: Boolean = true,
    onDecodedImage: ((coil3.Image?) -> Unit)? = null,
    fallbackImage: coil3.Image? = null,
    containerColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    coverToolbarHeight: Dp = 0.dp,
    coverPlaceholder: CatalogCoverArt? = null,
    titleWithCover: Boolean = true,
    onTitleReady: ((State<Float>) -> Unit)? = null,
    fallbackCaption: (@Composable (androidx.compose.ui.text.TextStyle) -> Unit)? = null,
    coverCaption: (@Composable BoxScope.(height: Dp) -> Unit)? = null,
) {
    val progressFlow = remember(request) { runCatching { crow.evilo.app.imageRequestLoadState(request) }.getOrNull() }
    val loadState = progressFlow?.collectAsState()
    // Byte updates belong to the progress overlay, not to the Coil painter.
    val phase by remember(loadState) { androidx.compose.runtime.derivedStateOf { loadState?.value?.phase } }
    val active = LocalEviloPageActive.current
    // A memory hit resolves without presenting a queued spinner on every remount.
    var loadingVisible by remember(request, loader) { mutableStateOf(false) }

    var state by remember(request, loader) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }
    var showDetails by remember(request, loader) { mutableStateOf(false) }
    val motionDurationScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val pace = LocalEviloMotionScale.current
    val coverMotionOff = presentation == ImagePresentation.COVER &&
        LocalEviloMotionSettings.current.panel == crow.evilo.appearance.PanelTransitionStyle.NONE
    val revealScale = if (coverMotionOff) 0f else (motionDurationScale?.scaleFactor ?: 1f) * pace
    val hasFallback = fallbackImage != null
    val captioned = coverCaption != null && presentation == ImagePresentation.COVER
    val layered = captioned || coverPlaceholder != null
    val transform: (AsyncImagePainter.State) -> AsyncImagePainter.State = remember(presentation, contentScale, revealScale, pageFade, hasFallback, layered) {
        { next ->
            if (next is AsyncImagePainter.State.Success && !hasFallback && !layered) next.copy(painter = imageRevealPainter(
                next.painter, next.result.dataSource, presentation, pageFade,
                revealScale, contentScale,
            )) else next
        }
    }
    val error = (state as? AsyncImagePainter.State.Error)?.result?.throwable
    val failure = remember(error, address) { error?.let { imageFailure(it, address) } }
    val failureCallback by rememberUpdatedState(onFailure)
    LaunchedEffect(request, failure) { failureCallback?.invoke(failure) }
    val latestRetry by rememberUpdatedState(onRetry)
    val latestActive by rememberUpdatedState(active)
    val latestRequest by rememberUpdatedState(request)
    val latestFailure by rememberUpdatedState(failure)
    val coverIdentity = (request?.data as? EviloImageData)?.rawKey ?: request
    val retrySequence = remember(loader, coverIdentity) { CoverRetrySequence() }
    // Retrying a failed cover must not hide the only readable title again.
    var failedOnce by remember(loader, coverIdentity) { mutableStateOf(false) }
    if (captioned && failure != null && !failedOnce) SideEffect { failedOnce = true }
    val syncCaption = titleWithCover && !failedOnce
    val manualRetry: (() -> Unit)? = onRetry?.let { callback ->
        { retrySequence.stop(); callback() }
    }
    LaunchedEffect(request, failure, active, onRetry != null, presentation) {
        val retryFailure = failure ?: return@LaunchedEffect
        if (!active || presentation != ImagePresentation.COVER || onRetry == null || !retryFailure.canAutoRetry()) return@LaunchedEffect
        val wait = retrySequence.nextDelay() ?: return@LaunchedEffect
        delay(wait)
        if (latestActive && latestRequest == request && latestFailure == retryFailure) latestRetry?.invoke()
    }
    val image = (state as? AsyncImagePainter.State.Success)?.result?.image
    val latestDecodedImage by rememberUpdatedState(onDecodedImage)
    if (onDecodedImage != null) SideEffect { latestDecodedImage?.invoke(image) }
    if (onTitleReady != null && (request == null || failure != null)) {
        val opaque = remember { mutableStateOf(1f) }
        SideEffect { onTitleReady(opaque) }
    }
    LaunchedEffect(request, loader, image != null, failure != null, active, phase) {
        if (request == null || image != null || failure != null || !active) loadingVisible = false
        else if (!loadingVisible && phase != crow.evilo.app.ImageLoadPhase.READY) {
            // Presentation only: allow fast cache responses to resolve before mounting an indicator.
            // A retained READY state stays quiet on cache hits; a real refetch publishes DOWNLOADING.
            delay(120L)
            loadingVisible = true
        }
        // Once shown, keep the indicator through DECODING/READY until painter success arrives.
    }
    val sized = if (naturalSize) {
        // Reuse the last decoded shape on remount, without subscribing layout to byte updates.
        val initialRatio = remember(request, loader) { progressFlow?.value?.pageAspectRatio }
        val ratio = image?.let { it.width.toFloat() / it.height } ?: initialRatio?.takeIf { failure == null } ?: 1f
        modifier.aspectRatio(ratio.coerceIn(1f / 32f, 32f))
    } else modifier
    val status = if (request == null) stringResource(when (presentation) {
        ImagePresentation.PAGE -> Res.string.image_missing_page
        ImagePresentation.ICON -> Res.string.image_missing_icon
        ImagePresentation.COVER -> Res.string.source_image_missing
    })
        else failure?.let { imageFailureLabel(it) } ?: stringResource(Res.string.image_loading)
    BoxWithConstraints(sized.background(containerColor).semantics {
        if (image == null && (fallbackImage == null || failure != null)) stateDescription = status
    }, contentAlignment = Alignment.Center) {
        if (fallbackImage != null && image == null && failure == null) {
            val context = coil3.compose.LocalPlatformContext.current
            androidx.compose.foundation.Image(remember(fallbackImage, context) { fallbackImage.asPainter(context) },
                contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = contentScale)
        }
        val illustratedFallback = request == null && coverPlaceholder != null &&
            (coverPlaceholder.style == CatalogCoverPlaceholder.PEAKS || coverPlaceholder.style == CatalogCoverPlaceholder.ORBIT ||
                coverPlaceholder.colorRgb != CatalogDisplaySettings.FollowTheme)
        if (presentation == ImagePresentation.COVER && !hasFallback && placeholder == null) {
            androidx.compose.animation.AnimatedVisibility(
                visible = (request != null || illustratedFallback) && image == null && failure == null,
                enter = androidx.compose.animation.EnterTransition.None,
                exit = androidx.compose.animation.fadeOut(EviloMotion.componentSpec()),
            ) {
                EviloCoverPlaceholder(coverPlaceholder ?: CatalogCoverArt(),
                    Modifier.fillMaxSize(), loading = request != null && loadingVisible && active && revealScale > 0f)
            }
        }
        if (request != null) {
            val picture: @Composable () -> Unit = {
                AsyncImage(model = request, contentDescription = description, imageLoader = loader,
                    modifier = Modifier.fillMaxSize(), contentScale = contentScale, transform = transform, onState = { state = it })
            }
            if (!layered) picture() else {
                // Only the synchronized mode puts the caption inside the image's arrival layer.
                val source = (state as? AsyncImagePainter.State.Success)?.result?.dataSource
                val instant = source == DataSource.MEMORY_CACHE || revealScale <= 0f || hasFallback
                val arrival = remember(request, loader, source) { Animatable(if (instant && image != null) 1f else 0f) }
                if (onTitleReady != null && image != null) SideEffect { onTitleReady(arrival.asState()) }
                LaunchedEffect(arrival, instant) {
                    if (image == null) return@LaunchedEffect
                    if (instant) arrival.snapTo(1f) else arrival.animateTo(1f, EviloMotion.componentSpec())
                }
                Box(Modifier.fillMaxSize().graphicsLayer {
                    alpha = if (image == null) 0f else if (instant) 1f else arrival.value
                }) {
                    picture()
                    if (image != null && syncCaption) coverCaption?.invoke(this, this@BoxWithConstraints.maxHeight)
                }
                if (!syncCaption && failure == null) coverCaption?.invoke(this, maxHeight)
            }
        } else if (illustratedFallback) {
            coverCaption?.invoke(this, maxHeight)
        }
        val indicatorSize = if (presentation == ImagePresentation.COVER)
            minOf(40.dp, maxWidth - 8.dp, maxHeight - 8.dp).coerceAtLeast(1.dp) else EviloLayout.MinimumTouchTarget
        // An immediate caption can occupy most of a three-column card or a short pinned header.
        // Give the title and toolbar priority over the centered transfer indicator.
        val indicatorFits = if (captioned && !syncCaption) {
            val header = coverToolbarHeight > 0.dp
            val style = if (header) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall
            val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
            val captionSpace = lineHeight * 2 + if (header) EviloSpacing.ExtraLarge else EviloSpacing.Large
            (maxHeight - indicatorSize) / 2 >= maxOf(captionSpace, coverToolbarHeight)
        } else true
        androidx.compose.animation.AnimatedVisibility(
            visible = indicatorFits && loadingVisible && image == null && failure == null && request != null && placeholder == null &&
                !hasFallback && presentation != ImagePresentation.ICON &&
                (coverPlaceholder == null || (loadState?.value?.progress?.totalBytes ?: 0L) > 0L),
            enter = androidx.compose.animation.fadeIn(EviloMotion.componentSpec()),
            exit = androidx.compose.animation.fadeOut(EviloMotion.componentSpec()),
        ) {
            ImageTransferIndicator(loadState?.value?.progress, request, indicatorSize)
        }
        if (image == null && !illustratedFallback) {
            // Keep the failure controls below the immersive toolbar. In a very short landscape
            // header they share the toolbar's row, between the Back and Settings targets.
            val toolbar = if (failure != null && captioned) coverToolbarHeight else 0.dp
            val top = minOf(toolbar, (maxHeight - EviloLayout.MinimumTouchTarget).coerceAtLeast(0.dp))
            val side = if (top < toolbar) EviloLayout.MinimumTouchTarget + EviloSpacing.Small else 0.dp
            val availableWidth = maxWidth - side * 2
            val availableHeight = maxHeight - top
            val failureArea = Modifier.padding(start = side, end = side, top = top)
            val compactFailure = presentation == ImagePresentation.COVER && failure != null &&
                availableHeight < 148.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            if (placeholder != null) placeholder()
            else if (compactFailure) {
                val retry = failure.canRetry && manualRetry != null
                val actions: @Composable () -> Unit = {
                    ImageFailureActions(description, retry, imageFailureShowsDetails(retry, availableWidth),
                        onRetry = { manualRetry?.invoke() }, onDetails = { showDetails = true })
                }
                val caption: @Composable () -> Unit = {
                    if (fallbackCaption != null) fallbackCaption(MaterialTheme.typography.labelMedium)
                    else Text(description, style = MaterialTheme.typography.labelMedium, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                }
                if (captioned && (availableWidth >= 200.dp || availableHeight < EviloLayout.MinimumTouchTarget + 24.dp)) {
                    Row(failureArea.padding(horizontal = EviloSpacing.Small), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).padding(end = EviloSpacing.Small)) { caption() }
                        actions()
                    }
                } else Column(failureArea, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (captioned) Box(Modifier.heightIn(max = (availableHeight - EviloLayout.MinimumTouchTarget).coerceAtLeast(0.dp))
                        .padding(horizontal = EviloSpacing.Small)) { caption() }
                    actions()
                }
            } else Column(failureArea.padding(EviloSpacing.Medium), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                if (captioned && (failure != null || request == null)) {
                    if (fallbackCaption != null) fallbackCaption(MaterialTheme.typography.titleSmall)
                    else Text(description, style = MaterialTheme.typography.titleSmall, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface)
                }
                if (failure == null) {
                    if (request == null || presentation == ImagePresentation.ICON)
                        Icon(EviloIcons.Image, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (request == null) Text(status, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    if (presentation == ImagePresentation.PAGE) Text(pageNumber?.let { stringResource(Res.string.image_page_failed_number, it) }
                        ?: stringResource(Res.string.image_page_failed), style = MaterialTheme.typography.titleSmall)
                    val label = if (presentation == ImagePresentation.COVER && failure.kind in setOf(ImageFailureKind.NETWORK, ImageFailureKind.HTTP, ImageFailureKind.UNKNOWN))
                        stringResource(Res.string.image_cover_failed) else imageFailureLabel(failure)
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val hasRetry = failure.canRetry && manualRetry != null
                    ImageFailureActions(
                        description = description,
                        hasRetry = hasRetry,
                        showDetails = imageFailureShowsDetails(hasRetry, this@BoxWithConstraints.maxWidth),
                        onRetry = { manualRetry?.invoke() },
                        onDetails = { showDetails = true },
                        showPluginDetails = presentation == ImagePresentation.PAGE &&
                            failure.kind == ImageFailureKind.PERMISSION && onPluginDetails != null,
                        onPluginDetails = onPluginDetails,
                    )
                }
            }
        }
    }
    if (showDetails && failure != null) EviloImageErrorDetails(failure, onDismiss = { showDetails = false }, onPluginDetails = onPluginDetails, onRetry = manualRetry)
}

/** Keep Retry visible on narrow covers instead of splitting the row with Info. */
internal fun imageFailureShowsDetails(hasRetry: Boolean, availableWidth: Dp): Boolean =
    !hasRetry || availableWidth >= EviloLayout.MinimumTouchTarget * 2 + EviloSpacing.Small + EviloSpacing.Medium * 2

@Composable
internal fun ImageFailureActions(
    description: String,
    hasRetry: Boolean,
    showDetails: Boolean,
    onRetry: () -> Unit,
    onDetails: () -> Unit,
    showPluginDetails: Boolean = false,
    onPluginDetails: (() -> Unit)? = null,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            if (hasRetry) IconButton(
                onClick = onRetry,
                modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.Refresh, stringResource(Res.string.image_retry_for, description))
            }
            if (showDetails) IconButton(
                onClick = onDetails,
                modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.Info, stringResource(Res.string.image_details))
            }
        }
        if (showPluginDetails && onPluginDetails != null) TextButton(
            onClick = onPluginDetails,
            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
        ) {
            Text(stringResource(Res.string.plugin_details_action))
        }
    }
}

/** One fixed slot from unknown transfer size through byte completion and drawable readiness. */
@Composable
private fun ImageTransferIndicator(progress: crow.evilo.network.ktor.HttpTransferProgress?, identity: Any?, size: androidx.compose.ui.unit.Dp) {
    val measured = retainedImageTransferFraction(null, progress)
    val shown = remember(identity) { Animatable(measured ?: 0f) }
    var lastMeasurement by remember(identity) { mutableStateOf(measured) }
    LaunchedEffect(identity, progress) {
        val next = retainedImageTransferFraction(lastMeasurement, progress)
        if (next != null) {
            // Keep the last actual fraction through decode/READY and absent totals; never restart at zero.
            if (lastMeasurement == null) {
                shown.snapTo(next)
                lastMeasurement = next
            } else {
                lastMeasurement = next
                shown.animateTo(next, EviloMotion.componentSpec())
            }
        }
    }
    val known = lastMeasurement != null
    val percent by remember(shown) { androidx.compose.runtime.derivedStateOf { imageTransferPercent(shown.value) } }
    val stroke = if (size >= 32.dp) 4.dp else 2.5.dp
    androidx.compose.foundation.layout.Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        androidx.compose.animation.Crossfade(known, animationSpec = EviloMotion.componentSpec(), label = "image transfer ring") { determinate ->
            if (determinate) CircularProgressIndicator(progress = { shown.value }, modifier = Modifier.size(size),
                strokeWidth = stroke, strokeCap = StrokeCap.Round)
            else CircularProgressIndicator(Modifier.size(size), strokeWidth = stroke, strokeCap = StrokeCap.Round)
        }
        // Do not shrink type below a readable size for thumbnails or large accessibility font scales.
        val fitsLabel = size >= 32.dp && with(LocalDensity.current) { size.toPx() >= 30.sp.toPx() }
        androidx.compose.animation.AnimatedVisibility(known && percent > 0 && fitsLabel,
            enter = androidx.compose.animation.fadeIn(EviloMotion.componentSpec()),
            exit = androidx.compose.animation.fadeOut(EviloMotion.exitSpec())) {
            val percentText = stringResource(Res.string.image_transfer_percent, percent)
            Text(percentText, style = MaterialTheme.typography.labelSmall.copy(lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                alignment = androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                trim = androidx.compose.ui.text.style.LineHeightStyle.Trim.None,
                mode = androidx.compose.ui.text.style.LineHeightStyle.Mode.Minimum)),
                color = MaterialTheme.colorScheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1, modifier = Modifier.semantics { stateDescription = percentText })
        }
    }
}

/** No percentage before received bytes; decoding never clears or decreases a measured transfer. */
internal fun retainedImageTransferFraction(previous: Float?, progress: HttpTransferProgress?): Float? {
    val total = progress?.totalBytes?.takeIf { it > 0L } ?: return previous
    if (progress.receivedBytes <= 0L) return previous
    val measured = (progress.receivedBytes.toDouble() / total).toFloat().coerceIn(0f, 1f)
    return maxOf(previous ?: measured, measured)
}

/** Positive measured transfer stays visibly positive without rounding incomplete bytes to 100%. */
internal fun imageTransferPercent(fraction: Float): Int = when {
    fraction >= 1f -> 100
    fraction > 0f -> (fraction * 100).toInt().coerceIn(1, 99)
    else -> 0
}

/** Coil owns drawing/invalidation; wrapping the state painter does not replace its approved request. */
internal fun imageRevealPainter(painter: Painter, source: DataSource, presentation: ImagePresentation,
    pageFade: Boolean, durationScale: Float, contentScale: ContentScale,
    timeSource: TimeSource = TimeSource.Monotonic): Painter {
    val fade = presentation == ImagePresentation.COVER || (presentation == ImagePresentation.PAGE && pageFade)
    if (!fade || source == DataSource.MEMORY_CACHE || durationScale <= 0f) return painter
    return CrossfadePainter(start = null, end = painter, contentScale = contentScale,
        duration = (EviloMotion.ComponentDurationMillis * durationScale).toInt().coerceAtLeast(1).milliseconds,
        timeSource = timeSource, preferEndFirstIntrinsicSize = true)
}

/** Two finite retries per mounted cover identity; manual Retry stays available afterwards. */
internal class CoverRetrySequence {
    private var attempts = 0
    fun nextDelay(): Long? {
        if (attempts >= 2) return null
        return if (attempts++ == 0) 750L else 1_500L
    }
    fun stop() { attempts = 2 }
}

/** Do not automatically repeat authentication, missing-resource, policy, decode or limit failures. */
internal fun ImageFailure.canAutoRetry(): Boolean = !redirectRejected && when (kind) {
    ImageFailureKind.NETWORK -> true
    ImageFailureKind.HTTP -> httpStatus?.let { it == 408 || it in 500..599 } == true
    else -> false
}
