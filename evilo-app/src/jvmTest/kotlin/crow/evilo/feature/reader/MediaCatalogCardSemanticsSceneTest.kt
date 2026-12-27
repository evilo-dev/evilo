package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.unit.dp
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.LocalEviloPageActive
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
class MediaCatalogCardSemanticsSceneTest {
    @Test
    fun coverlessCatalogRowHasSingleButtonActivationWithoutNestedTextClick() = runTest {
        val item = MediaItem(
            MediaId("demo.plugin", MediaKind.MANGA, "work-1"),
            "Coverless Work",
            "https://example.invalid/work-1",
            authors = listOf("Hana Sato"),
        )
        val clicks = mutableListOf<String>()
        val scene = ImageComposeScene(360, 300, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloPageActive provides true) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(Modifier.padding(12.dp)) {
                            CoverlessMediaCatalogRow(
                                item = item,
                                onItem = { clicks += "item" },
                                onTitle = { clicks += "title" },
                                onAuthors = { clicks += "authors" },
                            )
                        }
                    }
                }
            }
        }
        try {
            settle(scene)
            val clickable = nodes(scene).filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
            assertEquals(1, clickable.size, "The card must expose one click target instead of nested text targets.")
            val card = clickable.single()
            assertEquals(Role.Button, card.config.getOrNull(SemanticsProperties.Role))
            assertEquals("Open work", card.config.getOrNull(SemanticsActions.OnClick)?.label)

            val title = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Coverless Work" } == true
            }
            assertTrue(title.config.getOrNull(SemanticsActions.OnClick) == null)
            tap(scene, title.boundsInRoot.center)
            settle(scene)
            assertEquals(listOf("item"), clicks)

            tap(scene, card.boundsInRoot.center)
            settle(scene)
            assertEquals(listOf("item", "item"), clicks)
        } finally {
            scene.close()
        }
    }

    @Test
    fun coverlessCatalogRowFollowsAuthorVisibilitySetting() = runTest {
        val item = MediaItem(
            MediaId("demo.plugin", MediaKind.MANGA, "work-2"),
            "Coverless Author Work",
            "https://example.invalid/work-2",
            authors = listOf("Hana Sato"),
        )
        var hideAuthors by mutableStateOf(false)
        val scene = ImageComposeScene(360, 300, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(12.dp)) {
                        CoverlessMediaCatalogRow(
                            item = item,
                            onItem = {},
                            onTitle = {},
                            onAuthors = {},
                            hideAuthors = hideAuthors,
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            assertTrue(hasText(scene, "Hana Sato"), "Below-cover layout should show the author pill.")
            capture(scene, "coverless-row-below-360")
            hideAuthors = true
            settle(scene)
            assertTrue(!hasText(scene, "Hana Sato"), "On-cover layout should hide the author pill.")
            capture(scene, "coverless-row-overlay-360")
            hideAuthors = false
            settle(scene)
            assertTrue(hasText(scene, "Hana Sato"), "Switching back should restore the author pill.")
        } finally {
            scene.close()
        }
    }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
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
        repeat(16) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }
}
