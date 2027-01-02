package crow.evilo.feature.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloIcons
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloSpacing
import kotlinx.coroutines.delay
import crow.evilo.ui.eviloStringResource as stringResource

internal const val READER_GUIDE_DURATION_MILLIS = 3_000L

internal data class ReaderGuideNavigation(val layout: ReaderLayout, val direction: ReaderDirection)

/** Browser-owned dismissal survives chapter replacement, even if completion cannot be saved. */
@Stable
internal class ReaderGuideSession {
    var visible by mutableStateOf(false)
        private set
    var generation by mutableIntStateOf(0)
        private set
    var firstUseShown by mutableStateOf(false)
        private set
    private var navigation: ReaderGuideNavigation? = null

    fun configure(next: ReaderGuideNavigation, eligible: Boolean, needsFirstUse: Boolean) {
        if (!eligible) {
            visible = false
            return
        }
        val changed = navigation != null && navigation != next
        navigation = next
        val firstUse = needsFirstUse && !firstUseShown
        if (firstUse) firstUseShown = true
        if (firstUse || changed) show()
    }

    fun show() {
        // Help also counts as seeing this session's first-use guide.
        firstUseShown = true
        generation++
        visible = true
    }

    fun dismiss(request: Int): Boolean {
        if (!visible || request != generation) return false
        visible = false
        return true
    }
}

@Composable
internal fun ReaderGuideLifecycle(
    session: ReaderGuideSession,
    navigation: ReaderGuideNavigation,
    eligible: Boolean,
    needsFirstUse: Boolean,
    onDismiss: () -> Unit,
) {
    val latestDismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(session, navigation, eligible, needsFirstUse) {
        session.configure(navigation, eligible, needsFirstUse)
    }
    LaunchedEffect(session, eligible, session.visible, session.generation) {
        if (!eligible || !session.visible) return@LaunchedEffect
        val request = session.generation
        delay(READER_GUIDE_DURATION_MILLIS)
        // Visibility changes locally before attempting persistence, never in response to it.
        if (session.dismiss(request)) latestDismiss()
    }
}

internal enum class ReaderGuideSwipe { UP, DOWN, LEFT, RIGHT }

internal fun readerGuideSwipe(direction: ReaderDirection, next: Boolean): ReaderGuideSwipe = when (direction) {
    ReaderDirection.VERTICAL -> if (next) ReaderGuideSwipe.UP else ReaderGuideSwipe.DOWN
    ReaderDirection.LEFT_TO_RIGHT -> if (next) ReaderGuideSwipe.LEFT else ReaderGuideSwipe.RIGHT
    ReaderDirection.RIGHT_TO_LEFT -> if (next) ReaderGuideSwipe.RIGHT else ReaderGuideSwipe.LEFT
}

/** Tinted thirds explain swipes/scrolling, not tap zones. No animation or pointer interception. */
@Composable
internal fun ReaderGuideOverlay(
    settings: ReaderSettings,
    visible: Boolean,
    modifier: Modifier = Modifier,
    pageNavigationAvailable: Boolean = true,
) {
    if (!visible) return
    val paged = settings.layout == ReaderLayout.PAGED
    val current = stringResource(Res.string.reader_guide_current_page)
    val controls = stringResource(Res.string.reader_guide_tap_controls)
    val mode = stringResource(if (paged) Res.string.reader_guide_mode_paged else Res.string.reader_guide_mode_continuous)
    val reopen = stringResource(Res.string.reader_guide_reopen)
    val previous = stringResource(Res.string.reader_guide_previous_page) + "\n" +
        readerGuideGestureLabel(readerGuideSwipe(settings.direction, next = false), paged)
    val next = stringResource(Res.string.reader_guide_next_page) + "\n" +
        readerGuideGestureLabel(readerGuideSwipe(settings.direction, next = true), paged)
    val divisionHint = stringResource(Res.string.reader_guide_regions_hint)
    val center = if (pageNavigationAvailable) "$current\n$mode\n$divisionHint"
        else "$current\n$controls\n${stringResource(Res.string.reader_guide_zoom)}"
    val description = listOfNotNull(center, controls, previous.takeIf { pageNavigationAvailable },
        next.takeIf { pageNavigationAvailable }, reopen).joinToString(". ")
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelLarge.copy(color = scheme.onSurface,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    val measurer = rememberTextMeasurer(cacheSize = 8)
    val horizontal = settings.direction != ReaderDirection.VERTICAL
    val reverse = settings.direction == ReaderDirection.RIGHT_TO_LEFT
    val padding = EviloSpacing.Small
    val arrowPainter = rememberVectorPainter(EviloIcons.ArrowRight)
    Canvas(modifier.fillMaxSize().semantics { contentDescription = description }) {
        drawRect(scheme.primaryContainer.copy(alpha = 0.48f))
        val gap = padding.toPx()
        if (pageNavigationAvailable) {
            val previousTint = scheme.secondaryContainer.copy(alpha = 0.58f)
            val nextTint = scheme.tertiaryContainer.copy(alpha = 0.58f)
            if (horizontal) {
                drawRect(if (reverse) nextTint else previousTint, size = Size(size.width / 3f, size.height))
                drawRect(if (reverse) previousTint else nextTint, topLeft = Offset(size.width * 2f / 3f, 0f),
                    size = Size(size.width / 3f, size.height))
                for (division in 1..2) drawLine(scheme.outline, Offset(size.width * division / 3f, 0f),
                    Offset(size.width * division / 3f, size.height), strokeWidth = 2.dp.toPx())
            } else {
                drawRect(previousTint, size = Size(size.width, size.height / 3f))
                drawRect(nextTint, topLeft = Offset(0f, size.height * 2f / 3f),
                    size = Size(size.width, size.height / 3f))
                for (division in 1..2) drawLine(scheme.outline, Offset(0f, size.height * division / 3f),
                    Offset(size.width, size.height * division / 3f), strokeWidth = 2.dp.toPx())
            }
            fun arrow(swipe: ReaderGuideSwipe, x: Float, y: Float) {
                val side = minOf(48.dp.toPx(), size.width / 8f, size.height / 10f)
                val rotation = when (swipe) {
                    ReaderGuideSwipe.UP -> -90f
                    ReaderGuideSwipe.DOWN -> 90f
                    ReaderGuideSwipe.LEFT -> 180f
                    ReaderGuideSwipe.RIGHT -> 0f
                }
                translate(size.width * x - side / 2f, size.height * y - side / 2f) {
                    rotate(rotation, pivot = Offset(side / 2f, side / 2f)) {
                        with(arrowPainter) { draw(Size(side, side), colorFilter =
                            androidx.compose.ui.graphics.ColorFilter.tint(scheme.onSurface)) }
                    }
                }
            }
            if (horizontal) {
                arrow(readerGuideSwipe(settings.direction, next = false), if (reverse) 0.84f else 0.16f, 0.32f)
                arrow(readerGuideSwipe(settings.direction, next = true), if (reverse) 0.16f else 0.84f, 0.32f)
            } else {
                arrow(readerGuideSwipe(settings.direction, next = false), 0.5f, 0.13f)
                arrow(readerGuideSwipe(settings.direction, next = true), 0.5f, 0.69f)
            }
        }
        fun label(text: String, x: Float, y: Float, widthFraction: Float, heightFraction: Float) {
            val width = (size.width * widthFraction - gap * 2).toInt().coerceAtLeast(1)
            val height = (size.height * heightFraction - gap * 2).toInt().coerceAtLeast(1)
            val layout = measurer.measure(text, style, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = width, maxHeight = height), layoutDirection = LayoutDirection.Ltr)
            guideLabel(layout, Offset(size.width * x, size.height * y), gap,
                scheme.surface.copy(alpha = 0.94f), EviloSpacing.Small.toPx())
        }
        label(center, 0.5f, 0.5f, if (horizontal && pageNavigationAvailable) 0.38f else 0.8f, 0.4f)
        if (pageNavigationAvailable) {
            if (horizontal) {
                label(previous, if (reverse) 0.84f else 0.16f, 0.5f, 0.28f, 0.4f)
                label(next, if (reverse) 0.16f else 0.84f, 0.5f, 0.28f, 0.4f)
            } else {
                label(previous, 0.5f, 0.2f, 0.8f, 0.22f)
                label(next, 0.5f, 0.8f, 0.8f, 0.22f)
            }
        }
        label(controls, 0.5f, 0.04f, 0.9f, 0.1f)
        label(reopen, 0.5f, 0.95f, 0.9f, 0.1f)
    }
}

private fun DrawScope.guideLabel(layout: TextLayoutResult, center: Offset, padding: Float,
    background: androidx.compose.ui.graphics.Color, radius: Float) {
    val topLeft = Offset(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f)
    drawRoundRect(background, topLeft - Offset(padding, padding),
        Size(layout.size.width + padding * 2, layout.size.height + padding * 2),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius))
    drawText(layout, topLeft = topLeft)
}

@Composable
private fun readerGuideGestureLabel(swipe: ReaderGuideSwipe, paged: Boolean): String = stringResource(
    if (paged) when (swipe) {
        ReaderGuideSwipe.UP -> Res.string.reader_guide_swipe_up
        ReaderGuideSwipe.DOWN -> Res.string.reader_guide_swipe_down
        ReaderGuideSwipe.LEFT -> Res.string.reader_guide_swipe_left
        ReaderGuideSwipe.RIGHT -> Res.string.reader_guide_swipe_right
    } else when (swipe) {
        ReaderGuideSwipe.UP -> Res.string.reader_guide_drag_up
        ReaderGuideSwipe.DOWN -> Res.string.reader_guide_drag_down
        ReaderGuideSwipe.LEFT -> Res.string.reader_guide_drag_left
        ReaderGuideSwipe.RIGHT -> Res.string.reader_guide_drag_right
    })
