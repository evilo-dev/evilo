package crow.evilo.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Web fallback: returns false so browsers render the 16:9 theatre view with external launch
 * and URL copy without breaking JS or WasmJS interop constraints.
 */
@Composable
internal actual fun PlatformInlineVideoSurface(
    url: String,
    headers: Map<String, String>,
    title: String,
    controller: AnimeVideoController,
    modifier: Modifier,
): Boolean = false
