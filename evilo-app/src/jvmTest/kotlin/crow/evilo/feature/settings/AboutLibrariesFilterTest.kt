package crow.evilo.feature.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import com.mikepenz.aboutlibraries.Libs
import crow.evilo.feature.browse.PluginHomeState
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import org.jetbrains.skia.EncodedImageFormat
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class AboutLibrariesFilterTest {
    @Test
    fun matchesOpenSourceLibraryFiltersByNameUniqueIdVersionAndLicense() {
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
                  "hash": "Apache-2.0"
                }
              }
            }
        """.trimIndent()
        val library = Libs.Builder().withJson(json).build().libraries.single()

        assertTrue(matchesOpenSourceLibrary(library, ""))
        assertTrue(matchesOpenSourceLibrary(library, "   "))
        assertTrue(matchesOpenSourceLibrary(library, "ktor"))
        assertTrue(matchesOpenSourceLibrary(library, "io.ktor"))
        assertTrue(matchesOpenSourceLibrary(library, "3.4.2"))
        assertTrue(matchesOpenSourceLibrary(library, "apache"))
        assertFalse(matchesOpenSourceLibrary(library, "MIT"))
    }

    @Test
    fun aboutLibrariesScreenCentersContentOnWideViewportAndFiltersCleanly() = runTest {
        val toasts = EviloToastState()
        val scene = ImageComposeScene(1400, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    AboutLibrariesScreen(state = PluginHomeState(), dispatch = {})
                }
            }
        }
        try {
            var searchField: SemanticsNode? = null
            repeat(60) {
                frame(scene)
                searchField = allNodes(scene).firstOrNull {
                    it.config.getOrNull(SemanticsActions.SetText) != null
                }
                if (searchField != null) return@repeat
                runBlocking { delay(20) }
            }
            val field = searchField
            assertNotNull(field, "AboutLibrariesScreen should finish loading and display the filter search field.")
            val width = field.boundsInRoot.width
            val centerX = (field.boundsInRoot.left + field.boundsInRoot.right) / 2f
            assertTrue(
                width <= 904f,
                "Search field should be constrained near ReaderMaxWidth (900dp) on a 1400px wide viewport (actual width=$width).",
            )
            assertTrue(
                abs(centerX - 700f) <= 8f,
                "Search field should be horizontally centered on a 1400px wide viewport (actual center=$centerX).",
            )

            field.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString("zzz-definitely-missing-lib"))
            repeat(24) { frame(scene) }
            val clearButton = allNodes(scene).firstOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any {
                        it.text.contains("Clear", ignoreCase = true) || it.text.contains("清除")
                    } == true
            }
            assertNotNull(clearButton, "No-match state should expose a Clear filters button.")
            assertTrue(clearButton.boundsInRoot.height >= 47.5f,
                "Clear filters needs a 48dp touch target: ${clearButton.boundsInRoot}")
            capture(scene, "about-libraries-filter-empty-1400")
            clearButton.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            repeat(24) { frame(scene) }
            assertTrue(
                allNodes(scene).none { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any {
                        it.text.contains("zzz-definitely-missing-lib")
                    } == true
                },
                "Clearing filters should dismiss the no-match query.",
            )
        } finally {
            scene.close()
        }
    }

    @Test
    fun openSourceLibraryRowDescribesExpandedState() = runTest {
        val toasts = EviloToastState()
        val scene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    AboutLibrariesScreen(state = PluginHomeState(), dispatch = {})
                }
            }
        }
        try {
            var loaded = false
            repeat(60) {
                frame(scene)
                if (allNodes(scene).any { it.config.getOrNull(SemanticsProperties.StateDescription) == "License text collapsed" }) {
                    loaded = true
                    return@repeat
                }
                runBlocking { delay(20) }
            }
            assertTrue(loaded, "AboutLibrariesScreen should load library rows with collapsed state.")
            val collapsed = allNodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.StateDescription) == "License text collapsed"
            }
            assertEquals(Role.Button, collapsed.config.getOrNull(SemanticsProperties.Role))
            assertEquals("Show license text", collapsed.config.getOrNull(SemanticsActions.OnClick)?.label)
            tap(scene, collapsed.boundsInRoot.center)
            repeat(40) { frame(scene) }
            val expanded = allNodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.StateDescription) == "License text expanded"
            }
            assertEquals(Role.Button, expanded.config.getOrNull(SemanticsProperties.Role))
            assertEquals("Hide license text", expanded.config.getOrNull(SemanticsActions.OnClick)?.label)
            capture(scene, "about-libraries-expanded-360")
            tap(scene, expanded.boundsInRoot.center)
            repeat(40) { frame(scene) }
            assertTrue(allNodes(scene).any { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.StateDescription) == "License text collapsed"
            }, "Collapsing the license row should restore the collapsed state description.")
        } finally {
            scene.close()
        }
    }

    private fun TestScope.tap(scene: ImageComposeScene, point: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, point)
        advanceTimeBy(16)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, point)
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

    private fun allNodes(scene: ImageComposeScene): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            result += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return result
    }

    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        runCurrent()
        advanceTimeBy(16)
    }
}
