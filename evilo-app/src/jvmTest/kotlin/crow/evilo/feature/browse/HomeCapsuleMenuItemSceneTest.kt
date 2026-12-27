package crow.evilo.feature.browse

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class HomeCapsuleMenuItemSceneTest {
    @Test
    fun capsuleMenuItemExposesSelectedStateAndClick() = runTest {
        val clicks = mutableListOf<String>()
        val scene = ImageComposeScene(360, 300, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(12.dp)) {
                        HomeCapsuleMenuItem("Manga", EviloIcons.Settings, onClick = { clicks += "Manga" }, selected = true)
                        HomeCapsuleMenuItem("Anime", EviloIcons.Settings, onClick = { clicks += "Anime" }, selected = false)
                        HomeCapsuleMenuItem("Settings", EviloIcons.Settings, onClick = { clicks += "Settings" }, selected = false)
                    }
                }
            }
        }
        try {
            settle(scene)
            assertEquals(true, item(scene, "Manga").config.getOrNull(SemanticsProperties.Selected))
            assertEquals(false, item(scene, "Anime").config.getOrNull(SemanticsProperties.Selected))
            assertEquals(false, item(scene, "Settings").config.getOrNull(SemanticsProperties.Selected))

            tap(scene, item(scene, "Anime").boundsInRoot.center)
            settle(scene)
            assertEquals(listOf("Anime"), clicks)
        } finally {
            scene.close()
        }
    }

    private fun item(scene: ImageComposeScene, label: String): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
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
        repeat(16) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }
}
