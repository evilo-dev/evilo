package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.datastore.core.DataStore
import crow.evilo.app.resources.*
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.EncodedImageFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class MediaCatalogSettingsSavingSceneTest {
    @Test
    fun savingGlobalLayoutDisablesEveryControlAndDoesNotDispatchExtraIntents() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            fixture.assertControlsEnabled(true)
            val original = fixture.store.state.value.preferences
            tap(fixture.scene, fixture.list())
            settle(fixture.scene)
            assertTrue(fixture.store.state.value.saving)
            assertTrue(fixture.data.gate.entered.isCompleted)
            capture(fixture.scene, "catalog-settings-saving-global")
            fixture.assertControlsEnabled(false)
            pressEveryDisabledControl(fixture)
            assertEquals(listOf<CatalogDisplaySettingsIntent>(CatalogDisplaySettingsIntent.Update(KEY, original.global.copy(layout = CatalogLayout.LIST))), fixture.intents)
            assertEquals(1, fixture.data.updates)
            assertEquals(original, fixture.store.state.value.preferences)
            fixture.data.gate.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(CatalogLayout.LIST, fixture.store.state.value.preferences.global.layout)
            fixture.assertControlsEnabled(true)
            assertFalse(fixture.hasText(fixture.threeColumnsLabel), "List mode must retain the existing collapsed-column behavior.")
            capture(fixture.scene, "catalog-settings-committed-global")
            fixture.data.gate = WriteGate()
            tap(fixture.scene, bringIntoView(fixture) { fixture.grid() })
            settle(fixture.scene)
            assertTrue(fixture.store.state.value.saving, "Restored Grid pointer input must dispatch: intents=${fixture.intents}, updates=${fixture.data.updates}, bounds=${fixture.grid().boundsInRoot}")
            fixture.data.gate.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(CatalogLayout.GRID, fixture.store.state.value.preferences.global.layout)
            fixture.assertControlsEnabled(true)
            assertEquals(2, fixture.intents.size)
            assertEquals(2, fixture.data.updates)
        } finally { fixture.close() }
    }

    @Test
    fun savingScopeAndPluginHeaderKeepsGlobalAndOtherInstallationSettingsUnchanged() = runTest {
        val fixture = Fixture(this, width = 640, dark = true)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            val original = fixture.store.state.value.preferences
            tap(fixture.scene, fixture.scopeSwitch())
            settle(fixture.scene)
            assertTrue(fixture.store.state.value.saving)
            fixture.assertControlsEnabled(false)
            pressEveryDisabledControl(fixture)
            assertEquals(listOf<CatalogDisplaySettingsIntent>(CatalogDisplaySettingsIntent.UseGlobal(KEY, false)), fixture.intents)
            fixture.data.gate.release.complete(Unit)
            settle(fixture.scene)
            assertFalse(fixture.store.state.value.preferences.usesGlobal(KEY))
            assertEquals(original.global, fixture.store.state.value.preferences.effective(KEY))
            fixture.assertControlsEnabled(true)
            fixture.data.gate = WriteGate()
            tap(fixture.scene, bringIntoView(fixture) { fixture.compact() })
            settle(fixture.scene)
            fixture.assertControlsEnabled(false)
            capture(fixture.scene, "catalog-settings-saving-plugin")
            tap(fixture.scene, bringIntoView(fixture) { fixture.scopeSwitch() })
            settle(fixture.scene)
            assertEquals(2, fixture.intents.size)
            assertEquals(2, fixture.data.updates)
            fixture.data.gate.release.complete(Unit)
            settle(fixture.scene)
            val saved = fixture.store.state.value.preferences
            assertEquals(DetailHeaderMode.COMPACT, saved.effective(KEY).detailHeaderMode)
            assertEquals(original.global, saved.global)
            assertEquals(original.overrides.getValue(OTHER_KEY), saved.overrides.getValue(OTHER_KEY))
            fixture.assertControlsEnabled(true)
            capture(fixture.scene, "catalog-settings-committed-plugin")
        } finally { fixture.close() }
    }

    @Test
    fun detailsOnlySavingDisablesItsScopeAndHeaderWithoutAddingCatalogControls() = runTest {
        val fixture = Fixture(this, detailsOnly = true)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            assertEquals(4, fixture.controls().size)
            assertTrue(fixture.hasText("Scroll entire page"))
            assertFalse(fixture.hasText(fixture.gridLabel))
            tap(fixture.scene, fixture.compact())
            settle(fixture.scene)
            assertTrue(fixture.store.state.value.saving)
            fixture.assertControlsEnabled(false)
            pressEveryDisabledControl(fixture)
            assertEquals(1, fixture.intents.size)
            capture(fixture.scene, "catalog-settings-saving-details")
            fixture.data.gate.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(CatalogDisplaySettings(detailHeaderMode = DetailHeaderMode.COMPACT), fixture.store.state.value.preferences.global)
            fixture.assertControlsEnabled(true)
            assertFalse(fixture.hasText(fixture.gridLabel))
            capture(fixture.scene, "catalog-settings-committed-details")
        } finally { fixture.close() }
    }

    @Test
    fun failedSaveKeepsOriginalPreferencesAndDisabledControlsUntilExplicitReload() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.data.gate.fail = true
            fixture.store.initialize()
            settle(fixture.scene)
            val original = fixture.store.state.value.preferences
            tap(fixture.scene, fixture.list())
            settle(fixture.scene)
            fixture.assertControlsEnabled(false)
            fixture.data.gate.release.complete(Unit)
            settle(fixture.scene)
            assertFalse(fixture.store.state.value.saving)
            assertEquals("Catalog settings fixture write failed.", fixture.store.state.value.error)
            assertEquals(original, fixture.store.state.value.preferences)
            fixture.assertControlsEnabled(false)
            tap(fixture.scene, bringIntoView(fixture) { fixture.compact() })
            settle(fixture.scene)
            assertEquals(1, fixture.intents.size)
            val retry = bringIntoView(fixture) { fixture.retry() }
            assertTrue(retry.config.getOrNull(SemanticsProperties.Disabled) == null)
            val retryBounds = retry.boundsInRoot
            assertTrue(retryBounds.height >= 47.5f, "Retry needs a 48dp touch target: $retryBounds")
            assertTrue(retryBounds.left >= -0.5f && retryBounds.right <= 360.5f, "Retry outside 360dp: $retryBounds")
            capture(fixture.scene, "catalog-settings-save-failure")
            tap(fixture.scene, retry)
            settle(fixture.scene)
            assertEquals(null, fixture.store.state.value.error)
            assertEquals(original, fixture.store.state.value.preferences)
            fixture.assertControlsEnabled(true)
            assertEquals(CatalogDisplaySettingsIntent.Reload, fixture.intents.last())
            assertEquals(2, fixture.intents.size)
            assertEquals(1, fixture.data.updates, "Reload must not rewrite the failed setting.")
        } finally { fixture.close() }
    }

    @Test
    fun coverlessModeKeepsScopeAndScrollingButBlankKeysStillDisableWrites() = runTest {
        val coverless = Fixture(this, width = 640, coverless = true)
        try {
            coverless.store.initialize()
            settle(coverless.scene)
            assertTrue(coverless.hasText(coverless.coverlessLabel))
            coverless.assertControlsEnabled(true)
            assertFalse(coverless.hasText(coverless.gridLabel))
            assertFalse(coverless.hasText(coverless.compactLabel))
            assertTrue(coverless.intents.isEmpty())
            tap(coverless.scene, coverless.control("Scroll entire page"))
            settle(coverless.scene)
            val options = allNodes(coverless.scene).filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }
            assertEquals(listOf("Scroll entire page", "Pin title", "Pin title and tags", "Pin title, tags and summary"),
                options.map { it.textIdentity().single() })
            tap(coverless.scene, options.last())
            settle(coverless.scene)
            coverless.assertControlsEnabled(false)
            assertEquals(1, coverless.intents.size)
            coverless.data.gate.release.complete(Unit)
            settle(coverless.scene)
            assertEquals(DetailScrollMode.PIN_DESCRIPTION, coverless.store.state.value.preferences.global.detailScrollMode)
            assertEquals(DetailScrollMode.PAGE, coverless.store.state.value.preferences.effective(OTHER_KEY).detailScrollMode)
            coverless.assertControlsEnabled(true)
            capture(coverless.scene, "catalog-settings-coverless")
        } finally { coverless.close() }
        val blank = Fixture(this, installationKey = "")
        try {
            blank.store.initialize()
            settle(blank.scene)
            blank.assertControlsEnabled(false)
            pressEveryDisabledControl(blank)
            assertTrue(blank.intents.isEmpty())
            assertEquals(0, blank.data.updates)
        } finally { blank.close() }
    }

    @Test
    fun coverlessWorkDoesNotDescribeTheEntireSourceAsCoverless() = runTest {
        val fixture = Fixture(this, detailsOnly = true, coverless = true)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            fixture.assertControlsEnabled(true)
            assertFalse(fixture.hasText(fixture.coverlessLabel))
            assertFalse(fixture.hasText(fixture.compactLabel))
            assertTrue(fixture.hasText("This work has no cover. Pinned content starts with the title."))
            assertTrue(fixture.hasText("Scroll entire page"))
        } finally { fixture.close() }
    }

    @Test
    fun selectorGroupsUseRadioSegmentsAndIgnoreRepeatedSelection() = runTest {
        for ((width, dark) in listOf(360 to false, 640 to true)) {
            val fixture = Fixture(this, width = width, dark = dark)
            try {
                fixture.store.initialize()
                settle(fixture.scene)
                val radios = fixture.controls().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }
                assertEquals(17, radios.size, "Catalog options include four cover samples and two title timings.")
                for (default in listOf("Immediately", "Shimmer")) {
                    assertTrue(fixture.control(default).config.getOrNull(SemanticsProperties.Selected) == true)
                }
                val scrolling = fixture.control("Scroll entire page")
                assertEquals(Role.Button, scrolling.config.getOrNull(SemanticsProperties.Role))
                assertEquals("Scroll entire page", scrolling.config.getOrNull(SemanticsProperties.StateDescription))
                assertEquals(20, fixture.controls().size)
                assertTrue(fixture.grid().config.getOrNull(SemanticsProperties.Selected) == true)
                assertTrue(fixture.list().config.getOrNull(SemanticsProperties.Selected) != true)
                assertTrue(fixture.control("2 columns").config.getOrNull(SemanticsProperties.Selected) == true)
                assertTrue(fixture.control("Off").config.getOrNull(SemanticsProperties.Selected) == true)
                assertTrue(fixture.control("Full-width cover").config.getOrNull(SemanticsProperties.Selected) == true)
                // The radius preview makes this a scrolling sheet even at normal font scale.
                for (radio in radios) {
                    val label = radio.textIdentity().single()
                    val visible = bringIntoView(fixture) { fixture.control(label) }
                    assertTrue(visible.boundsInRoot.height >= 47f, "$label needs a 48dp target when scrolled into view.")
                }

                tap(fixture.scene, bringIntoView(fixture) { fixture.grid() })
                settle(fixture.scene)
                assertTrue(fixture.intents.isEmpty(), "Tapping the current choice must not write again.")
                tap(fixture.scene, bringIntoView(fixture) { fixture.list() })
                settle(fixture.scene)
                assertTrue(fixture.store.state.value.saving)
                fixture.data.gate.release.complete(Unit)
                settle(fixture.scene)
                assertEquals(listOf<CatalogDisplaySettingsIntent>(
                    CatalogDisplaySettingsIntent.Update(KEY, CatalogDisplaySettings(layout = CatalogLayout.LIST)),
                ), fixture.intents)
                assertTrue(fixture.list().config.getOrNull(SemanticsProperties.Selected) == true)
                fixture.assertControlsEnabled(true)
                capture(fixture.scene, "catalog-selectors-$width-$dark")
            } finally { fixture.close() }
        }
    }

    @Test
    fun titleTimingAndCoverPlaceholderPersistIndependently() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            for (label in listOf("With cover", "Peaks")) {
                fixture.data.gate = WriteGate()
                tap(fixture.scene, bringIntoView(fixture) { fixture.control(label) })
                settle(fixture.scene)
                fixture.assertControlsEnabled(false)
                fixture.data.gate.release.complete(Unit)
                settle(fixture.scene)
                assertTrue(fixture.control(label).config.getOrNull(SemanticsProperties.Selected) == true)
            }
            val prefs = fixture.store.state.value.preferences
            assertEquals(CatalogDisplaySettings(titleWithCover = true, coverPlaceholder = CatalogCoverPlaceholder.PEAKS), prefs.global)
            assertFalse(prefs.effective(OTHER_KEY).titleWithCover)
            assertEquals(2, fixture.intents.size)
        } finally { fixture.close() }
    }

    @Test
    fun palettePreviewOnlyCommitsOnceAndCancelKeepsTheOriginal() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            fun dialogAction(label: String) = allNodes(fixture.scene).last { node ->
                node.hasText(label) && node.config.getOrNull(SemanticsActions.OnClick) != null
            }.config[SemanticsActions.OnClick].action!!.invoke()
            tap(fixture.scene, bringIntoView(fixture) { fixture.control("Style and color") })
            settle(fixture.scene)
            dialogAction("Orbit"); settle(fixture.scene)
            dialogAction("Animate placeholder"); settle(fixture.scene)
            dialogAction("Rose"); settle(fixture.scene)
            capture(fixture.scene, "cover-style-preview")
            assertTrue(fixture.intents.isEmpty())
            dialogAction("Cancel"); settle(fixture.scene)
            assertTrue(fixture.intents.isEmpty())
            tap(fixture.scene, bringIntoView(fixture) { fixture.control("Style and color") })
            settle(fixture.scene)
            dialogAction("Peaks"); settle(fixture.scene)
            dialogAction("Animate placeholder"); settle(fixture.scene)
            dialogAction("Ocean"); settle(fixture.scene)
            dialogAction("Apply"); settle(fixture.scene)
            assertEquals(1, fixture.intents.size)
            fixture.data.gate.release.complete(Unit); settle(fixture.scene)
            val saved = fixture.store.state.value.preferences.global
            assertEquals(CatalogCoverPlaceholder.PEAKS, saved.coverPlaceholder)
            assertFalse(saved.animateCover)
            assertEquals(crow.evilo.ui.presetThemeColors(crow.evilo.appearance.ThemePreset.OCEAN).primary, saved.coverColorRgb)
        } finally { fixture.close() }
    }

    @Test
    fun customSolidUsesTheEditedRgbAndDisablesMotionWithoutOverwritingItsPreference() = runTest {
        val fixture = Fixture(this, width = 320, fontScale = 1.6f)
        try {
            fixture.store.initialize(); settle(fixture.scene)
            fun option(label: String) = allNodes(fixture.scene).last { node ->
                node.hasText(label) && node.config.getOrNull(SemanticsActions.OnClick) != null
            }
            fun pick(label: String) {
                option(label).config[SemanticsActions.OnClick].action!!.invoke()
                settle(fixture.scene)
            }
            tap(fixture.scene, bringIntoView(fixture) { fixture.control("Style and color") }); settle(fixture.scene)
            pick("Solid")
            assertTrue(option("Animate placeholder").config.contains(SemanticsProperties.Disabled))
            pick("Custom color")
            val brightness = allNodes(fixture.scene).last { node ->
                node.config.getOrNull(SemanticsActions.SetProgress) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Brightness") == true
            }
            assertTrue(brightness.config[SemanticsActions.SetProgress].action!!.invoke(0f))
            settle(fixture.scene)
            assertTrue(fixture.intents.isEmpty())
            pick("Apply")
            fixture.data.gate.release.complete(Unit); settle(fixture.scene)
            val saved = fixture.store.state.value.preferences.global
            assertEquals(CatalogCoverPlaceholder.PLAIN, saved.coverPlaceholder)
            assertEquals(0, saved.coverColorRgb)
            assertTrue(saved.animateCover)
            assertEquals(1, fixture.intents.size)
        } finally { fixture.close() }
    }

    @Test
    fun radiusSliderUpdatesOneScopedPreferenceAndDisablesDuringSave() = runTest {
        val fixture = Fixture(this, fontScale = 1.6f)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            fun slider() = allNodes(fixture.scene).single { it.config.getOrNull(SemanticsActions.SetProgress) != null }
            val control = bringIntoView(fixture, ::slider)
            assertEquals(16f, control.config[SemanticsProperties.ProgressBarRangeInfo].current)
            assertTrue(control.config[SemanticsActions.SetProgress].action!!.invoke(25f))
            settle(fixture.scene)
            assertTrue(slider().config.contains(SemanticsProperties.Disabled))
            fixture.data.gate.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(25, fixture.store.state.value.preferences.global.coverRadiusDp)
            assertEquals(16, fixture.store.state.value.preferences.effective(OTHER_KEY).coverRadiusDp)
            assertEquals(1, fixture.intents.size)
            capture(fixture.scene, "catalog-radius-360-large")
        } finally { fixture.close() }
    }

    @Test
    fun cardTitleLayoutChoicePersistsBelowCoverAndDispatchesOnce() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            assertTrue(fixture.control(fixture.onCoverLabel)
                .config.getOrNull(SemanticsProperties.Selected) == true)
            tap(fixture.scene, bringIntoView(fixture) { fixture.control(fixture.belowLabel) })
            settle(fixture.scene)
            assertTrue(fixture.store.state.value.saving)
            fixture.data.gate.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(listOf<CatalogDisplaySettingsIntent>(
                CatalogDisplaySettingsIntent.Update(KEY,
                    CatalogDisplaySettings(cardTitleLayout = CatalogCardTitleLayout.BELOW)),
            ), fixture.intents)
            assertTrue(fixture.control(fixture.belowLabel)
                .config.getOrNull(SemanticsProperties.Selected) == true)
            fixture.assertControlsEnabled(true)
        } finally { fixture.close() }
    }

    @Test
    fun listLayoutKeepsCardTitleLayoutEditableAndDispatchesOnce() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            tap(fixture.scene, bringIntoView(fixture) { fixture.list() })
            settle(fixture.scene)
            fixture.data.gate.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(CatalogLayout.LIST, fixture.store.state.value.preferences.global.layout)
            fixture.assertControlsEnabled(true)
            assertFalse(fixture.hasText(fixture.threeColumnsLabel),
                "List mode must keep the grid-only column control hidden.")
            assertTrue(fixture.control(fixture.onCoverLabel)
                .config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(fixture.hasText(fixture.cardTitleHintLabel),
                "List layout must explain the on-cover author behavior.")
            fixture.data.gate = WriteGate()
            tap(fixture.scene, bringIntoView(fixture) { fixture.control(fixture.belowLabel) })
            settle(fixture.scene)
            assertTrue(fixture.store.state.value.saving)
            fixture.data.gate.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(CatalogDisplaySettings(
                layout = CatalogLayout.LIST,
                cardTitleLayout = CatalogCardTitleLayout.BELOW,
            ), fixture.store.state.value.preferences.global)
            assertTrue(fixture.control(fixture.belowLabel)
                .config.getOrNull(SemanticsProperties.Selected) == true)
            fixture.assertControlsEnabled(true)
            capture(fixture.scene, "catalog-settings-card-title-list-360")
        } finally { fixture.close() }
    }

    @Test
    fun largeTextSelectorsRemainReadableWithoutClipping() = runTest {
        val fixture = Fixture(this, width = 360, fontScale = 2f)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            assertEquals(20, fixture.controls().size)
            val labels = setOf("Grid", "List", "2 columns", "3 columns", "Off", "2 covers", "4 covers",
                "Full-width cover", "Compact cover", "On cover", "Below cover", "Immediately", "With cover",
                "Shimmer", "Peaks", "Orbit", "Solid")
            val layouts = fixture.textLayouts().filter { it.layoutInput.text.text in labels }
            assertEquals(labels.size, layouts.size)
            for (layout in layouts) {
                val label = layout.layoutInput.text.text
                assertFalse(layout.multiParagraph.didExceedMaxLines || layout.isLineEllipsized(0), "Truncated: $label")
                for (line in 0 until layout.lineCount) {
                    assertTrue(layout.getLineLeft(line) >= -1f && layout.getLineRight(line) <= layout.size.width + 1f,
                        "Clipped $label: ${layout.getLineLeft(line)}..${layout.getLineRight(line)} in ${layout.size}")
                }
            }
            val identities = fixture.controls().map { it.textIdentity() }
            assertEquals(identities.size, identities.distinct().size)
            for (identity in identities) {
                val visible = bringIntoView(fixture) {
                    fixture.controls().single { it.textIdentity() == identity }
                }
                assertTrue(visible.boundsInRoot.left >= 0f && visible.boundsInRoot.right <= 361f)
                assertTrue(visible.boundsInRoot.height >= 47f,
                    "Controls must keep 48dp touch height: $identity=${visible.boundsInRoot}")
            }
            capture(fixture.scene, "catalog-selectors-360-2x")
        } finally { fixture.close() }
    }

    private class WriteGate {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var fail = false
    }
    private class GatedDataStore : DataStore<EviloPreferences> {
        val initial = EviloPreferences(catalogDisplayOverrides = mapOf(OTHER_KEY to CatalogDisplaySettings(CatalogLayout.LIST, 3, 4, DetailHeaderMode.COMPACT)))
        private val delegate = MemoryDataStore(initial)
        override val data = delegate.data
        var gate = WriteGate()
        var updates = 0
        override suspend fun updateData(transform: suspend (EviloPreferences) -> EviloPreferences): EviloPreferences {
            updates++
            val currentGate = gate
            return delegate.updateData { current ->
                val next = transform(current)
                currentGate.entered.complete(Unit)
                currentGate.release.await()
                if (currentGate.fail) error("Catalog settings fixture write failed.")
                next
            }
        }
    }
    private class Fixture(scope: TestScope, width: Int = 360, dark: Boolean = false,
        val detailsOnly: Boolean = false, val coverless: Boolean = false, installationKey: String = KEY,
        fontScale: Float = 1f) {
        val data = GatedDataStore()
        val store = CatalogDisplaySettingsStore(EviloPreferencesRepository(data), scope)
        val intents = mutableListOf<CatalogDisplaySettingsIntent>()
        private val toasts = EviloToastState()
        var gridLabel = ""
        var listLabel = ""
        var compactLabel = ""
        var threeColumnsLabel = ""
        var onCoverLabel = ""
        var belowLabel = ""
        var cardTitleLabel = ""
        var cardTitleHintLabel = ""
        var retryLabel = ""
        var coverlessLabel = ""
        val scene = ImageComposeScene(width, 960, coroutineContext = scope.backgroundScope.coroutineContext) {
            val current by store.state.collectAsState()
            val grid = stringResource(Res.string.catalog_display_grid)
            val list = stringResource(Res.string.catalog_display_list)
            val compact = stringResource(Res.string.detail_settings_compact)
            val columns = stringResource(Res.string.catalog_display_column_count, 3)
            val retry = stringResource(Res.string.source_retry)
            val noCover = stringResource(Res.string.catalog_display_coverless_note)
            val onCover = stringResource(Res.string.catalog_display_card_title_on_cover)
            val below = stringResource(Res.string.catalog_display_card_title_below)
            val cardTitle = stringResource(Res.string.catalog_display_card_title)
            val cardTitleHint = stringResource(Res.string.catalog_display_card_title_hint)
            SideEffect { gridLabel = grid; listLabel = list; compactLabel = compact; threeColumnsLabel = columns; retryLabel = retry; coverlessLabel = noCover; onCoverLabel = onCover; belowLabel = below; cardTitleLabel = cardTitle; cardTitleHintLabel = cardTitleHint }
            CompositionLocalProvider(LocalEviloToastState provides toasts,
                LocalDensity provides Density(1f, fontScale)) {
                EviloTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        MediaCatalogSettingsSheet(current, installationKey,
                            onIntent = { intents += it; store.dispatch(it) }, onDismiss = {}, detailsOnly = detailsOnly, coverless = coverless)
                    }
                }
            }
        }
        fun scroll(): SemanticsNode = allNodes(scene).first { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
        private fun actions(): List<SemanticsNode> = descendants(scroll()).filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
        fun controls(): List<SemanticsNode> = actions().filterNot { it.hasText(retryLabel) }
        fun grid(): SemanticsNode = controls().single { it.hasText(gridLabel) }
        fun list(): SemanticsNode = controls().single { it.hasText(listLabel) }
        fun control(label: String): SemanticsNode = controls().single { it.hasText(label) }
        fun textLayouts(): List<TextLayoutResult> {
            val layouts = mutableListOf<TextLayoutResult>()
            allNodes(scene).forEach { node ->
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            }
            return layouts
        }
        fun compact(): SemanticsNode = controls().single { it.hasText(compactLabel) }
        fun scopeSwitch(): SemanticsNode = controls().single { it.config.getOrNull(SemanticsProperties.ToggleableState) != null }
        fun retry(): SemanticsNode = actions().single { it.hasText(retryLabel) }
        fun hasText(text: String): Boolean = allNodes(scene).any { it.hasText(text) }
        fun assertControlsEnabled(enabled: Boolean) {
            val controls = controls()
            val expected = when {
                coverless -> 2 // Scope and scroll range; no image-only controls.
                detailsOnly -> 4
                store.state.value.preferences.effective(KEY).layout == CatalogLayout.GRID -> 20
                else -> 18
            }
            assertEquals(expected, controls.size)
            val incorrect = controls.filter { (it.config.getOrNull(SemanticsProperties.Disabled) == null) != enabled }
            assertTrue(incorrect.isEmpty(),
                "Every rendered catalog setting must follow its store: enabled=$enabled, saving=${store.state.value.saving}, " +
                    "error=${store.state.value.error}, incorrect=" + incorrect.joinToString { it.textIdentity().joinToString() })
        }
        suspend fun close() {
            data.gate.release.complete(Unit)
            scene.close()
            store.close()
        }
    }
    private companion object {
        const val KEY = "source:plugin"
        const val OTHER_KEY = "other:plugin"
        fun descendants(root: SemanticsNode): List<SemanticsNode> = buildList {
            fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
            visit(root)
        }
        fun allNodes(scene: ImageComposeScene): List<SemanticsNode> = scene.semanticsOwners.flatMap { descendants(it.rootSemanticsNode) }
        fun SemanticsNode.hasText(text: String): Boolean = config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
        fun SemanticsNode.textIdentity(): List<String> = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }
    private fun TestScope.pressEveryDisabledControl(fixture: Fixture) {
        val identities = fixture.controls().map { it.textIdentity() }
        assertEquals(identities.size, identities.distinct().size, "Address each disabled control by its stable label identity.")
        for (identity in identities) {
            val node = bringIntoView(fixture) { fixture.controls().single { it.textIdentity() == identity } }
            tap(fixture.scene, node)
            settle(fixture.scene)
        }
    }
    private fun TestScope.bringIntoView(fixture: Fixture, find: () -> SemanticsNode): SemanticsNode {
        val node = find()
        val scroll = fixture.scroll()
        val viewport = scroll.boundsInRoot
        val top = node.positionInRoot.y
        val bottom = top + node.size.height
        val delta = when {
            top < viewport.top -> top - viewport.top
            bottom > viewport.bottom -> bottom - viewport.bottom
            else -> 0f
        }
        // Do not overscroll an already visible target: in a sheet that can dismiss it.
        if (delta != 0f) assertTrue(scroll.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, delta) == true)
        settle(fixture.scene)
        return find().also { assertTrue(it.boundsInRoot.height > 0f) }
    }
    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        val bounds = node.boundsInRoot
        val position = bounds.center
        assertTrue(bounds.height > 0f && position.y in 0f..960f, "Pointer target must remain in the scene: ${node.textIdentity()} at $bounds")
        scene.sendPointerEvent(PointerEventType.Press, position)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, position)
    }
    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(18) {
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
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
