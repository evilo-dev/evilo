package crow.evilo.feature.browse

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class PluginApprovalRowSceneTest {
    @Test
    fun approvalRowUsesSingleToggleableCheckboxTarget() = runTest {
        var approved by mutableStateOf(false)
        var enabled by mutableStateOf(true)
        val changes = mutableListOf<Boolean>()
        val scene = ImageComposeScene(360, 160, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().padding(16.dp)) {
                        PluginApprovalRow(
                            version = "2.0.0",
                            fingerprint = "abc123",
                            approved = approved,
                            enabled = enabled,
                            onApprovedChange = {
                                approved = it
                                changes += it
                            },
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            capture(scene, "plugin-approval-row")
            val row = approvalRows(scene).single()
            assertEquals(ToggleableState.Off, row.config.getOrNull(SemanticsProperties.ToggleableState))
            assertTrue(row.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains("2.0.0") } == true)
            assertNoClickableAncestor(row)

            tap(scene, row.boundsInRoot.center)
            settle(scene)
            assertEquals(listOf(true), changes)
            assertEquals(ToggleableState.On, approvalRows(scene).single().config.getOrNull(SemanticsProperties.ToggleableState))

            val checkboxEdge = approvalRows(scene).single().boundsInRoot
            tap(scene, Offset(checkboxEdge.left + 24f, checkboxEdge.center.y))
            settle(scene)
            assertEquals(listOf(true, false), changes, "Tapping the checkbox area must toggle exactly once.")
            assertEquals(ToggleableState.Off, approvalRows(scene).single().config.getOrNull(SemanticsProperties.ToggleableState))

            enabled = false
            settle(scene)
            val disabled = approvalRows(scene).single()
            assertNotNull(disabled.config.getOrNull(SemanticsProperties.Disabled))
            tap(scene, disabled.boundsInRoot.center)
            settle(scene)
            assertEquals(2, changes.size, "A disabled approval row must ignore taps.")
            assertNoClickableAncestor(disabled)
        } finally {
            scene.close()
        }
    }

    private fun approvalRows(scene: ImageComposeScene): List<SemanticsNode> = nodes(scene).filter { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains("2.0.0") } == true
    }

    private fun assertNoClickableAncestor(node: SemanticsNode) {
        var parent = node.parent
        while (parent != null) {
            assertTrue(parent.config.getOrNull(SemanticsActions.OnClick) == null,
                "The approval row must not be nested in another clickable node.")
            parent = parent.parent
        }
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
