package crow.evilo.ui

import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.PredictiveBackHandler
import androidx.compose.ui.platform.LocalInspectionMode
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Progress previews the body only; completion is the sole navigation signal. */
internal data class EviloBackEvent(val progress: Float, val touchY: Float = 0f, val fromRight: Boolean = false)

internal class EviloPredictiveBackAction(
    private val handle: suspend (Flow<EviloBackEvent>, () -> Boolean) -> Unit,
) {
    suspend operator fun invoke(progress: Flow<EviloBackEvent>, isOwner: () -> Boolean = { true }) =
        handle(progress, isOwner)
}

/** The home transition owns browser-to-home Back; media owns only its nested pages. */
internal class EviloBrowserBackOwner(
    val back: () -> Unit,
    val predictiveBack: EviloPredictiveBackAction,
    val close: () -> Unit,
    val canHandle: (String) -> Boolean,
)
internal val LocalEviloBrowserBackOwner = compositionLocalOf<EviloBrowserBackOwner?> { null }

/** Uses the body transition for optional gesture previews and serializes completed Back actions. */
internal class EviloBackTransitionState<T>(initialState: T, private val contentKey: (T) -> Any?) {
    private val payloads = EviloTransitionPayloadCache(initialState, contentKey)
    var transition = SeekableTransitionState(payloads.target(initialState))
    fun target(value: T): EviloTransitionPayload<T> = payloads.target(value)

    /**
     * A SeekableTransitionState can be bound to only one Transition at a time.
     * When the page transition is recreated in a new composition slot for the same
     * owner, retire the previous binding and start the replacement from the
     * owner's cached payload instead of reusing a bound instance.
     */
    fun claimTransition(initial: EviloTransitionPayload<T>): SeekableTransitionState<EviloTransitionPayload<T>> {
        val next = SeekableTransitionState(initial)
        transition = next
        return next
    }

    private var mounted by mutableStateOf(false)
    private val handling = MutableStateFlow(false)
    private var handlingKey: Any? = null
    private val waitingKeys = mutableSetOf<Any?>()
    var ordinaryTransitionRunning by mutableStateOf(false)
        private set
    var previewing by mutableStateOf(false)
        private set
    private var previewBase: EviloTransitionPayload<T>? = null
    private var previewTarget: EviloTransitionPayload<T>? = null

    suspend fun discardUnrelatedPreview(target: EviloTransitionPayload<T>) {
        val base = previewBase ?: return
        val preview = previewTarget ?: return
        if (target !== preview && transition.targetState === preview) transition.snapTo(base)
        if (!payloads.isPublished(base)) previewing = false
    }

    fun mounted(running: Boolean) {
        mounted = true
        ordinaryTransitionRunning = running
    }

    fun unmounted(expected: SeekableTransitionState<EviloTransitionPayload<T>>? = null) {
        if (expected != null && transition !== expected) return
        mounted = false
        ordinaryTransitionRunning = false
    }

    private suspend fun awaitIdle(key: Any?, isCurrent: () -> Boolean) {
        // Never snap away an unfinished enter or return. Inspect keys without
        // refreshing its payload from the gesture's potentially stale snapshot.
        snapshotFlow {
            !isCurrent() || !mounted || (!ordinaryTransitionRunning &&
                transition.currentState.key == key && transition.targetState.key == key)
        }.first { it }
    }

    suspend fun handle(progress: Flow<EviloBackEvent>, current: T, isCurrent: () -> Boolean,
        onBack: () -> Unit, awaitNavigation: suspend () -> Unit = {}, previewDestination: (() -> T?)? = null) {
        if (!isCurrent()) { progress.collect { }; return }
        val key = contentKey(current)
        var consumed = false
        if (handling.value) {
            if (handlingKey == key || !waitingKeys.add(key)) { progress.collect { }; return }
            try {
                progress.collect { }
                consumed = true
                // One completed waiter per route, even when several collectors
                // wake after the previous return publishes its destination.
                while (handling.value && isCurrent()) handling.first { !it }
                currentCoroutineContext().ensureActive()
                if (!isCurrent()) return
            } finally {
                waitingKeys.remove(key)
            }
        }
        handling.value = true
        handlingKey = key
        try {
            if (!consumed) progress.collect { event ->
                if (previewTarget == null && mounted && !ordinaryTransitionRunning && isCurrent() &&
                    transition.currentState.key == key && transition.targetState.key == key && event.progress > 0f) {
                    val destination = previewDestination?.invoke()
                    if (destination != null && contentKey(destination) != key) {
                        previewBase = transition.currentState
                        previewTarget = payloads.preview(destination)
                        previewing = true
                    }
                }
                val target = previewTarget
                if (target != null && isCurrent() && event.progress.isFinite()) {
                    transition.seekTo(event.progress.coerceIn(0f, 1f) * 0.9f, target)
                }
            }
            currentCoroutineContext().ensureActive()
            if (previewTarget == null) awaitIdle(key, isCurrent)
            currentCoroutineContext().ensureActive()
            if (isCurrent()) {
                onBack()
                awaitNavigation()
            }
        } finally {
            try {
                val base = previewBase
                val preview = previewTarget
                if (mounted && base != null && preview != null) withContext(NonCancellable) {
                    if (mounted && payloads.isPublished(base) && transition.targetState === preview) transition.snapTo(base)
                }
            } finally {
                payloads.clearPreview()
                previewBase = null
                previewTarget = null
                previewing = false
                handlingKey = null
                handling.value = false
            }
        }
    }
}

@Composable
internal fun <T> rememberEviloBackTransition(initialState: T, contentKey: (T) -> Any?): EviloBackTransitionState<T> =
    remember { EviloBackTransitionState(initialState, contentKey) }

/** App-bar and Escape use the same completed-return action as system Back. */
@Composable
internal fun <T> rememberEviloBackAction(state: EviloBackTransitionState<T>, current: T,
    navigationKey: Any?, enabled: Boolean = true, canHandle: () -> Boolean = { true },
    onBack: () -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val ownership = remember(state, enabled, navigationKey) { Any() }
    val latestOwnership by rememberUpdatedState(ownership)
    val latestCurrent by rememberUpdatedState(current)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestKey by rememberUpdatedState(navigationKey)
    val latestOnBack by rememberUpdatedState(onBack)
    val latestCanHandle by rememberUpdatedState(canHandle)
    return remember(state, scope) {
        {
            val startedKey = latestKey
            val startedOwnership = latestOwnership
            val startedCurrent = latestCurrent
            scope.launch {
                state.handle(emptyFlow(), startedCurrent,
                    isCurrent = { latestEnabled && latestOwnership === startedOwnership && latestCanHandle() },
                    onBack = { latestOnBack() }, awaitNavigation = {
                        withTimeoutOrNull(1_000) {
                            snapshotFlow { latestKey }.first { it != startedKey }
                            withFrameNanos { }
                        }
                    })
            }
            Unit
        }
    }
}

/** Android dismisses the IME before invoking application Back. Enablement follows route and overlay ownership. */
@Composable
internal fun <T> rememberEviloPredictiveBackAction(enabled: Boolean, state: EviloBackTransitionState<T>, current: T,
    navigationKey: Any?, onBack: () -> Unit, previewDestination: (() -> T?)? = null,
    canHandle: () -> Boolean = { true }): EviloPredictiveBackAction {
    val ownership = remember(state, enabled, navigationKey) { Any() }
    val latestOwnership by rememberUpdatedState(ownership)
    val latestCurrent by rememberUpdatedState(current)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestKey by rememberUpdatedState(navigationKey)
    val latestOnBack by rememberUpdatedState(onBack)
    val latestCanHandle by rememberUpdatedState(canHandle)
    val latestPreviewDestination by rememberUpdatedState(previewDestination)
    return remember(state) {
        EviloPredictiveBackAction { progress, isOwner ->
            val startedKey = latestKey
            val startedOwnership = latestOwnership
            state.handle(progress, latestCurrent,
                isCurrent = { latestEnabled && latestOwnership === startedOwnership && latestCanHandle() && isOwner() },
                onBack = { latestOnBack() }, awaitNavigation = {
                    // Serialize duplicate returns until composition sees navigation.
                    // Rejected Back leaves its untouched page usable after this bound.
                    withTimeoutOrNull(1_000) {
                        snapshotFlow { latestKey }.first { it != startedKey }
                        withFrameNanos { }
                    }
                }, previewDestination = { latestPreviewDestination?.invoke() })
        }
    }
}

@Suppress("DEPRECATION")
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun <T> EviloPredictiveBackHandler(enabled: Boolean, state: EviloBackTransitionState<T>, current: T,
    navigationKey: Any?, onBack: () -> Unit, previewDestination: (() -> T?)? = null,
    canHandle: () -> Boolean = { true }) {
    val handler = rememberEviloPredictiveBackAction(enabled, state, current, navigationKey, onBack, previewDestination, canHandle)
    if (!LocalInspectionMode.current) PredictiveBackHandler(enabled = enabled, onBack = remember(handler) {
        { progress -> handler(progress.map { EviloBackEvent(it.progress, it.touchY, it.swipeEdge == 1) }) }
    })
}
