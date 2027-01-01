package crow.evilo.feature.reader

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.zIndex
import crow.evilo.app.*
import crow.evilo.app.resources.*
import crow.evilo.model.MediaItem
import crow.evilo.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelChildren
import org.jetbrains.compose.resources.stringResource

internal fun mediaCoverPreviewRetained(current: Boolean, target: Boolean, running: Boolean): Boolean =
    current || target || running

internal data class MediaCoverPreviewKey(val cover: MediaCoverKey, val headerMode: DetailHeaderMode)
internal data class MediaCoverPreviewTarget(val item: MediaItem, val cover: MediaCoverKey,
    val headerMode: DetailHeaderMode, val decodedImage: coil3.Image?)
internal data class MediaCoverPreviewContext(val open: Boolean, val retained: Boolean)
internal val LocalMediaCoverPreview = compositionLocalOf<MediaCoverPreviewContext?> { null }

/**
 * Crop and Fit present differently, so both endpoints register one key and let the overlay
 * draw the interpolated bounds. Visibility stays caller-managed: the detail endpoint is still
 * composed while the preview is open, which keeps the return bounds available.
 */
@Composable
internal fun mediaCoverPreviewModifier(transitions: SharedTransitionScope, key: MediaCoverPreviewKey,
    visible: Boolean, shape: Shape, zIndexInOverlay: Float): Modifier = with(transitions) {
    Modifier.sharedElementWithCallerManagedVisibility(rememberSharedContentState(key), visible,
        boundsTransform = { _, _ -> EviloMotion.spatialSpec() },
        clipInOverlayDuringTransition = OverlayClip(shape), zIndexInOverlay = zIndexInOverlay)
}

/** The cover stays under the transparent status bar; only controls consume its inset. */
@Composable
internal fun DetailCoverToolbar(onBack: () -> Unit, onSettings: () -> Unit, enabled: Boolean,
    modifier: Modifier = Modifier, scrimModifier: Modifier = Modifier,
    backModifier: Modifier = Modifier, settingsModifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().then(scrimModifier).background(Brush.verticalGradient(
            listOf(Color.Black.copy(alpha = 0.78f), Color.Black.copy(alpha = 0.36f), Color.Transparent))))
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onBack,
                enabled = enabled,
                modifier = backModifier.then(Modifier.size(EviloLayout.MinimumTouchTarget))
                    .background(Color.Black.copy(alpha = .28f), CircleShape),
            ) {
                Icon(EviloIcons.Back, stringResource(Res.string.source_back), tint = Color.White)
            }
            IconButton(
                onClick = onSettings,
                enabled = enabled,
                modifier = settingsModifier.then(Modifier.size(EviloLayout.MinimumTouchTarget))
                    .background(Color.Black.copy(alpha = .28f), CircleShape),
            ) {
                Icon(EviloIcons.Settings, stringResource(Res.string.detail_settings_title), tint = Color.White)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailAuthorSourceLabels(item: MediaItem, authors: String, source: String, sourceLanguage: String?,
    modifier: Modifier = Modifier, authorModifier: Modifier = Modifier, sourceModifier: Modifier = Modifier) {
    if (authors.isBlank() && source.isBlank() && sourceLanguage.isNullOrBlank()) return
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
        if (source.isNotBlank() || !sourceLanguage.isNullOrBlank()) FlowRow(sourceModifier.fillMaxWidth(),
            itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
            if (source.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                Icon(EviloIcons.Link, null, Modifier.size(EviloLayout.InlineIconSize), tint = colors.primary)
                EviloEllipsisText(stringResource(Res.string.detail_settings_source, source),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 1, identity = item.id to DetailHeaderPart.SOURCE)
            }
            if (!sourceLanguage.isNullOrBlank()) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                Icon(EviloIcons.Language, null, Modifier.size(EviloLayout.InlineIconSize), tint = colors.primary)
                EviloEllipsisText(stringResource(Res.string.detail_source_language, sourceLanguageLabel(sourceLanguage)),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
            }
        }
        if (authors.isNotBlank()) Row(authorModifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            val firstLine = with(androidx.compose.ui.platform.LocalDensity.current) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
            Icon(EviloIcons.Author, null, Modifier.padding(top = (firstLine - EviloLayout.InlineIconSize).coerceAtLeast(EviloSpacing.ExtraSmall) / 2)
                .size(EviloLayout.InlineIconSize), tint = colors.primary)
            EviloEllipsisText(stringResource(Res.string.detail_cover_authors, authors), Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurface,
                maxLines = 3, identity = item.id to DetailHeaderPart.AUTHORS)
        }
    }
}

/** Chrome actions over the fullscreen cover; each tap maps to one preview action. */
@Composable
internal fun MediaCoverPreviewTopBar(
    enabled: Boolean,
    pending: Boolean,
    prepared: Boolean,
    canSave: Boolean,
    canShare: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().background(Brush.verticalGradient(
        listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)))
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = onDismiss,
            enabled = enabled,
            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
        ) {
            Icon(EviloIcons.Back, stringResource(Res.string.source_back), tint = Color.White)
        }
        Spacer(Modifier.weight(1f))
        EviloAppBarAction(canSave) {
            IconButton(onClick = onSave, enabled = enabled && !pending,
                modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
                Icon(EviloIcons.Save,
                    stringResource(if (prepared) Res.string.image_actions_save else Res.string.image_actions_prepare_save),
                    tint = Color.White)
            }
        }
        EviloAppBarAction(canShare) {
            IconButton(onClick = onShare, enabled = enabled && !pending,
                modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
                Icon(EviloIcons.Share,
                    stringResource(if (prepared) Res.string.image_actions_share else Res.string.image_actions_prepare_share),
                    tint = Color.White)
            }
        }
    }
}

/** No export fetch occurs on entry. Every fetch and platform export requires a tap. */
@Composable
internal fun MediaCoverPreview(target: MediaCoverPreviewTarget, images: SessionImages, transitions: SharedTransitionScope,
    visible: Boolean, enabled: Boolean,
    onDismiss: () -> Unit, onPluginDetails: (() -> Unit)?) {
    val item = target.item
    var attempt by remember(item.id, images) { mutableStateOf(0) }
    val request = remember(item.coverUrl, images, attempt) { images.request(item.coverUrl, emptyMap(), attempt) }
    val exporter = rememberImageExportService()
    val parent = rememberCoroutineScope()
    val job = remember(images, item.id) { SupervisorJob(parent.coroutineContext[Job]) }
    val scope = remember(job) { kotlinx.coroutines.CoroutineScope(parent.coroutineContext + job) }
    var prepared by remember(request) { mutableStateOf<OriginalImage?>(null) }
    var pending by remember(request) { mutableStateOf(false) }
    var result by remember(request) { mutableStateOf<ImageExportResult?>(null) }
    val connected by images.connected.collectAsState()
    DisposableEffect(exporter, job) { onDispose { job.cancel(); exporter.close() } }
    LaunchedEffect(visible, connected) {
        if (!visible || !connected) { job.cancelChildren(); prepared = null }
        if (!connected) onDismiss()
    }
    fun export(action: ImageExportAction) {
        if (!enabled || !connected || pending || request == null) return
        pending = true
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val original = prepared
                if (original == null) {
                    val verified = images.original(request)
                    validateOriginalImage(verified.bytes)
                    prepared = verified
                } else {
                    images.approveOriginal(request)
                    // Never put provider titles, private URLs or headers in an exported name.
                    val filename = imageExportFilename(1, original.metadata.mimeType).replace("evilo-page-1", "evilo-cover")
                    result = exporter.export(original, filename, action)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { result = ImageExportResult.FAILED }
            finally { pending = false }
        }
    }
    val shared = mediaCoverPreviewModifier(transitions, MediaCoverPreviewKey(target.cover, target.headerMode),
        visible, RectangleShape, zIndexInOverlay = 3f)
    val progress by animateFloatAsState(if (visible) 1f else 0f, EviloMotion.spatialSpec(),
        label = "preview chrome and zoom")
    val chrome = with(transitions) { Modifier.renderInSharedTransitionScopeOverlay(zIndexInOverlay = 4f) }
        .graphicsLayer { alpha = progress }
    Box(Modifier.fillMaxSize().eviloTransitionInput(enabled)) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = progress }.background(Color.Black))
        ReaderImageGestures(target.cover, enabled, Modifier.fillMaxSize()) { zoom ->
            Box(Modifier.fillMaxSize().then(shared).graphicsLayer { clip = true }) {
                EviloAsyncImage(request, images.loader, item.title, Modifier.fillMaxSize().graphicsLayer {
                    val current = zoom.value
                    val scale = 1f + (current.scale - 1f) * progress
                    scaleX = scale; scaleY = scale
                    translationX = current.offset.x * progress
                    translationY = current.offset.y * progress
                }, contentScale = ContentScale.Fit, presentation = ImagePresentation.COVER,
                    onRetry = { if (enabled) attempt++ }, onPluginDetails = onPluginDetails,
                    fallbackImage = target.decodedImage, containerColor = Color.Transparent)
            }
        }
        MediaCoverPreviewTopBar(
            enabled = enabled,
            pending = pending,
            prepared = prepared != null,
            canSave = exporter.capabilities.save,
            canShare = exporter.capabilities.share,
            onDismiss = onDismiss,
            onSave = { export(ImageExportAction.SAVE) },
            onShare = { export(ImageExportAction.SHARE) },
            modifier = Modifier.align(Alignment.TopCenter).zIndex(1f).then(chrome),
        )
        val status = when {
            pending -> stringResource(Res.string.image_actions_preparing)
            result != null -> stringResource(when (result!!) {
                ImageExportResult.COMPLETED -> Res.string.image_export_completed
                ImageExportResult.PRESENTED -> Res.string.image_export_presented
                ImageExportResult.CANCELLED -> Res.string.image_export_cancelled
                ImageExportResult.NEEDS_ACTIVATION -> Res.string.image_export_activation
                ImageExportResult.UNSUPPORTED -> Res.string.image_export_unsupported
                ImageExportResult.FAILED -> Res.string.image_export_failed
            })
            prepared != null -> stringResource(Res.string.image_actions_prepared) + "\n" +
                stringResource(Res.string.image_info_privacy)
            else -> null
        }
        if (status != null) Text(status, Modifier.align(Alignment.BottomCenter).zIndex(1f).then(chrome)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .padding(EviloSpacing.Large).background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.small)
            .padding(EviloSpacing.Small), color = Color.White, style = MaterialTheme.typography.bodySmall)
    }
}
