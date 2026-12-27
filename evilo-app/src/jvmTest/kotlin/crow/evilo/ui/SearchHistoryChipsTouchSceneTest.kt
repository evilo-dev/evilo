package crow.evilo.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class SearchHistoryChipsTouchSceneTest {
    private val terms = listOf(
        "alpha", "bravo", "charlie", "delta", "echo", "foxtrot",
        "golf", "hotel", "india", "juliet", "kilo", "lima",
    )

    @Test
    fun clearAndExpandControlsMeetTouchTargetAndActOnce() = runTest {
        var clearCount = 0
        val scene = ImageComposeScene(360, 600, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    EviloSearchHistoryChips(
                        history = terms,
                        onPick = {},
                        onRemove = {},
                        onClear = { clearCount++ },
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        try {
            settle(scene)
            val clear = control(scene, "Clear history")
            assertTrue(clear.boundsInRoot.width >= 47.5f && clear.boundsInRoot.height >= 47.5f,
                "Clear history needs a 48dp touch target: ${clear.boundsInRoot}")
            val expand = control(scene, "Show all history")
            assertTrue(expand.boundsInRoot.width >= 47.5f && expand.boundsInRoot.height >= 47.5f,
                "Expand history needs a 48dp touch target: ${expand.boundsInRoot}")
            assertEquals(Role.Button, expand.config.getOrNull(SemanticsProperties.Role))
            assertEquals("History collapsed", expand.config.getOrNull(SemanticsProperties.StateDescription))
            assertDisjoint(clear, expand)
            capture(scene, "search-history-touch-360")

            tap(scene, clear.boundsInRoot.center)
            settle(scene)
            assertEquals(1, clearCount, "Clear history must fire once per tap.")

            tap(scene, control(scene, "Show all history").boundsInRoot.center)
            settle(scene)
            val collapse = control(scene, "Show less history")
            assertTrue(collapse.boundsInRoot.height >= 47.5f)
            assertEquals(Role.Button, collapse.config.getOrNull(SemanticsProperties.Role))
            assertEquals("History expanded", collapse.config.getOrNull(SemanticsProperties.StateDescription))
            tap(scene, collapse.boundsInRoot.center)
            settle(scene)
            assertEquals("History collapsed", control(scene, "Show all history").config.getOrNull(SemanticsProperties.StateDescription))
        } finally {
            scene.close()
        }
    }

    @Test
    fun historyChipDeleteTargetIsWideEnoughAndDisjointFromPick() = runTest {
        var picked: String? = null
        var removed: String? = null
        val scene = ImageComposeScene(360, 600, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    EviloSearchHistoryChips(
                        history = terms,
                        onPick = { picked = it },
                        onRemove = { removed = it },
                        onClear = {},
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        try {
            settle(scene)
            val pick = control(scene, "Search for alpha")
            val remove = control(scene, "Remove alpha from history")
            assertTrue(remove.boundsInRoot.width >= 47.5f,
                "History delete needs a 48dp wide target: ${remove.boundsInRoot}")
            assertTrue(pick.boundsInRoot.height >= 47.5f && remove.boundsInRoot.height >= 47.5f,
                "History chip controls need a 48dp tall target: ${pick.boundsInRoot} ${remove.boundsInRoot}")
            assertEquals(pick.boundsInRoot.top, remove.boundsInRoot.top, 0.5f)
            assertDisjoint(pick, remove)

            tap(scene, pick.boundsInRoot.center)
            settle(scene)
            assertEquals("alpha", picked)

            tap(scene, remove.boundsInRoot.center)
            settle(scene)
            assertEquals("alpha", removed)
        } finally {
            scene.close()
        }
    }

    @Test
    fun historyChipTapsOutsideVisualCapsuleReachPickAndDeleteAcrossRows() = runTest {
        var picked: String? = null
        var pickCount = 0
        var removed: String? = null
        var removeCount = 0
        val scene = ImageComposeScene(360, 600, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    EviloSearchHistoryChips(
                        history = terms,
                        onPick = { picked = it; pickCount++ },
                        onRemove = { removed = it; removeCount++ },
                        onClear = {},
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        try {
            settle(scene)
            val pick = control(scene, "Search for alpha").boundsInRoot
            val remove = control(scene, "Remove alpha from history").boundsInRoot
            // The painted pill is 32dp centered in the 48dp row: 2dp inside the row edge is
            // 6dp outside the pill and must still hit the matching control.
            tap(scene, Offset(pick.center.x, pick.top + 2f))
            settle(scene)
            assertEquals("alpha", picked)
            assertEquals(1, pickCount)
            tap(scene, Offset(pick.center.x, pick.bottom - 2f))
            settle(scene)
            assertEquals(2, pickCount)
            tap(scene, Offset(remove.center.x, remove.top + 2f))
            settle(scene)
            assertEquals("alpha", removed)
            assertEquals(1, removeCount)
            tap(scene, Offset(remove.center.x, remove.bottom - 2f))
            settle(scene)
            assertEquals(2, removeCount)

            tap(scene, control(scene, "Show all history").boundsInRoot.center)
            settle(scene)
            val controls = terms.flatMap { term ->
                listOf(
                    "Search for $term" to control(scene, "Search for $term"),
                    "Remove $term from history" to control(scene, "Remove $term from history"),
                )
            }
            controls.forEach { (label, node) ->
                assertTrue(node.boundsInRoot.height >= 47.5f,
                    "$label needs a 48dp tall target: ${node.boundsInRoot}")
            }
            for (first in controls.indices) for (second in first + 1 until controls.size) {
                assertDisjoint(controls[first].second, controls[second].second,
                    "${controls[first].first} vs ${controls[second].first}")
            }
            val rowTops = controls.map { it.second.boundsInRoot.top }.distinct()
            assertTrue(rowTops.size >= 2, "History terms should wrap onto multiple rows: $rowTops")
        } finally {
            scene.close()
        }
    }

    @Test
    fun disabledHistoryHidesInteractiveControls() = runTest {
        val scene = ImageComposeScene(360, 600, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    EviloSearchHistoryChips(
                        history = terms,
                        onPick = {},
                        onRemove = {},
                        onClear = {},
                        modifier = Modifier.padding(16.dp),
                        enabled = false,
                    )
                }
            }
        }
        try {
            settle(scene)
            assertTrue(nodes(scene).none { it.config.getOrNull(SemanticsActions.OnClick) != null })
        } finally {
            scene.close()
        }
    }

    private fun control(scene: ImageComposeScene, label: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                (node.config.getOrNull(SemanticsActions.OnClick)?.label == label ||
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == label } == true)
        }

    private fun assertDisjoint(first: SemanticsNode, second: SemanticsNode, detail: String = "") {
        val a = first.boundsInRoot
        val b = second.boundsInRoot
        assertTrue(
            a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
            "History controls must not overlap ($detail): $a and $b",
        )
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
