package crow.evilo.feature.reader

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import crow.evilo.plugin.api.PluginFormAction
import crow.evilo.plugin.api.PluginFormValue
import crow.evilo.plugin.api.PluginInteractionEntry
import crow.evilo.plugin.api.PluginInteractionLocation
import crow.evilo.plugin.api.PluginInteractionPage
import crow.evilo.plugin.api.PluginLabel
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
class PluginInteractionSheetActionsSceneTest {
    @Test
    fun submitAndRetryButtonsMeet48dpWithoutOverlapAndActOnce() = runTest {
        val page = PluginInteractionPage(
            "page",
            PluginLabel("Preview"),
            fields = emptyList(),
            actions = listOf(PluginFormAction("confirm", PluginLabel("Confirm"), true)),
        )
        val pageState = PluginInteractionScreenState(
            entry = PluginInteractionEntry("unlock", PluginLabel("Unlock"), setOf(PluginInteractionLocation.CATALOG)),
            page = page,
            pageRevision = 3,
            busy = false,
        )
        val submitted = mutableListOf<Triple<Long, String, Map<String, PluginFormValue>>>()
        var dismissed = 0
        val pageScene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                PluginInteractionSheet(
                    state = pageState,
                    ownerLabel = "Demo Plugin",
                    onDismiss = { dismissed++ },
                    onRetryOpen = {},
                    onSubmit = { revision, action, values -> submitted += Triple(revision, action, values) },
                )
            }
        }
        try {
            settle(pageScene, frames = 40)
            val confirm = textAction(pageScene, "Confirm")
            val cancel = textAction(pageScene, "Cancel")
            listOf("Confirm" to confirm, "Cancel" to cancel).forEach { (label, node) ->
                val bounds = node.boundsInRoot
                assertTrue(bounds.height >= 47.5f, "$label needs a 48dp touch target: $bounds")
                assertTrue(bounds.left >= -0.5f && bounds.right <= 360.5f, "$label outside 360dp: $bounds")
            }
            assertDisjoint(confirm, cancel, "Confirm / Cancel")
            capture(pageScene, "plugin-interaction-submit-actions-360")
            confirm.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(pageScene, frames = 12)
            assertEquals(listOf(Triple(3L, "confirm", emptyMap<String, PluginFormValue>())), submitted,
                "Confirm must submit once.")
            assertEquals(0, dismissed, "Confirm must not dismiss.")
        } finally {
            pageScene.close()
        }

        val failureState = PluginInteractionScreenState(
            entry = PluginInteractionEntry("unlock", PluginLabel("Unlock"), setOf(PluginInteractionLocation.CATALOG)),
            page = null,
            pageRevision = 0,
            busy = false,
            failure = PluginInteractionFailure.REQUEST,
        )
        var retries = 0
        val failureScene = ImageComposeScene(360, 800, coroutineContext = backgroundScope.coroutineContext) {
            EviloTheme(darkTheme = false) {
                PluginInteractionSheet(
                    state = failureState,
                    ownerLabel = "Demo Plugin",
                    onDismiss = {},
                    onRetryOpen = { retries++ },
                    onSubmit = { _, _, _ -> },
                )
            }
        }
        try {
            settle(failureScene, frames = 40)
            val retry = textAction(failureScene, "Retry")
            val retryBounds = retry.boundsInRoot
            assertTrue(retryBounds.height >= 47.5f, "Retry needs a 48dp touch target: $retryBounds")
            assertTrue(retryBounds.left >= -0.5f && retryBounds.right <= 360.5f, "Retry outside 360dp: $retryBounds")
            capture(failureScene, "plugin-interaction-retry-action-360")
            retry.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(failureScene, frames = 12)
            assertEquals(1, retries, "Retry must fire once.")
        } finally {
            failureScene.close()
        }
    }

    private fun textAction(scene: ImageComposeScene, label: String): SemanticsNode = nodes(scene).single { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    }

    private fun assertDisjoint(first: SemanticsNode, second: SemanticsNode, labels: String) {
        val a = first.boundsInRoot
        val b = second.boundsInRoot
        assertTrue(
            a.right <= b.left + 0.5f || b.right <= a.left + 0.5f ||
                a.bottom <= b.top + 0.5f || b.bottom <= a.top + 0.5f,
            "$labels must not overlap: $a / $b",
        )
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        val list = mutableListOf<SemanticsNode>()
        fun walk(node: SemanticsNode) {
            list += node
            node.children.forEach(::walk)
        }
        scene.semanticsOwners.forEach { walk(it.rootSemanticsNode) }
        return list
    }

    private fun TestScope.settle(scene: ImageComposeScene, frames: Int = 20) {
        repeat(frames) {
            runCurrent()
            scene.render(testScheduler.currentTime * 1_000_000L).close()
            runCurrent()
            advanceTimeBy(24)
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
