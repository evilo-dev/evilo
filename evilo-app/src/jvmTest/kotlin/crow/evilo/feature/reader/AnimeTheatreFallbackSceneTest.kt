package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
class AnimeTheatreFallbackSceneTest {
    @Test
    fun retryOpenExternalAndCopyUrlMeet48dpWithoutOverlapAndActOnce() = runTest {
        var retries = 0
        var opens = 0
        var copies = 0
        val scene = ImageComposeScene(360, 480, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = Color.Black) {
                    AnimeTheatreFallback(
                        episodeTitle = "Episode fallback",
                        streamTitle = "Main stream",
                        message = "Playback could not start in the theatre player.",
                        onOpenExternal = { opens++ },
                        onCopyUrl = { copies++ },
                        onRetry = { retries++ },
                    )
                }
            }
        }
        try {
            settle(scene)
            val retry = textAction(scene, "Retry")
            val openExternal = textAction(scene, "Open in external player")
            val copyUrl = textAction(scene, "Copy stream URL")
            listOf(
                "Retry" to retry,
                "Open in external player" to openExternal,
                "Copy stream URL" to copyUrl,
            ).forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
            }
            val actions = listOf(retry, openExternal, copyUrl)
            for (i in actions.indices) for (j in i + 1 until actions.size) {
                val a = actions[i].boundsInRoot
                val b = actions[j].boundsInRoot
                assertTrue(
                    a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                        a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
                    "Fallback actions must not overlap: $a / $b",
                )
            }
            capture(scene, "anime-theatre-fallback-360")
            retry.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            openExternal.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            copyUrl.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, retries, "Retry must fire once.")
            assertEquals(1, opens, "Open external must fire once.")
            assertEquals(1, copies, "Copy stream URL must fire once.")
        } finally {
            scene.close()
        }
    }

    private fun textAction(scene: ImageComposeScene, label: String): SemanticsNode = nodes(scene).single { node ->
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
        repeat(12) {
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
