package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.appearance.ThemePreset
import crow.evilo.feature.settings.AppearanceHsvPicker
import crow.evilo.feature.settings.availableThemePresets
import crow.evilo.feature.settings.presetTitle
import crow.evilo.ui.EviloButton
import crow.evilo.ui.EviloCoverPlaceholder
import crow.evilo.ui.EviloDialog
import crow.evilo.ui.EviloDialogButton
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.eviloTransitionInput
import crow.evilo.ui.presetThemeColors
import crow.evilo.ui.themeForeground
import crow.evilo.ui.eviloStringResource as stringResource

/** Quick choices save immediately. The larger preview edits only a draft until Apply. */
@Composable
internal fun CoverStyleAction(settings: CatalogDisplaySettings, enabled: Boolean, update: (CatalogDisplaySettings) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(Res.string.catalog_cover_styles)
    EviloButton(label, onClick = { open = true }, icon = EviloIcons.Palette,
        modifier = Modifier.fillMaxWidth(), enabled = enabled, maxLines = 2)
    if (!open) return
    var draft by remember(settings) { mutableStateOf(settings) }
    val colors = MaterialTheme.colorScheme
    val presets = remember { availableThemePresets().filterNot { it == ThemePreset.DYNAMIC || it == ThemePreset.CUSTOM } }
    val themeRgb = colors.primary.toArgb() and 0xFFFFFF
    var custom by remember(settings) { mutableStateOf(settings.coverColorRgb != CatalogDisplaySettings.FollowTheme &&
        presets.none { presetThemeColors(it).primary == settings.coverColorRgb }) }
    var customRgb by remember(settings) { mutableStateOf(settings.coverColorRgb.takeIf { it >= 0 } ?: themeRgb) }
    val solid = draft.coverPlaceholder == CatalogCoverPlaceholder.PLAIN
    EviloDialog(onDismissRequest = { open = false }, title = label, icon = EviloIcons.Palette, wide = true,
        actions = {
            EviloDialogButton(stringResource(Res.string.home_cancel), { open = false }, primary = false)
            EviloDialogButton(stringResource(Res.string.media_catalog_apply), {
                open = false
                update(draft)
            }, enabled = enabled && draft != settings)
        }) {
        val preview = stringResource(Res.string.catalog_cover_preview)
        val thumbnail: @Composable () -> Unit = {
            EviloCoverPlaceholder(draft.coverArt,
                Modifier.size(88.dp, 110.dp).clip(MaterialTheme.shapes.small).semantics { contentDescription = preview })
        }
        val motionControls: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier, verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                Row(Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget).clip(MaterialTheme.shapes.small)
                    .toggleable(value = draft.animateCover && !solid, enabled = enabled && !solid, role = Role.Switch) {
                        draft = draft.copy(animateCover = it)
                    }, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                    Text(stringResource(Res.string.catalog_cover_animation), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                    Switch(draft.animateCover && !solid, onCheckedChange = null, enabled = enabled && !solid)
                }
                Text(stringResource(Res.string.catalog_cover_animation_hint), style = MaterialTheme.typography.bodySmall)
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 268.dp || LocalDensity.current.fontScale > 1.25f) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    thumbnail()
                    motionControls(Modifier.fillMaxWidth())
                }
            } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                thumbnail()
                motionControls(Modifier.weight(1f))
            }
        }
        CatalogPlaceholderChoices(draft, enabled) { draft = draft.copy(coverPlaceholder = it) }
        Text(stringResource(Res.string.catalog_cover_tint), style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
        CoverPalette(presets, draft.coverColorRgb, custom, customRgb, enabled) { rgb ->
            if (rgb == null && !custom && draft.coverColorRgb >= 0) customRgb = draft.coverColorRgb
            custom = rgb == null
            draft = draft.copy(coverColorRgb = rgb ?: customRgb)
        }
        AnimatedVisibility(custom, modifier = Modifier.eviloTransitionInput(custom),
            enter = fadeIn(EviloMotion.componentSpec()) + expandVertically(EviloMotion.componentSpec()),
            exit = fadeOut(EviloMotion.exitSpec()) + shrinkVertically(EviloMotion.exitSpec())) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                AppearanceHsvPicker(customRgb, enabled && custom) { value ->
                    customRgb = value
                    draft = draft.copy(coverColorRgb = value)
                }
            }
        }
    }
}

@Composable
private fun CoverPalette(presets: List<ThemePreset>, current: Int, custom: Boolean, customRgb: Int, enabled: Boolean,
    select: (Int?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val options = listOf(CatalogDisplaySettings.FollowTheme to stringResource(Res.string.catalog_cover_theme)) +
        presets.map { presetThemeColors(it).primary to presetTitle(it) } + (null to stringResource(Res.string.catalog_cover_custom))
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val columns = (maxWidth / (78.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, 5)
        val shape = MaterialTheme.shapes.small
        Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
            for (row in options.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                    for ((rgb, name) in row) {
                        val selected = if (custom) rgb == null else current == rgb
                        val swatch = if (rgb == CatalogDisplaySettings.FollowTheme) colors.primary
                            else Color(0xFF000000L or (rgb ?: customRgb).toLong())
                        Column(Modifier.weight(1f).clip(shape)
                            .background(if (selected) colors.primaryContainer else Color.Transparent)
                            .selectable(selected, enabled, Role.RadioButton) { select(rgb) }
                            .padding(EviloSpacing.Small), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                            Box(Modifier.size(32.dp).background(swatch, CircleShape)
                                .border(EviloLayout.BorderWidth, colors.outlineVariant, CircleShape), contentAlignment = Alignment.Center) {
                                if (selected) Icon(EviloIcons.Check, null, Modifier.size(EviloLayout.InlineIconSize), tint = themeForeground(swatch))
                            }
                            Text(name, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
                                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
