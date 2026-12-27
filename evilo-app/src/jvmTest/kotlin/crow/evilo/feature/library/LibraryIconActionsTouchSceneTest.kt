package crow.evilo.feature.library

import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class LibraryIconActionsTouchSceneTest {
    @Test
    fun categoryManagementIconButtonsMeet48dpAndAct() = runTest {
        val store = MemoryMediaLibraryStore()
        store.createCategory("Sci-Fi")
        store.createCategory("Fantasy")
        val longCategory = "Science Fiction and Fantasy Collection for Long Name Testing"
        store.createCategory(longCategory)
        val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CategoryManagementDialog(library = store, onDismiss = {})
            }
        }
        try {
            settle(scene)
            val field = nodes(scene).first { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertEquals(true, field.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString("Mystery")))
            settle(scene)
            val add = control(scene, "New category")
            val clear = control(scene, "Clear search")
            assertTouchTarget(add, "New category")
            assertTouchTarget(clear, "Clear search")
            val deletes = controls(scene, "Delete category").sortedBy { it.boundsInRoot.top }
            assertEquals(3, deletes.size)
            deletes.forEach { assertTouchTarget(it, "Delete category") }
            assertCategoryLabelReadable(scene, "Fantasy", ellipsized = false)
            assertCategoryLabelReadable(scene, longCategory, ellipsized = true)
            capture(scene, "library-category-manage-360")

            tap(scene, clear.boundsInRoot.center)
            settle(scene)
            assertTrue(nodes(scene).none { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Clear search" } == true
            }, "Clear search should disappear after clearing the category name.")
            val fieldAgain = nodes(scene).first { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertEquals(true, fieldAgain.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString("Mystery")))
            settle(scene)
            tap(scene, control(scene, "New category").boundsInRoot.center)
            settle(scene)
            val created = store.categories().first()
            assertTrue(created.any { it.name == "Mystery" }, "New category must be created once.")

            val firstDelete = controls(scene, "Delete category")
                .filter { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
                .minBy { it.boundsInRoot.top }
            val target = created.minBy { it.id }
            tap(scene, firstDelete.boundsInRoot.center)
            settle(scene)
            assertTrue(scene.hasText("Delete \"Sci-Fi\"? Works in this category will remain in Favorites."),
                "Delete category must open its confirmation dialog.")
            val confirm = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Delete category" } == true
            }
            tap(scene, confirm.boundsInRoot.center)
            settle(scene)
            assertEquals(3, store.categories().first().size)
            assertTrue(store.categories().first().none { it.id == target.id }, "Confirmed delete must remove that category once.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun favoriteCardCategoryAndRemoveButtonsMeet48dpAndOpenDialogs() = runTest {
        val store = MemoryMediaLibraryStore()
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "fav-1"), "e".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Starlight Odyssey", listOf("Hana Sato"))
        store.setFavorite(work, true)
        store.createCategory("Shelf")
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
            val categories = control(scene, "Categories")
            val remove = control(scene, "Remove Starlight Odyssey from Favorites")
            assertTouchTarget(categories, "Categories")
            assertTouchTarget(remove, "Remove Starlight Odyssey from Favorites")
            assertDisjoint(categories, remove, "Categories / Remove")
            capture(scene, "library-favorite-actions-360")

            tap(scene, categories.boundsInRoot.center)
            settle(scene)
            assertTrue(scene.hasText("Assign categories"), "Categories action must open the category dialog.")
            val cancelAssign = dialogButton(scene, "Cancel")
            tap(scene, cancelAssign.boundsInRoot.center)
            settle(scene)

            tap(scene, control(scene, "Remove Starlight Odyssey from Favorites").boundsInRoot.center)
            settle(scene)
            assertTrue(scene.hasText("Remove from Favorites?"), "Remove action must open its confirmation dialog.")
            assertNotNull(store.favorite(key).first(), "Opening the dialog must not remove the favorite yet.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun categoryFilterChipEllipsizesLongNameAndRemainsSelectable() = runTest {
        val store = MemoryMediaLibraryStore()
        val longName = "Science Fiction and Fantasy Collection for Long Name Testing"
        val longCategory = store.createCategory(longName)
        store.createCategory("Shelf")
        val scene = ImageComposeScene(360, 700, coroutineContext = backgroundScope.coroutineContext) {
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
            val chip = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == longName } == true
            }
            assertTrue(chip.boundsInRoot.width <= 280.5f,
                "Long category filter chip must be width-capped: ${chip.boundsInRoot}")
            assertTrue(chip.boundsInRoot.left >= -0.5f && chip.boundsInRoot.right <= 360.5f)
            val layouts = mutableListOf<TextLayoutResult>()
            nodes(scene).forEach { node ->
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            }
            val layout = layouts.first { it.layoutInput.text.text == longName }
            assertEquals(1, layout.lineCount)
            assertTrue(layout.isLineEllipsized(0) || layout.multiParagraph.didExceedMaxLines,
                "Long category filter label must ellipsize on one line.")
            capture(scene, "library-category-filter-chip-360")

            tap(scene, chip.boundsInRoot.center)
            settle(scene)
            val selected = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == longName } == true
            }
            assertEquals(true, selected.config.getOrNull(SemanticsProperties.Selected))
            assertTrue(selected.boundsInRoot.width <= 280.5f)
            assertNotNull(longCategory.id)
        } finally {
            scene.close()
        }
    }

    private fun assertCategoryLabelReadable(scene: ImageComposeScene, label: String, ellipsized: Boolean) {
        val layouts = mutableListOf<TextLayoutResult>()
        nodes(scene).forEach { node ->
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        }
        val layout = layouts.firstOrNull { it.layoutInput.text.text == label }
        assertNotNull(layout, "Category label $label must be present.")
        assertTrue(layout.layoutInput.maxLines == 2)
        assertTrue(layout.lineCount <= 2)
        if (ellipsized) {
            assertTrue(layout.isLineEllipsized(layout.lineCount - 1) || layout.multiParagraph.didExceedMaxLines,
                "Long category name should ellipsize within two lines.")
        } else {
            assertTrue(!layout.isLineEllipsized(0) && !layout.multiParagraph.didExceedMaxLines,
                "Common category name $label should stay fully readable.")
        }
    }

    private fun assertTouchTarget(node: SemanticsNode, label: String) {
        val bounds = node.boundsInRoot
        assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
            "$label needs a 48dp touch target: $bounds")
        assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
            "$label must stay inside 360dp: $bounds")
    }

    private fun assertDisjoint(first: SemanticsNode, second: SemanticsNode, labels: String) {
        val a = first.boundsInRoot
        val b = second.boundsInRoot
        assertTrue(
            a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
            "$labels must not overlap: $a / $b",
        )
    }

    private fun dialogButton(scene: ImageComposeScene, text: String): SemanticsNode =
        nodes(scene).first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
        }

    private fun control(scene: ImageComposeScene, description: String): SemanticsNode =
        controls(scene, description).single()

    private fun controls(scene: ImageComposeScene, description: String): List<SemanticsNode> =
        nodes(scene).filter { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
        }

    private fun ImageComposeScene.hasText(text: String): Boolean = nodes(this).any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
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
        repeat(30) {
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
