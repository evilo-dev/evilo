package crow.evilo.feature.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import crow.evilo.feature.browse.homeNavigation
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.storage.MemoryMediaLibraryStore
import crow.evilo.ui.EviloTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class FavoritesTabsSceneTest {
    @Test
    fun favoritesTabsUseSharedSelectorAndSwitchSavedLists() = runTest {
        for ((width, dark) in listOf(320 to false, 360 to false, 640 to true)) {
            val fixture = Fixture(this, width, dark)
            try {
                fixture.populate()
                settle(fixture.scene)
                val tabs = fixture.tabs()
                assertEquals(setOf("Reading shelf", "Chapters"), tabs.map { fixture.label(it) }.toSet())
                assertTrue(tabs.minOf { it.boundsInRoot.top } >= 11.5f,
                    "Favorites tabs need breathing room below the app bar: ${tabs.map { it.boundsInRoot }}")
                assertTabsLayout(fixture, width, tabs)
                assertTrue(fixture.tab("Reading shelf").config.getOrNull(SemanticsProperties.Selected) == true)
                assertTrue(fixture.tab("Chapters").config.getOrNull(SemanticsProperties.Selected) != true)
                assertTrue(fixture.hasText("Starlight Odyssey"))
                assertFalse(fixture.hasText("Prologue"))
                capture(fixture.scene, "favorites-tabs-$width-$dark")

                tap(fixture.scene, fixture.tab("Chapters"))
                settle(fixture.scene)
                assertTrue(fixture.tab("Chapters").config.getOrNull(SemanticsProperties.Selected) == true)
                assertTrue(fixture.tab("Reading shelf").config.getOrNull(SemanticsProperties.Selected) != true)
                assertTrue(fixture.hasText("Prologue"))
                capture(fixture.scene, "favorites-tabs-chapters-$width-$dark")

                tap(fixture.scene, fixture.tab("Reading shelf"))
                settle(fixture.scene)
                assertTrue(fixture.tab("Reading shelf").config.getOrNull(SemanticsProperties.Selected) == true)
                assertFalse(fixture.hasText("Prologue"))
            } finally { fixture.close() }
        }
    }

    @Test
    fun activeCategoryHasAVisibleFillDistinctFromTheManagementAction() = runTest {
        for (dark in listOf(false, true)) {
            val fixture = Fixture(this, 360, dark)
            try {
                fixture.populate(); settle(fixture.scene)
                val all = fixture.action("All").boundsInRoot
                val manage = fixture.action("Categories").boundsInRoot
                if (dark) capture(fixture.scene, "favorites-contrast-360")
                fixture.scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
                    val pixels = image.toComposeImageBitmap().toPixelMap()
                    val active = pixels[all.left.toInt() + 6, all.center.y.toInt()]
                    val idle = pixels[manage.left.toInt() + 6, manage.center.y.toInt()]
                    assertTrue(crow.evilo.ui.themeContrast(active, idle) >= 3.0,
                        "All needs stronger contrast than category management: $active / $idle, dark=$dark")
                }
            } finally { fixture.close() }
        }
    }

    @Test
    fun videoFavoritesCategoryFilterClearsStandaloneTopEdge() = runTest {
        val fixture = Fixture(this, 360, dark = false, kind = MediaKind.ANIME)
        try {
            fixture.populate()
            settle(fixture.scene)
            assertTrue(fixture.tabs().isEmpty(), "Video favorites have no saved-list tabs.")
            val allChip = fixture.action("All")
            assertTrue(allChip.boundsInRoot.top >= 11.5f,
                "Standalone favorites category filter needs top breathing room: ${allChip.boundsInRoot}")
            assertTrue(fixture.hasText("Starlight Odyssey"))
            capture(fixture.scene, "favorites-video-category-spacing-360")
        } finally { fixture.close() }
    }

    @Test
    fun largeTextTabsStackWithoutClippingAndDisabledTabsIgnoreInput() = runTest {
        val large = Fixture(this, 320, dark = false, fontScale = 2f)
        try {
            large.populate()
            settle(large.scene)
            val tabs = large.tabs()
            assertEquals(2, tabs.size)
            val rows = tabs.map { it.boundsInRoot }.sortedBy { it.top }
            assertTrue(rows[1].top >= rows[0].bottom - 1f,
                "Large labels must stack as full-width rows instead of squeezing segments.")
            assertTabsLayout(large, 320, tabs)
            capture(large.scene, "favorites-tabs-320-2x")
        } finally { large.close() }

        val disabled = Fixture(this, 360, dark = false, enabled = false)
        try {
            disabled.populate()
            settle(disabled.scene)
            assertTrue(disabled.tabs().all { it.config.getOrNull(SemanticsProperties.Disabled) != null })
            tap(disabled.scene, disabled.tab("Chapters"))
            settle(disabled.scene)
            assertTrue(disabled.tab("Reading shelf").config.getOrNull(SemanticsProperties.Selected) == true)
            assertFalse(disabled.hasText("Prologue"))
            capture(disabled.scene, "favorites-tabs-disabled")
        } finally { disabled.close() }
    }

    private class Fixture(
        scope: TestScope,
        width: Int,
        dark: Boolean,
        fontScale: Float = 1f,
        enabled: Boolean = true,
        private val kind: MediaKind = MediaKind.MANGA,
    ) {
        val store = MemoryMediaLibraryStore()
        private val pub = "a".repeat(64)
        private val workKey = MediaLibraryWorkKey("src", MediaId("demo", kind, "w1"), pub)
        private val work = MediaLibraryWorkSnapshot(workKey, "Starlight Odyssey", listOf("Hana Sato"))
        val scene = ImageComposeScene(width, 800, coroutineContext = scope.backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                EviloTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        MyLibraryScreen(
                            section = MyLibrarySection.FAVORITES,
                            kind = kind,
                            library = store,
                            onOpen = { _, _ -> },
                            enabled = enabled,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }

        suspend fun populate() {
            store.setFavorite(work, true)
            if (kind.homeNavigation.chapterBookmarks) {
                store.setBookmark(work, MediaLibraryChapter("ch-1", "Prologue"), true)
            }
        }

        fun nodes(): List<SemanticsNode> = buildList {
            fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
            scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
        }

        fun tabs(): List<SemanticsNode> = nodes()
            .filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }
            .sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))

        fun action(label: String): SemanticsNode = nodes().first { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }

        fun tab(label: String): SemanticsNode = tabs().first { label(it) == label }

        fun label(node: SemanticsNode): String = node.config.getOrNull(SemanticsProperties.Text)
            ?.joinToString("") { it.text }.orEmpty()

        fun hasText(text: String): Boolean = nodes().any { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
        }

        fun textLayouts(): List<TextLayoutResult> {
            val layouts = mutableListOf<TextLayoutResult>()
            nodes().forEach { node ->
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            }
            return layouts
        }

        suspend fun close() {
            scene.close()
        }
    }

    private fun assertTabsLayout(fixture: Fixture, width: Int, tabs: List<SemanticsNode>) {
        assertTrue(tabs.all { it.boundsInRoot.height >= 47f })
        assertTrue(tabs.all { it.boundsInRoot.left >= 0f && it.boundsInRoot.right <= width + 1f })
        val rects = tabs.map { it.rect() }
        assertTrue(rects[0].right <= rects[1].left + 1f || rects[0].bottom <= rects[1].top + 1f,
            "Saved list tabs must not overlap: $rects")
        val layouts = fixture.textLayouts().filter { it.layoutInput.text.text in setOf("Reading shelf", "Chapters") }
        assertEquals(2, layouts.size)
        assertTrue(layouts.none { layout ->
            layout.multiParagraph.didExceedMaxLines || layout.isLineEllipsized(0) ||
                (0 until layout.lineCount).any { line ->
                    layout.getLineLeft(line) < -1f || layout.getLineRight(line) > layout.size.width + 1f
                }
        }, "Saved list tab labels must stay fully readable.")
    }

    private fun SemanticsNode.rect() = Rect(boundsInRoot.left, boundsInRoot.top, boundsInRoot.right, boundsInRoot.bottom)

    private fun TestScope.tap(scene: ImageComposeScene, node: SemanticsNode) {
        assertTrue(node.boundsInRoot.height > 0f)
        scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center)
        advanceTimeBy(20)
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center)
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
            image.encodeToData(EncodedImageFormat.PNG)?.use { data -> File(directory, "$name.png").writeBytes(data.bytes) }
        }
    }
}
