package crow.evilo.feature.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.lang.ref.WeakReference
import java.util.WeakHashMap

@Composable
internal actual fun rememberReaderPlatformEffects(): ReaderPlatformEffects {
    val context = LocalContext.current
    val activity = context.readerActivity()
    return remember(activity) { activity?.let(::AndroidReaderPlatformEffects) ?: UnsupportedReaderPlatformEffects }
}

@Composable
internal actual fun rememberReaderSystemBarsEffects(): ReaderSystemBarsEffects {
    val activity = LocalContext.current.readerActivity()
    return remember(activity) { activity?.let(::AndroidReaderSystemBarsEffects) ?: UnsupportedReaderSystemBarsEffects }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal actual fun readerControlsWindowInsets(): WindowInsets =
    WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)

// AnimatedContent retains outgoing chapters. Their disposal must not restore bars
// after the incoming chapter has claimed the same Activity window.
private val readerSystemBarTypes = WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
private val readerSystemBarsOwners = WeakHashMap<Window, ReaderSystemBarsSnapshot>()

private class ReaderSystemBarsSnapshot(
    val visibleTypes: Int,
    val behavior: Int,
    var owner: WeakReference<AndroidReaderSystemBarsEffects>? = null,
)

private class AndroidReaderSystemBarsEffects(private val activity: Activity) : ReaderSystemBarsEffects {
    override val immersive = true
    private var snapshot: ReaderSystemBarsSnapshot? = null
    private var visible: Boolean? = null
    private var onFailure: () -> Unit = {}
    private var focusObserver: ViewTreeObserver? = null
    private val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
        if (focused && snapshot?.owner?.get() === this) {
            try { updateBars() }
            catch (_: Exception) { onFailure() }
        }
    }

    override fun setFailureHandler(onFailure: () -> Unit) { this.onFailure = onFailure }

    @Suppress("DEPRECATION")
    override fun apply(visible: Boolean) {
        val window = activity.window
        val decor = window.decorView
        val controller = WindowCompat.getInsetsController(window, decor)
        val state = readerSystemBarsOwners.getOrPut(window) {
            val insets = ViewCompat.getRootWindowInsets(decor)
            val flags = decor.systemUiVisibility
            val statusVisible = insets?.isVisible(WindowInsetsCompat.Type.statusBars())
                ?: (flags and View.SYSTEM_UI_FLAG_FULLSCREEN == 0)
            val navigationVisible = insets?.isVisible(WindowInsetsCompat.Type.navigationBars())
                ?: (flags and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION == 0)
            ReaderSystemBarsSnapshot(
                (if (statusVisible) WindowInsetsCompat.Type.statusBars() else 0) or
                    (if (navigationVisible) WindowInsetsCompat.Type.navigationBars() else 0),
                controller.systemBarsBehavior,
            )
        }
        val changed = state.owner?.get() !== this || this.visible != visible
        state.owner = WeakReference(this)
        snapshot = state
        this.visible = visible
        if (focusObserver == null) {
            focusObserver = decor.viewTreeObserver.also { it.addOnWindowFocusChangeListener(focusListener) }
        }
        if (changed) updateBars()
    }

    private fun updateBars() {
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (visible == true) controller.show(readerSystemBarTypes) else controller.hide(readerSystemBarTypes)
    }

    override fun close() {
        focusObserver?.takeIf { it.isAlive }?.removeOnWindowFocusChangeListener(focusListener)
        focusObserver = null
        val state = snapshot ?: return
        snapshot = null
        visible = null
        if (state.owner?.get() !== this) return
        state.owner = null
        val window = activity.window
        val decor = window.decorView
        // Wait until this composition has given an incoming reader a chance to claim it.
        decor.post {
            if (readerSystemBarsOwners[window] === state && state.owner?.get() == null) {
                try {
                    val controller = WindowCompat.getInsetsController(window, decor)
                    controller.systemBarsBehavior = state.behavior
                    val hiddenTypes = readerSystemBarTypes and state.visibleTypes.inv()
                    if (state.visibleTypes != 0) controller.show(state.visibleTypes)
                    if (hiddenTypes != 0) controller.hide(hiddenTypes)
                    readerSystemBarsOwners.remove(window)
                } catch (_: Exception) { onFailure() }
            }
        }
    }
}

internal actual fun Modifier.readerVolumeKeys(enabled: Boolean, onPage: (Int) -> Unit): Modifier =
    onPreviewKeyEvent { event ->
        val delta = when (event.nativeKeyEvent.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> 1
            KeyEvent.KEYCODE_VOLUME_UP -> -1
            else -> 0
        }
        if (!enabled || delta == 0) false else {
            if (event.type == KeyEventType.KeyDown) onPage(delta)
            true // Consume both down and up so reading does not also change system volume.
        }
    }

private class AndroidReaderPlatformEffects(private val activity: Activity) : ReaderPlatformEffects {
    override val capabilities = ReaderPlatformCapabilities(keepScreenOn = true, orientation = true,
        volumeKeys = true, brightness = true)
    private var originalKeepScreenOn: Boolean? = null
    private var originalOrientation: Int? = null
    private var originalBrightness: Float? = null
    override fun apply(settings: ReaderSettings) {
        val window = activity.window
        if (originalKeepScreenOn == null) {
            originalKeepScreenOn = window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
            originalOrientation = activity.requestedOrientation
            originalBrightness = window.attributes.screenBrightness
        }
        if (settings.keepScreenOn || originalKeepScreenOn == true) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val orientation = when (settings.orientation) {
            ReaderOrientation.SYSTEM -> originalOrientation!!
            ReaderOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            ReaderOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        // SYSTEM restores the pre-reader request; it must not become a global sensor lock.
        if (activity.requestedOrientation != orientation) activity.requestedOrientation = orientation
        window.attributes = window.attributes.apply {
            screenBrightness = settings.brightnessPercent?.div(100f) ?: originalBrightness!!
        }
    }
    override fun close() {
        val keep = originalKeepScreenOn ?: return
        val window = activity.window
        var failure: Exception? = null
        fun restore(action: () -> Unit) {
            try { action() } catch (error: Exception) {
                val existing = failure
                if (existing == null) failure = error else existing.addSuppressed(error)
            }
        }
        restore {
            if (keep) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        // No request is needed if SYSTEM is already applied. Avoid redundant native rotations.
        restore {
            val orientation = originalOrientation!!
            if (activity.requestedOrientation != orientation) activity.requestedOrientation = orientation
        }
        restore { window.attributes = window.attributes.apply { screenBrightness = originalBrightness!! } }
        failure?.let { throw it } // Retain snapshots for a later disposal retry.
        originalKeepScreenOn = null
        originalOrientation = null
        originalBrightness = null
    }
}

private fun Context.readerActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> if (baseContext !== this) baseContext.readerActivity() else null
    else -> null
}
