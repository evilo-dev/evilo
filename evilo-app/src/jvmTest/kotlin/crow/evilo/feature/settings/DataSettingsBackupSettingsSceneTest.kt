@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import crow.evilo.app.DataFileOpenResult
import crow.evilo.app.DataFileSaveResult
import crow.evilo.app.DataFileService
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.appearance.CustomThemeColors
import crow.evilo.appearance.MotionPace
import crow.evilo.appearance.PageTransitionStyle
import crow.evilo.appearance.ThemeMode
import crow.evilo.appearance.ThemePreset
import crow.evilo.feature.downloads.OfflineDownloadManager
import crow.evilo.feature.library.MediaLibraryBackupService
import crow.evilo.feature.reader.CatalogCardTitleLayout
import crow.evilo.feature.reader.CatalogDisplayPreferences
import crow.evilo.feature.reader.CatalogDisplaySettings
import crow.evilo.feature.reader.CatalogDisplaySettingsStore
import crow.evilo.feature.reader.CatalogLayout
import crow.evilo.feature.reader.DetailHeaderMode
import crow.evilo.feature.reader.ImageSettings
import crow.evilo.feature.reader.ReaderSettingsStore
import crow.evilo.font.BackupFontRestoreOutcome
import crow.evilo.font.BackupFontRestorer
import crow.evilo.font.EviloFont
import crow.evilo.font.EviloFontFile
import crow.evilo.font.FontCatalog
import crow.evilo.search.SearchHistoryStore
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.storage.MemoryOfflineDownloadStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.jetbrains.skia.EncodedImageFormat
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

@OptIn(ExperimentalComposeUiApi::class)
class DataSettingsBackupSettingsSceneTest {
    private val sourceAppearance = AppearanceSettings(
        mode = ThemeMode.DARK,
        preset = ThemePreset.CUSTOM,
        customColors = CustomThemeColors(0x112233, 0x223344, 0x334455),
        pageTransition = PageTransitionStyle.FADE,
        motionPace = MotionPace.GENTLE,
        themeReveal = false,
    )
    private val sourceCatalog = CatalogDisplayPreferences(
        global = CatalogDisplaySettings(
            layout = CatalogLayout.LIST, columns = 3, preloadCovers = 4,
            detailHeaderMode = DetailHeaderMode.COMPACT, cardTitleLayout = CatalogCardTitleLayout.BELOW,
        ),
        overrides = mapOf(
            "src:plug.a" to CatalogDisplaySettings(layout = CatalogLayout.GRID, columns = 2, preloadCovers = 2),
        ),
    )

    @Test
    fun dataSettingsExplainsBackupScopeAndReplaceRestoresAppearanceAndCatalogDisplay() = runTest {
        val source = BackupRuntime(this)
        val target = BackupRuntime(this)
        val offlineStore = MemoryOfflineDownloadStore()
        val downloadManager = OfflineDownloadManager(offlineStore, backgroundScope)
        val fileService = FakeDataFileService()
        val toasts = EviloToastState()
        try {
            source.preferences.updateAppearanceSettings { sourceAppearance }
            source.preferences.updateCatalogDisplayPreferences { sourceCatalog }
            val sourceImageSettings = ImageSettings(readerPrefetchPages = 4, showPreview = false, pageFade = false, memoryCacheMiB = 64)
            source.preferences.setImageSettings(sourceImageSettings)
            val backupJson = source.service.exportJson()
            fileService.openText = DataFileOpenResult.Loaded(backupJson)

            val localAppearance = AppearanceSettings(mode = ThemeMode.LIGHT, preset = ThemePreset.OCEAN)
            val localCatalog = CatalogDisplayPreferences(
                global = CatalogDisplaySettings(CatalogLayout.GRID, 2, 0),
                overrides = mapOf("src:local.plug" to CatalogDisplaySettings(layout = CatalogLayout.LIST)),
            )
            target.preferences.updateAppearanceSettings { localAppearance }
            target.preferences.updateCatalogDisplayPreferences { localCatalog }
            target.preferences.setImageSettings(ImageSettings())
            target.initializeStores()
            val container = koinApplication {
                modules(module {
                    single { target.service }
                    single { downloadManager }
                })
            }
            val scene = ImageComposeScene(360, 1200, coroutineContext = backgroundScope.coroutineContext) {
                KoinIsolatedContext(container) {
                    val appearance by target.appearance.state.collectAsState()
                    CompositionLocalProvider(
                        LocalEviloToastState provides toasts,
                        LocalDensity provides Density(1f, 1.6f),
                    ) {
                        EviloTheme(darkTheme = false, appearance = appearance.settings) {
                            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                                DataSettingsContent(dispatch = {}, fileService = fileService)
                            }
                        }
                    }
                }
            }
            try {
                settle(scene)
                assertTrue(hasTextContaining(scene, "appearance"), "Export summary must document appearance settings.")
                assertTrue(hasTextContaining(scene, "catalog display settings"),
                    "Export summary must document catalog display settings.")
                assertTrue(hasTextContaining(scene, "selected font"),
                    "Export summary must document the selected font.")
                assertTrue(hasTextContaining(scene, "image settings"),
                    "Export summary must document image settings.")
                assertTrue(hasTextContaining(scene, "catalog display", count = 2),
                    "Merge and replace summaries must state the backup scope.")
                capture(scene, "data-settings-backup-scope-360")

                clickable(scene, "Import backup (Replace)").config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                settle(scene)
                assertTrue(hasTextContaining(scene, "Continuing replaces your library"),
                    "Replace confirmation must remain explicit and include the expanded scope.")
                assertTrue(hasTextContaining(scene, "appearance, selected font, and catalog display settings"))
                capture(scene, "data-settings-backup-confirm-360")

                val confirm = nodes(scene).last { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Import backup (Replace)" } == true
                }
                confirm.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                settle(scene)

                assertEquals(sourceAppearance, target.appearance.state.value.settings)
                assertEquals(sourceAppearance, target.preferences.appearanceSettings.first())
                assertEquals(sourceCatalog, target.catalogDisplay.state.value.preferences)
                assertEquals(sourceCatalog, target.preferences.catalogDisplayPreferences.first())
                assertEquals(sourceImageSettings, target.preferences.imageSettings.first())
                assertNotNull(toasts.current, "Completed import must report its result.")
                assertTrue(nodes(scene).none { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Cancel" } == true
                }, "Confirmed replace closes the confirmation dialog.")
            } finally {
                scene.close()
            }
        } finally {
            downloadManager.close()
            source.close()
            target.close()
        }
    }

    @Test
    fun backupImportKeepsCurrentFontAndShowsReadableNoticeWhenFontUnavailable() = runTest {
        val restorer = FakeFontRestorer(BackupFontRestoreOutcome.NOT_INSTALLED)
        val source = BackupRuntime(this)
        val target = BackupRuntime(this, restorer)
        val offlineStore = MemoryOfflineDownloadStore()
        val downloadManager = OfflineDownloadManager(offlineStore, backgroundScope)
        val fileService = FakeDataFileService()
        val toasts = EviloToastState()
        try {
            val font = EviloFont(
                id = "sample-font",
                name = "Sample Font",
                files = listOf(EviloFontFile("Sample.ttf", listOf("https://example.invalid/Sample.ttf"), 64, "a".repeat(64))),
            )
            val metadata = Json.encodeToString(EviloFont.serializer(), font)
            source.preferences.selectFont(font.id, metadata)
            fileService.openText = DataFileOpenResult.Loaded(source.service.exportJson())
            target.initializeStores()
            val container = koinApplication {
                modules(module {
                    single { target.service }
                    single { downloadManager }
                })
            }
            val scene = ImageComposeScene(360, 1000, coroutineContext = backgroundScope.coroutineContext) {
                KoinIsolatedContext(container) {
                    val appearance by target.appearance.state.collectAsState()
                    CompositionLocalProvider(
                        LocalEviloToastState provides toasts,
                        LocalDensity provides Density(1f, 1.6f),
                    ) {
                        EviloTheme(darkTheme = false, appearance = appearance.settings) {
                            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                                DataSettingsContent(dispatch = {}, fileService = fileService)
                            }
                        }
                    }
                }
            }
            try {
                settle(scene)
                clickable(scene, "Import backup (Merge)").config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                settle(scene)
                assertEquals(listOf(font.id to metadata), restorer.calls)
                assertEquals(FontCatalog.SYSTEM_ID, target.preferences.currentSettings().selectedFontId)
                assertEquals("", target.preferences.currentFontPreferences().selectedFontMetadata)
                val missingToast = assertNotNull(toasts.current, "Missing font must show a readable notice.")
                assertEquals("Backup restored", missingToast.title)
                assertTrue(missingToast.message.contains("not installed on this device", ignoreCase = true), missingToast.message)
                assertTrue(missingToast.message.contains("current font was kept", ignoreCase = true), missingToast.message)
                capture(scene, "data-settings-backup-font-missing-360")

                restorer.outcome = BackupFontRestoreOutcome.VERSION_MISMATCH
                clickable(scene, "Import backup (Merge)").config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                settle(scene)
                val mismatchToast = assertNotNull(toasts.current, "Version mismatch must show a readable notice.")
                assertEquals("Backup restored", mismatchToast.title)
                assertTrue(mismatchToast.message.contains("differs from this device", ignoreCase = true), mismatchToast.message)
                assertTrue(mismatchToast.message.contains("current font was kept", ignoreCase = true), mismatchToast.message)
            } finally {
                scene.close()
            }
        } finally {
            downloadManager.close()
            source.close()
            target.close()
        }
    }

    private class FakeFontRestorer(var outcome: BackupFontRestoreOutcome) : BackupFontRestorer {
        val calls = mutableListOf<Pair<String, String>>()
        override suspend fun restoreBackupFont(id: String, metadata: String): BackupFontRestoreOutcome {
            calls += id to metadata
            return outcome
        }
    }

    private class FakeDataFileService : DataFileService {
        var openText: DataFileOpenResult = DataFileOpenResult.Cancelled
        override val canSave: Boolean = true
        override val canOpen: Boolean = true
        override suspend fun saveText(text: String, filename: String, mimeType: String): DataFileSaveResult =
            DataFileSaveResult.COMPLETED
        override suspend fun openText(mimeTypes: List<String>): DataFileOpenResult = openText
        override fun close() = Unit
    }

    private class BackupRuntime(scope: TestScope, fontRestorer: FakeFontRestorer? = null) {
        val preferences = EviloPreferencesRepository(MemoryDataStore(EviloPreferences()))
        val library = MemoryMediaLibraryStore()
        val readerSettings = ReaderSettingsStore(preferences, scope)
        val searchHistory = SearchHistoryStore(preferences, scope)
        val appearance = AppearanceSettingsStore(preferences, scope)
        val catalogDisplay = CatalogDisplaySettingsStore(preferences, scope)
        val service = MediaLibraryBackupService(
            library = library,
            preferences = preferences,
            readerSettingsStore = readerSettings,
            searchHistoryStore = searchHistory,
            appearanceStore = appearance,
            catalogDisplayStore = catalogDisplay,
            fontRestorer = fontRestorer,
        )

        suspend fun initializeStores() {
            readerSettings.initialize()
            searchHistory.initialize()
            appearance.initialize()
            catalogDisplay.initialize()
        }

        suspend fun close() {
            readerSettings.close()
            searchHistory.close()
            appearance.close()
            catalogDisplay.close()
        }
    }

    private fun clickable(scene: ImageComposeScene, text: String): SemanticsNode =
        nodes(scene).last { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
        }

    private fun hasTextContaining(scene: ImageComposeScene, text: String, count: Int = 1): Boolean =
        nodes(scene).count { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(text, ignoreCase = true) } == true
        } >= count

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(30) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(32)
        }
        runCurrent()
    }

    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data ->
                File(directory, "$name.png").writeBytes(data.bytes)
            }
        }
    }
}
