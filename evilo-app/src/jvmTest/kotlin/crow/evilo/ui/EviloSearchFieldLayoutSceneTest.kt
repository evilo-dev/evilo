package crow.evilo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.unit.dp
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
class EviloSearchFieldLayoutSceneTest {
    @Test
    fun adaptiveSearchHeightLeavesFollowingActionsVisibleAndClickable() = runTest {
        for (width in listOf(320, 640)) for (fontScale in listOf(1f, 1.6f, 2.8f)) {
            var closed = 0
            var advanced = 0
            val scene = ImageComposeScene(width, 400, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                    EviloTheme(darkTheme = false) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                EviloSearchField("sample", {}, "Search", Modifier.fillMaxWidth(),
                                    showHistory = false, onClose = { closed++ })
                                EviloButton("Next", { advanced++ })
                            }
                        }
                    }
                }
            }
            try {
                settle(scene)
                val field = nodes(scene).single { it.config.getOrNull(SemanticsActions.SetText) != null }
                val fieldBounds = field.boundsInRoot
                assertTrue(fieldBounds.height in 47.5f..maxOf(48f, 22f * fontScale + 16f),
                    "Search height must follow its content, not fill the viewport ($width/$fontScale): $fieldBounds")
                val next = nodes(scene).single {
                    it.config.getOrNull(SemanticsActions.OnClick) != null &&
                        it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Next" } == true
                }
                assertTrue(next.boundsInRoot.height >= 47.5f && next.boundsInRoot.top >= fieldBounds.bottom &&
                    next.boundsInRoot.bottom <= 400f, "The following action must remain visible: ${next.boundsInRoot}")
                val close = nodes(scene).single {
                    it.config.getOrNull(SemanticsActions.OnClick) != null &&
                        it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Close search") == true
                }
                assertTrue(close.boundsInRoot.height >= 47.5f)
                tap(scene, close.boundsInRoot.center)
                settle(scene)
                tap(scene, next.boundsInRoot.center)
                settle(scene)
                assertEquals(1, closed)
                assertEquals(1, advanced)
                val directory = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File)
                if (directory != null) {
                    directory.mkdirs()
                    scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
                        image.encodeToData(EncodedImageFormat.PNG)?.use { data ->
                            File(directory, "search-adaptive-$width-$fontScale.png").writeBytes(data.bytes)
                        }
                    }
                }
            } finally {
                scene.close()
            }
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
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
}
