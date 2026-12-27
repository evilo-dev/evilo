package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import crow.evilo.model.MediaStream
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class AnimePlayerSettingsSceneTest {
    private val streams = listOf(
        MediaStream("Main", "https://media.example/main"),
        MediaStream("Backup", "https://media.example/backup"),
    )

    private inner class Fixture(
        scope: TestScope,
        width: Int,
        dark: Boolean,
        fontScale: Float,
    ) {
        val controller = AnimeVideoController()
        val selectedStreams = mutableListOf<Int>()
        var activeStream by mutableIntStateOf(0)
        var keepScreenOn by mutableIntStateOf(0)
        var autoNext by mutableIntStateOf(0)
        var externalOpened = 0
        val scene = ImageComposeScene(width, 1400, coroutineContext = scope.backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                EviloTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        AnimePlayerSettingsSheet(
                            controller = controller,
                            streams = streams,
                            activeStreamIndex = activeStream,
                            keepScreenOn = keepScreenOn != 0,
                            hasExternalUrl = true,
                            onSelectStream = { index ->
                                selectedStreams += index
                                activeStream = index
                            },
                            onKeepScreenOnChange = { keepScreenOn = if (it) 1 else 0 },
                            autoNext = autoNext != 0,
                            onAutoNextChange = { autoNext = if (it) 1 else 0 },
                            onOpenExternal = { externalOpened++ },
                            onDismiss = {},
                        )
                    }
                }
            }
        }
    }

    @Test
    fun scaleSpeedAndStreamChoicesUseStableSharedSelectionPills() = runTest {
        val fixture = Fixture(this, 360, dark = false, fontScale = 1f)
        try {
            settle(fixture.scene)
            val radios = fixture.radios()
            assertEquals(11, radios.size)
            assertTrue(radios.all { it.boundsInRoot.height >= 39f })
            assertTrue(fixture.radio("1.0x").config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(fixture.radio("Fit").config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(fixture.radio("Main").config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(fixture.button("Reset defaults").config.getOrNull(SemanticsProperties.Disabled) != null)
            assertLabelsReadable(fixture.scene, LABELS)
            capture(fixture.scene, "anime-settings-360")

            val speedBounds = fixture.radio("1.5x").boundsInRoot
            tap(fixture.scene, fixture.radio("1.5x"))
            settle(fixture.scene)
            assertEquals(1.5f, fixture.controller.playbackSpeed)
            assertTrue(fixture.radio("1.5x").config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(fixture.radio("1.0x").config.getOrNull(SemanticsProperties.Selected) != true)
            assertEquals(speedBounds, fixture.radio("1.5x").boundsInRoot)

            tap(fixture.scene, fixture.radio("Fill"))
            settle(fixture.scene)
            assertEquals(VideoScaleMode.FILL, fixture.controller.scaleMode)
            assertTrue(fixture.radio("Fill").config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(fixture.button("Reset defaults").config.getOrNull(SemanticsProperties.Disabled) == null)
            val reset = fixture.button("Reset defaults")
            val resetBounds = reset.boundsInRoot
            assertTrue(resetBounds.height >= 47.5f, "Reset defaults needs a 48dp touch target: $resetBounds")
            assertTrue(resetBounds.left >= -0.5f && resetBounds.right <= 360.5f, "Reset defaults outside 360dp: $resetBounds")
            capture(fixture.scene, "anime-settings-reset-360")

            val streamBounds = fixture.radio("Backup").boundsInRoot
            tap(fixture.scene, fixture.radio("Backup"))
            settle(fixture.scene)
            assertEquals(listOf(1), fixture.selectedStreams)
            assertTrue(fixture.radio("Backup").config.getOrNull(SemanticsProperties.Selected) == true)
            assertEquals(streamBounds, fixture.radio("Backup").boundsInRoot)

            tap(fixture.scene, reset)
            settle(fixture.scene)
            assertEquals(1.0f, fixture.controller.playbackSpeed)
            assertEquals(VideoScaleMode.FIT, fixture.controller.scaleMode)
            assertTrue(fixture.radio("1.0x").config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(fixture.radio("Fit").config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(fixture.radio("Backup").config.getOrNull(SemanticsProperties.Selected) == true)
            assertTrue(fixture.button("Reset defaults").config.getOrNull(SemanticsProperties.Disabled) != null)
        } finally {
            fixture.scene.close()
            assertEquals(0, fixture.externalOpened)
        }
    }

    @Test
    fun externalPlayerActionMeets48dpAndOpensOnce() = runTest {
        val fixture = Fixture(this, 360, dark = false, fontScale = 1f)
        try {
            settle(fixture.scene)
            val open = fixture.button("Open in external player")
            val bounds = open.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Open external player needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Open external player outside 360dp: $bounds")
            capture(fixture.scene, "anime-settings-external-360")
            open.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(fixture.scene)
            assertEquals(1, fixture.externalOpened)
        } finally {
            fixture.scene.close()
        }
    }

    @Test
    fun largeTextAndWideLayoutsKeepEveryChoiceReadable() = runTest {
        for ((width, dark, scale) in listOf(
            Triple(360, false, 2f),
            Triple(640, true, 1f),
        )) {
            val fixture = Fixture(this, width, dark, scale)
            try {
                settle(fixture.scene)
                val radios = fixture.radios()
                assertEquals(11, radios.size)
                assertTrue(radios.all { it.boundsInRoot.height >= 39f })
                assertTrue(radios.all { it.boundsInRoot.left >= 0f && it.boundsInRoot.right <= width + 1f })
                assertLabelsReadable(fixture.scene, LABELS)
                capture(fixture.scene, "anime-settings-$width-$scale-$dark")
            } finally {
                fixture.scene.close()
            }
        }
    }

    private fun Fixture.radios(): List<SemanticsNode> = nodes()
        .filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }

    private fun Fixture.radio(label: String): SemanticsNode = radios().first { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    }

    private fun Fixture.button(label: String): SemanticsNode = nodes().first { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    }

    private fun Fixture.nodes(): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun assertLabelsReadable(scene: ImageComposeScene, labels: Set<String>) {
        val nodes = buildList {
            fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
            scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        nodes.forEach { node ->
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        }
        val matching = layouts.filter { it.layoutInput.text.text in labels }
        assertTrue(matching.size >= labels.size)
        assertTrue(matching.none { layout ->
            layout.multiParagraph.didExceedMaxLines || layout.isLineEllipsized(0) ||
                (0 until layout.lineCount).any { line ->
                    layout.getLineLeft(line) < -1f || layout.getLineRight(line) > layout.size.width + 1f
                }
        })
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
        repeat(24) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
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

    private companion object {
        val LABELS = setOf(
            "0.5x", "0.75x", "1.0x", "1.25x", "1.5x", "2.0x",
            "Fit", "Fill", "Zoom", "Main", "Backup",
        )
    }
}
