package crow.evilo.feature.browse

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import crow.evilo.plugin.catalog.CatalogSubscription
import crow.evilo.plugin.catalog.PluginRepositoryState
import crow.evilo.ui.EviloTheme
import crow.evilo.ui.EviloToastState
import crow.evilo.ui.LocalEviloToastState
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class PluginSourcesScreenSceneTest {
    @Test
    fun sourcesScreenTransitionsFromCenteredEmptyStateToPopulatedWideList() = runTest {
        var state by mutableStateOf(PluginHomeState())
        val scene = ImageComposeScene(1440, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                PluginSourcesScreen(state = state, dispatch = {})
            }
        }
        try {
            val emptySignature = renderSignature(scene)
            assertTrue(emptySignature != 0L)

            state = PluginHomeState(
                catalog = PluginRepositoryState(
                    subscriptions = listOf(
                        CatalogSubscription(
                            id = "demo-source",
                            url = "https://plugins.example.com/catalog.json",
                        ),
                    ),
                ),
            )
            val populatedSignature = renderSignature(scene)
            assertNotEquals(emptySignature, populatedSignature, "Adding a subscription should replace the empty state.")

            // Wide layout must stay centered within ContentMaxWidth (1200dp), leaving uniform margins at edges.
            scene.render(testScheduler.currentTime * 1_000_000L).use { image ->
                val pixels = image.toComposeImageBitmap().toPixelMap()
                val leftEdge = pixels[12, 160]
                val rightEdge = pixels[1428, 160]
                assertTrue(leftEdge == rightEdge, "Wide PluginSourcesScreen should center content with symmetric margins.")
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun addSourceAndSourceSettingsRenderCenteredOnWideViewports() = runTest {
        val subscription = CatalogSubscription(
            id = "demo-source",
            url = "https://plugins.example.com/catalog.json",
        )
        val state = PluginHomeState(
            catalog = PluginRepositoryState(subscriptions = listOf(subscription)),
        )
        val toasts = EviloToastState()

        val addScene = ImageComposeScene(1440, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    AddPluginSourceScreen(state = state, dispatch = {})
                }
            }
        }
        val settingsScene = ImageComposeScene(1440, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                CompositionLocalProvider(LocalEviloToastState provides toasts) {
                    PluginSourceSettingsScreen(state = state, id = subscription.id, dispatch = {})
                }
            }
        }
        try {
            assertTrue(renderSignature(addScene) != 0L)
            assertTrue(renderSignature(settingsScene) != 0L)
            // ReaderMaxWidth (900dp) centered inside 1440dp leaves ~270dp uniform side gutters.
            settingsScene.render(testScheduler.currentTime * 1_000_000L).use { image ->
                val pixels = image.toComposeImageBitmap().toPixelMap()
                val leftGutter = pixels[60, 180]
                val rightGutter = pixels[1380, 180]
                assertTrue(leftGutter == rightGutter, "Wide PluginSourceSettingsScreen should center content within ReaderMaxWidth.")
            }
        } finally {
            addScene.close()
            settingsScene.close()
        }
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
