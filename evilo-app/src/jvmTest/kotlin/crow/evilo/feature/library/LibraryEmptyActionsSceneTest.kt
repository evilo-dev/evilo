package crow.evilo.feature.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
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
class LibraryEmptyActionsSceneTest {
    @Test
    fun favoritesEmptyCategoryShowAllAndFilterClearMeet48dp() = runTest {
        val store = MemoryMediaLibraryStore()
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "fav-empty"), "a".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Starlight Odyssey", listOf("Hana Sato"))
        store.setFavorite(work, true)
        store.createCategory("Empty")
        val scene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    MyLibraryScreen(
                        section = MyLibrarySection.FAVORITES,
                        kind = MediaKind.MANGA,
                        library = store,
                        onOpen = { _, _ -> },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        try {
            settle(scene)
            val emptyCategory = nodes(scene).single { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Empty" } == true
            }
            emptyCategory.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            val showAll = node(scene, "Show all")
            assertButtonBounds(showAll, "Show all")
            capture(scene, "library-favorites-empty-category-360")
            showAll.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertTrue(hasText(scene, "Starlight Odyssey"))

            val field = nodes(scene).first { it.config.getOrNull(SemanticsActions.SetText) != null }
            field.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString("zzz-missing"))
            settle(scene)
            val clear = node(scene, "Clear search and filters")
            assertButtonBounds(clear, "Clear search and filters")
            capture(scene, "library-favorites-filter-empty-360")
            clear.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertTrue(hasText(scene, "Starlight Odyssey"))
        } finally {
            scene.close()
        }
    }

    @Test
    fun updatesEmptyRefreshActionMeets48dpAndFiresOnce() = runTest {
        val store = MemoryMediaLibraryStore()
        var refreshes = 0
        val scene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    MyLibraryScreen(
                        section = MyLibrarySection.UPDATES,
                        kind = MediaKind.MANGA,
                        library = store,
                        onOpen = { _, _ -> },
                        onRefresh = { refreshes++ },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        try {
            settle(scene)
            val refresh = node(scene, "Check for updates")
            assertButtonBounds(refresh, "Check for updates")
            capture(scene, "library-updates-empty-refresh-360")
            refresh.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, refreshes)
        } finally {
            scene.close()
        }
    }

    private fun assertButtonBounds(node: SemanticsNode, label: String) {
        val bounds = node.boundsInRoot
        assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
        assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
    }

    private fun node(scene: ImageComposeScene, label: String): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean = nodes(scene).any { node ->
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
