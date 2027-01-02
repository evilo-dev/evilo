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

    @Suppress("DEPRECATION")
    @Test
    fun longPressShowsTheFullTitleButOnlyCopyWritesIt() = runTest {
        val original = MediaItem(MediaId("demo.plugin", MediaKind.MANGA, "text"), "A title ".repeat(20) + "beyond the ellipsis",
            "https://example.invalid/work")
        var item by mutableStateOf(original)
        var active by mutableStateOf(true)
        val writes = mutableListOf<String>()
        val clipboard = object : androidx.compose.ui.platform.ClipboardManager {
            override fun setText(annotatedString: androidx.compose.ui.text.AnnotatedString) { writes += annotatedString.text }
            override fun getText(): androidx.compose.ui.text.AnnotatedString? = null
        }
        var opens = 0
        val scene = ImageComposeScene(320, 400, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloPageActive provides active, androidx.compose.ui.platform.LocalClipboardManager provides clipboard) {
                EviloTheme(darkTheme = false) { CoverlessMediaCatalogRow(item, { opens++ }, {}, {}) }
            }
        }
        fun press() {
            val title = nodes(scene).first { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == item.title } == true }
            scene.sendPointerEvent(PointerEventType.Press, title.boundsInRoot.center)
        }
        fun release() { scene.sendPointerEvent(PointerEventType.Release, Offset(160f, 36f)); settle(scene) }
        try {
            settle(scene)
            assertTrue(nodes(scene).none { it.config.getOrNull(SemanticsActions.OnLongClick) != null })
            press(); advanceTimeBy(700); settle(scene)
            assertTrue(hasText(scene, "Copy"))
            capture(scene, "catalog-title-hold-320")
            advanceTimeBy(4_000); settle(scene); release()
            assertTrue(hasText(scene, "Copy"), "Lifting the finger must leave the action available")
            assertEquals(emptyList(), writes)
            tap(scene, Offset(4f, 385f)); settle(scene)
            assertTrue(!hasText(scene, "Copy"), "An outside press dismisses the popup")
            press(); advanceTimeBy(700); settle(scene)
            scene.sendPointerEvent(PointerEventType.Move, Offset(18f, 120f))
            settle(scene); release()
            assertTrue(!hasText(scene, "Copy"))
            press(); advanceTimeBy(700); settle(scene); active = false; settle(scene)
            release(); active = true; settle(scene)
            assertTrue(!hasText(scene, "Copy"))
            press(); advanceTimeBy(700); settle(scene); item = item.copy(title = original.title + " updated"); settle(scene)
            release()
            assertTrue(!hasText(scene, "Copy"))
            assertEquals(emptyList(), writes)
            press(); advanceTimeBy(700); settle(scene); release()
            copyButton(scene).invoke()
            settle(scene)
            assertEquals(listOf(item.title), writes)
            assertTrue(!hasText(scene, "Copy"))
            assertEquals(0, opens, "Finishing or cancelling a long press must not open the work")
        } finally { scene.close() }
    }

    @Test
    fun authorCreditAndPopupApplyScriptOnceButCopyUsesTheOriginal() = runTest {
        val item = MediaItem(MediaId("demo.plugin", MediaKind.NOVEL, "credits"), "Test", "https://example.invalid/credits")
        val writes = mutableListOf<String>()
        val scene = ImageComposeScene(360, 420, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(crow.evilo.ui.LocalEviloClipboardWriter provides { writes += it }) {
                EviloTheme(appearance = crow.evilo.appearance.AppearanceSettings(chineseScript = ChineseScript.TRADITIONAL)) {
                    DetailAuthorSourceLabels(item, "于谦", "万里", "zh")
                }
            }
        }
        try {
            settle(scene)
            assertTrue(hasText(scene, "Source: 萬里"))
            val author = nodes(scene).first { it.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Author: 于謙" } == true }
            val point = author.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, point)
            advanceTimeBy(800); settle(scene)
            scene.sendPointerEvent(PointerEventType.Release, point); settle(scene)
            assertTrue(hasText(scene, "于謙"))
            copyButton(scene).invoke(); settle(scene)
            assertEquals(listOf("于谦"), writes)
        } finally { scene.close() }
    }

    @Test
    fun deniedClipboardShowsFailureAndAnInactiveOwnerCancelsPendingWrites() = runTest {
        val item = MediaItem(MediaId("demo.plugin", MediaKind.MANGA, "denied"), "Full title", "https://example.invalid/work")
        var writes = 0
        val appForeground = mutableStateOf(true)
        val platform = object : crow.evilo.ui.EviloPlatformBackDelegate {
            override val foreground: Boolean get() = appForeground.value
        }
        val scene = ImageComposeScene(320, 300, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(crow.evilo.ui.LocalEviloPlatformBackDelegate provides platform,
                crow.evilo.ui.LocalEviloClipboardWriter provides { writes++; error("Not allowed") }) {
                EviloTheme { CoverlessMediaCatalogRow(item, {}, {}, {}) }
            }
        }
        try {
            settle(scene)
            val point = nodes(scene).first { it.config.getOrNull(SemanticsProperties.Text)?.any { it.text == item.title } == true }.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, point)
            advanceTimeBy(800); settle(scene)
            appForeground.value = false
            settle(scene); advanceTimeBy(4_000); settle(scene)
            assertEquals(0, writes)
            scene.sendPointerEvent(PointerEventType.Release, point)
            appForeground.value = true
            settle(scene)
            scene.sendPointerEvent(PointerEventType.Press, point)
            advanceTimeBy(800); settle(scene)
            scene.sendPointerEvent(PointerEventType.Release, point); settle(scene)
            copyButton(scene).invoke(); settle(scene)
            assertEquals(1, writes); assertTrue(hasText(scene, "Copy failed")); assertTrue(!hasText(scene, "Copied"))
            assertTrue(hasText(scene, "Copy"), "A failed write can be retried")
        } finally { scene.close() }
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

    private fun copyButton(scene: ImageComposeScene) = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Copy" } == true &&
            node.config.getOrNull(SemanticsActions.OnClick) != null
    }.config[SemanticsActions.OnClick].action!!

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
