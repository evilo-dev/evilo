package crow.evilo.feature.browse

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.feature.settings.SettingLink
import crow.evilo.ui.EviloIcons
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
class ClickableSurfaceSemanticsSceneTest {
    @Test
    fun clickableSurfaceRowsExposeButtonRoleAndActionLabel() = runTest {
        var linkClicks = 0
        val groupScene = ImageComposeScene(360, 240, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SourceGroupHeader("Shared Plugins", 2, false, true, {})
                }
            }
        }
        try {
            settle(groupScene)
            val sourceGroup = nodes(groupScene).single { node ->
                node.config.getOrNull(SemanticsProperties.StateDescription) == "Collapsed; tap to expand"
            }
            assertEquals(Role.Button, sourceGroup.config.getOrNull(SemanticsProperties.Role))
            assertEquals("Collapsed; tap to expand", sourceGroup.config.getOrNull(SemanticsActions.OnClick)?.label)
            assertTrue(sourceGroup.boundsInRoot.height >= 47.5f)
        } finally {
            groupScene.close()
        }

        val moreScene = ImageComposeScene(360, 420, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    PluginMoreScreen(PluginHomeState(), {})
                }
            }
        }
        try {
            settle(moreScene)
            val entries = nodes(moreScene).filter { node -> node.config.getOrNull(SemanticsActions.OnClick) != null }
            assertEquals(3, entries.size)
            entries.forEach { node ->
                assertEquals(Role.Button, node.config.getOrNull(SemanticsProperties.Role))
                assertNotNull(node.config.getOrNull(SemanticsActions.OnClick)?.label)
            }
        } finally {
            moreScene.close()
        }

        val linkScene = ImageComposeScene(360, 240, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SettingLink(EviloIcons.Settings, "Settings", "Open settings", enabled = true) { linkClicks++ }
                }
            }
        }
        try {
            settle(linkScene)
            val link = nodes(linkScene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Settings" } == true
            }
            assertEquals(Role.Button, link.config.getOrNull(SemanticsProperties.Role))
            assertEquals("Settings", link.config.getOrNull(SemanticsActions.OnClick)?.label)
            link.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(linkScene)
            assertEquals(1, linkClicks, "SettingLink click must still fire once.")
            capture(linkScene, "clickable-surface-semantics-360")
        } finally {
            linkScene.close()
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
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
