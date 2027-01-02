package crow.evilo.feature.settings

import androidx.compose.ui.unit.dp
import crow.evilo.feature.browse.HomePage
import crow.evilo.feature.browse.SettingsSection
import crow.evilo.font.EviloFont
import crow.evilo.font.EviloFontFile
import crow.evilo.font.FontCatalog
import crow.evilo.font.FontSettingsState
import crow.evilo.ui.EviloLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsSearchItemTest {
    @Test
    fun indexedRowsUseTheirDeclaredRouteAndLazyGroup() {
        val theme = SettingsSearchItem("appearance.mode", SettingsSection.THEMING, "appearance.theming", "Light and dark mode", "")
        assertEquals(HomePage.Settings(SettingsSection.THEMING), theme.destination)
        assertEquals(listOf("appearance.theming"), settingsLazyKeys(theme.section))
        assertTrue(theme.matches(" DARK mode "))
        assertFalse(theme.matches(""))
        assertFalse(theme.matches("dark font"))
        val libraries = SettingsSearchItem("about.licenses", SettingsSection.ABOUT, "about.licenses", "Open-source libraries", "Licenses",
            destination = HomePage.Libraries)
        assertEquals(HomePage.Libraries, libraries.destination)
        assertTrue(libraries.matches("source licenses"))
    }

    @Test
    fun fontRowsDistinguishDownloadCancelRetryAndApply() {
        val font = EviloFont("test-font", "Test font", files = listOf(
            EviloFontFile("test.ttf", emptyList(), 1024, "a".repeat(64))))
        val state = FontSettingsState(catalog = listOf(font), initialized = true)
        assertEquals(FontRowAction.APPLIED, fontRowAction(state, FontCatalog.SYSTEM_ID))
        assertEquals(FontRowAction.DOWNLOAD, fontRowAction(state, font.id))
        assertEquals(FontRowAction.CANCEL, fontRowAction(state.copy(downloadingId = font.id), font.id))
        assertEquals(FontRowAction.RETRY_DOWNLOAD, fontRowAction(state.copy(errors = mapOf(font.id to "Failed")), font.id))
        val ready = state.copy(readyIds = state.readyIds + font.id, readyFonts = mapOf(font.id to font))
        assertEquals(FontRowAction.APPLY, fontRowAction(ready, font.id))
        assertEquals(FontRowAction.APPLYING, fontRowAction(ready.copy(applyingId = font.id), font.id))
        val selected = ready.copy(selectedId = font.id, selectedFont = font)
        assertEquals(FontRowAction.APPLIED, fontRowAction(selected, font.id))
        assertEquals(FontRowAction.APPLY, fontRowAction(ready.copy(errors = mapOf(font.id to "Apply failed")), font.id))
        assertEquals(FontRowAction.DOWNLOAD_UPDATE, fontRowAction(selected.copy(updateIds = setOf(font.id)), font.id))
        assertEquals(FontRowAction.RETRY_DOWNLOAD,
            fontRowAction(selected.copy(updateIds = setOf(font.id), errors = mapOf(font.id to "Update failed")), font.id))
        assertEquals(FontRowAction.APPLIED,
            fontRowAction(selected.copy(unavailableIds = setOf(font.id)), font.id))
        assertEquals(FontRowAction.NONE, fontRowAction(state.copy(unavailableIds = setOf(font.id)), font.id))
        val updated = font.copy(files = listOf(font.files.single().copy(sha256 = "b".repeat(64))))
        assertEquals(FontRowAction.APPLY, fontRowAction(selected.copy(readyFonts = mapOf(font.id to updated)), font.id))
    }

    @Test
    fun imageCacheLabelsUseBinaryUnitsAndReadableZero() {
        assertEquals("0 KiB", imageCacheSizeLabel(0))
        assertEquals("1 KiB", imageCacheSizeLabel(1))
        assertEquals("1024 KiB", imageCacheSizeLabel(1_048_575))
        assertEquals("1.0 MiB", imageCacheSizeLabel(1_048_576))
        assertEquals("1.5 MiB", imageCacheSizeLabel(1_572_864))
        assertEquals("64.0 MiB", imageCacheSizeLabel(64L * 1024 * 1024))
    }

    @Test
    fun themingAndFontsRemainNestedRatherThanExtraRootCategories() {
        assertEquals(listOf(SettingsSection.APPEARANCE, SettingsSection.BROWSE, SettingsSection.PLUGINS,
            SettingsSection.IMAGES, SettingsSection.DATA, SettingsSection.SECURITY, SettingsSection.ABOUT), settingsHomeSections)
        assertEquals(listOf("about", "about.licenses"), settingsLazyKeys(SettingsSection.ABOUT))
        assertFalse(SettingsSection.THEMING in settingsHomeSections)
        assertFalse(SettingsSection.FONTS in settingsHomeSections)
        assertFalse(SettingsSection.MOTION in settingsHomeSections)
        assertEquals(listOf("appearance.theming", "appearance.script", "appearance.fonts", "appearance.motion"),
            settingsLazyKeys(SettingsSection.APPEARANCE))
        assertEquals(listOf("motion.pace", "motion.page", "motion.theme", "motion.text", "motion.icon", "motion.layout", "motion.panel"),
            settingsLazyKeys(SettingsSection.MOTION))
    }

    @Test
    fun settingsHorizontalPaddingCentersContentOnWideViewportsOnly() {
        assertEquals(EviloLayout.PagePadding, settingsHorizontalPadding(400.dp, EviloLayout.ReaderMaxWidth))
        assertEquals(EviloLayout.WidePagePadding, settingsHorizontalPadding(860.dp, EviloLayout.ReaderMaxWidth))
        assertEquals(190.dp, settingsHorizontalPadding(1280.dp, EviloLayout.ReaderMaxWidth))
        assertEquals(120.dp, settingsHorizontalPadding(1440.dp, EviloLayout.ContentMaxWidth))
    }
}
