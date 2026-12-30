package crow.evilo.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import crow.evilo.appearance.IconTransitionStyle

/** Animate the slot's width as well as the glyph, but never shrink the button's own hit target. */
@Composable
internal fun EviloAppBarAction(
    visible: Boolean,
    edge: Alignment.Horizontal = Alignment.End,
    content: @Composable () -> Unit,
) {
    val style = LocalEviloMotionSettings.current.icon
    if (style == IconTransitionStyle.NONE) {
        if (visible) Box { content() }
        return
    }
    val active = visible && LocalEviloPageActive.current
    val effect = eviloIconTransform(style, with(LocalDensity.current) { 6.dp.roundToPx() })
    AnimatedVisibility(
        visible = visible,
        enter = effect.targetContentEnter + expandHorizontally(EviloMotion.iconSpec(), edge, clip = false),
        exit = effect.initialContentExit + shrinkHorizontally(EviloMotion.iconExitSpec(), edge, clip = false),
    ) {
        val layer = eviloIconLayer(style)
        CompositionLocalProvider(LocalEviloPageActive provides active) {
            Box(layer.eviloTransitionInput(active)) { content() }
        }
    }
}

/** The target identifies a set of actions, not the page's frequently changing data. */
@Composable
internal fun <T> EviloAppBarActions(target: T, content: @Composable RowScope.(T) -> Unit) {
    val style = LocalEviloMotionSettings.current.icon
    if (style == IconTransitionStyle.NONE) {
        Row(verticalAlignment = Alignment.CenterVertically) { content(target) }
        return
    }
    val distance = with(LocalDensity.current) { 6.dp.roundToPx() }
    AnimatedContent(
        targetState = target,
        contentAlignment = Alignment.CenterEnd,
        label = "app-bar-actions",
        transitionSpec = {
            eviloIconTransform(style, distance).using(SizeTransform(clip = false) { _, _ -> EviloMotion.iconSpec() })
        },
    ) { displayed ->
        val active = displayed == target && LocalEviloPageActive.current
        val layer = eviloIconLayer(style)
        CompositionLocalProvider(LocalEviloPageActive provides active) {
            Row(layer.eviloTransitionInput(active), verticalAlignment = Alignment.CenterVertically) { content(displayed) }
        }
    }
}
