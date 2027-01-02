package crow.evilo.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.navigation_back_again_exit
import crow.evilo.app.resources.navigation_close_window
import kotlinx.coroutines.delay
import crow.evilo.ui.eviloStringResource as stringResource
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.time.Duration.Companion.seconds

/** Launchers provide native exit without making shared UI depend on Activity or AWT. */
interface EviloPlatformBackDelegate {
    val handlesRootBack: Boolean get() = false
    val foregroundGeneration: Int get() = 0
    val foreground: Boolean get() = true
    fun rootBack(intercept: Boolean, onBack: () -> Unit) {}
    fun clearRootBack() {}
    /** False means the host cannot close this window; browsers must not claim a tab closed. */
    fun exit(): Boolean = false
}

val LocalEviloPlatformBackDelegate = staticCompositionLocalOf<EviloPlatformBackDelegate> {
    object : EviloPlatformBackDelegate {}
}

/** The second Back is valid strictly within two seconds of the first. */
internal class EviloRootBackState(private val clock: TimeSource = TimeSource.Monotonic) {
    var armed by mutableStateOf(false)
        private set
    private var firstBack: TimeMark? = null
    var armGeneration by mutableStateOf(0)
        private set

    fun back(): Boolean {
        val exit = armed && firstBack?.elapsedNow()?.let { it < 2.seconds } == true
        if (exit) reset() else {
            firstBack = clock.markNow()
            armGeneration += 1
            armed = true
        }
        return exit
    }

    fun reset() {
        firstBack = null
        armed = false
    }
}

/** Mount once in the home owner, not in animated outgoing page copies. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun rememberEviloRootBackAction(atRoot: Boolean, navigationKey: Any?, imeVisible: Boolean = false,
    enabled: Boolean = true): () -> Unit {
    val delegate = LocalEviloPlatformBackDelegate.current
    val state = remember { EviloRootBackState() }
    val toasts = LocalEviloToastState.current
    val again = stringResource(Res.string.navigation_back_again_exit)
    val closeWindow = stringResource(Res.string.navigation_close_window)
    val focused = LocalWindowInfo.current.isWindowFocused
    // The native IME handles Back before default-priority application callbacks.
    // Never unregister the root callback while its hide/inset update is pending.
    val active = enabled && atRoot && delegate.foreground
    val latestActive by rememberUpdatedState(active)
    val latestAgain by rememberUpdatedState(again)
    val latestCloseWindow by rememberUpdatedState(closeWindow)
    val latestReveal by rememberUpdatedState(LocalEviloThemeReveal.current)
    var toastId by remember { mutableStateOf<Long?>(null) }
    val action: () -> Unit = remember(delegate, state, toasts) {
        {
            if (latestActive) {
                latestReveal.finishForNavigation()
                if (state.back()) {
                    toastId?.let { toasts.dismiss(it, notify = false) }
                    toastId = if (delegate.exit()) null else toasts.show(latestCloseWindow)
                } else {
                    // Disable the native first-Back callback synchronously; a rapid
                    // second Back must not wait for the next Compose SideEffect.
                    delegate.rootBack(intercept = false, onBack = {})
                    toastId = toasts.show(latestAgain)
                }
            }
        }
    }
    LaunchedEffect(navigationKey, atRoot, imeVisible, enabled, focused, delegate.foregroundGeneration, delegate.foreground) {
        state.reset()
        delegate.rootBack(active, action)
        toastId?.let { toasts.dismiss(it, notify = false) }
        toastId = null
    }
    LaunchedEffect(state.armed, state.armGeneration) {
        if (state.armed) {
            delay(2_000)
            state.reset()
            delegate.rootBack(latestActive, action)
            toastId?.let { toasts.dismiss(it, notify = false) }
            toastId = null
        }
    }
    // Android intercepts only the first Back. Once armed, no application callback
    // competes with the native return-to-home action on the second.
    SideEffect { delegate.rootBack(active && !state.armed, action) }
    DisposableEffect(delegate) { onDispose { delegate.clearRootBack() } }
    val latestAction by rememberUpdatedState(action)
    if (!LocalInspectionMode.current && !delegate.handlesRootBack) {
        BackHandler(enabled = active, onBack = { latestAction() })
    }
    return action
}
