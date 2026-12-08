package crow.evilo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** One application-level treatment; a provider can tune every existing sheet together. */
internal data class EviloSheetStyle(
    val containerOpacity: Float = 0.94f,
    val scrimOpacity: Float = 0.24f,
    val groupOpacity: Float = 0.24f,
    val highlightOpacity: Float = 0.18f,
) {
    init {
        require(listOf(containerOpacity, scrimOpacity, groupOpacity, highlightOpacity)
            .all { it.isFinite() && it in 0f..1f }) { "Sheet opacity must be between zero and one." }
    }
}

internal val LocalEviloSheetStyle = staticCompositionLocalOf { EviloSheetStyle() }

internal data class EviloSheetColors(val container: Color, val content: Color, val scrim: Color,
    val group: Color, val highlight: Color)

internal fun eviloSheetColors(colors: ColorScheme, style: EviloSheetStyle): EviloSheetColors = EviloSheetColors(
    container = colors.surfaceContainerLow.copy(alpha = style.containerOpacity),
    content = colors.onSurface,
    scrim = colors.scrim.copy(alpha = style.scrimOpacity),
    group = colors.surface.copy(alpha = style.groupOpacity),
    highlight = colors.surfaceContainerLowest.copy(alpha = style.highlightOpacity),
)

/** Portable translucency and an interior highlight, not captured or blurred page content. */
internal object EviloSheetAppearance {
    private val colors: EviloSheetColors
        @Composable get() = eviloSheetColors(MaterialTheme.colorScheme, LocalEviloSheetStyle.current)
    val containerColor: Color
        @Composable get() = colors.container
    val contentColor: Color
        @Composable get() = colors.content
    val scrimColor: Color
        @Composable get() = colors.scrim
    val groupColor: Color
        @Composable get() = colors.group

    /** ModalBottomSheet clips this full-width highlight inside its own rounded Surface.
     * Keep the standard handle and its parent-owned drag/expand/dismiss semantics.
     */
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun DragHandle() {
        Box(Modifier.fillMaxWidth().eviloGlassHighlight(colors.highlight), contentAlignment = Alignment.Center) {
            BottomSheetDefaults.DragHandle()
        }
    }
}

/** Draw after the owner's background; never introduce another shadow or unbounded layer. */
internal fun Modifier.eviloGlassHighlight(highlight: Color, end: Color = highlight.copy(alpha = 0f)): Modifier = drawWithCache {
    val brush = Brush.verticalGradient(listOf(highlight, end))
    onDrawBehind { drawRect(brush) }
}
