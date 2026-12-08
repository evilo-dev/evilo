package crow.evilo.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf

internal val LocalMediaBrowserBarHost = staticCompositionLocalOf<MediaBrowserBarHost?> { null }

internal class MediaBrowserBarEntry(
    internal val owner: Any,
    val content: (@Composable () -> Unit)?,
)

/** Only the active browser publishes. No entry means pending; an entry with no content is immersive. */
internal class MediaBrowserBarHost {
    private val entries = mutableStateMapOf<String, MediaBrowserBarEntry>()

    fun publish(routeKey: String, owner: Any, content: (@Composable () -> Unit)?) {
        val previous = entries[routeKey]
        if (previous == null || previous.owner !== owner || previous.content !== content) {
            entries[routeKey] = MediaBrowserBarEntry(owner, content)
        }
    }

    fun remove(owner: Any) {
        entries.entries.removeAll { it.value.owner === owner }
    }

    fun entry(routeKey: String): MediaBrowserBarEntry? = entries[routeKey]
}
