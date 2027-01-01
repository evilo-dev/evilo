package crow.evilo.feature.browse

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
class PluginUpdatesProgressRowSceneTest {
    @Test
    fun pluginDownloadShowsBytesAndSpeedButOnlyKnownTotalsGetAProgressBar() = runTest {
        val transfer = crow.evilo.app.PluginTransferProgress(1536 * 1024L, 3 * 1024 * 1024L, 400 * 1024L)
        val connection = androidx.compose.runtime.mutableStateOf(crow.evilo.app.PluginConnectionState(
            busy = true, installationKey = "source:demo", phase = crow.evilo.app.PluginLoadPhase.DOWNLOADING_ARTIFACT,
            transfer = transfer))
        val scene = ImageComposeScene(320, 260, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = true) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        PluginInstallProgress(connection.value, Modifier.padding(16.dp))
                    }
                }
            }
        }
        fun texts() = nodes(scene).flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
        fun progress() = nodes(scene).mapNotNull { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) }
        try {
            settle(scene)
            assertTrue(texts().containsAll(listOf("50%", "1.5 MB / 3.0 MB", "400 KB/s")), texts().toString())
            assertEquals(.5f, progress().single().current, .001f)
            capture(scene, "plugin-download-320")
            connection.value = connection.value.copy(transfer = transfer.copy(totalBytes = null))
            settle(scene)
            assertTrue(texts().containsAll(listOf("1.5 MB received", "400 KB/s")))
            assertTrue(progress().isEmpty() && texts().none { '%' in it })
            connection.value = connection.value.copy(phase = crow.evilo.app.PluginLoadPhase.INITIALIZING_RUNTIME, transfer = null)
            settle(scene)
            assertTrue("Checking plugin" in texts())
            assertTrue(progress().isEmpty() && texts().none { "MB" in it || "KB/s" in it })
        } finally { scene.close() }
    }

    @Test
    fun dismissButtonMeets48dpWithoutOverlappingSummary() = runTest {
        var dismissed = 0
        val summary = "Updated 3 plugins. 2 failed: Demo Plugin, Another Plugin With A Long Name"
        val scene = ImageComposeScene(360, 200, coroutineContext = backgroundScope.coroutineContext) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                EviloTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        PluginUpdatesProgressRow(
                            summary = summary,
                            failed = true,
                            enabled = true,
                            onDismiss = { dismissed++ },
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }
        try {
            settle(scene)
            val dismiss = control(scene, "Dismiss")
            val bounds = dismiss.boundsInRoot
            assertTrue(bounds.width >= 47.5f && bounds.height >= 47.5f,
                "Dismiss needs a 48dp touch target: $bounds")
            assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f,
                "Dismiss must stay inside 360dp: $bounds")
            val summaryNode = nodes(scene).first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == summary } == true
            }
            assertTrue(summaryNode.boundsInRoot.right <= bounds.left + 0.5f,
                "Summary must not overlap dismiss: ${summaryNode.boundsInRoot} / $bounds")
            capture(scene, "plugin-updates-progress-row-360")

            tap(scene, bounds.center)
            settle(scene)
            assertEquals(1, dismissed, "Dismiss must fire once.")
        } finally {
            scene.close()
        }
    }

    private fun control(scene: ImageComposeScene, description: String): SemanticsNode =
        nodes(scene).single { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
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
