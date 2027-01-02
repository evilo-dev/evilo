package crow.evilo.feature.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.reader_image_actions
import crow.evilo.app.resources.reader_toggle_controls
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.eviloStringResource as stringResource
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class ReaderZoomState(val scale: Float = 1f, val offset: Offset = Offset.Zero) {
    fun transformed(zoom: Float, pan: Offset, focal: Offset, size: IntSize): ReaderZoomState {
        if (!zoom.isFinite() || zoom <= 0f || !pan.x.isFinite() || !pan.y.isFinite() ||
            !focal.x.isFinite() || !focal.y.isFinite()) return this
        val next = (scale * zoom).coerceIn(1f, 4f)
        // Clamping pan to -0f changes Offset's packed value even at the origin.
        if (next == 1f) return ReaderZoomState()
        val center = Offset(size.width / 2f, size.height / 2f)
        val relative = focal - center
        val candidate = offset * (next / scale) + relative * (1f - next / scale) + pan
        val maxX = size.width * (next - 1f) / 2f
        val maxY = size.height * (next - 1f) / 2f
        return ReaderZoomState(next, Offset(candidate.x.coerceIn(-maxX, maxX), candidate.y.coerceIn(-maxY, maxY)))
    }
}

internal fun lerpReaderZoomState(
    start: ReaderZoomState,
    end: ReaderZoomState,
    fraction: Float,
): ReaderZoomState {
    val t = fraction.coerceIn(0f, 1f)
    if (t == 0f) return start
    if (t == 1f) return end
    val scale = start.scale + (end.scale - start.scale) * t
    if (scale <= 1f) return ReaderZoomState()
    return ReaderZoomState(
        scale = scale,
        offset = Offset(
            x = start.offset.x + (end.offset.x - start.offset.x) * t,
            y = start.offset.y + (end.offset.y - start.offset.y) * t,
        ),
    )
}

/** Exposes the same chrome toggle used by content taps to accessibility services. */
internal fun Modifier.toggleReaderChromeSemantics(
    enabled: Boolean,
    label: String,
    onToggle: () -> Boolean,
): Modifier = semantics {
    if (!enabled) disabled()
    onClick(label = label) { if (enabled) onToggle() else false }
}

/** Pinch/pan are consumed before the parent pager, while unzoomed drags remain scroll gestures. */
@Composable
internal fun ReaderImageGestureSurface(identity: Any, enabled: Boolean, modifier: Modifier = Modifier,
    onTap: () -> Unit, onLongPress: () -> Unit, onZoomed: (Boolean) -> Unit = {},
    content: @Composable BoxScope.() -> Unit) {
    val latestEnabled by rememberUpdatedState(enabled)
    val latestTap by rememberUpdatedState(onTap)
    val latestLongPress by rememberUpdatedState(onLongPress)
    val toggleLabel = stringResource(Res.string.reader_toggle_controls)
    val actionsLabel = stringResource(Res.string.reader_image_actions)
    val gestureModifier = modifier.semantics {
        if (!enabled) disabled()
        onClick(label = toggleLabel) {
            if (latestEnabled) { latestTap(); true } else false
        }
        customActions = listOf(CustomAccessibilityAction(actionsLabel) {
            if (latestEnabled) { latestLongPress(); true } else false
        })
    }
    ReaderImageGestures(identity, enabled, gestureModifier, onTap, onLongPress, onZoomed, resetWhenDisabled = true) { zoom ->
        Box(Modifier.graphicsLayer {
            val current = zoom.value
            scaleX = current.scale; scaleY = current.scale
            translationX = current.offset.x; translationY = current.offset.y
        }, content = content)
    }
}

/** Lets a preview use the current zoom as the starting point of its return animation. */
@Composable
internal fun ReaderImageGestures(identity: Any, enabled: Boolean, modifier: Modifier = Modifier,
    onTap: () -> Unit = {}, onLongPress: () -> Unit = {}, onZoomed: (Boolean) -> Unit = {},
    resetWhenDisabled: Boolean = false, content: @Composable BoxScope.(State<ReaderZoomState>) -> Unit) {
    val zoomState = remember(identity) { mutableStateOf(ReaderZoomState()) }
    var state by zoomState
    var size by remember { mutableStateOf(IntSize.Zero) }
    val scope = rememberCoroutineScope()
    var zoomAnimation by remember(identity) { mutableStateOf<Job?>(null) }
    val latestTap by rememberUpdatedState(onTap)
    val latestLongPress by rememberUpdatedState(onLongPress)
    val latestZoomed by rememberUpdatedState(onZoomed)
    fun cancelZoomAnimation() {
        zoomAnimation?.cancel()
        zoomAnimation = null
    }
    LaunchedEffect(identity, enabled) {
        if (!enabled && resetWhenDisabled) {
            cancelZoomAnimation()
            state = ReaderZoomState()
        }
        latestZoomed(state.scale > 1f)
    }
    DisposableEffect(identity) {
        onDispose {
            cancelZoomAnimation()
            latestZoomed(false)
        }
    }
    Box(modifier.clipToBounds().onSizeChanged { size = it }
        .pointerInput(identity, enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var transforming = false
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val multiple = event.changes.count { it.pressed } > 1
                    val pan = event.calculatePan()
                    val zoom = event.calculateZoom()
                    if (multiple || state.scale > 1f && (pan != Offset.Zero || transforming)) {
                        cancelZoomAnimation()
                        transforming = true
                        if (event.changes.any { it.pressed && it.previousPressed }) {
                            state = state.transformed(zoom, pan, event.calculateCentroid(useCurrent = false), size)
                            latestZoomed(state.scale > 1f)
                        }
                        event.changes.forEach { if (it.pressed || it.previousPressed) it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }
        .pointerInput(identity, enabled) {
            if (enabled) detectTapGestures(onTap = { latestTap() }, onLongPress = { latestLongPress() },
                onDoubleTap = { focal ->
                    cancelZoomAnimation()
                    val start = state
                    val zoom = if (start.scale > 1f) 1f / start.scale else 2.5f
                    val target = start.transformed(zoom, Offset.Zero, focal, size)
                    latestZoomed(target.scale > 1f)
                    zoomAnimation = scope.launch {
                        val progress = Animatable(0f)
                        progress.animateTo(1f, EviloMotion.componentSpec()) {
                            state = lerpReaderZoomState(start, target, value)
                        }
                        state = target
                        latestZoomed(target.scale > 1f)
                    }
                })
        }) {
        content(zoomState)
    }
}
