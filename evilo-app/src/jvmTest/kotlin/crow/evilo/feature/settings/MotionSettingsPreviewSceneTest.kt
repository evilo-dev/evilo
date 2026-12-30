@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package crow.evilo.feature.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import crow.evilo.appearance.AppearanceSettingsStore
import crow.evilo.appearance.IconTransitionStyle
import crow.evilo.appearance.LayoutTransitionStyle
import crow.evilo.appearance.MotionPace
import crow.evilo.appearance.PanelTransitionStyle
import crow.evilo.appearance.TextTransitionStyle
import crow.evilo.appearance.ThemeTransitionStyle
import crow.evilo.storage.EviloPreferencesCodec
import crow.evilo.storage.EviloPreferencesRepository
import crow.evilo.storage.MemoryDataStore
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

class MotionSettingsPreviewSceneTest {
    @Test
    fun customSpeedAndEffectChoicesPersistButPreviewsDoNotWriteSettings() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.store.initialize()
            settle(fixture.scene)
            val speed = nodes(fixture.scene).single { it.config.getOrNull(SemanticsActions.SetProgress) != null }
            assertTrue(speed.config[SemanticsActions.SetProgress].action!!.invoke(137f))
            settle(fixture.scene)
            assertEquals(MotionPace.CUSTOM, fixture.store.state.value.settings.motionPace)
            assertEquals(137, fixture.store.state.value.settings.motion.speedPercent)
            assertEquals(100f / 137f, EviloMotion.durationScale)
            capture(fixture.scene, "motion-custom-speed-360")

            val cases = listOf("Text transitions" to "Zoom", "Icon transitions" to "Slide", "Layout changes" to "Linear", "Panels and states" to "Zoom")
            for ((title, option) in cases) {
                select(fixture.scene, title, option)
                val revision = fixture.store.state.value.revision
                val preview = bring(fixture.scene, "Preview $title")
                assertTrue(preview.boundsInRoot.width >= 47.5f && preview.boundsInRoot.height >= 47.5f)
                tap(fixture.scene, preview)
                settle(fixture.scene)
                assertEquals(revision, fixture.store.state.value.revision, "Preview must not be a preference mutation: $title")
                capture(fixture.scene, "motion-preview-${title.substringBefore(' ').lowercase()}-360")
            }
            val motion = fixture.store.state.value.settings.motion
            assertEquals(TextTransitionStyle.ZOOM, motion.text)
            assertEquals(IconTransitionStyle.SLIDE, motion.icon)
            assertEquals(LayoutTransitionStyle.LINEAR, motion.layout)
            assertEquals(PanelTransitionStyle.ZOOM, motion.panel)
        } finally { fixture.close() }
    }

    @Test
    fun themePreviewChangesOnlyItsOwnSurfaceAndLargeTextControlsStayInsideTheWindow() = runTest {
        for (dark in listOf(false, true)) {
            val fixture = Fixture(this, dark = dark, fontScale = 1.6f)
            try {
                fixture.store.initialize()
                settle(fixture.scene)
                capture(fixture.scene, "motion-large-$dark-360")
                select(fixture.scene, "Theme change", "Fade")
                val settings = fixture.store.state.value.settings
                val revision = fixture.store.state.value.revision
                val preview = bring(fixture.scene, "Preview Theme change")
                tap(fixture.scene, preview)
                settle(fixture.scene)
                assertEquals(settings, fixture.store.state.value.settings)
                assertEquals(revision, fixture.store.state.value.revision)
                assertEquals(ThemeTransitionStyle.FADE, settings.motion.theme)
                val sample = nodes(fixture.scene).first { it.text() == "Light sample" || it.text() == "Dark sample" }
                assertTrue(sample.boundsInRoot.width > 0f)
                val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                sample.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                assertTrue(layouts.all { !it.multiParagraph.didExceedMaxLines })
                nodes(fixture.scene).filter { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.height > 0f }
                    .forEach { assertTrue(it.boundsInRoot.left >= 0f && it.boundsInRoot.right <= 360.5f) }
                capture(fixture.scene, "motion-theme-preview-$dark-360")
                val pixels = fixture.scene.render(testScheduler.currentTime * 1_000_000L).use { it.toComposeImageBitmap().toPixelMap() }
                val bounds = sample.boundsInRoot
                val values = (bounds.top.toInt() until bounds.bottom.toInt()).flatMap { y ->
                    (bounds.left.toInt() until bounds.right.toInt()).map { x -> pixels[x, y].green }
                }
                assertTrue(values.max() - values.min() > 0.4f, "The theme preview must keep its text readable.")
            } finally { fixture.close() }
        }
    }

    @Test
    fun paceHeaderAndPresetLabelsRemainCompleteAtTwoTimesFontScale() = runTest {
        for (dark in listOf(false, true)) {
            val fixture = Fixture(this, dark = dark, fontScale = 2f)
            try {
                fixture.store.initialize()
                settle(fixture.scene)
                capture(fixture.scene, "motion-two-times-$dark-360")
                for (label in listOf("Motion pace", "Reset motion", "Off", "Quick", "Standard", "Gentle")) {
                    val node = nodes(fixture.scene).first { it.text() == label }
                    val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    assertTrue(node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts) == true,
                        "The current label must expose its text layout: $label")
                    assertTrue(layouts.isNotEmpty())
                    // A wrap-content Text can keep a paragraph width of the whole parent.
                    // Check the drawn lines and final visible character, not that paragraph width.
                    assertTrue(layouts.all { layout ->
                        !layout.multiParagraph.didExceedMaxLines && layout.lineCount > 0 &&
                            layout.getLineEnd(layout.lineCount - 1, visibleEnd = true) == label.length &&
                            (0 until layout.lineCount).all { line ->
                                layout.getLineLeft(line) >= -0.5f && layout.getLineRight(line) <= layout.size.width + 0.5f
                            }
                    }, "The complete label must fit at 2x font scale: $label")
                }
            } finally { fixture.close() }
        }
    }

    private class Fixture(scope: TestScope, dark: Boolean = false, fontScale: Float = 1f) {
        val store = AppearanceSettingsStore(EviloPreferencesRepository(MemoryDataStore(EviloPreferencesCodec.fresh())), scope.backgroundScope)
        private val container = koinApplication { modules(module { single { store } }) }
        private val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 1000, coroutineContext = scope.backgroundScope.coroutineContext) {
            KoinIsolatedContext(container) {
                val state by store.state.collectAsState()
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale), LocalEviloToastState provides toasts) {
                    EviloTheme(darkTheme = dark, appearance = state.settings) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { MotionSettingsSection() }
                    }
                }
            }
        }
        suspend fun close() { scene.close(); store.close(); container.close() }
    }
    private fun TestScope.select(scene: ImageComposeScene, title: String, option: String) {
        tap(scene, bring(scene, title))
        settle(scene)
        // Long menus scroll independently of the settings page. Never tap a clipped row
        // (or another channel's trigger that happens to show the same label).
        repeat(12) {
            val choice = nodes(scene).single {
                it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton && it.text() == option &&
                    it.config.getOrNull(SemanticsActions.OnClick) != null
            }
            if (choice.boundsInRoot.height >= 47.5f) {
                tap(scene, choice)
                settle(scene)
                return
            }
            val menu = generateSequence(choice.parent) { it.parent }.first {
                it.config.getOrNull(SemanticsActions.ScrollBy) != null
            }
            menu.config[SemanticsActions.ScrollBy].action!!.invoke(0f, menu.boundsInRoot.height / 2)
            settle(scene, 16)
        }
        error("Could not scroll $option into the $title menu")
    }
    private fun TestScope.bring(scene: ImageComposeScene, description: String): SemanticsNode {
        val scroller = nodes(scene).first { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
        scroller.config[SemanticsActions.ScrollBy].action!!.invoke(0f, -10000f)
        settle(scene, 8)
        repeat(40) {
            val node = nodes(scene).firstOrNull {
                it.config.getOrNull(SemanticsActions.OnClick) != null &&
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true
            }
            val sampleSpace = (if (description.startsWith("Preview")) 184f else 128f) +
                (if (description.contains("Theme")) 48f else 0f)
            if (node != null && node.boundsInRoot.height >= 47.5f && node.boundsInRoot.bottom + sampleSpace <= 1000f) return node
            val scroll = nodes(scene).first { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
            scroll.config[SemanticsActions.ScrollBy].action!!.invoke(0f, 180f)
            settle(scene, 8)
        }
        error("Could not scroll $description into the window")
    }
    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center)
        advanceTimeBy(20); runCurrent(); scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center)
        runCurrent()
    }
    private fun TestScope.settle(scene: ImageComposeScene, frames: Int = 40) {
        repeat(frames) { runCurrent(); scene.render(testScheduler.currentTime * 1_000_000L).close(); advanceTimeBy(24) }
        runCurrent()
    }
    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }
    private fun SemanticsNode.text(): String = config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text.orEmpty()
    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        directory.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
