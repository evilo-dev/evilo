package crow.evilo.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import crow.evilo.feature.reader.simplifiedComparisonKey
import crow.evilo.font.FontSettingsStore
import org.koin.compose.koinInject
import crow.evilo.app.currentFontLanguageTags
import crow.evilo.app.resources.*
import crow.evilo.feature.browse.PluginHomeState
import crow.evilo.feature.browse.SettingsSection
import crow.evilo.feature.browse.HomePage
import crow.evilo.plugin.api.HostDescriptor
import crow.evilo.ui.eviloStringResource as stringResource

/** Stable navigation IDs, with displayed titles and descriptions resolved in the current locale. */
internal data class SettingsSearchItem(
    val itemId: String,
    val section: SettingsSection,
    val lazyKey: String,
    val title: String,
    val description: String,
    val terms: List<String> = emptyList(),
    val destination: HomePage = HomePage.Settings(section),
) {
    fun matches(query: String): Boolean {
        val words = query.trim().simplifiedComparisonKey().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val text = (listOf(title, description) + terms).joinToString(" ").simplifiedComparisonKey().lowercase()
        return words.isNotEmpty() && words.all { it in text }
    }
}

@Composable
internal fun settingsSearchIndex(state: PluginHomeState, host: HostDescriptor): List<SettingsSearchItem> {
    val languageTags = currentFontLanguageTags()
    val fontState by koinInject<FontSettingsStore>().state.collectAsState()
    return listOf(
    SettingsSearchItem("browse.merge", SettingsSection.BROWSE, "browse.display", stringResource(Res.string.settings_merge_duplicates), stringResource(Res.string.settings_merge_duplicates_description)),
    SettingsSearchItem("browse.nsfw", SettingsSection.BROWSE, "browse.content", stringResource(Res.string.more_show_nsfw), stringResource(Res.string.more_nsfw_description)),
    SettingsSearchItem("plugins.sources", SettingsSection.PLUGINS, "plugins.manage", stringResource(Res.string.home_manage_sources), stringResource(Res.string.settings_experience_sources_summary)),
    SettingsSearchItem("plugins.updates", SettingsSection.PLUGINS, "plugins.updates",
        stringResource(Res.string.plugin_updates_title), stringResource(Res.string.plugin_updates_summary),
        listOf(stringResource(Res.string.settings_experience_updates_action), stringResource(Res.string.settings_experience_updates_summary))),
    SettingsSearchItem("images.readerPrefetch", SettingsSection.IMAGES, "images", stringResource(Res.string.images_reader_prefetch), ""),
    SettingsSearchItem("images.fit", SettingsSection.IMAGES, "images", stringResource(Res.string.images_default_fit), ""),
    SettingsSearchItem("images.pageFade", SettingsSection.IMAGES, "images", stringResource(Res.string.images_page_fade), ""),
    SettingsSearchItem("images.preview", SettingsSection.IMAGES, "images", stringResource(Res.string.images_preview), ""),
    SettingsSearchItem("images.cacheBudget", SettingsSection.IMAGES, "images", stringResource(Res.string.images_cache_budget), ""),
    SettingsSearchItem("images.clearCache", SettingsSection.IMAGES, "images", stringResource(Res.string.images_clear_cache), ""),
    SettingsSearchItem("appearance.theming", SettingsSection.APPEARANCE, "appearance.theming", stringResource(Res.string.goal_settings_theme_title), stringResource(Res.string.goal_settings_theme_summary),
        listOf(stringResource(Res.string.appearance_mode_system), stringResource(Res.string.appearance_mode_light), stringResource(Res.string.appearance_mode_dark))),
    SettingsSearchItem("appearance.mode", SettingsSection.THEMING, "appearance.theming", stringResource(Res.string.appearance_mode), "", listOf(stringResource(Res.string.appearance_mode_system), stringResource(Res.string.appearance_mode_light), stringResource(Res.string.appearance_mode_dark))),
    SettingsSearchItem("appearance.presets", SettingsSection.THEMING, "appearance.theming", stringResource(Res.string.appearance_presets), "",
        availableThemePresets().map { presetTitle(it) }),
    SettingsSearchItem("appearance.glass", SettingsSection.THEMING, "appearance.theming", stringResource(Res.string.appearance_glass),
        stringResource(Res.string.appearance_glass_hint), glassChoices().map { it.second }),
    SettingsSearchItem("appearance.custom_colors", SettingsSection.THEMING, "appearance.theming", stringResource(Res.string.appearance_custom_colors), stringResource(Res.string.appearance_custom_hint), listOf(
        stringResource(Res.string.appearance_primary), stringResource(Res.string.appearance_secondary), stringResource(Res.string.appearance_tertiary),
        stringResource(Res.string.appearance_hue), stringResource(Res.string.appearance_saturation), stringResource(Res.string.appearance_brightness), stringResource(Res.string.appearance_apply_custom))),
    SettingsSearchItem("appearance.script", SettingsSection.APPEARANCE, "appearance.script",
        stringResource(Res.string.script_title), stringResource(Res.string.script_description),
        listOf("OpenCC", "简繁转换", "繁简转换", "简转繁", "繁转简", "繁体中文", "简体中文", "Chinese", "Simplified", "Traditional")),
    SettingsSearchItem("appearance.fonts", SettingsSection.APPEARANCE, "appearance.fonts", stringResource(Res.string.goal_settings_font_title), stringResource(Res.string.goal_settings_font_summary)),
    SettingsSearchItem("appearance.motion", SettingsSection.APPEARANCE, "appearance.motion", stringResource(Res.string.motion_settings_title), stringResource(Res.string.motion_settings_summary),
        listOf(stringResource(Res.string.motion_pace_title), stringResource(Res.string.motion_page_title), stringResource(Res.string.motion_theme_title))),
    SettingsSearchItem("motion.pace", SettingsSection.MOTION, "motion.pace", stringResource(Res.string.motion_pace_title), stringResource(Res.string.motion_pace_description),
        listOf(stringResource(Res.string.motion_pace_off), stringResource(Res.string.motion_pace_quick),
            stringResource(Res.string.motion_pace_standard), stringResource(Res.string.motion_pace_gentle),
            stringResource(Res.string.motion_custom_speed))),
    SettingsSearchItem("motion.page", SettingsSection.MOTION, "motion.page", stringResource(Res.string.motion_page_title), stringResource(Res.string.motion_page_description),
        pageMotionChoices().map { it.second }),
    SettingsSearchItem("motion.theme", SettingsSection.MOTION, "motion.theme", stringResource(Res.string.motion_theme_title), stringResource(Res.string.motion_theme_reveal_description),
        themeMotionChoices().map { it.second }),
    SettingsSearchItem("motion.text", SettingsSection.MOTION, "motion.text", stringResource(Res.string.motion_text_title), "",
        textMotionChoices().map { it.second }),
    SettingsSearchItem("motion.icon", SettingsSection.MOTION, "motion.icon", stringResource(Res.string.motion_icon_title), "",
        iconMotionChoices().map { it.second }),
    SettingsSearchItem("motion.layout", SettingsSection.MOTION, "motion.layout", stringResource(Res.string.motion_layout_title), "",
        layoutMotionChoices().map { it.second }),
    SettingsSearchItem("motion.panel", SettingsSection.MOTION, "motion.panel", stringResource(Res.string.motion_panel_title), "",
        panelMotionChoices().map { it.second }),
    SettingsSearchItem("security.signatures", SettingsSection.SECURITY, "security", stringResource(Res.string.settings_experience_signature_title), stringResource(Res.string.settings_experience_signature_summary)),
    SettingsSearchItem("security.http", SettingsSection.SECURITY, "security", stringResource(Res.string.settings_experience_network_title), stringResource(Res.string.settings_experience_network_summary)),
    SettingsSearchItem("about.version", SettingsSection.ABOUT, "about", stringResource(Res.string.settings_about),
        stringResource(Res.string.settings_experience_app_version, host.appVersion), listOf(stringResource(Res.string.app_name))),
    SettingsSearchItem("about.project", SettingsSection.ABOUT, "about", stringResource(Res.string.settings_project), "github.com/evilo-dev/evilo"),
    SettingsSearchItem("about.licenses", SettingsSection.ABOUT, "about.licenses", stringResource(Res.string.settings_experience_open_source), stringResource(Res.string.settings_experience_open_source_summary),
        listOf(stringResource(Res.string.settings_licenses)), destination = HomePage.Libraries),
    SettingsSearchItem("about.font_license", SettingsSection.ABOUT, "about.licenses", stringResource(Res.string.settings_font_license), stringResource(Res.string.settings_license_description)),
    SettingsSearchItem("about.dictionary", SettingsSection.ABOUT, "about.licenses", stringResource(Res.string.settings_about_dictionary),
        stringResource(Res.string.settings_about_dictionary_credit), listOf("OpenCC", "Apache-2.0")),
    SettingsSearchItem("fonts.application", SettingsSection.FONTS, "fonts", stringResource(Res.string.goal_settings_font_title), stringResource(Res.string.goal_settings_font_summary)),
    SettingsSearchItem("data.export", SettingsSection.DATA, "data", stringResource(Res.string.backup_export_title), stringResource(Res.string.backup_export_summary)),
    SettingsSearchItem("data.import_merge", SettingsSection.DATA, "data", stringResource(Res.string.backup_import_merge_title), stringResource(Res.string.backup_import_merge_summary)),
    SettingsSearchItem("data.import_replace", SettingsSection.DATA, "data", stringResource(Res.string.backup_import_replace_title), stringResource(Res.string.backup_import_replace_summary)),
    SettingsSearchItem("data.stats", SettingsSection.DATA, "data", stringResource(Res.string.stats_title), stringResource(Res.string.stats_summary), destination = HomePage.Statistics),
    SettingsSearchItem("data.downloads", SettingsSection.DATA, "data", stringResource(Res.string.downloads_title), stringResource(Res.string.downloads_summary), destination = HomePage.Downloads),
) + fontState.catalog.map { font ->
        val text = font.text(languageTags)
        SettingsSearchItem("font.${font.id}", SettingsSection.FONTS, "fonts",
            if (font.isSystem) stringResource(Res.string.font_system_default) else text.name,
            if (font.isSystem) stringResource(Res.string.font_system_description) else text.description,
            listOf(text.author, stringResource(Res.string.font_apply), stringResource(Res.string.font_download), stringResource(Res.string.fonts_update_download)))
    }
}
