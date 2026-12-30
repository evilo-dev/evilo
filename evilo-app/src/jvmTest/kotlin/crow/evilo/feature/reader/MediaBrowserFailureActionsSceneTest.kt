package crow.evilo.feature.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import crow.evilo.feature.library.LibraryFailure
import crow.evilo.feature.library.LibraryIssue
import crow.evilo.feature.library.MediaLibraryWorkKey
import crow.evilo.feature.library.MediaLibraryWorkSnapshot
import crow.evilo.model.MediaId
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloTheme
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
class MediaBrowserFailureActionsSceneTest {
    @Test
    fun savedWorkRecoveryActionMeets48dpAndActsOnce() = runTest {
        var recoveries = 0
        var retries = 0
        val work = MediaLibraryWorkSnapshot(
            key = MediaLibraryWorkKey("src", MediaId("plugin", MediaKind.MANGA, "work"), "b".repeat(64)),
            title = "Saved Work",
        )
        val scene = ImageComposeScene(360, 360, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SavedWorkUnavailable(
                        work = work,
                        issue = LibraryIssue(LibraryFailure.REQUEST_FAILED),
                        onRetry = { retries++ },
                        onRecovery = { recoveries++ },
                        modifier = Modifier.fillMaxSize(),
                        pagePadding = 16.dp,
                    )
                }
            }
        }
        try {
            settle(scene)
            val recovery = action(scene, "Review original source")
            val bounds = recovery.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Recovery needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Recovery outside 360dp: $bounds")
            assertTrue(bounds.top >= -0.5f && bounds.bottom <= 360.5f, "Recovery clipped: $bounds")
            val retry = action(scene, "Retry")
            val retryBounds = retry.boundsInRoot
            assertTrue(retryBounds.height >= 47.5f, "Retry needs a 48dp touch target: $retryBounds")
            assertTrue(retryBounds.left >= -0.5f && retryBounds.right <= 360.5f, "Retry outside 360dp: $retryBounds")
            assertTrue(retryBounds.right <= bounds.left + 0.5f || bounds.right <= retryBounds.left + 0.5f ||
                retryBounds.bottom <= bounds.top + 0.5f || bounds.bottom <= retryBounds.top + 0.5f,
                "Recovery and Retry must not overlap on the same or separate lines: $bounds vs $retryBounds")
            capture(scene, "saved-work-recovery-360")
            recovery.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, recoveries, "Recovery must fire once.")
            assertEquals(0, retries)
            action(scene, "Retry").config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, retries, "Retry must fire once.")
        } finally {
            scene.close()
        }
    }

    @Test
    fun pendingCatalogPluginDetailsMeets48dpAndActsOnce() = runTest {
        var detailsCount = 0
        var retries = 0
        val scene = ImageComposeScene(360, 360, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    PendingPluginCatalog(
                        loading = false,
                        error = "Plugin catalog unavailable",
                        kind = MediaKind.MANGA,
                        pagePadding = 16.dp,
                        onRetry = { retries++ },
                        onPluginDetails = { detailsCount++ },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        try {
            settle(scene)
            val details = action(scene, "Plugin Details")
            val bounds = details.boundsInRoot
            assertTrue(bounds.height >= 47.5f, "Plugin details needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "Plugin details outside 360dp: $bounds")
            assertTrue(bounds.top >= -0.5f && bounds.bottom <= 360.5f, "Plugin details clipped: $bounds")
            capture(scene, "pending-catalog-plugin-details-360")
            details.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertEquals(1, detailsCount, "Plugin details must fire once.")
            assertEquals(0, retries)
        } finally {
            scene.close()
        }
    }

    private fun action(scene: ImageComposeScene, label: String): SemanticsNode {
        val nodes = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            nodes += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return nodes.single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }
    }

    private fun TestScope.settle(scene: ImageComposeScene) {
        repeat(8) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(32)
        }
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
