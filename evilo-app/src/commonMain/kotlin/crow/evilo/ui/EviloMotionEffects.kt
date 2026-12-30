package crow.evilo.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.staticCompositionLocalOf
import crow.evilo.appearance.IconTransitionStyle
import crow.evilo.appearance.MotionSettings
import crow.evilo.appearance.PanelTransitionStyle
import crow.evilo.appearance.TextTransitionStyle

internal val LocalEviloMotionSettings = staticCompositionLocalOf { MotionSettings() }

internal fun eviloTextTransform(style: TextTransitionStyle, distance: Int): ContentTransform {
    val fade = fadeIn(EviloMotion.replacementSpec())
    val exit = fadeOut(EviloMotion.textExitSpec())
    return when (style) {
        TextTransitionStyle.NONE -> EnterTransition.None togetherWith ExitTransition.None
        TextTransitionStyle.FADE, TextTransitionStyle.WIPE, TextTransitionStyle.BLUR, TextTransitionStyle.FLIP,
        TextTransitionStyle.GLITCH, TextTransitionStyle.DOT_MATRIX, TextTransitionStyle.DECODE, TextTransitionStyle.WAVE ->
            fade togetherWith exit
        TextTransitionStyle.ELASTIC -> (fade + scaleIn(tween(EviloMotion.scaledDuration(320),
            easing = CubicBezierEasing(0.2f, 1.65f, 0.4f, 1f)), initialScale = 0.65f)) togetherWith exit
        TextTransitionStyle.ZOOM -> (fade + scaleIn(EviloMotion.replacementSpec(), initialScale = 0.94f)) togetherWith
            (exit + scaleOut(EviloMotion.textExitSpec(), targetScale = 0.94f))
        TextTransitionStyle.ROLL -> (fade + slideInVertically(EviloMotion.replacementSpec()) { distance }) togetherWith
            (exit + slideOutVertically(EviloMotion.textExitSpec()) { -distance })
    }
}

internal fun eviloIconTransform(style: IconTransitionStyle, distance: Int): ContentTransform {
    val fade = fadeIn(EviloMotion.iconSpec())
    val exit = fadeOut(EviloMotion.iconExitSpec())
    return when (style) {
        IconTransitionStyle.NONE -> EnterTransition.None togetherWith ExitTransition.None
        IconTransitionStyle.FADE, IconTransitionStyle.BLUR, IconTransitionStyle.FLIP -> fade togetherWith exit
        IconTransitionStyle.BOUNCE -> {
            val bounce = CubicBezierEasing(0.23f, 1.85f, 0.42f, 1f)
            val duration = EviloMotion.scaledDuration(240)
            (fade + scaleIn(tween(duration, easing = bounce), initialScale = 0.54f) +
                slideInVertically(tween(duration, easing = bounce)) { distance }) togetherWith
                (exit + scaleOut(EviloMotion.iconExitSpec(), targetScale = 0.74f))
        }
        IconTransitionStyle.ROTATE -> (fade + scaleIn(EviloMotion.iconSpec(), initialScale = 0.55f)) togetherWith
            (exit + scaleOut(EviloMotion.iconExitSpec(), targetScale = 0.55f))
        IconTransitionStyle.POP -> (fade + scaleIn(EviloMotion.iconSpec(), initialScale = 0.58f)) togetherWith
            (exit + scaleOut(EviloMotion.iconExitSpec(), targetScale = 0.85f))
        IconTransitionStyle.SLIDE -> (fade + slideInVertically(EviloMotion.iconSpec()) { distance }) togetherWith
            (exit + slideOutVertically(EviloMotion.iconExitSpec()) { -distance })
    }
}

internal fun eviloPanelTransform(style: PanelTransitionStyle): ContentTransform = when (style) {
    PanelTransitionStyle.NONE -> EnterTransition.None togetherWith ExitTransition.None
    PanelTransitionStyle.BLUR_RISE -> (fadeIn(EviloMotion.componentSpec()) +
        slideInVertically(EviloMotion.componentSpec()) { it.coerceAtMost(160) / 8 }) togetherWith
        (fadeOut(EviloMotion.exitSpec()) + slideOutVertically(EviloMotion.exitSpec()) { -it.coerceAtMost(160) / 8 })
    PanelTransitionStyle.FADE, PanelTransitionStyle.SLIDE_FADE ->
        fadeIn(EviloMotion.componentSpec()) togetherWith fadeOut(EviloMotion.exitSpec())
    PanelTransitionStyle.ZOOM -> (fadeIn(EviloMotion.componentSpec()) +
        scaleIn(EviloMotion.componentSpec(), initialScale = 0.95f)) togetherWith
        (fadeOut(EviloMotion.exitSpec()) + scaleOut(EviloMotion.exitSpec(), targetScale = 0.95f))
}
