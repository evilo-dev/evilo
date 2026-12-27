package crow.evilo.feature.library

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class LibraryFilterSceneTest {
    @Test
    fun matchesLibraryFilterMatchesTitleAndAuthorsCaseInsensitively() {
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "w1"), "a".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Starlight Odyssey", listOf("Hana Sato", "Kenji Mori"))
        assertTrue(matchesLibraryFilter(work, ""))
        assertTrue(matchesLibraryFilter(work, "   "))
        assertTrue(matchesLibraryFilter(work, "starlight"))
        assertTrue(matchesLibraryFilter(work, "  ODYSSEY "))
        assertTrue(matchesLibraryFilter(work, "sato"))
        assertTrue(matchesLibraryFilter(work, "KENJI"))
        assertFalse(matchesLibraryFilter(work, "unmatched"))
    }

    @Test
    fun matchesBookmarkFilterMatchesTitleAuthorsAndChapter() {
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "w1"), "a".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Starlight Odyssey", listOf("Hana Sato"))
        val bookmark = MediaLibraryBookmark(work, MediaLibraryChapter("ch-042", "Eclipse Finale"), addedAtEpochMillis = 1000L)
        assertTrue(matchesBookmarkFilter(bookmark, ""))
        assertTrue(matchesBookmarkFilter(bookmark, "starlight"))
        assertTrue(matchesBookmarkFilter(bookmark, "sato"))
        assertTrue(matchesBookmarkFilter(bookmark, "eclipse"))
        assertTrue(matchesBookmarkFilter(bookmark, "ch-042"))
        assertFalse(matchesBookmarkFilter(bookmark, "prologue"))
    }

    @Test
    fun matchesUpdateFilterMatchesTitleAuthorsAndChapter() {
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "w1"), "a".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Starlight Odyssey", listOf("Hana Sato"))
        val update = MediaLibraryUpdate(work, MediaLibraryChapter("ep-99", "Final Horizon"), discoveredAtEpochMillis = 2000L)
        assertTrue(matchesUpdateFilter(update, ""))
        assertTrue(matchesUpdateFilter(update, "starlight"))
        assertTrue(matchesUpdateFilter(update, "hana"))
        assertTrue(matchesUpdateFilter(update, "horizon"))
        assertTrue(matchesUpdateFilter(update, "ep-99"))
        assertFalse(matchesUpdateFilter(update, "unmatched"))
    }

    @Test
    fun bookmarksTabRendersFilterFieldWhenPopulated() = runTest {
        val emptyStore = MemoryMediaLibraryStore()
        val populatedStore = MemoryMediaLibraryStore()
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "w1"), "a".repeat(64))
        val work = MediaLibraryWorkSnapshot(key, "Starlight Odyssey", listOf("Hana Sato"))
        populatedStore.setBookmark(work, MediaLibraryChapter("ch-1", "Prologue"), true)

        val emptyScene = ImageComposeScene(480, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                MyChapterBookmarks(MediaKind.MANGA, emptyStore, onOpen = { _, _ -> }, enabled = true, modifier = androidx.compose.ui.Modifier)
            }
        }
        val populatedScene = ImageComposeScene(480, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                MyChapterBookmarks(MediaKind.MANGA, populatedStore, onOpen = { _, _ -> }, enabled = true, modifier = androidx.compose.ui.Modifier)
            }
        }
        try {
            val emptySig = renderSignature(emptyScene)
            val populatedSig = renderSignature(populatedScene)
            assertNotEquals(emptySig, populatedSig)
        } finally {
            emptyScene.close()
            populatedScene.close()
        }
    }

    @Test
    fun favoritesCategoryEmptyStateDiffersFromPopulatedShelfAndRendersFilter() = runTest {
        val store = MemoryMediaLibraryStore()
        val key = MediaLibraryWorkKey("src", MediaId("demo", MediaKind.MANGA, "w1"), "a".repeat(64))
        store.setFavorite(MediaLibraryWorkSnapshot(key, "Starlight Odyssey", listOf("Hana Sato")), true)
        store.createCategory("Sci-Fi")

        val scene = ImageComposeScene(480, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                MyLibraryScreen(
                    section = MyLibrarySection.FAVORITES,
                    kind = MediaKind.MANGA,
                    library = store,
                    onOpen = { _, _ -> },
                )
            }
        }
        try {
            val allSignature = renderSignature(scene)
            assertTrue(allSignature != 0L)

            val chip = allNodes(scene).first { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Sci-Fi" } == true
            }
            val chipTap = chip.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, chipTap)
            renderSignature(scene)
            scene.sendPointerEvent(PointerEventType.Release, chipTap)
            val emptyCategorySignature = renderSignature(scene)
            assertNotEquals(allSignature, emptyCategorySignature, "Selecting an empty category should show its dedicated empty state.")
        } finally {
            scene.close()
        }
    }

    private fun allNodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.renderSignature(scene: ImageComposeScene): Long {
        repeat(8) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(32)
        }
        runCurrent()
        return scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
            val pixels = image.toComposeImageBitmap().toPixelMap()
            var hash = 1125899906842597L
            for (y in 0 until pixels.height step 16) {
                for (x in 0 until pixels.width step 16) {
                    val p = pixels[x, y]
                    hash = hash * 31L + (p.red * 255).toInt() + (p.green * 255).toInt() * 3 + (p.blue * 255).toInt() * 7
                }
            }
            hash
        }
    }
}
