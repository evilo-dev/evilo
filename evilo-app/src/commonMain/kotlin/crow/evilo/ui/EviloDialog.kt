package crow.evilo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.dialog_close
import org.jetbrains.compose.resources.stringResource

internal enum class EviloDialogTone { PRIMARY, DANGER }

private val DialogStandardWidth = 460.dp
private val DialogWideWidth = 640.dp
private val DialogLargeWidth = 780.dp

/**
 * Shared dialog matching the Wasmline reference: blurred-style scrim, 28dp panel,
 * tinted icon tile, 16sp title with a close action, scrollable secondary body text,
 * and a divided footer with pill actions.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EviloDialog(
    onDismissRequest: () -> Unit,
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tone: EviloDialogTone = EviloDialogTone.PRIMARY,
    dismissEnabled: Boolean = true,
    showClose: Boolean = true,
    wide: Boolean = false,
    large: Boolean = false,
    actions: (@Composable FlowRowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val maxWidth = when {
        large -> DialogLargeWidth
        wide -> DialogWideWidth
        else -> DialogStandardWidth
    }
    val scrim = colors.scrim.copy(alpha = if (dark) 0.58f else 0.42f)
    val closeLabel = stringResource(Res.string.dialog_close)
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, EviloMotion.componentSpec()) }
    val density = LocalDensity.current
    val enterOffset = with(density) { 8.dp.toPx() }
    BasicAlertDialog(
        onDismissRequest = { if (dismissEnabled) onDismissRequest() },
        modifier = modifier,
        properties = DialogProperties(
            dismissOnBackPress = dismissEnabled,
            dismissOnClickOutside = dismissEnabled,
            usePlatformDefaultWidth = false,
        ),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val panelMaxHeight = maxHeight - 40.dp
            Box(
                modifier = Modifier.fillMaxSize().background(scrim)
                    .pointerInput(dismissEnabled) {
                        if (dismissEnabled) detectTapGestures { onDismissRequest() }
                    },
                contentAlignment = Alignment.Center,
            ) {
                EviloDialogPanel(
                    maxWidth = maxWidth,
                    maxHeight = panelMaxHeight,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp)
                        // Consume panel taps without adding button semantics so children stay independently accessible.
                        .pointerInput(Unit) { detectTapGestures { } }
                        .graphicsLayer {
                            val value = progress.value
                            alpha = value
                            translationY = (1f - value) * enterOffset
                            val scale = 0.96f + 0.04f * value
                            scaleX = scale
                            scaleY = scale
                        },
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val iconContainer = if (tone == EviloDialogTone.DANGER) colors.errorContainer else colors.primaryContainer
                            val iconContent = if (tone == EviloDialogTone.DANGER) colors.onErrorContainer else colors.onPrimaryContainer
                            Surface(modifier = Modifier.size(34.dp), shape = MaterialTheme.shapes.small,
                                color = iconContainer, contentColor = iconContent) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(icon, null, Modifier.size(18.dp))
                                }
                            }
                            EviloAnimatedText(
                                title,
                                modifier = Modifier.weight(1f).semantics { heading() },
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (showClose) IconButton(
                                onClick = { if (dismissEnabled) onDismissRequest() },
                                enabled = dismissEnabled,
                                modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
                            ) {
                                Icon(EviloIcons.Close, closeLabel, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                            }
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                                .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                                content()
                            }
                        }
                        if (actions != null) {
                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                content = actions,
                            )
                        }
                    }
                }
            }
        }

    }
}

@Composable
private fun EviloDialogPanel(
    maxWidth: Dp,
    maxHeight: Dp,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.widthIn(max = maxWidth).fillMaxWidth().heightIn(max = maxHeight),
        shape = RoundedCornerShape(28.dp),
        color = colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.75f)),
        shadowElevation = 24.dp,
        tonalElevation = 0.dp,
        content = content,
    )
}

@Composable
internal fun EviloDialogButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    danger: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val padding = PaddingValues(horizontal = EviloSpacing.Large)
    val buttonModifier = modifier.heightIn(min = EviloLayout.MinimumTouchTarget)
    if (primary) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = buttonModifier,
            shape = CircleShape,
            contentPadding = padding,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (danger) colors.errorContainer else colors.primary,
                contentColor = if (danger) colors.onErrorContainer else colors.onPrimary,
            ),
        ) { DialogActionText(text) }
    } else {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            modifier = buttonModifier,
            shape = CircleShape,
            contentPadding = padding,
            border = BorderStroke(1.dp, colors.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
        ) { DialogActionText(text) }
    }
}

@Composable
private fun DialogActionText(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
}
