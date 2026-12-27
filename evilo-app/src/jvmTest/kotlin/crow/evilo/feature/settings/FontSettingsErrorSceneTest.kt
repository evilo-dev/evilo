package crow.evilo.feature.settings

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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.datastore.core.DataStore
import coil3.PlatformContext
import crow.evilo.app.AppFontLoader
import crow.evilo.app.resources.*
import crow.evilo.font.EviloFont
import crow.evilo.font.FontCatalog
import crow.evilo.font.FontFiles
import crow.evilo.font.FontLoader
import crow.evilo.font.FontSettingsIntent
import crow.evilo.font.FontSettingsStore
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.ui.EviloTheme
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteReadChannel
import java.io.File
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.EncodedImageFormat
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class FontSettingsErrorSceneTest {
    @Test
    fun storageErrorBannerDisablesRetryWhileRefreshingThenRecovers() = runTest {
        val fixture = Fixture(this, fontScale = 1f)
        try {
            fixture.data.failRead = true
            fixture.store.initialize()
            val gate = CompletableDeferred<Unit>()
            fixture.gate = gate
            settle(fixture.scene)
            assertEquals(STORAGE_ERROR, fixture.store.state.value.storageError)
            assertTrue(fixture.store.state.value.refreshing)
            assertTrue(fixture.hasText(STORAGE_ERROR))
            val blocked = fixture.retryButton()
            assertTrue(blocked.config.getOrNull(SemanticsProperties.Disabled) != null)
            capture(fixture.scene, "fonts-error-refreshing-360")

            fixture.failSync = false
            gate.complete(Unit)
            settleUntil(fixture.scene) { !fixture.store.state.value.refreshing }
            assertEquals(STORAGE_ERROR, fixture.store.state.value.storageError)
            val retry = fixture.retryButton()
            assertTrue(retry.config.getOrNull(SemanticsProperties.Disabled) == null)
            assertTrue(fixture.hasText(STORAGE_ERROR))
            capture(fixture.scene, "fonts-error-storage-360")

            fixture.data.failRead = false
            tap(fixture.scene, retry)
            settleUntil(fixture.scene) {
                fixture.store.state.value.storageError == null && fixture.store.state.value.initialized
            }
            assertNull(fixture.store.state.value.storageError)
            assertFalse(fixture.hasText(STORAGE_ERROR))
            capture(fixture.scene, "fonts-error-storage-recovered-360")
        } finally {
            fixture.close()
        }
    }

    @Test
    fun catalogDiagnosticBannerWrapsAtNormalAndLargeTextAndRetries() = runTest {
        for ((fontScale, captureName) in listOf(1f to "fonts-error-catalog-360", 2f to "fonts-error-catalog-2x")) {
            val fixture = Fixture(this, fontScale = fontScale)
            try {
                fixture.failSync = true
                fixture.store.initialize()
                settleUntil(fixture.scene) {
                    fixture.store.state.value.catalogError != null && !fixture.store.state.value.refreshing
                }
                settle(fixture.scene)
                val state = fixture.store.state.value
                assertTrue(state.catalogError != null)
                val expected = fixture.expectedMessage
                assertTrue(expected.contains("Font manifest failed") || expected.contains("failed"), expected)
                assertTrue(fixture.hasText(expected), "Diagnostic banner must show the redacted failure details.")
                assertTrue(fixture.errorLayoutFits(expected), "Diagnostic banner must wrap without clipping.")
                val retry = fixture.retryButton()
                assertTrue(retry.config.getOrNull(SemanticsProperties.Disabled) == null)
                capture(fixture.scene, captureName)

                fixture.failSync = false
                tap(fixture.scene, retry)
                settleUntil(fixture.scene) {
                    fixture.store.state.value.catalogError == null && !fixture.store.state.value.refreshing
                }
                assertNull(fixture.store.state.value.catalogError)
                assertFalse(fixture.hasText(expected))
                capture(fixture.scene, "$captureName-recovered")
            } finally {
                fixture.close()
            }
        }
    }

    @Test
    fun customPreviewResetButtonMeets48dpAndClearsInput() = runTest {
        val fixture = Fixture(this, fontScale = 1f)
        try {
            fixture.store.initialize()
            settleUntil(fixture.scene) { fixture.store.state.value.initialized && !fixture.store.state.value.refreshing }
            settle(fixture.scene)
            val field = fixture.nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertEquals(true, field.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString("Custom preview")))
            settle(fixture.scene)
            val clear = fixture.nodes().single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Reset preview text" } == true
            }
            val bounds = clear.boundsInRoot
            assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                "Reset preview text needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                "Reset preview text must stay inside 360dp: $bounds")
            capture(fixture.scene, "fonts-preview-reset-360")

            tap(fixture.scene, clear)
            settle(fixture.scene)
            val fieldAfter = fixture.nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertTrue(fieldAfter.config.getOrNull(SemanticsProperties.EditableText)?.text.isNullOrEmpty(),
                "Reset preview text must clear the custom preview field.")
            assertTrue(fixture.nodes().none { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Reset preview text" } == true
            }, "Reset preview button should disappear after clearing the field.")
        } finally {
            fixture.close()
        }
    }

    private class Fixture(scope: TestScope, fontScale: Float) {
        val data = FailingDataStore(EviloPreferences())
        var gate: CompletableDeferred<Unit>? = null
        var failSync = false
        var expectedMessage = ""
        private val manifest = """
            {
              "schemaVersion": 2,
              "mirrors": ["https://gitee.com/natsuki486/fonts/releases/download/{tag}/{file}"],
              "fonts": [
                {
                  "id": "test-font",
                  "files": [ { "fileName": "Test.ttf", "tag": "v1.0.0" } ],
                  "i18n": { "en": { "name": "Test", "author": "Author", "desc": "Fixture font" } }
                }
              ]
            }
        """.trimIndent()
        private val lock = """
            {
              "schemaVersion": 2,
              "files": { "test-font/Test.ttf": { "size": 64, "sha256": "${"0".repeat(64)}", "weight": 400 } }
            }
        """.trimIndent()
        private val engine = MockEngine { request ->
            gate?.await()
            if (failSync) {
                respond(ByteReadChannel("failure".encodeToByteArray()), HttpStatusCode.InternalServerError)
            } else {
                val path = request.url.encodedPath
                val body = when {
                    path.endsWith(".sig") -> "fixture-signature"
                    path.endsWith("fonts.lock.json") -> lock
                    else -> manifest
                }
                respond(ByteReadChannel(body.encodeToByteArray()))
            }
        }.also { engine ->
            engine.config.dispatcher = scope.backgroundScope.coroutineContext[ContinuationInterceptor] as? CoroutineDispatcher
                ?: error("Test scope has no dispatcher")
        }
        private val transport = BoundedHttpTransport(HttpClient(engine), requestTimeoutMillis = 0)
        val store = FontSettingsStore(
            EviloPreferencesRepository(data), TestFiles(), NoOpLoader, transport, scope.backgroundScope, FontCatalog.bundled,
            verifyCatalogSignature = { _, _, signature -> signature == "fixture-signature" },
        )
        private val loader = AppFontLoader(PlatformContext.INSTANCE)
        private val container = koinApplication { modules(module {
            single { store }
            single { loader }
        }) }
        val scene = ImageComposeScene(360, 1000, coroutineContext = scope.backgroundScope.coroutineContext) {
            KoinIsolatedContext(container) {
                val state by store.state.collectAsState()
                val message = state.catalogDownloadFailure?.let { fontDownloadDiagnostic(it) }
                    ?: state.catalogError?.let { stringResource(Res.string.fonts_update_refresh_failed, it) }.orEmpty()
                SideEffect { expectedMessage = message }
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                    EviloTheme(darkTheme = false) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            FontSettingsSection()
                        }
                    }
                }
            }
        }

        fun nodes(): List<SemanticsNode> = buildList {
            fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
            scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
        }

        fun hasText(text: String): Boolean = nodes().any { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
        }

        fun retryButton(): SemanticsNode = nodes().first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Retry" } == true
        }

        fun errorLayoutFits(message: String): Boolean {
            val layouts = mutableListOf<TextLayoutResult>()
            nodes().forEach { node ->
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            }
            val matching = layouts.filter { it.layoutInput.text.text == message }
            if (matching.isEmpty()) return false
            return matching.all { layout ->
                !layout.multiParagraph.didExceedMaxLines && !layout.isLineEllipsized(0) &&
                    (0 until layout.lineCount).none { line ->
                        layout.getLineLeft(line) < -1f || layout.getLineRight(line) > layout.size.width + 1f
                    }
            }
        }

        suspend fun close() {
            gate?.complete(Unit)
            scene.close()
            store.close()
            loader.close()
            transport.close()
            container.close()
        }
    }

    private class FailingDataStore(initial: EviloPreferences) : DataStore<EviloPreferences> {
        private val delegate = MemoryDataStore(initial)
        var failRead = false
        override val data: Flow<EviloPreferences> = flow {
            if (failRead) error(STORAGE_ERROR)
            emitAll(delegate.data)
        }
        override suspend fun updateData(transform: suspend (EviloPreferences) -> EviloPreferences): EviloPreferences =
            delegate.updateData(transform)
    }

    private class TestFiles : FontFiles {
        override suspend fun read(font: EviloFont): ByteArray? = null
        override suspend fun write(font: EviloFont, bytes: ByteArray) = Unit
    }

    private object NoOpLoader : FontLoader {
        override suspend fun prepare(font: EviloFont, bytes: ByteArray) = Unit
    }

    private companion object {
        const val STORAGE_ERROR = "Font storage unavailable. Check available space and retry."
    }

    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        assertTrue(node.boundsInRoot.height > 0f)
        scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center)
        advanceTimeBy(16)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center)
    }

    private fun TestScope.settle(scene: ImageComposeScene, frames: Int = 24) {
        repeat(frames) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }

    private fun TestScope.settleUntil(scene: ImageComposeScene, ready: () -> Boolean) {
        repeat(200) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(16)
            if (ready()) return
            Thread.sleep(5)
        }
        assertTrue(ready(), "Timed out waiting for font settings state.")
    }

    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
