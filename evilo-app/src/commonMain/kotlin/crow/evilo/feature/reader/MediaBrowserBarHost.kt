package crow.evilo.feature.reader

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.KeyEvent

internal val LocalMediaBrowserBarHost = staticCompositionLocalOf<MediaBrowserBarHost?> { null }

internal data class MediaBrowserBarSpec(
    val title: String,
    val subtitle: String?,
    val backEnabled: Boolean,
    val onBack: () -> Unit,
    val onKeyEvent: (KeyEvent) -> Boolean,
    val actions: @Composable RowScope.() -> Unit,
)

internal class MediaBrowserBarEntry(
    internal val owner: Any,
    val spec: MediaBrowserBarSpec?,
    val reading: Boolean,
)

/** Only the active browser publishes. No entry means pending; an entry with no spec is immersive. */
internal class MediaBrowserBarHost {
    private val entries = mutableStateMapOf<String, MediaBrowserBarEntry>()

    fun publish(routeKey: String, owner: Any, spec: MediaBrowserBarSpec?, reading: Boolean = false) {
        val previous = entries[routeKey]
        if (previous == null || previous.owner !== owner || previous.spec != spec || previous.reading != reading) {
            entries[routeKey] = MediaBrowserBarEntry(owner, spec, reading)
        }
    }

    fun remove(owner: Any) {
        entries.entries.removeAll { it.value.owner === owner }
    }

    fun entry(routeKey: String): MediaBrowserBarEntry? = entries[routeKey]
}
