@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.appearance

import androidx.datastore.core.CorruptionException
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesCodec
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.protobuf.ProtoBuf

class MotionSettingsTest {
    @Test
    fun channelsAndCustomSpeedRoundTripWithoutChangingOtherSettings() = runTest {
        val data = MemoryDataStore(EviloPreferences(showNsfw = true))
        val repository = EviloPreferencesRepository(data)
        val motion = MotionSettings(137, TextTransitionStyle.ZOOM, IconTransitionStyle.FADE,
            LayoutTransitionStyle.SPRING, PanelTransitionStyle.ZOOM, ThemeTransitionStyle.WIPE)
        val saved = repository.updateAppearanceSettings { it.copy(motionPace = MotionPace.CUSTOM,
            pageTransition = PageTransitionStyle.RISE, motion = motion) }
        val decoded = EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(data.data.first()))
        assertTrue(decoded.showNsfw)
        assertEquals(motion, decoded.motion)
        assertEquals(saved, EviloPreferencesRepository(MemoryDataStore(decoded)).appearanceSettings.first())
        assertEquals(100f / 137f, saved.durationScale)
        assertEquals(0f, saved.copy(motionPace = MotionPace.OFF).durationScale)
        assertEquals(0.65f, saved.copy(motionPace = MotionPace.QUICK).durationScale)
        assertEquals(MotionSettings(), EviloPreferencesCodec.decode(byteArrayOf()).motion)
    }

    @Test
    fun missingSettingsUseBounceButExplicitPopAndAllMaterialsSurviveProtobuf() {
        assertEquals(IconTransitionStyle.BOUNCE, EviloPreferencesCodec.decode(byteArrayOf()).motion.icon)
        // In a pre-Bounce record, field 3 with enum value zero explicitly selected Pop.
        assertEquals(IconTransitionStyle.POP,
            ProtoBuf.decodeFromByteArray(MotionSettings.serializer(), byteArrayOf(0x18, 0)).icon)
        for (glass in GlassStyle.entries) {
            val saved = EviloPreferences(glass = glass, pageTransition = PageTransitionStyle.OFFSET,
                motion = MotionSettings(89, TextTransitionStyle.WAVE, IconTransitionStyle.POP,
                    LayoutTransitionStyle.GLIDE, PanelTransitionStyle.BLUR_RISE, ThemeTransitionStyle.DIAMOND))
            val restored = EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(saved))
            assertEquals(saved.glass, restored.glass)
            assertEquals(saved.pageTransition, restored.pageTransition)
            assertEquals(saved.motion, restored.motion)
        }
    }

    @Test
    fun invalidMotionSpeedIsRejectedAtPersistenceAndDecodeWithoutResettingTheStore() = runTest {
        val initial = EviloPreferences(motion = MotionSettings(110))
        val data = MemoryDataStore(initial)
        val repository = EviloPreferencesRepository(data)
        for (speed in listOf(0, 49, 201, Int.MAX_VALUE)) {
            val invalid = initial.copy(motion = MotionSettings(speed))
            assertFailsWith<IllegalArgumentException> { EviloPreferencesCodec.encode(invalid) }
            assertFailsWith<IllegalArgumentException> { repository.updateAppearanceSettings { it.copy(motion = invalid.motion) } }
            val bytes = ProtoBuf.encodeToByteArray(EviloPreferences.serializer(), invalid)
            assertFailsWith<CorruptionException> { EviloPreferencesCodec.decode(bytes) }
            assertEquals(initial, data.data.first())
        }
    }

    @Test
    fun speedAndChannelIntentsApplyAfterCommitAndResetKeepsTheTheme() = runTest {
        val data = MemoryDataStore(EviloPreferences(themePreset = ThemePreset.OCEAN))
        val store = AppearanceSettingsStore(EviloPreferencesRepository(data), backgroundScope)
        try {
            store.initialize()
            val changes = listOf(
                AppearanceSettingsIntent.SelectGlass(GlassStyle.PRISM),
                AppearanceSettingsIntent.SelectPageTransition(PageTransitionStyle.CLASSIC),
                AppearanceSettingsIntent.SelectMotionSpeed(150),
                AppearanceSettingsIntent.SelectTextTransition(TextTransitionStyle.FADE),
                AppearanceSettingsIntent.SelectIconTransition(IconTransitionStyle.SLIDE),
                AppearanceSettingsIntent.SelectLayoutTransition(LayoutTransitionStyle.LINEAR),
                AppearanceSettingsIntent.SelectPanelTransition(PanelTransitionStyle.NONE),
                AppearanceSettingsIntent.SelectThemeTransition(ThemeTransitionStyle.WIPE),
            )
            changes.forEach { store.dispatch(it); runCurrent() }
            assertEquals(MotionSettings(150, TextTransitionStyle.FADE, IconTransitionStyle.SLIDE,
                LayoutTransitionStyle.LINEAR, PanelTransitionStyle.NONE, ThemeTransitionStyle.WIPE), store.state.value.settings.motion)
            assertEquals(MotionPace.CUSTOM, store.state.value.settings.motionPace)
            store.dispatch(AppearanceSettingsIntent.SelectMotionSpeed(250)); runCurrent()
            assertEquals(150, store.state.value.settings.motion.speedPercent)
            store.dispatch(AppearanceSettingsIntent.ResetMotion); runCurrent()
            assertEquals(MotionSettings(), store.state.value.settings.motion)
            assertEquals(MotionPace.STANDARD, store.state.value.settings.motionPace)
            assertEquals(ThemePreset.OCEAN, store.state.value.settings.preset)
            assertEquals(GlassStyle.PRISM, store.state.value.settings.glass)
            assertEquals(GlassStyle.PRISM, data.data.first().glass)
            assertEquals(IconTransitionStyle.BOUNCE, store.state.value.settings.motion.icon)
            assertEquals(PageTransitionStyle.SLIDE_FADE, store.state.value.settings.pageTransition)
            assertEquals(1L, store.state.value.resetSuccessCount)
        } finally { store.close() }
    }
}
