package crow.evilo.feature.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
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
import coil3.Canvas
import coil3.Image
import coil3.PlatformContext
import coil3.memory.MemoryCache
import crow.evilo.app.EviloImages
import crow.evilo.app.resources.*
import crow.evilo.feature.reader.ImageSettingsStore
import crow.evilo.feature.reader.ReaderFit
import crow.evilo.feature.reader.ReaderSettingsStore
import crow.evilo.network.ktor.BoundedHttpTransport
import crow.evilo.storage.EviloPreferences
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastHost
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.EncodedImageFormat
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ImageSettingsSavingSceneTest {
    @Test
    fun imageSaveDisablesOnlyItsControlsAndLeavesFitAndCacheClearIndependent() = runTest {
        for ((width, dark) in listOf(360 to false, 960 to true)) {
            val fixture = Fixture(this, width, dark)
            try {
                fixture.initialize()
                settle(fixture.scene)
                fixture.assertAvailability(imageEnabled = true, fitEnabled = true)
                tap(fixture.scene, fixture.prefetch("4"))
                settle(fixture.scene)
                assertTrue(fixture.imageStore.state.value.saving)
                assertTrue(fixture.data.image.entered.isCompleted)
                capture(fixture.scene, "images-saving-$width-$dark")
                fixture.assertAvailability(imageEnabled = false, fitEnabled = true)
                tap(fixture.scene, fixture.prefetch("2"))
                tap(fixture.scene, bringIntoView(fixture) { fixture.fade() })
                settle(fixture.scene)
                assertEquals(1, fixture.data.attemptedUpdates)
                assertTrue(fixture.imageStore.state.value.settings.pageFade)
                assertEquals(0, fixture.imageStore.state.value.settings.readerPrefetchPages)

                val clear = bringIntoView(fixture) { fixture.clearCache() }
                assertTrue(clear.boundsInRoot.height >= 47.5f,
                    "Clear cache needs a 48dp touch target: ${clear.boundsInRoot}")
                assertTrue(clear.boundsInRoot.left >= -0.5f && clear.boundsInRoot.right <= width + 0.5f,
                    "Clear cache outside $width viewport: ${clear.boundsInRoot}")
                assertTrue(clear.config.getOrNull(SemanticsProperties.Disabled) == null)
                tap(fixture.scene, clear)
                settle(fixture.scene)
                assertEquals(0L, fixture.images.cacheUsage.value)
                assertEquals(fixture.cacheClearedLabel, assertNotNull(fixture.toasts.current).message)
                assertTrue(fixture.clearCache().config.getOrNull(SemanticsProperties.Disabled) != null)
                tap(fixture.scene, bringIntoView(fixture) { fixture.fitPage() })
                settle(fixture.scene)
                assertTrue(fixture.reader.state.value.saving, "Fit must accept its own write even while image preferences are saving.")
                assertEquals(2, fixture.data.attemptedUpdates)
                fixture.data.image.release.complete(Unit)
                settle(fixture.scene)
                assertEquals(4, fixture.imageStore.state.value.settings.readerPrefetchPages)
                assertTrue(fixture.data.reader.entered.isCompleted)
                fixture.assertAvailability(imageEnabled = true, fitEnabled = false)
                fixture.data.reader.release.complete(Unit)
                settle(fixture.scene)
                fixture.assertAvailability(imageEnabled = true, fitEnabled = true)
                assertEquals(ReaderFit.PAGE, fixture.reader.state.value.settings.fit)
                assertEquals(1, fixture.data.imageWrites)
                assertEquals(1, fixture.data.readerWrites)
                assertEquals(0, fixture.httpRequests)
                capture(fixture.scene, "images-committed-$width-$dark")
            } finally { fixture.close() }
        }
    }

    @Test
    fun fitSaveDoesNotDisableImagePreferencesAndRejectsASecondFitSubmission() = runTest {
        val fixture = Fixture(this, 960, true)
        try {
            fixture.initialize()
            settle(fixture.scene)
            tap(fixture.scene, fixture.fitPage())
            settle(fixture.scene)
            assertTrue(fixture.reader.state.value.saving)
            assertTrue(fixture.data.reader.entered.isCompleted)
            capture(fixture.scene, "images-fit-saving")
            fixture.assertAvailability(imageEnabled = true, fitEnabled = false)
            tap(fixture.scene, fixture.fitWidth())
            settle(fixture.scene)
            assertEquals(1, fixture.data.attemptedUpdates)
            assertEquals(ReaderFit.WIDTH, fixture.reader.state.value.settings.fit)
            tap(fixture.scene, fixture.prefetch("4"))
            settle(fixture.scene)
            assertTrue(fixture.imageStore.state.value.saving)
            assertEquals(2, fixture.data.attemptedUpdates)
            fixture.data.reader.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(ReaderFit.PAGE, fixture.reader.state.value.settings.fit)
            assertTrue(fixture.data.image.entered.isCompleted)
            fixture.assertAvailability(imageEnabled = false, fitEnabled = true)
            fixture.data.image.release.complete(Unit)
            settle(fixture.scene)
            assertEquals(4, fixture.imageStore.state.value.settings.readerPrefetchPages)
            fixture.assertAvailability(imageEnabled = true, fitEnabled = true)
            assertEquals(1, fixture.data.readerWrites)
            assertEquals(1, fixture.data.imageWrites)
            capture(fixture.scene, "images-fit-committed")
        } finally { fixture.close() }
    }

    @Test
    fun failedWritesDisableOnlyTheirOwnerAndExplicitRetryRestoresTheCommittedValues() = runTest {
        for (imageFailure in listOf(true, false)) {
            val fixture = Fixture(this, 360, false)
            try {
                fixture.initialize()
                settle(fixture.scene)
                val gate = if (imageFailure) fixture.data.image else fixture.data.reader
                gate.fail = true
                tap(fixture.scene, if (imageFailure) fixture.prefetch("4") else fixture.fitPage())
                settle(fixture.scene)
                fixture.assertAvailability(imageEnabled = !imageFailure, fitEnabled = imageFailure)
                gate.release.complete(Unit)
                settle(fixture.scene)
                assertEquals(imageFailure, fixture.imageStore.state.value.storageError)
                assertEquals(!imageFailure, fixture.reader.state.value.storageError)
                assertEquals(fixture.data.initial, fixture.data.data.first())
                fixture.assertAvailability(imageEnabled = !imageFailure, fitEnabled = imageFailure)
                assertTrue(fixture.hasText(fixture.failureLabel))
                capture(fixture.scene, "images-save-failure-$imageFailure")
                val retry = bringIntoView(fixture) { fixture.retry() }
                assertTrue(retry.config.getOrNull(SemanticsProperties.Disabled) == null)
                tap(fixture.scene, retry)
                settle(fixture.scene)
                assertFalse(fixture.imageStore.state.value.storageError)
                assertFalse(fixture.reader.state.value.storageError)
                fixture.assertAvailability(imageEnabled = true, fitEnabled = true)
                assertEquals(fixture.data.initial, fixture.data.data.first())
                assertEquals(1, fixture.data.attemptedUpdates, "Reload must not resubmit the failed value.")
            } finally { fixture.close() }
        }
    }

    @Test
    fun selectorGroupsUseSharedControlsAndRemainReadable() = runTest {
        for ((width, dark, scale) in listOf(
            Triple(360, false, 1f),
            Triple(360, false, 2f),
            Triple(640, true, 1f),
        )) {
            val fixture = Fixture(this, width, dark, fontScale = scale)
            try {
                fixture.initialize()
                settle(fixture.scene)
                val radios = fixture.radioControls()
                assertEquals(8, radios.size, "Prefetch, fit and cache budget must all use the shared single-choice control.")
                assertTrue(fixture.control("Off").config.getOrNull(SemanticsProperties.Selected) == true)
                assertTrue(fixture.control("Fit width").config.getOrNull(SemanticsProperties.Selected) == true)
                assertTrue(fixture.control("32 MiB").config.getOrNull(SemanticsProperties.Selected) == true)
                val labels = setOf("Off", "2", "4", "Fit page", "Fit width", "16 MiB", "32 MiB", "64 MiB")
                val layouts = fixture.textLayouts().filter { it.layoutInput.text.text in labels }
                assertEquals(labels.size, layouts.size)
                assertTrue(layouts.none { layout ->
                    layout.multiParagraph.didExceedMaxLines || layout.isLineEllipsized(0) ||
                        (0 until layout.lineCount).any { line ->
                            layout.getLineLeft(line) < -1f || layout.getLineRight(line) > layout.size.width + 1f
                        }
                }, "Image setting labels must stay readable at $width/$scale.")
                for (label in labels) {
                    val visible = bringIntoView(fixture) { fixture.control(label) }
                    assertTrue(visible.boundsInRoot.height >= 47f, "Control $label must keep 48dp height.")
                    assertTrue(visible.boundsInRoot.left >= 0f && visible.boundsInRoot.right <= width + 1f)
                }
                bringIntoView(fixture) { fixture.control("Off") }
                capture(fixture.scene, "images-selectors-$width-${scale}-$dark")

                tap(fixture.scene, fixture.control("Fit width"))
                tap(fixture.scene, fixture.control("Off"))
                tap(fixture.scene, fixture.control("32 MiB"))
                settle(fixture.scene)
                assertEquals(0, fixture.data.attemptedUpdates, "Tapping the selected choice must not write again.")
            } finally { fixture.close() }
        }
    }

    private class WriteGate {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var fail = false
        suspend fun awaitCommit() {
            entered.complete(Unit)
            release.await()
            if (fail) error("Image settings fixture write failed.")
        }
    }
    private class GatedDataStore : DataStore<EviloPreferences> {
        val initial = EviloPreferences()
        private val delegate = MemoryDataStore(initial)
        override val data = delegate.data
        val image = WriteGate()
        val reader = WriteGate()
        var attemptedUpdates = 0
        var imageWrites = 0
        var readerWrites = 0
        override suspend fun updateData(transform: suspend (EviloPreferences) -> EviloPreferences): EviloPreferences {
            attemptedUpdates++
            return delegate.updateData { current ->
                val next = transform(current)
                if (next.imageSettings != current.imageSettings) { imageWrites++; image.awaitCommit() }
                if (next.readerSettings != current.readerSettings) { readerWrites++; reader.awaitCommit() }
                next
            }
        }
    }
    private class CacheImage : Image {
        override val width = 2
        override val height = 3
        override val size = 24L
        override val shareable = true
        override fun draw(canvas: Canvas) = Unit
    }

    private class Fixture(scope: TestScope, width: Int, dark: Boolean, fontScale: Float = 1f) {
        val data = GatedDataStore()
        private val preferences = EviloPreferencesRepository(data)
        val imageStore = ImageSettingsStore(preferences, scope)
        val reader = ReaderSettingsStore(preferences, scope)
        var httpRequests = 0
        private val transport = BoundedHttpTransport(HttpClient(MockEngine {
            httpRequests++
            error("This settings scene must not send HTTP requests.")
        }) { followRedirects = false }, requestTimeoutMillis = 0)
        val images = EviloImages(PlatformContext.INSTANCE, transport)
        val toasts = EviloToastState()
        private val container = koinApplication { modules(module { single { imageStore }; single { reader }; single { images } }) }
        var fitPageLabel = ""
        var fitWidthLabel = ""
        var fadeLabel = ""
        var clearLabel = ""
        var retryLabel = ""
        var failureLabel = ""
        var cacheClearedLabel = ""
        val scene = ImageComposeScene(width, 960, coroutineContext = scope.backgroundScope.coroutineContext) {
            val page = stringResource(Res.string.images_fit_page)
            val fitWidth = stringResource(Res.string.images_fit_width)
            val fade = stringResource(Res.string.images_page_fade)
            val clear = stringResource(Res.string.images_clear_cache)
            val retry = stringResource(Res.string.app_retry)
            val failure = stringResource(Res.string.images_settings_failed)
            val cleared = stringResource(Res.string.images_cache_cleared)
            SideEffect { fitPageLabel = page; fitWidthLabel = fitWidth; fadeLabel = fade; clearLabel = clear;
                retryLabel = retry; failureLabel = failure; cacheClearedLabel = cleared }
            KoinIsolatedContext(container) {
                CompositionLocalProvider(LocalEviloToastState provides toasts,
                    LocalDensity provides Density(1f, fontScale)) {
                    EviloTheme(darkTheme = dark) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            SettingsDetailList(rememberLazyListState()) { item(key = "images") { ImageSettingsSection() } }
                        }
                        EviloToastHost(toasts, expanded = width >= 840)
                    }
                }
            }
        }
        suspend fun initialize() {
            imageStore.initialize()
            reader.initialize()
            assertNotNull(images.loader.memoryCache)[MemoryCache.Key("fixture-cache")] = MemoryCache.Value(CacheImage())
            images.refreshCacheUsage()
        }
        private fun actions(): List<SemanticsNode> = descendants(scroll()).filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
        fun radioControls(): List<SemanticsNode> = actions().filter {
            it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton
        }
        fun control(label: String): SemanticsNode = actions().single { it.hasText(label) }
        fun textLayouts(): List<TextLayoutResult> {
            val layouts = mutableListOf<TextLayoutResult>()
            allNodes(scene).forEach { node ->
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            }
            return layouts
        }
        fun fitControls(): List<SemanticsNode> = actions().filter { it.hasText(fitPageLabel) || it.hasText(fitWidthLabel) }
        fun imageControls(): List<SemanticsNode> = actions().filterNot {
            it.hasText(fitPageLabel) || it.hasText(fitWidthLabel) || it.hasText(clearLabel) || it.hasText(retryLabel)
        }
        fun prefetch(label: String): SemanticsNode = actions().single { it.hasText(label) }
        fun fitPage(): SemanticsNode = fitControls().single { it.hasText(fitPageLabel) }
        fun fitWidth(): SemanticsNode = fitControls().single { it.hasText(fitWidthLabel) }
        fun fade(): SemanticsNode = actions().single { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(fadeLabel) == true }
        fun clearCache(): SemanticsNode = actions().single { it.hasText(clearLabel) }
        fun retry(): SemanticsNode = actions().single { it.hasText(retryLabel) }
        fun scroll(): SemanticsNode = allNodes(scene).first { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
        fun hasText(text: String): Boolean = allNodes(scene).any { it.hasText(text) }
        fun assertAvailability(imageEnabled: Boolean, fitEnabled: Boolean) {
            val image = imageControls()
            val fit = fitControls()
            assertEquals(8, image.size, "Cover all prefetch, budget, fade and preview controls.")
            assertEquals(2, fit.size)
            assertTrue(image.all { (it.config.getOrNull(SemanticsProperties.Disabled) == null) == imageEnabled },
                "Image preferences must be disabled only while their own store is saving or has a storage error.")
            assertTrue(fit.all { (it.config.getOrNull(SemanticsProperties.Disabled) == null) == fitEnabled },
                "Fit controls must follow ReaderSettingsStore, independently of ImageSettingsStore.")
        }
        suspend fun close() {
            data.image.release.complete(Unit)
            data.reader.release.complete(Unit)
            scene.close()
            imageStore.close()
            reader.close()
            images.close()
            transport.close()
            container.close()
        }
    }
    private companion object {
        fun descendants(root: SemanticsNode): List<SemanticsNode> = buildList {
            fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
            visit(root)
        }
        fun allNodes(scene: ImageComposeScene): List<SemanticsNode> = scene.semanticsOwners.flatMap { descendants(it.rootSemanticsNode) }
        fun SemanticsNode.hasText(text: String): Boolean = config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }
    private fun TestScope.bringIntoView(fixture: Fixture, find: () -> SemanticsNode): SemanticsNode {
        val node = find()
        val scroll = fixture.scroll()
        val delta = node.positionInRoot.y + node.size.height / 2f - scroll.boundsInRoot.center.y
        assertTrue(scroll.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, delta) == true)
        settle(fixture.scene)
        return find().also { assertTrue(it.boundsInRoot.height > 0f) }
    }
    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        assertTrue(node.boundsInRoot.height > 0f)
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
