package crow.evilo.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import crow.evilo.appearance.PageTransitionStyle
import crow.evilo.model.MediaId
import crow.evilo.model.MediaItem
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloBackTransitionState
import crow.evilo.ui.EviloPageTransition
import crow.evilo.ui.LocalEviloPageTransitionStyle
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

/** Page-level regression for details returning to the originating catalog or search list. */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class MediaBrowserDetailsBackTransitionSceneTest {
    @Test
    fun detailsBackToListPinsOutgoingDetailsAboveDestinationAndExits() = runTest {
        for (origin in listOf(MediaBrowserPage.CATALOG, MediaBrowserPage.SEARCH)) {
            verifyDetailsBackToList(origin, PageTransitionStyle.SLIDE_FADE)
            verifyDetailsBackToList(origin, PageTransitionStyle.CLASSIC)
            verifyDetailsBackToList(origin, PageTransitionStyle.OFFSET)
        }
        verifyDetailsBackToList(MediaBrowserPage.CATALOG, PageTransitionStyle.SLIDE)
    }

    private suspend fun TestScope.verifyDetailsBackToList(origin: MediaBrowserPage, style: PageTransitionStyle) {
        val item = MediaItem(MediaId("demo", MediaKind.MANGA, "work"), "Work", "https://example.invalid/work")
        val query = if (origin == MediaBrowserPage.SEARCH) "query" else ""
        val list = MediaBrowserState(
            kind = MediaKind.MANGA,
            page = origin,
            query = query,
            items = listOf(item),
            catalogue = MediaListSnapshot(query = "", items = listOf(item)),
            searchResults = MediaListSnapshot(query = "query", items = listOf(item)),
        )
        val details = list.copy(
            page = MediaBrowserPage.DETAILS,
            selectedItem = item,
            listOrigin = origin,
            detailsLoaded = true,
        )
        val destination = details.backDestination() ?: error("Details must return to its list origin.")
        assertEquals(origin, destination.page)
        assertNull(destination.selectedItem)
        assertEquals(listOf(item), destination.items)
        assertEquals(query, destination.query)

        val current = mutableStateOf(details)
        val backState = EviloBackTransitionState(details, ::mediaPageKey)
        val present = mutableSetOf<String>()
        val overflow = style == PageTransitionStyle.SLIDE
        val scene = ImageComposeScene(360, 640, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalEviloPageTransitionStyle provides style) {
                EviloPageTransition(
                    targetState = current.value,
                    contentKey = ::mediaPageKey,
                    depth = { it.page.navigationDepth() },
                    label = "media-page",
                    backState = backState,
                ) { displayed ->
                    val label = if (displayed.page == MediaBrowserPage.DETAILS) "details-page"
                        else "list-page:${displayed.page}"
                    DisposableEffect(displayed) {
                        present += label
                        onDispose { present -= label }
                    }
                    val color = if (displayed.page == MediaBrowserPage.DETAILS) Color(0xFFFF0000)
                        else Color(0xFF00FF00)
                    Box(Modifier.fillMaxSize()) {
                        // SLIDE has no fade; a wider page keeps both opaque layers covering the
                        // center so one pixel proves their draw order without color mixing.
                        Box((if (overflow) Modifier.requiredWidth(720.dp).fillMaxHeight()
                            else Modifier.fillMaxSize()).background(color).semantics {
                            contentDescription = label
                        })
                    }
                }
            }
        }
        try {
            repeat(3) { frame(scene) }
            assertEquals(setOf("details-page"), present)
            assertEquals(listOf("details-page"), semanticsLabels(scene))
            current.value = destination
            framesUntil(scene, 20) { backState.ordinaryTransitionRunning && backState.transition.fraction > 0.05f }
            assertTrue(backState.ordinaryTransitionRunning,
                "Details back to $origin must run an ordinary page transition.")
            assertTrue(backState.transition.fraction > 0f && backState.transition.fraction < 1f)

            framesUntil(scene, 30) { backState.transition.fraction >= if (overflow) 0.28f else 0.18f }
            assertTrue("details-page" in present, "Outgoing details must remain drawn during Back.")
            assertTrue("list-page:$origin" in present,
                "Destination $origin list must be composed beneath the exiting details.")
            assertEquals(setOf("list-page:$origin"), semanticsLabels(scene).toSet(),
                "A retained details layer must not expose a second set of actions.")
            val pixels = pixels(scene)
            val shortSlide = style == PageTransitionStyle.CLASSIC || style == PageTransitionStyle.OFFSET
            if (shortSlide) {
                // The historic styles uncover only a narrow strip, not a whole screen.
                val edge = pixels[1, 320]
                val middle = pixels[180, 320]
                assertTrue(edge.green > edge.red, "$style must reveal $origin at the leading edge: $edge")
                assertTrue(middle.red > middle.green, "$style must retain the outgoing center: $middle")
            } else if (overflow) {
                val overlap = pixels[270, 320]
                assertTrue(overlap.red > overlap.green,
                    "Outgoing details must stay above the incoming $origin destination: $overlap")
            } else {
                val left = pixels[20, 320]
                val right = pixels[340, 320]
                assertTrue(left.green > left.red,
                    "Incoming $origin list must be visible on the left during Back: $left")
                assertTrue(right.red > right.green,
                    "Exiting details must stay visible on the right during Back: $right")
            }
            if (origin == MediaBrowserPage.CATALOG && !shortSlide) {
                capture(scene, if (overflow) "details-back-catalog-slide-order-360"
                    else "details-back-catalog-transition-mid-360")
            }

            framesUntil(scene, 80) { !backState.ordinaryTransitionRunning }
            repeat(8) { frame(scene) }
            assertEquals(setOf("list-page:$origin"), present,
                "Exiting details must be disposed after the transition.")
            assertEquals(setOf("list-page:$origin"), semanticsLabels(scene).toSet(),
                "Only the destination list must remain after the transition.")
            assertEquals(origin, current.value.page)
            assertNull(current.value.selectedItem)
            assertEquals(listOf(item), current.value.items)
            assertEquals(query, current.value.query)
            val settledCenter = pixels(scene)[180, 320]
            assertTrue(settledCenter.green > settledCenter.red,
                "The settled $origin list must own the full page.")
        } finally {
            scene.close()
        }
    }

    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        runCurrent()
        advanceTimeBy(16)
    }

    private fun TestScope.framesUntil(scene: ImageComposeScene, maxFrames: Int, predicate: () -> Boolean) {
        repeat(maxFrames) {
            if (predicate()) return
            frame(scene)
        }
    }

    private fun semanticsLabels(scene: ImageComposeScene): List<String> = buildList {
        fun visit(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.let { addAll(it) }
            node.children.forEach(::visit)
        }
        scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
    }

    private fun TestScope.pixels(scene: ImageComposeScene): androidx.compose.ui.graphics.PixelMap =
        scene.render(testScheduler.currentTime * 1_000_000L).use { it.toComposeImageBitmap().toPixelMap() }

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
