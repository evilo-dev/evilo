package crow.evilo.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import crow.evilo.font.FontSettingsIntent
import crow.evilo.font.FontSettingsState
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
class FontActionButtonsSceneTest {
    @Test
    fun downloadCancelAndApplyButtonsMeet48dpAndDispatchOnce() = runTest {
        val intents = mutableListOf<FontSettingsIntent>()
        val state = FontSettingsState(initialized = true)
        val scene = ImageComposeScene(360, 300, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FontActionButton(FontRowAction.DOWNLOAD, state, "test-font") { intents += it }
                        FontActionButton(FontRowAction.CANCEL, state, "test-font") { intents += it }
                        FontActionButton(FontRowAction.APPLY, state, "test-font") { intents += it }
                    }
                }
            }
        }
        try {
            settle(scene)
            val download = action(scene, "Download")
            val cancel = action(scene, "Cancel")
            val apply = action(scene, "Apply")
            listOf("Download" to download, "Cancel" to cancel, "Apply" to apply).forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
            }
            val actions = listOf(download, cancel, apply)
            for (i in actions.indices) for (j in i + 1 until actions.size) {
                val a = actions[i].boundsInRoot
                val b = actions[j].boundsInRoot
                assertTrue(
                    a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                        a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                    "Font actions must not overlap: $a / $b",
                )
            }
            capture(scene, "font-action-buttons-360")
            download.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            cancel.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            apply.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(
                listOf<FontSettingsIntent>(
                    FontSettingsIntent.Download("test-font"),
                    FontSettingsIntent.CancelDownload("test-font"),
                    FontSettingsIntent.Apply("test-font"),
                ),
                intents,
                "Each font action must dispatch once.",
            )
        } finally {
            scene.close()
        }
    }

    private fun action(scene: ImageComposeScene, label: String): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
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

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(10) {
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
