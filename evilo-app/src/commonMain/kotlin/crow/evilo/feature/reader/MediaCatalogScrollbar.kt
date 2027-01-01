package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import crow.evilo.ui.EviloElevation
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlin.math.roundToInt

/** The first intersecting work, not the loaded source page or the full-width footer. */
internal fun mediaCatalogItemPosition(grid: LazyGridState, itemCount: Int): Int {
    if (itemCount == 0) return 0
    val layout = grid.layoutInfo
    val first = layout.visibleItemsInfo.asSequence().filter {
        it.index in 0 until itemCount && it.row >= 0 &&
            it.offset.y + it.size.height > layout.viewportStartOffset &&
            it.offset.y < layout.viewportEndOffset
    }.minOfOrNull { it.index }
    return ((first ?: grid.firstVisibleItemIndex).coerceIn(0, itemCount - 1) + 1)
}

internal fun catalogScrollbarThumbOffsetX(
    canvasWidth: Float,
    thumbWidth: Float,
    edgeMargin: Float,
    rtl: Boolean,
): Float = if (rtl) edgeMargin.coerceAtMost((canvasWidth - thumbWidth).coerceAtLeast(0f))
else (canvasWidth - edgeMargin - thumbWidth).coerceAtLeast(0f)

internal fun catalogScrollbarBubblePosition(
    anchorBounds: IntRect,
    popupSize: IntSize,
    windowSize: IntSize,
    thumbCenterY: Int,
    gapPx: Int,
    rtl: Boolean,
): IntOffset {
    val maxX = (windowSize.width - popupSize.width).coerceAtLeast(0)
    val rawX = if (rtl) anchorBounds.right + gapPx else anchorBounds.left - popupSize.width - gapPx
    val minTrackY = anchorBounds.top
    val maxTrackY = (anchorBounds.bottom - popupSize.height).coerceAtLeast(minTrackY)
    val rawY = (anchorBounds.top + thumbCenterY - popupSize.height / 2).coerceIn(minTrackY, maxTrackY)
    val maxWindowY = (windowSize.height - popupSize.height).coerceAtLeast(0)
    return IntOffset(
        x = rawX.coerceIn(0, maxX),
        y = rawY.coerceIn(0, maxWindowY),
    )
}

/**
 * Interactive edge scrollbar without tick marks. Supports tapping and dragging the thumb
 * to scrub directly through the works list across all media kinds, showing a floating
 * index pill while dragging.
 */
@Composable
internal fun MediaCatalogScrollbar(
    grid: LazyGridState,
    itemCount: Int,
    columns: Int,
    contentIdentity: Any?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val fallbackFooterPx = with(density) { 48.dp.toPx() }
    val bubbleGapPx = with(density) { EviloSpacing.Small.roundToPx() }
    val estimate = remember(grid, columns, contentIdentity) { MediaCatalogScrollEstimate() }
    var dragging by remember(grid, contentIdentity) { mutableStateOf(false) }
    var dragFraction by remember(grid, contentIdentity) { mutableStateOf<Float?>(null) }
    // A move and release may share a frame. Keep the last requested fraction until consumed.
    val requests = remember(grid, contentIdentity) { Channel<Float>(Channel.CONFLATED) }
    val currentCount by androidx.compose.runtime.rememberUpdatedState(itemCount)
    var lastThumbTop by remember(grid, contentIdentity) { mutableFloatStateOf(0f) }
    var lastThumbHeight by remember(grid, contentIdentity) { mutableFloatStateOf(0f) }
    val currentPosition by remember(grid, itemCount) { derivedStateOf { mediaCatalogItemPosition(grid, itemCount) } }
    var retainedPosition by remember(grid, contentIdentity) { mutableIntStateOf(1) }
    if (dragging && currentPosition > 0) retainedPosition = currentPosition
    val bubbleVisibility = remember(grid, contentIdentity) { MutableTransitionState(false) }
    bubbleVisibility.targetState = dragging && itemCount > 0

    val active = dragging || grid.isScrollInProgress
    val thumbWidth by animateDpAsState(
        targetValue = if (dragging) 6.dp else 4.dp,
        animationSpec = EviloMotion.componentSpec(),
        label = "catalog-scrollbar-width",
    )
    val thumbColor by animateColorAsState(
        targetValue = when {
            dragging -> colors.primary
            active -> colors.onSurface.copy(alpha = 0.72f)
            else -> colors.onSurfaceVariant.copy(alpha = 0.42f)
        },
        animationSpec = EviloMotion.componentSpec(),
        label = "catalog-scrollbar-color",
    )
    val trackAlpha by animateFloatAsState(
        targetValue = if (dragging) 0.55f else 0f,
        animationSpec = EviloMotion.componentSpec(),
        label = "catalog-scrollbar-track",
    )

    LaunchedEffect(requests, columns) {
        requests.receiveAsFlow()
            .collectLatest { fraction ->
                val target = estimate.scrollTargetFor(grid, currentCount, columns, fallbackFooterPx, fraction)
                if (target != null) {
                    grid.scrollToItem(target.index, target.offset)
                }
            }
    }

    val dragModifier = Modifier.pointerInput(grid, columns, requests) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (currentCount <= 0 || (!grid.canScrollBackward && !grid.canScrollForward)) return@awaitEachGesture
            val trackHeight = size.height.toFloat()
            if (trackHeight <= 0f) return@awaitEachGesture

            val thumbHeight = lastThumbHeight.coerceIn(1f, trackHeight)
            val travel = (trackHeight - thumbHeight).coerceAtLeast(1f)
            val touchedThumb = down.position.y in (lastThumbTop - 16f)..(lastThumbTop + thumbHeight + 16f)
            val grabOffset = if (touchedThumb) down.position.y - lastThumbTop else thumbHeight / 2f

            fun fractionFor(y: Float): Float = ((y - grabOffset) / travel).coerceIn(0f, 1f)

            down.consume()
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            dragging = true
            var fraction = fractionFor(down.position.y)
            dragFraction = fraction
            requests.trySend(fraction)
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val next = fractionFor(change.position.y)
                    if (fraction != next) {
                        fraction = next
                        dragFraction = next
                        requests.trySend(next)
                    }
                    change.consume()
                    if (!change.pressed) break
                }
            } finally {
                dragging = false
                dragFraction = null
            }
        }
    }

    Box(modifier) {
        Canvas(Modifier.fillMaxSize().then(dragModifier)) {
            if (itemCount == 0 || (!grid.canScrollBackward && !grid.canScrollForward)) return@Canvas
            val metrics = estimate.update(grid, itemCount, columns, fallbackFooterPx) ?: return@Canvas
            val trackHeight = size.height
            if (trackHeight <= 0f) return@Canvas
            val minimumThumb = 32.dp.toPx().coerceAtMost(trackHeight)
            val maximumThumb = 96.dp.toPx().coerceAtMost(trackHeight)
            val thumbHeight = (trackHeight * metrics.visibleFraction).coerceIn(minimumThumb, maximumThumb)
            val effectiveFraction = (dragFraction ?: metrics.scrollFraction).coerceIn(0f, 1f)
            val thumbTop = (trackHeight - thumbHeight) * effectiveFraction
            lastThumbTop = thumbTop
            lastThumbHeight = thumbHeight

            val widthPx = thumbWidth.toPx()
            val edgeMargin = 4.dp.toPx()
            val thumbLeft = catalogScrollbarThumbOffsetX(size.width, widthPx, edgeMargin, rtl)

            if (trackAlpha > 0.01f) {
                drawRoundRect(
                    color = colors.surfaceContainerHighest.copy(alpha = trackAlpha),
                    topLeft = Offset(thumbLeft, 0f),
                    size = Size(widthPx, trackHeight),
                    cornerRadius = CornerRadius(widthPx / 2f, widthPx / 2f),
                )
            }
            drawRoundRect(
                color = colors.surface.copy(alpha = 0.85f),
                topLeft = Offset(thumbLeft - 1.dp.toPx(), thumbTop - 1.dp.toPx()),
                size = Size(widthPx + 2.dp.toPx(), thumbHeight + 2.dp.toPx()),
                cornerRadius = CornerRadius((widthPx + 2.dp.toPx()) / 2f),
            )
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(thumbLeft, thumbTop),
                size = Size(widthPx, thumbHeight),
                cornerRadius = CornerRadius(widthPx / 2f, widthPx / 2f),
            )
        }

        if (bubbleVisibility.currentState || bubbleVisibility.targetState) {
            val thumbCenterY = (lastThumbTop + lastThumbHeight * 0.5f).roundToInt()
            val positionProvider = remember(thumbCenterY, bubbleGapPx, rtl) {
                object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect,
                        windowSize: IntSize,
                        layoutDirection: LayoutDirection,
                        popupContentSize: IntSize,
                    ): IntOffset = catalogScrollbarBubblePosition(
                        anchorBounds = anchorBounds,
                        popupSize = popupContentSize,
                        windowSize = windowSize,
                        thumbCenterY = thumbCenterY,
                        gapPx = bubbleGapPx,
                        rtl = rtl,
                    )
                }
            }
            Popup(
                popupPositionProvider = positionProvider,
                properties = PopupProperties(focusable = false),
            ) {
                AnimatedVisibility(
                    visibleState = bubbleVisibility,
                    enter = fadeIn(EviloMotion.componentSpec()) + scaleIn(EviloMotion.componentSpec(), initialScale = 0.88f),
                    exit = fadeOut(EviloMotion.exitSpec()) + scaleOut(EviloMotion.exitSpec(), targetScale = 0.88f),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.inverseSurface,
                        contentColor = colors.inverseOnSurface,
                        shadowElevation = EviloElevation.Floating,
                    ) {
                        Text(
                            text = "#$retainedPosition",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small),
                        )
                    }
                }
            }
        }
    }
}

private data class MediaCatalogScrollMetrics(val scrollFraction: Float, val visibleFraction: Float)
private data class MediaCatalogScrollTarget(val index: Int, val offset: Int)

/** Unseen row heights are estimates; retain the last work measurement when only the footer is visible. */
private class MediaCatalogScrollEstimate {
    private var workHeight = 0.0
    private var footerHeight = 0.0

    fun update(grid: LazyGridState, itemCount: Int, columns: Int, fallbackFooterHeight: Float): MediaCatalogScrollMetrics? {
        val layout = grid.layoutInfo
        val visible = layout.visibleItemsInfo.filter { it.row >= 0 }
        val cols = columns.coerceAtLeast(1)
        val workRows = visible.filter { it.index in 0 until itemCount }.groupBy { it.index / cols }
        if (workRows.isNotEmpty()) workHeight = workRows.values.map { row -> row.maxOf { it.size.height }.toDouble() }.average()
        visible.firstOrNull { it.index == itemCount }?.let { footerHeight = it.size.height.toDouble() }
        if (workHeight <= 0.0 || layout.viewportSize.height <= 0) return null
        val rowCount = (itemCount.toLong() + cols - 1) / cols
        val spacing = layout.mainAxisItemSpacing.toDouble()
        // There is one gap before the footer, even for a partially filled final work row.
        val footer = footerHeight.takeIf { it > 0.0 } ?: fallbackFooterHeight.toDouble()
        val contentHeight = layout.beforeContentPadding + rowCount * (workHeight + spacing) +
            footer + layout.afterContentPadding
        val viewportHeight = layout.viewportSize.height.toDouble()
        val scrollRange = (contentHeight - viewportHeight).coerceAtLeast(1.0)
        val first = visible.minByOrNull { it.index } ?: return null
        val row = if (first.index >= itemCount) rowCount else (first.index / cols).toLong()
        val offset = layout.beforeContentPadding + row * (workHeight + spacing) -
            first.offset.y + layout.viewportStartOffset
        val fraction = when {
            !grid.canScrollBackward -> 0.0
            !grid.canScrollForward -> 1.0
            else -> (offset / scrollRange).coerceIn(0.0, 1.0)
        }
        return MediaCatalogScrollMetrics(fraction.toFloat(), (viewportHeight / contentHeight).coerceIn(0.0, 1.0).toFloat())
    }

    fun scrollTargetFor(
        grid: LazyGridState,
        itemCount: Int,
        columns: Int,
        fallbackFooterHeight: Float,
        fraction: Float,
    ): MediaCatalogScrollTarget? {
        if (itemCount <= 0) return null
        val layout = grid.layoutInfo
        val cols = columns.coerceAtLeast(1)
        if (workHeight <= 0.0 || layout.viewportSize.height <= 0) {
            val idx = ((itemCount - 1) * fraction.coerceIn(0f, 1f)).roundToInt().coerceIn(0, itemCount - 1)
            return MediaCatalogScrollTarget(idx, 0)
        }
        val rowCount = ((itemCount + cols - 1) / cols).coerceAtLeast(1)
        val spacing = layout.mainAxisItemSpacing.toDouble()
        val stride = (workHeight + spacing).coerceAtLeast(1.0)
        val footer = footerHeight.takeIf { it > 0.0 } ?: fallbackFooterHeight.toDouble()
        val contentHeight = layout.beforeContentPadding + rowCount * stride + footer + layout.afterContentPadding
        val viewportHeight = layout.viewportSize.height.toDouble()
        val scrollRange = (contentHeight - viewportHeight).coerceAtLeast(0.0)
        val targetPx = (fraction.coerceIn(0f, 1f) * scrollRange - layout.beforeContentPadding).coerceAtLeast(0.0)
        val targetRow = (targetPx / stride).toInt().coerceIn(0, rowCount - 1)
        val targetOffset = (targetPx - targetRow * stride).roundToInt().coerceIn(0, workHeight.roundToInt().coerceAtLeast(0))
        val targetIndex = (targetRow * cols).coerceIn(0, itemCount - 1)
        return MediaCatalogScrollTarget(targetIndex, targetOffset)
    }
}
