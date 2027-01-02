package crow.evilo.feature.reader

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal expect fun hasBrowserTranslator(): Boolean
internal expect fun openBrowserTranslator(source: String, target: String): Int
internal expect fun translateInBrowser(id: Int, text: String, done: (Boolean, String) -> Unit)
internal expect fun closeBrowserTranslator(id: Int)

internal val browserTranslation: DeviceTranslation? = if (!hasBrowserTranslator()) null else DeviceTranslation { from, to ->
    val id = openBrowserTranslator(from, to)
    if (id == 0) throw TranslationException(TranslationFailure.UNAVAILABLE)
    object : LocalTextTranslator {
        override suspend fun translate(paragraphs: List<String>): List<String> = paragraphs.map { paragraph ->
            suspendCancellableCoroutine { result ->
                result.invokeOnCancellation { closeBrowserTranslator(id) }
                translateInBrowser(id, paragraph) { success, value ->
                    if (result.isActive) {
                        if (success) result.resume(value)
                        else result.resumeWithException(TranslationException(TranslationFailure.UNAVAILABLE))
                    }
                }
            }
        }
        override fun close() = closeBrowserTranslator(id)
    }
}
