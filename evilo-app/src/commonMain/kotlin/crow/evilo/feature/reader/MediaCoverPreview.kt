package crow.evilo.feature.reader

import androidx.compose.ui.text.style.TextAlign

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import crow.evilo.app.*
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.mediaKindLabel
import crow.evilo.model.MediaItem
import crow.evilo.ui.*
import crow.evilo.ui.eviloStringResource as stringResource
import org.jetbrains.compose.resources.stringResource as rawStringResource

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
    val backplate = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = .24f))
    Box(modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().then(scrimModifier).background(Brush.verticalGradient(
            listOf(Color.Black.copy(alpha = 0.78f), Color.Black.copy(alpha = 0.36f), Color.Transparent))))
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = EviloSpacing.Small, vertical = EviloSpacing.ExtraSmall),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onBack,
                enabled = enabled,
                modifier = backModifier.size(EviloLayout.MinimumTouchTarget),
                colors = backplate,
                shape = MaterialTheme.shapes.small,
            ) {
                Icon(EviloIcons.Back, stringResource(Res.string.source_back), tint = Color.White)
            }
            IconButton(
                onClick = onSettings,
                enabled = enabled,
                modifier = settingsModifier.size(EviloLayout.MinimumTouchTarget),
                colors = backplate,
                shape = MaterialTheme.shapes.small,
            ) {
                Icon(EviloIcons.Settings, stringResource(Res.string.detail_settings_title), tint = Color.White)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailAuthorSourceLabels(item: MediaItem, authors: String, source: String, sourceLanguage: String?,
    modifier: Modifier = Modifier, authorModifier: Modifier = Modifier, sourceModifier: Modifier = Modifier,
    compact: Boolean = false) {
    val card = if (compact) Modifier else Modifier.background(eviloControlFill(), MaterialTheme.shapes.medium)
        .padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small)
    Column(modifier.fillMaxWidth().then(card), horizontalAlignment = if (compact) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else EviloSpacing.ExtraSmall)) {
        val spacing = if (compact) Arrangement.spacedBy(EviloSpacing.Medium, Alignment.CenterHorizontally)
            else Arrangement.spacedBy(EviloSpacing.Medium)
        val lines = Arrangement.spacedBy(EviloSpacing.ExtraSmall)
        // EviloEllipsisText converts the formatted credits once. A second pass can corrupt surnames.
        if (source.isNotBlank()) DetailCredit(EviloIcons.Link, rawStringResource(Res.string.detail_settings_source, source),
            sourceModifier.fillMaxWidth(), lines = if (compact) 1 else 2, compact = compact, value = source)
        if (authors.isNotBlank()) DetailCredit(EviloIcons.Author, rawStringResource(Res.string.detail_cover_authors, authors),
            authorModifier.fillMaxWidth(), lines = if (compact) 2 else 3, compact = compact, value = authors)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = spacing, verticalArrangement = lines,
            itemVerticalAlignment = Alignment.CenterVertically) {
            if (!sourceLanguage.isNullOrBlank()) {
                val language = sourceLanguageLabel(sourceLanguage)
                val label = stringResource(Res.string.detail_source_language, language)
                DetailCredit(EviloIcons.Language, language, Modifier.semantics { contentDescription = label }, secondary = true, lines = 2, compact = compact)
            }
            DetailCredit(EviloIcons.kind(item.id.kind), mediaKindLabel(item.id.kind), secondary = true, lines = 2, compact = compact)
        }
    }
}

/** All four credits share an 18dp icon column, an 8dp gap and the same first line. */
@Composable
private fun DetailCredit(icon: ImageVector, text: String, modifier: Modifier = Modifier, secondary: Boolean = false, lines: Int = 1,
    compact: Boolean = false, value: String = text) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 20.sp)
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(if (compact) EviloSpacing.ExtraSmall else EviloSpacing.Small,
        if (compact) Alignment.CenterHorizontally else Alignment.Start)) {
        Box(Modifier.width(EviloLayout.InlineIconSize).heightIn(min = lineHeight), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(EviloLayout.InlineIconSize), tint = colors.primary)
        }
        EviloEllipsisText(text, style = style, color = if (secondary) colors.onSurfaceVariant else colors.onSurface,
            maxLines = lines, identity = text, copyText = value, textAlign = if (compact) TextAlign.Center else TextAlign.Start)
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
    onWallpaper: (() -> Unit)? = null,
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
        EviloAppBarAction(onWallpaper != null) {
            IconButton(onClick = { onWallpaper?.invoke() }, enabled = enabled && !pending && onWallpaper != null,
                modifier = Modifier.size(EviloLayout.MinimumTouchTarget)) {
                Icon(EviloIcons.Image, stringResource(if (prepared) Res.string.catalog_cover_wallpaper
                    else Res.string.catalog_cover_prepare_wallpaper), tint = Color.White)
            }
        }
    }
}

/** No export fetch occurs on entry. Every fetch and platform export requires a tap. */
@Composable
internal fun MediaCoverPreview(target: MediaCoverPreviewTarget, images: SessionImages, transitions: SharedTransitionScope,
    visible: Boolean, enabled: Boolean,
    onDismiss: () -> Unit, onPluginDetails: (() -> Unit)?) {
    val shared = mediaCoverPreviewModifier(transitions, MediaCoverPreviewKey(target.cover, target.headerMode),
        visible, RectangleShape, zIndexInOverlay = 3f)
    val overlay = with(transitions) { Modifier.renderInSharedTransitionScopeOverlay(zIndexInOverlay = 4f) }
    CoverPreviewContent(target.item, images, visible, enabled, onDismiss, onPluginDetails, shared, overlay, target.decodedImage)
}

/** Catalog previews have no detail header endpoint. Only detail previews register shared bounds. */
@Composable
internal fun CoverPreviewContent(item: MediaItem, images: SessionImages, visible: Boolean, enabled: Boolean,
    onDismiss: () -> Unit, onPluginDetails: (() -> Unit)?, shared: Modifier = Modifier, overlay: Modifier = Modifier,
    fallback: coil3.Image? = null) {
    var attempt by remember(item.id, item.coverUrl, images) { mutableStateOf(0) }
    val request = remember(item.coverUrl, images, attempt) { images.request(item.coverUrl, emptyMap(), attempt) }
    val connected by images.connected.collectAsState()
    LaunchedEffect(connected) { if (!connected) onDismiss() }
    val export = rememberCoverExport(images, request, visible && enabled)
    val progress by animateFloatAsState(if (visible) 1f else 0f, EviloMotion.spatialSpec(),
        label = "preview chrome and zoom")
    val chrome = overlay.graphicsLayer { alpha = progress }
    Box(Modifier.fillMaxSize().eviloTransitionInput(enabled)) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = progress }.background(Color.Black))
        ReaderImageGestures(item.id to item.coverUrl, enabled && connected, Modifier.fillMaxSize()) { zoom ->
            Box(Modifier.fillMaxSize().then(shared).graphicsLayer { clip = true }) {
                EviloAsyncImage(request, images.loader, crow.evilo.ui.displayText(item.title), Modifier.fillMaxSize().graphicsLayer {
                    val current = zoom.value
                    val scale = 1f + (current.scale - 1f) * progress
                    scaleX = scale; scaleY = scale
                    translationX = current.offset.x * progress
                    translationY = current.offset.y * progress
                }, contentScale = ContentScale.Fit, presentation = ImagePresentation.COVER,
                    onRetry = { if (enabled) attempt++ }, onPluginDetails = onPluginDetails,
                    fallbackImage = fallback, containerColor = Color.Transparent)
            }
        }
        MediaCoverPreviewTopBar(
            enabled = enabled && connected,
            pending = export.pending,
            prepared = export.prepared,
            canSave = export.capabilities.save,
            canShare = export.capabilities.share,
            onDismiss = onDismiss,
            onSave = { export.perform(ImageExportAction.SAVE) },
            onShare = { export.perform(ImageExportAction.SHARE) },
            onWallpaper = if (export.capabilities.wallpaper) ({ export.perform(ImageExportAction.WALLPAPER) }) else null,
            modifier = Modifier.align(Alignment.TopCenter).zIndex(1f).then(chrome),
        )
        val status = export.statusMessage()
        if (status != null) Text(status, Modifier.align(Alignment.BottomCenter).zIndex(1f).then(chrome)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .padding(EviloSpacing.Large).background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.small)
            .padding(EviloSpacing.Small), color = Color.White, style = MaterialTheme.typography.bodySmall)
    }
}
