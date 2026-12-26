@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.appearance

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppearanceSettingsStoreTest {
    @Test
    fun failedWritesKeepPreviousPaletteAndLaterSelectionClearsError() = runTest {
        val repository = ControlledRepository()
        val store = AppearanceSettingsStore(repository, backgroundScope)
        try {
            store.initialize()
            repository.failWrites = true
            store.dispatch(AppearanceSettingsIntent.SelectPreset(ThemePreset.LAVENDER))
            runCurrent()
            assertEquals(ThemePreset.MONOCHROME, store.state.value.settings.preset)
            assertEquals("Write failed.", store.state.value.error)
            assertFalse(store.state.value.saving)
            assertEquals(1L, store.state.value.revision)
            repository.failWrites = false
            store.dispatch(AppearanceSettingsIntent.ApplyCustomColors(CustomThemeColors(1, 2, 3)))
            runCurrent()
            assertEquals(ThemePreset.CUSTOM, store.state.value.settings.preset)
            store.dispatch(AppearanceSettingsIntent.SelectMode(ThemeMode.LIGHT))
            runCurrent()
            assertEquals(CustomThemeColors(1, 2, 3), store.state.value.settings.customColors)
            assertEquals(ThemeMode.LIGHT, store.state.value.settings.mode)
            assertEquals(3L, store.state.value.revision)
            assertNull(store.state.value.error)
        } finally { store.close() }
    }

    @Test
    fun closeWaitsForAcknowledgedWriteAndIgnoresLaterIntents() = runTest {
        val repository = ControlledRepository()
        val gate = CompletableDeferred<Unit>()
        repository.writeGate = gate
        val store = AppearanceSettingsStore(repository, backgroundScope)
        store.initialize()
        store.dispatch(AppearanceSettingsIntent.SelectMode(ThemeMode.DARK))
        runCurrent()
        assertTrue(store.state.value.saving)
        assertEquals(ThemeMode.SYSTEM, store.state.value.settings.mode)
        val closing = launch { store.close() }
        runCurrent()
        assertFalse(closing.isCompleted)
        gate.complete(Unit)
        closing.join()
        assertEquals(ThemeMode.DARK, store.state.value.settings.mode)
        assertEquals(store.state.value.settings, repository.appearanceSettings.value)
        store.dispatch(AppearanceSettingsIntent.SelectMode(ThemeMode.LIGHT))
        runCurrent()
        assertEquals(ThemeMode.DARK, store.state.value.settings.mode)
    }

    @Test
    fun motionSettingsPersistAndResetWithoutTouchingTheme() = runTest {
        val repository = ControlledRepository()
        val store = AppearanceSettingsStore(repository, backgroundScope)
        try {
            store.initialize()
            store.dispatch(AppearanceSettingsIntent.SelectPreset(ThemePreset.OCEAN))
            runCurrent()
            store.dispatch(AppearanceSettingsIntent.SelectMotionPace(MotionPace.GENTLE))
            runCurrent()
            store.dispatch(AppearanceSettingsIntent.SelectPageTransition(PageTransitionStyle.FADE))
            runCurrent()
            store.dispatch(AppearanceSettingsIntent.SelectThemeReveal(false))
            runCurrent()
            assertEquals(MotionPace.GENTLE, store.state.value.settings.motionPace)
            assertEquals(PageTransitionStyle.FADE, store.state.value.settings.pageTransition)
            assertFalse(store.state.value.settings.themeReveal)
            assertEquals(ThemePreset.OCEAN, store.state.value.settings.preset)
            store.dispatch(AppearanceSettingsIntent.ResetMotion)
            runCurrent()
            assertEquals(MotionPace.STANDARD, store.state.value.settings.motionPace)
            assertEquals(PageTransitionStyle.SLIDE_FADE, store.state.value.settings.pageTransition)
            assertTrue(store.state.value.settings.themeReveal)
            assertEquals(ThemePreset.OCEAN, store.state.value.settings.preset)
        } finally { store.close() }
    }

    @Test
    fun initializationPreservesCancellationWithoutPublishingError() = runTest {
        val repository = object : AppearanceSettingsRepository {
            override val appearanceSettings = kotlinx.coroutines.flow.flow<AppearanceSettings> { throw CancellationException("Stopped.") }
            override suspend fun updateAppearanceSettings(update: (AppearanceSettings) -> AppearanceSettings) = update(AppearanceSettings())
        }
        val store = AppearanceSettingsStore(repository, backgroundScope)
        try {
            var cancelled = false
            try { store.initialize() } catch (_: CancellationException) { cancelled = true }
            assertTrue(cancelled)
            assertFalse(store.state.value.initialized)
            assertNull(store.state.value.error)
        } finally { store.close() }
    }

    private class ControlledRepository : AppearanceSettingsRepository {
        override val appearanceSettings = MutableStateFlow(AppearanceSettings())
        var failWrites = false
        var writeGate: CompletableDeferred<Unit>? = null
        override suspend fun updateAppearanceSettings(update: (AppearanceSettings) -> AppearanceSettings): AppearanceSettings {
            writeGate?.await()
            check(!failWrites) { "Write failed." }
            return update(appearanceSettings.value).also { appearanceSettings.value = it }
        }
    }
}
