package crow.evilo.feature.settings

import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ImageCacheFractionTest {
    @Test
    fun imageCacheUsageFractionClampsAndComputesBinaryRatio() {
        assertEquals(0f, imageCacheUsageFraction(-100L, 32))
        assertEquals(0f, imageCacheUsageFraction(0L, 32))
        assertEquals(0f, imageCacheUsageFraction(1024L, 0))
        assertEquals(0.5f, imageCacheUsageFraction(16L * 1_048_576L, 32), 0.0001f)
        assertEquals(1f, imageCacheUsageFraction(32L * 1_048_576L, 32), 0.0001f)
        assertEquals(1f, imageCacheUsageFraction(64L * 1_048_576L, 32), 0.0001f)
    }

    @Test
    fun imageCacheSizeLabelFormatsBinaryUnits() {
        assertEquals("0 KiB", imageCacheSizeLabel(-1L))
        assertEquals("0 KiB", imageCacheSizeLabel(0L))
        assertEquals("1 KiB", imageCacheSizeLabel(1L))
        assertEquals("512 KiB", imageCacheSizeLabel(512L * 1024L))
        assertEquals("1.0 MiB", imageCacheSizeLabel(1_048_576L))
        assertEquals("16.5 MiB", imageCacheSizeLabel(16L * 1_048_576L + 512L * 1024L))
    }

    @Test
    fun imageChoiceRowExposesSelectableGroupSemantics() = runTest {
        val scene = ImageComposeScene(480, 200, coroutineContext = backgroundScope.coroutineContext) {
            MaterialTheme {
                ImageChoiceRow(title = "Cache budget") {
                    listOf(16, 32, 64).forEach { budget ->
                        FilterChip(
                            selected = budget == 32,
                            onClick = {},
                            label = { Text("$budget MiB") },
                        )
                    }
                }
            }
        }
        try {
            repeat(4) {
                runCurrent()
                scene.render(testScheduler.currentTime * 1_000_000L).close()
                runCurrent()
                advanceTimeBy(16)
            }
            val nodes = mutableListOf<SemanticsNode>()
            fun walk(node: SemanticsNode) {
                nodes += node
                node.children.forEach(::walk)
            }
            scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
            assertTrue(
                nodes.any { it.config.getOrNull(SemanticsProperties.SelectableGroup) != null },
                "ImageChoiceRow should expose SelectableGroup semantics for its option chips.",
            )
        } finally {
            scene.close()
        }
    }
}
