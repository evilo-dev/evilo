package crow.evilo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** Semantic status pairs reserved for badges, notices, and status captions. */
internal object EviloStatusColors {
    private val dark: Boolean
        @Composable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val successContainer: Color
        @Composable get() = if (dark) Color(0xFF143925) else Color(0xFFD7F2E2)
    val onSuccessContainer: Color
        @Composable get() = if (dark) Color(0xFF9DE8BA) else Color(0xFF13532E)
    val warningContainer: Color
        @Composable get() = if (dark) Color(0xFF46330A) else Color(0xFFFAECCD)
    val onWarningContainer: Color
        @Composable get() = if (dark) Color(0xFFFCD98B) else Color(0xFF664200)
    val infoContainer: Color
        @Composable get() = if (dark) Color(0xFF1A3362) else Color(0xFFDCE6FF)
    val onInfoContainer: Color
        @Composable get() = if (dark) Color(0xFFC6DAFF) else Color(0xFF123280)

    val installedContainer: Color
        @Composable get() = successContainer
    val onInstalledContainer: Color
        @Composable get() = onSuccessContainer
}
