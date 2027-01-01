package crow.evilo.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import crow.evilo.appearance.PanelTransitionStyle

/** One clock per group, read only while drawing. Motion off keeps the same silhouettes. */
@Composable
internal fun rememberEviloShimmer(): State<Float>? = rememberPlaceholderLoop(1600, -1f, 1.2f)

@Composable
internal fun rememberPlaceholderLoop(millis: Int, start: Float = 0f, end: Float = 1f): State<Float>? {
    val scale = LocalEviloMotionScale.current
    val system = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    if (scale <= 0f || system?.scaleFactor == 0f || !LocalEviloPageActive.current ||
        LocalEviloMotionSettings.current.panel == PanelTransitionStyle.NONE) return null
    return rememberInfiniteTransition(label = "placeholder").animateFloat(
        start, end, infiniteRepeatable(tween((millis * scale).toInt().coerceAtLeast(1), easing = LinearEasing)),
        label = "placeholder-sweep",
    )
}

internal fun Modifier.eviloShimmer(phase: State<Float>?, highlight: Color): Modifier {
    if (phase == null) return this
    return drawWithCache {
        val clear = highlight.copy(alpha = 0f)
        val brush = Brush.linearGradient(listOf(clear, highlight, clear), Offset.Zero,
            Offset(size.width.coerceAtLeast(1f), size.width * .22f))
        onDrawBehind {
            val shift = phase.value * size.width
            translate(left = shift) { drawRect(brush, topLeft = Offset(-shift, 0f)) }
        }
    }
}

@Composable
internal fun EviloPlaceholder(phase: State<Float>?, modifier: Modifier,
    shape: androidx.compose.ui.graphics.Shape = CircleShape) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.clip(shape).background(colors.onSurface.copy(alpha = .085f))
        .eviloShimmer(phase, colors.primary.copy(alpha = .11f)))
}
