package crow.evilo.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import crow.evilo.app.resources.*
import crow.evilo.appearance.AppearanceSettingsIntent
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.appearance.MotionPace
import crow.evilo.appearance.PageTransitionStyle
import crow.evilo.feature.browse.SettingsSection
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloSettingSwitch
import crow.evilo.ui.EviloSettingsGroup
import crow.evilo.ui.EviloSingleChoice
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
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
    // Only a committed reset announces completion; leaving the page suppresses a delayed notice.
    var observedResetSuccess by remember { mutableLongStateOf(state.resetSuccessCount) }
    LaunchedEffect(state.resetSuccessCount, pageActive) {
        val completed = state.resetSuccessCount
        if (completed != observedResetSuccess) {
            val newSuccess = completed > observedResetSuccess
            observedResetSuccess = completed
            if (newSuccess && pageActive) toasts.show(resetDone)
        }
    }
    val isDefault = settings.motionPace == MotionPace.STANDARD &&
        settings.pageTransition == PageTransitionStyle.SLIDE_FADE && settings.themeReveal
    SettingsDetailList(state = rememberSettingsListState(settingsLazyKeys(SettingsSection.MOTION))) {
        state.error?.let { error ->
            item(key = "motion.error") {
                SettingsErrorBanner(
                    message = error,
                    onRetry = { store.dispatch(AppearanceSettingsIntent.Refresh) },
                    enabled = pageActive && !state.saving,
                )
            }
        }
        item(key = "motion.pace") {
            SettingsSearchAnchor("motion.pace") {
                EviloSettingsGroup(stringResource(Res.string.motion_pace_title)) {
                    Column(
                        Modifier.padding(horizontal = EviloSpacing.Large).padding(bottom = EviloSpacing.Large),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                    ) {
                        Text(
                            stringResource(Res.string.motion_pace_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        EviloSingleChoice(
                            title = stringResource(Res.string.motion_pace_title),
                            current = settings.motionPace,
                            choices = MotionPace.entries.map { pace ->
                                pace to stringResource(when (pace) {
                                    MotionPace.OFF -> Res.string.motion_pace_off
                                    MotionPace.QUICK -> Res.string.motion_pace_quick
                                    MotionPace.STANDARD -> Res.string.motion_pace_standard
                                    MotionPace.GENTLE -> Res.string.motion_pace_gentle
                                })
                            },
                            enabled = enabled,
                            onSelect = { store.dispatch(AppearanceSettingsIntent.SelectMotionPace(it)) },
                        )
                    }
                }
            }
        }
        item(key = "motion.page") {
            SettingsSearchAnchor("motion.page") {
                EviloSettingsGroup(stringResource(Res.string.motion_page_title)) {
                    Column(
                        Modifier.padding(horizontal = EviloSpacing.Large).padding(bottom = EviloSpacing.Large),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                    ) {
                        Text(
                            stringResource(Res.string.motion_page_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        EviloSingleChoice(
                            title = stringResource(Res.string.motion_page_title),
                            current = settings.pageTransition,
                            choices = pageTransitionChoices().map { style ->
                                style to stringResource(when (style) {
                                    PageTransitionStyle.SLIDE_FADE -> Res.string.motion_page_slide_fade
                                    PageTransitionStyle.SLIDE -> Res.string.motion_page_slide
                                    PageTransitionStyle.FADE -> Res.string.motion_page_fade
                                    PageTransitionStyle.NONE -> Res.string.motion_page_none
                                })
                            },
                            enabled = enabled,
                            onSelect = { store.dispatch(AppearanceSettingsIntent.SelectPageTransition(it)) },
                        )
                    }
                }
            }
        }
        item(key = "motion.theme") {
            SettingsSearchAnchor("motion.theme") {
                EviloSettingsGroup(stringResource(Res.string.motion_theme_title)) {
                    Column(
                        Modifier.padding(horizontal = EviloSpacing.Large).padding(bottom = EviloSpacing.Large),
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                    ) {
                        Text(
                            stringResource(Res.string.motion_theme_reveal_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        EviloSettingSwitch(
                            title = stringResource(Res.string.motion_theme_reveal_title),
                            checked = settings.themeReveal,
                            enabled = enabled,
                            onChange = { store.dispatch(AppearanceSettingsIntent.SelectThemeReveal(it)) },
                        )
                    }
                }
            }
        }
        item(key = "motion.reset") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = {
                        if (enabled && !isDefault) store.dispatch(AppearanceSettingsIntent.ResetMotion)
                    },
                    enabled = enabled && !isDefault,
                    modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                ) {
                    Icon(EviloIcons.Refresh, null, Modifier.size(EviloLayout.InlineIconSize))
                    Text(stringResource(Res.string.motion_reset), Modifier.padding(start = EviloSpacing.Small))
                }
            }
        }
    }
}

private fun pageTransitionChoices(): List<PageTransitionStyle> = listOf(
    PageTransitionStyle.SLIDE_FADE,
    PageTransitionStyle.SLIDE,
    PageTransitionStyle.FADE,
    PageTransitionStyle.NONE,
)
