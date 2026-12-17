package crow.evilo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal class EviloNavigationBackdrop(val page: GraphicsLayer, val effect: RenderEffect) {
    var origin: Offset? by mutableStateOf(null)
}

@Composable
internal fun rememberEviloNavigationBackdrop(): EviloNavigationBackdrop? {
    val radius = with(LocalDensity.current) { 16.dp.toPx() }
    val effect = remember(radius) { BlurEffect(radius, radius) }
    if (!effect.isSupported() || LocalInspectionMode.current) return null
    val page = rememberGraphicsLayer()
    return remember(page, effect) { EviloNavigationBackdrop(page, effect) }
}

/** Record only the page. Neither the AppBar, the capsule nor its popups can feed back into the blur. */
internal fun Modifier.captureEviloNavigationBackdrop(backdrop: EviloNavigationBackdrop?): Modifier =
    if (backdrop == null) this else onGloballyPositioned { backdrop.origin = it.positionInRoot() }.drawWithContent {
        backdrop.page.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.page)
    }

/** Only the panel plus a small border of surrounding pixels is rendered into the filtered layer. */
@Composable
internal fun Modifier.eviloNavigationGlass(
    shape: Shape,
    backdrop: EviloNavigationBackdrop? = null,
    panel: Boolean = false,
): Modifier {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val top = if (dark) lerp(colors.surfaceContainerHigh, Color.White, 0.08f) else colors.surface
    val bottom = if (dark) colors.surfaceContainerLow else colors.surfaceContainerHigh
    val edge = Brush.verticalGradient(0f to Color.White.copy(alpha = if (dark) 0.36f else 0.96f),
        0.55f to colors.outlineVariant.copy(alpha = if (dark) 0.70f else 0.65f),
        1f to colors.outline.copy(alpha = 0.45f))
    val tint = Brush.verticalGradient(listOf(top.copy(alpha = if (panel) 0.82f else if (dark) 0.74f else 0.62f),
        bottom.copy(alpha = if (panel) 0.90f else 0.77f)))
    val fallback = Brush.verticalGradient(listOf(top.copy(alpha = if (panel) 0.96f else 0.90f),
        bottom.copy(alpha = if (panel) 0.98f else 0.96f)))
    var origin by remember { mutableStateOf<Offset?>(null) }
    return dropShadow(shape, Shadow(radius = if (panel) 14.dp else 12.dp,
        color = Color.Black.copy(alpha = if (dark) 0.48f else 0.23f),
        offset = DpOffset(0.dp, 5.dp)))
        .graphicsLayer {
            this.shape = shape
            this.clip = true
        }
        .border(1.dp, edge, shape)
        .then(if (backdrop != null) Modifier.onGloballyPositioned { origin = it.positionInRoot() } else Modifier)
        .drawWithCache {
            val clipPath = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
            val sample = backdrop?.let { capture ->
                obtainGraphicsLayer().apply {
                    renderEffect = capture.effect
                    clip = true
                }
            }
            val bleed = 32.dp.roundToPx()
            val sampleSize = IntSize(size.width.roundToInt() + 2 * bleed, size.height.roundToInt() + 2 * bleed)
            onDrawBehind {
                clipPath(clipPath) {
                    val page = backdrop?.page
                    val source = backdrop?.origin
                    val target = origin
                    if (sample != null && page != null && !page.isReleased && page.size.width > 0 && page.size.height > 0 &&
                        source != null && target != null && source.x.isFinite() && source.y.isFinite() &&
                        target.x.isFinite() && target.y.isFinite()) {
                        val delta = source - target
                        sample.record(density = this, layoutDirection = layoutDirection, size = sampleSize) {
                            translate(delta.x + bleed, delta.y + bleed) { drawLayer(page) }
                        }
                        translate(-bleed.toFloat(), -bleed.toFloat()) { drawLayer(sample) }
                        drawRect(tint)
                    } else {
                        drawRect(fallback)
                    }
                }
            }
        }
}

@Composable
internal fun Modifier.eviloNavigationSelection(shape: Shape): Modifier {
    val colors = MaterialTheme.colorScheme
    val base = colors.primaryContainer
    val dark = colors.surface.luminance() < 0.5f
    val lifted = lerp(base, Color.White, if (dark) 0.12f else 0f)
    val highlight = lerp(lifted, Color.White, 0.12f)
    val foreground = colors.onPrimaryContainer
    val bottom = lifted.takeIf { themeContrast(it, foreground) >= 4.5 } ?: base
    val top = highlight.takeIf { themeContrast(it, foreground) >= 4.5 } ?: bottom
    return dropShadow(shape, Shadow(4.dp, color = Color.Black.copy(alpha = 0.23f), offset = DpOffset(0.dp, 1.dp)))
        .background(Brush.verticalGradient(listOf(top, bottom)), shape)
        .border(1.dp, foreground.copy(alpha = 0.14f), shape)
}
