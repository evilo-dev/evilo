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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.app.resources.*
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.EncodedImageFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderSettingsSavingSceneTest {
    @Test
    fun globalSaveDisablesEverySettingAndSuppressesPointerInputUntilCommit() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            fixture.assertControlsEnabled(true)
            tap(fixture.scene, fixture.control(Res.string.reader_paged))
            settle(fixture.scene)
            assertTrue(fixture.repository.barrier.started.isCompleted)
            assertTrue(fixture.store.state.value.saving)
            capture(fixture.scene, "reader-saving-global-top")
            fixture.assertControlsEnabled(false)

            tap(fixture.scene, bringIntoView(fixture) { fixture.control(Res.string.reader_work_override_clear) })
            tap(fixture.scene, bringIntoView(fixture) { fixture.control(Res.string.reader_experience_indicator_title) })
            tap(fixture.scene, bringIntoView(fixture) { fixture.control(Res.string.reader_dark) })
            tap(fixture.scene, bringIntoView(fixture) { fixture.control(Res.string.reader_direction) })
            tap(fixture.scene, bringIntoView(fixture) { fixture.control(Res.string.reader_orientation_landscape) })
            settle(fixture.scene)
            capture(fixture.scene, "reader-saving-platform")
            assertEquals(listOf<ReaderSettingsIntent>(ReaderSettingsIntent.Layout(ReaderLayout.PAGED)), fixture.intents)
            assertTrue(fixture.workSettings.isEmpty())
            assertEquals(0, fixture.clearCalls)
            assertEquals(1, fixture.repository.writes)
            assertEquals(fixture.repository.initial, fixture.store.state.value.settings)
            assertFalse(allNodes(fixture.scene).any { node -> node.hasText(fixture.label(Res.string.reader_ltr)) },
                "A disabled direction button must not open its menu.")

            fixture.repository.barrier.release.complete(Unit)
            settle(fixture.scene)
            assertFalse(fixture.store.state.value.saving)
            assertEquals(ReaderLayout.PAGED, fixture.store.state.value.settings.layout)
            fixture.assertControlsEnabled(true)
            bringIntoView(fixture) { fixture.control(Res.string.reader_paged) }
            capture(fixture.scene, "reader-saving-global-committed")

            fixture.repository.barrier = WriteBarrier()
            tap(fixture.scene, bringIntoView(fixture) { fixture.control(Res.string.reader_experience_indicator_title) })
            settle(fixture.scene)
            assertEquals(ReaderSettingsIntent.PageIndicator(false), fixture.intents.last())
            assertTrue(fixture.store.state.value.saving)
            assertEquals(2, fixture.repository.writes)
            fixture.repository.barrier.release.complete(Unit)
            settle(fixture.scene)
            assertFalse(fixture.store.state.value.settings.showPageIndicator)
            fixture.assertControlsEnabled(true)
        } finally { fixture.close() }
    }

    @Test
    fun workSaveAndClearDisableBothGlobalAndWorkControlsUntilCommit() = runTest {
        val fixture = Fixture(this, width = 640, dark = true)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            val original = fixture.store.state.value.workOverrides.single()
            tap(fixture.scene, bringIntoView(fixture) { fixture.control(Res.string.reader_continuous, occurrence = 1) })
            settle(fixture.scene)
            assertTrue(fixture.store.state.value.saving)
            assertTrue(fixture.repository.barrier.started.isCompleted)
            capture(fixture.scene, "reader-saving-work")
            tap(fixture.scene, fixture.control(Res.string.reader_work_override_clear))
            tap(fixture.scene, bringIntoView(fixture) { fixture.control(Res.string.reader_work_override) })
            tap(fixture.scene, bringIntoView(fixture) { fixture.control(Res.string.reader_paged) })
            settle(fixture.scene)
            assertEquals(1, fixture.workSettings.size, "Saving work settings must suppress a second work callback.")
            assertEquals(0, fixture.clearCalls, "A disabled clear button must not call the store.")
            assertTrue(fixture.intents.isEmpty(), "A work write must also disable global settings.")
            fixture.assertControlsEnabled(false)
            assertEquals(original, fixture.store.state.value.workOverrides.single())

            fixture.repository.barrier.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(ReaderLayout.CONTINUOUS, fixture.store.state.value.forWork(work).layout)
            assertEquals(fixture.repository.initial, fixture.store.state.value.settings)
            fixture.assertControlsEnabled(true)

            fixture.repository.barrier = WriteBarrier()
            tap(fixture.scene, bringIntoView(fixture) { fixture.control(Res.string.reader_work_override_clear) })
            settle(fixture.scene)
            assertTrue(fixture.store.state.value.saving)
            fixture.assertControlsEnabled(false)
            tap(fixture.scene, bringIntoView(fixture) { fixture.control(Res.string.reader_paged) })
            settle(fixture.scene)
            assertTrue(fixture.intents.isEmpty())
            assertEquals(1, fixture.clearCalls)
            assertEquals(2, fixture.repository.writes)
            assertEquals(1, fixture.store.state.value.workOverrides.size)
            fixture.repository.barrier.release.complete(Unit)
            settle(fixture.scene)
            assertTrue(fixture.store.state.value.workOverrides.isEmpty())
            fixture.assertControlsEnabled(true)
        } finally { fixture.close() }
    }

    @Test
    fun resetDefaultsActionMeets48dpAndAppliesOnce() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            val reset = bringIntoView(fixture) { fixture.control(Res.string.settings_plan_reader_reset_defaults) }
            val resetBounds = reset.boundsInRoot
            assertTrue(resetBounds.height >= 47.5f, "Reset defaults needs a 48dp touch target: $resetBounds")
            assertTrue(resetBounds.left >= -0.5f && resetBounds.right <= 360.5f, "Reset outside 360dp: $resetBounds")
            capture(fixture.scene, "reader-settings-reset-360")
            tap(fixture.scene, reset)
            assertTrue(fixture.repository.barrier.started.isCompleted)
            fixture.repository.barrier.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(1, fixture.repository.writes, "Reset defaults must write once.")
            assertEquals(ReaderSettings(), fixture.store.state.value.settings)
        } finally { fixture.close() }
    }

    @Test
    fun retryAndClearWorkOverrideActionsMeet48dpAndActOnce() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.repository.barrier.fail = true
            fixture.store.initialize()
            settle(fixture.scene)
            tap(fixture.scene, fixture.control(Res.string.reader_paged))
            settle(fixture.scene)
            fixture.repository.barrier.release.complete(Unit)
            settle(fixture.scene)
            assertTrue(fixture.store.state.value.storageError)
            val retry = bringIntoView(fixture) { fixture.retry() }
            val retryBounds = retry.boundsInRoot
            assertTrue(retryBounds.height >= 47.5f, "Retry needs a 48dp touch target: $retryBounds")
            assertTrue(retryBounds.left >= -0.5f && retryBounds.right <= 360.5f, "Retry outside 360dp: $retryBounds")
            capture(fixture.scene, "reader-settings-retry-360")
            tap(fixture.scene, retry)
            settle(fixture.scene)
            assertFalse(fixture.store.state.value.storageError)
            assertEquals(1, fixture.intents.count { it == ReaderSettingsIntent.Reload }, "Retry must request Reload once.")

            fixture.repository.barrier = WriteBarrier()
            val clearWork = bringIntoView(fixture) { fixture.control(Res.string.reader_work_override_clear) }
            val clearBounds = clearWork.boundsInRoot
            assertTrue(clearBounds.height >= 47.5f, "Clear work override needs a 48dp touch target: $clearBounds")
            assertTrue(clearBounds.left >= -0.5f && clearBounds.right <= 360.5f, "Clear work override outside 360dp: $clearBounds")
            capture(fixture.scene, "reader-settings-clear-work-360")
            tap(fixture.scene, clearWork)
            assertTrue(fixture.repository.barrier.started.isCompleted)
            fixture.repository.barrier.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(1, fixture.clearCalls, "Clear work override must fire once.")
            assertTrue(fixture.store.state.value.workOverrides.isEmpty())
        } finally { fixture.close() }
    }

    @Test
    fun fastPageSpacingDragKeepsLiveDigitsOpaqueAndCommitsOnce() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            val slider = bringIntoView(fixture) { fixture.slider(Res.string.reader_page_gap) }
            startDrag(fixture.scene, slider, from = 0.06f, to = 0.88f)
            val label = fixture.slider(Res.string.reader_page_gap).config[SemanticsProperties.StateDescription]
            val bounds = allNodes(fixture.scene).first { it.hasText(label) }.boundsInRoot
            capture(fixture.scene, "reader-live-spacing")
            val map = fixture.scene.render(testScheduler.currentTime * 1_000_000L).use { it.toComposeImageBitmap().toPixelMap() }
            val darkPixels = (bounds.top.toInt() until bounds.bottom.toInt()).sumOf { y ->
                (bounds.left.toInt() until bounds.right.toInt()).count { x -> map[x, y].green < 0.38f }
            }
            assertTrue(darkPixels > 12, "Live value $label at $bounds was faded during drag ($darkPixels pixels).")
            assertTrue(fixture.intents.isEmpty())
            fixture.scene.sendPointerEvent(PointerEventType.Release, point(slider, 0.88f))
            settle(fixture.scene)
            assertIs<ReaderSettingsIntent.PageGap>(fixture.intents.single())
        } finally { fixture.close() }
    }

    @Test
    fun sliderCommitsOnReleaseAndCannotStartASecondDragDuringTheWrite() = runTest {
        val fixture = Fixture(this, kind = MediaKind.NOVEL)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            val slider = fixture.slider(Res.string.reader_experience_text_size)
            startDrag(fixture.scene, slider, from = 0.2f, to = 0.75f)
            assertTrue(fixture.intents.isEmpty(), "Dragging must not persist every pointer movement.")
            fixture.scene.sendPointerEvent(PointerEventType.Release, point(slider, 0.75f))
            settle(fixture.scene)
            val first = assertIs<ReaderSettingsIntent.TextSize>(fixture.intents.single())
            assertTrue(first.value > fixture.repository.initial.textSizeSp)
            assertTrue(fixture.store.state.value.saving)
            assertTrue(fixture.repository.barrier.started.isCompleted)
            val beforeSecondDrag = fixture.sliderValue(Res.string.reader_experience_text_size)
            startDrag(fixture.scene, fixture.slider(Res.string.reader_experience_text_size), from = 0.25f, to = 0.9f)
            assertEquals(beforeSecondDrag, fixture.sliderValue(Res.string.reader_experience_text_size),
                "A disabled slider must not preview a second value that the store would discard.")
            fixture.assertControlsEnabled(false)
            capture(fixture.scene, "reader-saving-novel-slider")

            // Completing the first write while the ignored pointer is held must not
            // turn that pointer into a new drag when the slider becomes enabled again.
            fixture.repository.barrier.release.complete(Unit)
            settle(fixture.scene)
            val committedSlider = fixture.slider(Res.string.reader_experience_text_size)
            fixture.scene.sendPointerEvent(PointerEventType.Move, point(committedSlider, 0.95f))
            fixture.scene.sendPointerEvent(PointerEventType.Release, point(committedSlider, 0.95f))
            settle(fixture.scene)
            assertEquals(listOf<ReaderSettingsIntent>(first), fixture.intents)
            assertEquals(1, fixture.repository.writes)
            assertEquals(first.value, fixture.store.state.value.settings.textSizeSp)
            assertEquals(first.value.toFloat(), fixture.sliderValue(Res.string.reader_experience_text_size))
            fixture.assertControlsEnabled(true)
            capture(fixture.scene, "reader-saving-novel-committed")
        } finally { fixture.close() }
    }

    @Test
    fun failedSaveRetainsCommittedValuesAndDisabledControlsUntilExplicitRetry() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.repository.barrier.fail = true
            fixture.store.initialize()
            settle(fixture.scene)
            tap(fixture.scene, fixture.control(Res.string.reader_paged))
            settle(fixture.scene)
            fixture.assertControlsEnabled(false)
            fixture.repository.barrier.release.complete(Unit)
            settle(fixture.scene)
            assertFalse(fixture.store.state.value.saving)
            assertTrue(fixture.store.state.value.storageError)
            assertEquals(fixture.repository.initial, fixture.store.state.value.settings)
            assertEquals("Settings fixture write failed.", fixture.store.state.value.error)
            fixture.assertControlsEnabled(false)
            tap(fixture.scene, bringIntoView(fixture) { fixture.control(Res.string.reader_work_override_clear) })
            settle(fixture.scene)
            assertEquals(0, fixture.clearCalls)
            assertEquals(1, fixture.intents.size)
            val retry = bringIntoView(fixture) { fixture.retry() }
            assertTrue(retry.config.getOrNull(SemanticsProperties.Disabled) == null)
            assertTrue(allNodes(fixture.scene).any { it.hasText("Settings fixture write failed.") })
            capture(fixture.scene, "reader-saving-failure")
            tap(fixture.scene, retry)
            settle(fixture.scene)
            assertFalse(fixture.store.state.value.storageError)
            assertEquals(fixture.repository.initial, fixture.store.state.value.settings)
            fixture.assertControlsEnabled(true)
            assertEquals(listOf<ReaderSettingsIntent>(ReaderSettingsIntent.Layout(ReaderLayout.PAGED), ReaderSettingsIntent.Reload), fixture.intents)
            assertEquals(1, fixture.repository.writes, "Reload must not retry the failed setting as a new write.")
        } finally { fixture.close() }
    }

    private class WriteBarrier {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var fail = false
    }

    private class BlockingRepository : ReaderSettingsRepository, ReaderWorkSettingsRepository {
        val initial = ReaderSettings(brightnessPercent = 50)
        override val readerSettings = MutableStateFlow(initial)
        override val readerWorkOverrides = MutableStateFlow(listOf(
            ReaderWorkOverride(work, ReaderLayout.PAGED, ReaderDirection.RIGHT_TO_LEFT, ReaderFit.PAGE),
        ))
        var barrier = WriteBarrier()
        var writes = 0
        private suspend fun commit() {
            val current = barrier
            writes++
            current.started.complete(Unit)
            current.release.await()
            if (current.fail) error("Settings fixture write failed.")
        }
        override suspend fun setReaderSettings(settings: ReaderSettings) {
            commit()
            readerSettings.value = settings
        }
        override suspend fun setReaderWorkOverride(override: ReaderWorkOverride) {
            commit()
            readerWorkOverrides.value = ReaderWorkOverrideLimits.save(readerWorkOverrides.value, override)
        }
        override suspend fun clearReaderWorkOverride(work: ReaderWorkKey) {
            commit()
            readerWorkOverrides.value = readerWorkOverrides.value.filterNot { it.work == work }
        }
    }

    private class Fixture(scope: TestScope, width: Int = 360, val kind: MediaKind = MediaKind.MANGA, dark: Boolean = false) {
        val repository = BlockingRepository()
        val store = ReaderSettingsStore(repository, scope)
        val intents = mutableListOf<ReaderSettingsIntent>()
        val workSettings = mutableListOf<ReaderSettings>()
        var clearCalls = 0
        private var labels = emptyMap<StringResource, String>()
        private val toasts = EviloToastState()
        val scene = ImageComposeScene(width, 960, coroutineContext = scope.backgroundScope.coroutineContext) {
            val current by store.state.collectAsState()
            val translated = resources.associateWith { stringResource(it) }
            SideEffect { labels = translated }
            CompositionLocalProvider(LocalEviloToastState provides toasts) {
                EviloTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        ReaderSettingsSheet(current, hasImages = kind != MediaKind.NOVEL, hasText = true, kind = kind,
                            onIntent = { intents += it; store.dispatch(it) }, onDismiss = {}, work = work,
                            onWorkSettings = { workSettings += it; store.setWorkSettings(work, it) },
                            onClearWorkSettings = { clearCalls++; store.clearWorkSettings(work) },
                            capabilities = ReaderPlatformCapabilities(keepScreenOn = true, orientation = true, volumeKeys = true, brightness = true))
                    }
                }
            }
        }

        fun label(resource: StringResource): String = labels.getValue(resource)
        fun scroll(): SemanticsNode = allNodes(scene).first { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
        private fun controls(): List<SemanticsNode> = descendants(scroll()).filter { node ->
            val config = node.config
            config.getOrNull(SemanticsActions.OnClick) != null || config.getOrNull(SemanticsProperties.Selected) != null ||
                config.getOrNull(SemanticsProperties.ToggleableState) != null || config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null
        }.filterNot { it.hasText(label(Res.string.source_retry)) }

        fun control(resource: StringResource, occurrence: Int = 0): SemanticsNode = controls()
            .filter { it.config.getOrNull(SemanticsActions.OnClick) != null && it.hasText(label(resource)) }
            .sortedBy { it.positionInRoot.y }[occurrence]
        fun slider(resource: StringResource): SemanticsNode = controls().single { node ->
            node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label(resource)) == true
        }
        fun sliderValue(resource: StringResource): Float = slider(resource).config[SemanticsProperties.ProgressBarRangeInfo].current
        fun retry(): SemanticsNode = descendants(scroll()).first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null && node.hasText(label(Res.string.source_retry))
        }
        fun assertControlsEnabled(enabled: Boolean) {
            val controls = controls()
            val workSliders = if (store.state.value.workOverrides.any { it.work == work }) {
                if (kind == MediaKind.NOVEL) 1 else 2
            } else 0
            assertEquals(6 + workSliders, controls.count { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null },
                "The scene must cover every rendered slider, including text, image/TTS and brightness settings.")
            assertTrue(controls.any { it.config.getOrNull(SemanticsProperties.Selected) != null })
            assertTrue(controls.any { it.config.getOrNull(SemanticsProperties.ToggleableState) != null })
            val incorrect = controls.filter { (it.config.getOrNull(SemanticsProperties.Disabled) == null) != enabled }
            assertTrue(incorrect.isEmpty(), "All setting controls must be ${if (enabled) "enabled" else "disabled"}: " +
                incorrect.joinToString { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text }.ifEmpty {
                        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
                    }
                })
        }
        suspend fun close() {
            repository.barrier.release.complete(Unit)
            scene.close()
            store.close()
        }
    }

    private companion object {
        val work = ReaderWorkKey("fixture-source", "fixture-plugin", "fixture-work")
        val resources = listOf(Res.string.settings_plan_reader_reset_defaults, Res.string.reader_paged, Res.string.reader_continuous, Res.string.reader_direction,
            Res.string.reader_ltr, Res.string.reader_work_override, Res.string.reader_work_override_clear,
            Res.string.reader_experience_indicator_title, Res.string.reader_dark, Res.string.reader_orientation_landscape,
            Res.string.reader_experience_text_size, Res.string.reader_page_gap, Res.string.source_retry)
        fun descendants(root: SemanticsNode): List<SemanticsNode> = buildList {
            fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
            visit(root)
        }
        fun allNodes(scene: ImageComposeScene): List<SemanticsNode> = scene.semanticsOwners.flatMap { descendants(it.rootSemanticsNode) }
        fun SemanticsNode.hasText(text: String): Boolean = config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
        fun point(node: SemanticsNode, fraction: Float): Offset = Offset(
            node.boundsInRoot.left + node.boundsInRoot.width * fraction, node.boundsInRoot.center.y,
        )
    }

    private fun TestScope.bringIntoView(fixture: Fixture, find: () -> SemanticsNode): SemanticsNode {
        val node = find()
        val scroll = fixture.scroll()
        val delta = node.positionInRoot.y + node.size.height / 2f - scroll.boundsInRoot.center.y
        assertTrue(scroll.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, delta) == true)
        settle(fixture.scene)
        return find().also { assertTrue(it.boundsInRoot.height > 0f, "The pointer target must be visible after scrolling.") }
    }
    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center)
        settle(scene)
    }
    private fun TestScope.startDrag(scene: ImageComposeScene, node: SemanticsNode, from: Float, to: Float) {
        scene.sendPointerEvent(PointerEventType.Press, point(node, from))
        repeat(8) { step ->
            advanceTimeBy(16)
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            scene.sendPointerEvent(PointerEventType.Move, point(node, from + (to - from) * (step + 1) / 8f))
        }
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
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
