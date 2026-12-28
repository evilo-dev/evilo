package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.tts_pause
import crow.evilo.app.resources.tts_play
import crow.evilo.app.resources.tts_stop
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
import org.jetbrains.compose.resources.getString
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderTtsFloatingBarSceneTest {
    @Test
    fun playPauseAndStopButtonsMeet48dpAndActOnce() = checkControls(width = 360, fontScale = 1.6f)

    @Test
    fun narrowBarKeepsBothControlsAtDoubleFontScale() = checkControls(width = 280, fontScale = 2f)

    private fun checkControls(width: Int, fontScale: Float) = runTest {
        for (speaking in listOf(false, true)) {
            var toggles = 0
            var stops = 0
            val scene = ImageComposeScene(width, 160, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                    EviloTheme(darkTheme = false) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                ReaderTtsFloatingBar(
                                    speaking = speaking,
                                    ratePercent = 100,
                                    onPlayPause = { toggles++ },
                                    onStop = { stops++ },
                                )
                            }
                        }
                    }
                }
            }
            try {
                settle(scene)
                val labels = listOf(
                    getString(if (speaking) Res.string.tts_pause else Res.string.tts_play),
                    getString(Res.string.tts_stop),
                )
                val controls = labels.map { it to control(scene, it) }
                controls.forEach { (label, node) ->
                    val bounds = node.boundsInRoot
                    assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                        "$label needs a 48dp touch target: $bounds")
                    assertTrue(bounds.left >= -0.5f && bounds.right <= width + 0.5f,
                        "$label must stay inside ${width}dp: $bounds")
                }
                val a = controls[0].second.boundsInRoot
                val b = controls[1].second.boundsInRoot
                assertTrue(a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                    a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                    "TTS controls must not overlap: $a / $b")
                capture(scene, "reader-tts-bar-${if (speaking) "speaking" else "paused"}-$width")

                controls.forEach { (_, node) -> tap(scene, node.boundsInRoot.center) }
                settle(scene)
                assertEquals(1, toggles, "Play/pause must fire once.")
                assertEquals(1, stops, "Stop must fire once.")
            } finally {
                scene.close()
            }
        }
    }

    private fun control(scene: ImageComposeScene, description: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
        }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.tap(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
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
            image.encodeToData(EncodedImageFormat.PNG)?.use { data ->
                File(directory, "$name.png").writeBytes(data.bytes)
            }
        }
    }
}
