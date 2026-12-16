package crow.evilo.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How much of a text's own handover phase the left-to-right wave spans. */
private const val MorphWave = 0.5f

/** The outgoing label has retreated by this point, like the sun's rays shrinking to the core. */
private const val MorphExitEnd = 0.45f

/** The incoming label waits until the rays are gone, then blooms onto the baseline. */
private const val MorphEnterStart = 0.35f

/** The incoming character starts this fraction of an em low and settles onto the baseline. */
private const val MorphRise = 0.10f

/** The outgoing character lifts this fraction of an em while it fades. */
private const val MorphLift = 0.08f

/**
 * The local wave progress of the character at [index] in a text of [count] characters.
 * [phase] runs 0..1 across that text's own handover. Later characters start later, so the
 * change sweeps through the line instead of switching the whole label at once.
 */
internal fun eviloMorphWave(index: Int, count: Int, phase: Float): Float {
    if (count <= 1) return phase.coerceIn(0f, 1f)
    val position = index.toFloat() / (count - 1)
    return ((phase - position * MorphWave) / (1f - MorphWave)).coerceIn(0f, 1f)
}

/**
 * Maps the morph timeline to one label's own handover phase. The outgoing label retreats
 * first and the incoming label only starts near the end of the retreat, mirroring the
 * day/night icon: the old shape collapses before the new one blooms, so two differently
 * shaped words do not sit on top of each other at full strength.
 */
internal fun eviloMorphPhase(progress: Float, revealing: Boolean): Float {
    val time = if (revealing) progress else 1f - progress
    return if (revealing) {
        ((time - MorphEnterStart) / (1f - MorphEnterStart)).coerceIn(0f, 1f)
    } else {
        (time / MorphExitEnd).coerceIn(0f, 1f)
    }
}

/**
 * How far the title block settles when its subtitle line is empty. Half the empty line puts the
 * lone title exactly on the bar's centre line, since the bar centres the whole block.
 */
internal fun eviloTitleSettling(subtitlePresent: Boolean, slotHeight: Dp): Dp =
    if (subtitlePresent) 0.dp else slotHeight / 2f

/**
 * Replaces a title with a per-character wave: the outgoing characters fade and lift away in a
 * stagger while the incoming ones rise onto the baseline, so the label hands over the way
 * Telegram's day/night icon dissolves rather than crossfading two labels on top of each other.
 * Only the current value is exposed to accessibility; typography/color changes update in place.
 */
@Composable
internal fun EviloMorphText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    label: String = "text-morph",
    animate: Boolean = true,
) {
    val durationScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val motion = animate && LocalEviloPageActive.current && durationScale > 0f
    val renderStyle = style.copy(lineHeightStyle = LineHeightStyle(
        alignment = style.lineHeightStyle?.alignment ?: LineHeightStyle.Alignment.Proportional,
        trim = LineHeightStyle.Trim.None, mode = LineHeightStyle.Mode.Minimum))
    if (!motion) {
        Text(text, modifier, color = color, style = renderStyle, maxLines = maxLines, overflow = overflow)
        return
    }
    // The retention below follows Compose's Crossfade: every text that has not finished its
    // wave stays composed until the transition settles, then the intermediates are dropped.
    val transition = updateTransition(text, label)
    val visible = remember { mutableStateListOf(text) }
    val content = remember { mutableMapOf<String, @Composable () -> Unit>() }
    if (transition.currentState == transition.targetState) {
        if (visible.size != 1 || visible[0] != transition.targetState) {
            visible.removeAll { it != transition.targetState }
            content.clear()
        }
    }
    if (transition.targetState !in content) {
        if (transition.targetState !in visible) visible.add(transition.targetState)
        content.clear()
        visible.forEach { item ->
            content[item] = {
                val progress by transition.animateFloat(
                    transitionSpec = { EviloMotion.replacementSpec() }) {
                    if (it == item) 1f else 0f
                }
                val revealing = item == transition.targetState
                Text(
                    text = morphString(item, progress, revealing,
                        color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }),
                    modifier = Modifier,
                    color = color,
                    style = renderStyle,
                    maxLines = maxLines,
                    overflow = overflow,
                )
            }
        }
    }
    Box(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }) {
        visible.forEach { item -> key(item) { content[item]?.invoke() } }
    }
}

private fun morphString(text: String, progress: Float, revealing: Boolean, base: Color): AnnotatedString {
    if (text.isEmpty()) return AnnotatedString("")
    val phase = eviloMorphPhase(progress, revealing)
    if (revealing && phase >= 1f) return AnnotatedString(text)
    if (revealing && phase <= 0f || !revealing && phase >= 1f) return AnnotatedString("")
    return buildAnnotatedString {
        append(text)
        for (index in text.indices) {
            val local = eviloMorphWave(index, text.length, phase)
            val alpha = if (revealing) local else 1f - local
            val shift = if (revealing) -MorphRise * (1f - local) else MorphLift * local
            addStyle(SpanStyle(color = base.copy(alpha = base.alpha * alpha), baselineShift = BaselineShift(shift)),
                index, index + 1)
        }
    }
}

/**
 * The ordinary AppBar title block: a morphing title and an always-reserved subtitle line.
 * The subtitle fades and settles into its slot instead of appearing abruptly; the slot keeps
 * the bar's height fixed, and the block itself drifts onto the bar's centre line when the
 * subtitle is absent instead of jumping.
 */
@Composable
internal fun EviloAppBarTitle(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = MaterialTheme.typography.titleLarge,
    subtitleStyle: TextStyle = MaterialTheme.typography.bodySmall,
    titleLabel: String = "appbar-title",
    subtitleLabel: String = "appbar-subtitle",
) {
    // The exit animation must still draw the last subtitle after the caller cleared it.
    val retained = remember { mutableStateOf(subtitle) }
    SideEffect { if (subtitle != null && subtitle != retained.value) retained.value = subtitle }
    val density = LocalDensity.current
    val slotHeight = if (subtitleStyle.lineHeight.isSp) {
        with(density) { subtitleStyle.lineHeight.toDp() }
    } else 16.dp
    val settlingPx = with(density) { eviloTitleSettling(subtitlePresent = false, slotHeight = slotHeight).toPx() }
    val durationScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val motion = LocalEviloPageActive.current && durationScale > 0f
    // One subpixel graphicsLayer transition drives both the block's vertical settling and the
    // subtitle's opacity/drift, avoiding integer-pixel offset stepping and per-frame relayout.
    val subtitleProgress by animateFloatAsState(
        targetValue = if (subtitle != null) 1f else 0f,
        animationSpec = if (motion) EviloMotion.replacementSpec() else snap(),
        label = "$subtitleLabel-slot",
    )
    Column(modifier.graphicsLayer { translationY = (1f - subtitleProgress) * settlingPx }) {
        EviloMorphText(title, style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
            label = titleLabel)
        Box(Modifier.height(slotHeight).graphicsLayer {
            alpha = subtitleProgress
            translationY = (1f - subtitleProgress) * (settlingPx * 0.5f)
        }) {
            if (subtitle != null || subtitleProgress > 0f) {
                EviloAnimatedText(subtitle ?: retained.value.orEmpty(), style = subtitleStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, label = subtitleLabel,
                    animate = subtitle != null && subtitleProgress > 0.01f)
            }
        }
    }
}
