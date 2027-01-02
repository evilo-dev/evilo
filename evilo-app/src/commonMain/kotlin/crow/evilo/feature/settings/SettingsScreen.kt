package crow.evilo.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.fillMaxWidth
import crow.evilo.ui.LocalEviloPageActive
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.PluginHomeIntent
import crow.evilo.feature.browse.PluginHomeState
import crow.evilo.feature.browse.SettingsSection
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSettingContent
import crow.evilo.ui.EviloSettingsGroup
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.LocalEviloToastState
import crow.evilo.ui.eviloStringResource as stringResource

@Composable
internal fun settingsSectionTitle(section: SettingsSection): String = stringResource(when (section) {
    SettingsSection.ROOT -> Res.string.settings_title
    SettingsSection.BROWSE -> Res.string.settings_browse
    SettingsSection.PLUGINS -> Res.string.settings_plugins
    SettingsSection.IMAGES -> Res.string.settings_images
    SettingsSection.APPEARANCE -> Res.string.goal_settings_appearance_title
    SettingsSection.THEMING -> Res.string.goal_settings_theme_title
    SettingsSection.FONTS -> Res.string.goal_settings_font_title
    SettingsSection.MOTION -> Res.string.motion_settings_title
    SettingsSection.SECURITY -> Res.string.goal_settings_network_title
    SettingsSection.ABOUT -> Res.string.settings_experience_about
    SettingsSection.DATA -> Res.string.settings_data
})

/** Canonical hierarchy belongs to the actual page toolbar, independent of its search origin. */
@Composable
internal fun settingsSectionPath(section: SettingsSection): String? {
    if (section == SettingsSection.ROOT) return null
    val root = settingsSectionTitle(SettingsSection.ROOT)
    val title = settingsSectionTitle(section)
    return if (section == SettingsSection.THEMING || section == SettingsSection.FONTS ||
        section == SettingsSection.MOTION) {
        stringResource(Res.string.goal_settings_appearance_path, root,
            settingsSectionTitle(SettingsSection.APPEARANCE), title)
    } else stringResource(Res.string.goal_settings_section_path, root, title)
}

@Composable
internal fun SettingsScreen(state: PluginHomeState, section: SettingsSection, host: HostDescriptor, dispatch: (PluginHomeIntent) -> Unit) {
    val index = settingsSearchIndex(state, host)
    val target = state.settingsSearchTarget?.takeIf { it.destination == crow.evilo.feature.browse.HomePage.Settings(section) }
    val targetItem = index.firstOrNull { it.itemId == target?.itemId }
    val active = LocalEviloPageActive.current
    val pageDispatch: (PluginHomeIntent) -> Unit = { if (active) dispatch(it) }
    CompositionLocalProvider(LocalSettingsSearchTarget provides target, LocalSettingsSearchItem provides targetItem) {
    when (section) {
        SettingsSection.ROOT -> SettingsHome(pageDispatch)
        SettingsSection.SECURITY -> AppSafetyScreen()
        SettingsSection.ABOUT -> AppAboutScreen(host, pageDispatch)
        SettingsSection.FONTS -> FontSettingsScreen()
        SettingsSection.MOTION -> MotionSettingsSection()
        else -> SettingsDetailList(state = rememberSettingsListState(settingsLazyKeys(section))) {
            when (section) {
                SettingsSection.BROWSE -> {
                    // A heading above a single row, or one repeating the toolbar title, is redundant.
                    item(key = "browse.display") { SettingsDetailGroup {
                        SettingsSearchAnchor("browse.merge") {
                            SettingSwitch(EviloIcons.Browse, stringResource(Res.string.settings_merge_duplicates),
                                stringResource(Res.string.settings_merge_duplicates_description), state.catalog.mergeDuplicatePlugins,
                                state.canMutate) { pageDispatch(PluginHomeIntent.MergeDuplicatePlugins(it)) }
                        }
                    } }
                    item(key = "browse.content") { SettingsDetailGroup {
                        SettingsSearchAnchor("browse.nsfw") {
                            SettingSwitch(EviloIcons.Shield, stringResource(Res.string.more_show_nsfw), stringResource(Res.string.more_nsfw_description),
                                state.catalog.showNsfw, state.canMutate) { pageDispatch(PluginHomeIntent.ShowNsfw(it)) }
                        }
                    } }
                }
                SettingsSection.PLUGINS -> {
                    item(key = "plugins.manage") { SettingsDetailGroup {
                        SettingsSearchAnchor("plugins.sources") {
                            SettingLink(EviloIcons.Link, stringResource(Res.string.home_manage_sources),
                                stringResource(Res.string.settings_experience_sources_summary)) { pageDispatch(PluginHomeIntent.ShowSources) }
                        }
                    } }
                    item(key = "plugins.updates") { SettingsDetailGroup {
                        SettingsSearchAnchor("plugins.updates") {
                            SettingLink(EviloIcons.Refresh, stringResource(Res.string.plugin_updates_title), stringResource(Res.string.plugin_updates_summary)) {
                                pageDispatch(PluginHomeIntent.ShowPluginUpdates)
                            }
                        }
                    } }
                }
                SettingsSection.IMAGES -> {
                    item(key = "images") { ImageSettingsSection() }
                }
                SettingsSection.APPEARANCE -> {
                    item(key = "appearance.theming") { SettingsSearchAnchor("appearance.theming") {
                        SettingsDetailGroup {
                            SettingLink(EviloIcons.Palette, stringResource(Res.string.goal_settings_theme_title),
                                stringResource(Res.string.goal_settings_theme_summary)) {
                                pageDispatch(PluginHomeIntent.ShowSettings(SettingsSection.THEMING))
                            }
                        }
                    } }
                    item(key = "appearance.script") { SettingsSearchAnchor("appearance.script") {
                        SettingsDetailGroup {
                            ChineseScriptControl(org.koin.compose.koinInject(), Modifier.padding(EviloSpacing.Large))
                        }
                    } }
                    item(key = "appearance.fonts") { SettingsSearchAnchor("appearance.fonts") { SettingsDetailGroup {
                        SettingLink(EviloIcons.Font, stringResource(Res.string.goal_settings_font_title),
                            stringResource(Res.string.goal_settings_font_summary)) {
                            pageDispatch(PluginHomeIntent.ShowSettings(SettingsSection.FONTS))
                        }
                    } } }
                    item(key = "appearance.motion") { SettingsSearchAnchor("appearance.motion") { SettingsDetailGroup {
                        SettingLink(EviloIcons.Tune, stringResource(Res.string.motion_settings_title),
                            stringResource(Res.string.motion_settings_summary)) {
                            pageDispatch(PluginHomeIntent.ShowSettings(SettingsSection.MOTION))
                        }
                    } } }
                }
                SettingsSection.THEMING -> {
                    item(key = "appearance.theming") { AppearanceSettingsSection() }
                }
                SettingsSection.DATA -> {
                    item(key = "data") { DataSettingsSection(pageDispatch) }
                }
                SettingsSection.ROOT, SettingsSection.SECURITY, SettingsSection.ABOUT, SettingsSection.FONTS,
                SettingsSection.MOTION -> Unit
            }
        }
    }
    }
}

internal val settingsHomeSections = listOf(SettingsSection.APPEARANCE, SettingsSection.BROWSE,
    SettingsSection.PLUGINS, SettingsSection.IMAGES, SettingsSection.DATA, SettingsSection.SECURITY, SettingsSection.ABOUT)

internal fun settingsHorizontalPadding(
    viewportWidth: Dp,
    maxContentWidth: Dp = EviloLayout.ReaderMaxWidth,
): Dp {
    val base = if (viewportWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
    val centered = (viewportWidth - maxContentWidth) / 2
    return if (centered > base) centered else base
}

@Composable
internal fun SettingsDetailList(
    state: LazyListState,
    content: LazyListScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val verticalPadding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
        val horizontalPadding = settingsHorizontalPadding(maxWidth, EviloLayout.ReaderMaxWidth)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding),
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large),
            content = content,
        )
    }
}

@Composable
internal fun SettingsHome(dispatch: (PluginHomeIntent) -> Unit) {
    val active = LocalEviloPageActive.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val verticalPadding = if (maxWidth >= EviloLayout.ExpandedBreakpoint) EviloLayout.WidePagePadding else EviloLayout.PagePadding
        val horizontalPadding = settingsHorizontalPadding(maxWidth, EviloLayout.ContentMaxWidth)
        val columns = if (maxWidth - horizontalPadding * 2 >= EviloLayout.SettingsCardMinWidth * 2 + EviloSpacing.Large) 2 else 1
        LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding),
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Large), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Large)) {
            settingsHomeSections.forEach { section -> item(key = section.name,
                span = { GridItemSpan(if (section == SettingsSection.ABOUT) maxLineSpan else 1) }) {
                val shape = MaterialTheme.shapes.large
                val label = settingsSectionTitle(section)
                Surface(
                    modifier = Modifier.animateItem(fadeInSpec = EviloMotion.componentSpec(),
                        placementSpec = EviloMotion.spatialSpec(), fadeOutSpec = EviloMotion.exitSpec())
                        .clip(shape)
                        .clickable(role = Role.Button, onClickLabel = label) { if (active) dispatch(PluginHomeIntent.ShowSettings(section)) },
                    shape = shape,
                    color = MaterialTheme.colorScheme.surface, border = BorderStroke(EviloLayout.BorderWidth, MaterialTheme.colorScheme.outlineVariant)) {
                    EviloSettingContent(sectionIcon(section), settingsSectionTitle(section), sectionDescription(section),
                        descriptionMaxLines = 1) {
                        Icon(EviloIcons.ChevronRight, null)
                    }
                }
            } }
        }
    }
}

@Composable
internal fun SettingLink(icon: ImageVector, title: String, description: String, enabled: Boolean = true,
    modifier: Modifier = Modifier, descriptionMaxLines: Int = 1, onClick: () -> Unit) {
    Surface(modifier = modifier.clickable(enabled = enabled, role = Role.Button, onClickLabel = title, onClick = onClick),
        color = Color.Transparent) {
        EviloSettingContent(icon, title, description, descriptionMaxLines = descriptionMaxLines) {
            Icon(EviloIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingSwitch(icon: ImageVector, title: String, description: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    // The page transition blocks an outgoing page's input; its switch keeps its enabled colors.
    Surface(Modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange), color = Color.Transparent) {
        EviloSettingContent(icon, title, description) { Switch(checked, onCheckedChange = null, enabled = enabled) }
    }
}

@Composable
internal fun SettingsDivider() = HorizontalDivider(Modifier.padding(horizontal = EviloSpacing.Large), color = MaterialTheme.colorScheme.outlineVariant)

/** Match the border, surface and corner radius used by the other settings cards. */
@Composable
internal fun SettingsDetailGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(EviloLayout.BorderWidth, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
internal fun AppSafetyScreen() {
    SettingsDetailList(state = rememberSettingsListState(settingsLazyKeys(SettingsSection.SECURITY))) {
        item(key = "security") { SettingsDetailGroup {
            SettingsSearchAnchor("security.signatures") { EviloSettingContent(EviloIcons.Shield,
                stringResource(Res.string.settings_experience_signature_title), stringResource(Res.string.settings_experience_signature_summary)) }
            SettingsDivider()
            SettingsSearchAnchor("security.http") { EviloSettingContent(EviloIcons.Link,
                stringResource(Res.string.settings_experience_network_title), stringResource(Res.string.settings_experience_network_summary)) }
        } }
    }
}

@Composable
internal fun AppAboutScreen(host: HostDescriptor, dispatch: (PluginHomeIntent) -> Unit) {
    val uri = LocalUriHandler.current
    val toasts = LocalEviloToastState.current
    val errorTitle = stringResource(Res.string.home_error)
    fun open(url: String) {
        try { uri.openUri(url) }
        catch (failure: Exception) { toasts.show((failure.message ?: failure.toString()).take(500), title = errorTitle, error = true) }
    }
    SettingsDetailList(state = rememberSettingsListState(settingsLazyKeys(SettingsSection.ABOUT))) {
        item(key = "about") { SettingsDetailGroup {
            val colors = MaterialTheme.colorScheme
            SettingsSearchAnchor("about.version") {
                Column(Modifier.fillMaxWidth().padding(EviloSpacing.ExtraLarge), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                    Surface(shape = MaterialTheme.shapes.large, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                            Icon(EviloIcons.Book, null, Modifier.size(32.dp))
                        }
                    }
                    Text(stringResource(Res.string.app_name), style = MaterialTheme.typography.headlineLarge,
                        color = colors.onSurface, textAlign = TextAlign.Center)
                    Text(stringResource(Res.string.settings_about_intro), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                    Surface(shape = CircleShape, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                        Text(stringResource(Res.string.settings_experience_app_version, host.appVersion),
                            Modifier.padding(horizontal = EviloSpacing.Medium, vertical = EviloSpacing.ExtraSmall),
                            style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                    }
                }
            }
            SettingsDivider()
            SettingsSearchAnchor("about.project") { SettingLink(EviloIcons.Link, stringResource(Res.string.settings_project), "github.com/evilo-dev/evilo") { open("https://github.com/evilo-dev/evilo") } }
        } }
        item(key = "about.licenses") { EviloSettingsGroup(stringResource(Res.string.settings_licenses)) {
            SettingsSearchAnchor("about.licenses") {
                SettingLink(EviloIcons.Book, stringResource(Res.string.settings_experience_open_source),
                    stringResource(Res.string.settings_experience_open_source_summary)) { dispatch(PluginHomeIntent.ShowLibraries) }
            }
            SettingsDivider()
            SettingLink(EviloIcons.Link, stringResource(Res.string.settings_licenses), stringResource(Res.string.app_name)) {
                open("https://github.com/evilo-dev/evilo/blob/main/LICENSE")
            }
            SettingsDivider()
            SettingsSearchAnchor("about.dictionary") {
                SettingLink(EviloIcons.Language, stringResource(Res.string.settings_about_dictionary),
                    stringResource(Res.string.settings_about_dictionary_credit), descriptionMaxLines = 3) {
                    open("https://github.com/BYVoid/OpenCC")
                }
            }
            SettingsDivider()
            SettingsSearchAnchor("about.font_license") {
                SettingLink(EviloIcons.Book, stringResource(Res.string.settings_font_license), "SIL Open Font License 1.1") {
                    open("https://github.com/evilo-dev/evilo/blob/main/evilo-app/src/commonMain/composeResources/files/ChillRound-OFL.txt")
                }
            }
        } }
    }
}

private fun sectionIcon(section: SettingsSection) = when (section) {
    SettingsSection.BROWSE -> EviloIcons.Browse
    SettingsSection.PLUGINS -> EviloIcons.Link
    SettingsSection.IMAGES -> EviloIcons.Image
    SettingsSection.APPEARANCE -> EviloIcons.Palette
    SettingsSection.SECURITY -> EviloIcons.Shield
    SettingsSection.DATA -> EviloIcons.Save
    SettingsSection.MOTION -> EviloIcons.Tune
    else -> EviloIcons.Info
}

@Composable
private fun sectionDescription(section: SettingsSection) = stringResource(when (section) {
    SettingsSection.BROWSE -> Res.string.settings_experience_browse_summary
    SettingsSection.PLUGINS -> Res.string.settings_experience_plugins_summary
    SettingsSection.IMAGES -> Res.string.settings_experience_images_summary
    SettingsSection.APPEARANCE -> Res.string.settings_experience_appearance_summary
    SettingsSection.FONTS -> Res.string.settings_experience_fonts_summary
    SettingsSection.SECURITY -> Res.string.settings_experience_security_summary
    SettingsSection.DATA -> Res.string.settings_data_summary
    SettingsSection.MOTION -> Res.string.motion_settings_summary
    else -> Res.string.settings_experience_about_summary
})
