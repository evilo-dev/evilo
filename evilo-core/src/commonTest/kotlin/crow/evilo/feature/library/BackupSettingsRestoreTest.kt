@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.library

import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.appearance.CustomThemeColors
import crow.evilo.appearance.GlassStyle
import crow.evilo.appearance.MotionPace
import crow.evilo.appearance.PageTransitionStyle
import crow.evilo.appearance.ThemeMode
import crow.evilo.appearance.ThemePreset
import crow.evilo.feature.reader.CatalogCardTitleLayout
import crow.evilo.feature.reader.CatalogDisplayPreferences
import crow.evilo.feature.reader.CatalogDisplaySettings
import crow.evilo.feature.reader.CatalogDisplaySettingsStore
import crow.evilo.feature.reader.CatalogLayout
import crow.evilo.feature.reader.DetailHeaderMode
import crow.evilo.feature.reader.DetailScrollMode
import crow.evilo.feature.reader.ImageSettings
import crow.evilo.feature.reader.ImageSettingsStore
import crow.evilo.feature.reader.ReaderSettings
import crow.evilo.feature.reader.ReaderSettingsStore
import crow.evilo.feature.reader.ReaderWorkKey
import crow.evilo.feature.reader.ReaderWorkOverride
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.search.SearchHistory
import crow.evilo.search.SearchHistoryScope
import crow.evilo.search.SearchHistoryStore
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryMediaLibraryStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

class BackupSettingsRestoreTest {
    private val sourceAppearance = AppearanceSettings(
        mode = ThemeMode.DARK,
        preset = ThemePreset.CUSTOM,
        customColors = CustomThemeColors(0x123456, 0x234567, 0x345678),
        pageTransition = PageTransitionStyle.FADE,
        motionPace = MotionPace.GENTLE,
        themeReveal = false,
        motion = crow.evilo.appearance.MotionSettings(133,
            text = crow.evilo.appearance.TextTransitionStyle.FADE,
            icon = crow.evilo.appearance.IconTransitionStyle.SLIDE,
            theme = crow.evilo.appearance.ThemeTransitionStyle.WIPE),
        glass = GlassStyle.LIQUID,
    )
    private val sourceCatalogOverrideA = CatalogDisplaySettings(
        layout = CatalogLayout.GRID, columns = 3, preloadCovers = 2,
        detailHeaderMode = DetailHeaderMode.COMPACT, cardTitleLayout = CatalogCardTitleLayout.BELOW, coverRadiusDp = 24,
        detailScrollMode = DetailScrollMode.PIN_DESCRIPTION, titleWithCover = true,
        coverPlaceholder = crow.evilo.feature.reader.CatalogCoverPlaceholder.ORBIT, coverColorRgb = 0x25409A, animateCover = false,
    )
    private val sourceCatalogOverrideB = CatalogDisplaySettings(
        layout = CatalogLayout.LIST, columns = 2, preloadCovers = 4,
        detailHeaderMode = DetailHeaderMode.FULL_WIDTH, cardTitleLayout = CatalogCardTitleLayout.OVERLAY,
    )
    private val sourceCatalog = CatalogDisplayPreferences(
        global = CatalogDisplaySettings(
            layout = CatalogLayout.LIST, columns = 3, preloadCovers = 4,
            detailHeaderMode = DetailHeaderMode.COMPACT, cardTitleLayout = CatalogCardTitleLayout.BELOW,
            detailScrollMode = DetailScrollMode.PIN_COVER,
        ),
        overrides = mapOf("src:plug.a" to sourceCatalogOverrideA, "src:plug.b" to sourceCatalogOverrideB),
    )

    @Test
    fun exportIncludesAppearanceAndCatalogSettingsAndRestoreAppliesMergeAndReplace() = runTest {
        val source = Runtime(this)
        val target = Runtime(this)
        try {
            source.preferences.updateAppearanceSettings { sourceAppearance }
            source.preferences.updateCatalogDisplayPreferences { sourceCatalog }
            source.preferences.setReaderSettings(ReaderSettings(textSizeSp = 23, ttsSpeechRatePercent = 135))
            source.preferences.replaceReaderWorkOverrides(listOf(ReaderWorkOverride(ReaderWorkKey("src", "plug", "MANGA:m:1"))))
            source.preferences.updateSearchHistories { listOf(SearchHistory(SearchHistoryScope.GlobalMedia, listOf("dragon"))) }
            val json = source.service.exportJson()
            val document = Json.parseToJsonElement(json).jsonObject
            assertEquals(CURRENT_BACKUP_SCHEMA_VERSION, document["schemaVersion"]!!.jsonPrimitiveInt())
            val appearanceJson = assertNotNull(document["appearanceSettings"]).jsonObject
            assertEquals("DARK", appearanceJson["mode"]!!.jsonPrimitiveString())
            assertEquals("CUSTOM", appearanceJson["preset"]!!.jsonPrimitiveString())
            assertEquals("FADE", appearanceJson["pageTransition"]!!.jsonPrimitiveString())
            assertEquals("GENTLE", appearanceJson["motionPace"]!!.jsonPrimitiveString())
            assertEquals("false", appearanceJson["themeReveal"]!!.jsonPrimitiveString())
            val catalogJson = assertNotNull(document["catalogDisplayPreferences"]).jsonObject
            assertEquals(2, catalogJson["overrides"]!!.jsonArray.size)

            val localAppearance = AppearanceSettings(mode = ThemeMode.LIGHT, preset = ThemePreset.OCEAN)
            val localCatalog = CatalogDisplayPreferences(
                global = CatalogDisplaySettings(CatalogLayout.GRID, 2, 0),
                overrides = mapOf(
                    "src:plug.b" to CatalogDisplaySettings(CatalogLayout.GRID, 2, 2),
                    "src:local.plug" to CatalogDisplaySettings(layout = CatalogLayout.LIST, preloadCovers = 2),
                ),
            )
            target.preferences.updateAppearanceSettings { localAppearance }
            target.preferences.updateCatalogDisplayPreferences { localCatalog }
            target.initializeStores()
            assertEquals(localAppearance, target.appearance.state.value.settings)
            assertEquals(localCatalog, target.catalogDisplay.state.value.preferences)

            val imported = target.service.importJson(json, BackupRestoreMode.MERGE)
            assertTrue(imported.readerSettingsRestored)
            assertEquals(sourceAppearance, target.preferences.appearanceSettings.first())
            assertEquals(sourceAppearance, target.appearance.state.value.settings)
            assertEquals(sourceCatalog.global, target.catalogDisplay.state.value.preferences.global)
            assertEquals(
                sourceCatalog.overrides + mapOf("src:local.plug" to CatalogDisplaySettings(layout = CatalogLayout.LIST, preloadCovers = 2)),
                target.catalogDisplay.state.value.preferences.overrides,
                "Merge applies incoming overrides and keeps unrelated local overrides.",
            )
            assertEquals(23, target.preferences.readerSettings.first().textSizeSp)
            assertEquals(listOf(ReaderWorkOverride(ReaderWorkKey("src", "plug", "MANGA:m:1"))),
                target.preferences.readerWorkOverrides.first())
            assertEquals(listOf("dragon"), target.preferences.searchHistories.first().single().queries)

            target.service.importJson(json, BackupRestoreMode.REPLACE)
            assertEquals(sourceAppearance, target.preferences.appearanceSettings.first())
            assertEquals(sourceCatalog, target.preferences.catalogDisplayPreferences.first())
            assertEquals(sourceAppearance, target.appearance.state.value.settings)
            assertEquals(sourceCatalog, target.catalogDisplay.state.value.preferences)

            val roundTrip = target.service.prepareImport(target.service.exportJson())
            assertEquals(sourceAppearance, roundTrip.appearanceSettings)
            assertEquals(sourceCatalog, roundTrip.catalogDisplayPreferences)
        } finally {
            source.close()
            target.close()
        }
    }

    @Test
    fun schemaEightKeepsLayoutAndUsesImmediateTitlesAndShimmerForMissingCoverOptions() =
        checkLegacyCoverSettings(8, sourceCatalogOverrideA.copy(titleWithCover = false,
            coverPlaceholder = crow.evilo.feature.reader.CatalogCoverPlaceholder.SHIMMER))

    @Test
    fun schemaNineKeepsArtworkAndTitleTimingWithoutColorOrMotionOverrides() =
        checkLegacyCoverSettings(9, sourceCatalogOverrideA)

    private fun checkLegacyCoverSettings(version: Int, expected: CatalogDisplaySettings) = runTest {
        val source = Runtime(this)
        try {
            source.preferences.updateCatalogDisplayPreferences { sourceCatalog }
            val document = Json.parseToJsonElement(source.service.exportJson()).jsonObject
            val catalog = document.getValue("catalogDisplayPreferences").jsonObject
            val missing = if (version == 8) setOf("titleWithCover", "coverPlaceholder", "coverColorRgb", "animateCover")
                else setOf("coverColorRgb", "animateCover")
            fun legacy(settings: JsonObject) = JsonObject(settings - missing)
            val overrides = catalog.getValue("overrides").jsonArray.map {
                val entry = it.jsonObject
                JsonObject(entry + ("settings" to legacy(entry.getValue("settings").jsonObject)))
            }
            val old = JsonObject(document + mapOf("schemaVersion" to JsonPrimitive(version),
                "catalogDisplayPreferences" to JsonObject(catalog + mapOf(
                    "global" to legacy(catalog.getValue("global").jsonObject), "overrides" to JsonArray(overrides)))))
            source.service.importJson(old.toString(), BackupRestoreMode.REPLACE)
            val restored = source.preferences.catalogDisplayPreferences.first()
            assertEquals(sourceCatalog.global, restored.global)
            assertEquals(expected.copy(coverColorRgb = CatalogDisplaySettings.FollowTheme, animateCover = true),
                restored.effective("src:plug.a"))
            assertEquals(sourceCatalogOverrideB, restored.effective("src:plug.b"))
        } finally { source.close() }
    }

    @Test
    fun schemaSevenDefaultsOnlyTheMissingGlassAndScrollFields() = runTest {
        val source = Runtime(this)
        try {
            source.preferences.updateAppearanceSettings { sourceAppearance }
            source.preferences.updateCatalogDisplayPreferences { sourceCatalog }
            val document = Json.parseToJsonElement(source.service.exportJson()).jsonObject
            val appearance = document.getValue("appearanceSettings").jsonObject
            val catalog = document.getValue("catalogDisplayPreferences").jsonObject
            val overrides = catalog.getValue("overrides").jsonArray.map { value ->
                val entry = value.jsonObject
                JsonObject(entry + ("settings" to JsonObject(entry.getValue("settings").jsonObject - "detailScrollMode")))
            }
            val legacy = JsonObject(document + mapOf(
                "schemaVersion" to JsonPrimitive(7),
                "appearanceSettings" to JsonObject(appearance - "glass"),
                "catalogDisplayPreferences" to JsonObject(catalog + mapOf(
                    "global" to JsonObject(catalog.getValue("global").jsonObject - "detailScrollMode"),
                    "overrides" to JsonArray(overrides),
                )),
            ))
            val imported = source.service.prepareImport(legacy.toString())
            assertEquals(sourceAppearance.copy(glass = GlassStyle.SATIN), imported.appearanceSettings)
            assertEquals(sourceCatalog.copy(
                global = sourceCatalog.global.copy(detailScrollMode = DetailScrollMode.PAGE),
                overrides = sourceCatalog.overrides.mapValues { it.value.copy(detailScrollMode = DetailScrollMode.PAGE) },
            ), imported.catalogDisplayPreferences)
        } finally { source.close() }
    }

    @Test
    fun oldBackupsMissingNewFieldsPreserveCurrentAppearanceAndCatalogSettings() = runTest {
        val source = Runtime(this)
        val target = Runtime(this)
        try {
            source.preferences.updateAppearanceSettings { sourceAppearance }
            source.preferences.updateCatalogDisplayPreferences { sourceCatalog }
            val currentJson = source.service.exportJson()
            val document = Json.parseToJsonElement(currentJson).jsonObject
            val oldJson = JsonObject(
                document - "appearanceSettings" - "catalogDisplayPreferences" - "fontSelection" - "imageSettings" +
                    ("schemaVersion" to JsonPrimitive(2)),
            ).toString()
            val preview = target.service.prepareImport(oldJson)
            assertEquals(null, preview.appearanceSettings)
            assertEquals(null, preview.catalogDisplayPreferences)
            assertEquals(null, preview.fontSelection)
            assertEquals(null, preview.imageSettings)

            val localAppearance = AppearanceSettings(mode = ThemeMode.LIGHT, preset = ThemePreset.ROSE,
                customColors = CustomThemeColors(1, 2, 3), pageTransition = PageTransitionStyle.SLIDE,
                motionPace = MotionPace.QUICK, themeReveal = true)
            val localCatalog = CatalogDisplayPreferences(
                global = CatalogDisplaySettings(CatalogLayout.GRID, 2, 2),
                overrides = mapOf("src:local.plug" to CatalogDisplaySettings(layout = CatalogLayout.GRID, columns = 3)),
            )
            target.preferences.updateAppearanceSettings { localAppearance }
            target.preferences.updateCatalogDisplayPreferences { localCatalog }
            target.initializeStores()

            target.service.restore(preview, BackupRestoreMode.MERGE)
            assertEquals(localAppearance, target.preferences.appearanceSettings.first())
            assertEquals(localCatalog, target.preferences.catalogDisplayPreferences.first())
            assertEquals(localAppearance, target.appearance.state.value.settings)
            assertEquals(localCatalog, target.catalogDisplay.state.value.preferences)

            target.service.restore(preview, BackupRestoreMode.REPLACE)
            assertEquals(localAppearance, target.preferences.appearanceSettings.first())
            assertEquals(localCatalog, target.preferences.catalogDisplayPreferences.first())
            assertEquals(localAppearance, target.appearance.state.value.settings)
            assertEquals(localCatalog, target.catalogDisplay.state.value.preferences)
        } finally {
            source.close()
            target.close()
        }
    }

    @Test
    fun invalidAppearanceAndCatalogFieldsAreRejectedWithReadableErrors() = runTest {
        val source = Runtime(this)
        try {
            source.preferences.updateAppearanceSettings { sourceAppearance }
            source.preferences.updateCatalogDisplayPreferences { sourceCatalog }
            val export = source.service.exportJson()
            val document = Json.parseToJsonElement(export).jsonObject

            val appearance = document["appearanceSettings"]!!.jsonObject
            val badColors = JsonObject(appearance["customColors"]!!.jsonObject + ("primary" to JsonPrimitive(0x1000000)))
            val badColorJson = JsonObject(document + ("appearanceSettings" to JsonObject(appearance + ("customColors" to badColors)))).toString()
            val colorFailure = assertFailsWith<IllegalArgumentException> { source.service.prepareImport(badColorJson) }
            assertTrue(colorFailure.message!!.contains("custom theme colors", ignoreCase = true), colorFailure.message)

            val badSpeedJson = JsonObject(document + ("appearanceSettings" to JsonObject(appearance +
                ("motion" to JsonObject(appearance["motion"]!!.jsonObject + ("speedPercent" to JsonPrimitive(205))))))).toString()
            val speedFailure = assertFailsWith<IllegalArgumentException> { source.service.prepareImport(badSpeedJson) }
            assertTrue(speedFailure.message!!.contains("speed", ignoreCase = true), speedFailure.message)

            val badModeJson = JsonObject(document + ("appearanceSettings" to JsonObject(appearance + ("mode" to JsonPrimitive("BOGUS"))))).toString()
            val modeFailure = assertFailsWith<IllegalArgumentException> { source.service.prepareImport(badModeJson) }
            assertTrue(modeFailure.message!!.contains("Invalid backup JSON", ignoreCase = true), modeFailure.message)

            val catalog = document["catalogDisplayPreferences"]!!.jsonObject
            val global = catalog["global"]!!.jsonObject
            val badColumnsJson = JsonObject(document + ("catalogDisplayPreferences" to
                JsonObject(catalog + ("global" to JsonObject(global + ("columns" to JsonPrimitive(4))))))).toString()
            val columnsFailure = assertFailsWith<IllegalArgumentException> { source.service.prepareImport(badColumnsJson) }
            assertTrue(columnsFailure.message!!.contains("columns", ignoreCase = true), columnsFailure.message)

            val badLookaheadJson = JsonObject(document + ("catalogDisplayPreferences" to
                JsonObject(catalog + ("global" to JsonObject(global + ("preloadCovers" to JsonPrimitive(3))))))).toString()
            val lookaheadFailure = assertFailsWith<IllegalArgumentException> { source.service.prepareImport(badLookaheadJson) }
            assertTrue(lookaheadFailure.message!!.contains("lookahead", ignoreCase = true), lookaheadFailure.message)

            val overrides = catalog["overrides"]!!.jsonArray
            val badKey = JsonObject(overrides.first().jsonObject + ("installationKey" to JsonPrimitive("not-qualified")))
            val badKeyJson = JsonObject(document + ("catalogDisplayPreferences" to
                JsonObject(catalog + ("overrides" to JsonArray(listOf(badKey)))))).toString()
            val keyFailure = assertFailsWith<IllegalArgumentException> { source.service.prepareImport(badKeyJson) }
            assertTrue(keyFailure.message!!.contains("override key", ignoreCase = true), keyFailure.message)

            val duplicateJson = JsonObject(document + ("catalogDisplayPreferences" to
                JsonObject(catalog + ("overrides" to JsonArray(listOf(overrides.first(), overrides.first())))))).toString()
            val duplicateFailure = assertFailsWith<IllegalArgumentException> { source.service.prepareImport(duplicateJson) }
            assertTrue(duplicateFailure.message!!.contains("Duplicate catalog display override", ignoreCase = true),
                duplicateFailure.message)

            val badOverrideSettings = JsonObject(overrides.first().jsonObject + (
                "settings" to JsonObject(overrides.first().jsonObject["settings"]!!.jsonObject +
                    ("columns" to JsonPrimitive(1)))))
            val badOverrideJson = JsonObject(document + ("catalogDisplayPreferences" to
                JsonObject(catalog + ("overrides" to JsonArray(listOf(badOverrideSettings)))))).toString()
            val overrideFailure = assertFailsWith<IllegalArgumentException> { source.service.prepareImport(badOverrideJson) }
            assertTrue(overrideFailure.message!!.contains("columns", ignoreCase = true), overrideFailure.message)

            assertFailsWith<IllegalArgumentException> { source.service.prepareImport("{not json") }
        } finally {
            source.close()
        }
    }

    @Test
    fun exportIncludesImageSettingsAndRestoreAppliesOrPreservesThem() = runTest {
        val source = Runtime(this)
        val target = Runtime(this)
        try {
            val sourceImage = ImageSettings(readerPrefetchPages = 4, showPreview = false, pageFade = false, memoryCacheMiB = 64)
            source.preferences.setImageSettings(sourceImage)
            val json = source.service.exportJson()
            val document = Json.parseToJsonElement(json).jsonObject
            val imageJson = assertNotNull(document["imageSettings"]).jsonObject
            assertEquals("4", imageJson["readerPrefetchPages"]!!.jsonPrimitiveString())
            assertEquals("false", imageJson["showPreview"]!!.jsonPrimitiveString())
            assertEquals("false", imageJson["pageFade"]!!.jsonPrimitiveString())
            assertEquals("64", imageJson["memoryCacheMiB"]!!.jsonPrimitiveString())

            val localImage = ImageSettings(readerPrefetchPages = 2, showPreview = true, pageFade = true, memoryCacheMiB = 16)
            target.preferences.setImageSettings(localImage)
            target.initializeStores()
            assertEquals(localImage, target.imageSettings.state.value.settings)

            target.service.importJson(json, BackupRestoreMode.MERGE)
            assertEquals(sourceImage, target.preferences.imageSettings.first())
            assertEquals(sourceImage, target.imageSettings.state.value.settings)

            target.preferences.setImageSettings(localImage)
            target.imageSettings.initialize()
            target.service.importJson(json, BackupRestoreMode.REPLACE)
            assertEquals(sourceImage, target.preferences.imageSettings.first())
            assertEquals(sourceImage, target.imageSettings.state.value.settings)

            val oldJson = JsonObject(document - "imageSettings" + ("schemaVersion" to JsonPrimitive(4))).toString()
            val preview = target.service.prepareImport(oldJson)
            assertEquals(null, preview.imageSettings)
            target.preferences.setImageSettings(localImage)
            target.imageSettings.initialize()
            target.service.restore(preview, BackupRestoreMode.MERGE)
            assertEquals(localImage, target.preferences.imageSettings.first())
            assertEquals(localImage, target.imageSettings.state.value.settings)
            target.service.restore(preview, BackupRestoreMode.REPLACE)
            assertEquals(localImage, target.preferences.imageSettings.first())
            assertEquals(localImage, target.imageSettings.state.value.settings)

            val badPrefetch = JsonObject(document + ("imageSettings" to
                JsonObject(imageJson + ("readerPrefetchPages" to JsonPrimitive(3))))).toString()
            val prefetchFailure = assertFailsWith<IllegalArgumentException> { source.service.prepareImport(badPrefetch) }
            assertTrue(prefetchFailure.message!!.contains("readerPrefetchPages", ignoreCase = true), prefetchFailure.message)
            val badCache = JsonObject(document + ("imageSettings" to
                JsonObject(imageJson + ("memoryCacheMiB" to JsonPrimitive(24))))).toString()
            val cacheFailure = assertFailsWith<IllegalArgumentException> { source.service.prepareImport(badCache) }
            assertTrue(cacheFailure.message!!.contains("memoryCacheMiB", ignoreCase = true), cacheFailure.message)
            val badType = JsonObject(document + ("imageSettings" to
                JsonObject(imageJson + ("showPreview" to JsonPrimitive("sometimes"))))).toString()
            val typeFailure = assertFailsWith<IllegalArgumentException> { source.service.prepareImport(badType) }
            assertTrue(typeFailure.message!!.contains("Invalid backup JSON", ignoreCase = true), typeFailure.message)
        } finally {
            source.close()
            target.close()
        }
    }

    private class Runtime(scope: TestScope) {
        val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        val library = MemoryMediaLibraryStore()
        val readerSettings = ReaderSettingsStore(preferences, scope)
        val searchHistory = SearchHistoryStore(preferences, scope)
        val appearance = AppearanceSettingsStore(preferences, scope)
        val imageSettings = ImageSettingsStore(preferences, scope)
        val catalogDisplay = CatalogDisplaySettingsStore(preferences, scope)
        val service = MediaLibraryBackupService(
            library = library,
            preferences = preferences,
            readerSettingsStore = readerSettings,
            searchHistoryStore = searchHistory,
            appearanceStore = appearance,
            catalogDisplayStore = catalogDisplay,
            imageSettingsStore = imageSettings,
        )

        suspend fun initializeStores() {
            readerSettings.initialize()
            searchHistory.initialize()
            appearance.initialize()
            imageSettings.initialize()
            catalogDisplay.initialize()
        }

        suspend fun close() {
            readerSettings.close()
            searchHistory.close()
            appearance.close()
            imageSettings.close()
            catalogDisplay.close()
        }
    }
}

private fun kotlinx.serialization.json.JsonElement.jsonPrimitiveInt(): Int =
    (this as JsonPrimitive).content.toInt()

private fun kotlinx.serialization.json.JsonElement.jsonPrimitiveString(): String =
    (this as JsonPrimitive).content
