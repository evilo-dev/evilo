package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.MotionPace
import crow.evilo.ui.EviloTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class MediaCatalogScrollSceneTest {
    @Test
    fun zeroMotionCatalogScrollJumpsImmediately() = runTest {
        val gridState = LazyGridState()
        var request by mutableStateOf<Pair<Int, Int>?>(null)
        val scene = scene(gridState, MotionPace.OFF, request = { request }) { request = it }
        try {
            settle(scene)
            request = 18 to 0
            repeat(4) { frame(scene) }
            assertEquals(18, gridState.firstVisibleItemIndex)
            assertEquals(0, gridState.firstVisibleItemScrollOffset)
            settle(scene)
            assertEquals(18, gridState.firstVisibleItemIndex)
            assertEquals(0, gridState.firstVisibleItemScrollOffset)
        } finally {
            scene.close()
        }
    }

    @Test
    fun normalMotionCatalogScrollAnimatesAndRestoresOffset() = runTest {
        val gridState = LazyGridState()
        var request by mutableStateOf<Pair<Int, Int>?>(null)
        val scene = scene(gridState, MotionPace.STANDARD, request = { request }) { request = it }
        try {
            settle(scene)
            request = 18 to 7
            repeat(2) { frame(scene) }
            assertTrue(gridState.firstVisibleItemIndex < 18,
                "Normal motion should not jump instantly to the restored position.")
            settle(scene)
            assertEquals(18, gridState.firstVisibleItemIndex)
            assertEquals(7, gridState.firstVisibleItemScrollOffset)
        } finally {
            scene.close()
        }
    }

    private fun TestScope.scene(
        gridState: LazyGridState,
        motionPace: MotionPace,
        request: () -> Pair<Int, Int>?,
        onRequest: (Pair<Int, Int>) -> Unit,
    ): ImageComposeScene = ImageComposeScene(240, 260, coroutineContext = backgroundScope.coroutineContext) {
        EviloTheme(darkTheme = false, appearance = AppearanceSettings(motionPace = motionPace)) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(1),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items((0 until 30).toList(), key = { it }) { index ->
                        Text("Row $index")
                    }
                }
                LaunchedEffect(request()) {
                    request()?.let { (index, offset) -> gridState.catalogScrollTo(index, offset) }
                }
            }
        }
    }

    private fun TestScope.frame(scene: ImageComposeScene) {
        runCurrent()
        scene.render(testScheduler.currentTime * 1_000_000L).close()
        advanceTimeBy(16)
        runCurrent()
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(24) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            advanceTimeBy(24)
        }
        runCurrent()
    }
}
