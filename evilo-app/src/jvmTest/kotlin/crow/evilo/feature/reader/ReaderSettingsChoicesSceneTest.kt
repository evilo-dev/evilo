package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.reader_orientation
import crow.evilo.app.resources.reader_orientation_landscape
import crow.evilo.app.resources.reader_orientation_portrait
import crow.evilo.app.resources.reader_orientation_system
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloSingleChoice
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderSettingsChoicesSceneTest {
    private val orientations = listOf(
        ReaderOrientation.SYSTEM to Res.string.reader_orientation_system,
        ReaderOrientation.PORTRAIT to Res.string.reader_orientation_portrait,
        ReaderOrientation.LANDSCAPE to Res.string.reader_orientation_landscape,
    )

    @Test
    fun orientationChoicesKeepEqualHeightsAtNarrowWidthsAndLargeFonts() = runTest {
        for ((width, scale) in listOf(320 to 1f, 360 to 1f, 640 to 1f, 320 to 1.6f, 360 to 2f)) {
            val scene = ImageComposeScene(width, 480, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                    ChoicePreview {
                        ReaderSegmentedChoices(Res.string.reader_orientation, ReaderOrientation.SYSTEM, true, orientations) {}
                    }
                }
            }
            try {
                settle(scene)
                capture(scene, "orientation-before-$width-$scale")
                val choices = choiceNodes(scene)
                assertEquals(3, choices.size)
                val heights = choices.map { it.boundsInRoot.height }
                assertTrue(heights.all { it >= 48f }, "Every choice needs a 48dp touch target: $heights")
                assertTrue(heights.max() - heights.min() <= 1f,
                    "Orientation choices must have equal heights at $width dp / $scale font scale: $heights")
                assertTextFits(scene)
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun selectingOrientationKeepsGeometryAndAvoidsRepeatWrites() = runTest {
        for (width in listOf(360, 640)) {
            var current by mutableStateOf(ReaderOrientation.SYSTEM)
            val selected = mutableListOf<ReaderOrientation>()
            val scene = ImageComposeScene(width, 480, coroutineContext = backgroundScope.coroutineContext) {
                ChoicePreview {
                    ReaderSegmentedChoices(Res.string.reader_orientation, current, true, orientations) {
                        selected += it
                        current = it
                    }
                }
            }
            try {
                settle(scene)
                val originalBounds = choiceNodes(scene).map { it.boundsInRoot }
                val originalLabelBounds = textBounds(scene)
                assertEquals(4, originalLabelBounds.size, "Compare the heading and each of the three choice labels by identity.")
                tap(scene, choiceNodes(scene).last())
                settle(scene)
                assertEquals(listOf(ReaderOrientation.LANDSCAPE), selected)
                assertTrue(choiceNodes(scene).last().config.getOrNull(SemanticsProperties.Selected) == true)
                assertEquals(originalBounds, choiceNodes(scene).map { it.boundsInRoot }, "Selection must not move any touch target.")
                assertEquals(originalLabelBounds, textBounds(scene), "Selection must not move label text.")
                tap(scene, choiceNodes(scene).last())
                settle(scene)
                assertEquals(1, selected.size, "Tapping the current choice must not write preferences again.")
                assertTextFits(scene)
                capture(scene, "orientation-selected-$width")
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun disabledOrientationDoesNotDispatchOrChangeGeometry() = runTest {
        var enabled by mutableStateOf(true)
        var calls = 0
        val scene = ImageComposeScene(360, 480, coroutineContext = backgroundScope.coroutineContext) {
            ChoicePreview {
                ReaderSegmentedChoices(Res.string.reader_orientation, ReaderOrientation.SYSTEM, enabled, orientations) { calls++ }
            }
        }
        try {
            settle(scene)
            val originalBounds = choiceNodes(scene).map { it.boundsInRoot }
            enabled = false
            settle(scene)
            assertEquals(originalBounds, choiceNodes(scene).map { it.boundsInRoot })
            assertTrue(choiceNodes(scene).all { it.config.getOrNull(SemanticsProperties.Disabled) != null })
            tap(scene, choiceNodes(scene).last())
            settle(scene)
            assertEquals(0, calls)
        } finally {
            scene.close()
        }
    }

    @Test
    fun bilingualLabelsRemainReadableInLightDarkAndLargeTextScenes() = runTest {
        val labelsByLanguage = mapOf(
            "en" to listOf("Follow system", "Portrait", "Landscape"),
            "zh" to listOf("跟随系统", "竖屏", "横屏"),
        )
        for ((language, labels) in labelsByLanguage) {
            for ((width, scale) in listOf(320 to 1f, 360 to 1f, 640 to 1f, 320 to 2f)) {
                for (dark in listOf(false, true)) {
                    val scene = ImageComposeScene(width, 480, coroutineContext = backgroundScope.coroutineContext) {
                        CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                            ChoicePreview(dark) {
                                EviloSingleChoice("Orientation", 0, labels.mapIndexed { index, label -> index to label }, true, {})
                            }
                        }
                    }
                    try {
                        settle(scene)
                        val choices = choiceNodes(scene)
                        assertEquals(3, choices.size)
                        val heights = choices.map { it.boundsInRoot.height }
                        assertTrue(heights.min() >= 48f && heights.max() - heights.min() <= 1f)
                        assertTrue(choices.all { it.boundsInRoot.left >= 32f && it.boundsInRoot.right <= width - 31f })
                        assertTextFits(scene)
                        capture(scene, "choices-$language-$width-$scale-$dark")
                    } finally {
                        scene.close()
                    }
                }
            }
        }
    }

    @Test
    fun actualReaderSheetRendersGroupedControlsAndDispatchesOrientation() = runTest {
        for (width in listOf(320, 360, 640)) {
            val intents = mutableListOf<ReaderSettingsIntent>()
            val toasts = EviloToastState()
            val scene = ImageComposeScene(width, 960, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    EviloTheme(darkTheme = false) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            ReaderSettingsSheet(
                                ReaderSettingsState(initialized = true), hasImages = true, hasText = false,
                                onIntent = { intents += it }, onDismiss = {},
                                capabilities = ReaderPlatformCapabilities(keepScreenOn = true, orientation = true, volumeKeys = true),
                            )
                        }
                    }
                }
            }
            try {
                settle(scene)
                assertTrue(allNodes(scene).any { it.config.getOrNull(SemanticsProperties.Heading) != null },
                    "The actual sheet must use navigable settings-group headings.")
                capture(scene, "reader-sheet-top-$width")
                val scroll = allNodes(scene).first { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
                assertTrue(scroll.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, 10_000f) == true)
                settle(scene)
                val orientationChoices = choiceNodes(scene).filter { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { text ->
                        text.text in listOf("Follow system", "Portrait", "Landscape")
                    } == true
                }
                assertEquals(3, orientationChoices.size)
                capture(scene, "reader-sheet-bottom-$width")
                val portrait = orientationChoices.first { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Portrait" } == true
                }
                tap(scene, portrait)
                settle(scene)
                assertEquals(listOf<ReaderSettingsIntent>(ReaderSettingsIntent.Orientation(ReaderOrientation.PORTRAIT)), intents)
            } finally {
                scene.close()
            }
        }
    }

    @Composable
    private fun ChoicePreview(dark: Boolean = false, content: @Composable () -> Unit) {
        EviloTheme(darkTheme = dark) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.padding(32.dp)) { content() }
            }
        }
    }

    private fun choiceNodes(scene: ImageComposeScene): List<SemanticsNode> = allNodes(scene)
        .filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }
        .sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))

    private fun allNodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    // Segmented buttons raise the selected item's drawing/semantics order. Compare
    // geometry by label identity, not by the traversal order of that selected item.
    private fun textBounds(scene: ImageComposeScene) = allNodes(scene)
        .filter { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null }
        .associate { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text } to node.boundsInRoot
        }

    private fun assertTextFits(scene: ImageComposeScene) {
        val layouts = mutableListOf<TextLayoutResult>()
        allNodes(scene).forEach { it.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts) }
        assertTrue(layouts.isNotEmpty(), "The scene must expose text layout results.")
        // Natural text sizes can round down by less than one physical pixel. Check actual
        // line bounds and truncation, rather than treating that fractional rounding as clipping.
        val overflow = layouts.filter { layout ->
            layout.multiParagraph.didExceedMaxLines || layout.multiParagraph.height > layout.size.height + 1f ||
                (0 until layout.lineCount).any { line ->
                    layout.isLineEllipsized(line) || layout.getLineLeft(line) < -1f ||
                        layout.getLineRight(line) > layout.size.width + 1f
                }
        }
        assertTrue(overflow.isEmpty(), "Choice labels must be fully readable: " + overflow.joinToString { layout ->
            "${layout.layoutInput.text.text}: size=${layout.size}, constraints=${layout.layoutInput.constraints}, " +
                "lineRight=${layout.getLineRight(0)}, paragraphHeight=${layout.multiParagraph.height}, lines=${layout.lineCount}"
        })
    }

    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center)
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(24) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(16)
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
