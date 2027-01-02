package crow.evilo.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import crow.evilo.ui.LocalEviloClipboardWriter
import crow.evilo.ui.WithEviloFont
import kotlinx.browser.window
import kotlinx.coroutines.await

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
private suspend fun writeClipboard(text: String) {
    check(window.document.hasFocus())
    try {
        window.navigator.clipboard.writeText(text).await()
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        // A rejected promise or an unavailable browser API is not a successful write.
        error("Clipboard unavailable")
    }
}

@Composable
fun WebApp(debugDiagnostics: Boolean = false) {
    CompositionLocalProvider(LocalEviloClipboardWriter provides ::writeClipboard,
        crow.evilo.feature.reader.LocalDeviceTranslation provides crow.evilo.feature.reader.browserTranslation) {
        WithEviloFont { ready -> App(debugDiagnostics, contentReady = ready) }
    }
}
