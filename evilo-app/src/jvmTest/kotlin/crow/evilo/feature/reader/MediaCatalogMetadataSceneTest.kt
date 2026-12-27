package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MediaCatalogMetadataSceneTest {
    @Test
    fun singleLineTitleKeepsTwoLineSlotAndTallAuthorCanGrow() = runTest {
        var titleBounds = Rect.Zero
        var authorBounds = Rect.Zero
        val scene = ImageComposeScene(400, 400, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                MaterialTheme {
                    Column(Modifier.width(200.dp)) {
                        CatalogText("Title", MaterialTheme.typography.titleSmall.copy(lineHeight = 20.sp), 2,
                            author = false, modifier = Modifier.onGloballyPositioned { titleBounds = it.boundsInRoot() })
                        // Exercise the actual card slot, not the unused MediaCatalogMetadata helper.
                        CatalogText("作者", MaterialTheme.typography.bodySmall.copy(fontSize = 30.sp, lineHeight = 16.sp), 1,
                            author = true, modifier = Modifier.onGloballyPositioned { authorBounds = it.boundsInRoot() })
                    }
                }
            }
        }
        try {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            assertTrue(titleBounds.height >= 40f)
            assertTrue(authorBounds.height > 16f)
            assertTrue(authorBounds.top >= titleBounds.bottom)
        } finally { scene.close() }
    }
}
