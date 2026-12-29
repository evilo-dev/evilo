package crow.evilo.ui

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** A quiet palette-tinted canvas separates neutral groups without tinting reader content. */
@Composable
internal fun Modifier.eviloCanvas(): Modifier {
    val colors = MaterialTheme.colorScheme
    return background(colors.background).drawWithCache {
        val base = Brush.verticalGradient(listOf(colors.surfaceContainerLow, colors.background))
        val veil = Brush.radialGradient(listOf(colors.primary.copy(alpha = 0.05f), Color.Transparent),
            center = Offset(size.width * 0.1f, 0f), radius = maxOf(size.width, size.height).coerceAtLeast(1f))
        onDrawBehind { drawRect(base); drawRect(veil) }
    }
}
