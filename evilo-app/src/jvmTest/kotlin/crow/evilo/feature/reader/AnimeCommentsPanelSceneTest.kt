package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import crow.evilo.ui.EviloTheme
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class AnimeCommentsPanelSceneTest {
    @Test
    fun longAuthorKeepsDateInsideRowAtLargeFont() = runTest {
        val longAuthor = "A remarkably long commenter display name that should truncate"
        val scene = ImageComposeScene(360, 320, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        AnimeCommentsPanel(
                            comments = listOf(
                                AnimeCommentItem(
                                    author = longAuthor,
                                    content = "A comment body that stays readable.",
                                    date = "2026-12-25 12:00",
                                ),
                            ),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            capture(scene, "anime-comments-long-author-360")
            val author = textNode(scene, longAuthor)
            val date = textNode(scene, "2026-12-25 12:00")
            assertTrue(author.boundsInRoot.left >= 0f && author.boundsInRoot.right <= 360f)
            assertTrue(date.boundsInRoot.left >= 0f && date.boundsInRoot.right <= 360f)
            assertTrue(author.boundsInRoot.right <= date.boundsInRoot.left + 0.5f,
                "Author must not overlap date: ${author.boundsInRoot} / ${date.boundsInRoot}")
            assertTrue(author.boundsInRoot.width > 0f && date.boundsInRoot.width > 0f)
        } finally {
            scene.close()
        }
    }

    @Test
    fun blankAuthorUsesLocalizedFallback() = runTest {
        for ((locale, expected) in listOf(
            Locale.US to "Anonymous",
            Locale.SIMPLIFIED_CHINESE to "匿名用户",
        )) {
            val previous = Locale.getDefault()
            Locale.setDefault(locale)
            val scene = ImageComposeScene(360, 240, coroutineContext = backgroundScope.coroutineContext) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        AnimeCommentsPanel(
                            comments = listOf(AnimeCommentItem("", "Nice art", "")),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            try {
                settle(scene)
                val fallback = textNode(scene, expected)
                assertTrue(fallback.boundsInRoot.width > 0f, "Missing author should show $expected")
                if (locale != Locale.US) {
                    assertTrue(nodes(scene).none { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Anonymous" } == true
                    }, "Localized fallback must not stay English")
                }
            } finally {
                scene.close()
                Locale.setDefault(previous)
            }
        }
    }

    private fun textNode(scene: ImageComposeScene, text: String): SemanticsNode = nodes(scene).first { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(16) {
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
