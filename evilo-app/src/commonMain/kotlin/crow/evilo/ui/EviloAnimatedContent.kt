package crow.evilo.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp

/** Transparent replacement motion; the owning action keeps its touch target and current semantics. */
@Composable
internal fun EviloAnimatedIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    label: String = "icon-replacement",
) {
    EviloReplacementTransition(
        targetState = imageVector,
        modifier = modifier.clearAndSetSemantics {
            if (contentDescription != null) this.contentDescription = contentDescription
        },
        scaleIcon = true,
        label = label,
    ) { Icon(it, null, tint = tint) }
}

/** Smoothly rotates the shared Refresh glyph while an action is actively checking for updates. */
@Composable
internal fun EviloSpinningRefreshIcon(
    spinning: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val motion = LocalEviloMotionSettings.current
    val duration = (900 * LocalEviloMotionScale.current).toInt()
    val angle = if (spinning && duration > 0 && motion.icon != crow.evilo.appearance.IconTransitionStyle.NONE &&
        LocalEviloPageActive.current) {
        val transition = rememberInfiniteTransition(label = "refresh-spin")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = duration, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "refresh-spin-angle",
        )
        value
    } else 0f
    Icon(
        imageVector = EviloIcons.Refresh,
        contentDescription = contentDescription,
        modifier = modifier.graphicsLayer { rotationZ = angle },
        tint = tint,
    )
}

@Composable
private fun <T> EviloReplacementTransition(
    targetState: T,
    modifier: Modifier,
    scaleIcon: Boolean,
    label: String,
    content: @Composable (T) -> Unit,
) {
    val active = LocalEviloPageActive.current
    val styleChoice = LocalEviloMotionSettings.current.icon
    val distance = with(LocalDensity.current) { (if (scaleIcon) 6.dp else 4.dp).roundToPx() }
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        contentAlignment = Alignment.Center,
        label = label,
        transitionSpec = {
            val transform = if (!active) {
                EnterTransition.None togetherWith ExitTransition.None
            } else eviloIconTransform(styleChoice, distance)
            transform.using(null)
        },
    ) { value ->
        Box(if (active) eviloIconLayer(styleChoice) else Modifier, contentAlignment = Alignment.Center,
            propagateMinConstraints = true) { content(value) }
    }
}
