package crow.evilo.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal enum class EviloButtonTone { PRIMARY, TONAL, FILLED, OUTLINED, TEXT, DANGER, ACCENT }
internal enum class EviloIconButtonStyle { OUTLINED, PLAIN, FILLED, INSET }

/** Borderless controls sit one light or dark surface above the page. */
@Composable
internal fun eviloControlFill(): Color = with(MaterialTheme.colorScheme) {
    if (LocalEviloDarkTheme.current) surfaceContainer else surface
}
internal enum class EviloButtonSize { STANDARD, COMPACT, TOOLBAR, FLOATING }
internal val StandardButtonHorizontalPadding = 18.dp

/** Shared action with stable hit geometry, a restrained shape, and in-place state feedback. */
@Composable
internal fun EviloButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    tone: EviloButtonTone = EviloButtonTone.OUTLINED,
    size: EviloButtonSize = EviloButtonSize.STANDARD,
    iconRotationDegrees: Float = 0f,
    maxLines: Int = 1,
    contentDescription: String? = null,
    iconOnly: Boolean = false,
) {
    require(!iconOnly || icon != null && (contentDescription ?: label).isNotBlank())
    val description = contentDescription ?: label.takeIf { iconOnly }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(if (enabled && pressed) 0.97f else 1f, EviloMotion.componentSpec(), label = "button-press")
    val colors = MaterialTheme.colorScheme
    val dark = LocalEviloDarkTheme.current
    val containerTarget = when (tone) {
        EviloButtonTone.PRIMARY -> colors.primary
        EviloButtonTone.ACCENT -> colors.primaryContainer
        EviloButtonTone.TONAL -> colors.secondaryContainer
        EviloButtonTone.FILLED -> eviloControlFill()
        EviloButtonTone.OUTLINED -> if (dark) colors.surfaceContainerLow else colors.surface
        EviloButtonTone.TEXT -> Color.Transparent
        EviloButtonTone.DANGER -> colors.errorContainer
    }
    val contentTarget = when (tone) {
        EviloButtonTone.PRIMARY -> colors.onPrimary
        EviloButtonTone.ACCENT -> colors.onPrimaryContainer
        EviloButtonTone.TONAL -> colors.onSecondaryContainer
        EviloButtonTone.OUTLINED, EviloButtonTone.FILLED -> colors.onSurface
        EviloButtonTone.TEXT -> colors.primary
        EviloButtonTone.DANGER -> colors.onErrorContainer
    }
    val borderTarget = when (tone) {
        EviloButtonTone.OUTLINED -> colors.outlineVariant
        EviloButtonTone.ACCENT -> colors.primary.copy(alpha = 0.35f)
        EviloButtonTone.DANGER -> colors.error.copy(alpha = 0.22f)
        else -> Color.Transparent
    }
    val container by animateColorAsState(containerTarget, EviloMotion.componentSpec(), label = "evilo-button-bg")
    val content by animateColorAsState(contentTarget, EviloMotion.componentSpec(), label = "evilo-button-fg")
    val border by animateColorAsState(borderTarget, EviloMotion.componentSpec(), label = "evilo-button-border")
    val height = when (size) {
        EviloButtonSize.COMPACT, EviloButtonSize.TOOLBAR -> EviloLayout.CompactActionHeight
        EviloButtonSize.STANDARD -> EviloLayout.MinimumTouchTarget
        EviloButtonSize.FLOATING -> EviloLayout.FloatingActionHeight
    }
    val horizontalPadding = if (iconOnly) 0.dp else when (size) {
        EviloButtonSize.COMPACT -> if (tone == EviloButtonTone.TEXT) EviloSpacing.Small else EviloSpacing.Medium
        EviloButtonSize.TOOLBAR -> EviloSpacing.Small
        EviloButtonSize.STANDARD -> StandardButtonHorizontalPadding
        EviloButtonSize.FLOATING -> if (icon == null) EviloSpacing.Medium else EviloSpacing.Large
    }
    val gap = when (size) {
        EviloButtonSize.TOOLBAR -> EviloSpacing.ExtraSmall
        EviloButtonSize.COMPACT -> 6.dp
        else -> EviloSpacing.Small
    }
    val labelStyle = if (size == EviloButtonSize.COMPACT || size == EviloButtonSize.TOOLBAR) MaterialTheme.typography.labelMedium
        else MaterialTheme.typography.labelLarge
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .then(if (iconOnly) Modifier.size(maxOf(height, EviloLayout.MinimumTouchTarget)) else Modifier.heightIn(min = height))
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f; scaleX = pressScale; scaleY = pressScale }
            .semantics { role = Role.Button; if (description != null) this.contentDescription = description },
        shape = when (size) {
            EviloButtonSize.COMPACT, EviloButtonSize.TOOLBAR -> MaterialTheme.shapes.small
            EviloButtonSize.STANDARD -> MaterialTheme.shapes.medium
            EviloButtonSize.FLOATING -> CircleShape
        },
        interactionSource = interaction,
        color = container,
        contentColor = content,
        border = if (tone == EviloButtonTone.OUTLINED || tone == EviloButtonTone.DANGER || tone == EviloButtonTone.ACCENT) {
            BorderStroke(EviloLayout.BorderWidth, border)
        } else null,
        shadowElevation = when {
            // The shared detail toolbar owns the perimeter, including through width changes.
            size == EviloButtonSize.FLOATING -> EviloElevation.Flat
            tone == EviloButtonTone.PRIMARY -> 1.dp
            else -> 0.dp
        },
    ) {
        Row(
            modifier = Modifier.heightIn(min = height).animateContentSize(EviloMotion.componentSpec()).padding(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                EviloAnimatedIcon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier
                        .size(if (iconOnly) EviloLayout.IconSize else EviloLayout.InlineIconSize)
                        .graphicsLayer { rotationZ = iconRotationDegrees },
                )
                if (!iconOnly) Spacer(Modifier.width(gap))
            }
            if (!iconOnly) EviloAnimatedText(label, style = labelStyle, maxLines = maxLines, softWrap = maxLines > 1,
                overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Shared 48dp circular icon action for toolbars and compact controls. */
@Composable
internal fun EviloIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: EviloIconButtonStyle = EviloIconButtonStyle.OUTLINED,
    selected: Boolean = false,
    iconRotationDegrees: Float = 0f,
) {
    val rotation by animateFloatAsState(iconRotationDegrees, EviloMotion.iconSpec(), label = "tool-rotation")
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .size(EviloLayout.MinimumTouchTarget)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .semantics { role = Role.Button; this.contentDescription = contentDescription },
        shape = if (style == EviloIconButtonStyle.PLAIN) CircleShape else MaterialTheme.shapes.small,
        color = when {
            selected -> colors.primaryContainer
            style == EviloIconButtonStyle.OUTLINED -> colors.surfaceContainerLow
            style == EviloIconButtonStyle.FILLED -> eviloControlFill()
            else -> Color.Transparent
        },
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        border = if (style == EviloIconButtonStyle.OUTLINED) BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant) else null,
        shadowElevation = 0.dp,
    ) {
        Box(Modifier.size(EviloLayout.MinimumTouchTarget), contentAlignment = Alignment.Center) {
            if (style == EviloIconButtonStyle.INSET && !selected) {
                Box(Modifier.size(36.dp).background(colors.secondary.copy(alpha = .11f), MaterialTheme.shapes.extraSmall))
            }
            EviloAnimatedIcon(icon, null, modifier = Modifier.size(EviloLayout.IconSize)
                .graphicsLayer { rotationZ = rotation })
        }
    }
}
