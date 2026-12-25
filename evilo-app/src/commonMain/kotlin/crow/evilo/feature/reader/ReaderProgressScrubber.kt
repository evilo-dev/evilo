package crow.evilo.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import crow.evilo.app.SessionImages
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloSpacing
import kotlinx.coroutines.flow.collect
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private val PreviewImageWidth = 80.dp
private val PreviewImageHeight = 120.dp

/** A single drag target, not a thumbnail list or a chapter prefetch queue. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderProgressScrubber(
    state: MediaBrowserState,
    position: State<Int>,
    count: Int,
    images: SessionImages,
    reverse: Boolean,
    enabled: Boolean,
    onPage: (Int) -> Unit,
    attemptFor: (Int) -> Int = { 0 },
) {
    if (count <= 1) return
    var target by remember(state.content, state.chapterIndex, count, reverse, enabled) { mutableStateOf<Int?>(null) }
    val interaction = remember(state.content, state.chapterIndex, count, reverse, enabled) { MutableInteractionSource() }
    val dragging by interaction.collectIsDraggedAsState()
    val textDirection = LocalLayoutDirection.current
    val haptics = LocalHapticFeedback.current
    val gapPx = with(LocalDensity.current) { EviloSpacing.Small.roundToPx() }
    val popupPosition = remember(gapPx) { ReaderPreviewPosition(gapPx) }
    val selected = (target ?: position.value).coerceIn(0, count - 1)
    val selectedLabel = readerUnitLabel(state, selected, count)
    val seekLabel = stringResource(Res.string.reader_experience_seek)

    // Cancelled drags must neither leave a stale target nor navigate to it.
    LaunchedEffect(interaction) {
        interaction.interactions.collect { event ->
            if (event is DragInteraction.Cancel) target = null
        }
    }
    CompositionLocalProvider(LocalLayoutDirection provides if (reverse) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        Slider(
            value = selected.toFloat(),
            onValueChange = { raw ->
                val next = raw.roundToInt().coerceIn(0, count - 1)
                if (target != next) {
                    target = next
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            },
            onValueChangeFinished = {
                val destination = target
                target = null
                if (enabled && destination != null) onPage(destination)
            },
            valueRange = 0f..(count - 1).toFloat(),
            enabled = enabled,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget).semantics {
                contentDescription = seekLabel
                stateDescription = selectedLabel
            },
            thumb = {
                Box {
                    SliderDefaults.Thumb(interactionSource = interaction, enabled = enabled)
                    if (enabled && dragging && target != null) {
                        // A non-focusable popup follows the thumb without changing the reader's layout.
                        Popup(popupPositionProvider = popupPosition, properties = PopupProperties(focusable = false)) {
                            CompositionLocalProvider(LocalLayoutDirection provides textDirection) {
                                // Removing the previous Coil composition cancels its obsolete request.
                                key(state.content, state.chapterIndex, images, selected) {
                                    ReaderScrubPreview(state, selected, count, images, attemptFor)
                                }
                            }
                        }
                    }
                }
            },
        )
    }
}

private class ReaderPreviewPosition(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset(
        x = (anchorBounds.left + anchorBounds.width / 2 - popupContentSize.width / 2)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
        y = (anchorBounds.top - popupContentSize.height - gap)
            .coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
    )
}

@Composable
private fun ReaderScrubPreview(state: MediaBrowserState, unit: Int, count: Int, images: SessionImages, attemptFor: (Int) -> Int) {
    val address = readerUnitPosition(state, unit) ?: return
    val label = readerUnitLabel(state, unit, count)
    val description = stringResource(Res.string.reader_experience_preview, label)
    Box(
        Modifier.width(PreviewImageWidth).height(PreviewImageHeight).clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
            .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (address.kind == ReaderUnitKind.IMAGE) {
            val page = state.content?.images?.getOrNull(address.index)
            val attempt = attemptFor(address.index)
            val request = remember(images, page, attempt) {
                readerThumbnailRequest(images, page?.imageUrl, page?.headers.orEmpty(), attempt)
            }
            var imageState by remember(request) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }
            if (request != null) AsyncImage(
                model = request,
                imageLoader = images.loader,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onState = { imageState = it },
            )
            if (imageState !is AsyncImagePainter.State.Success) ReaderPreviewPlaceholder(
                stringResource(when {
                    request == null -> Res.string.reader_experience_preview_missing
                    imageState is AsyncImagePainter.State.Error -> Res.string.reader_experience_preview_unavailable
                    else -> Res.string.reader_experience_preview_loading
                }),
            )
        } else {
            ReaderPreviewPlaceholder(stringResource(
                if (address.kind == ReaderUnitKind.TEXT) Res.string.reader_experience_preview_text
                else Res.string.reader_experience_preview_stream,
            ))
        }
        ReaderThumbnailLabel(
            if (address.kind == ReaderUnitKind.IMAGE) "${address.index + 1}/${state.content?.images.orEmpty().size}"
            else "${unit + 1}/$count",
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun ReaderPreviewPlaceholder(label: String) {
    Column(
        Modifier.padding(EviloSpacing.ExtraSmall),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall),
    ) {
        Icon(EviloIcons.Image, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Use the same source-order numbering in the controls and the drag preview. */
@Composable
internal fun readerUnitLabel(state: MediaBrowserState, unit: Int, count: Int): String {
    val address = readerUnitPosition(state, unit)
    return if (address?.kind == ReaderUnitKind.IMAGE)
        stringResource(Res.string.reader_page_position, address.index + 1, state.content?.images.orEmpty().size)
    else stringResource(Res.string.reader_section_position, unit + 1, count)
}
