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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
class PluginReleaseNotesSceneTest {
    @Test
    fun shortReleaseNotesExposeNoClickableSemantics() = runTest {
        val scene = notesScene("Short release note.", enabled = true)
        try {
            settle(scene)
            assertTrue(nodes(scene).none { it.config.getOrNull(SemanticsActions.OnClick) != null },
                "Notes that fit without overflow must not be clickable.")
            assertTrue(nodes(scene).any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Short release note." } == true
            })
        } finally {
            scene.close()
        }
    }

    @Test
    fun longReleaseNotesExposeButtonRoleActionLabelAndExpandedState() = runTest {
        val longNotes = (1..20).joinToString(" ") { "Fixed playback stability issue $it." }
        val scene = notesScene(longNotes, enabled = true)
        try {
            settle(scene)
            val collapsed = clickableNotes(scene)
            assertEquals(Role.Button, collapsed.config.getOrNull(SemanticsProperties.Role))
            assertEquals("Expand release notes", collapsed.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertEquals("Release notes collapsed", collapsed.config.getOrNull(SemanticsProperties.StateDescription))
            capture(scene, "release-notes-collapsed-360")

            tap(scene, collapsed.boundsInRoot.center)
            settle(scene)
            val expanded = clickableNotes(scene)
            assertEquals("Collapse release notes", expanded.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertEquals("Release notes expanded", expanded.config.getOrNull(SemanticsProperties.StateDescription))
            capture(scene, "release-notes-expanded-360")

            tap(scene, expanded.boundsInRoot.center)
            settle(scene)
            val collapsedAgain = clickableNotes(scene)
            assertEquals("Expand release notes", collapsedAgain.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertEquals("Release notes collapsed", collapsedAgain.config.getOrNull(SemanticsProperties.StateDescription))
            assertEquals(1, nodes(scene).count { it.config.getOrNull(SemanticsActions.OnClick) != null })
        } finally {
            scene.close()
        }
    }

    @Test
    fun disabledReleaseNotesKeepStateButIgnoreTaps() = runTest {
        val longNotes = (1..20).joinToString(" ") { "Fixed playback stability issue $it." }
        val scene = notesScene(longNotes, enabled = false)
        try {
            settle(scene)
            val notes = clickableNotes(scene)
            assertNotNull(notes.config.getOrNull(SemanticsProperties.Disabled))
            assertEquals("Release notes collapsed", notes.config.getOrNull(SemanticsProperties.StateDescription))
            tap(scene, notes.boundsInRoot.center)
            settle(scene)
            assertEquals("Release notes collapsed", clickableNotes(scene).config.getOrNull(SemanticsProperties.StateDescription))
        } finally {
            scene.close()
        }
    }

    private fun TestScope.notesScene(notes: String, enabled: Boolean): ImageComposeScene =
        ImageComposeScene(360, 480, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().padding(16.dp)) {
                        PluginReleaseNotes(
                            notes = notes,
                            installationKey = "source:plugin",
                            versionCode = 2L,
                            enabled = enabled,
                        )
                    }
                }
            }
        }

    private fun clickableNotes(scene: ImageComposeScene): SemanticsNode {
        val matches = nodes(scene).filter { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Role) == Role.Button
        }
        return matches.single()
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
