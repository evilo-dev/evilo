package crow.evilo.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.BorderStroke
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

internal enum class EviloButtonTone { PRIMARY, TONAL, OUTLINED, TEXT, DANGER }
internal enum class EviloButtonSize { STANDARD, COMPACT }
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
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(if (enabled && pressed) 0.97f else 1f, EviloMotion.componentSpec(), label = "button-press")
    val colors = MaterialTheme.colorScheme
    val dark = LocalEviloDarkTheme.current
    val containerTarget = when (tone) {
        EviloButtonTone.PRIMARY -> colors.primary
        EviloButtonTone.TONAL -> colors.secondaryContainer
        EviloButtonTone.OUTLINED -> if (dark) colors.surfaceContainerLow else colors.surface
        EviloButtonTone.TEXT -> Color.Transparent
        EviloButtonTone.DANGER -> colors.errorContainer
    }
    val contentTarget = when (tone) {
        EviloButtonTone.PRIMARY -> colors.onPrimary
        EviloButtonTone.TONAL -> colors.onSecondaryContainer
        EviloButtonTone.OUTLINED -> colors.onSurface
        EviloButtonTone.TEXT -> colors.primary
        EviloButtonTone.DANGER -> colors.onErrorContainer
    }
    val borderTarget = when (tone) {
        EviloButtonTone.OUTLINED -> colors.outlineVariant
        EviloButtonTone.DANGER -> colors.error.copy(alpha = 0.22f)
        else -> Color.Transparent
    }
    val container by animateColorAsState(containerTarget, EviloMotion.componentSpec(), label = "evilo-button-bg")
    val content by animateColorAsState(contentTarget, EviloMotion.componentSpec(), label = "evilo-button-fg")
    val border by animateColorAsState(borderTarget, EviloMotion.componentSpec(), label = "evilo-button-border")
    val height = if (size == EviloButtonSize.COMPACT) EviloLayout.CompactActionHeight else EviloLayout.MinimumTouchTarget
    val horizontalPadding = if (size == EviloButtonSize.COMPACT) EviloSpacing.Large else StandardButtonHorizontalPadding
    val gap = if (size == EviloButtonSize.COMPACT) 6.dp else EviloSpacing.Small
    val labelStyle = if (size == EviloButtonSize.COMPACT) MaterialTheme.typography.labelMedium
        else MaterialTheme.typography.labelLarge
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = height)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f; scaleX = pressScale; scaleY = pressScale }
            .semantics { role = Role.Button; if (contentDescription != null) this.contentDescription = contentDescription },
        shape = if (size == EviloButtonSize.COMPACT) MaterialTheme.shapes.small else MaterialTheme.shapes.medium,
        interactionSource = interaction,
        color = container,
        contentColor = content,
        border = if (tone == EviloButtonTone.OUTLINED || tone == EviloButtonTone.DANGER) {
            BorderStroke(EviloLayout.BorderWidth, border)
        } else null,
        shadowElevation = if (tone == EviloButtonTone.PRIMARY) 1.dp else 0.dp,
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
                        .size(EviloLayout.InlineIconSize)
                        .graphicsLayer { rotationZ = iconRotationDegrees },
                )
                Spacer(Modifier.width(gap))
            }
            EviloAnimatedText(label, style = labelStyle, maxLines = maxLines, softWrap = maxLines > 1,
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
    tonal: Boolean = true,
    selected: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .size(EviloLayout.MinimumTouchTarget)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .semantics { role = Role.Button },
        shape = if (tonal) MaterialTheme.shapes.small else CircleShape,
        color = if (selected) colors.primaryContainer else if (tonal) colors.surfaceContainerLow else Color.Transparent,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        border = if (tonal) BorderStroke(EviloLayout.BorderWidth, colors.outlineVariant) else null,
        shadowElevation = 0.dp,
    ) {
        Box(Modifier.size(EviloLayout.MinimumTouchTarget), contentAlignment = Alignment.Center) {
            EviloAnimatedIcon(icon, contentDescription, modifier = Modifier.size(EviloLayout.IconSize))
        }
    }
}
