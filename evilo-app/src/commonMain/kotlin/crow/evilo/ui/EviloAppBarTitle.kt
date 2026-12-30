package crow.evilo.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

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

/** Pure horizontal slide distance for subtitle enter/exit (start-edge in, start-edge out). */
private val SubtitleSlideDistance = 12.dp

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
 * first and the incoming label only starts near the end of the retreat, so two differently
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
 * How far the title settles when its subtitle line is empty. Half the empty line puts the
 * lone title exactly on the bar's centre line, since the bar centres the whole block.
 */
internal fun eviloTitleSettling(subtitlePresent: Boolean, slotHeight: Dp): Dp =
    if (subtitlePresent) 0.dp else slotHeight / 2f

/**
 * Horizontal translation for the AppBar subtitle: enters from the logical start edge (left in LTR)
 * and exits symmetrically back to the logical start edge with zero vertical drift.
 */
internal fun eviloSubtitleSlideX(progress: Float, distancePx: Float, rtl: Boolean = false): Float {
    val remaining = 1f - progress.coerceIn(0f, 1f)
    if (remaining == 0f) return 0f
    val direction = if (rtl) 1f else -1f
    return direction * remaining * distancePx
}

/**
 * Replaces a title with a per-character wave: the outgoing characters fade and lift away in a
 * stagger while the incoming ones rise onto the baseline.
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
    wave: Boolean = true,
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
    // Preserve the title-specific roll, including the per-character handover on media pages.
    if (LocalEviloMotionSettings.current.text != crow.evilo.appearance.TextTransitionStyle.ROLL) {
        EviloAnimatedText(text, modifier, color = color, style = renderStyle, maxLines = maxLines, overflow = overflow, label = label)
        return
    }
    // Every text that has not finished its wave stays composed until the transition settles.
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
                if (!wave) {
                    // Keep tab titles laid out once. Only the layer changes on animation frames.
                    Text(item, color = color, style = renderStyle, maxLines = maxLines, overflow = overflow,
                        modifier = Modifier.graphicsLayer {
                            val phase = eviloMorphPhase(progress, revealing)
                            alpha = if (revealing) phase else 1f - phase
                            translationY = size.height * (if (revealing) MorphRise * (1f - phase) else -MorphLift * phase)
                        })
                } else Text(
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

/** Paint directly behind the title, never under the navigation or action slots. */
internal fun Modifier.eviloTitleAccent(accent: Color): Modifier = drawWithCache {
    val rtl = layoutDirection == LayoutDirection.Rtl
    val stroke = 4.dp.toPx().coerceAtMost(size.width)
    val height = minOf(size.height, 26.dp.toPx())
    val width = minOf(size.width, 144.dp.toPx()).coerceAtLeast(1f)
    val start = if (rtl) size.width else 0f
    val end = start + if (rtl) -width else width
    val tint = Brush.horizontalGradient(listOf(accent.copy(alpha = 0.13f), accent.copy(alpha = 0f)), start, end)
    onDrawBehind {
        val top = (size.height - height) / 2f
        drawRect(tint, Offset(minOf(start, end), top), Size(width, height))
        drawRoundRect(accent, Offset(if (rtl) size.width - stroke else 0f, top), Size(stroke, height),
            CornerRadius(stroke / 2f))
    }
}.padding(start = 14.dp)

/**
 * The ordinary AppBar title block: a morphing title and an always-reserved subtitle line.
 * The title centers vertically when alone without dragging the subtitle vertically; the subtitle
 * always enters from the start edge (left in LTR) and exits symmetrically back to the start edge,
 * keeping Settings sub-pages and catalog routes completely consistent with no diagonal drift.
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
    titleWave: Boolean = true,
) {
    // The exit animation must still draw the last subtitle after the caller cleared it.
    val retained = remember { mutableStateOf(subtitle) }
    SideEffect { if (subtitle != null && subtitle != retained.value) retained.value = subtitle }
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val slotHeight = if (subtitleStyle.lineHeight.isSp) {
        with(density) { subtitleStyle.lineHeight.toDp() }
    } else 16.dp
    val settlingPx = with(density) { eviloTitleSettling(subtitlePresent = false, slotHeight = slotHeight).toPx() }
    val slideDistancePx = with(density) { SubtitleSlideDistance.toPx() }
    val durationScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val motion = LocalEviloPageActive.current && durationScale > 0f
    val subtitleProgress by animateFloatAsState(
        targetValue = if (subtitle != null) 1f else 0f,
        animationSpec = if (motion) EviloMotion.replacementSpec() else snap(),
        label = "$subtitleLabel-slot",
    )
    val subtitleRenderStyle = subtitleStyle.copy(lineHeightStyle = LineHeightStyle(
        alignment = subtitleStyle.lineHeightStyle?.alignment ?: LineHeightStyle.Alignment.Proportional,
        trim = LineHeightStyle.Trim.None, mode = LineHeightStyle.Mode.Minimum))

    Column(modifier.eviloTitleAccent(MaterialTheme.colorScheme.primary)) {
        Box(Modifier.graphicsLayer { translationY = (1f - subtitleProgress) * settlingPx }) {
            EviloMorphText(title, style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                label = titleLabel, wave = titleWave)
        }
        Box(Modifier.height(slotHeight).graphicsLayer {
            alpha = subtitleProgress
            translationX = eviloSubtitleSlideX(subtitleProgress, slideDistancePx, rtl = rtl)
        }) {
            if (subtitle != null || subtitleProgress > 0f) {
                val activeSubtitle = subtitle ?: retained.value.orEmpty()
                val animateSwap = motion && subtitle != null && subtitleProgress > 0.01f
                if (!animateSwap) {
                    Text(
                        text = activeSubtitle,
                        style = subtitleRenderStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    val swapOffset = (if (rtl) 1 else -1) * slideDistancePx.roundToInt()
                    AnimatedContent(
                        targetState = activeSubtitle,
                        modifier = Modifier.clearAndSetSemantics { this.text = AnnotatedString(activeSubtitle) },
                        contentAlignment = Alignment.TopStart,
                        contentKey = { it },
                        label = subtitleLabel,
                        transitionSpec = {
                            (fadeIn(EviloMotion.replacementSpec()) +
                                slideInHorizontally(EviloMotion.replacementSpec()) { swapOffset } togetherWith
                                fadeOut(EviloMotion.replacementSpec()) +
                                slideOutHorizontally(EviloMotion.replacementSpec()) { swapOffset })
                                .using(SizeTransform(clip = false) { _, _ -> EviloMotion.replacementSpec() })
                        },
                    ) { displayed ->
                        Text(
                            text = displayed,
                            modifier = Modifier.clearAndSetSemantics {},
                            style = subtitleRenderStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
