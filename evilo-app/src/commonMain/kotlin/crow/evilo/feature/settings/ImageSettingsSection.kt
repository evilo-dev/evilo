package crow.evilo.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSettingSwitch
import crow.evilo.ui.EviloSingleChoice
import crow.evilo.app.EviloImages
import crow.evilo.app.resources.*
import crow.evilo.feature.reader.*
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.EviloSettingsGroup
import crow.evilo.ui.EviloAnimatedText
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.ui.eviloStringResource as stringResource
import org.koin.compose.koinInject

@Composable
internal fun ImageSettingsSection() {
    val store = koinInject<ImageSettingsStore>()
    val reader = koinInject<ReaderSettingsStore>()
    val images = koinInject<EviloImages>()
    val state by store.state.collectAsState()
    val readerState by reader.state.collectAsState()
    val usage by images.cacheUsage.collectAsState()
    val active = LocalEviloPageActive.current
    val toasts = LocalEviloToastState.current
    val cacheClearedMessage = stringResource(Res.string.images_cache_cleared)
    val animatedCacheFraction by animateFloatAsState(
        targetValue = imageCacheUsageFraction(usage, state.settings.memoryCacheMiB),
        animationSpec = EviloMotion.componentSpec(),
        label = "image-cache-fraction",
    )
    // Disable only the preferences owned by the store that is currently saving.
    val enabled = state.initialized && !state.storageError && !state.saving
    LaunchedEffect(images, active) { if (active) images.refreshCacheUsage() }
    Column(verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
        AnimatedVisibility(
            visible = state.storageError || readerState.storageError,
            enter = expandVertically(EviloMotion.componentSpec()) + fadeIn(EviloMotion.componentSpec()),
            exit = shrinkVertically(EviloMotion.exitSpec()) + fadeOut(EviloMotion.exitSpec()),
        ) {
            SettingsErrorBanner(
                message = stringResource(Res.string.images_settings_failed),
                onRetry = {
                    if (state.storageError) store.dispatch(ImageSettingsIntent.Reload)
                    if (readerState.storageError) reader.dispatch(ReaderSettingsIntent.Reload)
                },
                enabled = active,
            )
        }
        EviloSettingsGroup(stringResource(Res.string.images_reading_group)) {
            SettingsSearchAnchor("images.readerPrefetch") {
                ImageChoiceRow(stringResource(Res.string.images_reader_prefetch),
                    stringResource(Res.string.images_reader_prefetch_description)) {
                    EviloSingleChoice(
                        title = stringResource(Res.string.images_reader_prefetch),
                        current = state.settings.readerPrefetchPages,
                        choices = listOf(0, 2, 4).map { pages ->
                            pages to if (pages == 0) stringResource(Res.string.images_prefetch_off) else pages.toString()
                        },
                        enabled = enabled,
                        onSelect = { store.dispatch(ImageSettingsIntent.Prefetch(it)) },
                    )
                }
            }
            SettingsDivider()
            SettingsSearchAnchor("images.fit") {
                ImageChoiceRow(stringResource(Res.string.images_default_fit)) {
                    EviloSingleChoice(
                        title = stringResource(Res.string.images_default_fit),
                        current = readerState.settings.fit,
                        choices = ReaderFit.entries.map { fit ->
                            fit to stringResource(if (fit == ReaderFit.PAGE) Res.string.images_fit_page else Res.string.images_fit_width)
                        },
                        enabled = readerState.initialized && !readerState.storageError && !readerState.saving,
                        onSelect = { reader.dispatch(ReaderSettingsIntent.Fit(it)) },
                    )
                }
            }
            SettingsDivider()
            SettingsSearchAnchor("images.pageFade") {
                ImageSwitchRow(stringResource(Res.string.images_page_fade), state.settings.pageFade, enabled) {
                    store.dispatch(ImageSettingsIntent.Fade(it))
                }
            }
            SettingsDivider()
            SettingsSearchAnchor("images.preview") {
                ImageSwitchRow(stringResource(Res.string.images_preview), state.settings.showPreview, enabled) {
                    store.dispatch(ImageSettingsIntent.Preview(it))
                }
            }
        }
        EviloSettingsGroup(stringResource(Res.string.images_cache_group)) {
            SettingsSearchAnchor("images.cacheBudget") {
                ImageChoiceRow(stringResource(Res.string.images_cache_budget)) {
                    EviloSingleChoice(
                        title = stringResource(Res.string.images_cache_budget),
                        current = state.settings.memoryCacheMiB,
                        choices = listOf(16, 32, 64).map { budget -> budget to "$budget MiB" },
                        enabled = enabled,
                        onSelect = { store.dispatch(ImageSettingsIntent.CacheBudget(it)) },
                    )
                }
            }
            SettingsDivider()
            SettingsSearchAnchor("images.clearCache") {
                Column(
                    Modifier.fillMaxWidth().padding(EviloSpacing.Large),
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
                            Text(stringResource(Res.string.images_cache_group), style = MaterialTheme.typography.titleSmall)
                            EviloAnimatedText(
                                "${stringResource(Res.string.images_cache_usage, imageCacheSizeLabel(usage))} / ${state.settings.memoryCacheMiB} MiB",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                images.clearMemoryCache()
                                toasts.show(cacheClearedMessage)
                            },
                            enabled = active && usage > 0L,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.heightIn(min = EviloLayout.MinimumTouchTarget),
                        ) {
                            Icon(EviloIcons.Delete, null, Modifier.size(EviloLayout.InlineIconSize))
                            Text(stringResource(Res.string.images_clear_cache), Modifier.padding(start = EviloSpacing.Small))
                        }
                    }
                    LinearProgressIndicator(
                        progress = { animatedCacheFraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

internal fun imageCacheUsageFraction(bytes: Long, budgetMiB: Int): Float {
    if (bytes <= 0L || budgetMiB <= 0) return 0f
    val budgetBytes = budgetMiB.toLong() * 1_048_576L
    return (bytes.toDouble() / budgetBytes.toDouble()).toFloat().coerceIn(0f, 1f)
}

/** Cache preferences and their displayed usage use the same binary units. */
internal fun imageCacheSizeLabel(bytes: Long): String {
    if (bytes <= 0) return "0 KiB"
    if (bytes < 1_048_576) return "${(bytes + 1023) / 1024} KiB"
    val tenths = (bytes * 10 + 524_288) / 1_048_576
    return "${tenths / 10}.${tenths % 10} MiB"
}

@Composable
internal fun ImageChoiceRow(title: String, description: String = "", content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().selectableGroup().padding(EviloSpacing.Large),
        verticalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        if (description.isNotEmpty()) Text(description, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
private fun ImageSwitchRow(title: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    EviloSettingSwitch(title, checked, enabled, onChange,
        Modifier.fillMaxWidth().padding(EviloSpacing.Large))
}
