package crow.evilo.feature.settings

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
import com.mikepenz.aboutlibraries.Libs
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
class AboutLibrariesLicenseLinkSceneTest {
    @Test
    fun aboutOpensFromSettingsAndUsesTheRunningVersion() = runTest {
        val host = crow.evilo.plugin.api.HostDescriptor("2.4.9", 25, capabilities = emptySet())
        val page = androidx.compose.runtime.mutableStateOf(false)
        val actions = mutableListOf<crow.evilo.feature.browse.PluginHomeIntent>()
        val toasts = crow.evilo.ui.EviloToastState()
        val scene = ImageComposeScene(360, 960, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                androidx.compose.runtime.CompositionLocalProvider(crow.evilo.ui.LocalEviloToastState provides toasts) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        if (page.value) AppAboutScreen(host) { actions += it }
                        else SettingsHome { actions += it; page.value = true }
                    }
                }
            }
        }
        fun text(value: String) = nodes(scene).first { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == value } == true
        }
        try {
            settle(scene)
            val entry = text("About")
            assertTrue(entry.boundsInRoot.height >= 48f)
            tap(scene, entry.boundsInRoot.center); settle(scene)
            assertEquals(crow.evilo.feature.browse.PluginHomeIntent.ShowSettings(crow.evilo.feature.browse.SettingsSection.ABOUT), actions.single())
            assertEquals(180f, text("Version 2.4.9").boundsInRoot.center.x, 1f)
            assertTrue(text("evilo").boundsInRoot.top < text("Version 2.4.9").boundsInRoot.top)
            capture(scene, "about-360")
            tap(scene, text("Open-source libraries").boundsInRoot.center); settle(scene)
            assertEquals(2, actions.size)
            assertEquals(crow.evilo.feature.browse.PluginHomeIntent.ShowLibraries, actions.last())
        } finally { scene.close() }
    }

    @Test
    fun licenseLinkMeets48dpAndOpensOnce() = runTest {
        val json = """
            {
              "libraries": [
                {
                  "uniqueId": "io.ktor:ktor-client-core",
                  "artifactVersion": "3.4.2",
                  "name": "Ktor Client Core",
                  "developers": [],
                  "licenses": ["Apache-2.0"]
                }
              ],
              "licenses": {
                "Apache-2.0": {
                  "name": "Apache License 2.0",
                  "hash": "Apache-2.0",
                  "url": "https://www.apache.org/licenses/LICENSE-2.0",
                  "content": "Apache license text"
                }
              }
            }
        """.trimIndent()
        val library = Libs.Builder().withJson(json).build().libraries.single()
        var opened: String? = null
        val scene = ImageComposeScene(360, 500, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    OpenSourceLibrary(library = library, openUri = { opened = it }, modifier = Modifier.padding(16.dp))
                }
            }
        }
        try {
            settle(scene)
            val collapsed = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.StateDescription) == "License text collapsed"
            }
            tap(scene, collapsed.boundsInRoot.center)
            settle(scene)
            val link = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "View license" } == true
            }
            val bounds = link.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "View license needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "View license outside 360dp: $bounds")
            assertTrue(bounds.top >= -0.5f && bounds.bottom <= 500.5f, "View license clipped: $bounds")
            capture(scene, "about-libraries-license-link-360")
            link.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals("https://www.apache.org/licenses/LICENSE-2.0", opened, "View license must open its URL once.")
        } finally {
            scene.close()
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        val list = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            list += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return list
    }

    private fun TestScope.tap(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(16)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(20) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(24)
        }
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
