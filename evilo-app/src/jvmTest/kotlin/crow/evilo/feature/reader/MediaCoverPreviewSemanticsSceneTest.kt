package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloTheme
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
class MediaCoverPreviewSemanticsSceneTest {
    @Test
    fun coverPreviewExposesButtonRoleAndHidesWhenUnavailable() = runTest {
        var clicks = 0
        val enabled = previewScene(previewAvailable = true, active = true) { clicks++ }
        try {
            settle(enabled)
            val control = previewNode(enabled)
            assertEquals(Role.Button, control.config.getOrNull(SemanticsProperties.Role))
            assertEquals("Preview cover", control.config.getOrNull(SemanticsActions.OnClick)?.label)
            tap(enabled, control.boundsInRoot.center)
            settle(enabled)
            assertEquals(1, clicks)
        } finally {
            enabled.close()
        }

        for ((available, active) in listOf(false to true, true to false)) {
            val unavailable = previewScene(previewAvailable = available, active = active) { clicks++ }
            try {
                settle(unavailable)
                assertTrue(nodes(unavailable).none { it.config.getOrNull(SemanticsActions.OnClick) != null })
                assertTrue(nodes(unavailable).none { it.config.getOrNull(SemanticsProperties.Role) == Role.Button })
                assertEquals(1, clicks)
            } finally {
                unavailable.close()
            }
        }
    }

    private fun TestScope.previewScene(
        previewAvailable: Boolean,
        active: Boolean,
        onClick: () -> Unit,
    ): ImageComposeScene = ImageComposeScene(200, 200, coroutineContext = backgroundScope.coroutineContext) {
        EviloTheme(darkTheme = false) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(
                    Modifier
                        .size(120.dp)
                        .then(mediaCoverPreviewModifier(previewAvailable, active, "Preview cover", onClick)),
                )
            }
        }
    }

    private fun previewNode(scene: ImageComposeScene): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsActions.OnClick)?.label == "Preview cover"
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
        repeat(12) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }
}
