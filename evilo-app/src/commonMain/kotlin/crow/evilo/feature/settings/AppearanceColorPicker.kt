package crow.evilo.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.CustomThemeColors
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.themeForeground
import crow.evilo.ui.eviloStringResource as stringResource
import kotlin.math.roundToInt

@Composable
internal fun AppearanceCustomColorsEditor(
    settings: AppearanceSettings,
    savedColors: CustomThemeColors,
    enabled: Boolean,
    canApply: Boolean,
    onColorChange: (Int, Int) -> Unit,
    onReset: () -> Unit,
    onApply: (Offset?) -> Unit,
) {
    var slot by rememberSaveable { mutableStateOf(0) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var origin by remember { mutableStateOf<Offset?>(null) }
    val colors = settings.customColors
    val values = listOf(colors.primary, colors.secondary, colors.tertiary)
    val labels = listOf(stringResource(Res.string.appearance_primary), stringResource(Res.string.appearance_secondary),
        stringResource(Res.string.appearance_tertiary))
    Column(Modifier.fillMaxWidth().animateContentSize(EviloMotion.componentSpec()).padding(EviloSpacing.Large),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
        Text(stringResource(Res.string.appearance_custom_hint), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            Text(stringResource(Res.string.appearance_live_preview), style = MaterialTheme.typography.labelLarge)
            AppearanceThemePreview(settings, Modifier.width(160.dp))
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            values.forEachIndexed { index, color ->
                val selected = slot == index
                val containerColor by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    EviloMotion.componentSpec(), label = "custom-slot-container-$index",
                )
                val borderColor by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    EviloMotion.componentSpec(), label = "custom-slot-border-$index",
                )
                val labelColor by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    EviloMotion.componentSpec(), label = "custom-slot-label-$index",
                )
                Surface(
                    modifier = Modifier.weight(1f).selectable(selected, enabled = enabled, role = Role.RadioButton,
                        onClick = { slot = index; editing = true }),
                    shape = MaterialTheme.shapes.medium,
                    color = containerColor,
                    border = BorderStroke(EviloLayout.BorderWidth, borderColor),
                ) {
                    Column(Modifier.padding(EviloSpacing.Small), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                        val swatch = Color(0xFF000000L or color.toLong())
                        Surface(shape = CircleShape, color = swatch,
                            border = BorderStroke(EviloLayout.BorderWidth, MaterialTheme.colorScheme.outline)) {
                            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = selected,
                                    enter = fadeIn(EviloMotion.componentSpec()) + scaleIn(EviloMotion.componentSpec(), initialScale = 0.72f),
                                    exit = fadeOut(EviloMotion.exitSpec()) + scaleOut(EviloMotion.exitSpec(), targetScale = 0.72f),
                                ) {
                                    Icon(EviloIcons.Check, null, Modifier.size(18.dp), tint = themeForeground(swatch))
                                }
                            }
                        }
                        Text(labels[index], style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                            minLines = 2, color = labelColor)
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = editing,
            enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
            exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                EviloAnimatedText(stringResource(Res.string.appearance_editing_color, labels[slot]), style = MaterialTheme.typography.titleSmall)
                key(slot) { AppearanceHsvPicker(values[slot], enabled) { onColorChange(slot, it) } }
            }
        }
        AnimatedVisibility(
            visible = !editing,
            enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
            exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
        ) {
            TextButton(
                onClick = { editing = true },
                enabled = enabled,
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.Palette, null, Modifier.size(EviloLayout.InlineIconSize))
                Text(stringResource(Res.string.appearance_edit_colors), Modifier.padding(start = EviloSpacing.Small))
            }
        }
        Button(
            modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget)
                .onGloballyPositioned { origin = it.boundsInRoot().center },
            onClick = { onApply(origin) },
            enabled = enabled && canApply,
        ) {
            Icon(EviloIcons.Check, null, Modifier.size(EviloLayout.InlineIconSize))
            Text(stringResource(Res.string.appearance_apply_custom), Modifier.padding(start = EviloSpacing.Small))
        }
        AnimatedVisibility(
            visible = editing || colors != savedColors,
            enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
            exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
        ) {
            TextButton(
                onClick = { onReset(); editing = false },
                enabled = enabled,
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            ) {
                Icon(EviloIcons.Close, null, Modifier.size(EviloLayout.InlineIconSize))
                Text(stringResource(Res.string.home_cancel), Modifier.padding(start = EviloSpacing.Small))
            }
        }
    }
}

@Composable
internal fun AppearanceHsvPicker(rgb: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    // Retain hue while saturation or brightness is zero; RGB alone loses that information.
    var hsv by remember { mutableStateOf(appearanceRgbToHsv(rgb)) }
    var emittedRgb by remember { mutableStateOf(rgb) }
    val current = if (emittedRgb == rgb) hsv else appearanceRgbToHsv(rgb)
    fun update(next: AppearanceHsv) {
        hsv = next
        emittedRgb = next.rgb()
        onChange(emittedRgb)
    }
    val hue = stringResource(Res.string.appearance_hue)
    val saturation = stringResource(Res.string.appearance_saturation)
    val brightness = stringResource(Res.string.appearance_brightness)
    AppearanceColorSlider(hue, current.hue, 0f..360f,
        stringResource(Res.string.appearance_degrees, current.hue.roundToInt()),
        (0..6).map { Color.hsv(it * 60f, 1f, 1f) }, enabled) { update(current.copy(hue = it)) }
    AppearanceColorSlider(saturation, current.saturation * 100f, 0f..100f,
        stringResource(Res.string.appearance_percent, (current.saturation * 100).roundToInt()),
        listOf(Color.hsv(current.hue, 0f, current.value), Color.hsv(current.hue, 1f, current.value)), enabled) {
        update(current.copy(saturation = it / 100f))
    }
    AppearanceColorSlider(brightness, current.value * 100f, 0f..100f,
        stringResource(Res.string.appearance_percent, (current.value * 100).roundToInt()),
        listOf(Color.Black, Color.hsv(current.hue, current.saturation, 1f)), enabled) { update(current.copy(value = it / 100f)) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceColorSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    description: String,
    gradient: List<Color>,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val dragged by interactionSource.collectIsDraggedAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val active = dragged || pressed
    val colors = MaterialTheme.colorScheme
    val badgeBg by animateColorAsState(
        if (active) colors.primaryContainer else colors.surfaceContainerHigh,
        EviloMotion.componentSpec(),
        label = "color-slider-badge-bg",
    )
    val badgeFg by animateColorAsState(
        if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
        EviloMotion.componentSpec(),
        label = "color-slider-badge-fg",
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Surface(shape = CircleShape, color = badgeBg, contentColor = badgeFg) {
            EviloAnimatedText(
                description,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelMedium,
                color = badgeFg,
            )
        }
    }
    val thumbWidth by animateDpAsState(if (active) 2.5.dp else 4.dp, EviloMotion.componentSpec(), label = "color-slider-thumb-w")
    val thumbHeight by animateDpAsState(if (active) 38.dp else 32.dp, EviloMotion.componentSpec(), label = "color-slider-thumb-h")
    val outlineVariant = colors.outlineVariant
    val thumbColor = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.38f)
    val thumbBorder = colors.surface
    val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
    val fraction = ((value - range.start) / span).coerceIn(0f, 1f)

    Slider(
        value = value,
        onValueChange = onChange,
        valueRange = range,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = Modifier.fillMaxWidth().height(EviloLayout.MinimumTouchTarget)
            .semantics { contentDescription = label; stateDescription = description },
        thumb = {
            Box(Modifier.size(width = 20.dp, height = 40.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(width = thumbWidth, height = thumbHeight)
                        .background(thumbColor, CircleShape)
                        .border(1.dp, thumbBorder.copy(alpha = 0.7f), CircleShape),
                )
            }
        },
        track = {
            Box(
                Modifier.fillMaxWidth().height(20.dp).drawWithCache {
                    val trackHeight = size.height
                    val outerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                    val innerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    val gapHalf = 6.dp.toPx()
                    val strokePx = 1.dp.toPx()
                    val brush = Brush.horizontalGradient(gradient, startX = 0f, endX = size.width)
                    val alpha = if (enabled) 1f else 0.38f
                    onDrawBehind {
                        val thumbX = (size.width * fraction).coerceIn(0f, size.width)
                        val leftEnd = (thumbX - gapHalf).coerceAtLeast(0f)
                        val rightStart = (thumbX + gapHalf).coerceAtMost(size.width)
                        if (leftEnd > 1f) {
                            val leftPath = Path().apply {
                                addRoundRect(
                                    RoundRect(
                                        rect = Rect(Offset.Zero, Size(leftEnd, trackHeight)),
                                        topLeft = outerRadius,
                                        bottomLeft = outerRadius,
                                        topRight = innerRadius,
                                        bottomRight = innerRadius,
                                    ),
                                )
                            }
                            clipPath(leftPath) {
                                drawRect(brush = brush, alpha = alpha)
                            }
                            drawPath(leftPath, color = outlineVariant.copy(alpha = 0.7f * alpha), style = Stroke(strokePx))
                        }
                        if (size.width - rightStart > 1f) {
                            val rightPath = Path().apply {
                                addRoundRect(
                                    RoundRect(
                                        rect = Rect(Offset(rightStart, 0f), Size(size.width - rightStart, trackHeight)),
                                        topLeft = innerRadius,
                                        bottomLeft = innerRadius,
                                        topRight = outerRadius,
                                        bottomRight = outerRadius,
                                    ),
                                )
                            }
                            clipPath(rightPath) {
                                drawRect(brush = brush, alpha = alpha)
                            }
                            drawPath(rightPath, color = outlineVariant.copy(alpha = 0.7f * alpha), style = Stroke(strokePx))
                        }
                    }
                },
            )
        },
    )
}

internal data class AppearanceHsv(val hue: Float, val saturation: Float, val value: Float) {
    fun rgb(): Int = Color.hsv(hue.coerceIn(0f, 360f), saturation.coerceIn(0f, 1f), value.coerceIn(0f, 1f)).toArgb() and 0xFFFFFF
}

internal fun appearanceRgbToHsv(rgb: Int): AppearanceHsv {
    val red = ((rgb shr 16) and 0xFF) / 255f
    val green = ((rgb shr 8) and 0xFF) / 255f
    val blue = (rgb and 0xFF) / 255f
    val maximum = maxOf(red, green, blue)
    val minimum = minOf(red, green, blue)
    val delta = maximum - minimum
    val hue = when {
        delta == 0f -> 0f
        maximum == red -> 60f * (((green - blue) / delta) % 6f)
        maximum == green -> 60f * ((blue - red) / delta + 2f)
        else -> 60f * ((red - green) / delta + 4f)
    }
    return AppearanceHsv(if (hue < 0f) hue + 360f else hue, if (maximum == 0f) 0f else delta / maximum, maximum)
}
