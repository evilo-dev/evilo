package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.app.resources.*
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastHost
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloPageActive
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.EncodedImageFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderSettingsResetSceneTest {
    @Test
    fun resetWaitsForCommitThenShowsCompletionOnceAndDoesNotReplayOnReopen() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            tap(fixture.scene, fixture.resetButton())
            settle(fixture.scene)
            assertTrue(fixture.repository.started.isCompleted)
            assertTrue(fixture.store.state.value.saving)
            assertNull(fixture.toasts.current, "A blocked reset must not claim success before persistence commits.")
            assertTrue(fixture.resetButton().config.getOrNull(SemanticsProperties.Disabled) != null)
            tap(fixture.scene, fixture.resetButton())
            fixture.repository.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(ReaderSettings(), fixture.store.state.value.settings)
            assertEquals(1, fixture.repository.writes)
            assertEquals(1L, fixture.store.state.value.resetSuccessCount)
            val notice = assertNotNull(fixture.toasts.current)
            assertEquals(fixture.completionLabel, notice.message)
            assertFalse(notice.error)
            capture(fixture.scene, "reader-reset-success")
            fixture.toasts.dismiss(notice.id)
            settle(fixture.scene)
            assertNull(fixture.toasts.current, "Recomposition must not replay the same completion.")
            fixture.open = false
            settle(fixture.scene)
            fixture.open = true
            settle(fixture.scene)
            assertNull(fixture.toasts.current, "Opening a new sheet must not replay an old reset result.")
        } finally { fixture.close() }
    }

    @Test
    fun failedResetKeepsOriginalSettingsAndErrorWithoutSuccessToast() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.repository.fail = true
            fixture.store.initialize()
            settle(fixture.scene)
            tap(fixture.scene, fixture.resetButton())
            settle(fixture.scene)
            assertNull(fixture.toasts.current, "Failure must not be preceded by a premature success notice.")
            fixture.repository.release.complete(Unit)
            settle(fixture.scene)
            assertTrue(fixture.store.state.value.storageError)
            assertEquals(fixture.repository.initial, fixture.store.state.value.settings)
            assertEquals("Reset fixture write failed.", fixture.store.state.value.error)
            assertEquals(0L, fixture.store.state.value.resetSuccessCount)
            assertNull(fixture.toasts.current)
            assertTrue(allNodes(fixture.scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Reset fixture write failed." } == true
            })
            capture(fixture.scene, "reader-reset-failure")
        } finally { fixture.close() }
    }

    @Test
    fun closingDuringResetAndReopeningAfterCommitDoesNotShowStaleSuccess() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            tap(fixture.scene, fixture.resetButton())
            settle(fixture.scene)
            fixture.open = false
            settle(fixture.scene)
            fixture.repository.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(ReaderSettings(), fixture.store.state.value.settings)
            assertNull(fixture.toasts.current, "A disposed sheet must not publish a delayed completion.")
            fixture.open = true
            settle(fixture.scene)
            assertNull(fixture.toasts.current)
        } finally { fixture.close() }
    }

    @Test
    fun inactiveSheetDoesNotPublishOrReplayACompletionAfterReactivation() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            tap(fixture.scene, fixture.resetButton())
            settle(fixture.scene)
            fixture.active = false
            settle(fixture.scene)
            fixture.repository.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(1L, fixture.store.state.value.resetSuccessCount)
            assertNull(fixture.toasts.current)
            fixture.active = true
            settle(fixture.scene)
            assertNull(fixture.toasts.current, "Reactivation must not publish a stale reset result.")
        } finally { fixture.close() }
    }

    @Test
    fun anOrdinarySettingChangeToDefaultValuesDoesNotAnnounceAReset() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            fixture.store.dispatch(ReaderSettingsIntent.Layout(ReaderLayout.CONTINUOUS))
            fixture.repository.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(ReaderSettings(), fixture.store.state.value.settings)
            assertEquals(0L, fixture.store.state.value.resetSuccessCount)
            assertNull(fixture.toasts.current, "Default-valued settings are not evidence that Reset completed.")
        } finally { fixture.close() }
    }

    private class BlockingRepository : ReaderSettingsRepository {
        val initial = ReaderSettings(layout = ReaderLayout.PAGED)
        override val readerSettings = MutableStateFlow(initial)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var writes = 0
        var fail = false
        override suspend fun setReaderSettings(settings: ReaderSettings) {
            writes++
            started.complete(Unit)
            release.await()
            if (fail) error("Reset fixture write failed.")
            readerSettings.value = settings
        }
    }

    private class Fixture(scope: TestScope) {
        val repository = BlockingRepository()
        val store = ReaderSettingsStore(repository, scope)
        val toasts = EviloToastState()
        var open by mutableStateOf(true)
        var active by mutableStateOf(true)
        var resetLabel = ""
        var completionLabel = ""
        val scene = ImageComposeScene(360, 900, coroutineContext = scope.backgroundScope.coroutineContext) {
            val current by store.state.collectAsState()
            val reset = stringResource(Res.string.settings_plan_reader_reset_defaults)
            val completion = stringResource(Res.string.settings_plan_reader_reset_done)
            SideEffect { resetLabel = reset; completionLabel = completion }
            CompositionLocalProvider(LocalEviloToastState provides toasts, LocalEviloPageActive provides active) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        if (open) ReaderSettingsSheet(current, hasImages = true, hasText = false,
                            onIntent = store::dispatch, onDismiss = { open = false }, capabilities = ReaderPlatformCapabilities())
                    }
                    EviloToastHost(toasts, expanded = false)
                }
            }
        }

        fun resetButton(): SemanticsNode = allNodes(scene).first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == resetLabel } == true
        }

        suspend fun close() {
            repository.release.complete(Unit)
            scene.close()
            store.close()
        }
    }

    private companion object {
        fun allNodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
            fun visit(node: SemanticsNode) {
                add(node)
                node.children.forEach(::visit)
            }
            scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
        }
    }

    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center)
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
