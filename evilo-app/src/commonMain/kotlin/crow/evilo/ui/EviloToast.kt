package crow.evilo.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.home_dismiss
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource

internal class EviloToastMessage(
    val id: Long,
    val message: String,
    val title: String?,
    val error: Boolean,
    val actionLabel: String?,
    val onAction: (() -> Unit)?,
    val onDismiss: (() -> Unit)?,
)

@Stable
internal class EviloToastState {
    var current: EviloToastMessage? by mutableStateOf(null)
        private set
    private var serial = 0L

    fun show(
        message: String,
        title: String? = null,
        error: Boolean = false,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        onDismiss: (() -> Unit)? = null,
    ): Long {
        current?.let { dismiss(it.id) }
        val id = ++serial
        current = EviloToastMessage(id, message, title, error, actionLabel, onAction, onDismiss)
        return id
    }

    fun dismiss(id: Long, notify: Boolean = true) {
        val message = current?.takeIf { it.id == id } ?: return
        current = null
        if (notify) message.onDismiss?.invoke()
    }

    fun performAction(id: Long) {
        val message = current?.takeIf { it.id == id } ?: return
        dismiss(id, notify = false)
        try {
            message.onAction?.invoke()
        } finally {
            message.onDismiss?.invoke()
        }
    }
}

internal val LocalEviloToastState = staticCompositionLocalOf<EviloToastState> {
    error("EviloToastState must be provided by PluginHome.")
}

internal fun shouldDismissToastSwipe(offsetPx: Float, widthPx: Float, minThresholdPx: Float): Boolean =
    abs(offsetPx) >= maxOf(minThresholdPx, widthPx * 0.32f)

@Composable
internal fun EviloToastHost(state: EviloToastState, expanded: Boolean, bottomClearance: Dp = 0.dp) {
    val message = state.current
    val transition = updateTransition(message, label = "toast")
    val margin = with(LocalDensity.current) { EviloSpacing.Small.roundToPx() }
    val clearance = with(LocalDensity.current) { bottomClearance.roundToPx() }
    var paused by remember(message?.id) { mutableStateOf(false) }
    var remainingMillis by remember(message?.id) { mutableLongStateOf(EviloMotion.ToastDurationMillis) }
    LaunchedEffect(message?.id, paused) {
        val id = message?.id ?: return@LaunchedEffect
        if (paused) return@LaunchedEffect
        while (remainingMillis > 0L) {
            val step = minOf(100L, remainingMillis)
            delay(step)
            remainingMillis -= step
        }
        state.dismiss(id)
    }
    if (transition.currentState != null || transition.targetState != null) {
        // Recreate the popup when a dialog raises a new notification.
        key(message?.id ?: transition.currentState?.id) {
            Popup(
                alignment = if (expanded) Alignment.BottomEnd else Alignment.BottomCenter,
                offset = IntOffset(0, -margin - clearance),
                properties = PopupProperties(focusable = false, dismissOnBackPress = false, dismissOnClickOutside = false),
            ) {
                transition.AnimatedContent(
                    modifier = Modifier.widthIn(max = EviloLayout.ToastMaxWidth),
                    contentAlignment = Alignment.BottomCenter,
                    contentKey = { it?.id },
                    transitionSpec = {
                        val enter = if (targetState == null) EnterTransition.None else
                            fadeIn(EviloMotion.componentSpec()) + slideInVertically(EviloMotion.componentSpec()) { margin }
                        val exit = if (initialState == null) ExitTransition.None else
                            fadeOut(EviloMotion.exitSpec()) + slideOutVertically(EviloMotion.exitSpec()) { margin }
                        (enter togetherWith exit).using(null)
                    },
                ) { displayed ->
                    if (displayed != null) ToastContent(displayed, state, onPausedChange = { isPaused ->
                        // Retained outgoing contents cannot release the current notification's pause.
                        if (state.current?.id == displayed.id) paused = isPaused
                    })
                }
            }
        }
    }
}

@Composable
private fun ToastContent(
    message: EviloToastMessage,
    state: EviloToastState,
    onPausedChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val active = state.current?.id == message.id
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val minDismissPx = with(density) { 80.dp.toPx() }
    val hoverInteractions = remember(message.id) { MutableInteractionSource() }
    val hovered by hoverInteractions.collectIsHoveredAsState()
    var pressed by remember(message.id) { mutableStateOf(false) }
    var dragging by remember(message.id) { mutableStateOf(false) }
    var widthPx by remember(message.id) { mutableFloatStateOf(0f) }
    val dragOffset = remember(message.id) { Animatable(0f) }
    val paused = active && (hovered || pressed || dragging)
    LaunchedEffect(message.id, paused) { onPausedChange(paused) }
    DisposableEffect(message.id) { onDispose { onPausedChange(false) } }

    val accessibility = if (active) {
        Modifier.semantics { liveRegion = if (message.error) LiveRegionMode.Assertive else LiveRegionMode.Polite }
    } else {
        Modifier.clearAndSetSemantics {}
    }
    val gestureModifier = if (active) {
        Modifier
            .hoverable(hoverInteractions, enabled = true)
            .pointerInput(message.id) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        pressed = event.changes.any { it.pressed }
                    }
                }
            }
            .pointerInput(message.id, minDismissPx) {
                var accumulatedOffset = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragging = true
                        accumulatedOffset = dragOffset.value
                    },
                    onDragCancel = {
                        dragging = false
                        accumulatedOffset = 0f
                        scope.launch {
                            val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
                            if (scale == 0f) dragOffset.snapTo(0f)
                            else dragOffset.animateTo(0f, EviloMotion.componentSpec())
                        }
                    },
                    onDragEnd = {
                        dragging = false
                        val current = accumulatedOffset
                        val dismiss = shouldDismissToastSwipe(current, widthPx, minDismissPx)
                        scope.launch {
                            val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
                            if (dismiss) {
                                val target = (if (current == 0f) 1f else sign(current)) * maxOf(widthPx, minDismissPx * 2f)
                                if (scale == 0f) dragOffset.snapTo(target)
                                else dragOffset.animateTo(target, EviloMotion.exitSpec())
                                state.dismiss(message.id)
                            } else {
                                if (scale == 0f) dragOffset.snapTo(0f)
                                else dragOffset.animateTo(0f, EviloMotion.componentSpec())
                            }
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        accumulatedOffset += dragAmount
                        val next = accumulatedOffset
                        scope.launch { dragOffset.snapTo(next) }
                    },
                )
            }
    } else Modifier

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(EviloSpacing.Small)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .then(gestureModifier)
            .graphicsLayer {
                val offset = dragOffset.value
                translationX = offset
                if (widthPx > 0f && offset != 0f) {
                    alpha = (1f - (abs(offset) / widthPx) * 0.85f).coerceIn(0.15f, 1f)
                }
            }
            .then(accessibility),
        shape = MaterialTheme.shapes.medium,
        color = if (message.error) colors.errorContainer else colors.inverseSurface,
        contentColor = if (message.error) colors.onErrorContainer else colors.inverseOnSurface,
        shadowElevation = EviloElevation.Floating,
        border = BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant),
    ) {
        Row(Modifier.padding(start = EviloSpacing.Large, end = EviloSpacing.ExtraSmall), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(vertical = EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                message.title?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                Text(message.message, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                message.actionLabel?.let { label ->
                    TextButton(
                        onClick = { state.performAction(message.id) },
                        enabled = active,
                        modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        colors = ButtonDefaults.textButtonColors(contentColor = if (message.error) colors.onErrorContainer else colors.inversePrimary),
                    ) { Text(label) }
                }
            }
            IconButton(
                onClick = { state.dismiss(message.id) },
                enabled = active,
                modifier = Modifier.padding(top = EviloSpacing.ExtraSmall).size(EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.Close, stringResource(Res.string.home_dismiss))
            }
        }
    }
}
