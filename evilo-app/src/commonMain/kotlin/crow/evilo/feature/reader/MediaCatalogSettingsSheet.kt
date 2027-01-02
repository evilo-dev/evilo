package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.border
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import crow.evilo.ui.EviloCoverPlaceholder
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloChoiceMenu
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSettingContent
import crow.evilo.ui.EviloSettingsGroup
import crow.evilo.ui.EviloSheetAppearance
import crow.evilo.ui.EviloSingleChoice
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.EviloValueSlider
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.eviloSheetProperties
import crow.evilo.ui.eviloStringResource as stringResource

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MediaCatalogSettingsSheet(state: CatalogDisplaySettingsState, installationKey: String,
    onIntent: (CatalogDisplaySettingsIntent) -> Unit, onDismiss: () -> Unit, detailsOnly: Boolean = false,
    coverless: Boolean = false) {
    val preferences = state.preferences
    val settings = preferences.effective(installationKey)
    val global = preferences.usesGlobal(installationKey)
    val enabled = state.initialized && !state.saving && state.error == null && installationKey.isNotBlank()
    val update: (CatalogDisplaySettings) -> Unit = { onIntent(CatalogDisplaySettingsIntent.Update(installationKey, it)) }
    MaterialTheme(motionScheme = EviloMotion.SheetScheme) {
        ModalBottomSheet(onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), sheetMaxWidth = EviloLayout.SheetMaxWidth,
            containerColor = EviloSheetAppearance.containerColor,
            contentColor = EviloSheetAppearance.contentColor,
            scrimColor = EviloSheetAppearance.scrimColor,
            dragHandle = { EviloSheetAppearance.DragHandle() }, tonalElevation = 0.dp,
            properties = eviloSheetProperties(LocalEviloDarkTheme.current)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .animateContentSize(EviloMotion.componentSpec())
                    .padding(EviloSpacing.Large),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
            ) {
                Text(stringResource(if (detailsOnly) Res.string.detail_settings_title else Res.string.catalog_display_title),
                    style = MaterialTheme.typography.titleLarge)
                if (coverless) {
                    Surface(shape = MaterialTheme.shapes.medium, color = EviloSheetAppearance.groupColor) {
                        Text(stringResource(if (detailsOnly) Res.string.detail_settings_coverless_note else Res.string.catalog_display_coverless_note),
                            Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                EviloSettingsGroup(stringResource(Res.string.detail_settings_scope), icon = EviloIcons.Settings,
                    color = EviloSheetAppearance.groupColor) {
                    Surface(
                        modifier = Modifier.toggleable(
                            value = global,
                            enabled = enabled,
                            role = Role.Switch,
                            onValueChange = { onIntent(CatalogDisplaySettingsIntent.UseGlobal(installationKey, it)) },
                        ),
                        color = EviloSheetAppearance.groupColor,
                    ) {
                        EviloSettingContent(EviloIcons.Tune, stringResource(Res.string.catalog_display_global),
                            stringResource(if (global) Res.string.catalog_display_global_hint else Res.string.catalog_display_plugin_hint)) {
                            Switch(global, onCheckedChange = null, enabled = enabled)
                        }
                    }
                }
                if (!coverless) {
                    if (!detailsOnly) {
                        EviloSettingsGroup(stringResource(Res.string.catalog_display_layout), icon = EviloIcons.Episodes,
                            color = EviloSheetAppearance.groupColor) {
                            CatalogSettingsChoices {
                                EviloSingleChoice(
                                    title = stringResource(Res.string.catalog_display_layout),
                                    current = settings.layout,
                                    choices = CatalogLayout.entries.map { layout ->
                                        layout to stringResource(if (layout == CatalogLayout.GRID) {
                                            Res.string.catalog_display_grid
                                        } else Res.string.catalog_display_list)
                                    },
                                    enabled = enabled,
                                    onSelect = { update(settings.copy(layout = it)) },
                                )
                            }
                            AnimatedVisibility(
                                visible = settings.layout == CatalogLayout.GRID,
                                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    HorizontalDivider(Modifier.padding(horizontal = EviloSpacing.Large), color = MaterialTheme.colorScheme.outlineVariant)
                                    CatalogSettingsChoices {
                                        Text(stringResource(Res.string.catalog_display_columns), style = MaterialTheme.typography.titleSmall)
                                        EviloSingleChoice(
                                            title = stringResource(Res.string.catalog_display_columns),
                                            current = settings.columns,
                                            choices = listOf(2, 3).map { count ->
                                                count to stringResource(Res.string.catalog_display_column_count, count)
                                            },
                                            enabled = enabled && settings.layout == CatalogLayout.GRID,
                                            onSelect = { update(settings.copy(columns = it)) },
                                        )
                                    }
                                }
                            }
                            Column(Modifier.fillMaxWidth()) {
                                HorizontalDivider(Modifier.padding(horizontal = EviloSpacing.Large), color = MaterialTheme.colorScheme.outlineVariant)
                                CatalogSettingsChoices {
                                    Text(stringResource(Res.string.catalog_display_card_title_hint), style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    EviloSingleChoice(
                                        title = stringResource(Res.string.catalog_display_card_title),
                                        current = settings.cardTitleLayout,
                                        choices = CatalogCardTitleLayout.entries.map { layout ->
                                            layout to stringResource(if (layout == CatalogCardTitleLayout.OVERLAY) {
                                                Res.string.catalog_display_card_title_on_cover
                                            } else Res.string.catalog_display_card_title_below)
                                        },
                                        enabled = enabled,
                                        onSelect = { update(settings.copy(cardTitleLayout = it)) },
                                    )
                                }
                            }
                            HorizontalDivider(Modifier.padding(horizontal = EviloSpacing.Large), color = MaterialTheme.colorScheme.outlineVariant)
                            CatalogSettingsChoices {
                                EviloValueSlider(
                                    title = stringResource(Res.string.catalog_display_cover_radius),
                                    value = settings.coverRadiusDp,
                                    range = 0f..CatalogDisplaySettings.MaxCoverRadiusDp.toFloat(),
                                    enabled = enabled,
                                    format = { stringResource(Res.string.reader_experience_value_dp, it) },
                                    preview = { radius ->
                                        Box(Modifier.size(40.dp, 48.dp).background(MaterialTheme.colorScheme.primary,
                                            RoundedCornerShape((radius / 2f).dp)))
                                    },
                                ) { update(settings.copy(coverRadiusDp = it)) }
                            }
                        }
                        EviloSettingsGroup(stringResource(Res.string.catalog_cover_placeholder), icon = EviloIcons.Palette,
                            color = EviloSheetAppearance.groupColor) {
                            CatalogSettingsChoices {
                                CatalogPlaceholderChoices(settings, enabled) {
                                    update(settings.copy(coverPlaceholder = it))
                                }
                                CoverStyleAction(settings, enabled, update)
                                Text(stringResource(Res.string.catalog_title_timing), style = MaterialTheme.typography.titleSmall)
                                EviloSingleChoice(
                                    title = stringResource(Res.string.catalog_title_timing),
                                    current = settings.titleWithCover,
                                    choices = listOf(false to stringResource(Res.string.catalog_title_immediate),
                                        true to stringResource(Res.string.catalog_title_together)),
                                    enabled = enabled,
                                    onSelect = { update(settings.copy(titleWithCover = it)) },
                                )
                            }
                        }
                        EviloSettingsGroup(stringResource(Res.string.catalog_display_preload), icon = EviloIcons.Download,
                            color = EviloSheetAppearance.groupColor) {
                            CatalogSettingsChoices {
                                Text(stringResource(Res.string.catalog_display_preload_hint), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                EviloSingleChoice(
                                    title = stringResource(Res.string.catalog_display_preload),
                                    current = settings.preloadCovers,
                                    choices = listOf(0, 2, 4).map { count ->
                                        count to if (count == 0) stringResource(Res.string.catalog_display_preload_off)
                                        else stringResource(Res.string.catalog_display_preload_count, count)
                                    },
                                    enabled = enabled,
                                    onSelect = { update(settings.copy(preloadCovers = it)) },
                                )
                            }
                        }
                    }
                    EviloSettingsGroup(stringResource(Res.string.detail_settings_header), icon = EviloIcons.Image,
                        color = EviloSheetAppearance.groupColor) {
                        CatalogSettingsChoices {
                            Text(stringResource(Res.string.detail_settings_header_hint), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            EviloSingleChoice(
                                title = stringResource(Res.string.detail_settings_header),
                                current = settings.detailHeaderMode,
                                choices = DetailHeaderMode.entries.map { mode ->
                                    mode to stringResource(if (mode == DetailHeaderMode.FULL_WIDTH) {
                                        Res.string.detail_settings_full_width
                                    } else Res.string.detail_settings_compact)
                                },
                                enabled = enabled,
                                onSelect = { update(settings.copy(detailHeaderMode = it)) },
                            )
                        }
                    }
                }
                EviloSettingsGroup(stringResource(Res.string.detail_scroll_title), icon = EviloIcons.Tune,
                    color = EviloSheetAppearance.groupColor) {
                    CatalogSettingsChoices {
                        Text(stringResource(Res.string.detail_scroll_hint), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        EviloChoiceMenu(
                            title = stringResource(Res.string.detail_scroll_title),
                            current = settings.detailScrollMode,
                            choices = DetailScrollMode.entries.map { mode -> mode to stringResource(when (mode) {
                                DetailScrollMode.PAGE -> Res.string.detail_scroll_page
                                DetailScrollMode.PIN_COVER -> if (coverless) Res.string.detail_scroll_title_only else Res.string.detail_scroll_cover
                                DetailScrollMode.PIN_TAGS -> if (coverless) Res.string.detail_scroll_no_cover_tags else Res.string.detail_scroll_tags
                                DetailScrollMode.PIN_DESCRIPTION -> if (coverless) Res.string.detail_scroll_no_cover_description else Res.string.detail_scroll_description
                            }) },
                            enabled = enabled,
                            onSelect = { update(settings.copy(detailScrollMode = it)) },
                        )
                    }
                }
                var lastError by remember { mutableStateOf(state.error) }
                if (state.error != null) lastError = state.error
                AnimatedVisibility(
                    visible = state.error != null,
                    enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                    exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                ) {
                    lastError?.let { error ->
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer) {
                            Column(Modifier.fillMaxWidth().padding(EviloSpacing.Medium)) {
                                Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                                TextButton(
                                    onClick = { onIntent(CatalogDisplaySettingsIntent.Reload) },
                                    enabled = !state.saving,
                                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                                ) {
                                    Text(stringResource(Res.string.source_retry))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CatalogPlaceholderChoices(settings: CatalogDisplaySettings, enabled: Boolean,
    onSelect: (CatalogCoverPlaceholder) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val columns = if (maxWidth >= 264.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            CatalogCoverPlaceholder.entries.chunked(columns).forEach { styles ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    for (style in styles) {
                        val selected = settings.coverPlaceholder == style
                        val colors = MaterialTheme.colorScheme
                        val border by animateColorAsState(if (selected) colors.primary else Color.Transparent,
                            EviloMotion.componentSpec(), label = "cover-swatch-border")
                        val ink = if (selected) colors.primary else colors.onSurfaceVariant
                        Column(Modifier.weight(1f).clip(MaterialTheme.shapes.small)
                            .border(EviloLayout.BorderWidth * 2, border, MaterialTheme.shapes.small)
                            .selectable(selected, enabled, Role.RadioButton) { if (!selected) onSelect(style) }
                            .padding(EviloSpacing.ExtraSmall), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                            EviloCoverPlaceholder(settings.coverArt.copy(style = style),
                                Modifier.size(48.dp, 60.dp).clip(MaterialTheme.shapes.extraSmall),
                                loading = enabled && selected)
                            Text(stringResource(when (style) {
                                CatalogCoverPlaceholder.SHIMMER -> Res.string.catalog_cover_shimmer
                                CatalogCoverPlaceholder.PEAKS -> Res.string.catalog_cover_peaks
                                CatalogCoverPlaceholder.ORBIT -> Res.string.catalog_cover_orbit
                                CatalogCoverPlaceholder.PLAIN -> Res.string.catalog_cover_plain
                            }), modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center, color = if (enabled) ink else ink.copy(alpha = .38f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogSettingsChoices(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        content()
    }
}
