package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class ReaderPrefetchSceneTest {
    @Test fun movingViewportSuppressesSpeculationUntilTheVisibleRangeSettles() = runTest {
        val list = LazyListState()
        var anchor: Int? = null
        val scene = ImageComposeScene(100, 100, coroutineContext = backgroundScope.coroutineContext) {
            anchor = lastVisibleReaderImage(list, prefix = 2)
            LazyColumn(state = list) { items(5002) { Box(Modifier.size(50.dp)) } }
        }
        fun render() {
            repeat(3) {
                testScheduler.advanceTimeBy(16)
                scene.render(testScheduler.currentTime * 1_000_000).close()
                testScheduler.runCurrent()
            }
        }
        try {
            render()
            list.scrollToItem(12)
            render()
            assertEquals(11, anchor)
            val movement = backgroundScope.launch {
                list.scroll {
                    scrollBy(100f)
                    awaitCancellation()
                }
            }
            render()
            assertNull(anchor)
            movement.cancelAndJoin()
            render()
            assertEquals(13, anchor)
            list.scrollToItem(5001)
            render()
            assertEquals(4999, anchor)
        } finally {
            scene.close()
        }
    }
}
