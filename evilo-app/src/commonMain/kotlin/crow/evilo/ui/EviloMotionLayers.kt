package crow.evilo.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import crow.evilo.appearance.IconTransitionStyle
import crow.evilo.appearance.PageTransitionStyle
import crow.evilo.appearance.PanelTransitionStyle
import crow.evilo.appearance.TextTransitionStyle
import kotlin.math.sin

/** Use the owning transition's clock, including interruptions and reversed seeks. */
@Composable
private fun AnimatedVisibilityScope.phase(spec: FiniteAnimationSpec<Float>): State<Float> =
    transition.animateFloat(transitionSpec = { spec }, label = "paint-phase") {
        when (it) {
            EnterExitState.PreEnter -> -1f
            EnterExitState.Visible -> 0f
            EnterExitState.PostExit -> 1f
        }
    }

private fun blurLayer(phase: State<Float>): Modifier = Modifier.graphicsLayer {
    val amount = kotlin.math.abs(phase.value)
    val radius = 8.dp.toPx() * amount
    // The owning fade remains usable on renderers without filters.
    renderEffect = if (radius > 0.5f) BlurEffect(radius, radius).takeIf { it.isSupported() } else null
}

private fun flipLayer(phase: State<Float>, direction: Int = 1): Modifier = Modifier.graphicsLayer {
    cameraDistance = maxOf(size.width, size.height, 64.dp.toPx()) * 2.4f
    rotationY = 78f * phase.value * direction
}

private fun wipeLayer(phase: State<Float>, direction: Int): Modifier = Modifier.drawWithContent {
    val edge = size.width * kotlin.math.abs(phase.value).coerceIn(0f, 1f)
    if (edge == 0f) drawContent() else clipRect(
        left = if (direction > 0) 0f else edge,
        right = if (direction > 0) size.width - edge else size.width,
    ) { this@drawWithContent.drawContent() }
}

@Composable
internal fun AnimatedVisibilityScope.eviloPageLayer(style: PageTransitionStyle, foreground: Boolean, direction: Int): Modifier =
    when (style) {
        PageTransitionStyle.SLIDE_FADE -> {
            // Translate the complete painted page, not the lookahead placement that supplies
            // shared-cover bounds. A missing, late or unmatched cover owns no page movement.
            val offset = transition.animateFloat(transitionSpec = { EviloMotion.pageSlideSpec() }, label = "page-travel") {
                if (it == EnterExitState.Visible) 0f else if (foreground) 1f else -0.18f
            }
            Modifier.graphicsLayer { translationX = size.width * direction * offset.value }
        }
        PageTransitionStyle.BLUR -> blurLayer(phase(EviloMotion.pageSlideSpec()))
        PageTransitionStyle.FLIP -> flipLayer(phase(EviloMotion.pageSlideSpec()), if (foreground) direction else -direction)
        PageTransitionStyle.WIPE -> if (foreground) wipeLayer(phase(EviloMotion.pageSlideSpec()), direction) else Modifier
        else -> Modifier
    }

@Composable
internal fun AnimatedVisibilityScope.eviloPanelLayer(style: PanelTransitionStyle): Modifier =
    if (style == PanelTransitionStyle.BLUR_RISE) blurLayer(phase(EviloMotion.componentSpec())) else Modifier

@Composable
internal fun AnimatedVisibilityScope.eviloIconLayer(style: IconTransitionStyle): Modifier = when (style) {
    IconTransitionStyle.BLUR -> blurLayer(phase(EviloMotion.iconSpec()))
    IconTransitionStyle.FLIP -> flipLayer(phase(EviloMotion.iconSpec()))
    IconTransitionStyle.ROTATE -> {
        val phase = phase(EviloMotion.iconSpec())
        Modifier.graphicsLayer { rotationZ = phase.value * 135f }
    }
    else -> Modifier
}

@Composable
internal fun AnimatedVisibilityScope.eviloTextLayer(style: TextTransitionStyle): Modifier {
    when (style) {
        TextTransitionStyle.BLUR -> return blurLayer(phase(EviloMotion.replacementSpec()))
        TextTransitionStyle.FLIP -> return flipLayer(phase(EviloMotion.replacementSpec()))
        TextTransitionStyle.WIPE -> return wipeLayer(phase(EviloMotion.replacementSpec()),
            if (androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1)
        TextTransitionStyle.GLITCH -> {
            val progress = phase(EviloMotion.replacementSpec())
            return Modifier.graphicsLayer { translationX = sin(progress.value * 21f) * progress.value * 9.dp.toPx() }
        }
        TextTransitionStyle.DECODE, TextTransitionStyle.DOT_MATRIX, TextTransitionStyle.WAVE -> Unit
        else -> return Modifier
    }
    val phase = phase(EviloMotion.replacementSpec())
    val ink = androidx.compose.material3.LocalContentColor.current
    // Never mutate an annotated string, its spans, measured bounds or accessibility value.
    return Modifier.drawWithContent {
        val p = 1f - kotlin.math.abs(phase.value).coerceIn(0f, 1f)
        if (p >= 1f || size.width <= 0f || size.height <= 0f) {
            drawContent()
        } else if (style == TextTransitionStyle.DOT_MATRIX) {
            // Bound mask complexity even for very long multiline descriptions.
            val step = maxOf(4.dp.toPx(), size.width / 96, size.height / 24)
            val radius = step * (.08f + .64f * p)
            val dots = Path()
            var y = 0f
            while (y < size.height + step) {
                var x = 0f
                while (x < size.width + step) {
                    dots.addOval(Rect(x - radius, y - radius, x + radius, y + radius))
                    x += step
                }
                y += step
            }
            clipPath(dots) { this@drawWithContent.drawContent() }
        } else if (style == TextTransitionStyle.DECODE) {
            val step = 9.dp.toPx().coerceAtLeast(size.width / 40)
            val edge = (size.width * p / step).toInt() * step
            val rtl = layoutDirection == LayoutDirection.Rtl
            clipRect(left = if (rtl) size.width - edge else 0f, right = if (rtl) size.width else edge) {
                this@drawWithContent.drawContent()
            }
            val x = if (rtl) size.width - edge - step else edge
            repeat(3) { i ->
                val length = step * if (((p * 24).toInt() + i) % 3 == 0) .35f else .78f
                drawRect(ink.copy(alpha = .55f), Offset(x, size.height * (.32f + i * .16f)), Size(length, 1.dp.toPx()))
            }
        } else {
            val width = size.width / 12
            repeat(12) { i ->
                val lift = ((1f - p) * 1.6f - (11 - i) * .05f).coerceIn(0f, 1f)
                clipRect(left = width * i, right = width * (i + 1)) {
                    translate(top = 7.dp.toPx() * lift) { this@drawWithContent.drawContent() }
                }
            }
        }
    }
}
