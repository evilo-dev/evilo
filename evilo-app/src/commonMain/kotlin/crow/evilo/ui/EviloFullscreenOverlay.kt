package crow.evilo.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.flow.first

internal class EviloFullscreenOverlayState {
    internal var entry by mutableStateOf<EviloFullscreenOverlayEntry?>(null)
    internal var afterDismiss: (() -> Unit)? = null
    internal var contentHasFocus: Boolean = false
    val active: Boolean get() = entry != null

    fun show(key: String, owner: Any? = null, content: @Composable (dismiss: ((() -> Unit)?) -> Unit) -> Unit) {
        if (entry != null) return
        afterDismiss = null
        entry = EviloFullscreenOverlayEntry(key, content, owner).also {
            it.restoreContentFocus = contentHasFocus
        }
    }

    fun dismiss(after: (() -> Unit)? = null) {
        val current = entry ?: return
        if (current.closing) return
        afterDismiss = after
        current.closing = true
        current.visibility.targetState = false
    }
}

internal class EviloFullscreenOverlayEntry(val key: String,
    val content: @Composable (dismiss: ((() -> Unit)?) -> Unit) -> Unit, val owner: Any? = null) {
    val visibility = MutableTransitionState(false)
    var closing by mutableStateOf(false)
    var restoreContentFocus: Boolean = false
}

internal val LocalEviloFullscreenOverlay = staticCompositionLocalOf { EviloFullscreenOverlayState() }

/** App-window overlay: same theme, same graphics root, no secondary dialog window. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun EviloFullscreenOverlayHost(content: @Composable () -> Unit) {
    val state = remember { EviloFullscreenOverlayState() }
    val entry = state.entry
    val parentActive = LocalEviloPageActive.current
    val slideDistance = with(LocalDensity.current) { EviloMotion.PageSlideDistance.roundToPx() }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val contentFocus = remember { FocusRequester() }
    var removalDraw by remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }
    LaunchedEffect(state) {
        while (true) {
            snapshotFlow { state.entry?.takeIf {
                it.closing && it.visibility.isIdle && !it.visibility.currentState
            } }.first { it != null }
            val closingEntry = state.entry ?: continue
            val after = state.afterDismiss
            state.afterDismiss = null
            val drawn = CompletableDeferred<Unit>()
            removalDraw = drawn
            state.entry = null
            try {
                withTimeoutOrNull(1_000) { drawn.await() }
                if (state.entry == null) {
                    if (closingEntry.restoreContentFocus) contentFocus.requestFocus()
                    after?.invoke()
                }
            } finally { removalDraw = null }
        }
    }
    CompositionLocalProvider(LocalEviloFullscreenOverlay provides state) {
        Box(Modifier.fillMaxSize().drawWithContent {
            drawContent()
            if (state.entry == null) removalDraw?.complete(Unit)
        }) {
            CompositionLocalProvider(LocalEviloPageActive provides (parentActive && entry == null)) {
                Box(Modifier.fillMaxSize().focusRequester(contentFocus)
                    .onFocusChanged { state.contentHasFocus = it.hasFocus }
                    .focusProperties {
                        onEnter = {
                            if (state.active) cancelFocusChange()
                            else contentFocus.restoreFocusedChild()
                        }
                        onExit = { contentFocus.saveFocusedChild() }
                    }.focusGroup().eviloTransitionInput(entry == null)) { content() }
            }
            if (entry != null) key(entry) {
                val overlayFocus = remember { FocusRequester() }
                LaunchedEffect(entry) {
                    // Mount an initially hidden overlay before starting its page entrance.
                    withFrameNanos { }
                    if (!entry.closing) entry.visibility.targetState = true
                }
                val latestState by rememberUpdatedState(state)
                if (!LocalInspectionMode.current) BackHandler(enabled = true,
                    onBack = remember(entry) {
                        {
                            if (latestState.entry === entry && !entry.closing) latestState.dismiss()
                        }
                    })
                AnimatedVisibility(visibleState = entry.visibility, modifier = Modifier.fillMaxSize(),
                    enter = fadeIn(EviloMotion.spatialSpec()) + slideInHorizontally(EviloMotion.spatialSpec()) { direction * slideDistance },
                    exit = fadeOut(EviloMotion.spatialSpec()) + slideOutHorizontally(EviloMotion.spatialSpec()) { direction * slideDistance }) {
                    LaunchedEffect(entry) { if (!entry.closing) overlayFocus.requestFocus() }
                    CompositionLocalProvider(LocalEviloPageActive provides (parentActive && !entry.closing)) {
                        Box(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
                            if (event.key == Key.Escape) {
                                if (event.type == KeyEventType.KeyUp) state.dismiss()
                                true
                            } else entry.closing
                        }.focusRequester(overlayFocus).focusable().eviloTransitionInput(!entry.closing)) {
                            entry.content { after -> state.dismiss(after) }
                        }
                    }
                }
            }
        }
    }
}
