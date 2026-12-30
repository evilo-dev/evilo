package crow.evilo.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal class EviloNavigationBackdrop(val page: GraphicsLayer, val effect: RenderEffect, val scrimEffect: RenderEffect) {
    var origin: Offset? by mutableStateOf(null)
}

@Composable
internal fun rememberEviloNavigationBackdrop(): EviloNavigationBackdrop? {
    val density = LocalDensity.current
    val glass = LocalEviloGlassStyle.current
    val radius = with(density) { glass.blurRadius.toPx() }
    val scrimRadius = with(density) { 9.dp.toPx() }
    val effect = remember(radius) { BlurEffect(radius, radius) }
    val scrimBlur = remember(scrimRadius) { BlurEffect(scrimRadius, scrimRadius) }
    if (!effect.isSupported() || LocalInspectionMode.current) return null
    val scrimEffect = scrimBlur.takeIf { it.isSupported() } ?: effect
    val page = rememberGraphicsLayer()
    return remember(page, effect, scrimEffect) { EviloNavigationBackdrop(page, effect, scrimEffect) }
}

/**
 * Fades a blurred copy of the captured page plus a dim scrim behind an open capsule menu.
 * The page itself stays visually enabled; interaction is blocked by the dialog-like scrim layer.
 */
@Composable
internal fun EviloNavigationScrim(visible: Boolean, backdrop: EviloNavigationBackdrop?, modifier: Modifier = Modifier) {
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = visible
    if (!visibility.currentState && !visibility.targetState) return
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val scrim = if (dark) Color.Black.copy(alpha = 0.44f) else Color(0xFF0F1614).copy(alpha = 0.26f)
    var origin by remember { mutableStateOf(Offset.Zero) }
    AnimatedVisibility(
        visibleState = visibility,
        modifier = modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() },
        enter = fadeIn(EviloMotion.componentSpec()),
        exit = fadeOut(EviloMotion.exitSpec()),
    ) {
        Box(Modifier.fillMaxSize()) {
            val capture = backdrop
            if (capture != null) {
                Box(Modifier.fillMaxSize().graphicsLayer { renderEffect = capture.scrimEffect }) {
                    Canvas(Modifier.fillMaxSize()) {
                        val page = capture.page
                        if (!page.isReleased && page.size.width > 0 && page.size.height > 0) {
                            val delta = (capture.origin ?: Offset.Zero) - origin
                            translate(delta.x, delta.y) { drawLayer(page) }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxSize().background(scrim))
        }
    }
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
    val material = eviloGlassMaterial(colors.surface, colors.outlineVariant)
    val glass = LocalEviloGlassStyle.current
    val top = if (dark) lerp(material.surface, Color.White, 0.08f) else material.surface
    val bottom = lerp(material.surface, if (dark) colors.surfaceContainerLow else colors.surfaceContainerHigh, .7f)
    val edge = if (panel) Brush.verticalGradient(0f to Color.White.copy(alpha = if (dark) 0.36f else 0.96f),
        0.55f to material.edge.copy(alpha = if (dark) 0.70f else 0.65f),
        1f to colors.outline.copy(alpha = 0.45f))
    else Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (dark) 0.33f else 0.92f),
        0.48f to material.edge.copy(alpha = 0.25f),
        1f to Color.White.copy(alpha = if (dark) 0.12f else 0.44f),
    )
    val tint = if (panel) Brush.verticalGradient(listOf(top.copy(alpha = 0.82f), bottom.copy(alpha = 0.90f)))
    else Brush.verticalGradient(listOf(
        top.copy(alpha = if (dark) 0.78f else 0.68f),
        colors.surface.copy(alpha = if (dark) 0.68f else 0.55f),
        bottom.copy(alpha = if (dark) 0.76f else 0.68f),
    ))
    val fallback = Brush.verticalGradient(listOf(top.copy(alpha = if (panel) 0.96f else 0.92f),
        bottom.copy(alpha = if (panel) 0.98f else 0.96f)))
    val bleedRadius = maxOf(32.dp, glass.blurRadius * 2)
    val shadowAlpha = when {
        panel -> if (dark) 0.48f else 0.23f
        dark -> 0.32f
        else -> 0.15f
    }
    var origin by remember { mutableStateOf<Offset?>(null) }
    return dropShadow(shape, Shadow(radius = if (panel) 14.dp else 12.dp,
        color = Color.Black.copy(alpha = shadowAlpha),
        offset = DpOffset(0.dp, if (panel) 5.dp else 4.dp)))
        .graphicsLayer {
            this.shape = shape
            this.clip = true
        }
        .border(1.dp, edge, shape)
        .then(if (backdrop != null) Modifier.onGloballyPositioned { origin = it.positionInRoot() } else Modifier)
        .drawWithCache {
            val clipPath = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
            val film = material.highlight(glass, size)
            val sample = backdrop?.let { capture ->
                obtainGraphicsLayer().apply { renderEffect = capture.effect }
            }
            val bleed = bleedRadius.roundToPx()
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
                        // Skia resolves the rectangular clip from the recorded size. A new layer starts at 0 × 0.
                        sample.clip = true
                        translate(-bleed.toFloat(), -bleed.toFloat()) { drawLayer(sample) }
                        drawRect(tint)
                    } else {
                        drawRect(fallback)
                    }
                    drawRect(film)
                }
            }
        }
}

@Composable
internal fun Modifier.eviloNavigationSelection(shape: Shape, panel: Boolean = false): Modifier {
    val colors = MaterialTheme.colorScheme
    val base = colors.primaryContainer
    val dark = colors.surface.luminance() < 0.5f
    val lifted = when {
        !dark -> base
        panel -> lerp(base, Color.White, 0.12f)
        else -> lerp(base, Color.White, 0.24f)
    }
    val highlight = lerp(lifted, Color.White, 0.12f)
    val foreground = colors.onPrimaryContainer
    val bottom = lifted.takeIf { themeContrast(it, foreground) >= 4.5 } ?: base
    val top = highlight.takeIf { themeContrast(it, foreground) >= 4.5 } ?: bottom
    if (panel) return dropShadow(shape, Shadow(4.dp, color = Color.Black.copy(alpha = 0.23f), offset = DpOffset(0.dp, 1.dp)))
        .graphicsLayer { this.shape = shape; clip = true }
        .background(Brush.verticalGradient(listOf(top, bottom)), shape)
        .border(1.dp, foreground.copy(alpha = 0.14f), shape)
    val fill = remember(top, bottom, foreground) {
        Brush.verticalGradient(listOf(
            navigationSelectionTint(top, foreground, 0.88f),
            navigationSelectionTint(bottom, foreground, 0.96f),
        ))
    }
    val rim = Brush.verticalGradient(listOf(
        Color.White.copy(alpha = if (dark) 0.26f else 0.8f),
        foreground.copy(alpha = 0.04f),
    ))
    return dropShadow(shape, Shadow(3.dp, color = Color.Black.copy(alpha = 0.13f), offset = DpOffset(0.dp, 1.dp)))
        .graphicsLayer { this.shape = shape; clip = true }
        .background(fill, shape)
        .border(1.dp, rim, shape)
}

/** Keep the opaque selection when a translucent fill would lose contrast over bright or dark artwork. */
internal fun navigationSelectionTint(fill: Color, icon: Color, alpha: Float): Color {
    val tint = fill.copy(alpha = alpha)
    return if (themeContrast(tint.compositeOver(Color.White), icon) >= 4.5 &&
        themeContrast(tint.compositeOver(Color.Black), icon) >= 4.5) tint else fill
}
