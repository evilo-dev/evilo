package crow.evilo.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.app.resources.*
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.ui.eviloSheetProperties
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderSettingsSheet(
    state: ReaderSettingsState,
    hasImages: Boolean,
    hasText: Boolean,
    onIntent: (ReaderSettingsIntent) -> Unit,
    onDismiss: () -> Unit,
    work: ReaderWorkKey? = null,
    onWorkSettings: ((ReaderSettings) -> Unit)? = null,
    onClearWorkSettings: (() -> Unit)? = null,
    kind: MediaKind = if (hasText && !hasImages) MediaKind.NOVEL else MediaKind.MANGA,
) {
    val active = LocalEviloPageActive.current
    val capabilities = rememberReaderPlatformEffects().capabilities
    MaterialTheme(motionScheme = EviloMotion.SheetScheme) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            sheetMaxWidth = EviloLayout.SheetMaxWidth,
            containerColor = crow.evilo.ui.EviloSheetAppearance.containerColor,
            contentColor = crow.evilo.ui.EviloSheetAppearance.contentColor,
            scrimColor = crow.evilo.ui.EviloSheetAppearance.scrimColor,
            dragHandle = { crow.evilo.ui.EviloSheetAppearance.DragHandle() },
            tonalElevation = 0.dp,
            properties = eviloSheetProperties(LocalEviloDarkTheme.current),
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(EviloSpacing.Large),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
            ) {
                val toasts = LocalEviloToastState.current
                val resetDone = stringResource(Res.string.settings_plan_reader_reset_done)
                val canReset = state.initialized && !state.storageError && !state.saving && state.settings != ReaderSettings()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(Res.string.reader_settings), style = MaterialTheme.typography.titleLarge)
                    TextButton(
                        onClick = {
                            onIntent(ReaderSettingsIntent.ResetDefaults)
                            toasts.show(resetDone)
                        },
                        enabled = canReset && active,
                    ) {
                        Text(stringResource(Res.string.settings_plan_reader_reset_defaults))
                    }
                }
                if (state.storageError) {
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer) {
                        Column(Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                            Text(stringResource(Res.string.reader_settings_storage_error),
                                color = MaterialTheme.colorScheme.onErrorContainer)
                            state.error?.let { error ->
                                SelectionContainer { Text(error, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer) }
                            }
                            TextButton(onClick = { onIntent(ReaderSettingsIntent.Reload) }) {
                                Text(stringResource(Res.string.source_retry))
                            }
                        }
                    }
                }
                val enabled = state.initialized && !state.storageError
                val settings = state.settings
                val isNovel = kind == MediaKind.NOVEL
                val showImageControls = hasImages && !isNovel

                val textGroup: @Composable () -> Unit = {
                    if (hasText || isNovel) ReaderSettingsGroup(Res.string.reader_group_text, EviloIcons.Novel) {
                        ReaderSettingSlider(Res.string.reader_experience_text_size, settings.textSizeSp, 14f..32f,
                            Res.string.reader_experience_value_sp, enabled) { onIntent(ReaderSettingsIntent.TextSize(it)) }
                        ReaderSettingDivider()
                        ReaderSettingSlider(Res.string.reader_experience_line_height, settings.textLineHeightPercent, 120f..200f,
                            Res.string.reader_experience_value_percent, enabled) { onIntent(ReaderSettingsIntent.TextLineHeight(it)) }
                        ReaderSettingDivider()
                        ReaderSettingSlider(Res.string.reader_experience_margin, settings.textMarginDp, 8f..48f,
                            Res.string.reader_experience_value_dp, enabled) { onIntent(ReaderSettingsIntent.TextMargin(it)) }
                        ReaderSettingDivider()
                        ReaderSettingSlider(Res.string.reader_paragraph_spacing, settings.paragraphSpacingDp, 0f..32f,
                            Res.string.reader_experience_value_dp, enabled) { onIntent(ReaderSettingsIntent.ParagraphSpacing(it)) }
                        ReaderSettingHint(stringResource(Res.string.reader_text_font_hint))
                    }
                }
                val displayGroup: @Composable () -> Unit = {
                    ReaderSettingsGroup(Res.string.reader_group_display, EviloIcons.Palette) {
                        ReaderBackgroundChoices(settings.background, enabled) { onIntent(ReaderSettingsIntent.Background(it)) }
                        ReaderSettingDivider()
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget)
                                .toggleable(value = settings.showPageIndicator, enabled = enabled, role = Role.Switch,
                                    onValueChange = { onIntent(ReaderSettingsIntent.PageIndicator(it)) }),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                                Text(stringResource(Res.string.reader_experience_indicator_title), style = MaterialTheme.typography.bodyLarge)
                                ReaderSettingHint(stringResource(Res.string.reader_experience_indicator_hint))
                            }
                            Switch(checked = settings.showPageIndicator, enabled = enabled, onCheckedChange = null)
                        }
                    }
                }
                val readingGroup: @Composable () -> Unit = {
                    ReaderSettingsGroup(Res.string.reader_group_reading, EviloIcons.Book) {
                        ReaderSegmentedChoices(
                            Res.string.reader_experience_mode,
                            settings.layout,
                            enabled,
                            listOf(ReaderLayout.CONTINUOUS to Res.string.reader_continuous,
                                ReaderLayout.PAGED to Res.string.reader_paged),
                        ) { onIntent(ReaderSettingsIntent.Layout(it)) }
                        ReaderSettingHint(stringResource(if (settings.layout == ReaderLayout.CONTINUOUS)
                            Res.string.reader_experience_continuous_hint else Res.string.reader_experience_paged_hint))
                        ReaderSettingDivider()
                        ReaderDirectionMenu(settings.direction, enabled) { onIntent(ReaderSettingsIntent.Direction(it)) }
                        if (showImageControls) {
                            ReaderSettingDivider()
                            ReaderSegmentedChoices(
                                Res.string.reader_fit,
                                settings.fit,
                                enabled,
                                listOf(ReaderFit.PAGE to Res.string.reader_fit_page,
                                    ReaderFit.WIDTH to Res.string.reader_fit_width),
                            ) { onIntent(ReaderSettingsIntent.Fit(it)) }
                            ReaderSettingHint(stringResource(if (settings.fit == ReaderFit.PAGE)
                                Res.string.reader_experience_fit_page_hint else Res.string.reader_experience_fit_width_hint))
                        }
                    }
                }
                val imagesGroup: @Composable () -> Unit = {
                    if (showImageControls) ReaderSettingsGroup(Res.string.settings_plan_reader_images, EviloIcons.Image) {
                        ReaderSpreadChoices(settings.spread, enabled) { onIntent(ReaderSettingsIntent.Spread(it)) }
                        ReaderSettingHint(stringResource(Res.string.settings_plan_reader_spread_hint))
                        ReaderSettingDivider()
                        ReaderSegmentedChoices(Res.string.reader_crop, settings.crop, enabled,
                            listOf(ReaderCrop.NONE to Res.string.reader_crop_none, ReaderCrop.EDGE to Res.string.reader_crop_edge)) {
                            onIntent(ReaderSettingsIntent.Crop(it))
                        }
                        ReaderSettingHint(stringResource(Res.string.reader_crop_scope))
                        ReaderSettingDivider()
                        ReaderSettingSlider(Res.string.reader_page_gap, settings.pageGapDp, 0f..32f,
                            Res.string.reader_experience_value_dp, enabled) { onIntent(ReaderSettingsIntent.PageGap(it)) }
                    }
                }

                val ttsGroup: @Composable () -> Unit = {
                    if (isNovel) ReaderSettingsGroup(Res.string.tts_section_title, EviloIcons.VolumeUp) {
                        ReaderSettingSlider(Res.string.tts_speed_title, settings.ttsSpeechRatePercent, 50f..200f,
                            Res.string.reader_experience_value_percent, enabled) { onIntent(ReaderSettingsIntent.TtsSpeed(it)) }
                    }
                }

                if (isNovel) {
                    // Novel: typography & display first, then reading mode and TTS; manga-only image controls hidden when hasImages == false.
                    textGroup()
                    ttsGroup()
                    displayGroup()
                    readingGroup()
                    if (work != null && onWorkSettings != null && onClearWorkSettings != null) {
                        ReaderWorkSettingsGroup(state, work, showImageControls, enabled, onWorkSettings, onClearWorkSettings)
                    }
                    imagesGroup()
                } else {
                    readingGroup()
                    if (work != null && onWorkSettings != null && onClearWorkSettings != null) {
                        ReaderWorkSettingsGroup(state, work, showImageControls, enabled, onWorkSettings, onClearWorkSettings)
                    }
                    imagesGroup()
                    displayGroup()
                    textGroup()
                }
                if (capabilities.keepScreenOn || capabilities.orientation || capabilities.volumeKeys || capabilities.brightness) {
                    ReaderSettingsGroup(Res.string.settings_plan_reader_platform, EviloIcons.Settings) {
                        if (capabilities.keepScreenOn) ReaderSettingSwitch(Res.string.reader_keep_screen_on,
                            settings.keepScreenOn, enabled) { onIntent(ReaderSettingsIntent.KeepScreenOn(it)) }
                        if (capabilities.orientation) ReaderSegmentedChoices(Res.string.reader_orientation, settings.orientation,
                            enabled, listOf(ReaderOrientation.SYSTEM to Res.string.reader_orientation_system,
                                ReaderOrientation.PORTRAIT to Res.string.reader_orientation_portrait,
                                ReaderOrientation.LANDSCAPE to Res.string.reader_orientation_landscape)) {
                            onIntent(ReaderSettingsIntent.Orientation(it))
                        }
                        if (capabilities.volumeKeys) ReaderSettingSwitch(Res.string.reader_volume_keys,
                            settings.volumeKeyNavigation, enabled) { onIntent(ReaderSettingsIntent.VolumeKeys(it)) }
                        if (capabilities.brightness) {
                            ReaderSettingSwitch(Res.string.settings_plan_reader_custom_brightness,
                                settings.brightnessPercent != null, enabled) {
                                onIntent(ReaderSettingsIntent.Brightness(if (it) 50 else null))
                            }
                            val brightness = settings.brightnessPercent
                            var lastBrightness by remember { mutableStateOf(brightness ?: 50) }
                            if (brightness != null) lastBrightness = brightness
                            AnimatedVisibility(
                                visible = brightness != null,
                                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                            ) {
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                    ReaderSettingSlider(Res.string.reader_brightness,
                                        brightness ?: lastBrightness, 1f..100f, Res.string.reader_experience_value_percent, enabled) {
                                        onIntent(ReaderSettingsIntent.Brightness(it))
                                    }
                                }
                            }
                            AnimatedVisibility(
                                visible = brightness == null,
                                enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
                                exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
                            ) {
                                ReaderSettingHint(stringResource(Res.string.reader_brightness_system))
                            }
                        }
                        ReaderSettingHint(stringResource(Res.string.reader_platform_scope))
                    }
                }
                ReaderSettingHint(stringResource(Res.string.reader_settings_scope))
            }
        }
    }
}

/** Work overrides persist only mode, direction and fit; all other rows above remain global. */
@Composable
private fun ReaderWorkSettingsGroup(state: ReaderSettingsState, work: ReaderWorkKey, hasImages: Boolean, enabled: Boolean,
    onWorkSettings: (ReaderSettings) -> Unit, onClearWorkSettings: () -> Unit) {
    val applied = state.forWork(work)
    val hasOverride = state.workOverrides.any { it.work == work }
    ReaderSettingsGroup(Res.string.settings_plan_reader_work, EviloIcons.Book) {
        ReaderSettingSwitch(Res.string.reader_work_override, hasOverride, enabled) { useOverride ->
            if (useOverride) onWorkSettings(applied) else onClearWorkSettings()
        }
        ReaderSettingHint(stringResource(Res.string.settings_plan_reader_work_scope))
        AnimatedVisibility(
            visible = hasOverride,
            enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
            exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                ReaderSegmentedChoices(Res.string.reader_experience_mode, applied.layout, enabled,
                    listOf(ReaderLayout.CONTINUOUS to Res.string.reader_continuous, ReaderLayout.PAGED to Res.string.reader_paged)) {
                    onWorkSettings(applied.copy(layout = it))
                }
                ReaderDirectionMenu(applied.direction, enabled) { onWorkSettings(applied.copy(direction = it)) }
                if (hasImages) ReaderSegmentedChoices(Res.string.reader_fit, applied.fit, enabled,
                    listOf(ReaderFit.PAGE to Res.string.reader_fit_page, ReaderFit.WIDTH to Res.string.reader_fit_width)) {
                    onWorkSettings(applied.copy(fit = it))
                }
                TextButton(onClick = onClearWorkSettings, enabled = enabled) { Text(stringResource(Res.string.reader_work_override_clear)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReaderSpreadChoices(current: ReaderSpread, enabled: Boolean, onSelect: (ReaderSpread) -> Unit) {
    Text(stringResource(Res.string.reader_spread), style = MaterialTheme.typography.bodyLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall), modifier = Modifier.fillMaxWidth()) {
        listOf(ReaderSpread.SINGLE to Res.string.reader_spread_single, ReaderSpread.DOUBLE to Res.string.reader_spread_double,
            ReaderSpread.FIRST_PAGE_ALONE to Res.string.reader_spread_first_alone).forEach { (value, label) ->
            FilterChip(selected = current == value, enabled = enabled, onClick = { if (current != value) onSelect(value) },
                label = { Text(stringResource(label)) },
                leadingIcon = if (current == value) ({ Icon(EviloIcons.Check, null, Modifier.size(EviloLayout.InlineIconSize)) }) else null,
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget))
        }
    }
}

@Composable
private fun ReaderSettingSwitch(title: StringResource, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget)
        .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
        Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun ReaderSettingsGroup(title: StringResource, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            Icon(icon, null, Modifier.size(EviloLayout.InlineIconSize), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }
        Surface(shape = MaterialTheme.shapes.large, color = crow.evilo.ui.EviloSheetAppearance.groupColor) {
            Column(
                Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                content = content,
            )
        }
    }
}

@Composable
private fun ReaderSettingHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ReaderSettingDivider() {
    HorizontalDivider(Modifier.padding(vertical = EviloSpacing.ExtraSmall), color = MaterialTheme.colorScheme.outlineVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ReaderSegmentedChoices(
    title: StringResource,
    current: T,
    enabled: Boolean,
    choices: List<Pair<T, StringResource>>,
    onSelect: (T) -> Unit,
) {
    Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        choices.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = current == value,
                onClick = { if (current != value) onSelect(value) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index, choices.size),
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            ) { Text(stringResource(label), textAlign = TextAlign.Center) }
        }
    }
}

@Composable
private fun ReaderDirectionMenu(direction: ReaderDirection, enabled: Boolean, onSelect: (ReaderDirection) -> Unit) {
    var expanded by remember(enabled) { mutableStateOf(false) }
    val choices = listOf(
        ReaderDirection.VERTICAL to Res.string.reader_vertical,
        ReaderDirection.LEFT_TO_RIGHT to Res.string.reader_ltr,
        ReaderDirection.RIGHT_TO_LEFT to Res.string.reader_rtl,
    )
    val currentLabel = stringResource(choices.first { it.first == direction }.second)
    Box(Modifier.fillMaxWidth()) {
        TextButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget)
                .semantics { stateDescription = currentLabel },
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                Text(stringResource(Res.string.reader_direction), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(currentLabel, Modifier.weight(1f), textAlign = TextAlign.End)
                Icon(EviloIcons.Down, null, Modifier.size(EviloLayout.InlineIconSize))
            }
        }
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            choices.forEach { (value, label) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    onClick = {
                        expanded = false
                        if (direction != value) onSelect(value)
                    },
                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget).semantics { selected = direction == value },
                    trailingIcon = if (direction == value) ({ Icon(EviloIcons.Check, null) }) else null,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReaderBackgroundChoices(background: ReaderBackground, enabled: Boolean, onSelect: (ReaderBackground) -> Unit) {
    Text(stringResource(Res.string.reader_background), style = MaterialTheme.typography.bodyLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall), modifier = Modifier.fillMaxWidth()) {
        listOf(ReaderBackground.THEME to Res.string.reader_theme, ReaderBackground.LIGHT to Res.string.reader_light,
            ReaderBackground.DARK to Res.string.reader_dark).forEach { (value, label) ->
            FilterChip(
                selected = background == value,
                enabled = enabled,
                onClick = { if (background != value) onSelect(value) },
                label = { Text(stringResource(label)) },
                leadingIcon = if (background == value) ({ Icon(EviloIcons.Check, null, Modifier.size(EviloLayout.InlineIconSize)) }) else null,
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
            )
        }
    }
}

@Composable
private fun ReaderSettingSlider(
    title: StringResource,
    value: Int,
    range: ClosedFloatingPointRange<Float>,
    valueFormat: StringResource,
    enabled: Boolean,
    onCommit: (Int) -> Unit,
) {
    // Persistence remains authoritative, including after a failed write disables the controls.
    var pending by remember(value, enabled) { mutableFloatStateOf(value.toFloat()) }
    val valueText = stringResource(valueFormat, pending.roundToInt())
    val titleText = stringResource(title)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
        Text(titleText, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        EviloAnimatedText(valueText, style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary, identity = title)
    }
    Slider(
        value = pending.coerceIn(range.start, range.endInclusive),
        onValueChange = { pending = it },
        onValueChangeFinished = {
            val next = pending.roundToInt().coerceIn(range.start.toInt(), range.endInclusive.toInt())
            if (enabled && next != value) onCommit(next)
        },
        valueRange = range,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget).semantics {
            contentDescription = titleText
            stateDescription = valueText
        },
    )
}
