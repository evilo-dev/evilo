package crow.evilo.feature.reader

import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesCodec
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CatalogDisplaySettingsTest {
    @Test
    fun defaultIsTwoColumnsWithoutLookahead() {
        assertEquals(CatalogDisplaySettings(CatalogLayout.GRID, 2, 0), CatalogDisplayPreferences().effective("source:one"))
        assertTrue(CatalogDisplayPreferences().usesGlobal("source:one"))
        assertEquals(CatalogCardTitleLayout.OVERLAY, CatalogDisplaySettings().cardTitleLayout)
    }

    @Test
    fun legacyPreferencesWithoutTitleLayoutDecodeToOnCoverDefault() {
        val decoded = EviloPreferencesCodec.decode(byteArrayOf())
        assertEquals(CatalogCardTitleLayout.OVERLAY, decoded.catalogDisplaySettings.cardTitleLayout,
            "Older preferences without the card title field must upgrade to on-cover titles.")
        assertEquals(CatalogCardTitleLayout.OVERLAY,
            CatalogDisplayPreferences(decoded.catalogDisplaySettings, decoded.catalogDisplayOverrides)
                .effective("source-a:one").cardTitleLayout)
    }

    @Test
    fun oldSettingsShowTitlesImmediatelyAndPlaceholderChoicesAreSourceQualified() {
        val old = EviloPreferencesCodec.decode(byteArrayOf()).catalogDisplaySettings
        assertEquals(false, old.titleWithCover)
        assertEquals(CatalogCoverPlaceholder.SHIMMER, old.coverPlaceholder)
        assertEquals(CatalogDisplaySettings.FollowTheme, old.coverColorRgb)
        assertTrue(old.animateCover)
        assertFalse(old.copy(coverColorRgb = -2).isValid())
        assertFalse(old.copy(coverColorRgb = 0x1000000).isValid())
        for (style in CatalogCoverPlaceholder.entries) {
            val local = old.copy(titleWithCover = true, coverPlaceholder = style, coverColorRgb = 0x294B6A, animateCover = false)
            val input = EviloPreferences(catalogDisplayOverrides = mapOf("source-a:one" to local))
            val restored = EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(input))
            assertEquals(old, restored.catalogDisplaySettings)
            assertEquals(local, restored.catalogDisplayOverrides["source-a:one"])
        }
    }

    @Test
    fun cardTitleLayoutRoundTripsForGlobalAndSourceOverrides() {
        val global = CatalogDisplaySettings(
            layout = CatalogLayout.GRID,
            columns = 3,
            preloadCovers = 2,
            detailHeaderMode = DetailHeaderMode.COMPACT,
            cardTitleLayout = CatalogCardTitleLayout.BELOW,
        )
        val local = CatalogDisplaySettings(cardTitleLayout = CatalogCardTitleLayout.OVERLAY)
        val stored = EviloPreferences(
            catalogDisplaySettings = global,
            catalogDisplayOverrides = mapOf("source-a:one" to local),
        )
        val restored = EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(stored))
        val preferences = CatalogDisplayPreferences(restored.catalogDisplaySettings, restored.catalogDisplayOverrides)
        assertEquals(CatalogCardTitleLayout.BELOW, preferences.effective("source-b:one").cardTitleLayout)
        assertEquals(CatalogCardTitleLayout.OVERLAY, preferences.effective("source-a:one").cardTitleLayout)
        assertEquals(CatalogCardTitleLayout.BELOW, preferences.global.cardTitleLayout)
    }

    @Test
    fun coverRadiusDefaultsAndRoundTripsPerInstallationWithBounds() {
        assertEquals(16, EviloPreferencesCodec.decode(byteArrayOf()).catalogDisplaySettings.coverRadiusDp)
        val stored = EviloPreferences(catalogDisplaySettings = CatalogDisplaySettings(coverRadiusDp = 28),
            catalogDisplayOverrides = mapOf("source-a:one" to CatalogDisplaySettings(coverRadiusDp = 0)))
        val restored = EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(stored))
        assertEquals(28, restored.catalogDisplaySettings.coverRadiusDp)
        assertEquals(0, restored.catalogDisplayOverrides.getValue("source-a:one").coverRadiusDp)
        for (invalid in listOf(-1, 29)) assertFailsWith<IllegalArgumentException> {
            EviloPreferencesCodec.encode(stored.copy(catalogDisplaySettings = CatalogDisplaySettings(coverRadiusDp = invalid)))
        }
    }

    @Test
    fun overridesAreSourceQualifiedAndRoundTrip() {
        val global = CatalogDisplaySettings(CatalogLayout.GRID, 3, 2)
        val local = CatalogDisplaySettings(CatalogLayout.LIST, 2, 4)
        val stored = EviloPreferences(catalogDisplaySettings = global, catalogDisplayOverrides = mapOf("source-a:one" to local))
        val restored = EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(stored))
        val preferences = CatalogDisplayPreferences(restored.catalogDisplaySettings, restored.catalogDisplayOverrides)
        assertEquals(local, preferences.effective("source-a:one"))
        assertEquals(global, preferences.effective("source-b:one"))
        assertFalse(preferences.usesGlobal("source-a:one"))
        assertTrue(preferences.usesGlobal("source-b:one"))
    }

    @Test
    fun detailScrollingDefaultsToWholePageAndRespectsTheInstallationScope() {
        assertEquals(DetailScrollMode.PAGE, EviloPreferencesCodec.decode(byteArrayOf()).catalogDisplaySettings.detailScrollMode)
        for (mode in DetailScrollMode.entries) {
            val global = CatalogDisplaySettings(detailScrollMode = DetailScrollMode.PIN_TAGS)
            val stored = EviloPreferences(catalogDisplaySettings = global, catalogDisplayOverrides = mapOf(
                "source-a:one" to global.copy(detailScrollMode = mode)))
            val restored = EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(stored))
            val preferences = CatalogDisplayPreferences(restored.catalogDisplaySettings, restored.catalogDisplayOverrides)
            assertEquals(mode, preferences.effective("source-a:one").detailScrollMode)
            assertEquals(DetailScrollMode.PIN_TAGS, preferences.effective("source-b:one").detailScrollMode)
        }
    }

    @Test
    fun detailsDefaultToFullWidthAndCompactModeRetainsItsSourceScope() {
        assertEquals(DetailHeaderMode.FULL_WIDTH, CatalogDisplaySettings().detailHeaderMode)
        val local = CatalogDisplaySettings(detailHeaderMode = DetailHeaderMode.COMPACT)
        val restored = EviloPreferencesCodec.decode(EviloPreferencesCodec.encode(
            EviloPreferences(catalogDisplayOverrides = mapOf("source-a:one" to local))))
        val preferences = CatalogDisplayPreferences(restored.catalogDisplaySettings, restored.catalogDisplayOverrides)
        assertEquals(DetailHeaderMode.COMPACT, preferences.effective("source-a:one").detailHeaderMode)
        assertEquals(DetailHeaderMode.FULL_WIDTH, preferences.effective("source-b:one").detailHeaderMode)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun switchingScopeKeepsLocalAndGlobalWritesSeparate() = runTest {
        val store = CatalogDisplaySettingsStore(EviloPreferencesRepository(MemoryDataStore(EviloPreferences())), backgroundScope)
        store.initialize()
        store.dispatch(CatalogDisplaySettingsIntent.Update("source-a:one", CatalogDisplaySettings(columns = 3)))
        runCurrent()
        store.dispatch(CatalogDisplaySettingsIntent.UseGlobal("source-a:one", false))
        runCurrent()
        store.dispatch(CatalogDisplaySettingsIntent.Update("source-a:one", CatalogDisplaySettings(CatalogLayout.LIST, 2, 4)))
        runCurrent()
        assertEquals(CatalogLayout.LIST, store.state.value.preferences.effective("source-a:one").layout)
        assertEquals(3, store.state.value.preferences.effective("source-b:one").columns)
        store.dispatch(CatalogDisplaySettingsIntent.UseGlobal("source-a:one", true))
        runCurrent()
        assertTrue(store.state.value.preferences.usesGlobal("source-a:one"))
        assertEquals(3, store.state.value.preferences.effective("source-a:one").columns)
        store.close()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun titleLayoutFollowsGlobalAndLocalScopeTransitions() = runTest {
        val store = CatalogDisplaySettingsStore(
            EviloPreferencesRepository(MemoryDataStore(EviloPreferences())),
            backgroundScope,
        )
        store.initialize()
        store.dispatch(CatalogDisplaySettingsIntent.Update(
            "source-a:one",
            CatalogDisplaySettings(cardTitleLayout = CatalogCardTitleLayout.BELOW),
        ))
        runCurrent()
        assertEquals(CatalogCardTitleLayout.BELOW,
            store.state.value.preferences.effective("source-b:one").cardTitleLayout,
            "Global title layout must propagate to sources using the global scope.")
        assertEquals(CatalogCardTitleLayout.BELOW,
            store.state.value.preferences.effective("source-a:one").cardTitleLayout)

        store.dispatch(CatalogDisplaySettingsIntent.UseGlobal("source-a:one", false))
        runCurrent()
        store.dispatch(CatalogDisplaySettingsIntent.Update(
            "source-a:one",
            CatalogDisplaySettings(cardTitleLayout = CatalogCardTitleLayout.OVERLAY),
        ))
        runCurrent()
        assertEquals(CatalogCardTitleLayout.OVERLAY,
            store.state.value.preferences.effective("source-a:one").cardTitleLayout)
        assertEquals(CatalogCardTitleLayout.BELOW,
            store.state.value.preferences.effective("source-b:one").cardTitleLayout,
            "Local title layout must not overwrite the global preference.")
        assertFalse(store.state.value.preferences.usesGlobal("source-a:one"))

        store.dispatch(CatalogDisplaySettingsIntent.UseGlobal("source-a:one", true))
        runCurrent()
        assertTrue(store.state.value.preferences.usesGlobal("source-a:one"))
        assertEquals(CatalogCardTitleLayout.BELOW,
            store.state.value.preferences.effective("source-a:one").cardTitleLayout,
            "Returning to global must restore the global title layout.")
        store.close()
    }

    @Test
    fun codecRejectsUnboundedOrInvalidDisplayPreferences() {
        assertFailsWith<IllegalArgumentException> {
            EviloPreferencesCodec.encode(EviloPreferences(catalogDisplaySettings = CatalogDisplaySettings(columns = 4)))
        }
        assertFailsWith<IllegalArgumentException> {
            EviloPreferencesCodec.encode(EviloPreferences(catalogDisplaySettings = CatalogDisplaySettings(preloadCovers = 100)))
        }
        assertFailsWith<IllegalArgumentException> {
            EviloPreferencesCodec.encode(EviloPreferences(catalogDisplayOverrides = mapOf("url-not-installation" to CatalogDisplaySettings())))
        }
    }
}
