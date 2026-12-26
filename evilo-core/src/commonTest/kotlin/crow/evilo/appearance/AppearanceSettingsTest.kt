@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package crow.evilo.appearance

import androidx.datastore.core.CorruptionException
import crow.evilo.feature.reader.ReaderSettings
import crow.evilo.model.MediaKind
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesCodec
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.PluginValues
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppearanceSettingsTest {
    @Test
    fun modesResolveSystemPreferenceWithoutChangingStoredMode() {
        assertFalse(AppearanceSettings().usesDarkTheme(false))
        assertTrue(AppearanceSettings().usesDarkTheme(true))
        for (system in listOf(false, true)) {
            assertFalse(AppearanceSettings(mode = ThemeMode.LIGHT).usesDarkTheme(system))
            assertTrue(AppearanceSettings(mode = ThemeMode.DARK).usesDarkTheme(system))
        }
    }

    @Test
    fun customRgbParsingRejectsAlphaIncompleteAndNonHexValues() {
        assertEquals(0x006A6B, parseThemeColor(" #006a6b "))
        assertEquals(0xFFFFFF, parseThemeColor("FFFFFF"))
        assertEquals(0, parseThemeColor("000000"))
        for (invalid in listOf("", "#ABC", "#FF006A6B", "#006A6G", "-00001", "0x1234")) {
            assertNull(parseThemeColor(invalid))
        }
        assertEquals("#00000A", themeColorHex(10))
    }

    @Test
    fun fieldsNineThroughTwelveRoundTripWithoutChangingFontPluginAndBrowseState() = runTest {
        val initial = EviloPreferences(selectedKind = MediaKind.NOVEL, showNsfw = true,
            pluginValues = mapOf("one" to PluginValues(4, mapOf("key" to "retained"))),
            selectedFontId = "hanchan-half-round", downloadedFontDigests = mapOf("hanchan-half-round" to "a".repeat(64)))
        val data = MemoryDataStore(initial)
        val preferences = EviloPreferencesRepository(data)
        val appearance = AppearanceSettings(ThemeMode.DARK, ThemePreset.CUSTOM, CustomThemeColors(0xFFFFFF, 0, 0x123456))
        preferences.updateAppearanceSettings { appearance }
        val reader = ReaderSettings(textSizeSp = 24)
        preferences.setReaderSettings(reader)
        val restored = EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(data.data.first()))
        assertEquals(initial.copy(themeMode = appearance.mode, themePreset = appearance.preset,
            customThemeColors = appearance.customColors, readerSettings = reader), restored)
        val reopened = EviloPreferencesRepository(MemoryDataStore(restored))
        assertEquals(appearance, reopened.appearanceSettings.first())
        assertEquals(reader, reopened.readerSettings.first())
        reopened.updateAppearanceSettings { it.copy(preset = ThemePreset.DYNAMIC) }
        assertEquals(appearance.customColors, reopened.appearanceSettings.first().customColors)
    }

    @Test
    fun legacyFieldsRestoreSystemTealAndReaderDefaults() {
        val legacy = BeforeAppearance(selectedFontId = "hanchan-half-round")
        val bytes = ProtoBuf { encodeDefaults = true }.encodeToByteArray(BeforeAppearance.serializer(), legacy)
        val restored = EviloPreferencesCodec.decode(bytes)
        assertEquals(ThemeMode.SYSTEM, restored.themeMode)
        assertEquals(ThemePreset.TEAL, restored.themePreset)
        assertEquals(CustomThemeColors(), restored.customThemeColors)
        assertEquals(MotionPace.STANDARD, restored.motionPace)
        assertTrue(restored.themeReveal)
        assertEquals(ReaderSettings(), restored.readerSettings)
        assertEquals("hanchan-half-round", restored.selectedFontId)
    }

    @Test
    fun motionPreferencesRoundTripAndResetWithOtherAppearanceFields() = runTest {
        val data = MemoryDataStore(EviloPreferences())
        val preferences = EviloPreferencesRepository(data)
        val updated = preferences.updateAppearanceSettings {
            it.copy(motionPace = MotionPace.GENTLE, pageTransition = PageTransitionStyle.FADE, themeReveal = false)
        }
        assertEquals(MotionPace.GENTLE, updated.motionPace)
        assertEquals(PageTransitionStyle.FADE, updated.pageTransition)
        assertFalse(updated.themeReveal)
        val restored = EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(data.data.first()))
        assertEquals(MotionPace.GENTLE, restored.motionPace)
        assertEquals(PageTransitionStyle.FADE, restored.pageTransition)
        assertFalse(restored.themeReveal)
        val reopened = EviloPreferencesRepository(MemoryDataStore(restored))
        assertEquals(updated, reopened.appearanceSettings.first())
        val cleared = reopened.updateAppearanceSettings {
            it.copy(motionPace = MotionPace.OFF, pageTransition = PageTransitionStyle.NONE, themeReveal = true)
        }
        assertEquals(MotionPace.OFF, cleared.motionPace)
        assertEquals(PageTransitionStyle.NONE, cleared.pageTransition)
        assertTrue(cleared.themeReveal)
    }

    @Test
    fun invalidRgbValuesAreNotSavedOrSilentlyReset() = runTest {
        val initial = EviloPreferences()
        val data = MemoryDataStore(initial)
        val repository = EviloPreferencesRepository(data)
        assertFailsWith<IllegalArgumentException> {
            repository.updateAppearanceSettings { it.copy(customColors = CustomThemeColors(primary = -1)) }
        }
        assertEquals(initial, data.data.first())
        val invalid = initial.copy(customThemeColors = CustomThemeColors(tertiary = 0x1000000))
        assertFailsWith<IllegalArgumentException> { EviloPreferencesCodec.encode(invalid) }
        val bytes = ProtoBuf { encodeDefaults = true }.encodeToByteArray(EviloPreferences.serializer(), invalid)
        assertFailsWith<CorruptionException> { EviloPreferencesCodec.decode(bytes) }
    }

    @Serializable
    private data class BeforeAppearance(
        @ProtoNumber(1) val schemaVersion: Int = 1,
        @ProtoNumber(2) val selectedKind: MediaKind = MediaKind.MANGA,
        @ProtoNumber(3) val showNsfw: Boolean = false,
        @ProtoNumber(4) val pluginValues: Map<String, PluginValues> = emptyMap(),
        @ProtoNumber(5) val mergeDuplicatePlugins: Boolean = true,
        @ProtoNumber(6) val preferredInstallations: Map<String, String> = emptyMap(),
        @ProtoNumber(7) val selectedFontId: String = "system",
        @ProtoNumber(8) val downloadedFontDigests: Map<String, String> = emptyMap(),
    )
}
