package crow.evilo.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.*
import crow.evilo.appearance.AppearanceSettingsIntent
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.appearance.ThemePreset
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloThemeReveal
import crow.evilo.ui.eviloSheetProperties
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource

/** A temporary selector, not a second fullscreen navigation owner. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppearanceThemeSheet(store: AppearanceSettingsStore, previewedPreset: ThemePreset, onDismiss: () -> Unit) {
    val state by store.state.collectAsState()
    val reveal = LocalEviloThemeReveal.current
    val pageActive = LocalEviloPageActive.current
    val latestPageActive by rememberUpdatedState(pageActive)
    val dismiss by rememberUpdatedState(onDismiss)
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var pendingPreset by remember { mutableStateOf<ThemePreset?>(null) }
    val enabled = state.initialized && !state.saving && !reveal.running && pageActive && pendingPreset == null
    val presets = availableThemePresets()
    val previewedIndex = presets.indexOf(previewedPreset).coerceAtLeast(0)
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = (previewedIndex / 2) * 2)
    MaterialTheme(motionScheme = EviloMotion.SheetScheme) {
        ModalBottomSheet(onDismissRequest = { if (pendingPreset == null) dismiss() },
            sheetState = sheet, sheetMaxWidth = EviloLayout.SheetMaxWidth,
            containerColor = crow.evilo.ui.EviloSheetAppearance.containerColor,
            contentColor = crow.evilo.ui.EviloSheetAppearance.contentColor,
            scrimColor = crow.evilo.ui.EviloSheetAppearance.scrimColor,
            dragHandle = { crow.evilo.ui.EviloSheetAppearance.DragHandle() },
            tonalElevation = 0.dp,
            sheetGesturesEnabled = pendingPreset == null,
            properties = eviloSheetProperties(dark = LocalEviloDarkTheme.current,
                dismissOnBack = pendingPreset == null, dismissOnOutside = pendingPreset == null)) {
            Column(Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.settings_plan_theme_sheet_title),
                    Modifier.padding(horizontal = EviloSpacing.Large).padding(bottom = EviloSpacing.Medium),
                    style = MaterialTheme.typography.titleLarge)
                LazyVerticalGrid(GridCells.Fixed(2), state = grid,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp).selectableGroup(),
                    contentPadding = PaddingValues(start = EviloSpacing.Large, end = EviloSpacing.Large,
                        bottom = EviloSpacing.ExtraLarge),
                    horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large)) {
                    items(presets, key = { it.name }) { preset ->
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            AppearanceThemeCard(settings = state.settings.copy(preset = preset), title = presetTitle(preset),
                                selected = state.settings.preset == preset, enabled = enabled,
                                focused = state.settings.preset == preset, opacity = 1f,
                                modifier = Modifier.widthIn(max = 180.dp).fillMaxWidth(),
                                onSelect = { origin ->
                                    if (enabled && pendingPreset == null) {
                                        pendingPreset = preset
                                        scope.launch {
                                            try {
                                                sheet.hide()
                                                if (!sheet.isVisible) {
                                                    // Keep the sheet composed until hide completes so the outgoing frame captures the underlying page.
                                                    dismiss()
                                                    val latest = store.state.value
                                                    if (latestPageActive && latest.initialized && !latest.saving &&
                                                        !reveal.running && latest.settings.preset != preset) {
                                                        reveal.change(origin) { store.dispatch(AppearanceSettingsIntent.SelectPreset(preset)) }
                                                    }
                                                }
                                            } finally {
                                                pendingPreset = null
                                            }
                                        }
                                    }
                                })
                        }
                    }
                }
            }
        }
    }
}
