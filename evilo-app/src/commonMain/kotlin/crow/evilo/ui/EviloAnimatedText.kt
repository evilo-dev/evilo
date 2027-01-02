package crow.evilo.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/**
 * Replaces a value within one text slot, not the surrounding surface or padding.
 * Keep [identity] stable for updates; changing it paints a new item's text immediately.
 * Equal values and the first composition do not animate. Typography/color changes
 * update in place. Only the current value is exposed to accessibility/layout callbacks.
 */
@Composable
internal fun EviloAnimatedText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    label: String = "text-replacement",
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    softWrap: Boolean = true,
    minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    identity: Any? = Unit,
    animate: Boolean = true,
    autoSize: TextAutoSize? = null,
) {
    EviloAnimatedText(
        text = AnnotatedString(displayText(text)), modifier = modifier, color = color, style = style,
        textAlign = textAlign, maxLines = maxLines, overflow = overflow, label = label,
        fontSize = fontSize, fontStyle = fontStyle, fontWeight = fontWeight,
        fontFamily = fontFamily, letterSpacing = letterSpacing, textDecoration = textDecoration,
        lineHeight = lineHeight, softWrap = softWrap, minLines = minLines,
        onTextLayout = onTextLayout, identity = identity, animate = animate, autoSize = autoSize,
    )
}

/** Annotated text and inline content retain the same layout parameters as Material Text. */
@Composable
internal fun EviloAnimatedText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    label: String = "text-replacement",
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    softWrap: Boolean = true,
    minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    identity: Any? = Unit,
    animate: Boolean = true,
    autoSize: TextAutoSize? = null,
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
) {
    val durationScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val styleChoice = LocalEviloMotionSettings.current.text
    val motion = animate && LocalEviloPageActive.current && durationScale > 0f && styleChoice != crow.evilo.appearance.TextTransitionStyle.NONE
    val distance = with(LocalDensity.current) { 4.dp.roundToPx() }
    key(identity) {
        var currentLayout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
        val render: @Composable (AnnotatedString, Modifier) -> Unit = { displayed, textModifier ->
            Text(
                text = displayed, modifier = textModifier, color = color, autoSize = autoSize, fontSize = fontSize,
                fontStyle = fontStyle, fontWeight = fontWeight, fontFamily = fontFamily,
                letterSpacing = letterSpacing, textDecoration = textDecoration,
                textAlign = textAlign, lineHeight = lineHeight, overflow = overflow,
                softWrap = softWrap, maxLines = maxLines, minLines = minLines,
                inlineContent = inlineContent,
                onTextLayout = { if (displayed == text) { currentLayout = it; onTextLayout(it) } },
                // Retain first/last-line leading and let downloaded/fallback metrics enlarge a line.
                style = style.copy(lineHeightStyle = LineHeightStyle(
                    alignment = style.lineHeightStyle?.alignment ?: LineHeightStyle.Alignment.Proportional,
                    trim = LineHeightStyle.Trim.None, mode = LineHeightStyle.Mode.Minimum)),
            )
        }
        if (!motion) {
            // Removing the transition also drops retained outgoing values when motion is disabled.
            render(text, modifier)
        } else {
            AnimatedContent(
                targetState = text,
                // A 4dp slide outside the measured text box must not cut off descenders.
                modifier = modifier.clearAndSetSemantics {
                    this.text = text
                    getTextLayoutResult { results ->
                        currentLayout?.takeIf { it.layoutInput.text == text }?.let { results.add(it); true } ?: false
                    }
                },
                contentAlignment = Alignment.TopStart,
                contentKey = { it },
                label = label,
                transitionSpec = {
                    eviloTextTransform(styleChoice, distance)
                        .using(SizeTransform(clip = false) { _, _ -> EviloMotion.replacementSpec() })
                },
            ) { displayed ->
                render(displayed, eviloTextLayer(styleChoice).clearAndSetSemantics {})
            }
        }
    }
}

/**
 * Frequently updated values (download progress) replace only the characters that differ.
 * The unchanged label and digits are never part of a transition, so the line stays readable.
 */
@Composable
internal fun EviloChangingText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
) {
    val durationScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val styleChoice = LocalEviloMotionSettings.current.text
    if (!LocalEviloPageActive.current || durationScale <= 0f || styleChoice == crow.evilo.appearance.TextTransitionStyle.NONE) {
        Text(text, modifier, color = color, style = style, maxLines = 1, softWrap = false)
        return
    }
    val distance = with(LocalDensity.current) { 4.dp.roundToPx() }
    androidx.compose.foundation.layout.Row(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }) {
        text.forEachIndexed { index, character ->
            key(index) {
                AnimatedContent(
                    targetState = character,
                    contentAlignment = Alignment.TopStart,
                    label = "character-replacement",
                    transitionSpec = {
                        eviloTextTransform(styleChoice, distance)
                            .using(SizeTransform(clip = false) { _, _ -> EviloMotion.replacementSpec() })
                    },
                ) { displayed ->
                    Text(displayed.toString(), modifier = eviloTextLayer(styleChoice), color = color, style = style,
                        maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
