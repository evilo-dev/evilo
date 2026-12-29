package crow.evilo.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.rememberTextMeasurer
import crow.evilo.app.resources.*
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.AppearanceSettingsIntent
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.appearance.IconTransitionStyle
import crow.evilo.appearance.LayoutTransitionStyle
import crow.evilo.appearance.MotionPace
import crow.evilo.appearance.MotionSettings
import crow.evilo.appearance.PageTransitionStyle
import crow.evilo.appearance.PanelTransitionStyle
import crow.evilo.appearance.TextTransitionStyle
import crow.evilo.appearance.ThemeMode
import crow.evilo.appearance.ThemeTransitionStyle
import crow.evilo.appearance.durationScale
import crow.evilo.feature.browse.SettingsSection
import crow.evilo.ui.EviloAnimatedIcon
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.ui.EviloButton
import crow.evilo.ui.EviloContentTransition
import crow.evilo.ui.EviloIconButton
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloPageTransition
import crow.evilo.ui.EviloSettingSwitch
import crow.evilo.ui.EviloSelectionMark
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.EviloThemeRevealHost
import crow.evilo.ui.EviloValueSlider
import crow.evilo.ui.LocalEviloDarkTheme
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloThemeReveal
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.ui.eviloColorScheme
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
internal fun MotionSettingsSection() {
    val store = koinInject<AppearanceSettingsStore>()
    val state by store.state.collectAsState()
    val toasts = LocalEviloToastState.current
    val pageActive = LocalEviloPageActive.current
    val enabled = state.initialized && !state.saving && pageActive
    val settings = state.settings
    val resetDone = stringResource(Res.string.motion_reset_done)
    var observedResetSuccess by remember { mutableLongStateOf(state.resetSuccessCount) }
    LaunchedEffect(state.resetSuccessCount, pageActive) {
        val completed = state.resetSuccessCount
        if (completed != observedResetSuccess) {
            val newSuccess = completed > observedResetSuccess
            observedResetSuccess = completed
            if (newSuccess && pageActive) toasts.show(resetDone)
        }
    }
    val isDefault = settings.motionPace == MotionPace.STANDARD && settings.motion == MotionSettings() &&
        settings.pageTransition == PageTransitionStyle.SLIDE_FADE && settings.themeReveal
    val list = rememberSettingsListState(settingsLazyKeys(SettingsSection.MOTION))
    LaunchedEffect(state.error, pageActive) {
        if (state.error != null && pageActive) list.scrollToItem(0)
    }
    SettingsDetailList(state = list) {
        state.error?.let { error -> item(key = "motion.error") {
            SettingsErrorBanner(error, onRetry = { store.dispatch(AppearanceSettingsIntent.Refresh) }, enabled = pageActive && !state.saving)
        } }
        item(key = "motion.pace") {
            SettingsSearchAnchor("motion.pace") {
                MotionGroupSurface {
                    MotionPaceHeader(enabled && !isDefault) {
                        if (enabled && !isDefault) store.dispatch(AppearanceSettingsIntent.ResetMotion)
                    }
                    Text(stringResource(Res.string.motion_pace_description), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MotionPaceChoices(settings.motionPace, enabled) {
                        store.dispatch(AppearanceSettingsIntent.SelectMotionPace(it))
                    }
                    val speed = if (settings.motionPace == MotionPace.CUSTOM || settings.motionPace == MotionPace.OFF)
                        settings.motion.speedPercent else (100f / settings.durationScale).roundToInt()
                    EviloValueSlider(stringResource(Res.string.motion_custom_speed), speed, 50f..200f, enabled,
                        format = { stringResource(Res.string.motion_speed_value, it) }) {
                        store.dispatch(AppearanceSettingsIntent.SelectMotionSpeed(it))
                    }
                }
            }
        }
        item(key = "motion.page") {
            MotionEffectGroup("motion.page", Res.string.motion_page_title, settings.pageTransition,
                pageTransitionChoices().map { it to pageTransitionLabel(it) }, enabled,
                onSelect = { store.dispatch(AppearanceSettingsIntent.SelectPageTransition(it)) }) { step ->
                EviloPageTransition(step % 2 == 1, contentKey = { it }, depth = { if (it) 2 else 1 }, label = "motion-page-preview") { second ->
                    MotionSample(second, page = true)
                }
            }
        }
        item(key = "motion.theme") {
            MotionEffectGroup("motion.theme", Res.string.motion_theme_title,
                if (settings.themeReveal) settings.motion.theme else ThemeTransitionStyle.NONE,
                ThemeTransitionStyle.entries.map { it to stringResource(when (it) {
                    ThemeTransitionStyle.CIRCLE -> Res.string.motion_theme_circle
                    ThemeTransitionStyle.WIPE -> Res.string.motion_theme_wipe
                    ThemeTransitionStyle.FADE -> Res.string.motion_page_fade
                    ThemeTransitionStyle.NONE -> Res.string.motion_page_none
                }) }, enabled,
                onSelect = { store.dispatch(AppearanceSettingsIntent.SelectThemeTransition(it)) },
                controls = {
                    EviloSettingSwitch(stringResource(Res.string.motion_theme_enabled), settings.themeReveal, enabled,
                        onChange = { store.dispatch(AppearanceSettingsIntent.SelectThemeReveal(it)) })
                }) { step -> ThemeMotionSample(settings, step) }
        }
        item(key = "motion.text") {
            MotionEffectGroup("motion.text", Res.string.motion_text_title, settings.motion.text,
                TextTransitionStyle.entries.map { it to stringResource(when (it) {
                    TextTransitionStyle.ROLL -> Res.string.motion_text_roll
                    TextTransitionStyle.FADE -> Res.string.motion_page_fade
                    TextTransitionStyle.ZOOM -> Res.string.motion_page_zoom
                    TextTransitionStyle.NONE -> Res.string.motion_page_none
                }) }, enabled, onSelect = { store.dispatch(AppearanceSettingsIntent.SelectTextTransition(it)) }) { step ->
                Box(Modifier.fillMaxSize().padding(EviloSpacing.Medium), contentAlignment = Alignment.Center) {
                    EviloAnimatedText(stringResource(if (step % 2 == 1) Res.string.motion_sample_text_second else Res.string.motion_sample_text_first),
                        style = MaterialTheme.typography.titleMedium, maxLines = 2)
                }
            }
        }
        item(key = "motion.icon") {
            MotionEffectGroup("motion.icon", Res.string.motion_icon_title, settings.motion.icon,
                IconTransitionStyle.entries.map { it to stringResource(when (it) {
                    IconTransitionStyle.POP -> Res.string.motion_icon_pop
                    IconTransitionStyle.SLIDE -> Res.string.motion_page_slide
                    IconTransitionStyle.FADE -> Res.string.motion_page_fade
                    IconTransitionStyle.NONE -> Res.string.motion_page_none
                }) }, enabled, onSelect = { store.dispatch(AppearanceSettingsIntent.SelectIconTransition(it)) }) { step ->
                Row(Modifier.fillMaxSize().padding(EviloSpacing.Medium), horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        EviloAnimatedIcon(if (step % 2 == 1) EviloIcons.BookmarkChecked else EviloIcons.Bookmark, null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    EviloAnimatedText(stringResource(if (step % 2 == 1) Res.string.chapter_bookmark_state_bookmarked else Res.string.chapter_bookmark_state_unbookmarked),
                        Modifier.padding(start = EviloSpacing.Medium), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        item(key = "motion.layout") {
            MotionEffectGroup("motion.layout", Res.string.motion_layout_title, settings.motion.layout,
                LayoutTransitionStyle.entries.map { it to stringResource(when (it) {
                    LayoutTransitionStyle.SMOOTH -> Res.string.motion_layout_smooth
                    LayoutTransitionStyle.SNAPPY -> Res.string.motion_layout_snappy
                    LayoutTransitionStyle.SPRING -> Res.string.motion_layout_spring
                    LayoutTransitionStyle.LINEAR -> Res.string.motion_layout_linear
                    LayoutTransitionStyle.NONE -> Res.string.motion_page_none
                }) }, enabled, onSelect = { store.dispatch(AppearanceSettingsIntent.SelectLayoutTransition(it)) }) { step ->
                val order = List(3) { (it + step) % 3 }
                LazyRow(Modifier.fillMaxSize().padding(EviloSpacing.Medium), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically) {
                    items(order, key = { it }) { value ->
                        Surface(Modifier.width(64.dp).height(48.dp).animateItem(placementSpec = EviloMotion.spatialSpec()),
                            shape = MaterialTheme.shapes.small,
                            color = if (value == 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Box(contentAlignment = Alignment.Center) { Text("0${value + 1}", style = MaterialTheme.typography.titleSmall) }
                        }
                    }
                }
            }
        }
        item(key = "motion.panel") {
            MotionEffectGroup("motion.panel", Res.string.motion_panel_title, settings.motion.panel,
                PanelTransitionStyle.entries.map { it to stringResource(when (it) {
                    PanelTransitionStyle.SLIDE_FADE -> Res.string.motion_page_slide_fade
                    PanelTransitionStyle.FADE -> Res.string.motion_page_fade
                    PanelTransitionStyle.ZOOM -> Res.string.motion_page_zoom
                    PanelTransitionStyle.NONE -> Res.string.motion_page_none
                }) }, enabled, onSelect = { store.dispatch(AppearanceSettingsIntent.SelectPanelTransition(it)) }) { step ->
                EviloContentTransition(step % 2 == 1, modifier = Modifier.fillMaxSize(), direction = { first, second -> second.compareTo(first) },
                    label = "motion-panel-preview") { MotionSample(it) }
            }
        }
    }
}

@Composable
private fun MotionPaceHeader(resetEnabled: Boolean, onReset: () -> Unit) {
    val title = stringResource(Res.string.motion_pace_title)
    val resetLabel = stringResource(Res.string.motion_reset)
    val fontScale = LocalDensity.current.fontScale
    val reset: @Composable () -> Unit = {
        EviloButton(resetLabel, onClick = onReset, icon = EviloIcons.Refresh, enabled = resetEnabled)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 280.dp || fontScale >= 1.6f) {
            Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { reset() }
            }
        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 2)
            reset()
        }
    }
}

@Composable
private fun MotionPaceChoices(current: MotionPace, enabled: Boolean, onSelect: (MotionPace) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val choices = listOf(MotionPace.OFF to Res.string.motion_pace_off, MotionPace.QUICK to Res.string.motion_pace_quick,
        MotionPace.STANDARD to Res.string.motion_pace_standard, MotionPace.GENTLE to Res.string.motion_pace_gentle)
        .map { (pace, resource) -> pace to stringResource(resource) }
    val density = LocalDensity.current
    val fontScale = density.fontScale
    val labelStyle = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val sizes = choices.map { measurer.measure(it.second, style = labelStyle, softWrap = false, maxLines = 1).size }
    val minimumCell = sizes.maxOf { it.width } + with(density) { (EviloSpacing.Medium * 2 + 16.dp + EviloSpacing.Small).roundToPx() } + 2
    val rowHeight = with(density) { maxOf(EviloLayout.MinimumTouchTarget.roundToPx(), sizes.maxOf { it.height }).toDp() }
    val gap = with(density) { EviloSpacing.Small.roundToPx() }
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val columns = when {
            maxWidth >= 560.dp && fontScale < 1.3f && (constraints.maxWidth - gap * 3) / 4 >= minimumCell -> 4
            (constraints.maxWidth - gap) / 2 >= minimumCell -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
            choices.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    row.forEach { (pace, title) ->
                        val chosen = current == pace
                        val shape = MaterialTheme.shapes.small
                        Surface(Modifier.weight(1f).graphicsLayer { alpha = if (enabled) 1f else 0.45f }.clip(shape)
                            .selectable(chosen, enabled = enabled, role = Role.RadioButton) { if (!chosen) onSelect(pace) },
                            shape = shape, color = if (chosen) colors.primaryContainer else colors.surfaceContainerLow,
                            border = BorderStroke(EviloLayout.BorderWidth, if (chosen) colors.primary else colors.outlineVariant)) {
                            Row(Modifier.fillMaxWidth().heightIn(min = rowHeight).padding(horizontal = EviloSpacing.Medium),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                                EviloSelectionMark(chosen, tint = if (chosen) colors.onPrimaryContainer else colors.onSurfaceVariant)
                                Text(title, Modifier.weight(1f), style = labelStyle, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MotionGroupSurface(content: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
        border = BorderStroke(EviloLayout.BorderWidth, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))) {
        Column(Modifier.fillMaxWidth().padding(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) { content() }
    }
}

@Composable
private fun <T> MotionEffectGroup(key: String, title: StringResource, current: T, choices: List<Pair<T, String>>, enabled: Boolean,
    onSelect: (T) -> Unit, controls: @Composable () -> Unit = {}, sample: @Composable (Int) -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    var observedChoice by remember { mutableStateOf(current) }
    LaunchedEffect(current) { if (observedChoice != current) { observedChoice = current; step++ } }
    val name = stringResource(title)
    SettingsSearchAnchor(key) {
        MotionGroupSurface {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                EviloIconButton(EviloIcons.Play, stringResource(Res.string.motion_preview_named, name),
                    onClick = { step++ }, enabled = enabled, tonal = false)
            }
            MotionChoiceMenu(name, current, choices, enabled, onSelect)
            controls()
            Box(Modifier.fillMaxWidth().height(104.dp).clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)) { sample(step) }
        }
    }
}

@Composable
private fun <T> MotionChoiceMenu(title: String, current: T, choices: List<Pair<T, String>>, enabled: Boolean, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val label = choices.first { it.first == current }.second
    Box(Modifier.fillMaxWidth()) {
        Surface(onClick = { expanded = true }, enabled = enabled, shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(EviloLayout.BorderWidth, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().heightIn(min = EviloLayout.MinimumTouchTarget).semantics {
                contentDescription = title
                stateDescription = label
                role = Role.Button
            }) {
            Row(Modifier.padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.Small), verticalAlignment = Alignment.CenterVertically) {
                EviloAnimatedText(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                EviloAnimatedIcon(if (expanded) EviloIcons.Up else EviloIcons.Down, null)
            }
        }
        DropdownMenu(expanded && enabled, onDismissRequest = { expanded = false }) {
            choices.forEach { (value, text) ->
                DropdownMenuItem(text = { Text(text) },
                    onClick = { expanded = false; if (value != current) onSelect(value) },
                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget).semantics { selected = value == current; role = Role.RadioButton },
                    trailingIcon = if (current == value) ({ EviloAnimatedIcon(EviloIcons.Check, null) }) else null)
            }
        }
    }
}

@Composable
private fun MotionSample(second: Boolean, page: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxSize().background(if (second) colors.primaryContainer else colors.surfaceContainerLow).padding(EviloSpacing.Medium),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        EviloAnimatedIcon(if (second) EviloIcons.CheckCircle else if (page) EviloIcons.Book else EviloIcons.Download, null,
            tint = if (second) colors.onPrimaryContainer else colors.onSurfaceVariant)
        Text(stringResource(if (page) {
            if (second) Res.string.motion_sample_page_second else Res.string.motion_sample_page_first
        } else if (second) Res.string.motion_sample_second else Res.string.motion_sample_first),
            Modifier.padding(start = EviloSpacing.Small), style = MaterialTheme.typography.titleSmall,
            color = if (second) colors.onPrimaryContainer else colors.onSurface)
    }
}

/** Preview owns a small, unsaved theme surface; it never changes application appearance. */
@Composable
private fun ThemeMotionSample(settings: AppearanceSettings, trigger: Int) {
    var dark by remember { mutableStateOf(false) }
    var revision by remember { mutableLongStateOf(0) }
    var observedTrigger by remember { mutableIntStateOf(trigger) }
    val appearance = settings.copy(mode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
    val colors = remember(dark, settings) { eviloColorScheme(dark, appearance) }
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalEviloDarkTheme provides dark) {
            EviloThemeRevealHost(appearance, revision, saving = false) {
                val reveal = LocalEviloThemeReveal.current
                LaunchedEffect(trigger) {
                    if (trigger != observedTrigger) {
                        observedTrigger = trigger
                        reveal.change { dark = !dark; revision++ }
                    }
                }
                Row(Modifier.fillMaxSize().background(colors.background).padding(EviloSpacing.Large),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Box(Modifier.size(32.dp).background(colors.primary, CircleShape))
                    Text(stringResource(if (dark) Res.string.motion_sample_dark else Res.string.motion_sample_light),
                        Modifier.padding(start = EviloSpacing.Medium), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun pageTransitionLabel(style: PageTransitionStyle): String = stringResource(when (style) {
    PageTransitionStyle.SLIDE_FADE -> Res.string.motion_page_slide_fade
    PageTransitionStyle.SLIDE -> Res.string.motion_page_slide
    PageTransitionStyle.FADE -> Res.string.motion_page_fade
    PageTransitionStyle.NONE -> Res.string.motion_page_none
    PageTransitionStyle.RISE -> Res.string.motion_page_rise
    PageTransitionStyle.ZOOM -> Res.string.motion_page_zoom
})

private fun pageTransitionChoices(): List<PageTransitionStyle> = listOf(
    PageTransitionStyle.SLIDE_FADE, PageTransitionStyle.SLIDE, PageTransitionStyle.FADE,
    PageTransitionStyle.RISE, PageTransitionStyle.ZOOM, PageTransitionStyle.NONE,
)
