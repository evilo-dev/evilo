package crow.evilo.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal actual fun PlatformInlineStreamPlayer(
    url: String,
    headers: Map<String, String>,
    title: String,
    modifier: Modifier,
): Boolean = false
