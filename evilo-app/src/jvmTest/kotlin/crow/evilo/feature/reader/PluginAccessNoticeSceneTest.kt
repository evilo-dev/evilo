package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import crow.evilo.model.MediaKind
import crow.evilo.plugin.api.PluginAccessAction
import crow.evilo.plugin.api.PluginAccessActionKind
import crow.evilo.plugin.api.PluginAccessKind
import crow.evilo.plugin.api.PluginAccessRequirement
import crow.evilo.plugin.api.PluginAccessState
import crow.evilo.plugin.api.PluginAccessStatus
import crow.evilo.plugin.api.PluginConfiguration
import crow.evilo.plugin.api.PluginCredentialGrant
import crow.evilo.plugin.api.PluginInteractionEntry
import crow.evilo.plugin.api.PluginInteractionLocation
import crow.evilo.plugin.api.PluginLabel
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
class PluginAccessNoticeSceneTest {
    @Test
    fun accessActionButtonsMeet48dpWrapWithoutOverlapAndActOnce() = runTest {
        var interactions = 0
        var legacyClicks = 0
        val configuration = PluginConfiguration(
            entries = listOf(
                PluginInteractionEntry("authorize", PluginLabel("Open authorization page"), setOf(PluginInteractionLocation.ACCESS)),
            ),
            access = listOf(
                PluginAccessRequirement("account", PluginLabel("Account"), PluginAccessKind.TOKEN,
                    interactionEntryId = "authorize", actionId = "legacy-token"),
            ),
            actions = listOf(
                PluginAccessAction("legacy-token", PluginLabel("Legacy sign in"), "account",
                    PluginAccessActionKind.SESSION_TOKEN,
                    grants = listOf(PluginCredentialGrant("https://api.example.invalid", pathPrefix = "/api/"))),
            ),
        )
        val state = MediaBrowserState(
            kind = MediaKind.MANGA,
            access = listOf(PluginAccessState("account", PluginAccessStatus.MISSING, actionId = "legacy-token")),
        )
        val scene = ImageComposeScene(360, 360, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize().padding(16.dp)) {
                        PluginAccessNotice(
                            state = state,
                            configuration = configuration,
                            onAccess = { legacyClicks++ },
                            onInteraction = { _, _ -> interactions++ },
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val actionNodes = allNodes(scene).filter { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any {
                        it.text == "Open authorization page" || it.text == "Legacy sign in"
                    } == true
            }
            assertEquals(2, actionNodes.size, "Both declared access actions must be visible.")
            actionNodes.forEach { node ->
                val bounds = node.boundsInRoot
                val label = node.config.getOrNull(SemanticsProperties.Text)?.first()?.text
                assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
                assertTrue(bounds.top >= -0.5f && bounds.bottom <= 360.5f, "$label clipped: $bounds")
            }
            for (i in actionNodes.indices) for (j in i + 1 until actionNodes.size) {
                val a = actionNodes[i].boundsInRoot
                val b = actionNodes[j].boundsInRoot
                val disjoint = a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                    a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f
                assertTrue(disjoint, "Access action targets must not overlap: $a vs $b")
            }
            capture(scene, "plugin-access-actions-360")
            actionNodes.forEach { it.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() }
            settle(scene)
            assertEquals(1, interactions, "Interaction must fire once.")
            assertEquals(1, legacyClicks, "Legacy access must fire once.")
        } finally {
            scene.close()
        }
    }

    private fun allNodes(scene: ImageComposeScene): List<SemanticsNode> {
        val nodes = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            nodes += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return nodes
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(10) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(32)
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
