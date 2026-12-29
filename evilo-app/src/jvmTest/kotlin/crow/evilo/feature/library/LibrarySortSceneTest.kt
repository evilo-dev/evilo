@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package crow.evilo.feature.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

class LibrarySortSceneTest {
    @Test
    fun rowOrderExcludesFullyClippedItemsButKeepsPartiallyVisibleOnes() = runTest {
        val scene = ImageComposeScene(100, 100, coroutineContext = backgroundScope.coroutineContext) {
            Box(Modifier.fillMaxSize().clipToBounds()) {
                for ((title, top) in listOf("Zeta 04" to 100, "Beta" to 90, "Alpha" to 10)) {
                    Box(Modifier.offset(y = top.dp).size(20.dp).semantics {
                        text = AnnotatedString(title)
                        onClick { true }
                    })
                }
            }
        }
        try {
            settle(scene)
            assertTrue(nodes(scene).any { "Zeta 04" in it.texts() && it.boundsInRoot.isEmpty })
            assertEquals(listOf("Alpha", "Beta"), visibleRows(scene).map { it.texts().single() })
        } finally {
            scene.close()
        }
    }

    @Test
    fun sortingFindsOlderWorksBeforePagingAndKeepsSearchCategoriesAndActions() = runTest {
        var time = 1000L
        val library = MemoryMediaLibraryStore(object : Clock { override fun now() = Instant.fromEpochMilliseconds(time) })
        val works = (0..59).map { i -> MediaLibraryWorkSnapshot(MediaLibraryWorkKey("source",
            MediaId("plugin", MediaKind.MANGA, "work-$i"), "a".repeat(64)),
            when (i) { 0 -> "Alpha"; 1 -> "Beta"; else -> "Zeta ${i.toString().padStart(2, '0')}" }) }
        for ((index, work) in works.withIndex()) {
            // Adjacent title matches belong to different days; grouping must not override title order.
            time = 1_000L + (index % 2) * 86_400_000L + index * 100
            library.setFavorite(work, true)
            library.writeReading(work, MediaLibraryPosition("chapter", updatedAtEpochMillis = time), time)
        }
        val category = library.createCategory("Archive")
        library.setFavoriteCategories(works[0].key, setOf(category.id))
        library.setFavoriteCategories(works[1].key, setOf(category.id))
        val before = library.exportLibraryData()
        for ((section, width, scale) in listOf(
            Triple(MyLibrarySection.HISTORY, 360, 1.6f),
            Triple(MyLibrarySection.FAVORITES, 360, 1.6f),
            Triple(MyLibrarySection.HISTORY, 820, 1f),
            Triple(MyLibrarySection.FAVORITES, 820, 1f),
        )) {
            val opened = mutableListOf<MediaLibraryWorkKey>()
            val description = if (section == MyLibrarySection.HISTORY) "Sort history" else "Sort favorites"
            val scene = ImageComposeScene(width, 1000, coroutineContext = backgroundScope.coroutineContext) {
                CompositionLocalProvider(LocalDensity provides Density(1f, scale), LocalEviloToastState provides EviloToastState()) {
                    EviloTheme(darkTheme = section == MyLibrarySection.HISTORY) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            MyLibraryScreen(section, MediaKind.MANGA, library, { work, _ -> opened += work.key })
                        }
                    }
                }
            }
            try {
                settle(scene)
                assertFalse(nodes(scene).any { "Alpha" in it.texts() }, "The default recent prefix must not include the oldest work.")
                assertTrue(nodes(scene).any { it.texts() == listOf("30+") }, "The initial window has more rows.")
                capture(scene, "library-sort-initial-$section-$width-$scale")
                choose(scene, width, description,"Title")
                assertEquals("Alpha", firstTitle(scene))
                assertTrue("Beta" in visibleRows(scene)[1].texts(), "A date header must not reorder the second title.")
                assertTrue(nodes(scene).any { it.texts() == listOf("30+") }, "Reordering must not change the badge.")
                capture(scene, "library-sort-title-$section-$width-$scale")
                assertTrue(visibleRows(scene).first { "Alpha" in it.texts() }.config[SemanticsActions.OnClick].action!!.invoke())
                settle(scene)
                assertEquals(listOf(works[0].key), opened)
                choose(scene, width, description,"Oldest first")
                assertEquals("Alpha", firstTitle(scene))
                if (section == MyLibrarySection.FAVORITES) {
                    val chip = nodes(scene).first { it.config.getOrNull(SemanticsActions.OnClick) != null && "Archive" in it.texts() }
                    assertTrue(chip.config[SemanticsActions.OnClick].action!!.invoke())
                    settle(scene)
                    assertEquals("Oldest first", sort(scene, description).config[SemanticsProperties.StateDescription])
                }
                val field = nodes(scene).single { it.config.getOrNull(SemanticsActions.SetText) != null }
                assertTrue(!field.boundsInRoot.overlaps(sort(scene, description).boundsInRoot))
                assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("Beta")))
                settle(scene)
                assertEquals("Beta", firstTitle(scene))
                assertEquals("Oldest first", sort(scene, description).config[SemanticsProperties.StateDescription])
                choose(scene, width, description,"Title")
                assertEquals("Beta", nodes(scene).single { it.config.getOrNull(SemanticsActions.SetText) != null }.config[SemanticsProperties.EditableText].text)
                assertEquals("Beta", firstTitle(scene))
                capture(scene, "library-sort-filter-$section-$width-$scale")
                assertEquals(before, library.exportLibraryData(), "Ordering and filtering must not mutate library data.")
            } finally { scene.close() }
        }
    }

    private fun TestScope.choose(scene: ImageComposeScene, width: Int, description: String, option: String) {
        val button = sort(scene, description)
        val bounds = button.boundsInRoot
        val initialLabel = button.config[SemanticsProperties.StateDescription]
        assertTrue(bounds.height >= 47.5f && bounds.left >= 0f && bounds.right <= width + .5f)
        assertTrue(button.config[SemanticsActions.OnClick].action!!.invoke())
        settle(scene)
        val choices = nodes(scene).filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton &&
            it.texts().singleOrNull() in setOf("Newest first", "Oldest first", "Title") }
        assertEquals(3, choices.size)
        val selected = choices.single { it.config[SemanticsProperties.Selected] }
        assertEquals(listOf(initialLabel), selected.texts())
        val choice = choices.single { it.texts() == listOf(option) }
        assertTrue(choice.boundsInRoot.height >= 47.5f)
        assertTrue(choice.config[SemanticsActions.OnClick].action!!.invoke())
        settle(scene)
        val updated = sort(scene, description)
        assertEquals(option, updated.config[SemanticsProperties.StateDescription])
        assertEquals(bounds.width, updated.boundsInRoot.width)
    }
    private fun sort(scene: ImageComposeScene, description: String) = nodes(scene).singleOrNull { it.config.getOrNull(SemanticsActions.OnClick) != null &&
        it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true }
        ?: error("Missing $description: ${nodes(scene).filter { it.config.getOrNull(SemanticsActions.OnClick) != null }.map { it.texts() to it.config.getOrNull(SemanticsProperties.ContentDescription) }}")
    private fun visibleRows(scene: ImageComposeScene) = nodes(scene).filter { node ->
        // Fully clipped rows can remain in the semantics tree with a top coordinate of zero.
        node.config.getOrNull(SemanticsActions.OnClick) != null && !node.boundsInRoot.isEmpty &&
            node.texts().any { it == "Alpha" || it == "Beta" || it.startsWith("Zeta ") }
    }.sortedBy { it.boundsInRoot.top }

    private fun firstTitle(scene: ImageComposeScene) = visibleRows(scene).first().texts().first { it == "Alpha" || it == "Beta" || it.startsWith("Zeta ") }
    private fun SemanticsNode.texts() = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> = buildList {
        fun visit(n: SemanticsNode) { add(n); n.children.forEach(::visit) }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }
    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(40) { runCurrent(); scene.render(testScheduler.currentTime * 1_000_000L).close(); advanceTimeBy(24) }
        runCurrent()
    }
    private fun TestScope.capture(scene: ImageComposeScene, name: String) {
        val dir = System.getenv("EVILO_SCENE_SCREENSHOTS")?.let(::File) ?: return
        dir.mkdirs()
        scene.render(testScheduler.currentTime * 1_000_000L).use { image -> image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(dir, "$name.png").writeBytes(data.bytes) } }
    }
}
