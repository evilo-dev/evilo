package crow.evilo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class EviloButtonSceneTest {
    @Test
    fun buttonTonesSizesAndIconActionsKeepTouchTargetsAndSingleDispatch() = runTest {
        var clicks = 0
        var iconClicks = 0
        val scene = ImageComposeScene(360, 320, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EviloButton("Read now", onClick = { clicks++ }, tone = EviloButtonTone.PRIMARY)
                            EviloButton("Favorite", onClick = { clicks++ }, tone = EviloButtonTone.TONAL,
                                icon = EviloIcons.Favorite)
                            EviloButton("Download", onClick = { clicks++ }, tone = EviloButtonTone.OUTLINED,
                                size = EviloButtonSize.COMPACT)
                            EviloButton("Disabled", onClick = { clicks++ }, enabled = false)
                            EviloIconButton(EviloIcons.Search, "Search", onClick = { iconClicks++ })
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            val primary = node(scene, "Read now")
            val tonal = node(scene, "Favorite")
            val compact = node(scene, "Download")
            val disabled = node(scene, "Disabled")
            val icon = nodeWithDescription(scene, "Search")
            assertEquals(48f, primary.boundsInRoot.height, 1f)
            assertEquals(48f, tonal.boundsInRoot.height, 1f)
            assertEquals(40f, compact.boundsInRoot.height, 1f)
            assertEquals(Role.Button, primary.config.getOrNull(SemanticsProperties.Role))
            assertEquals(Role.Button, compact.config.getOrNull(SemanticsProperties.Role))
            assertNotNull(disabled.config.getOrNull(SemanticsProperties.Disabled))
            assertEquals(48f, icon.boundsInRoot.height, 1f)
            assertEquals(48f, icon.boundsInRoot.width, 1f)
            assertEquals(Role.Button, icon.config.getOrNull(SemanticsProperties.Role))

            tap(scene, primary.boundsInRoot.center)
            settle(scene)
            assertEquals(1, clicks)
            tap(scene, compact.boundsInRoot.center)
            settle(scene)
            assertEquals(2, clicks)
            tap(scene, icon.boundsInRoot.center)
            settle(scene)
            assertEquals(1, iconClicks)
        } finally {
            scene.close()
        }
    }

    private fun node(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

    private fun nodeWithDescription(scene: ImageComposeScene, description: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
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
        repeat(20) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }
}
