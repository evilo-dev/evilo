package crow.evilo.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import crow.evilo.app.resources.*
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.ThemePreset
import crow.evilo.feature.browse.homeDestinationIcon
import crow.evilo.feature.browse.homeNavigation
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloRadius
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloColorScheme
import crow.evilo.ui.eviloNavigationGlass
import crow.evilo.ui.eviloNavigationSelection
import crow.evilo.ui.platformDynamicColorScheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AppearanceThemeCard(
    settings: AppearanceSettings,
    title: String,
    selected: Boolean,
    enabled: Boolean,
    onSelect: (Offset?) -> Unit,
    modifier: Modifier = Modifier.width(160.dp),
    onViewAll: (() -> Unit)? = null,
    viewAllVisible: Boolean = onViewAll != null,
    viewAllEnabled: Boolean = enabled,
    focused: Boolean = selected,
    focusFraction: Float? = null,
    opacity: Float? = null,
    elevation: Dp = 0.dp,
) {
    var origin by remember { mutableStateOf<Offset?>(null) }
    val selectionAlpha by animateFloatAsState(if (focused) 1f else 0.6f,
        EviloMotion.componentSpec(), label = "theme-focus-alpha")
    val outlineWidth by animateFloatAsState(if (focused) 3f else EviloLayout.BorderWidth.value,
        EviloMotion.componentSpec(), label = "theme-focus-outline-width")
    val outlineColor by animateColorAsState(
        if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        EviloMotion.componentSpec(), label = "theme-focus-outline-color")
    // Pager motion supplies its fraction directly; a second tween would lag behind a drag.
    val focus = focusFraction?.coerceIn(0f, 1f)
    val visibleOutlineWidth = focus?.let { EviloLayout.BorderWidth.value + (3f - EviloLayout.BorderWidth.value) * it } ?: outlineWidth
    val visibleOutlineColor = focus?.let { lerp(MaterialTheme.colorScheme.outlineVariant, MaterialTheme.colorScheme.primary, it) } ?: outlineColor
    val appliedState = stringResource(Res.string.appearance_theme_applied)
    Column(
        modifier = modifier.graphicsLayer { alpha = opacity ?: selectionAlpha },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
    ) {
        val cardShape = MaterialTheme.shapes.large
        Box(Modifier.fillMaxWidth().graphicsLayer {
            shape = cardShape
            shadowElevation = elevation.toPx()
        }.border(BorderStroke(visibleOutlineWidth.dp, visibleOutlineColor), cardShape).clip(cardShape)) {
            Surface(
                modifier = Modifier.fillMaxWidth().onGloballyPositioned { origin = it.boundsInRoot().center }
                    .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(origin) })
                    .semantics { contentDescription = title },
                shape = cardShape,
            ) {
                Box(Modifier.padding(4.dp)) {
                    AppearanceThemePreview(settings, Modifier.fillMaxWidth())
                    if (selected) Surface(
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Icon(EviloIcons.Check, appliedState, Modifier.padding(4.dp).size(18.dp))
                    }
                }
            }
            AppearanceViewAllAction(
                visible = viewAllVisible && onViewAll != null,
                enabled = enabled && viewAllEnabled && viewAllVisible,
                modifier = Modifier.align(Alignment.BottomEnd),
                onClick = { onViewAll?.invoke() },
            )
        }
        Text(title, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = focus?.let { lerp(MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.primary, it) }
                ?: if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Keep AnimatedVisibility outside layout receivers so it uses the ordinary overload. */
@Composable
private fun AppearanceViewAllAction(visible: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    AnimatedVisibility(visible = visible, modifier = modifier,
        enter = fadeIn(EviloMotion.componentSpec()), exit = fadeOut(EviloMotion.exitSpec())) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(EviloLayout.MinimumTouchTarget),
            shape = RoundedCornerShape(topStart = EviloRadius.Large, topEnd = 0.dp,
                bottomEnd = EviloRadius.Large, bottomStart = 0.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(EviloLayout.BorderWidth, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(EviloIcons.Fullscreen, stringResource(Res.string.settings_plan_theme_sheet_title), Modifier.size(22.dp))
            }
        }
    }
}

@Composable
internal fun AppearanceThemePreview(settings: AppearanceSettings, modifier: Modifier = Modifier) {
    val dark = settings.usesDarkTheme(isSystemInDarkTheme())
    val dynamic = if (settings.preset == ThemePreset.DYNAMIC) platformDynamicColorScheme(dark) else null
    val colors = remember(dark, settings, dynamic) { dynamic ?: eviloColorScheme(dark, settings) }
    MaterialTheme(colorScheme = colors) {
        Surface(modifier.clearAndSetSemantics {}, shape = MaterialTheme.shapes.medium, color = colors.background) {
            Column(Modifier.height(224.dp)) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.home_browse), Modifier.weight(1f),
                        color = colors.onSurface, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
                    Icon(EviloIcons.Search, null, Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                }
                Surface(Modifier.padding(horizontal = 8.dp), shape = CircleShape, color = colors.surfaceContainerHigh) {
                    Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(EviloIcons.Search, null, Modifier.size(12.dp), tint = colors.onSurfaceVariant)
                        Text(stringResource(Res.string.source_search), color = colors.onSurfaceVariant,
                            fontSize = 9.sp, lineHeight = 12.sp, maxLines = 1)
                    }
                }
                Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PreviewMediaTile(Modifier.weight(1f), false)
                    PreviewMediaTile(Modifier.weight(1f), true)
                }
                Surface(Modifier.padding(horizontal = 8.dp), shape = CircleShape, color = colors.primaryContainer) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(EviloIcons.Add, null, Modifier.size(12.dp), tint = colors.onPrimaryContainer)
                        Text(stringResource(Res.string.home_manage_sources), color = colors.onPrimaryContainer,
                            fontSize = 9.sp, lineHeight = 12.sp, maxLines = 1)
                    }
                }
                Spacer(Modifier.weight(1f))
                val kind = MediaKind.MANGA
                val destinations = kind.homeNavigation.destinations
                val icons = destinations.map(::homeDestinationIcon) + listOf(EviloIcons.More, EviloIcons.kind(kind))
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)
                    .eviloNavigationGlass(RoundedCornerShape(10.dp)).padding(horizontal = 5.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    icons.forEachIndexed { index, icon ->
                        if (index == destinations.size) {
                            Box(Modifier.size(1.dp, 9.dp)
                                .background(colors.onSurfaceVariant.copy(alpha = 0.40f), CircleShape))
                        }
                        val selected = icon == EviloIcons.Browse
                        Box(Modifier.weight(1f).height(19.dp)
                            .then(if (selected) Modifier.eviloNavigationSelection(RoundedCornerShape(5.dp)) else Modifier),
                            contentAlignment = Alignment.Center) {
                            Icon(icon, null, Modifier.size(11.dp),
                                tint = if (selected) colors.onPrimaryContainer else colors.onSurface)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewMediaTile(modifier: Modifier, alternate: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(shape = MaterialTheme.shapes.small,
            color = if (alternate) colors.tertiaryContainer else colors.secondaryContainer) {
            Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
                Icon(if (alternate) EviloIcons.Novel else EviloIcons.Book, null, Modifier.size(28.dp),
                    tint = if (alternate) colors.onTertiaryContainer else colors.onSecondaryContainer)
            }
        }
        Text(stringResource(if (alternate) Res.string.kind_novel else Res.string.kind_manga), color = colors.onSurface,
            fontSize = 9.sp, lineHeight = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
