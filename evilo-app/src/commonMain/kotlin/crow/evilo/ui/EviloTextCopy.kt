package crow.evilo.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.CancellationException

/** Browsers must await the actual write, which can fail even with a user gesture. */
internal val LocalEviloClipboardWriter = staticCompositionLocalOf<(suspend (String) -> Unit)?> { null }

@Suppress("DEPRECATION")
@Composable
internal fun rememberEviloCopyText(): suspend (String) -> Boolean {
    val platform = LocalEviloClipboardWriter.current
    val clipboard = if (platform == null) LocalClipboardManager.current else null
    return remember<suspend (String) -> Boolean>(platform, clipboard) {
        { text ->
            try {
                if (platform != null) platform(text) else checkNotNull(clipboard).setText(AnnotatedString(text))
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
        }
    }
}
