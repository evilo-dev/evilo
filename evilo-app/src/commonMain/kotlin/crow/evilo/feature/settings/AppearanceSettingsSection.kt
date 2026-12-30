package crow.evilo.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import crow.evilo.app.resources.*
import crow.evilo.appearance.AppearanceSettingsIntent
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.appearance.CustomThemeColors
import crow.evilo.appearance.ThemeMode
import crow.evilo.appearance.ThemePreset
import crow.evilo.ui.EviloChoiceMenu
import crow.evilo.ui.EviloGlassSwatch
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSettingsGroup
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloThemeReveal
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.platformSupportsDynamicColors
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
internal fun AppearanceSettingsSection() {
    val store = koinInject<AppearanceSettingsStore>()
    val state by store.state.collectAsState()
    val reveal = LocalEviloThemeReveal.current
    var sheetPreset by remember { mutableStateOf<ThemePreset?>(null) }
    val pageActive = LocalEviloPageActive.current
    val interactive = state.initialized && !state.saving && !reveal.running && pageActive && sheetPreset == null
    // Show the same disabled state as the actions; the persistent app-bar Back remains available.
    val enabled = interactive
    val custom = state.settings.customColors
    var primary by rememberSaveable(custom.primary) { mutableStateOf(custom.primary) }
    var secondary by rememberSaveable(custom.secondary) { mutableStateOf(custom.secondary) }
    var tertiary by rememberSaveable(custom.tertiary) { mutableStateOf(custom.tertiary) }
    val draft = CustomThemeColors(primary, secondary, tertiary)
    var lastError by remember { mutableStateOf(state.error) }
    if (state.error != null) lastError = state.error
    if (pageActive) sheetPreset?.let { preset -> AppearanceThemeSheet(store, preset) { sheetPreset = null } }
    Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large)) {
        AnimatedVisibility(
            visible = state.error != null,
            enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
            exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
        ) {
            lastError?.let { error ->
                SettingsErrorBanner(
                    message = error,
                    onRetry = { store.dispatch(AppearanceSettingsIntent.Refresh) },
                    enabled = pageActive && !state.saving,
                )
            }
        }
        AppearanceSettingsGroup("appearance.mode", stringResource(Res.string.appearance_mode)) {
            AppearanceModeChoices(state.settings.mode, enabled) { mode, origin ->
                if (interactive && mode != state.settings.mode) reveal.change(origin) {
                    store.dispatch(AppearanceSettingsIntent.SelectMode(mode))
                }
            }
        }
        AppearanceSettingsGroup("appearance.presets", stringResource(Res.string.appearance_presets), tintContent = false) {
            AppearanceThemeCarousel(
                settings = state.settings,
                enabled = enabled,
                onSelect = { preset, origin ->
                    if (interactive && preset != state.settings.preset) reveal.change(origin) {
                        store.dispatch(AppearanceSettingsIntent.SelectPreset(preset))
                    }
                },
                onViewAll = { previewedPreset -> if (interactive) sheetPreset = previewedPreset },
            )
        }
        AppearanceSettingsGroup("appearance.glass", stringResource(Res.string.appearance_glass), tintContent = false) {
            Column(Modifier.fillMaxWidth().padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                Text(stringResource(Res.string.appearance_glass_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                EviloChoiceMenu(stringResource(Res.string.appearance_glass), state.settings.glass, glassChoices(), enabled,
                    preview = { EviloGlassSwatch(it) }) {
                    store.dispatch(AppearanceSettingsIntent.SelectGlass(it))
                }
            }
        }
        AppearanceSettingsGroup("appearance.custom_colors", stringResource(Res.string.appearance_custom_colors), tintContent = false) {
            AppearanceCustomColorsEditor(
                settings = state.settings.copy(preset = ThemePreset.CUSTOM, customColors = draft),
                savedColors = custom,
                enabled = enabled,
                canApply = state.settings.preset != ThemePreset.CUSTOM || draft != custom,
                onColorChange = { slot, color ->
                    when (slot) {
                        0 -> primary = color
                        1 -> secondary = color
                        else -> tertiary = color
                    }
                },
                onReset = {
                    primary = custom.primary
                    secondary = custom.secondary
                    tertiary = custom.tertiary
                },
                onApply = { origin ->
                    if (interactive && (state.settings.preset != ThemePreset.CUSTOM || draft != custom)) reveal.change(origin) {
                        store.dispatch(AppearanceSettingsIntent.ApplyCustomColors(draft))
                    }
                },
            )
        }
    }
}

@Composable
private fun AppearanceSettingsGroup(itemId: String, title: String, tintContent: Boolean = true,
    content: @Composable ColumnScope.() -> Unit) {
    // Preview palettes remain unchanged; those groups receive only the temporary outline.
    SettingsSearchAnchor(itemId, tintContent) { EviloSettingsGroup(title, content = content) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceModeChoices(mode: ThemeMode, enabled: Boolean, onSelect: (ThemeMode, Offset?) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(EviloSpacing.Large)) {
        ThemeMode.entries.forEachIndexed { index, choice ->
            var origin by remember { mutableStateOf<Offset?>(null) }
            SegmentedButton(
                selected = mode == choice,
                onClick = { onSelect(choice, origin) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                icon = {},
                modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget)
                    .onGloballyPositioned { origin = it.boundsInRoot().center },
            ) {
                Text(stringResource(when (choice) {
                    ThemeMode.SYSTEM -> Res.string.appearance_mode_system
                    ThemeMode.LIGHT -> Res.string.appearance_mode_light
                    ThemeMode.DARK -> Res.string.appearance_mode_dark
                }))
            }
        }
    }
}

internal fun availableThemePresets(): List<ThemePreset> = buildList {
    add(ThemePreset.MONOCHROME)
    addAll(ThemePreset.entries.filter {
        it !in setOf(ThemePreset.MONOCHROME, ThemePreset.BLACK, ThemePreset.WHITE) &&
            (it != ThemePreset.DYNAMIC || platformSupportsDynamicColors())
    })
}

@Composable
internal fun presetTitle(preset: ThemePreset): String = stringResource(when (preset) {
    ThemePreset.TEAL -> Res.string.appearance_preset_teal
    ThemePreset.GREEN_APPLE -> Res.string.appearance_preset_green_apple
    ThemePreset.LAVENDER -> Res.string.appearance_preset_lavender
    ThemePreset.MIDNIGHT_DUSK -> Res.string.appearance_preset_midnight_dusk
    ThemePreset.MONOCHROME -> Res.string.appearance_preset_monochrome
    ThemePreset.DYNAMIC -> Res.string.appearance_preset_dynamic
    ThemePreset.CUSTOM -> Res.string.appearance_preset_custom
    ThemePreset.BLACK -> Res.string.appearance_preset_black
    ThemePreset.WHITE -> Res.string.appearance_preset_white
    ThemePreset.OCEAN -> Res.string.appearance_preset_ocean
    ThemePreset.ROSE -> Res.string.appearance_preset_rose
    ThemePreset.SUNSET -> Res.string.appearance_preset_sunset
    ThemePreset.FOREST -> Res.string.appearance_preset_forest
    ThemePreset.AMBER -> Res.string.appearance_preset_amber
    ThemePreset.ARCTIC -> Res.string.appearance_preset_arctic
    ThemePreset.PLUM -> Res.string.appearance_preset_plum
    ThemePreset.SAND -> Res.string.appearance_preset_sand
})
